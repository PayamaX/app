package no1.payamax.utils

/** One way to open a page: an intent action on [uri], optionally only in the app [packageName]. */
data class LinkTarget(val action: String, val uri: String, val packageName: String? = null)