package no1.payamax.di

import android.content.Context
import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import no1.payamax.composables.ThreadDeleteController
import no1.payamax.composables.ThreadReportController
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.contracts.PayamakUsabilityRuleContract
import no1.payamax.modules.payamak.AndroidSmsSource
import no1.payamax.modules.payamak.PayamakStoreContract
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
    single { UsabilityProcessorEngine(getAll()) } bind PayamakUsabilityProcessorContract::class
    single<PayamakStoreContract> {
        PayamakStoreService(
            smsSource = AndroidSmsSource(get()),
            queries = get(),
            engine = get(),
            rules = get<RankedOriginProcessor>(),
        )
    }
}
