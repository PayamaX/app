package no1.payamax.lab

import no1.payamax.api.admin.apis.PayamakReportsProtectedV1ControllerApi
import no1.payamax.api.admin.infrastructure.ClientError
import no1.payamax.api.admin.infrastructure.ClientException
import no1.payamax.api.admin.infrastructure.ServerError
import no1.payamax.api.admin.infrastructure.ServerException
import no1.payamax.api.admin.models.PagedModelPayamakReportProtectedPortable
import no1.payamax.api.admin.models.PayamakReportProtectedPortable
import no1.payamax.config.PaxConfig
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.PayamakUsabilityProcessorContract
import no1.payamax.contracts.Usability
import no1.payamax.utils.originOf
import okhttp3.OkHttpClient

/** The admin's reports, through the generated client of the protected API. */
class LabReportsApi(private val apiUrl: String, private val http: OkHttpClient) {
    /** Blocking. Pages count from 0, newest reports first. Throws [LabHttpException] if the server refuses. */
    fun flagged(page: Int, accessToken: String): PagedModelPayamakReportProtectedPortable {
        val reports = PayamakReportsProtectedV1ControllerApi(apiUrl, http)
        // Set on this instance, as the generated client's own token is shared by the whole app.
        reports.accessTokenProvider = { accessToken }
        return try {
            reports.getProtectedPayamakReports(
                client = PaxConfig.API_CLIENT,
                page = page,
                size = PAGE_SIZE,
                sort = listOf("id,desc"),
                flagged = true,
            )
        } catch (e: ClientException) {
            throw LabHttpException(e.statusCode, detailOf((e.response as? ClientError<*>)?.body))
        } catch (e: ServerException) {
            throw LabHttpException(e.statusCode, detailOf((e.response as? ServerError<*>)?.body))
        }
    }

    private fun detailOf(body: Any?): String = body?.toString().orEmpty().take(300)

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
