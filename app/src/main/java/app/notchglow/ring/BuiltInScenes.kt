package app.notchglow.ring

import android.content.Context

/** Built-in scene animations bundled with the app; same JSON format as user-imported ones. */
internal object BuiltInScenes {
    private val files = mapOf(
        RingStyle.WAVES to "water_waves",
        RingStyle.LIQUID to "liquid",
        RingStyle.VOLCANO to "volcano",
        RingStyle.CRYSTAL to "crystal"
    )
    private val cache = HashMap<RingStyle, CustomSceneSpec>()

    fun load(context: Context, style: RingStyle): CustomSceneSpec? {
        cache[style]?.let { return it }
        val name = files[style] ?: return null
        val spec = runCatching {
            context.assets.open("scenes/$name.json").bufferedReader().use { it.readText() }
        }.getOrNull()?.let(CustomSceneSpec::parse) ?: return null
        cache[style] = spec
        return spec
    }
}
