package app.notchglow.service

import android.app.Notification
import android.app.Person
import android.app.KeyguardManager
import android.content.ComponentName
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.notchglow.data.RingSettings
import app.notchglow.util.ServiceHealth

class RingNotificationListener : NotificationListenerService() {
    private val recentlyRung = object : LinkedHashMap<String, Long>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 64
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        runCatching { ServiceHealth.ensureAccessibilityEnabled(this) }
    }

    override fun onListenerDisconnected() {
        connected = false
        super.onListenerDisconnected()
        runCatching { NotificationListenerService.requestRebind(ComponentName(this, RingNotificationListener::class.java)) }
            .onFailure { Log.w(TAG, "requestRebind failed", it) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            handle(sbn)
        } catch (t: Throwable) {
            Log.e(TAG, "onNotificationPosted failed", t)
        }
    }

    private fun handle(sbn: StatusBarNotification) {
        val settings = RingSettings(this)
        if (!settings.enabled) return
        val pkg = sbn.packageName
        if (pkg == packageName || !settings.isAppEnabled(pkg)) return
        val keyguard = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (!keyguard.isKeyguardLocked) return
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (isDuplicate(sbn.key, notification)) return

        // Prefer the sender attached to a MessagingStyle message. For apps that
        // expose no sender metadata, use the notification title as a best-effort
        // contact label; message body text is never read or stored.
        val sender = runCatching { extractSenderName(notification) }.getOrNull()
        val color = settings.resolveColor(pkg, notification.color, sender)
        RingAccessibilityService.dispatch(
            RingRequest(
                color = color,
                sourcePackage = pkg,
                keepUntilUnlock = settings.keepUntilUnlock,
                blinkCycleMs = if (settings.blinkWhileLocked) settings.blinkCycleSeconds * 1000L else 0L
            )
        )
    }

    private fun isDuplicate(key: String, notification: Notification): Boolean {
        val now = SystemClock.elapsedRealtime()
        val last = recentlyRung.put(key, now) ?: return false
        if (now - last < DEDUPE_WINDOW_MS) return true
        return notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0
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
    companion object {
        private const val TAG = "NotchGlow"
        private const val DEDUPE_WINDOW_MS = 2_000L
        @Volatile var connected = false
    }
}
