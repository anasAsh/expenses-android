package com.anasexpenses.budget.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsMessage
import androidx.test.core.app.ApplicationProvider
import com.anasexpenses.budget.data.IncomingSms
import com.anasexpenses.budget.data.TransactionRepository
import dagger.hilt.android.EntryPointAccessors
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * JVM tests for [SmsTransactionReceiver]. The receiver pulls dependencies via
 * [EntryPointAccessors.fromApplication], which we mock statically — same
 * pattern as `DailyBudgetWorkerTest`. PDU parsing is stubbed via
 * [SmsMessage.createFromPdu]; Robolectric's real
 * [Telephony.Sms.Intents.getMessagesFromIntent] then materializes our mocks.
 *
 * Contract verified:
 *   1. Non-SMS_RECEIVED actions short-circuit before touching deps.
 *   2. Multipart SMS bodies are concatenated and forwarded to the repository.
 *   3. Intents without `pdus` still invoke ingest with an empty list.
 *   4. Repository errors are swallowed (no propagation out of onReceive).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = android.app.Application::class)
class SmsTransactionReceiverTest {

    private lateinit var context: Context
    private lateinit var repo: TransactionRepository
    private lateinit var entryPoint: SmsReceiverEntryPoint
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()

        repo = mockk(relaxed = true)
        scope = CoroutineScope(UnconfinedTestDispatcher())

        entryPoint = mockk(relaxed = true)
        every { entryPoint.transactionRepository() } returns repo
        every { entryPoint.applicationScope() } returns scope
        every { entryPoint.ioDispatcher() } returns Dispatchers.Unconfined

        mockkStatic(EntryPointAccessors::class)
        every {
            EntryPointAccessors.fromApplication(any<Context>(), SmsReceiverEntryPoint::class.java)
        } returns entryPoint

        mockkStatic(SmsMessage::class)
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private fun smsMessageWithBody(body: String?): SmsMessage {
        val msg = mockk<SmsMessage>()
        every { msg.messageBody } returns body
        every { msg.timestampMillis } returns SENT_AT
        return msg
    }

    private fun intentWithBodies(vararg bodies: String?): Intent {
        val intent = Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
        val pdus: Array<Any?> = Array(bodies.size) { i -> byteArrayOf(i.toByte()) }
        intent.putExtra("pdus", pdus)
        intent.putExtra("format", "3gpp")
        bodies.forEachIndexed { i, body ->
            val msg = body?.let { smsMessageWithBody(it) }
            every { SmsMessage.createFromPdu(pdus[i] as ByteArray, "3gpp") } returns msg
        }
        return intent
    }

    /**
     * Robolectric's [BroadcastReceiver.goAsync] returns null outside a real
     * broadcast — production calls `.finish()` on the result in a `finally`
     * block, which would NPE. Spy the receiver and stub goAsync to return a
     * relaxed PendingResult so the coroutine completes cleanly.
     */
    private fun newReceiver(): SmsTransactionReceiver {
        val receiver = spyk(SmsTransactionReceiver())
        val pending = mockk<BroadcastReceiver.PendingResult>(relaxed = true)
        every { receiver.goAsync() } returns pending
        return receiver
    }

    @Test
    fun onReceive_wrongAction_doesNotInvokeRepository() = runTest {
        val intent = Intent("android.intent.action.BOOT_COMPLETED")

        newReceiver().onReceive(context, intent)

        verify(exactly = 0) {
            EntryPointAccessors.fromApplication(any<Context>(), SmsReceiverEntryPoint::class.java)
        }
        coVerify(exactly = 0) { repo.ingestSms(any()) }
    }

    @Test
    fun onReceive_smsReceivedAction_forwardsConcatenatedBodyToRepository() = runTest {
        val part1 = "تم قيد حركة سحب بمبلغ 100.000 JOD من حسابكم 100*1234 "
        val part2 = "لدى ATM AMMAN بتاريخ 04/04/2026 الساعة 13:52"
        val intent = intentWithBodies(part1, part2)

        newReceiver().onReceive(context, intent)

        // SENT_AT is far from "now", so the receiver drops it rather than trust a bad SMSC clock.
        coVerify(exactly = 1) { repo.ingestSms(listOf(IncomingSms(part1 + part2, null))) }
    }

    @Test
    fun onReceive_smsReceivedActionWithoutPdus_invokesRepoWithEmptyList() = runTest {
        // The current code path always calls ingestSms, even with empty input.
        // Pin that behavior so a refactor that adds short-circuit gating is intentional.
        val intent = Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)

        newReceiver().onReceive(context, intent)

        coVerify(exactly = 1) { repo.ingestSms(emptyList()) }
    }

    @Test
    fun onReceive_repositoryThrows_isCaughtAndDoesNotPropagate() = runTest {
        val intent = intentWithBodies("anything")
        coEvery { repo.ingestSms(any()) } throws RuntimeException("boom")

        // Must not throw — the receiver swallows ingest errors after logging.
        newReceiver().onReceive(context, intent)

        coVerify(exactly = 1) { repo.ingestSms(listOf(IncomingSms("anything", null))) }
    }

    private companion object {
        /** 2026-04-04T10:52:00Z — a fixed service-centre timestamp for mocked messages. */
        const val SENT_AT = 1_775_299_920_000L
    }
}
