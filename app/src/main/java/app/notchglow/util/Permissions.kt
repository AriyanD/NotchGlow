package app.notchglow.util

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.view.accessibility.AccessibilityManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import app.notchglow.service.RingAccessibilityService

object Permissions {

    fun isNotificationListenerEnabled(ctx: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    fun isAccessibilityEnabled(ctx: Context): Boolean {
        val expected = ComponentName(ctx, RingAccessibilityService::class.java)
        val manager = ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val runtimeEnabled = runCatching {
            manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any { info ->
                    info.resolveInfo.serviceInfo.packageName == expected.packageName &&
                        info.resolveInfo.serviceInfo.name == expected.className
                }
        }.getOrDefault(false)
        if (runtimeEnabled) return true

        // Fallback for OEM builds that return an incomplete runtime service list.
        val enabled = Settings.Secure.getString(
            ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        return enabled.split(':').any { entry ->
            val component = ComponentName.unflattenFromString(entry) ?: return@any false
            component.packageName == expected.packageName &&
                component.className.substringAfterLast('.') == expected.className.substringAfterLast('.')
        }
    }

    fun openNotificationListenerSettings(ctx: Context) =
        start(ctx, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))

    /**
     * Opens Accessibility settings and asks Settings to highlight NotchGlow's entry. The extras are
     * the same fragment-argument keys Settings itself uses; devices that ignore them simply show the
     * normal list.
     */
    fun openAccessibilitySettings(ctx: Context) {
        val component = ComponentName(ctx, RingAccessibilityService::class.java).flattenToString()
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            putExtra(":settings:fragment_args_key", component)
            putExtra(":settings:show_fragment_args", Bundle().apply {
                putString(":settings:fragment_args_key", component)
            })
        }
        start(ctx, intent)
    }

    /**
     * True when NotchGlow may change the phone brightness (used so the brightness sliders also
     * work on ROMs that ignore the per-window brightness of overlays on the lock screen).
     */
    fun canControlSystemBrightness(ctx: Context): Boolean =
        Settings.System.canWrite(ctx) ||
            ctx.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Opens the "Modify system settings" screen for this app. */
    fun openWriteSettings(ctx: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        if (start(ctx, intent)) return
        openAppDetails(ctx)
    }

    /** Android 12+ requires this permission before an app may schedule exact alarms. */
    fun canScheduleExactAlarms(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

    fun openExactAlarmSettings(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${ctx.packageName}")
            )
            if (start(ctx, intent)) return
        }
        openAppDetails(ctx)
    }

    fun isIgnoringBatteryOptimizations(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager)
                .isIgnoringBatteryOptimizations(ctx.packageName)

    fun openBatterySettings(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !isIgnoringBatteryOptimizations(ctx)) {
            val request = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${ctx.packageName}")
            )
            if (start(ctx, request)) return
        }
        start(ctx, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    /**
     * Android 14+ ignores the deprecated ACQUIRE_CAUSES_WAKEUP wake-lock flag unless the user
     * grants the "Turn screen on" special app access permission. Without it NotchGlow cannot light
     * the panel for a ring or for the normal lock screen of an unhandled notification.
     */
    fun canTurnScreenOn(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        val appOps = ctx.getSystemService(Context.APP_OPS_SERVICE) as? android.app.AppOpsManager
            ?: return true
        val mode = runCatching {
            appOps.unsafeCheckOpNoThrow(
                "android:turn_screen_on",
                android.os.Process.myUid(),
                ctx.packageName
            )
        }.getOrDefault(android.app.AppOpsManager.MODE_ALLOWED)
        return mode == android.app.AppOpsManager.MODE_ALLOWED
    }

    /** Opens the "Turn screen on" special access page for this app (falls back to App info). */
    fun openTurnScreenOnSettings(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val appSpecific = Intent("android.settings.TURN_SCREEN_ON_SETTINGS")
                .setData(Uri.parse("package:${ctx.packageName}"))
            if (start(ctx, appSpecific)) return
            if (start(ctx, Intent("android.settings.TURN_SCREEN_ON_SETTINGS"))) return
        }
        openAppDetails(ctx)
    }

    /** Opens the closest vendor startup manager available; falls back safely on AOSP. */
    fun openAutoStartSettings(ctx: Context) {
        val candidates = listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.safeguard.PurviewTabActivity")
        )
        for (component in candidates) {
            if (start(ctx, Intent().setComponent(component))) return
        }
        openAppDetails(ctx)
    }

    // ---- Xiaomi (MIUI / HyperOS) helpers: these screens are not part of AOSP. ----

    fun openXiaomiAutostart(ctx: Context) {
        val i = Intent().setComponent(
            ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            )
        )
        if (!start(ctx, i)) openAppDetails(ctx)
    }

    fun openXiaomiAppPermissions(ctx: Context) {
        val i = Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName(
                "com.miui.securitycenter",
                "com.miui.permcenter.permissions.PermissionsEditorActivity"
            )
            .putExtra("extra_pkgname", ctx.packageName)
        if (!start(ctx, i)) openAppDetails(ctx)
    }

    fun openAppDetails(ctx: Context) = start(
        ctx,
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
    )

    private fun start(ctx: Context, intent: Intent): Boolean = try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        false
    }
}

