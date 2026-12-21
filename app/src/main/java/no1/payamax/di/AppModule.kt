package no1.payamax.di

import android.content.Context
import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import androidx.sqlite.db.SupportSQLiteDatabase
import no1.payamax.composables.ThreadDeleteController
import no1.payamax.composables.ThreadReportController
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.contracts.PayamakUsabilityRuleContract
import no1.payamax.modules.payamak.AndroidSmsSource
import no1.payamax.modules.payamak.PayamakStoreService
import no1.payamax.db.PayamakEntity
import no1.payamax.db.PayamaxDatabase
import no1.payamax.db.RankedOriginEntity
import no1.payamax.modules.rankedorigin.RankedOriginContract
import no1.payamax.modules.rankedorigin.RankedOriginService
import no1.payamax.modules.report.PayamakReportContract
import no1.payamax.modules.report.PayamakReportService
import no1.payamax.services.*
import no1.payamax.utils.UserPreferences
import no1.payamax.vm.ThreadConversationViewModel
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.factoryOf
import org.koin.dsl.bind
import org.koin.dsl.module

val appModule = module {
    single { UserPreferences(get()) }
    single<SqlDriver> {
        AndroidSqliteDriver(
            schema = PayamaxDatabase.Schema.synchronous(),
            context = get(),
            name = "payamax.db",
            callback = object : AndroidSqliteDriver.Callback(PayamaxDatabase.Schema.synchronous()) {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS PayamakReportEntity(
                            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            payamak_id INTEGER NOT NULL DEFAULT 0,
                            origin TEXT NOT NULL,
                            body TEXT,
                            sha512 TEXT,
                            moment TEXT NOT NULL,
                            detected_diagnostics TEXT NOT NULL,
                            expected_diagnostics TEXT NOT NULL,
                            reporter_comment TEXT,
                            calced_rank REAL NOT NULL,
                            processors_report TEXT NOT NULL,
                            created_at INTEGER NOT NULL,
                            synced INTEGER NOT NULL DEFAULT 0
                        )
                        """.trimIndent()
                    )
                    val columns = db.query("PRAGMA table_info(PayamakReportEntity)")
                    val hasPayamakId = try {
                        generateSequence { if (columns.moveToNext()) columns else null }
                            .any { columns.getString(1) == "payamak_id" }
                    } finally {
                        columns.close()
                    }
                    if (!hasPayamakId) {
                        db.execSQL(
                            "ALTER TABLE PayamakReportEntity ADD COLUMN payamak_id INTEGER NOT NULL DEFAULT 0"
                        )
                    }
                    // Same safety net as above for installs whose schema version skipped migration 2.
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS PayamakEntity(
                            payamak_id INTEGER PRIMARY KEY NOT NULL,
                            origin TEXT NOT NULL,
                            body TEXT NOT NULL,
                            received INTEGER NOT NULL,
                            type TEXT NOT NULL,
                            read INTEGER NOT NULL,
                            usability_class TEXT NOT NULL,
                            rate REAL NOT NULL,
                            process_results TEXT NOT NULL,
                            rules_fingerprint TEXT NOT NULL,
                            processed_at INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS PayamakEntity_received ON PayamakEntity(received)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS PayamakEntity_origin ON PayamakEntity(origin, type, received)")
                    // Same safety net for the SIM columns of migration 3.
                    val entityColumns = db.query("PRAGMA table_info(PayamakEntity)")
                    val existing = try {
                        generateSequence { if (entityColumns.moveToNext()) entityColumns.getString(1) else null }.toSet()
                    } finally {
                        entityColumns.close()
                    }
                    for ((column, type) in listOf("sim_id" to "INTEGER", "sim_name" to "TEXT", "sim_number" to "TEXT")) {
                        if (column !in existing) db.execSQL("ALTER TABLE PayamakEntity ADD COLUMN $column $type")
                    }
                    // And for the type names of migration 6: numbers left in the type column become names.
                    db.execSQL(
                        "UPDATE PayamakEntity SET type = CASE type " +
                            "WHEN 1 THEN 'Inbox' WHEN 2 THEN 'Sent' WHEN 3 THEN 'Draft' " +
                            "WHEN 4 THEN 'Outbox' WHEN 5 THEN 'Failed' WHEN 6 THEN 'Queued' ELSE 'Other' END " +
                            "WHERE typeof(type) = 'integer'"
                    )
                    // And for the searchable text of migration 4.
                    if ("queryable" !in existing) {
                        db.execSQL("ALTER TABLE PayamakEntity ADD COLUMN queryable TEXT NOT NULL DEFAULT ''")
                        db.execSQL(
                            "UPDATE PayamakEntity SET queryable = " +
                                "replace(replace(replace(body, 'ي', 'ی'), 'ك', 'ک'), char(8204), ' ')"
                        )
                    }
                }
            }
        )
    }
    single {
        PayamaxDatabase(
            driver = get(),
            PayamakEntityAdapter = PayamakEntity.Adapter(EnumColumnAdapter(), EnumColumnAdapter()),
            RankedOriginEntityAdapter = RankedOriginEntity.Adapter(EnumColumnAdapter()),
        )
    }
    single { get<PayamaxDatabase>().rankedOriginQueries }
    single { get<PayamaxDatabase>().payamakReportQueries }
    single { get<PayamaxDatabase>().payamakEntityQueries }
    single<RankedOriginContract> {
        RankedOriginService(
            get(),
            get<Context>().getSharedPreferences("general", Context.MODE_PRIVATE),
        )
    }
    single<PayamakReportContract> {
        PayamakReportService(
            get(),
            get(),
            get()
        )
    }
    single { RankedOriginProcessor(get(), get()) } bind PayamakUsabilityRuleContract::class
    factoryOf(::ConversionalUsabilityProcessor) { bind<PayamakUsabilityRuleContract>() }
    factoryOf(::CancelableUsabilityProcessor) { bind<PayamakUsabilityRuleContract>() }
    factoryOf(::CodeUsabilityProcessor) { bind<PayamakUsabilityRuleContract>() }
    factoryOf(::EmojiUsabilityProcessor) { bind<PayamakUsabilityRuleContract>() }
    factoryOf(::LandlineOriginUsabilityProcessor) { bind<PayamakUsabilityRuleContract>() }
    factoryOf(::OperatorOriginUsabilityProcessor) { bind<PayamakUsabilityRuleContract>() }
    factoryOf(::PersonalOriginUsabilityProcessor) { bind<PayamakUsabilityRuleContract>() }
    factoryOf(::PhonebookOriginUsabilityProcessor) { bind<PayamakUsabilityRuleContract>() }
    factoryOf(::ThousandPrefixedOriginUsabilityProcessor) { bind<PayamakUsabilityRuleContract>() }
    factoryOf(::TitledOriginUsabilityProcessor) { bind<PayamakUsabilityRuleContract>() }
    factoryOf(::ThreadConversationViewModel)
    factory { ThreadDeleteController(get<Context>().contentResolver, get()) }
    factoryOf(::ThreadReportController)
    single { UsabilityProcessorEngine(getAll()) }
    // Cached detector used by every screen; the raw engine stays available for reports.
    single {
        PayamakStoreService(
            smsSource = AndroidSmsSource(get()),
            queries = get(),
            engine = get<UsabilityProcessorEngine>(),
            rules = get<RankedOriginProcessor>(),
        )
    }
    single<PayamakUsabilityProcessorContract> { get<PayamakStoreService>() }
}
