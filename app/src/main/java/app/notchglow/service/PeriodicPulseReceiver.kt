package app.notchglow.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives the AlarmManager pulse that repeats Periodic mode and forwards it to the overlay
 * service. AlarmManager holds a short wake lock for the duration of onReceive, and the service
 * then acquires its own screen wake lock for the visible window.
 */
class PeriodicPulseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        RingAccessibilityService.instance?.onPeriodicAlarm()
    }
}