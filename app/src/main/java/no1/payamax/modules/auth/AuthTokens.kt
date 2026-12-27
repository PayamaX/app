package no1.payamax.modules.auth

import kotlinx.serialization.Serializable

/** The tokens of the signed-in user. Not a data class, so that they are never printed by accident. */
@Serializable
class AuthTokens(
    val accessToken: String,
    val refreshToken: String?,
    val accessTokenExpiresAtMillis: Long,
)
