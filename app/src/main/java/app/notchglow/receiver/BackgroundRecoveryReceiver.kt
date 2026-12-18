package app.notchglow.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.notchglow.data.RingSettings
import app.notchglow.data.PixelArtMode
import app.notchglow.service.KeepAliveService
import app.notchglow.service.RingAccessibilityService
import app.notchglow.util.Permissions
import app.notchglow.util.ServiceHealth
import app.notchglow.util.Watchdog

/**
 * Re-checks system-bound service access after boot or an app update.
 * It cannot revive an app that the user explicitly force-stopped.
 */
class BackgroundRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != Intent.ACTION_USER_UNLOCKED
        ) return
        val settings = RingSettings(context)
        // Always heal a borrowed brightness first, even when the master switch is off: otherwise a
        // phone whose ring session was killed stays dark although NotchGlow is turned off.
        runCatching {
            if (RingAccessibilityService.instance == null) {
                RingAccessibilityService.restoreBorrowedBrightness(context)
            }
        }
        if (!settings.enabled) return

        runCatching {
            Watchdog.scheduleHealthCheck(context)
            ServiceHealth.ensureAccessibilityEnabled(context)
            ServiceHealth.requestListenerRebindIfNeeded(context)
            if (settings.keepAliveNotificationEnabled &&
                Permissions.isAccessibilityEnabled(context) &&
                Permissions.isNotificationListenerEnabled(context)
            ) {
                // BOOT_COMPLETED / MY_PACKAGE_REPLACED are valid background-start
                // exemptions for this special-use monitoring service.
                KeepAliveService.start(context)
            }
        }.onFailure { Log.w(TAG, "Background service recovery check failed", it) }
    }

    companion object {
        private const val TAG = "NotchGlow"
    }
}

