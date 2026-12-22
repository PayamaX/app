package no1.payamax

import android.app.Application
import android.util.Log
import no1.payamax.api.infrastructure.ApiClient
import no1.payamax.di.appModule
import no1.payamax.modules.payamak.PayamakStoreContract
import no1.payamax.modules.rankedorigin.SyncWorker
import okhttp3.logging.HttpLoggingInterceptor
import org.koin.android.ext.android.inject
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext.startKoin

class PayamaxApp : Application() {
    private val payamakStore: PayamakStoreContract by inject()

    override fun onCreate() {
        super.onCreate()

        startKoin {
            androidContext(this@PayamaxApp)
            modules(appModule)
        }

        if (BuildConfig.HTTP_LOGGING_ENABLED) {
            ApiClient.builder.addInterceptor(
                HttpLoggingInterceptor { message -> Log.d("HttpLogging", message) }
                    .setLevel(HttpLoggingInterceptor.Level.BODY)
            )
        }

        no1.payamax.services.SmsNotificationManager.ensureChannel(this)

        SyncWorker.schedule(this)

        // Classify and store every message up front so lists open from cached verdicts.
        // Without SMS permission yet, the messages screen starts it once access is granted.
        payamakStore.startSync()
    }
}