package app.notchglow.util

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import app.notchglow.data.RingSettings
import app.notchglow.data.PixelArtMode
import app.notchglow.service.RingAccessibilityService
import app.notchglow.service.RingNotificationListener
import app.notchglow.service.KeepAliveService

object ServiceHealth {
    private const val TAG = "NotchGlow"

    fun canWriteSecureSettings(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun ensureAccessibilityEnabled(ctx: Context): Boolean {
        val settings = RingSettings(ctx)
        if (!settings.autoAccessibilityRecovery || !settings.enabled || !canWriteSecureSettings(ctx)) return false
        return runCatching {
            val cr = ctx.contentResolver
            val component = ComponentName(ctx, RingAccessibilityService::class.java)
            val full = component.flattenToString()
            val short = component.flattenToShortString()
            val entries = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty().split(':').filter { it.isNotBlank() }
            if (entries.none { it.equals(full, true) || it.equals(short, true) }) {
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (entries + full).joinToString(":"))
                Log.i(TAG, "Accessibility service was off; re-enabled")
            }
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        }.getOrElse {
            Log.w(TAG, "ensureAccessibilityEnabled failed", it)
            false
        }
    }

    private var lastListenerKick = 0L
    private var lastAccessibilityRevive = 0L

    /**
     * After a Force stop or a process kill, requestRebind() alone is frequently ignored by the
     * system and the notification listener stays unbound even though "Notification access" still
     * shows as granted. Toggling the component's enabled state makes the system bind it again.
     */
    fun requestListenerRebindIfNeeded(ctx: Context, escalate: Boolean = true) {
        if (RingNotificationListener.connected || !Permissions.isNotificationListenerEnabled(ctx)) return
        val component = ComponentName(ctx, RingNotificationListener::class.java)
        runCatching { NotificationListenerService.requestRebind(component) }
            .onFailure { Log.w(TAG, "requestRebind failed", it) }
        if (!escalate) return
        val now = SystemClock.elapsedRealtime()
        if (lastListenerKick != 0L && now - lastListenerKick < 30_000L) return
        lastListenerKick = now
        runCatching {
            val pm = ctx.packageManager
            pm.setComponentEnabledSetting(component,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            pm.setComponentEnabledSetting(component,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            Log.i(TAG, "Notification listener component toggled to force a rebind")
        }.onFailure { Log.w(TAG, "listener component toggle failed", it) }
    }

    /**
     * An accessibility service whose process was killed or crashed stays marked as "crashed": it
     * is still listed as enabled but Android never binds it again until it is switched off and on.
     * With WRITE_SECURE_SETTINGS we can do that switch ourselves.
     */
    fun reviveAccessibilityIfDead(ctx: Context): Boolean {
        if (RingAccessibilityService.instance != null) return false
        val settings = RingSettings(ctx)
        if (!settings.autoAccessibilityRecovery || !settings.enabled || !canWriteSecureSettings(ctx)) return false
        val now = SystemClock.elapsedRealtime()
        if (lastAccessibilityRevive != 0L && now - lastAccessibilityRevive < 60_000L) return false
        return runCatching {
            val cr = ctx.contentResolver
            val component = ComponentName(ctx, RingAccessibilityService::class.java)
            val full = component.flattenToString()
            val short = component.flattenToShortString()
            val entries = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty().split(':').filter { it.isNotBlank() }
            if (entries.none { it.equals(full, true) || it.equals(short, true) }) return@runCatching false
            lastAccessibilityRevive = now
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                entries.filterNot { it.equals(full, true) || it.equals(short, true) }.joinToString(":"))
            Log.w(TAG, "Accessibility service listed but not running; toggling it to clear the crashed state")
            Handler(Looper.getMainLooper()).postDelayed({ runCatching { ensureAccessibilityEnabled(ctx) } }, 1500L)
            true
        }.getOrElse {
            Log.w(TAG, "reviveAccessibilityIfDead failed", it)
            false
        }
    }

    fun check(ctx: Context) {
        val settings = RingSettings(ctx)
        // Independent of the master switch: never leave the phone at a borrowed brightness.
        if (RingAccessibilityService.instance == null) {
            runCatching { RingAccessibilityService.restoreBorrowedBrightness(ctx) }
        }
        if (settings.enabled) Watchdog.scheduleHealthCheck(ctx) else Watchdog.cancelHealthCheck(ctx)
        ensureAccessibilityEnabled(ctx)
        reviveAccessibilityIfDead(ctx)
        requestListenerRebindIfNeeded(ctx)
        if (settings.keepAliveNotificationEnabled &&
            settings.enabled &&
            Permissions.isAccessibilityEnabled(ctx) &&
            Permissions.isNotificationListenerEnabled(ctx)
        ) {
            KeepAliveService.start(ctx)
        } else {
            KeepAliveService.stop(ctx)
        }
    }
}

