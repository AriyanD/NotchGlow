package app.notchglow.service

import android.app.Notification
import android.app.Person
import android.app.KeyguardManager
import android.content.ComponentName
import android.hardware.display.DisplayManager
import android.view.Display
import android.os.Bundle
import android.util.Log
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.notchglow.data.RingSettings
import app.notchglow.util.ServiceHealth

class RingNotificationListener : NotificationListenerService() {
    private data class ActiveNotificationColor(val packageName: String, val color: Int)
    private val activeColorNotifications = LinkedHashMap<String, ActiveNotificationColor>()

    private val recentlyRung = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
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

    override fun onNotificationRemoved(
        sbn: StatusBarNotification,
        rankingMap: NotificationListenerService.RankingMap
    ) {
        activeColorNotifications.remove(sbn.key)
        if (RingSettings(this).splitNotificationColors) {
            val remainingColors = activeColorNotifications.values
                .distinctBy { it.packageName }
                .takeLast(5)
                .map { it.color }
            RingAccessibilityService.instance?.updateNotificationColors(remainingColors)
        }
        super.onNotificationRemoved(sbn, rankingMap)
    }

    private fun handle(sbn: StatusBarNotification) {
        val settings = RingSettings(this)
        if (!settings.enabled) return
        val pkg = sbn.packageName
        if (pkg == packageName || !settings.isAppEnabled(pkg)) return
        val keyguard = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (!keyguard.isKeyguardLocked) return
        // Never replace a visible lock screen with the black ring surface. The
        // black-screen experience is reserved for notifications received while
        // the display is genuinely non-interactive.
        val power = getSystemService(POWER_SERVICE) as android.os.PowerManager
        val display = (getSystemService(DISPLAY_SERVICE) as DisplayManager)
            .getDisplay(Display.DEFAULT_DISPLAY)
        val screenFullyOff = display?.state?.let { it == Display.STATE_OFF } ?: !power.isInteractive
        if (!screenFullyOff && RingAccessibilityService.instance?.hasBlackNotificationSession() != true) return
        val notification = sbn.notification ?: return
        if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        // Extract only sender/title metadata. Never inspect message body text.
        val sender = runCatching { extractSenderName(notification) }.getOrNull()
        if (isDuplicate(sbn, sender)) return
        val color = settings.resolveColor(pkg, notification.color, sender)
        val notificationColors = if (settings.splitNotificationColors) {
            activeColorNotifications[sbn.key] = ActiveNotificationColor(pkg, color)
            while (activeColorNotifications.size > 32) {
                activeColorNotifications.remove(activeColorNotifications.keys.first())
            }
            activeColorNotifications.values
                .distinctBy { it.packageName }
                .takeLast(5)
                .map { it.color }
        } else {
            activeColorNotifications.clear()
            emptyList()
        }
        RingAccessibilityService.dispatch(
            RingRequest(
                color = color,
                sourcePackage = pkg,
                keepUntilUnlock = settings.keepUntilUnlock,
                blinkCycleMs = if (settings.blinkWhileLocked) settings.blinkCycleSeconds * 1000L else 0L,
                notificationColors = notificationColors
            )
        )
    }

    private fun isDuplicate(sbn: StatusBarNotification, sender: String?): Boolean {
        // Notification apps often update one persistent notification key for
        // every new message. Include postTime and sender so an update from a
        // different contact is not mistaken for the same notification.
        val fingerprint = "${sbn.key}|${sbn.postTime}|${sender.orEmpty()}"
        return recentlyRung.put(fingerprint, sbn.postTime) != null
    }

    @Suppress("DEPRECATION")
    private fun extractSenderName(notification: Notification): String? {
        val extras = notification.extras ?: return null
        val messages = runCatching {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        }.getOrNull()
        messages?.asSequence()
            ?.filterIsInstance<Bundle>()
            ?.mapNotNull { message ->
                val personName = runCatching {
                    (message.getParcelable("sender_person") as? Person)?.name?.toString()
                }.getOrNull()?.takeIf(String::isNotBlank)
                personName ?: runCatching {
                    message.getCharSequence("sender")?.toString()
                }.getOrNull()?.takeIf(String::isNotBlank)
            }
            ?.lastOrNull()
            ?.let { return it.trim() }

        return sequenceOf(
            extras.getCharSequence(Notification.EXTRA_TITLE),
            extras.getCharSequence(Notification.EXTRA_TITLE_BIG)
        ).mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotBlank) }
            .firstOrNull()
    }
    companion object {
        private const val TAG = "NotchGlow"
        @Volatile var connected = false
    }
}
