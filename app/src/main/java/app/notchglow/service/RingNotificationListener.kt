package app.notchglow.service

import android.app.Notification
import android.app.Person
import android.app.KeyguardManager
import android.content.ComponentName
import android.os.Bundle
import android.telecom.TelecomManager
import android.os.PowerManager
import android.util.Log
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.notchglow.data.RingSettings
import app.notchglow.data.PixelArtMode
import app.notchglow.util.ServiceHealth

class RingNotificationListener : NotificationListenerService() {
    private data class ActiveNotificationColor(val packageName: String, val color: Int)
    private val activeColorNotifications = LinkedHashMap<String, ActiveNotificationColor>()

    // Keys of ringing-call / alarm notifications (from any app, e.g. WhatsApp calls) that are
    // currently posted. While one exists the screen belongs to it and no ring is drawn.
    private val activeCallKeys = HashSet<String>()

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
        activeCallKeys.clear()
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
        activeCallKeys.remove(sbn.key)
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
        // Capture the display state first, before anything (including our own wake)
        // can change it. The light is meant for a sleeping display only.
        val screenOffAtPost = !(getSystemService(POWER_SERVICE) as PowerManager).isInteractive
        val settings = RingSettings(this)
        val pkg = sbn.packageName
        if (pkg == packageName) return
        val notification = sbn.notification ?: return
        // An incoming call or alarm (WhatsApp, Telegram, Clock, Phone, ...) must always get the
        // real lock screen so it can be answered: remove any ring/black overlay already showing
        // and stay out of the way until that notification is gone. This runs before the
        // per-app switches on purpose, so it also protects apps whose ring stays enabled.
        if (settings.skipAlarmsAndCalls && isCallOrAlarm(notification, pkg)) {
            activeCallKeys.add(sbn.key)
            RingAccessibilityService.yieldToCall()
            return
        }
        if (settings.skipAlarmsAndCalls && activeCallKeys.isNotEmpty()) return
        // Per-app switches are honoured for the ring and for Pixel Art independently.
        val ringWanted = settings.enabled && settings.isAppEnabled(pkg)
        val pixelWanted = settings.pixelArtMode != PixelArtMode.OFF && settings.isAppPixelArtEnabled(pkg)
        if (!ringWanted && !pixelWanted) return
        val keyguard = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (!keyguard.isKeyguardLocked) return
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
                notificationColors = notificationColors,
                senderName = sender,
                screenOffAtPost = screenOffAtPost,
            )
        )
    }

    /**
     * Ringing call or alarm: Android category CALL/ALARM, any notification carrying a
     * full-screen intent (how phone apps and VoIP apps present an incoming call or alarm), or a
     * notification from the dialer / in-call / clock apps.
     *
     * Do Not Disturb, sleep and bedtime modes silence a call or alarm, and the system then drops
     * the ongoing/insistent flags this check used to rely on. The full-screen intent is kept, so
     * it is what identifies the notification in that case.
     */
    private fun isCallOrAlarm(n: Notification, pkg: String): Boolean {
        if (n.category == Notification.CATEGORY_CALL || n.category == Notification.CATEGORY_ALARM) return true
        if (n.fullScreenIntent != null) return true
        val fromCallOrClockApp = pkg in CALL_AND_CLOCK_PACKAGES || pkg == defaultDialerPackage()
        return fromCallOrClockApp && n.category != CATEGORY_MISSED_CALL && n.category != Notification.CATEGORY_MESSAGE
    }

    private fun defaultDialerPackage(): String? =
        runCatching { (getSystemService(TELECOM_SERVICE) as TelecomManager).defaultDialerPackage }.getOrNull()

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
        private const val CATEGORY_MISSED_CALL = "missed_call"
        private val CALL_AND_CLOCK_PACKAGES = setOf(
            "com.android.incallui", "com.android.server.telecom", "com.android.phone",
            "com.android.dialer", "com.google.android.dialer",
            "com.samsung.android.incallui", "com.samsung.android.dialer",
            "com.android.deskclock", "com.google.android.deskclock", "com.sec.android.app.clockpackage",
            "com.oneplus.deskclock", "com.coloros.alarmclock", "com.huawei.deskclock"
        )
        @Volatile var connected = false
    }
}
