package app.notchglow.service

import android.app.Notification
import android.app.Person
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.notchglow.data.RingSettings

class RingNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val settings = RingSettings(this)
        if (!settings.enabled) return
        val pkg = sbn.packageName
        if (pkg == packageName || !settings.isAppEnabled(pkg)) return
        val notification = sbn.notification
        if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        // Prefer the sender attached to a MessagingStyle message. For apps that
        // expose no sender metadata, use the notification title as a best-effort
        // contact label; message body text is never read or stored.
        val sender = extractSenderName(notification)
        val color = settings.resolveColor(pkg, notification.color, sender)
        RingAccessibilityService.instance?.showRing(
            color = color,
            sourcePackage = pkg,
            keepUntilUnlock = settings.keepUntilUnlock,
            blinkCycleMs = if (settings.blinkWhileLocked) settings.blinkCycleSeconds * 1000L else 0L
        )
    }

    @Suppress("DEPRECATION")
    private fun extractSenderName(notification: Notification): String? {
        val extras = notification.extras ?: return null
        val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        messages?.asSequence()
            ?.filterIsInstance<Bundle>()
            ?.mapNotNull { message ->
                val person = message.getParcelable("sender_person") as? Person
                person?.name?.toString()?.takeIf { it.isNotBlank() }
                    ?: message.getCharSequence("sender")?.toString()?.takeIf { it.isNotBlank() }
            }
            ?.lastOrNull()
            ?.let { return it.trim() }

        return extras.getCharSequence(Notification.EXTRA_TITLE)
            ?.toString()
            ?.takeIf { it.isNotBlank() }
            ?.trim()
    }
}
