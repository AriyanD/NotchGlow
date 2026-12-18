package app.notchglow.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import app.notchglow.service.RingAccessibilityService
import app.notchglow.util.ServiceHealth
import app.notchglow.util.Watchdog

/** Fires from AlarmManager even when the app process is dead; starting it runs NotchGlowApp first. */
class WatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        runCatching {
            when (intent?.action) {
                Watchdog.ACTION_BRIGHTNESS -> {
                    val service = RingAccessibilityService.instance
                    if (service == null) RingAccessibilityService.restoreBorrowedBrightness(context)
                    else service.onBrightnessGuardTick()
                }
                Watchdog.ACTION_HEALTH -> ServiceHealth.check(context)
            }
        }.onFailure { Log.w("NotchGlow", "Watchdog failed", it) }
    }
}
