package com.anasexpenses.budget.notifications.capture

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CapturedNotificationStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = CapturedNotificationStore(File(tmp.root, "captured.tsv"))

    private fun entry(at: Long, title: String = "Order confirmed", text: String = "Your order is on its way") =
        CapturedNotification(at, "com.talabat", "general", title, text)

    @Test
    fun readAll_noFile_returnsEmpty() {
        assertTrue(store().readAll().isEmpty())
    }

    @Test
    fun append_roundTripsTabsNewlinesBackslashesAndArabic() {
        val s = store()
        val tricky = entry(1L, title = "طلبك من مطعم\tهاشم", text = "line one\nline two \\ end")

        s.append(tricky)

        assertEquals(listOf(tricky), s.readAll())
    }

    @Test
    fun append_sameContentAsPrevious_isSkipped() {
        val s = store()

        s.append(entry(1L))
        s.append(entry(2L))
        s.append(entry(3L, text = "Delivered"))
        s.append(entry(4L))

        assertEquals(listOf(1L, 3L, 4L), s.readAll().map { it.postedAtMillis })
    }

    @Test
    fun append_beyondCap_keepsNewest() {
        val s = store()
        val total = CapturedNotificationStore.MAX_ENTRIES + 5

        for (i in 1..total) s.append(entry(i.toLong(), text = "update $i"))

        val all = s.readAll()
        assertEquals(CapturedNotificationStore.MAX_ENTRIES, all.size)
        assertEquals(total.toLong(), all.last().postedAtMillis)
        assertEquals(6L, all.first().postedAtMillis)
    }

    @Test
    fun clear_removesEverything() {
        val s = store()
        s.append(entry(1L))

        s.clear()

        assertTrue(s.readAll().isEmpty())
    }
}
