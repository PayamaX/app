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
import org.koin.core.module.Module

open class PaxApp : Application() {
    protected open val modules: List<Module> get() = listOf(appModule)

    private val payamakStore: PayamakStoreContract by inject()

    override fun onCreate() {
        super.onCreate()

        startKoin {
            androidContext(this@PaxApp)
            modules(this@PaxApp.modules)
        }

        if (BuildConfig.HTTP_LOGGING_ENABLED) {
            ApiClient.builder.addInterceptor(
                HttpLoggingInterceptor { message -> Log.d("HttpLogging", message) }
                    .setLevel(HttpLoggingInterceptor.Level.BODY)
                    .apply { redactHeader("Authorization") }
            )
        }

        no1.payamax.services.PayamakNotificationManager.ensureChannel(this)

        SyncWorker.schedule(this)

        // Classify and store every message up front so lists can be read from the database.
        // Without SMS permission yet, the messages screen starts it once access is granted.
        payamakStore.startSync()
    }
}