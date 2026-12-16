package com.anasexpenses.budget.notifications.capture

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** One notification seen from a watched app. Text fields are as posted, untrimmed of meaning. */
data class CapturedNotification(
    val postedAtMillis: Long,
    val packageName: String,
    val channelId: String,
    val title: String,
    val text: String,
)

/**
 * On-device log of notifications from watched merchant apps (see [OrderNotificationListener]).
 *
 * Exploratory: it exists to learn what order notifications say before any matching against
 * transactions is built. Kept in a small capped file rather than Room so it needs no schema
 * change and can be dropped without a migration. Never leaves the device.
 */
@Singleton
class CapturedNotificationStore internal constructor(private val file: File) {

    @Inject
    constructor(@ApplicationContext context: Context) : this(File(context.filesDir, FILE_NAME))

    /** Appends [entry] unless it repeats the previous one (apps re-post unchanged updates). */
    @Synchronized
    fun append(entry: CapturedNotification) {
        val entries = readAll()
        val last = entries.lastOrNull()
        if (last != null && last.sameContentAs(entry)) return
        val kept = (entries + entry).takeLast(MAX_ENTRIES)
        file.writeText(kept.joinToString(separator = "") { it.toLine() + "\n" })
    }

    /** Oldest first. Unreadable lines are skipped. */
    @Synchronized
    fun readAll(): List<CapturedNotification> {
        if (!file.exists()) return emptyList()
        return file.readLines().mapNotNull { parseLine(it) }
    }

    @Synchronized
    fun clear() {
        file.delete()
    }

    private fun CapturedNotification.sameContentAs(other: CapturedNotification): Boolean =
        packageName == other.packageName && channelId == other.channelId &&
            title == other.title && text == other.text

    private fun CapturedNotification.toLine(): String =
        listOf(postedAtMillis.toString(), packageName, channelId, title, text)
            .joinToString(FIELD_SEPARATOR) { escape(it) }

    private fun parseLine(line: String): CapturedNotification? {
        val parts = line.split(FIELD_SEPARATOR)
        if (parts.size != 5) return null
        val postedAt = parts[0].toLongOrNull() ?: return null
        return CapturedNotification(
            postedAtMillis = postedAt,
            packageName = unescape(parts[1]),
            channelId = unescape(parts[2]),
            title = unescape(parts[3]),
            text = unescape(parts[4]),
        )
    }

    private fun escape(value: String): String =
        value.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "")

    private fun unescape(value: String): String {
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    else -> out.append(value[i + 1])
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    companion object {
        const val MAX_ENTRIES = 200
        private const val FILE_NAME = "captured_notifications.tsv"
        private const val FIELD_SEPARATOR = "\t"
    }
}
