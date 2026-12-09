package app.notchglow.data

import android.content.Context
import android.graphics.Color
import app.notchglow.ring.RingStyle

/**
 * Thin SharedPreferences wrapper. Read from services (no UI state needed).
 * TODO: migrate to DataStore if settings grow.
 */
class RingSettings(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("notchglow", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(v) = prefs.edit().putBoolean("enabled", v).apply()

    var durationMs: Int
        get() = prefs.getInt("duration_ms", 3000)
        set(v) = prefs.edit().putInt("duration_ms", v).apply()

    var thicknessDp: Float
        get() = prefs.getFloat("thickness_dp", 3f)
        set(v) = prefs.edit().putFloat("thickness_dp", v).apply()

    /** Gap between the cutout edge and the ring. */
    var gapDp: Float
        get() = prefs.getFloat("gap_dp", 3f)
        set(v) = prefs.edit().putFloat("gap_dp", v).apply()

    var style: RingStyle
        get() = runCatching { RingStyle.valueOf(prefs.getString("style", null)!!) }
            .getOrDefault(RingStyle.PULSE)
        set(v) = prefs.edit().putString("style", v.name).apply()

    /** If the screen is off, wake it with a black background so only the ring is visible (AMOLED). */
    var wakeScreen: Boolean
        get() = prefs.getBoolean("wake_screen", true)
        set(v) = prefs.edit().putBoolean("wake_screen", v).apply()

    var defaultColor: Int
        get() = prefs.getInt("default_color", Color.parseColor("#00E5FF"))
        set(v) = prefs.edit().putInt("default_color", v).apply()

    /** Use Notification.color (the app's accent color) when no per-app color is set. */
    var useNotificationColor: Boolean
        get() = prefs.getBoolean("use_notification_color", true)
        set(v) = prefs.edit().putBoolean("use_notification_color", v).apply()

    // --- Manual cutout calibration (fallback when auto-detection is wrong) ---
    var manualCutout: Boolean
        get() = prefs.getBoolean("manual_cutout", false)
        set(v) = prefs.edit().putBoolean("manual_cutout", v).apply()

    /** Horizontal center as a fraction of screen width (0..1). */
    var manualXFraction: Float
        get() = prefs.getFloat("manual_x", 0.5f)
        set(v) = prefs.edit().putFloat("manual_x", v).apply()

    var manualYDp: Float
        get() = prefs.getFloat("manual_y_dp", 20f)
        set(v) = prefs.edit().putFloat("manual_y_dp", v).apply()

    var manualRadiusDp: Float
        get() = prefs.getFloat("manual_radius_dp", 10f)
        set(v) = prefs.edit().putFloat("manual_radius_dp", v).apply()

    // --- Per-app rules ---
    fun appColor(pkg: String): Int? =
        if (prefs.contains("color_$pkg")) prefs.getInt("color_$pkg", 0) else null

    fun setAppColor(pkg: String, color: Int?) {
        prefs.edit().apply {
            if (color == null) remove("color_$pkg") else putInt("color_$pkg", color)
        }.apply()
    }

    fun isAppEnabled(pkg: String): Boolean = prefs.getBoolean("app_enabled_$pkg", true)

    fun setAppEnabled(pkg: String, enabled: Boolean) {
        prefs.edit().putBoolean("app_enabled_$pkg", enabled).apply()
    }

    /** Resolves the final ring color for a notification. */
    fun resolveColor(pkg: String, notificationColor: Int): Int {
        appColor(pkg)?.let { return it }
        if (useNotificationColor && notificationColor != 0) return notificationColor
        return defaultColor
    }
}
