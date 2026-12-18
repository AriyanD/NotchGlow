package app.notchglow

import android.app.Application
import app.notchglow.service.RingAccessibilityService

/**
 * Every process start (boot, accessibility rebind, notification-listener bind, alarm...) first
 * gives the phone back any brightness that a previous, killed process had borrowed for a ring.
 * No overlay session can exist in a brand-new process, so this is always safe.
 */
class NotchGlowApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { RingAccessibilityService.restoreBorrowedBrightness(this) }
    }
}
