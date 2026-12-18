package app.notchglow.ring

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot
import kotlin.math.max

/**
 * Versioned scene document for AI-authored, hierarchical animations.
 *
 * Unlike the legacy layer format, scene nodes form a transform tree. A character can be one
 * parent group with independently animated child parts; the parent can travel along a path while
 * its tail, fins, or other children animate relative to it.
 */
internal class CustomSceneSpec(
    val name: String,
    val animated: Boolean,
    val nodes: List<SceneNode>,
    val json: String,
    val extent: Float,
    val duration: Float
) {
    companion object {
        const val FORMAT = "notchglow-scene"
        const val VERSION = 1
        private const val MAX_CHARS = 128_000
        private const val MAX_NODES = 120
        private const val MAX_DEPTH = 8
        private const val MAX_CHILDREN = 32
        private const val MAX_POINTS = 64

        fun parse(raw: String): CustomSceneSpec? {
            if (raw.length > MAX_CHARS) return null
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            val text = raw.substring(start, end + 1)
            val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
            if (root.optString("format") != FORMAT) return null
            if (root.optInt("version", VERSION) != VERSION) return null

            val scene = root.optJSONObject("scene") ?: return null
            val objects = scene.optJSONArray("objects") ?: return null
            if (objects.length() !in 1..48) return null

            val duration = root.optDouble("duration", 8.0).toFloat().coerceIn(1f, 60f)
            val budget = intArrayOf(0)
            val nodes = ArrayList<SceneNode>()
            for (i in 0 until objects.length()) {
                val obj = objects.optJSONObject(i) ?: return null
                val node = parseNode(obj, 0, budget, duration) ?: return null
                nodes += node
            }
            if (nodes.isEmpty()) return null
            val ids = HashSet<String>()
            fun collectIds(node: SceneNode): Boolean {
                if (!ids.add(node.id)) return false
                return node.children.all(::collectIds)
            }
            if (!nodes.all(::collectIds)) return null

            val name = root.optString("name", "Scene").trim().take(24).ifBlank { "Scene" }
            val animated = root.optBoolean("animated", true)
            var extent = 60f
            nodes.forEach { extent = max(extent, measure(it, 0f, 0)) }
            return CustomSceneSpec(name, animated, nodes, text, (extent + 12f).coerceIn(80f, 230f), duration)
        }

        private fun measure(node: SceneNode, parent: Float, depth: Int): Float {
            if (depth > MAX_DEPTH) return parent
            val origin = parent + hypot(node.x, node.y)
            val reach = if (node.kind == SceneNodeKind.SHAPE) max(node.size, max(node.width, node.height)) else 0f
            var result = max(parent, origin + reach)
            if (node.motion.path.isNotEmpty()) result = max(result, origin + node.radius)
            node.children.forEach { result = max(result, measure(it, origin, depth + 1)) }
            return result
        }

        private fun parseNode(o: JSONObject, depth: Int, budget: IntArray, duration: Float): SceneNode? {
            if (depth > MAX_DEPTH || ++budget[0] > MAX_NODES) return null
            val kind = when (o.optString("type", "shape").lowercase()) {
                "group", "character" -> SceneNodeKind.GROUP
                "shape", "path" -> SceneNodeKind.SHAPE
                else -> return null
            }
            val shape = when (o.optString("shape", "path").lowercase()) {
                "circle" -> SceneShape.CIRCLE
                "ellipse", "oval" -> SceneShape.ELLIPSE
                "rect", "rectangle" -> SceneShape.RECT
                "path", "polygon" -> SceneShape.PATH
                "line" -> SceneShape.LINE
                "star" -> SceneShape.STAR
                "heart" -> SceneShape.HEART
                else -> return null
            }
            val points = parsePoints(o.optJSONArray("points")) ?: if (kind == SceneNodeKind.SHAPE && shape == SceneShape.PATH) return null else emptyList()
            val gradientObject = o.optJSONObject("gradient")
            val gradientColors = parseGradient(gradientObject) ?: return null
            val gradientType = gradientObject?.optString("type", "linear")?.lowercase() ?: "linear"
            if (gradientObject != null && gradientType !in setOf("linear", "radial")) return null
            val motion = parseMotion(o.optJSONObject("motion")) ?: return null
            val keyframes = parseKeyframes(o.optJSONArray("keyframes"), duration, points.size, shape == SceneShape.PATH) ?: return null
            val childrenJson = o.optJSONArray("children") ?: JSONArray()
            if (childrenJson.length() > MAX_CHILDREN) return null
            val children = ArrayList<SceneNode>()
            for (i in 0 until childrenJson.length()) {
                val child = childrenJson.optJSONObject(i) ?: return null
                children += parseNode(child, depth + 1, budget, duration) ?: return null
            }
            if (kind == SceneNodeKind.GROUP && children.isEmpty()) return null
            if (kind != SceneNodeKind.GROUP && children.isNotEmpty()) return null
            val nodeId = o.optString("id", "node").trim().take(40)
            if (nodeId.isBlank()) return null
            val fillColor = parseColor(o.optString("fill", o.optString("color", "")))
            val strokeColor = parseColor(o.optString("stroke", ""))
            if (kind == SceneNodeKind.SHAPE && fillColor == null && strokeColor == null && gradientColors.size < 2) return null

            val requestedRadius = o.num("radius", 90f, 0f, 200f)
            val ringIndex = if (o.has("ringIndex")) {
                o.optInt("ringIndex", -1).takeIf { it in 0..3 } ?: return null
            } else null
            val segmentIndex = if (o.has("segmentIndex")) {
                o.optInt("segmentIndex", -1).takeIf { it in 0..7 } ?: return null
            } else null
            // Root-level orbiting subjects must clear the camera cutout, including their own
            // visual bounds. Earlier AI files sometimes chose tiny orbit radii (e.g. 17), which
            // placed the entire character behind the camera. Local joint paths are not adjusted.
            val ownReach = if (kind == SceneNodeKind.SHAPE) max(sizeFor(o), max(widthFor(o) * 0.5f, heightFor(o) * 0.5f)) else 0f
            val childReach = children.maxOfOrNull { measure(it, 0f, 0) } ?: 0f
            val visualReach = max(ownReach, childReach)
            val baseScale = o.num("scale", 1f, 0.05f, 8f)
            val animatedScale = keyframes.mapNotNull { it.scale }.maxOrNull() ?: baseScale
            val maxScale = max(baseScale, animatedScale) * (1f + motion.pulse)
            val bobReach = hypot(motion.bobX, motion.bobY)
            val closestPathFactor = motion.path.minOfOrNull { hypot(it.first, it.second) } ?: 1f
            val safeOrbitRadius = if (depth == 0 && motion.path.size >= 3 && closestPathFactor > 0.35f) {
                ((DESIGN_CAM_R + visualReach * maxScale + bobReach + 12f) / closestPathFactor).coerceAtMost(200f)
            } else 0f
            val effectiveRadius = max(requestedRadius, safeOrbitRadius)

            return SceneNode(
                id = nodeId,
                kind = kind,
                shape = shape,
                x = o.num("x", 0f, -220f, 220f),
                y = o.num("y", 0f, -220f, 220f),
                rotation = o.num("rotation", 0f, -360f, 360f),
                scale = o.num("scale", 1f, 0.05f, 8f),
                size = o.num("size", 6f, 0.3f, 100f),
                width = o.num("width", o.num("w", 12f, 0.3f, 180f), 0.3f, 180f),
                height = o.num("height", o.num("h", 8f, 0.3f, 180f), 0.3f, 180f),
                points = points,
                sides = o.optInt("sides", 5).coerceIn(3, 12),
                inner = o.num("inner", 0.45f, 0.1f, 0.9f),
                fill = fillColor,
                gradientColors = gradientColors,
                gradientType = gradientType,
                gradientAngle = o.optJSONObject("gradient")?.num("angle", 0f, -360f, 360f) ?: 0f,
                stroke = strokeColor,
                strokeWidth = o.num("strokeWidth", 1.2f, 0.2f, 20f),
                opacity = o.num("opacity", 1f, 0f, 1f),
                tint = o.optBoolean("tint", false),
                glow = o.num("glow", 0f, 0f, 1f),
                closed = o.optBoolean("closed", true),
                motion = motion,
                keyframes = keyframes,
                children = children,
                radius = effectiveRadius,
                ringIndex = ringIndex,
                segmentIndex = segmentIndex,
            ).also {
                if (it.kind == SceneNodeKind.SHAPE && it.shape == SceneShape.PATH &&
                    (it.points.size < 2 || (it.closed && it.points.size < 3))) return null
            }
        }


        private fun parseKeyframes(arr: JSONArray?, maxDuration: Float, pointCount: Int, canMorph: Boolean): List<SceneKeyframe>? {
            if (arr == null) return emptyList()
            if (arr.length() !in 2..32) return null
            val frames = ArrayList<SceneKeyframe>()
            var previous = -1f
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: return null
                val at = o.optDouble("at", Double.NaN).toFloat()
                if (!at.isFinite() || at !in 0f..maxDuration || at <= previous) return null
                previous = at
                fun optional(key: String, min: Float, max: Float): Float? {
                    if (!o.has(key)) return null
                    val value = o.optDouble(key, Double.NaN).toFloat()
                    return if (value.isFinite()) value.coerceIn(min, max) else null
                }
                val morph = if (o.has("points")) {
                    if (!canMorph) return null
                    val parsed = parsePoints(o.optJSONArray("points")) ?: return null
                    if (parsed.size != pointCount) return null
                    parsed
                } else null
                frames += SceneKeyframe(
                    at = at,
                    x = optional("x", -220f, 220f),
                    y = optional("y", -220f, 220f),
                    rotation = optional("rotation", -1440f, 1440f),
                    scale = optional("scale", 0.05f, 8f),
                    opacity = optional("opacity", 0f, 1f),
                    points = morph
                )
            }
            if (frames.first().at != 0f) return null
            if (frames.any { it.points != null } && frames.any { it.points == null }) return null
            return frames
        }

        private fun parseColor(value: String?): Int? {
            val hex = value?.trim()?.removePrefix("#") ?: return null
            val rgb = when (hex.length) {
                3 -> hex.map { "$it$it" }.joinToString("")
                6 -> hex
                else -> return null
            }
            val n = rgb.toLongOrNull(16) ?: return null
            return (0xFF000000L or n).toInt()
        }

        private fun parseGradient(o: JSONObject?): List<Int>? {
            if (o == null) return emptyList()
            val colors = o.optJSONArray("colors") ?: return null
            if (colors.length() !in 2..5) return null
            val parsed = ArrayList<Int>()
            for (i in 0 until colors.length()) {
                val color = parseColor(colors.optString(i, ""))
                    ?: return null
                parsed += color
            }
            return parsed
        }

        private fun parsePoints(arr: JSONArray?): List<Pair<Float, Float>>? {
            if (arr == null) return null
            if (arr.length() !in 2..MAX_POINTS) return null
            val out = ArrayList<Pair<Float, Float>>()
            for (i in 0 until arr.length()) {
                val p = arr.optJSONArray(i) ?: return null
                if (p.length() < 2) return null
                val x = p.optDouble(0, Double.NaN).toFloat()
                val y = p.optDouble(1, Double.NaN).toFloat()
                if (!x.isFinite() || !y.isFinite()) return null
                out += x.coerceIn(-3f, 3f) to y.coerceIn(-3f, 3f)
            }
            return out
        }

        private fun sizeFor(o: JSONObject): Float = o.num("size", 6f, 0.3f, 100f)
        private fun widthFor(o: JSONObject): Float = o.num("width", o.num("w", 12f, 0.3f, 180f), 0.3f, 180f)
        private fun heightFor(o: JSONObject): Float = o.num("height", o.num("h", 8f, 0.3f, 180f), 0.3f, 180f)

        private fun parseMotion(o: JSONObject?): SceneMotion? {
            if (o == null) return SceneMotion()
            val travel = parsePoints(o.optJSONArray("path")) ?: emptyList()
            if (o.has("path") && travel.size < 2) return null
            return SceneMotion(
                rotateSpeed = o.num("rotateSpeed", 0f, -720f, 720f),
                swayAngle = o.num("sway", 0f, -90f, 90f),
                swayPeriod = o.num("swayPeriod", 1f, 0.15f, 30f),
                bobX = o.num("bobX", 0f, 0f, 40f),
                bobY = o.num("bobY", 0f, 0f, 40f),
                bobPeriod = o.num("bobPeriod", 2f, 0.15f, 30f),
                pulse = o.num("pulse", 0f, 0f, 0.8f),
                pulsePeriod = o.num("pulsePeriod", 2f, 0.15f, 30f),
                path = travel,
                pathPeriod = o.num("pathPeriod", 8f, 0.5f, 120f),
                // Any object travelling on a closed scene path follows the path tangent.
                // This keeps its longitudinal axis perpendicular to the orbit radius and
                // prevents the fixed-horizontal-facing bug in older AI-authored files.
                orientToPath = travel.isNotEmpty()
            )
        }

        private fun JSONObject.num(key: String, def: Float, min: Float, max: Float): Float {
            val value = optDouble(key, Double.NaN)
            return if (value.isNaN() || value.isInfinite()) def else value.toFloat().coerceIn(min, max)
        }
    }
}

