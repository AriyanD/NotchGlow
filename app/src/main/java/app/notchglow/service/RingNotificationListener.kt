package app.notchglow.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.notchglow.data.RingSettings

class RingNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val settings = RingSettings(this)
        if (!settings.enabled) return

        val pkg = sbn.packageName
        if (pkg == packageName) return
        if (!settings.isAppEnabled(pkg)) return

        val n = sbn.notification
        // Ignore persistent / grouped-summary notifications (music players, downloads, ...)
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        // TODO: respect Do Not Disturb / notification importance.

        val color = settings.resolveColor(pkg, n.color)
        RingAccessibilityService.instance?.showRing(color)
    }
}
