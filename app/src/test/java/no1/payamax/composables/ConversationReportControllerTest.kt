package no1.payamax.composables

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.runBlocking
import no1.payamax.contracts.Origin
import no1.payamax.contracts.Payamak
import no1.payamax.contracts.PayamakUsabilityClass
import no1.payamax.contracts.Usability
import no1.payamax.contracts.UsabilityRate
import no1.payamax.model.ProcessedPayamakModel
import no1.payamax.model.ReviewableProcessedPayamak
import no1.payamax.modules.auth.SignInResult
import no1.payamax.modules.report.PayamakReportContract
import no1.payamax.modules.report.PayamakReportSubmissionItem
import no1.payamax.modules.report.ReportSubmissionResult
import no1.payamax.modules.report.SavedPayamakReport
import no1.payamax.modules.report.UsableInfoSharingOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationReportControllerTest {

    /** Accepts reports once [isSignedIn]. */
    private class FakeReportService(var isSignedIn: Boolean = false) : PayamakReportContract {
        class Accepted(
            val items: List<PayamakReportSubmissionItem>,
            val allowAllSpamInfo: Boolean,
            val sharing: UsableInfoSharingOption,
        )

        val accepted = mutableListOf<Accepted>()

        override suspend fun savedReportsByPayamakId() = emptyMap<Long, SavedPayamakReport>()

        override suspend fun submitBatchReport(
            items: List<PayamakReportSubmissionItem>,
            allowAllSpamInfo: Boolean,
            usableInfoSharingOption: UsableInfoSharingOption,
        ): ReportSubmissionResult {
            if (!isSignedIn) return ReportSubmissionResult.SignInRequired
            accepted += Accepted(items, allowAllSpamInfo, usableInfoSharingOption)
            return ReportSubmissionResult.Success(items.size)
        }
    }

    private val service = FakeReportService()

    private fun candidate(key: String, id: Long) = ReportCandidate(
        key,
        ReviewableProcessedPayamak(
            pp = ProcessedPayamakModel(
                id,
                Payamak(id = id, received = 1732111222000L, origin = Origin(null, key, null), body = "Body $id"),
                Usability(PayamakUsabilityClass.Spam, UsabilityRate(0.1), emptyList()),
            ),
            selected = false,
        ),
    )

    private val candidates = listOf(candidate("BANK", 1), candidate("SHOP", 2))

    /** A controller whose report of BANK, with an opinion and a comment, needs sign-in. */
    private suspend fun waitingController(savedState: SavedStateHandle = SavedStateHandle()) =
        ConversationReportController(service, savedState).apply {
            start("BANK")
            opinions[1] = PayamakUsabilityClass.Important
            comments[1] = "my bank"
            allowAllSpamInfo = false
            usableSharingOption = UsableInfoSharingOption.FULL
            isConfirming = true
            submit(candidates)
        }

    private fun assertInputKept(controller: ConversationReportController) {
        assertTrue(controller.isActive)
        assertTrue(controller.isConfirming)
        assertFalse(controller.isSubmitting)
        assertEquals(setOf("BANK"), controller.selectedKeys.keys.toSet())
        assertEquals(PayamakUsabilityClass.Important, controller.opinions[1])
        assertEquals("my bank", controller.comments[1])
        assertFalse(controller.allowAllSpamInfo)
        assertEquals(UsableInfoSharingOption.FULL, controller.usableSharingOption)
    }

    private fun assertBankReported() {
        val report = service.accepted.single()
        val item = report.items.single()
        assertEquals(1L, item.message.pp.id)
        assertEquals(PayamakUsabilityClass.Important, item.userOpinion)
        assertEquals("my bank", item.userComment)
        assertFalse(report.allowAllSpamInfo)
        assertEquals(UsableInfoSharingOption.FULL, report.sharing)
    }

    @Test
    fun `when nobody is signed in, then submitting asks for sign-in and stays in report mode`() = runBlocking {
        // Arrange
        val controller = ConversationReportController(service, SavedStateHandle())
        controller.start("BANK")

        // Act
        controller.submit(candidates)

        // Assert
        assertTrue(controller.isSignInNeeded)
        assertTrue(controller.isActive)
        assertNull(controller.notice)
    }

    @Test
    fun `when the user signs in, then the same report is sent once and report mode ends`() = runBlocking {
        // Arrange
        val controller = waitingController()
        controller.onSignInOpened()
        service.isSignedIn = true

        // Act
        controller.onSignInFinished(SignInResult.SignedIn)

        // Assert
        assertBankReported()
        assertEquals(ReportNotice.Submitted(ReportSubmissionResult.Success(1)), controller.notice)
        assertFalse(controller.isActive)
        assertFalse(controller.isConfirming)
        assertFalse(controller.isSubmitting)
        assertTrue(1L in controller.reportedPayamakIds)
    }

    @Test
    fun `when sign-in is cancelled, then the input is kept and the user is told`() = runBlocking {
        // Arrange
        val controller = waitingController()
        controller.onSignInOpened()

        // Act
        controller.onSignInFinished(SignInResult.Cancelled)

        // Assert
        assertInputKept(controller)
        assertEquals(ReportNotice.SignInCancelled, controller.notice)
        assertEquals(0, service.accepted.size)
    }

    @Test
    fun `when sign-in fails, then the input is kept and submitting again can still work`() = runBlocking {
        // Arrange
        val controller = waitingController()
        controller.onSignInFinished(SignInResult.Failed)
        val noticeOfFailure = controller.notice
        assertInputKept(controller)
        service.isSignedIn = true

        // Act
        controller.submit(candidates)

        // Assert
        assertEquals(ReportNotice.SignInFailed, noticeOfFailure)
        assertBankReported()
    }

    @Test
    fun `when sign-in is required again right after signing in, then the browser is not opened again`() = runBlocking {
        // Arrange
        val controller = waitingController()
        controller.onSignInOpened()

        // Act
        controller.onSignInFinished(SignInResult.SignedIn)

        // Assert
        assertFalse(controller.isSignInNeeded)
        assertInputKept(controller)
        assertEquals(ReportNotice.SignInFailed, controller.notice)
    }

    @Test
    fun `when the user stopped waiting, then a late sign-in does not send the report`() = runBlocking {
        // Arrange
        val controller = waitingController()
        controller.onSignInOpened()
        controller.dismiss()
        service.isSignedIn = true

        // Act
        controller.onSignInFinished(SignInResult.SignedIn)

        // Assert
        assertEquals(0, service.accepted.size)
        assertEquals("my bank", controller.comments[1])
    }

    @Test
    fun `when Android closed the app during sign-in, then the report continues once messages are loaded`() = runBlocking {
        // Arrange
        val savedState = SavedStateHandle()
        waitingController(savedState).onSignInOpened()
        service.isSignedIn = true
        val restarted = ConversationReportController(service, savedState)

        // Act
        restarted.onSignInFinished(SignInResult.SignedIn)
        val isWaitingForMessages = restarted.isRestoredReportReady
        restarted.resumeRestored(candidates)

        // Assert
        assertTrue(isWaitingForMessages)
        assertBankReported()
        assertFalse(restarted.isActive)
        assertFalse(ConversationReportController(service, savedState).isActive)
    }

    @Test
    fun `when a newer message replaced the reported one after a restart, then the user submits again`() = runBlocking {
        // Arrange
        val savedState = SavedStateHandle()
        waitingController(savedState).onSignInOpened()
        service.isSignedIn = true
        val restarted = ConversationReportController(service, savedState)
        restarted.onSignInFinished(SignInResult.SignedIn)

        // Act
        restarted.resumeRestored(listOf(candidate("BANK", 3), candidate("SHOP", 2)))

        // Assert
        assertEquals(0, service.accepted.size)
        assertInputKept(restarted)
        assertEquals(ReportNotice.SubmitAgain, restarted.notice)
    }
}