internal enum class SceneNodeKind { GROUP, SHAPE }
internal enum class SceneShape { CIRCLE, ELLIPSE, RECT, PATH, LINE, STAR, HEART }

internal class SceneKeyframe(val at: Float, val x: Float?, val y: Float?, val rotation: Float?, val scale: Float?, val opacity: Float?, val points: List<Pair<Float, Float>>?)

internal class SceneMotion(
    val rotateSpeed: Float = 0f,
    val swayAngle: Float = 0f,
    val swayPeriod: Float = 1f,
    val bobX: Float = 0f,
    val bobY: Float = 0f,
    val bobPeriod: Float = 2f,
    val pulse: Float = 0f,
    val pulsePeriod: Float = 2f,
    val path: List<Pair<Float, Float>> = emptyList(),
    val pathPeriod: Float = 8f,
    val orientToPath: Boolean = false
)

internal class SceneNode(
    val id: String,
    val kind: SceneNodeKind,
    val shape: SceneShape,
    val x: Float,
    val y: Float,
    val rotation: Float,
    val scale: Float,
    val size: Float,
    val width: Float,
    val height: Float,
    val points: List<Pair<Float, Float>>,
    val sides: Int,
    val inner: Float,
    val fill: Int?,
    val gradientColors: List<Int>,
    val gradientType: String,
    val gradientAngle: Float,
    val stroke: Int?,
    val strokeWidth: Float,
    val opacity: Float,
    val tint: Boolean,
    val glow: Float,
    val closed: Boolean,
    val motion: SceneMotion,
    val keyframes: List<SceneKeyframe>,
    val children: List<SceneNode>,
    val radius: Float,
    val ringIndex: Int?,
    val segmentIndex: Int?
)
