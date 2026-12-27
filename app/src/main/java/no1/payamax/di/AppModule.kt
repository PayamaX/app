package no1.payamax.di

import android.content.Context
import app.cash.sqldelight.EnumColumnAdapter
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import no1.payamax.access.RequiredPermissions
import no1.payamax.composables.ConversationDeleteController
import no1.payamax.composables.ConversationReportController
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.contracts.PayamakUsabilityRuleContract
import no1.payamax.modules.payamak.AndroidPayamakSource
import no1.payamax.modules.payamak.PayamakStoreContract
import no1.payamax.modules.payamak.PayamakStoreService
import no1.payamax.db.PayamakEntity
import no1.payamax.db.PayamaxDatabase
import no1.payamax.db.RankedOriginEntity
import no1.payamax.modules.rankedorigin.RankedOriginContract
import no1.payamax.modules.rankedorigin.RankedOriginService
import no1.payamax.modules.report.PayamakReportContract
import no1.payamax.modules.report.PayamakReportService
import no1.payamax.processors.CancelableUsabilityProcessor
import no1.payamax.processors.CodeUsabilityProcessor
import no1.payamax.processors.ConversionalUsabilityProcessor
import no1.payamax.processors.EmojiUsabilityProcessor
import no1.payamax.processors.LandlineOriginUsabilityProcessor
import no1.payamax.processors.OperatorOriginUsabilityProcessor
import no1.payamax.processors.PersonalOriginUsabilityProcessor
import no1.payamax.processors.PhonebookOriginUsabilityProcessor
import no1.payamax.processors.ThousandPrefixedOriginUsabilityProcessor
import no1.payamax.processors.TitledOriginUsabilityProcessor
import no1.payamax.services.*
import no1.payamax.utils.UserPreferences
import no1.payamax.vm.ConversationViewModel
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.factoryOf
import org.koin.dsl.bind
import org.koin.dsl.module

val appModule = module {
    single { UserPreferences(get()) }
    single { RequiredPermissions() }
    single<SqlDriver> {
        AndroidSqliteDriver(
            schema = PayamaxDatabase.Schema.synchronous(),
            context = get(),
            name = "pax.db",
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
            get<Context>().getSharedPreferences("ranked_origins", Context.MODE_PRIVATE),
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
    factoryOf(::ConversationViewModel)
    factoryOf(::ConversationDeleteController)
    factoryOf(::ConversationReportController)
    single { UsabilityProcessorEngine(getAll()) } bind PayamakUsabilityProcessorContract::class
    single<PayamakStoreContract> {
        PayamakStoreService(
            payamakSource = AndroidPayamakSource(get(), get()),
            queries = get(),
            engine = get(),
        )
    }
}
