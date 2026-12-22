package no1.payamax.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

/** The id PaX is published under in the stores, whatever this build's own id is. */
const val STORE_APP_ID = "no1.payamax"

/** The page that links to every store PaX is in; what sharing sends. */
const val WEBSITE_URL = "https://www.pax.no1.ir/"

/** A store PaX is published in, known by the package of its app on the phone. */
enum class AppStore(val installerPackage: String) {
    GooglePlay("com.android.vending"),
    CafeBazaar("com.farsitel.bazaar");

    companion object {
        /** The store whose app installed PaX, or null when PaX came from elsewhere (adb, a file). */
        fun fromInstaller(installerPackage: String?): AppStore? =
            entries.firstOrNull { it.installerPackage == installerPackage }
    }
}

/** One way to open a page: an intent action on [uri], optionally only in the app [packageName]. */
data class LinkTarget(val action: String, val uri: String, val packageName: String? = null)

/**
 * Where to rate and review PaX, best first: the store app's own rating page, then the store's
 * web page. With no known store, the website, which links to all of them.
 */
fun rateTargets(store: AppStore?, appId: String = STORE_APP_ID): List<LinkTarget> = when (store) {
    AppStore.CafeBazaar -> listOf(
        // Bazaar opens its rating and comment form for ACTION_EDIT.
        LinkTarget(Intent.ACTION_EDIT, "bazaar://details?id=$appId", AppStore.CafeBazaar.installerPackage),
        LinkTarget(Intent.ACTION_VIEW, "https://cafebazaar.ir/app/$appId"),
    )
    AppStore.GooglePlay -> listOf(
        LinkTarget(Intent.ACTION_VIEW, "market://details?id=$appId", AppStore.GooglePlay.installerPackage),
        LinkTarget(Intent.ACTION_VIEW, "https://play.google.com/store/apps/details?id=$appId"),
    )
    null -> listOf(LinkTarget(Intent.ACTION_VIEW, "${WEBSITE_URL}#download"))
}

/** The package of the app that installed PaX, or null when unknown. */
fun installerPackageOf(context: Context): String? = try {
    val pm = context.packageManager
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        pm.getInstallSourceInfo(context.packageName).installingPackageName
    } else {
        @Suppress("DEPRECATION")
        pm.getInstallerPackageName(context.packageName)
    }
} catch (_: Exception) {
    null
}

/** The store PaX was installed from, if it was one of [AppStore]. */
fun installedFromStore(context: Context): AppStore? = AppStore.fromInstaller(installerPackageOf(context))

/** Opens the first of [targets] the phone can handle; false when none could be opened. */
fun openFirst(context: Context, targets: List<LinkTarget>): Boolean {
    for (target in targets) {
        val intent = Intent(target.action, Uri.parse(target.uri)).apply {
            target.packageName?.let { setPackage(it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
            return true
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
    }
    return false
}

/** Opens Android's share sheet with [message]. */
fun shareText(context: Context, message: String, chooserTitle: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, message)
    }
    val chooser = Intent.createChooser(send, chooserTitle).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
    }
}
