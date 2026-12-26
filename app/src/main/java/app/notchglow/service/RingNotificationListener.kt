package app.notchglow.service

import android.app.Notification
import android.app.Person
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.ComponentName
import android.os.Bundle
import android.telecom.TelecomManager
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.notchglow.data.RingSettings
import app.notchglow.data.PixelArtMode
import app.notchglow.ring.ColorSource
import app.notchglow.ring.sharedPalette
import app.notchglow.util.ServiceHealth

class RingNotificationListener : NotificationListenerService() {
    private data class ActiveNotificationColor(val source: ColorSource, val addedAt: Long)
    private val activeColorNotifications = LinkedHashMap<String, ActiveNotificationColor>()

    /** Notifications received since the last unlock that are still posted. */
    private fun colorSources(): List<ColorSource> {
        activeColorNotifications.values.removeAll { it.addedAt <= unlockedAt }
        return activeColorNotifications.values.map { it.source }
    }

    // Value = when the key was registered (elapsedRealtime), so stale entries can be dropped.
    private val activeCallKeys = HashMap<String, Long>()

    private enum class CallKind {
        /** Ringing call / ringing alarm: needs the real lock screen, blocks rings while posted. */
        RINGING,
        /** Call already in progress (ongoing call notification): hide any ring, never block. */
        IN_CALL,
        /** Missed call, upcoming/missed alarm, running timer...: not ringing, never blocks. */
        PASSIVE,
        NONE
    }

