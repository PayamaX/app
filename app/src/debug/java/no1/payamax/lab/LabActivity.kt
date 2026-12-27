package no1.payamax.lab

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import no1.payamax.theme.PayamaxTheme
import no1.payamax.utils.UserPreferences
import org.koin.java.KoinJavaComponent
import java.util.Locale

/** Runs the rules on the flagged reports of the website. Only in the debug build. */
class LabActivity : ComponentActivity() {
    private val preferences by lazy { KoinJavaComponent.get<UserPreferences>(UserPreferences::class.java) }
    private val viewModel: LabViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        val locale = Locale.forLanguageTag(preferences.appLanguage.value.code)
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        intent.data?.let(viewModel::finishLogin)
        setContent {
            val themeMode by preferences.themeMode.collectAsState()
            val language by preferences.appLanguage.collectAsState()
            val state by viewModel.state.collectAsState()
            PayamaxTheme(themeMode = themeMode, language = language) {
                LabScreen(
                    state = state,
                    ruleNames = viewModel.ruleNames,
                    onBack = ::finish,
                    onLogin = { openInBrowser(viewModel.startLogin()) },
                    onLogout = { openInBrowser(viewModel.logoutPage()) },
                    onReload = viewModel::reload,
                    onLoadMore = viewModel::loadMore,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let(viewModel::finishLogin)
    }

    private fun openInBrowser(page: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, page))
        } catch (_: ActivityNotFoundException) {
            viewModel.noBrowser()
        }
    }
}
