package app.notchglow.util

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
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
        if (!settings.autoAccessibilityRecovery || (!settings.enabled && settings.pixelArtMode == PixelArtMode.OFF) || !canWriteSecureSettings(ctx)) return false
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

    fun requestListenerRebindIfNeeded(ctx: Context) {
        if (RingNotificationListener.connected || !Permissions.isNotificationListenerEnabled(ctx)) return
        runCatching {
            NotificationListenerService.requestRebind(ComponentName(ctx, RingNotificationListener::class.java))
        }.onFailure { Log.w(TAG, "requestRebind failed", it) }
    }

    fun check(ctx: Context) {
        val settings = RingSettings(ctx)
        ensureAccessibilityEnabled(ctx)
        requestListenerRebindIfNeeded(ctx)
        if (settings.keepAliveNotificationEnabled &&
            (settings.enabled || settings.pixelArtMode != PixelArtMode.OFF) &&
            Permissions.isAccessibilityEnabled(ctx) &&
            Permissions.isNotificationListenerEnabled(ctx)
        ) {
            KeepAliveService.start(ctx)
        } else {
            KeepAliveService.stop(ctx)
        }
    }
}