    private val recentlyRung = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 64
    }

    // Keys of notifications that asked for a ring and are still posted. When the last one goes
    // away (dismissed here, or cancelled because it was read on another device such as the
    // desktop Telegram client) the ring has nothing left to announce and is turned off.
    private val ringKeys = LinkedHashSet<String>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        // A fresh connection has no in-memory ring keys. Drop anything left from a previous
        // instance so an old count can never keep a ring or a Periodic schedule alive forever.
        ringKeys.clear()
        activeColorNotifications.clear()
        activeCallKeys.clear()
        trackedRingKeyCount = 0
        runCatching { ServiceHealth.ensureAccessibilityEnabled(this) }
    }

    override fun onListenerDisconnected() {
        connected = false
        activeCallKeys.clear()
        ringKeys.clear()
        trackedRingKeyCount = 0
        RingAccessibilityService.onRingNotificationsCleared()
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
        trackRingNotificationRemoved(sbn)
        if (RingSettings(this).splitNotificationColors) {
            RingAccessibilityService.instance?.updateNotificationColors(colorSources())
        }
        super.onNotificationRemoved(sbn, rankingMap)
    }

    /**
     * Forget a removed notification (and any tracked key whose notification is no longer posted,
     * in case a removal callback was missed). Keep a same-key replacement if it is still active.
     * If that leaves no notification behind the visible ring, tell the overlay service to switch it off.
     */
    private fun trackRingNotificationRemoved(removed: StatusBarNotification) {
        if (ringKeys.isEmpty()) return
        val liveNotifications = runCatching { activeNotifications?.associateBy { it.key } }.getOrNull()
        if (liveNotifications != null) {
            ringKeys.retainAll(liveNotifications.keys)
            // Notification keys can be reused. Do not discard a newer notification posted
            // under the same key after the notification represented by this removal callback.
            val replacement = liveNotifications[removed.key]
            if (replacement != null && replacement.postTime <= removed.postTime) {
                ringKeys.remove(removed.key)
            }
        } else {
            ringKeys.remove(removed.key)
        }
        trackedRingKeyCount = ringKeys.size
        if (ringKeys.isEmpty()) RingAccessibilityService.onRingNotificationsCleared()
    }

    private fun handle(sbn: StatusBarNotification) {
        // Capture the display state first, before anything (including our own wake)
        // can change it. The light is meant for a sleeping display only.
        val screenOffAtPost = !(getSystemService(POWER_SERVICE) as PowerManager).isInteractive
        val settings = RingSettings(this)
        val pkg = sbn.packageName
        if (pkg == packageName) return
        // "Enable app" is the master switch: when off, behave as if NotchGlow is not installed.
        if (!settings.enabled) {
            // With the master switch off, leave notification wake behavior entirely to Android.
            return
        }
        val notification = sbn.notification ?: return
        // An incoming call or alarm (WhatsApp, Telegram, Clock, Phone, ...) must always get the
        // real lock screen so it can be answered: remove any ring/black overlay already showing
        // and stay out of the way until that notification is gone. This runs before the
        // per-app switches on purpose, so it also protects apps whose ring stays enabled.
        if (settings.skipAlarmsAndCalls) {
            when (classifyCallOrAlarm(notification, pkg)) {
                CallKind.RINGING -> {
                    activeCallKeys[sbn.key] = SystemClock.elapsedRealtime()
                    RingAccessibilityService.yieldToCall()
                    return
                }
                CallKind.IN_CALL -> {
                    RingAccessibilityService.yieldToCall()
                    return
                }
                // A missed call (or any call/clock notification that is not ringing) is simply
                // ignored. It must NOT be remembered as an "active call": it stays in the shade
                // until the user clears it and would otherwise disable the ring forever.
                CallKind.PASSIVE -> return
                CallKind.NONE -> Unit
            }
            if (isCallBlockActive()) return
        }
        // Pixel Art follows the ring's per-app enablement. If an app is not selected here,
        // NotchGlow stays completely out of the way and lets the phone show its normal screen.
        val appEnabled = settings.isAppEnabled(pkg)
        val ringWanted = settings.enabled && appEnabled
        val pixelWanted = settings.enabled && settings.pixelArtMode != PixelArtMode.OFF && appEnabled
        if (!ringWanted && !pixelWanted) {
            // Not handled by NotchGlow (app switched off, or rings disabled): never leave our black
            // overlay covering the lock screen, so the normal notification can be seen.
            if (isAlertingNotification(sbn)) RingAccessibilityService.onUnhandledNotification()
            return
        }
        val keyguard = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (!keyguard.isKeyguardLocked) return
        if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        // Extract only sender/title metadata. Never inspect message body text.
        val sender = runCatching { extractSenderName(notification) }.getOrNull()
        if (isDuplicate(sbn, sender)) return
        val color = settings.resolveColor(pkg, notification.color, sender)
        val notificationColors = if (settings.splitNotificationColors) {
            activeColorNotifications[sbn.key] = ActiveNotificationColor(
                ColorSource(pkg, sender, color), SystemClock.elapsedRealtime())
            while (activeColorNotifications.size > 32) {
                activeColorNotifications.remove(activeColorNotifications.keys.first())
            }
            settings.sharedPalette(pkg, sender, colorSources())
        } else {
            activeColorNotifications.clear()
            emptyList()
        }
        ringKeys.add(sbn.key)
        while (ringKeys.size > 64) ringKeys.remove(ringKeys.first())
        trackedRingKeyCount = ringKeys.size
        RingAccessibilityService.dispatch(
            RingRequest(
                color = color,
                sourcePackage = pkg,
                notificationColors = notificationColors,
                senderName = sender,
                screenOffAtPost = screenOffAtPost,
            )
        )
    }

    /**
     * Decides what a call/alarm-related notification means for the ring.
     *
     * Only a notification that is actually ringing (full-screen intent, CallStyle incoming or
     * screening call, or an insistent call/alarm notification) may block the ring, and only while
     * it is still posted. A missed call uses the same CATEGORY_CALL as a ringing one on AOSP and
     * most OEMs but has none of those markers, so it is PASSIVE.
     *
     * Do Not Disturb silences a call or alarm and drops the insistent flag; the full-screen
     * intent and CallStyle type are kept, so they still identify it.
     */
    private fun classifyCallOrAlarm(n: Notification, pkg: String): CallKind {
        val extras = n.extras
        val callType = if (extras != null && extras.containsKey(EXTRA_CALL_TYPE)) {
            extras.getInt(EXTRA_CALL_TYPE, 0)
        } else 0
        val callOrAlarmCategory = n.category == Notification.CATEGORY_CALL ||
            n.category == Notification.CATEGORY_ALARM
        val fromCallOrClockApp = pkg in CALL_AND_CLOCK_PACKAGES || pkg == defaultDialerPackage()
        val insistent = n.flags and Notification.FLAG_INSISTENT != 0
        val ongoing = n.flags and Notification.FLAG_ONGOING_EVENT != 0

        if (n.fullScreenIntent != null) return CallKind.RINGING
        if (callType == CALL_TYPE_INCOMING || callType == CALL_TYPE_SCREENING) return CallKind.RINGING
        if ((callOrAlarmCategory || fromCallOrClockApp) && insistent) return CallKind.RINGING
        if (callType == CALL_TYPE_ONGOING || (n.category == Notification.CATEGORY_CALL && ongoing)) {
            return CallKind.IN_CALL
        }
        if (callOrAlarmCategory) return CallKind.PASSIVE
        if (fromCallOrClockApp && n.category != Notification.CATEGORY_MESSAGE) return CallKind.PASSIVE
        return CallKind.NONE
    }

    /**
     * True only while a ringing call/alarm notification is really still posted. Entries whose
     * notification is gone (missed removal callback, listener rebind) or that are implausibly old
     * are dropped, so a stale entry can never keep the ring disabled.
     */
    private fun isCallBlockActive(): Boolean {
        if (activeCallKeys.isEmpty()) return false
        val now = SystemClock.elapsedRealtime()
        val liveKeys = runCatching { activeNotifications?.map { it.key }?.toSet() }.getOrNull()
        val iterator = activeCallKeys.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val stale = now - entry.value > CALL_KEY_MAX_AGE_MS || (liveKeys != null && entry.key !in liveKeys)
            if (stale) iterator.remove()
        }
        return activeCallKeys.isNotEmpty()
    }

    private fun defaultDialerPackage(): String? =
        runCatching { (getSystemService(TELECOM_SERVICE) as TelecomManager).defaultDialerPackage }.getOrNull()

    /**
     * True for a notification the user is meant to notice. Ongoing/foreground-service and group
     * summary entries and silent (low-importance) notifications are ignored, so music players or
     * system status updates cannot cancel a ring that is showing for another app.
     */
    private fun isAlertingNotification(sbn: StatusBarNotification): Boolean {
        val n = sbn.notification ?: return false
        val ignored = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_GROUP_SUMMARY or
            Notification.FLAG_FOREGROUND_SERVICE
        if (n.flags and ignored != 0) return false
        val ranking = NotificationListenerService.Ranking()
        val known = runCatching { currentRanking?.getRanking(sbn.key, ranking) == true }.getOrDefault(false)
        return !known || ranking.importance >= NotificationManager.IMPORTANCE_DEFAULT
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
        val messageSender = runCatching {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        }.getOrNull()
            ?.asSequence()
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

        val conversationTitle = runCatching {
            extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        }.getOrNull()
        val isGroupConversation = runCatching {
            extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false)
        }.getOrDefault(false) || !conversationTitle.isNullOrBlank()

        return NotificationConversationName.resolve(
            isGroupConversation = isGroupConversation,
            conversationTitle = conversationTitle,
            messageSender = messageSender,
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            titleBig = extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()
        )
    }
    companion object {
        private const val TAG = "NotchGlow"
        // Notification.EXTRA_CALL_TYPE (API 31) and its CallStyle values.
        private const val EXTRA_CALL_TYPE = "android.callType"
        private const val CALL_TYPE_INCOMING = 1
        private const val CALL_TYPE_ONGOING = 2
        private const val CALL_TYPE_SCREENING = 3
        private const val CALL_KEY_MAX_AGE_MS = 10 * 60 * 1000L
        private val CALL_AND_CLOCK_PACKAGES = setOf(
            "com.android.incallui", "com.android.server.telecom", "com.android.phone",
            "com.android.dialer", "com.google.android.dialer",
            "com.samsung.android.incallui", "com.samsung.android.dialer",
            "com.android.deskclock", "com.google.android.deskclock", "com.sec.android.app.clockpackage",
            "com.oneplus.deskclock", "com.coloros.alarmclock", "com.huawei.deskclock"
        )
        @Volatile var connected = false
        /** elapsedRealtime of the last unlock; older notifications no longer mix colors. */
        @Volatile var unlockedAt = 0L
        /** Number of still-posted notifications that triggered a ring (read by the overlay service). */
        @Volatile var trackedRingKeyCount = 0
    }
}
