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
    data class ConversationRoute(
        val key: String,
        val title: String,
        val autoFocusInput: Boolean = false,
        /** The number as it was typed or received, for a conversation that may have no stored messages yet. */
        val number: String? = null
    ) : AppRoute()

    @Serializable
    object ComposeMessageRoute : AppRoute()

    @Serializable
    object SettingsRoute : AppRoute()

    @Serializable
    object RankedOriginsRoute : AppRoute()

}
