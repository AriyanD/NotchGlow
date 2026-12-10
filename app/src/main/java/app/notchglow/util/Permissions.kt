package app.notchglow.util

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.view.accessibility.AccessibilityManager
import android.content.Intent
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

    fun openAccessibilitySettings(ctx: Context) =
        start(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    fun openBatterySettings(ctx: Context) =
        start(ctx, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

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
