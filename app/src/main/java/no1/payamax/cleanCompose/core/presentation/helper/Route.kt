package no1.payamax.cleanCompose.core.presentation.helper

import kotlinx.serialization.Serializable
import no1.payamax.contracts.PayamakUsabilityClass

@Serializable
sealed class AppRoute {
    @Serializable
    object SplashRoute : AppRoute()

    @Serializable
    object OnboardingRoute : AppRoute()

    @Serializable
    data class MessagesRoute(val messagesClass: List<PayamakUsabilityClass>) : AppRoute()

    @Serializable
    data class ThreadConversationRoute(
        val address: String,
        val title: String,
        val autoFocusInput: Boolean = false,
        /** The stored conversation to open; if null, the one of [address]. */
        val conversationKey: String? = null
    ) : AppRoute()

    @Serializable
    object ComposeMessageRoute : AppRoute()

    @Serializable
    object SettingsRoute : AppRoute()

    @Serializable
    object RankedOriginsRoute : AppRoute()

}
