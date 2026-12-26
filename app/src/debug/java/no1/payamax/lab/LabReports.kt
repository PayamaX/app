package no1.payamax.lab

import no1.payamax.api.infrastructure.Serializer
import no1.payamax.api.models.PagedModelPayamakReportProtectedPortable
import no1.payamax.api.models.PayamakReportProtectedPortable
import no1.payamax.config.PaxConfig
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.contracts.Usability
import no1.payamax.utils.originOf
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * The admin's endpoint for reports. The generated client only covers the public API, but it does have
 * the models of this one.
 */
class LabReportsApi(apiUrl: String, private val http: OkHttpClient) {
    private val reports = "${apiUrl.trimEnd('/')}/v1/protected/payamak-reports".toHttpUrl()

    /** Blocking. Pages count from 0, newest reports first. */
    fun flagged(page: Int, accessToken: String): PagedModelPayamakReportProtectedPortable {
        val url = reports.newBuilder()
            .addQueryParameter("flagged", "true")
            .addQueryParameter("page", "$page")
            .addQueryParameter("size", "$PAGE_SIZE")
            .addQueryParameter("sort", "id,desc")
            .build()
        val request = Request.Builder().url(url)
            .header("client", PaxConfig.API_CLIENT)
            .header("Authorization", "Bearer $accessToken")
            .build()
        return Serializer.gson.fromJson(http.fetch(request), PagedModelPayamakReportProtectedPortable::class.java)
    }

    private companion object {
        const val PAGE_SIZE = 50
    }
}

/** A report and what this phone's rules make of its message. */
data class LabResult(
    val report: PayamakReportProtectedPortable,
    val usability: Usability,
    /** The final rate is the user's own ranking of the sender rather than the rules' average. */
    val userOverride: Boolean,
) {
    /** The reviewer's decision or, before there is one, the reporter's opinion. */
    val humanClass: PayamakUsabilityClass? =
        usabilityClassOf(report.decidedDiagnostics?.value ?: report.expectedDiagnostics?.value)

    val matchesHuman: Boolean? = humanClass?.let { it == usability.clazz }
}

fun runRules(
    report: PayamakReportProtectedPortable,
    engine: PayamakUsabilityProcessorContract,
    hasUserOverride: (Payamak) -> Boolean,
): LabResult {
    val payamak = report.toPayamak()
    return LabResult(report, engine.detect(payamak), hasUserOverride(payamak))
}

/** The reported message as the rules see it. The reporter's contacts are unknown, and so is a body not shared. */
internal fun PayamakReportProtectedPortable.toPayamak(): Payamak {
    val address = origin.orEmpty()
    return Payamak(
        id = identifier ?: 0,
        received = 0,
        origin = originOf(address, contact = null),
        body = body.orEmpty(),
        address = address,
    )
}

/** The app's name for one of the API's diagnostics, which calls usable messages "Useful". */
internal fun usabilityClassOf(diagnostics: String?): PayamakUsabilityClass? = when (diagnostics) {
    "Important" -> PayamakUsabilityClass.Important
    "Useful" -> PayamakUsabilityClass.Usable
    "Unknown" -> PayamakUsabilityClass.Unknown
    "Spam" -> PayamakUsabilityClass.Spam
    else -> null
}
