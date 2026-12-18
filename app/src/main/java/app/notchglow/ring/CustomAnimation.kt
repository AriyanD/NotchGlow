package app.notchglow.ring

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot
import kotlin.math.max

/** Shapes a custom (AI-made) animation layer can draw. */
internal enum class CustomShape { CIRCLE, RING, ELLIPSE, RECT, POLYGON, STAR, HEART, LINE, PATH }

/** One motion channel: [amount] and [speed] (cycles per second). */
internal class CustomMotion(val amount: Float, val speed: Float)

internal class CustomLayer(
    val shape: CustomShape,
    val x: Float,
    val y: Float,
    /** Radius for circle / ring / polygon / star / heart; scale for path. */
    val size: Float,
    /** Full width / height for ellipse, rect; [w] is the length for line. */
    val w: Float,
    val h: Float,
    val sides: Int,
    val inner: Float,
    /** Flat x,y,x,y... list in -1..1 units, only for PATH. */
    val points: FloatArray,
    val fill: Int?,
    val stroke: Int?,
    val strokeWidth: Float,
    val alpha: Float,
    /** True when the colors of this layer should follow the ring color the user picked. */
    val tint: Boolean,
    val glow: Float,
    val count: Int,
    val radius: Float,
    val startAngle: Float,
    val outward: Boolean,
    val rotation: Float,
    val orbit: Float,
    val spin: Float,
    val pulse: CustomMotion?,
    val blink: CustomMotion?,
    val wobble: CustomMotion?,
    val driftDistance: Float,
    val driftPeriod: Float
)

internal class CustomRing(
    val radius: Float,
    val width: Float,
    val color: Int,
    val tint: Boolean,
    val glow: Float,
    val dashes: Int,
    val spin: Float
)

