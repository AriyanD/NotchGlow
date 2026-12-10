package app.notchglow.data

import android.content.Context
import android.graphics.Color
import app.notchglow.ring.RingStyle

class RingSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("notchglow", Context.MODE_PRIVATE)

    init {
        // Older builds defaulted to waking the display for every notification.
        // Migrate existing installs to the safer opt-in behavior exactly once.
        if (prefs.getInt("wake_screen_migration", 0) < 1) {
            prefs.edit().putBoolean("wake_screen", false).putInt("wake_screen_migration", 1).apply()
        }
    }

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(v) { prefs.edit().putBoolean("enabled", v).apply() }
    var durationMs: Int
        get() = prefs.getInt("duration_ms", 3000)
        set(v) { prefs.edit().putInt("duration_ms", v).apply() }
    var thicknessDp: Float
        get() = prefs.getFloat("thickness_dp", 3f)
        set(v) { prefs.edit().putFloat("thickness_dp", v).apply() }
    var gapDp: Float
        get() = prefs.getFloat("gap_dp", 3f)
        set(v) { prefs.edit().putFloat("gap_dp", v).apply() }
    var style: RingStyle
        get() = runCatching { RingStyle.valueOf(prefs.getString("style", null)!!) }.getOrDefault(RingStyle.GLASS)
        set(v) { prefs.edit().putString("style", v.name).apply() }
    var wakeScreen: Boolean
        get() = prefs.getBoolean("wake_screen", false)
        set(v) { prefs.edit().putBoolean("wake_screen", v).apply() }
    var defaultColor: Int
        get() = prefs.getInt("default_color", Color.parseColor("#00E5FF"))
        set(v) { prefs.edit().putInt("default_color", v).apply() }
    var useNotificationColor: Boolean
        get() = prefs.getBoolean("use_notification_color", true)
        set(v) { prefs.edit().putBoolean("use_notification_color", v).apply() }

    // Fine positioning offsets are applied on top of the detected camera cutout.
    var offsetXDp: Float
        get() = prefs.getFloat("offset_x_dp", 0f)
        set(v) { prefs.edit().putFloat("offset_x_dp", v).apply() }
    var offsetYDp: Float
        get() = prefs.getFloat("offset_y_dp", 0f)
        set(v) { prefs.edit().putFloat("offset_y_dp", v).apply() }
    var manualCutout: Boolean
        get() = prefs.getBoolean("manual_cutout", false)
        set(v) { prefs.edit().putBoolean("manual_cutout", v).apply() }
    var manualXFraction: Float
        get() = prefs.getFloat("manual_x", 0.5f)
        set(v) { prefs.edit().putFloat("manual_x", v).apply() }
    var manualYDp: Float
        get() = prefs.getFloat("manual_y_dp", 20f)
        set(v) { prefs.edit().putFloat("manual_y_dp", v).apply() }
    var manualRadiusDp: Float
        get() = prefs.getFloat("manual_radius_dp", 10f)
        set(v) { prefs.edit().putFloat("manual_radius_dp", v).apply() }

    var showAppIcon: Boolean
        get() = prefs.getBoolean("show_app_icon", true)
        set(v) { prefs.edit().putBoolean("show_app_icon", v).apply() }
    var segmentCount: Int
        get() = prefs.getInt("segment_count", 1).coerceIn(1, 8)
        set(v) { prefs.edit().putInt("segment_count", v.coerceIn(1, 8)).apply() }
    var nestedRingCount: Int
        get() = prefs.getInt("nested_ring_count", 1).coerceIn(1, 4)
        set(v) { prefs.edit().putInt("nested_ring_count", v.coerceIn(1, 4)).apply() }

    fun segmentColor(index: Int): Int = prefs.getInt("segment_color_$index", defaultColor)
    fun setSegmentColor(index: Int, color: Int) { prefs.edit().putInt("segment_color_$index", color).apply() }
    fun nestedColor(index: Int): Int = prefs.getInt("nested_color_$index", defaultColor)
    fun setNestedColor(index: Int, color: Int) { prefs.edit().putInt("nested_color_$index", color).apply() }

    fun appColor(pkg: String): Int? = if (prefs.contains("color_$pkg")) prefs.getInt("color_$pkg", 0) else null
    fun setAppColor(pkg: String, color: Int?) {
        prefs.edit().apply { if (color == null) remove("color_$pkg") else putInt("color_$pkg", color) }.apply()
    }
    fun isAppEnabled(pkg: String): Boolean = prefs.getBoolean("app_enabled_$pkg", true)
    fun setAppEnabled(pkg: String, enabled: Boolean) { prefs.edit().putBoolean("app_enabled_$pkg", enabled).apply() }

    fun resolveColor(pkg: String, notificationColor: Int): Int {
        appColor(pkg)?.let { return it }
        if (useNotificationColor && notificationColor != 0) return notificationColor
        return defaultColor
    }
}
