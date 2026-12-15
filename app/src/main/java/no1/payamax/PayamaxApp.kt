package no1.payamax

import android.app.Application
import no1.payamax.utils.DynamicHttpLoggingInterceptor
import no1.payamax.api.infrastructure.ApiClient
import no1.payamax.di.appModule
import no1.payamax.modules.payamak.PayamakStoreService
import no1.payamax.modules.rankedorigin.SyncWorker
import no1.payamax.utils.UserPreferences
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext.startKoin

class PayamaxApp : Application() {
    private val userPreferences: UserPreferences by inject()
    private val payamakStore: PayamakStoreService by inject()

    override fun onCreate() {
        super.onCreate()

        startKoin {
            androidContext(this@PayamaxApp)
            modules(appModule)
        }

        ApiClient.builder.addInterceptor(DynamicHttpLoggingInterceptor(userPreferences))

        no1.payamax.services.SmsNotificationManager.ensureChannel(this)

        SyncWorker.schedule(this)

        // Classify and store every message up front so lists open from cached verdicts.
        // Without SMS permission yet, the messages screen starts it once access is granted.
        payamakStore.startSync()
    }
}