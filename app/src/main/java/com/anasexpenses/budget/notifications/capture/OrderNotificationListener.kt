package com.anasexpenses.budget.notifications.capture

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.anasexpenses.budget.util.BudgetLog
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Records notifications posted by [WATCHED_PACKAGES] into [CapturedNotificationStore].
 *
 * The bank SMS for a delivery-app order names only the app ("Talabat"), not the store, so the
 * category can't be inferred from it. This listener collects what the app's own notifications
 * say so that matching can be designed against real text. It reads nothing from other apps and
 * only runs once the user grants notification access in system settings.
 */
@AndroidEntryPoint
class OrderNotificationListener : NotificationListenerService() {

    @Inject
    lateinit var store: CapturedNotificationStore

    /** Picks up anything already showing, including what arrived while the listener was down. */
    override fun onListenerConnected() {
        val active = try {
            activeNotifications
        } catch (e: Exception) {
            null
        }
        active?.sortedBy { it.postTime }?.forEach { capture(it) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        capture(sbn)
    }

    private fun capture(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName !in WATCHED_PACKAGES) return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        // Prefer the expanded text: the collapsed line is often truncated.
        val text = (
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)
            )?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        try {
            store.append(
                CapturedNotification(
                    postedAtMillis = sbn.postTime,
                    packageName = sbn.packageName,
                    channelId = sbn.notification.channelId.orEmpty(),
                    title = title,
                    text = text,
                ),
            )
        } catch (e: Exception) {
            BudgetLog.v { "notification capture failed: ${e.javaClass.simpleName}" }
        }
    }

    companion object {
        val WATCHED_PACKAGES: Set<String> = setOf("com.talabat")

        /** Whether the user has granted this app notification access. */
        fun isAccessGranted(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ).orEmpty()
            val me = ComponentName(context, OrderNotificationListener::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
