package app.notchglow.data

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.provider.AlarmClock
import android.telecom.TelecomManager
import android.util.Base64
import app.notchglow.ring.CustomSceneSpec
import app.notchglow.ring.RingStyle
import java.util.Locale

enum class PixelArtMode { WITH_RING, ALONE, OFF }

/** How long the screen stays on (and how it repeats) for each notification. */
enum class RingDisplayMode { LIMITED, PERIODIC, ALWAYS_ON }

data class RingBlinkConfig(val enabled: Boolean, val onMs: Long, val offMs: Long)

/** How often the blink effect redraws the screen. Fewer frames means less CPU/GPU work. */
enum class BlinkRenderQuality { SMOOTH, BALANCED, BATTERY_SAVER }

/** How several notifications arriving at the same moment share one screen wake. */
enum class NotificationMergeStyle { OFF, AUTO, SEQUENTIAL }

data class PixelArtDesign(val id: String, val name: String, val rows: Int, val columns: Int, val colors: List<Int>)

/** An animation the user added from an AI-made JSON file; [slot] is the RingStyle it is stored under. */
data class CustomAnimationEntry(val slot: RingStyle, val name: String)

class RingSettings(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("notchglow", Context.MODE_PRIVATE)

    fun sensitivePackages(): Set<String> {
        sensitiveCache?.let { return it }
        val found = HashSet<String>(KNOWN_SENSITIVE_PACKAGES)
        runCatching {
            (appContext.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)
                ?.defaultDialerPackage?.let { found.add(it) }
        }
        runCatching {
            appContext.packageManager.queryIntentActivities(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0)
                .forEach { found.add(it.activityInfo.packageName) }
        }
        found.remove(appContext.packageName)
        return found.also { sensitiveCache = it }
    }
    fun isSensitivePackage(pkg: String): Boolean = pkg in sensitivePackages()

    init {
        if (!prefs.getBoolean("pixel_art_default_ratio_migrated_v1", false)) {
            val wasOldDefault = prefs.getInt("pixel_art_rows", 20) == 20 &&
                prefs.getInt("pixel_art_columns", 9) == 9 &&
                prefs.getString("pixel_art_designs", "").isNullOrEmpty()
            prefs.edit().apply {
                if (wasOldDefault) {
                    putInt("pixel_art_rows", 16)
                    putInt("pixel_art_columns", 9)
                }
                putBoolean("pixel_art_default_ratio_migrated_v1", true)
            }.apply()
        }
        if (!prefs.getBoolean("pixel_art_default_ratio_migrated_v2", false)) {
            val rows = prefs.getInt("pixel_art_rows", 16)
            val columns = prefs.getInt("pixel_art_columns", 9)
            val colors = prefs.getString("pixel_art_colors", "").orEmpty()
            val untouchedPriorDefault = rows == 9 && columns == 16 &&
                prefs.getString("pixel_art_designs", "").isNullOrEmpty() &&
                (colors.isBlank() || colors.split(',').all { it.toIntOrNull() == 0 })
            prefs.edit().apply {
                if (untouchedPriorDefault) {
                    putInt("pixel_art_rows", 16)
                    putInt("pixel_art_columns", 9)
                    putString("pixel_art_colors", List(16 * 9) { 0 }.joinToString(","))
                }
                putBoolean("pixel_art_default_ratio_migrated_v2", true)
            }.apply()
        }
        // General Pixel Art mode used to follow whatever design was selected on the canvas.
        // Keep that choice once as the initial default, then the settings dropdown owns it.
        if (!prefs.contains("pixel_art_default_design")) {
            prefs.edit().putString("pixel_art_default_design",
                prefs.getString("pixel_art_selected_design", null).orEmpty()).apply()
        }
        // Battery-friendly display mode. Fresh installs start with Limited time (the lowest
        // battery use). Installs that explicitly kept the ring until unlock migrate to Always on,
        // the behaviour they were using before this setting existed.
        if (!prefs.contains("ring_display_mode")) {
            val legacyMode = if (prefs.contains("keep_until_unlock") &&
                prefs.getBoolean("keep_until_unlock", false)
            ) {
                RingDisplayMode.ALWAYS_ON
            } else {
                RingDisplayMode.LIMITED
            }
            prefs.edit().putString("ring_display_mode", legacyMode.name).apply()
        }
        // Per-app on/off choices are now stored separately for the all-on and all-off modes so
        // switching the global default no longer wipes the individual choices. Move the old
        // single-mode overrides into the mode that is active right now.
        val saved = prefs.all
        val legacyRingOverrides = saved.keys.filter { it.startsWith("app_enabled_") }
        if (legacyRingOverrides.isNotEmpty()) {
            val editor = prefs.edit()
            val prefix = if (prefs.getBoolean("all_apps_default_enabled", true)) "app_override_on_" else "app_override_off_"
            legacyRingOverrides.forEach { key ->
                val pkg = key.removePrefix("app_enabled_")
                if (!prefs.contains(prefix + pkg)) editor.putBoolean(prefix + pkg, prefs.getBoolean(key, false))
                editor.remove(key)
            }
            editor.apply()
        }
        val legacyPixelOverrides = saved.keys.filter { it.startsWith("pixel_app_enabled_") }
        if (legacyPixelOverrides.isNotEmpty()) {
            val editor = prefs.edit()
            legacyPixelOverrides.forEach { key ->
                val pkg = key.removePrefix("pixel_app_enabled_")
                if (!prefs.contains("pixel_app_override_on_$pkg")) {
                    editor.putBoolean("pixel_app_override_on_$pkg", prefs.getBoolean(key, false))
                }
                editor.remove(key)
            }
            editor.apply()
        }
        if (saved.containsValue("SOFT")) {
            prefs.edit().also { migrateRetiredEffect(saved, it) }.apply()
        }
        purgeInvalidCustomSceneData()
    }

    // Only change effect selections, never user-provided names or scene data.
    private fun migrateRetiredEffect(values: Map<String, *>, editor: android.content.SharedPreferences.Editor) {
        for ((key, value) in values) {
            if (value != "SOFT") continue
            when {
                key == "style" -> editor.remove(key)
                key == "visual_style" -> editor.putString(key, RingStyle.NEON.name)
                    .putBoolean("visual_style_names_migrated_v3", true)
                key.startsWith("app_visual_style_") || key.startsWith("contact_visual_style_") ->
                    editor.putString(key, RingStyle.NEON.name)
            }
        }
    }

    /** Permanently removes obsolete or broken custom-animation records without touching other settings. */
    private fun purgeInvalidCustomSceneData() {
        val editor = prefs.edit()
        var changed = false
        for (slot in RingStyle.customSlots) {
            val jsonKey = "custom_animation_json_${slot.name}"
            val nameKey = "custom_animation_name_${slot.name}"
            val raw = runCatching { prefs.getString(jsonKey, null) }.getOrNull()
            val invalidScene = raw != null && CustomSceneSpec.parse(raw) == null
            val orphanedName = raw == null && prefs.contains(nameKey)
            if (!invalidScene && !orphanedName) continue

            editor.remove(jsonKey).remove(nameKey)
            for ((key, value) in prefs.all) {
                if (value != slot.name) continue
                when {
                    key == "visual_style" -> editor.putString(key, RingStyle.NEON.name)
                    key == "style" -> editor.remove(key)
                    key.startsWith("app_visual_style_") || key.startsWith("contact_visual_style_") -> editor.remove(key)
                }
            }
            changed = true
        }
        if (changed) editor.apply()
    }

    var skipAlarmsAndCalls: Boolean
        get() = prefs.getBoolean("skip_alarms_and_calls", true)
        set(v) { prefs.edit().putBoolean("skip_alarms_and_calls", v).apply() }

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(v) { prefs.edit().putBoolean("enabled", v).apply() }

    // Keep existing installations' behavior unchanged; users can opt out in settings.
    var autoAccessibilityRecovery: Boolean
        get() = prefs.getBoolean("auto_accessibility_recovery", true)
        set(v) { prefs.edit().putBoolean("auto_accessibility_recovery", v).apply() }

    /** True once the Accessibility service has been connected at least once (used to explain a later loss). */
    var accessibilityWasGranted: Boolean
        get() = prefs.getBoolean("accessibility_was_granted", false)
        set(v) { prefs.edit().putBoolean("accessibility_was_granted", v).apply() }

    var permissionsExpanded: Boolean
        get() = prefs.getBoolean("permissions_panel_expanded", true)
        set(v) { prefs.edit().putBoolean("permissions_panel_expanded", v).apply() }
    var serviceHelpExpanded: Boolean
        get() = prefs.getBoolean("service_help_panel_expanded", true)
        set(v) { prefs.edit().putBoolean("service_help_panel_expanded", v).apply() }

    var pixelArtMode: PixelArtMode
        get() = prefs.getString("pixel_art_mode", PixelArtMode.OFF.name)
            ?.let { runCatching { PixelArtMode.valueOf(it) }.getOrNull() } ?: PixelArtMode.OFF
        set(v) { prefs.edit().putString("pixel_art_mode", v.name).apply() }
    var pixelArtRows: Int
        get() = prefs.getInt("pixel_art_rows", 16).coerceIn(3, 100)
        set(v) { prefs.edit().putInt("pixel_art_rows", v.coerceIn(3, 100)).apply() }
    var pixelArtColumns: Int
        get() = prefs.getInt("pixel_art_columns", 9).coerceIn(3, 100)
        set(v) { prefs.edit().putInt("pixel_art_columns", v.coerceIn(3, 100)).apply() }
    var pixelArtSelectedColor: Int
        get() = prefs.getInt("pixel_art_selected_color", Color.CYAN)
        set(v) { prefs.edit().putInt("pixel_art_selected_color", v).apply() }

    fun pixelArtColors(): List<Int> {
        val count = pixelArtRows * pixelArtColumns
        val stored = prefs.getString("pixel_art_colors", "").orEmpty()
            .split(',').mapNotNull { it.toIntOrNull() }
        return List(count) { index -> stored.getOrNull(index) ?: 0 }
    }
    fun setPixelArtColors(colors: List<Int>) {
        val normalized = List(pixelArtRows * pixelArtColumns) { colors.getOrElse(it) { 0 } }
        prefs.edit().putString("pixel_art_colors", normalized.joinToString(",")).apply()
    }
    fun setPixelArtCell(index: Int, color: Int) {
        val colors = pixelArtColors().toMutableList()
        if (index !in colors.indices) return
        colors[index] = color
        setPixelArtColors(colors)
    }
    fun resizePixelArtGrid(rows: Int, columns: Int) {
        val oldRows = pixelArtRows
        val oldColumns = pixelArtColumns
        val oldColors = pixelArtColors()
        val newRows = rows.coerceIn(3, 100)
        val newColumns = columns.coerceIn(3, 100)
        val resized = MutableList(newRows * newColumns) { 0 }
        for (row in 0 until minOf(oldRows, newRows)) {
            for (column in 0 until minOf(oldColumns, newColumns)) {
                resized[row * newColumns + column] = oldColors.getOrElse(row * oldColumns + column) { 0 }
            }
        }
        prefs.edit().putInt("pixel_art_rows", newRows).putInt("pixel_art_columns", newColumns)
            .putString("pixel_art_colors", resized.joinToString(",")).apply()
    }

    /** Replaces the grid size and its pixels in a single preference write (used while resizing). */
    fun setPixelArtGrid(rows: Int, columns: Int, colors: List<Int>) {
        val safeRows = rows.coerceIn(3, 100)
        val safeColumns = columns.coerceIn(3, 100)
        val normalized = List(safeRows * safeColumns) { colors.getOrElse(it) { 0 } }
        prefs.edit().putInt("pixel_art_rows", safeRows).putInt("pixel_art_columns", safeColumns)
            .putString("pixel_art_colors", normalized.joinToString(",")).apply()
    }

    var pixelArtDurationMs: Int
        get() = prefs.getInt("pixel_art_duration_ms", 4000).coerceIn(1000, 30000)
        set(v) { prefs.edit().putInt("pixel_art_duration_ms", v.coerceIn(1000, 30000)).apply() }
    var pixelArtKeepUntilUnlock: Boolean
        get() = prefs.getBoolean("pixel_art_keep_until_unlock", false)
        set(v) { prefs.edit().putBoolean("pixel_art_keep_until_unlock", v).apply() }
    var pixelArtBlink: Boolean
        get() = prefs.getBoolean("pixel_art_blink", false)
        set(v) { prefs.edit().putBoolean("pixel_art_blink", v).apply() }
    var pixelArtBlinkCycleSeconds: Int
        get() = prefs.getInt("pixel_art_blink_cycle_seconds", 2).coerceIn(1, 10)
        set(v) { prefs.edit().putInt("pixel_art_blink_cycle_seconds", v.coerceIn(1, 10)).apply() }
    var pixelArtAlwaysOnBrightnessPercent: Int
        get() = prefs.getInt("pixel_art_always_on_brightness_percent", 5).coerceIn(0, 100)
        set(v) { prefs.edit().putInt("pixel_art_always_on_brightness_percent", v.coerceIn(0, 100)).apply() }
    var pixelArtCompact: Boolean
        get() = prefs.getBoolean("pixel_art_compact", false)
        set(v) { prefs.edit().putBoolean("pixel_art_compact", v).apply() }

    /** False until the first launch finished, so the app can open on the Settings tab once. */
    var firstLaunchCompleted: Boolean
        get() = prefs.getBoolean("first_launch_completed", false)
        set(v) { prefs.edit().putBoolean("first_launch_completed", v).apply() }
    var selectedPixelArtDesignId: String?
        get() = prefs.getString("pixel_art_selected_design", null)
        set(v) { prefs.edit().putString("pixel_art_selected_design", v).apply() }

    /** Design used by the general Pixel Art mode, chosen by name in the Pixel Art settings. */
    var pixelArtDefaultDesignId: String?
        get() = prefs.getString("pixel_art_default_design", "").orEmpty().ifEmpty { null }
        set(v) { prefs.edit().putString("pixel_art_default_design", v.orEmpty()).apply() }

    private fun encodeText(value: String): String =
        Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.NO_WRAP or Base64.URL_SAFE)
    private fun decodeText(value: String): String =
        runCatching { String(Base64.decode(value, Base64.NO_WRAP or Base64.URL_SAFE), Charsets.UTF_8) }.getOrDefault("")

    fun pixelArtDesigns(): List<PixelArtDesign> =
        prefs.getString("pixel_art_designs", "").orEmpty().split(';').mapNotNull { item ->
            val parts = item.split('~', limit = 5)
            if (parts.size != 5) return@mapNotNull null
            val rows = parts[2].toIntOrNull()?.coerceIn(3, 100) ?: return@mapNotNull null
            val columns = parts[3].toIntOrNull()?.coerceIn(3, 100) ?: return@mapNotNull null
            val colors = parts[4].split(',').mapNotNull { it.toIntOrNull() }
            PixelArtDesign(parts[0], decodeText(parts[1]), rows, columns,
                List(rows * columns) { colors.getOrElse(it) { 0 } })
        }

    private fun persistPixelArtDesigns(designs: List<PixelArtDesign>) {
        val encoded = designs.joinToString(";") { design ->
            listOf(design.id, encodeText(design.name), design.rows.toString(), design.columns.toString(),
                design.colors.take(design.rows * design.columns).joinToString(",")).joinToString("~")
        }
        prefs.edit().putString("pixel_art_designs", encoded).apply()
    }

    fun savePixelArtDesign(name: String, rows: Int, columns: Int, colors: List<Int>, existingId: String? = null): String {
        // App/contact assignments point to this ID. Editing a gallery item updates the same
        // record in place so every assignment continues following the edited artwork.
        // Built-in presets are read-only: an attempt to "update" one always creates a new entry.
        val id = existingId?.takeUnless { PresetPixelArt.isPreset(it) } ?: System.currentTimeMillis().toString()
        val safeRows = rows.coerceIn(3, 100)
        val safeColumns = columns.coerceIn(3, 100)
        val design = PixelArtDesign(id, name.trim().ifBlank { "Design" }, safeRows, safeColumns,
            List(safeRows * safeColumns) { colors.getOrElse(it) { 0 } })
        val all = pixelArtDesigns().toMutableList()
        val index = all.indexOfFirst { it.id == id }
        if (index >= 0) all[index] = design else all.add(0, design)
        persistPixelArtDesigns(all)
        selectedPixelArtDesignId = id
        return id
    }

    fun deletePixelArtDesign(id: String) {
        if (PresetPixelArt.isPreset(id)) return // the 24 built-in designs can never be deleted
        persistPixelArtDesigns(pixelArtDesigns().filterNot { it.id == id })
        if (selectedPixelArtDesignId == id) selectedPixelArtDesignId = null
        if (pixelArtDefaultDesignId == id) pixelArtDefaultDesignId = null
        prefs.all.keys.filter { it.startsWith("pixel_app_design_") || it.startsWith("pixel_contact_design_") }
            .forEach { key -> if (prefs.getString(key, null) == id) prefs.edit().remove(key).apply() }
    }

    /** Built-in presets first, then the user's own saved designs. */
    fun allPixelArtDesigns(): List<PixelArtDesign> = PresetPixelArt.designs + pixelArtDesigns()

    fun pixelArtDesign(id: String?): PixelArtDesign? =
        PresetPixelArt.byId(id) ?: id?.let { key -> pixelArtDesigns().firstOrNull { it.id == key } }

    fun appPixelArtDesign(pkg: String): String? = prefs.getString("pixel_app_design_$pkg", null)
    fun setAppPixelArtDesign(pkg: String, id: String?) {
        prefs.edit().apply { if (id == null) remove("pixel_app_design_$pkg") else putString("pixel_app_design_$pkg", id) }.apply()
    }
    var allAppsPixelArtDefaultEnabled: Boolean
        get() = prefs.getBoolean("all_apps_pixel_art_default_enabled", true)
        set(value) { prefs.edit().putBoolean("all_apps_pixel_art_default_enabled", value).apply() }

    /**
     * Pixel Art follows the ring's per-app enablement. It has no separate app switches, so an
     * app that is not selected for the ring never receives a black Pixel Art overlay either.
     */
    fun isAppPixelArtEnabled(pkg: String): Boolean = isAppEnabled(pkg)
    fun setAppPixelArtEnabled(pkg: String, enabled: Boolean) {
        val mode = allAppsPixelArtDefaultEnabled
        val key = if (mode) "pixel_app_override_on_$pkg" else "pixel_app_override_off_$pkg"
        prefs.edit().putBoolean(key, enabled).apply()
    }
    private fun pixelContactEnabledKey(pkg: String, sender: String) =
        "pixel_contact_enabled_${pkg}_${encodeText(normalizeContact(sender))}"
    fun isContactPixelArtEnabled(pkg: String, sender: String): Boolean =
        prefs.getBoolean(pixelContactEnabledKey(pkg, sender), true)
    fun setContactPixelArtEnabled(pkg: String, sender: String, enabled: Boolean) {
        val displayName = sender.trim()
        if (displayName.isNotBlank()) prefs.edit().putBoolean(pixelContactEnabledKey(pkg, displayName), enabled).apply()
    }
    private fun pixelContactKey(pkg: String, sender: String) =
        "pixel_contact_design_${pkg}_${encodeText(normalizeContact(sender))}"
    fun contactPixelArtDesign(pkg: String, sender: String): String? =
        prefs.getString(pixelContactKey(pkg, sender), null)
    fun setContactPixelArtDesign(pkg: String, sender: String, id: String?) {
        val displayName = sender.trim()
        if (displayName.isBlank()) return
        val key = pixelContactKey(pkg, displayName)
        prefs.edit().apply { if (id == null) remove(key) else putString(key, id) }.apply()
        rememberContactName(pkg, displayName)
    }
    fun resolvePixelArtDesign(pkg: String?, sender: String?): PixelArtDesign? {
        if (pkg != null && !isAppEnabled(pkg)) return null
        if (pkg != null && !sender.isNullOrBlank()) {
            val contactId = contactPixelArtDesign(pkg, sender)
            if (contactId != null) return pixelArtDesign(contactId)
        }
        val appId = pkg?.let(::appPixelArtDesign)
        return pixelArtDesign(appId ?: pixelArtDefaultDesignId)
    }

    /** Export all preferences, including Pixel Art designs, custom animation JSON, names, and app/contact assignments. */
    fun exportBackupJson(): String = SettingsBackup.encode(prefs.all)

    /** Restore a validated NotchGlow backup, replacing the complete preference set, including user-created artwork and animations. */
    fun restoreBackupJson(json: String): Boolean = runCatching {
        val values = SettingsBackup.decode(json) ?: error("Invalid or unsupported NotchGlow backup")
        val editor = prefs.edit().clear()
        values.forEach { (key, value) ->
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                else -> error("Unsupported preference type")
            }
        }
        migrateRetiredEffect(values, editor)
        editor.commit()
    }.getOrDefault(false)

    /** Double-tap the ring screen to reveal the real lock screen. */
    var doubleTapReveal: Boolean
        get() = prefs.getBoolean("double_tap_reveal", true)
        set(v) { prefs.edit().putBoolean("double_tap_reveal", v).apply() }

    var durationMs: Int
        get() = prefs.getInt("duration_ms", 3000)
        set(v) { prefs.edit().putInt("duration_ms", v).apply() }
    var keepUntilUnlock: Boolean
        get() = prefs.getBoolean("keep_until_unlock", true)
        set(v) { prefs.edit().putBoolean("keep_until_unlock", v).apply() }
    var blinkWhileLocked: Boolean
        get() = prefs.getBoolean("blink_while_locked", true)
        set(v) { prefs.edit().putBoolean("blink_while_locked", v).apply() }
    var blinkCycleSeconds: Int
        get() = prefs.getInt("blink_cycle_seconds", 2).coerceIn(1, 10)
        set(v) { prefs.edit().putInt("blink_cycle_seconds", v.coerceIn(1, 10)).apply() }
    var alwaysOnBrightnessPercent: Int
        get() = prefs.getInt("always_on_brightness_percent", 5).coerceIn(0, 100)
        set(v) { prefs.edit().putInt("always_on_brightness_percent", v.coerceIn(0, 100)).apply() }

    /** Preserve the previous behavior by default; users can opt out of global brightness changes. */
    var systemBrightnessOverride: Boolean
        get() = prefs.getBoolean("system_brightness_override", true)
        set(v) { prefs.edit().putBoolean("system_brightness_override", v).apply() }

    // ----- Battery-friendly screen-on modes -----
    var ringDisplayMode: RingDisplayMode
        get() = prefs.getString("ring_display_mode", null)
            ?.let { runCatching { RingDisplayMode.valueOf(it) }.getOrNull() }
            ?: if (prefs.contains("keep_until_unlock") && prefs.getBoolean("keep_until_unlock", false)) {
                RingDisplayMode.ALWAYS_ON
            } else {
                RingDisplayMode.LIMITED
            }
        set(v) { prefs.edit().putString("ring_display_mode", v.name).apply() }

    /** Mode 1: how long the screen stays on after a notification. */
    var limitedDurationMs: Int
        get() = prefs.getInt("limited_duration_ms", prefs.getInt("duration_ms", 3000)).coerceIn(1000, 60_000)
        set(v) { prefs.edit().putInt("limited_duration_ms", v.coerceIn(1000, 60_000)).apply() }
    var limitedBlinkEnabled: Boolean
        get() = prefs.getBoolean("limited_blink_enabled", false)
        set(v) { prefs.edit().putBoolean("limited_blink_enabled", v).apply() }
    var limitedBlinkOnMs: Int
        get() = prefs.getInt("limited_blink_on_ms", 1000).coerceIn(250, 10_000)
        set(v) { prefs.edit().putInt("limited_blink_on_ms", v.coerceIn(250, 10_000)).apply() }
    var limitedBlinkOffMs: Int
        get() = prefs.getInt("limited_blink_off_ms", 1000).coerceIn(250, 10_000)
        set(v) { prefs.edit().putInt("limited_blink_off_ms", v.coerceIn(250, 10_000)).apply() }

    /** Mode 2: one visible window, followed by a sleep interval, repeated. */
    var periodicOnMs: Int
        get() = prefs.getInt("periodic_on_ms", 10_000).coerceIn(1000, 60_000)
        set(v) { prefs.edit().putInt("periodic_on_ms", v.coerceIn(1000, 60_000)).apply() }
    var periodicIntervalMs: Int
        get() = prefs.getInt("periodic_interval_ms", 120_000).coerceIn(60_000, 3_600_000)
        set(v) { prefs.edit().putInt("periodic_interval_ms", v.coerceIn(60_000, 3_600_000)).apply() }
    var periodicBlinkEnabled: Boolean
        get() = prefs.getBoolean("periodic_blink_enabled", false)
        set(v) { prefs.edit().putBoolean("periodic_blink_enabled", v).apply() }
    var periodicBlinkOnMs: Int
        get() = prefs.getInt("periodic_blink_on_ms", 1000).coerceIn(250, 10_000)
        set(v) { prefs.edit().putInt("periodic_blink_on_ms", v.coerceIn(250, 10_000)).apply() }
    var periodicBlinkOffMs: Int
        get() = prefs.getInt("periodic_blink_off_ms", 1000).coerceIn(250, 10_000)
        set(v) { prefs.edit().putInt("periodic_blink_off_ms", v.coerceIn(250, 10_000)).apply() }
    /** 0 means unlimited (until the user turns the screen on). Defaults to a balanced 5 repeats. */
    var periodicRepeatCount: Int
        get() = prefs.getInt("periodic_repeat_count", 5).coerceIn(0, 999)
        set(v) { prefs.edit().putInt("periodic_repeat_count", v.coerceIn(0, 999)).apply() }

    /** Mode 3: how long Always on keeps the screen on. 0 means unlimited (until unlock). Defaults to 10 minutes. */
    var alwaysOnTimeoutMinutes: Int
        get() = prefs.getInt("always_on_timeout_minutes", 10).coerceIn(0, 1440)
        set(v) { prefs.edit().putInt("always_on_timeout_minutes", v.coerceIn(0, 1440)).apply() }
    var alwaysBlinkEnabled: Boolean
        get() = prefs.getBoolean("always_blink_enabled", prefs.getBoolean("blink_while_locked", true))
        set(v) { prefs.edit().putBoolean("always_blink_enabled", v).apply() }
    var alwaysBlinkOnMs: Int
        get() = prefs.getInt("always_blink_on_ms",
            prefs.getInt("blink_cycle_seconds", 2).coerceIn(1, 10) * 1000).coerceIn(250, 10_000)
        set(v) { prefs.edit().putInt("always_blink_on_ms", v.coerceIn(250, 10_000)).apply() }
    var alwaysBlinkOffMs: Int
        get() = prefs.getInt("always_blink_off_ms",
            prefs.getInt("blink_cycle_seconds", 2).coerceIn(1, 10) * 1000).coerceIn(250, 10_000)
        set(v) { prefs.edit().putInt("always_blink_off_ms", v.coerceIn(250, 10_000)).apply() }

    /** Blink drawing rate, shared by every display mode and by Pixel Art. */
    var blinkRenderQuality: BlinkRenderQuality
        get() = prefs.getString("blink_render_quality", null)
            ?.let { runCatching { BlinkRenderQuality.valueOf(it) }.getOrNull() }
            ?: BlinkRenderQuality.SMOOTH
        set(v) { prefs.edit().putString("blink_render_quality", v.name).apply() }

    /** Minimum gap between two ring windows for the same app. 0 disables the limit. */
    var notificationCooldownSec: Int
        get() = prefs.getInt("notification_cooldown_sec", 30).coerceIn(0, 300)
        set(v) { prefs.edit().putInt("notification_cooldown_sec", v.coerceIn(0, 300)).apply() }

    /** How notifications that arrive together are combined into one screen wake. */
    var mergeSimultaneousStyle: NotificationMergeStyle
        get() = prefs.getString("merge_simultaneous_style", null)
            ?.let { runCatching { NotificationMergeStyle.valueOf(it) }.getOrNull() }
            ?: NotificationMergeStyle.AUTO
        set(v) { prefs.edit().putString("merge_simultaneous_style", v.name).apply() }

    /**
     * Skip waking the screen while the proximity sensor reports the phone is covered (in a
     * pocket). The deferred ring is shown when the phone is taken out, if it happens in time.
     */
    var proximityGuardEnabled: Boolean
        get() = prefs.getBoolean("proximity_guard_enabled", false)
        set(v) { prefs.edit().putBoolean("proximity_guard_enabled", v).apply() }

    /** Keep the ongoing "NotchGlow is active" foreground notification. */
    var keepAliveNotificationEnabled: Boolean
        get() = prefs.getBoolean("keep_alive_notification_enabled", true)
        set(v) { prefs.edit().putBoolean("keep_alive_notification_enabled", v).apply() }

    /** Blink settings for the active display mode, shared by the ring and Pixel Art. */
    fun blinkConfigFor(mode: RingDisplayMode = ringDisplayMode): RingBlinkConfig = when (mode) {
        RingDisplayMode.LIMITED -> RingBlinkConfig(limitedBlinkEnabled, limitedBlinkOnMs.toLong(), limitedBlinkOffMs.toLong())
        RingDisplayMode.PERIODIC -> RingBlinkConfig(periodicBlinkEnabled, periodicBlinkOnMs.toLong(), periodicBlinkOffMs.toLong())
        RingDisplayMode.ALWAYS_ON -> RingBlinkConfig(alwaysBlinkEnabled, alwaysBlinkOnMs.toLong(), alwaysBlinkOffMs.toLong())
    }
    var thicknessDp: Float
        get() = prefs.getFloat("thickness_dp", 3f)
        set(v) { prefs.edit().putFloat("thickness_dp", v).apply() }
    var gapDp: Float
        get() = prefs.getFloat("gap_dp", 3f)
        set(v) { prefs.edit().putFloat("gap_dp", v).apply() }
    private fun legacyStyle(): RingStyle? =
        prefs.getString("style", null)?.let { runCatching { RingStyle.valueOf(it) }.getOrNull() }

    private fun migrateVisualStyleNames() {
        if (prefs.getBoolean("visual_style_names_migrated_v3", false)) return
        val alreadyMigratedV2 = prefs.getBoolean("visual_style_names_migrated_v2", false)
        val stored = prefs.getString("visual_style", null) ?: prefs.getString("style", null)
        val migrated = when (stored) {
            "GLASS", "FROSTED_GLASS", "PRISM" -> if (!alreadyMigratedV2) RingStyle.NEON else null
            "NEON" -> if (!alreadyMigratedV2) RingStyle.LED else null
            "LED" -> if (!alreadyMigratedV2) RingStyle.LED else null
            else -> null
        }
        prefs.edit().apply {
            if (migrated != null) putString("visual_style", migrated.name)
            putBoolean("visual_style_names_migrated_v3", true)
        }.apply()
    }

    var motionStyle: RingStyle
        get() = prefs.getString("motion_style", null)?.let { runCatching { RingStyle.valueOf(it) }.getOrNull() }
            ?.takeIf { it in setOf(RingStyle.SOLID, RingStyle.PULSE, RingStyle.SWEEP) }
            ?: legacyStyle()?.takeIf { it in setOf(RingStyle.SOLID, RingStyle.PULSE, RingStyle.SWEEP) }
            ?: RingStyle.SOLID
        set(v) {
            require(v in setOf(RingStyle.SOLID, RingStyle.PULSE, RingStyle.SWEEP))
            prefs.edit().putString("motion_style", v.name).apply()
        }

    var visualStyle: RingStyle
        get() {
            migrateVisualStyleNames()
            return prefs.getString("visual_style", null)
                ?.let { runCatching { RingStyle.valueOf(it) }.getOrNull() }
                ?.takeIf { it in RingStyle.visualStyles }
                ?: RingStyle.NEON
        }
        set(v) {
            require(v in RingStyle.visualStyles)
            prefs.edit().putString("visual_style", v.name).putBoolean("visual_style_names_migrated_v3", true).apply()
        }
    var defaultColor: Int
        get() = prefs.getInt("default_color", Color.parseColor("#00E5FF"))
        set(v) { prefs.edit().putInt("default_color", v).apply() }
    /** True once the user has explicitly picked a default ring color. */
    fun hasCustomDefaultColor(): Boolean = prefs.contains("default_color")
    fun clearDefaultColor() { prefs.edit().remove("default_color").apply() }
    var useNotificationColor: Boolean
        get() = prefs.getBoolean("use_notification_color", true)
        set(v) { prefs.edit().putBoolean("use_notification_color", v).apply() }

    var blendSegments: Boolean
        get() = prefs.getBoolean("blend_segments", false)
        set(v) { prefs.edit().putBoolean("blend_segments", v).apply() }

    /** Split the ring into up to five app-colored arcs when multiple apps notify. */
    var splitNotificationColors: Boolean
        get() = prefs.getBoolean("split_notification_colors", true)
        set(v) { prefs.edit().putBoolean("split_notification_colors", v).apply() }

    var manualCutout: Boolean
        get() = true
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
        get() = prefs.getBoolean("show_app_icon", false)
        set(v) { prefs.edit().putBoolean("show_app_icon", v).apply() }
    var segmentCount: Int
        get() = prefs.getInt("segment_count", 1).coerceIn(1, 8)
        set(v) { prefs.edit().putInt("segment_count", v.coerceIn(1, 8)).apply() }
    var nestedRingCount: Int
        get() = prefs.getInt("nested_ring_count", 1).coerceIn(1, 4)
        set(v) { prefs.edit().putInt("nested_ring_count", v.coerceIn(1, 4)).apply() }

    private val segmentDefaults = intArrayOf(
        Color.RED, Color.rgb(255, 145, 0), Color.YELLOW, Color.GREEN,
        Color.CYAN, Color.BLUE, Color.rgb(101, 31, 255), Color.MAGENTA
    )
    private val nestedDefaults = intArrayOf(Color.CYAN, Color.MAGENTA, Color.GREEN, Color.YELLOW)

    fun segmentColor(index: Int): Int =
        prefs.getInt("segment_color_$index", segmentDefaults[index.mod(segmentDefaults.size)])
    fun setSegmentColor(index: Int, color: Int) { prefs.edit().putInt("segment_color_$index", color).apply() }
    fun resetSegmentColor(index: Int) { prefs.edit().remove("segment_color_$index").apply() }
    fun nestedColor(index: Int): Int =
        prefs.getInt("nested_color_$index", nestedDefaults[index.mod(nestedDefaults.size)])
    fun setNestedColor(index: Int, color: Int) { prefs.edit().putInt("nested_color_$index", color).apply() }
    fun resetNestedColor(index: Int) { prefs.edit().remove("nested_color_$index").apply() }

    fun appColor(pkg: String): Int? = if (prefs.contains("color_$pkg")) prefs.getInt("color_$pkg", 0) else null
    fun setAppColor(pkg: String, color: Int?) {
        prefs.edit().apply { if (color == null) remove("color_$pkg") else putInt("color_$pkg", color) }.apply()
    }
    var allAppsDefaultEnabled: Boolean
        get() = prefs.getBoolean("all_apps_default_enabled", true)
        set(value) { prefs.edit().putBoolean("all_apps_default_enabled", value).apply() }

    fun isAppEnabled(pkg: String): Boolean {
        val mode = allAppsDefaultEnabled
        val key = if (mode) "app_override_on_$pkg" else "app_override_off_$pkg"
        if (prefs.contains(key)) return prefs.getBoolean(key, mode)
        val legacyKey = "app_enabled_$pkg"
        if (prefs.contains(legacyKey)) return prefs.getBoolean(legacyKey, mode && !isSensitivePackage(pkg))
        return mode && !isSensitivePackage(pkg)
    }
    fun setAppEnabled(pkg: String, enabled: Boolean) {
        val mode = allAppsDefaultEnabled
        val key = if (mode) "app_override_on_$pkg" else "app_override_off_$pkg"
        prefs.edit().putBoolean(key, enabled).apply()
    }

    private fun appMotionKey(pkg: String) = "app_motion_style_$pkg"
    // ---- Custom animations (AI-made JSON, "Add new animations") ----
    // Each animation lives in one of RingStyle.customSlots, so the normal visual-style plumbing
    // (global, per app, per contact, backup/restore) keeps working with no further changes.
    private fun customJsonKey(slot: RingStyle) = "custom_animation_json_${slot.name}"
    private fun customNameKey(slot: RingStyle) = "custom_animation_name_${slot.name}"

    fun customAnimationJson(slot: RingStyle): String? =
        if (slot in RingStyle.customSlots) prefs.getString(customJsonKey(slot), null)
            ?.takeIf { it.contains("\"format\"") && it.contains("notchglow-scene") } else null

    fun customAnimations(): List<CustomAnimationEntry> = RingStyle.customSlots.mapNotNull { slot ->
        val json = customAnimationJson(slot) ?: return@mapNotNull null
        CustomAnimationEntry(slot, prefs.getString(customNameKey(slot), null)?.ifBlank { null } ?: "Custom")
    }

    /** Stores an already validated scene in the first free scene slot; null when all slots are used. */
    fun addCustomAnimation(name: String, json: String): RingStyle? {
        val slot = RingStyle.customSlots.firstOrNull { customAnimationJson(it) == null } ?: return null
        prefs.edit().putString(customJsonKey(slot), json).putString(customNameKey(slot), name).apply()
        return slot
    }

    /** Removes an animation and switches every place that used it back to the default effect. */
    fun deleteCustomAnimation(slot: RingStyle) {
        if (slot !in RingStyle.customSlots) return
        val edit = prefs.edit()
        edit.remove(customJsonKey(slot)).remove(customNameKey(slot))
        for ((key, value) in prefs.all) {
            if (value != slot.name) continue
            when {
                key == "visual_style" -> edit.putString(key, RingStyle.NEON.name)
                key == "style" -> edit.remove(key)
                key.startsWith("app_visual_style_") || key.startsWith("contact_visual_style_") -> edit.remove(key)
            }
        }
        edit.apply()
    }

    private fun appVisualKey(pkg: String) = "app_visual_style_$pkg"
    fun appMotionStyle(pkg: String): RingStyle? = prefs.getString(appMotionKey(pkg), null)
        ?.let { runCatching { RingStyle.valueOf(it) }.getOrNull() }
        ?.takeIf { it in setOf(RingStyle.SOLID, RingStyle.PULSE, RingStyle.SWEEP) }
    fun setAppMotionStyle(pkg: String, style: RingStyle?) {
        prefs.edit().apply { if (style == null) remove(appMotionKey(pkg)) else putString(appMotionKey(pkg), style.name) }.apply()
    }
    fun appVisualStyle(pkg: String): RingStyle? = prefs.getString(appVisualKey(pkg), null)
        ?.let { runCatching { RingStyle.valueOf(it) }.getOrNull() }
        ?.takeIf { it in RingStyle.visualStyles }
    fun setAppVisualStyle(pkg: String, style: RingStyle?) {
        prefs.edit().apply { if (style == null) remove(appVisualKey(pkg)) else putString(appVisualKey(pkg), style.name) }.apply()
    }

    private fun contactModeKey(pkg: String, sender: String, mode: String) =
        "contact_${mode}_${pkg}_${encodedContactName(normalizeContact(sender))}"
    private fun rememberContactName(pkg: String, sender: String) {
        val displayName = sender.trim()
        if (displayName.isBlank()) return
        val names = prefs.getStringSet(contactNamesKey(pkg), emptySet()).orEmpty().toMutableSet()
        if (names.none { normalizeContact(it) == normalizeContact(displayName) }) {
            names.add(displayName)
            prefs.edit().putStringSet(contactNamesKey(pkg), names).apply()
        }
    }
    fun contactMotionStyle(pkg: String, sender: String): RingStyle? =
        prefs.getString(contactModeKey(pkg, sender, "motion_style"), null)
            ?.let { runCatching { RingStyle.valueOf(it) }.getOrNull() }
            ?.takeIf { it in setOf(RingStyle.SOLID, RingStyle.PULSE, RingStyle.SWEEP) }
    fun setContactMotionStyle(pkg: String, sender: String, style: RingStyle?) {
        if (sender.isBlank()) return
        val key = contactModeKey(pkg, sender, "motion_style")
        prefs.edit().apply { if (style == null) remove(key) else putString(key, style.name) }.apply()
        rememberContactName(pkg, sender)
    }
    fun contactVisualStyle(pkg: String, sender: String): RingStyle? =
        prefs.getString(contactModeKey(pkg, sender, "visual_style"), null)
            ?.let { runCatching { RingStyle.valueOf(it) }.getOrNull() }
            ?.takeIf { it in RingStyle.visualStyles }
    fun setContactVisualStyle(pkg: String, sender: String, style: RingStyle?) {
        if (sender.isBlank()) return
        val key = contactModeKey(pkg, sender, "visual_style")
        prefs.edit().apply { if (style == null) remove(key) else putString(key, style.name) }.apply()
        rememberContactName(pkg, sender)
    }
    // A contact can either inherit the app's appearance and only override its color,
    // or be fully customized with the same options an app has.
    private fun contactFieldKey(pkg: String, sender: String, field: String) =
        "contact_${field}_${pkg}_${encodedContactName(normalizeContact(sender))}"

    fun isContactCustomized(pkg: String, sender: String): Boolean {
        if (sender.isBlank()) return false
        val key = contactFieldKey(pkg, sender, "customized")
        return prefs.getBoolean(key,
            prefs.contains(contactModeKey(pkg, sender, "motion_style")) ||
                prefs.contains(contactModeKey(pkg, sender, "visual_style")))
    }
    fun setContactCustomized(pkg: String, sender: String, customized: Boolean) {
        if (sender.isBlank()) return
        prefs.edit().putBoolean(contactFieldKey(pkg, sender, "customized"), customized).apply()
        rememberContactName(pkg, sender)
    }

    /** Remove every per-contact override except the contact color itself. */
    fun clearContactCustomization(pkg: String, sender: String) {
        if (sender.isBlank()) return
        val suffix = "_${pkg}_${encodedContactName(normalizeContact(sender))}"
        val editor = prefs.edit()
        prefs.all.keys.filter {
            it.startsWith("contact_") && it.endsWith(suffix) && !it.startsWith("contact_color_")
        }.forEach { editor.remove(it) }
        editor.apply()
    }

    /** Remove a saved contact completely (color and every customization). */
    fun deleteContact(pkg: String, sender: String) {
        val displayName = sender.trim()
        val normalized = normalizeContact(displayName)
        if (normalized.isBlank()) return
        val suffix = "_${pkg}_${encodedContactName(normalized)}"
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("contact_") && it.endsWith(suffix) }.forEach { editor.remove(it) }
        editor.apply()
        val names = prefs.getStringSet(contactNamesKey(pkg), emptySet()).orEmpty()
            .filterNot { normalizeContact(it) == normalized }.toSet()
        prefs.edit().putStringSet(contactNamesKey(pkg), names).apply()
    }

    fun isContactMultiColorEnabled(pkg: String, sender: String): Boolean =
        prefs.getBoolean(contactFieldKey(pkg, sender, "multi_color_enabled"), false)
    fun setContactMultiColorEnabled(pkg: String, sender: String, enabled: Boolean) {
        if (sender.isBlank()) return
        prefs.edit().apply {
            putBoolean(contactFieldKey(pkg, sender, "multi_color_enabled"), enabled)
            if (enabled) {
                val countKey = contactFieldKey(pkg, sender, "segment_count")
                if (!prefs.contains(countKey)) putInt(countKey, appSegmentCount(pkg))
                val blendKey = contactFieldKey(pkg, sender, "blend_segments")
                if (!prefs.contains(blendKey)) putBoolean(blendKey, appBlendSegments(pkg))
                for (index in 0 until 8) {
                    val key = contactFieldKey(pkg, sender, "segment_color_$index")
                    if (!prefs.contains(key)) putInt(key, appSegmentColor(pkg, index))
                }
            }
        }.apply()
        rememberContactName(pkg, sender)
    }
    fun contactSegmentCount(pkg: String, sender: String): Int =
        prefs.getInt(contactFieldKey(pkg, sender, "segment_count"), appSegmentCount(pkg)).coerceIn(1, 8)
    fun setContactSegmentCount(pkg: String, sender: String, count: Int) {
        if (sender.isBlank()) return
        prefs.edit().putInt(contactFieldKey(pkg, sender, "segment_count"), count.coerceIn(1, 8)).apply()
        rememberContactName(pkg, sender)
    }
    fun contactSegmentColor(pkg: String, sender: String, index: Int): Int =
        prefs.getInt(contactFieldKey(pkg, sender, "segment_color_$index"), appSegmentColor(pkg, index))
    fun setContactSegmentColor(pkg: String, sender: String, index: Int, color: Int) {
        if (sender.isBlank()) return
        prefs.edit().putInt(contactFieldKey(pkg, sender, "segment_color_$index"), color).apply()
        rememberContactName(pkg, sender)
    }
    fun resetContactSegmentColor(pkg: String, sender: String, index: Int) {
        prefs.edit().remove(contactFieldKey(pkg, sender, "segment_color_$index")).apply()
    }
    fun contactBlendSegments(pkg: String, sender: String): Boolean =
        prefs.getBoolean(contactFieldKey(pkg, sender, "blend_segments"), appBlendSegments(pkg))
    fun setContactBlendSegments(pkg: String, sender: String, enabled: Boolean) {
        if (sender.isBlank()) return
        prefs.edit().putBoolean(contactFieldKey(pkg, sender, "blend_segments"), enabled).apply()
        rememberContactName(pkg, sender)
    }

    fun isContactNestedRingsEnabled(pkg: String, sender: String): Boolean =
        prefs.getBoolean(contactFieldKey(pkg, sender, "nested_rings_enabled"), false)
    fun setContactNestedRingsEnabled(pkg: String, sender: String, enabled: Boolean) {
        if (sender.isBlank()) return
        prefs.edit().apply {
            putBoolean(contactFieldKey(pkg, sender, "nested_rings_enabled"), enabled)
            if (enabled) {
                val countKey = contactFieldKey(pkg, sender, "nested_ring_count")
                if (!prefs.contains(countKey)) putInt(countKey, appNestedRingCount(pkg))
                for (index in 0 until 4) {
                    val key = contactFieldKey(pkg, sender, "nested_color_$index")
                    if (!prefs.contains(key)) putInt(key, appNestedColor(pkg, index))
                }
            }
        }.apply()
        rememberContactName(pkg, sender)
    }
    fun contactNestedRingCount(pkg: String, sender: String): Int =
        prefs.getInt(contactFieldKey(pkg, sender, "nested_ring_count"), appNestedRingCount(pkg)).coerceIn(1, 4)
    fun setContactNestedRingCount(pkg: String, sender: String, count: Int) {
        if (sender.isBlank()) return
        prefs.edit().putInt(contactFieldKey(pkg, sender, "nested_ring_count"), count.coerceIn(1, 4)).apply()
        rememberContactName(pkg, sender)
    }
    fun contactNestedColor(pkg: String, sender: String, index: Int): Int =
        prefs.getInt(contactFieldKey(pkg, sender, "nested_color_$index"), appNestedColor(pkg, index))
    fun setContactNestedColor(pkg: String, sender: String, index: Int, color: Int) {
        if (sender.isBlank()) return
        prefs.edit().putInt(contactFieldKey(pkg, sender, "nested_color_$index"), color).apply()
        rememberContactName(pkg, sender)
    }
    fun resetContactNestedColor(pkg: String, sender: String, index: Int) {
        prefs.edit().remove(contactFieldKey(pkg, sender, "nested_color_$index")).apply()
    }

    fun isContactSizeEnabled(pkg: String, sender: String): Boolean =
        prefs.getBoolean(contactFieldKey(pkg, sender, "size_enabled"), false)
    fun setContactSizeEnabled(pkg: String, sender: String, enabled: Boolean) {
        if (sender.isBlank()) return
        prefs.edit().apply {
            putBoolean(contactFieldKey(pkg, sender, "size_enabled"), enabled)
            if (enabled) {
                val thicknessKey = contactFieldKey(pkg, sender, "thickness_dp")
                if (!prefs.contains(thicknessKey)) putFloat(thicknessKey, appThicknessDp(pkg))
                val radiusKey = contactFieldKey(pkg, sender, "radius_dp")
                if (!prefs.contains(radiusKey)) putFloat(radiusKey, appRadiusDp(pkg))
            }
        }.apply()
        rememberContactName(pkg, sender)
    }
    fun contactThicknessDp(pkg: String, sender: String): Float =
        prefs.getFloat(contactFieldKey(pkg, sender, "thickness_dp"), appThicknessDp(pkg))
    fun setContactThicknessDp(pkg: String, sender: String, v: Float) {
        if (sender.isBlank()) return
        prefs.edit().putFloat(contactFieldKey(pkg, sender, "thickness_dp"), v).apply()
        rememberContactName(pkg, sender)
    }
    fun contactRadiusDp(pkg: String, sender: String): Float =
        prefs.getFloat(contactFieldKey(pkg, sender, "radius_dp"), appRadiusDp(pkg))
    fun setContactRadiusDp(pkg: String, sender: String, v: Float) {
        if (sender.isBlank()) return
        prefs.edit().putFloat(contactFieldKey(pkg, sender, "radius_dp"), v).apply()
        rememberContactName(pkg, sender)
    }

    fun resolveMotionStyle(pkg: String?, sender: String?): RingStyle {
        if (pkg == null) return motionStyle
        if (!sender.isNullOrBlank() && isContactCustomized(pkg, sender)) {
            contactMotionStyle(pkg, sender)?.let { return it }
        }
        return appMotionStyle(pkg) ?: motionStyle
    }

    /** Per-app "Customize" mode: the app may pick its own visual effect and ring size. */
    fun isAppCustomized(pkg: String): Boolean =
        prefs.getBoolean("app_customized_$pkg", prefs.contains(appVisualKey(pkg)))
    fun setAppCustomized(pkg: String, customized: Boolean) {
        prefs.edit().putBoolean("app_customized_$pkg", customized).apply()
    }
    /** Visual effect the app currently uses: its own one in Customize mode, otherwise the global one. */
    fun effectiveAppVisualStyle(pkg: String): RingStyle =
        if (isAppCustomized(pkg)) appVisualStyle(pkg) ?: visualStyle else visualStyle
    fun resolveVisualStyle(pkg: String?, sender: String?): RingStyle {
        if (pkg == null) return visualStyle
        if (!sender.isNullOrBlank() && isContactCustomized(pkg, sender)) {
            contactVisualStyle(pkg, sender)?.let { return it }
        }
        return effectiveAppVisualStyle(pkg)
    }

    // App-specific ring size (thickness + cutout diameter); only honored in Customize mode.
    fun isAppSizeEnabled(pkg: String): Boolean = prefs.getBoolean("app_size_enabled_$pkg", false)
    fun setAppSizeEnabled(pkg: String, enabled: Boolean) {
        prefs.edit().apply {
            putBoolean("app_size_enabled_$pkg", enabled)
            if (enabled) {
                if (!prefs.contains("app_thickness_dp_$pkg")) putFloat("app_thickness_dp_$pkg", thicknessDp)
                if (!prefs.contains("app_radius_dp_$pkg")) putFloat("app_radius_dp_$pkg", manualRadiusDp)
            }
        }.apply()
    }
    fun appThicknessDp(pkg: String): Float = prefs.getFloat("app_thickness_dp_$pkg", thicknessDp)
    fun setAppThicknessDp(pkg: String, v: Float) { prefs.edit().putFloat("app_thickness_dp_$pkg", v).apply() }
    fun appRadiusDp(pkg: String): Float = prefs.getFloat("app_radius_dp_$pkg", manualRadiusDp)
    fun setAppRadiusDp(pkg: String, v: Float) { prefs.edit().putFloat("app_radius_dp_$pkg", v).apply() }
    private fun appSizeActive(pkg: String?): Boolean =
        pkg != null && isAppCustomized(pkg) && isAppSizeEnabled(pkg)
    fun resolveThicknessDp(pkg: String?, sender: String? = null): Float {
        if (pkg != null && !sender.isNullOrBlank() && isContactCustomized(pkg, sender) && isContactSizeEnabled(pkg, sender)) {
            return contactThicknessDp(pkg, sender)
        }
        return if (appSizeActive(pkg)) appThicknessDp(pkg!!) else thicknessDp
    }
    fun resolveRadiusDp(pkg: String?, sender: String? = null): Float {
        if (pkg != null && !sender.isNullOrBlank() && isContactCustomized(pkg, sender) && isContactSizeEnabled(pkg, sender)) {
            return contactRadiusDp(pkg, sender)
        }
        return if (appSizeActive(pkg)) appRadiusDp(pkg!!) else manualRadiusDp
    }

    // Per-app appearance overrides are opt-in. When disabled, the app inherits
    // the corresponding global multi-color or nested-ring configuration.
    fun isAppMultiColorEnabled(pkg: String): Boolean =
        prefs.getBoolean("app_multi_color_enabled_$pkg", false)
    fun setAppMultiColorEnabled(pkg: String, enabled: Boolean) {
        prefs.edit().apply {
            putBoolean("app_multi_color_enabled_$pkg", enabled)
            if (enabled) {
                if (!prefs.contains("app_segment_count_$pkg")) putInt("app_segment_count_$pkg", segmentCount)
                if (!prefs.contains("app_blend_segments_$pkg")) putBoolean("app_blend_segments_$pkg", blendSegments)
                for (index in 0 until 8) {
                    val key = "app_segment_color_${pkg}_$index"
                    if (!prefs.contains(key)) putInt(key, segmentColor(index))
                }
            }
        }.apply()
    }
    fun appSegmentCount(pkg: String): Int =
        prefs.getInt("app_segment_count_$pkg", segmentCount).coerceIn(1, 8)
    fun setAppSegmentCount(pkg: String, count: Int) {
        prefs.edit().putInt("app_segment_count_$pkg", count.coerceIn(1, 8)).apply()
    }
    fun appSegmentColor(pkg: String, index: Int): Int =
        prefs.getInt("app_segment_color_${pkg}_$index", segmentColor(index))
    fun setAppSegmentColor(pkg: String, index: Int, color: Int) {
        prefs.edit().putInt("app_segment_color_${pkg}_$index", color).apply()
    }
    fun resetAppSegmentColor(pkg: String, index: Int) { prefs.edit().remove("app_segment_color_${pkg}_$index").apply() }
    fun appBlendSegments(pkg: String): Boolean =
        prefs.getBoolean("app_blend_segments_$pkg", blendSegments)
    fun setAppBlendSegments(pkg: String, enabled: Boolean) {
        prefs.edit().putBoolean("app_blend_segments_$pkg", enabled).apply()
    }

    fun isAppNestedRingsEnabled(pkg: String): Boolean =
        prefs.getBoolean("app_nested_rings_enabled_$pkg", false)
    fun setAppNestedRingsEnabled(pkg: String, enabled: Boolean) {
        prefs.edit().apply {
            putBoolean("app_nested_rings_enabled_$pkg", enabled)
            if (enabled) {
                if (!prefs.contains("app_nested_ring_count_$pkg")) putInt("app_nested_ring_count_$pkg", nestedRingCount)
                for (index in 0 until 4) {
                    val key = "app_nested_color_${pkg}_$index"
                    if (!prefs.contains(key)) putInt(key, nestedColor(index))
                }
            }
        }.apply()
    }
    fun appNestedRingCount(pkg: String): Int =
        prefs.getInt("app_nested_ring_count_$pkg", nestedRingCount).coerceIn(1, 4)
    fun setAppNestedRingCount(pkg: String, count: Int) {
        prefs.edit().putInt("app_nested_ring_count_$pkg", count.coerceIn(1, 4)).apply()
    }
    fun appNestedColor(pkg: String, index: Int): Int =
        prefs.getInt("app_nested_color_${pkg}_$index", nestedColor(index))
    fun setAppNestedColor(pkg: String, index: Int, color: Int) {
        prefs.edit().putInt("app_nested_color_${pkg}_$index", color).apply()
    }
    fun resetAppNestedColor(pkg: String, index: Int) { prefs.edit().remove("app_nested_color_${pkg}_$index").apply() }

    fun hasAppAppearanceOverride(pkg: String): Boolean =
        appColor(pkg) != null || isAppMultiColorEnabled(pkg) || isAppNestedRingsEnabled(pkg)


    private fun normalizeContact(name: String): String = ContactNameMatcher.normalize(name)

    private fun encodedContactName(name: String): String =
        Base64.encodeToString(name.toByteArray(Charsets.UTF_8), Base64.NO_WRAP or Base64.URL_SAFE)

    private fun contactKey(pkg: String, name: String): String =
        "contact_color_${pkg}_${encodedContactName(normalizeContact(name))}"

    // Existing installs stored keys using trim + lowercase only. Keep reading
    // those keys so this matcher upgrade never discards saved contact colors.
    private fun legacyContactKey(pkg: String, name: String): String =
        "contact_color_${pkg}_${encodedContactName(name.trim().lowercase(Locale.ROOT))}"
    private fun contactNamesKey(pkg: String) = "contact_names_${pkg}"

    fun contactNames(pkg: String): List<String> =
        prefs.getStringSet(contactNamesKey(pkg), emptySet()).orEmpty().toList().sortedBy { it.lowercase() }

    fun contactColor(pkg: String, sender: String): Int? {
        val currentKey = contactKey(pkg, sender)
        if (prefs.contains(currentKey)) return prefs.getInt(currentKey, 0)
        val legacyKey = legacyContactKey(pkg, sender)
        return if (prefs.contains(legacyKey)) prefs.getInt(legacyKey, 0) else null
    }

    fun setContactColor(pkg: String, name: String, color: Int?) {
        val displayName = name.trim()
        val normalized = normalizeContact(displayName)
        if (normalized.isBlank()) return
        val names = prefs.getStringSet(contactNamesKey(pkg), emptySet()).orEmpty().toMutableSet()
        val existing = names.firstOrNull { normalizeContact(it) == normalized }
        val key = contactKey(pkg, displayName)
        val legacyKeys = listOf(displayName, existing).filterNotNull()
            .map { legacyContactKey(pkg, it) }.distinct()
        if (color == null) {
            prefs.edit().apply {
                remove(key)
                legacyKeys.forEach { remove(it) }
            }.apply()
            existing?.let { names.remove(it) }
        } else {
            if (existing != null) names.remove(existing)
            names.add(displayName)
            prefs.edit().apply {
                putInt(key, color)
                legacyKeys.forEach { if (it != key) remove(it) }
            }.apply()
        }
        prefs.edit().putStringSet(contactNamesKey(pkg), names).apply()
    }

    fun resolveColor(pkg: String, notificationColor: Int, senderName: String? = null): Int {
        // Contact rules are optional customization. A malformed or unavailable
        // rule must never prevent the normal app/default color path from working.
        senderName?.takeIf { it.isNotBlank() }
            ?.let { sender -> runCatching { contactColor(pkg, sender) }.getOrNull() }
            ?.let { return it }
        appColor(pkg)?.let { return it }
        if (useNotificationColor && notificationColor != 0) return notificationColor
        return defaultColor
    }
    private companion object {
        @Volatile var sensitiveCache: Set<String>? = null
        val KNOWN_SENSITIVE_PACKAGES = setOf(
            "com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage",
            "com.oneplus.deskclock", "com.coloros.alarmclock", "com.oplus.alarmclock",
            "com.huawei.deskclock", "com.vivo.alarmclock", "com.asus.deskclock",
            "com.google.android.dialer", "com.android.dialer", "com.android.incallui",
            "com.samsung.android.dialer", "com.samsung.android.incallui", "com.android.phone",
            "com.android.server.telecom", "com.android.contacts", "com.miui.voip",
            "com.oneplus.dialer", "com.coloros.phone", "com.oplus.dialer"
        )
    }
}

