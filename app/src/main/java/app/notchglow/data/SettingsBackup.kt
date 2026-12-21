package app.notchglow.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Serialises the complete preference set to a portable JSON document.
 *
 * Pixel Art designs, custom animation JSON/name records, and their app/contact assignments are
 * stored in SharedPreferences. Serialising every supported preference therefore carries the
 * complete user-created galleries and the rules that select them into the backup.
 */
object SettingsBackup {
    const val FORMAT = "notchglow-settings-backup"
    const val VERSION = 1

    /** Runtime-only keys: they describe the current phone's borrowed brightness, not settings. */
    private val TRANSIENT_KEYS = setOf("sys_brightness_backup", "sys_brightness_mode_backup")

    fun encode(preferences: Map<String, *>): String {
        val values = JSONObject()
        preferences.forEach { (key, value) ->
            if (key in TRANSIENT_KEYS) return@forEach
            val entry = JSONObject()
            when (value) {
                is String -> entry.put("type", "string").put("value", value)
                is Boolean -> entry.put("type", "boolean").put("value", value)
                is Int -> entry.put("type", "int").put("value", value)
                is Long -> entry.put("type", "long").put("value", value)
                is Float -> entry.put("type", "float").put("value", value.toDouble())
                is Set<*> -> {
                    require(value.all { it is String }) { "Unsupported string-set value for key: $key" }
                    entry.put("type", "string_set")
                    entry.put("value", JSONArray(value.map { it as String }))
                }
                else -> error("Unsupported preference type for key: $key")
            }
            values.put(key, entry)
        }
        return JSONObject().put("format", FORMAT).put("version", VERSION)
            .put("preferences", values).toString(2)
    }

    /** Returns the restored preference map, or null when the document is invalid or unsupported. */
    fun decode(json: String): Map<String, Any>? = runCatching {
        val root = JSONObject(json)
        require(root.optString("format") == FORMAT && root.optInt("version") == VERSION)
        val values = root.getJSONObject("preferences")
        val result = LinkedHashMap<String, Any>()
        val keys = values.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key in TRANSIENT_KEYS) continue
            val entry = values.getJSONObject(key)
            when (entry.getString("type")) {
                "string" -> result[key] = entry.getString("value")
                "boolean" -> result[key] = entry.getBoolean("value")
                "int" -> result[key] = entry.getInt("value")
                "long" -> result[key] = entry.getLong("value")
                "float" -> result[key] = entry.getDouble("value").toFloat()
                "string_set" -> {
                    val array = entry.getJSONArray("value")
                    result[key] = (0 until array.length()).map { array.getString(it) }.toSet()
                }
                else -> error("Unsupported preference type")
            }
        }
        result
    }.getOrNull()
}
