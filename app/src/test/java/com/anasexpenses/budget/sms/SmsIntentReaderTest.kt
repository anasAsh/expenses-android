package com.anasexpenses.budget.sms

import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsMessage
import com.anasexpenses.budget.data.IncomingSms
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Behavior tests for [SmsIntentReader]. Building real PDU bytes is fragile, so
 * we stub [SmsMessage.createFromPdu]; Robolectric's real
 * [Telephony.Sms.Intents.getMessagesFromIntent] reads the intent's `pdus`
 * extra and calls our stubbed factory to materialize each message. We assert
 * the reader's contract: multipart bodies are concatenated in order;
 * empty/blank inputs return an empty list; null parts are tolerated.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = android.app.Application::class)
class SmsIntentReaderTest {

    @Before
    fun setUp() {
        mockkStatic(SmsMessage::class)
    }

    @After
    fun tearDown() {
        unmockkStatic(SmsMessage::class)
    }

    private fun smsMessageWithBody(body: String?): SmsMessage {
        val msg = mockk<SmsMessage>()
        every { msg.messageBody } returns body
        every { msg.timestampMillis } returns SENT_AT
        return msg
    }

    /**
     * Builds an SMS_RECEIVED intent whose `pdus` extra has one byte[] per body,
     * with each byte[i] stubbed to deserialize back to the corresponding mocked
     * SmsMessage. `format=3gpp` matches the [SmsMessage.createFromPdu] overload
     * used by [Telephony.Sms.Intents.getMessagesFromIntent].
     */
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

    @Test
    fun messagesFrom_carriesFirstPartTimestamp() {
        val intent = intentWithBodies("part one ", "part two")

        val result = SmsIntentReader.messagesFrom(intent, nowMillis = SENT_AT + 5_000L)

        assertEquals(listOf(IncomingSms("part one part two", SENT_AT)), result)
    }

    @Test
    fun messagesFrom_timestampFarFromNow_isDropped() {
        val intent = intentWithBodies("body")

        val result = SmsIntentReader.messagesFrom(intent, nowMillis = SENT_AT + 3 * 24 * 3_600_000L)

        assertEquals(listOf(IncomingSms("body", null)), result)
    }

    @Test
    fun bodiesFrom_intentWithoutPdus_returnsEmptyList() {
        val intent = Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)

        val result = SmsIntentReader.bodiesFrom(intent)

        assertTrue(result.isEmpty())
    }

    @Test
    fun bodiesFrom_emptyPdusArray_returnsEmptyList() {
        val intent = Intent(Telephony.Sms.Intents.SMS_RECEIVED_ACTION)
        intent.putExtra("pdus", arrayOfNulls<Any>(0))
        intent.putExtra("format", "3gpp")

        val result = SmsIntentReader.bodiesFrom(intent)

        assertTrue(result.isEmpty())
    }

    @Test
    fun bodiesFrom_singlePduSms_returnsOneBodyEqualToText() {
        val body = "A Trx using Card XXXX4259 from Talabat for JOD 12.410"
        val intent = intentWithBodies(body)

        val result = SmsIntentReader.bodiesFrom(intent)

        assertEquals(1, result.size)
        assertEquals(body, result[0])
    }

    @Test
    fun bodiesFrom_multipartArabicSms_concatenatesPartsInOrder() {
        // Regression: Arabic UCS-2 SMS caps at ~70 chars/part. Pre-fix bug
        // delivered each PDU fragment to the parser separately and they all failed.
        val part1 = "تم قيد حركة سحب بمبلغ 100.000 JOD من حسابكم 100*1234 لدى "
        val part2 = "ATM AMMAN بتاريخ 04/04/2026 الساعة 13:52"
        val intent = intentWithBodies(part1, part2)

        val result = SmsIntentReader.bodiesFrom(intent)

        assertEquals(1, result.size)
        assertEquals(part1 + part2, result[0])
    }

    @Test
    fun bodiesFrom_partWithNullBody_isTreatedAsEmptyWithoutCrash() {
        val intent = intentWithBodies("hello ", null, "world")

        val result = SmsIntentReader.bodiesFrom(intent)

        assertEquals(1, result.size)
        assertEquals("hello world", result[0])
    }

    @Test
    fun bodiesFrom_allPartsBlank_returnsEmptyListAfterTrim() {
        val intent = intentWithBodies("   ", "", null)

        val result = SmsIntentReader.bodiesFrom(intent)

        assertTrue(result.isEmpty())
    }

    private companion object {
        const val SENT_AT = 1_775_299_920_000L
    }
}