/** A validated custom animation, ready to be drawn by [CustomAnimationRenderer]. */
internal class CustomAnimationSpec(
    val name: String,
    val animated: Boolean,
    val ring: CustomRing?,
    val layers: List<CustomLayer>,
    /** The JSON text this spec was parsed from; this is what gets stored. */
    val json: String
) {
    /** Furthest distance from the camera (design units) the animation can reach. */
    val extent: Float = run {
        var reach = 0f
        for (l in layers) {
            val body = max(l.size, max(l.w, l.h)) * (1f + (l.pulse?.amount ?: 0f)) * (if (l.glow > 0f) 1.9f else 1.1f)
            reach = max(reach, hypot(l.x, l.y) + l.radius + (l.wobble?.amount ?: 0f) + l.driftDistance + body)
        }
        ring?.let { reach = max(reach, it.radius + it.width * 2.5f) }
        (reach + 8f).coerceIn(60f, 230f)
    }

    companion object {
        const val FORMAT = "notchglow-animation"
        private const val MAX_CHARS = 64_000
        private const val MAX_LAYERS = 40
        private const val MAX_COUNT = 48
        private const val MAX_INSTANCES = 300
        private const val MAX_POINTS = 40

        /** Reads the JSON an AI chat answered with. Returns null when it is not usable. */
        fun parse(raw: String): CustomAnimationSpec? {
            if (raw.length > MAX_CHARS) return null
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val text = raw.substring(start, end + 1)
            val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
            val format = root.optString("format", FORMAT)
            if (format.isNotEmpty() && format != FORMAT) return null

            val name = root.optString("name", "").trim().take(20).ifBlank { "Custom" }
            val animated = root.optBoolean("animated", true)

            val layers = ArrayList<CustomLayer>()
            val arr = root.optJSONArray("layers") ?: JSONArray()
            var instances = 0
            for (i in 0 until minOf(arr.length(), MAX_LAYERS)) {
                val layer = arr.optJSONObject(i)?.let(::parseLayer) ?: continue
                instances += layer.count
                if (instances > MAX_INSTANCES) break
                layers += layer
            }
            val ring = root.optJSONObject("ring")?.let(::parseRing)
            if (layers.isEmpty() && ring == null) return null
            return CustomAnimationSpec(name, animated, ring, layers, text)
        }

        private fun parseRing(o: JSONObject): CustomRing? {
            if (o.has("enabled") && !o.optBoolean("enabled", true)) return null
            return CustomRing(
                radius = o.num("radius", 52f, 40f, 200f),
                width = o.num("width", 3f, 0.5f, 20f),
                color = parseColor(o.optString("color", "")) ?: 0xFFFFFFFF.toInt(),
                tint = o.optBoolean("tint", false),
                glow = o.num("glow", 0.4f, 0f, 1f),
                dashes = o.optInt("dashes", 0).coerceIn(0, 60),
                spin = o.num("spin", 0f, -720f, 720f)
            )
        }

        private fun parseLayer(o: JSONObject): CustomLayer? {
            val shape = when (o.optString("shape", "").trim().lowercase()) {
                "circle", "dot" -> CustomShape.CIRCLE
                "ring" -> CustomShape.RING
                "ellipse", "oval" -> CustomShape.ELLIPSE
                "rect", "rectangle", "square" -> CustomShape.RECT
                "polygon" -> CustomShape.POLYGON
                "star" -> CustomShape.STAR
                "heart" -> CustomShape.HEART
                "line" -> CustomShape.LINE
                "path" -> CustomShape.PATH
                else -> return null
            }
            var points = FloatArray(0)
            if (shape == CustomShape.PATH) {
                val arr = o.optJSONArray("points") ?: return null
                val list = ArrayList<Float>()
                for (i in 0 until minOf(arr.length(), MAX_POINTS)) {
                    val p = arr.optJSONArray(i) ?: continue
                    if (p.length() < 2) continue
                    list += p.optDouble(0, 0.0).toFloat().coerceIn(-2f, 2f)
                    list += p.optDouble(1, 0.0).toFloat().coerceIn(-2f, 2f)
                }
                if (list.size < 6) return null
                points = list.toFloatArray()
            }
            var fill = parseColor(o.optString("fill", o.optString("color", "")))
            val stroke = parseColor(o.optString("stroke", ""))
            if (fill == null && stroke == null) fill = 0xFFFFFFFF.toInt()

            return CustomLayer(
                shape = shape,
                x = o.num("x", 0f, -200f, 200f),
                y = o.num("y", 0f, -200f, 200f),
                size = o.num("size", 6f, 0.5f, 150f),
                w = o.num("w", 10f, 0.5f, 300f),
                h = o.num("h", 6f, 0.5f, 300f),
                sides = o.optInt("sides", 5).coerceIn(3, 12),
                inner = o.num("inner", 0.45f, 0.1f, 0.9f),
                points = points,
                fill = fill,
                stroke = stroke,
                strokeWidth = o.num("strokeWidth", 2f, 0.3f, 30f),
                alpha = o.num("alpha", 1f, 0f, 1f),
                tint = o.optBoolean("tint", false),
                glow = o.num("glow", 0f, 0f, 1f),
                count = o.optInt("count", 1).coerceIn(1, MAX_COUNT),
                radius = o.num("radius", 0f, 0f, 200f),
                startAngle = o.num("startAngle", 0f, -360f, 360f),
                outward = o.optString("align", "none").equals("outward", ignoreCase = true),
                rotation = o.num("rotation", 0f, -360f, 360f),
                orbit = o.num("orbit", 0f, -720f, 720f),
                spin = o.num("spin", 0f, -720f, 720f),
                pulse = o.optJSONObject("pulse")?.let { CustomMotion(it.num("amount", 0.2f, 0f, 1f), it.num("speed", 1f, 0.05f, 8f)) },
                blink = o.optJSONObject("blink")?.let { CustomMotion(it.num("amount", 0.5f, 0f, 1f), it.num("speed", 1f, 0.05f, 8f)) },
                wobble = o.optJSONObject("wobble")?.let { CustomMotion(it.num("amount", 3f, 0f, 30f), it.num("speed", 1f, 0.05f, 8f)) },
                driftDistance = o.optJSONObject("drift")?.num("distance", 30f, 0f, 150f) ?: 0f,
                driftPeriod = o.optJSONObject("drift")?.num("period", 3f, 0.4f, 30f) ?: 3f
            )
        }

        private fun JSONObject.num(key: String, def: Float, min: Float, max: Float): Float {
            val v = optDouble(key, Double.NaN)
            return if (v.isNaN() || v.isInfinite()) def else v.toFloat().coerceIn(min, max)
        }

        /** "#RGB" or "#RRGGBB" to an opaque ARGB int; anything else is null. */
        internal fun parseColor(value: String?): Int? {
            val hex = value?.trim()?.removePrefix("#") ?: return null
            val rgb = when (hex.length) {
                3 -> hex.map { "$it$it" }.joinToString("")
                6 -> hex
                else -> return null
            }
            val n = rgb.toLongOrNull(16) ?: return null
            return (0xFF000000L or n).toInt()
        }
    }
}

