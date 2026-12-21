package no1.payamax.composables

import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import no1.payamax.R
import no1.payamax.vm.HomeListViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import no1.payamax.modules.payamak.PayamakStoreService
import org.koin.java.KoinJavaComponent
import androidx.compose.runtime.remember
import androidx.navigation.NavHostController
import no1.payamax.cleanCompose.core.presentation.helper.AppRoute
import no1.payamax.contracts.PayamakUsabilityClass

@Composable
fun MessagesScreen(
    contentResolver: ContentResolver,
    navController: NavHostController,
    types: List<PayamakUsabilityClass>
) {
    EnsurePermissions {
        val payamakStore = remember { KoinJavaComponent.get<PayamakStoreService>(PayamakStoreService::class.java) }
        LaunchedEffect(Unit) { payamakStore.startSync() }
        // With the permission, the messages' SIMs are looked up again, now with numbers.
        AskForSimNumbersOnce(onGranted = { payamakStore.refreshSims() })
        // The cursor belongs to the home list's ViewModel, so it survives opening a message.
        val homeList: HomeListViewModel = viewModel { HomeListViewModel(payamakStore) }
        val cursor = remember(homeList, contentResolver) { homeList.smsCursor(contentResolver) }
        if (cursor != null) {
            ExitOnDoubleBack()
            FilteredPayamaksComposable(
                homeList = homeList,
                payamakStore = payamakStore,
                deleteController = remember { KoinJavaComponent.get(ThreadDeleteController::class.java) },
                reportController = remember { KoinJavaComponent.get(ThreadReportController::class.java) },
                contentResolver = contentResolver,
                navController = navController,
                types = types,
                onOpenSettings = { navController.navigate(AppRoute.SettingsRoute) },
                onOpenRankedOrigins = { navController.navigate(AppRoute.RankedOriginsRoute) },
            )
        }
    }
}

/** Back on the home screen asks for a second press within two seconds before closing the app. */
@Composable
private fun ExitOnDoubleBack() {
    val context = LocalContext.current
    val exitToastMessage = stringResource(R.string.press_back_again_to_exit)
    var backPressedTime by remember { mutableLongStateOf(0L) }
    BackHandler {
        val currentTime = System.currentTimeMillis()
        if (currentTime - backPressedTime < 2000) {
            context.findActivity()?.finish()
        } else {
            backPressedTime = currentTime
            Toast.makeText(context, exitToastMessage, Toast.LENGTH_SHORT).show()
        }
    }
}

private fun Context.findActivity(): Activity? {
    var currentContext = this
    while (currentContext is ContextWrapper) {
        if (currentContext is Activity) return currentContext
        currentContext = currentContext.baseContext
    }
    return null
}
