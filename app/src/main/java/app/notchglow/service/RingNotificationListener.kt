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
        if (pkg == packageName || !settings.isAppEnabled(pkg)) return
        val notification = sbn.notification
        if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val color = settings.resolveColor(pkg, notification.color)
        RingAccessibilityService.instance?.showRing(color, pkg)
    }
}
