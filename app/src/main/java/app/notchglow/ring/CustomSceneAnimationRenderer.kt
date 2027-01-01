package app.notchglow.ring

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.SweepGradient
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Renders a hierarchical scene graph. Parent transforms are inherited by child parts, so a
 * character can travel as one object while its tail/fins animate locally.
 */
internal class CustomSceneAnimationRenderer(
    private val spec: CustomSceneSpec,
    /** Lower bound of the drawing area, for artwork whose path points reach past their `size`. */
    private val minExtent: Float = 0f,
    /** Whether the "Sweep" motion effect adds a rotating highlight over the artwork. */
    private val sweepHighlight: Boolean = false
) : ThemeRenderer() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val oval = RectF()
    private val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sweepMatrix = Matrix()
    private var sweepShader: SweepGradient? = null

    override fun extent(p: ThemeParams): Float = max(spec.extent, minExtent)

    // Only the offscreen gallery renderer sets this. Live overlays keep using the animation clock.
    internal var thumbnailTimeSeconds: Float? = null

    override fun render(canvas: Canvas, p: ThemeParams) {
        val time = if (spec.animated) (thumbnailTimeSeconds ?: t) else 0f
        spec.nodes.forEach { drawNode(canvas, it, time, p, 0) }
        paint.shader = null
        if (sweepHighlight && p.sweep) drawSweep(canvas, extent(p))
    }

    /**
     * A highlight with a fading tail that circles the camera once every 1.8 s. SRC_ATOP limits it
     * to pixels the scene already painted (the caller draws each theme into its own layer).
     */
    private fun drawSweep(canvas: Canvas, radius: Float) {
        val shader = sweepShader ?: SweepGradient(
            0f, 0f,
            intArrayOf(0xB3FFFFFF.toInt(), 0x00FFFFFF, 0x00FFFFFF, 0x2EFFFFFF, 0xB3FFFFFF.toInt()),
            floatArrayOf(0f, 0.03f, 0.69f, 0.85f, 1f)
        ).also {
            sweepShader = it
            sweepPaint.shader = it
            sweepPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }
        sweepMatrix.setRotate(-90f + (t % SWEEP_SECONDS) / SWEEP_SECONDS * 360f)
        shader.setLocalMatrix(sweepMatrix)
        canvas.drawCircle(0f, 0f, radius * 1.5f, sweepPaint)
    }

    private fun drawNode(
        canvas: Canvas,
        node: SceneNode,
        time: Float,
        params: ThemeParams,
        depth: Int,
        parentOpacity: Float = 1f,
        inheritedRingIndex: Int? = null
    ) {
        if (depth > 8) return
        // Group ring tags control subtree visibility only. Palette recoloring is local
        // to explicitly tagged shapes, protecting detailed child artwork from color bleed.
        val visibilityRingIndex = node.ringIndex ?: inheritedRingIndex
        if (visibilityRingIndex != null && visibilityRingIndex >= params.ringCount) return
        when (node.kind) {
            SceneNodeKind.GROUP, SceneNodeKind.SHAPE -> {
                val motion = node.motion
                val bobPhase = if (spec.animated) TAU * time / motion.bobPeriod else 0f
                val swayPhase = if (spec.animated) TAU * time / motion.swayPeriod else 0f
                val pulsePhase = if (spec.animated) TAU * time / motion.pulsePeriod else 0f
                val travel = if (spec.animated && motion.path.size >= 2) samplePath(motion.path, time / motion.pathPeriod, node.radius) else PathPoint(0f, 0f, 0f)
                val pose = if (spec.animated) samplePose(node, time) else ScenePose()
                val baseScale = pose.scale ?: node.scale
                val childOpacity = (parentOpacity * node.opacity * (pose.opacity ?: 1f)).coerceIn(0f, 1f)
                val x = (pose.x ?: node.x) + travel.x + if (spec.animated) motion.bobX * sin(bobPhase) else 0f
                val y = (pose.y ?: node.y) + travel.y + if (spec.animated) motion.bobY * sin(bobPhase) else 0f
                val sway = if (spec.animated) motion.swayAngle * sin(swayPhase) else 0f
                val spin = if (spec.animated) motion.rotateSpeed * time else 0f
                val pulse = if (spec.animated) 1f + motion.pulse * sin(pulsePhase) else 1f
                val pathAngle = if (motion.orientToPath) travel.angle else 0f

                canvas.save()
                canvas.translate(x, y)
                canvas.rotate((pose.rotation ?: node.rotation) + spin + sway + pathAngle)
                canvas.scale(baseScale * pulse, baseScale * pulse)
                if (node.kind == SceneNodeKind.SHAPE) {
                    drawShape(canvas, node, params, parentOpacity * (pose.opacity ?: 1f),
                        pose.points ?: node.points, node.ringIndex, node.segmentIndex)
                }
                node.children.forEach {
                    drawNode(canvas, it, time, params, depth + 1, childOpacity, visibilityRingIndex)
                }
                canvas.restore()
            }
        }
    }

    private data class PathPoint(val x: Float, val y: Float, val angle: Float)
    private data class ScenePose(val x: Float? = null, val y: Float? = null, val rotation: Float? = null, val scale: Float? = null, val opacity: Float? = null, val points: List<Pair<Float, Float>>? = null)

    private fun samplePose(node: SceneNode, time: Float): ScenePose {
        val frames = node.keyframes
        if (frames.isEmpty()) return ScenePose()
        val local = ((time % spec.duration) + spec.duration) % spec.duration
        val leftIndex = frames.indexOfLast { it.at <= local }.coerceAtLeast(0)
        val left = frames[leftIndex]
        val right = frames.getOrNull(leftIndex + 1)
        val rightFrame = right ?: frames.first()
        val rightAt = right?.at ?: spec.duration
        val span = (rightAt - left.at).coerceAtLeast(0.0001f)
        val raw = ((local - left.at) / span).coerceIn(0f, 1f)
        val f = raw * raw * (3f - 2f * raw)
        fun mix(a: Float?, b: Float?): Float? {
            if (a == null && b == null) return null
            val start = a ?: b!!
            val end = b ?: a!!
            return start + (end - start) * f
        }
        return ScenePose(mix(left.x, rightFrame.x), mix(left.y, rightFrame.y),
            mix(left.rotation, rightFrame.rotation), mix(left.scale, rightFrame.scale),
            mix(left.opacity, rightFrame.opacity), mixPoints(left.points, rightFrame.points, f))
    }

    private fun mixPoints(a: List<Pair<Float, Float>>?, b: List<Pair<Float, Float>>?, f: Float): List<Pair<Float, Float>>? {
        if (a == null && b == null) return null
        val from = a ?: b!!
        val to = b ?: a!!
        if (from.size != to.size) return from
        return from.indices.map { i ->
            (from[i].first + (to[i].first - from[i].first) * f) to
                (from[i].second + (to[i].second - from[i].second) * f)
        }
    }

    /** Closed Catmull-Rom path interpolation; points are normalized and scaled by node.radius. */
    private fun samplePath(points: List<Pair<Float, Float>>, progress: Float, radius: Float): PathPoint {
        val n = points.size
        val wrapped = ((progress % 1f) + 1f) % 1f * n
        val index = wrapped.toInt().coerceIn(0, n - 1)
        val u = wrapped - index
        val p0 = points[(index - 1 + n) % n]
        val p1 = points[index]
        val p2 = points[(index + 1) % n]
        val p3 = points[(index + 2) % n]
        fun coord(a: Float, b: Float, c: Float, d: Float): Float =
            0.5f * ((2f * b) + (-a + c) * u + (2f * a - 5f * b + 4f * c - d) * u * u +
                (-a + 3f * b - 3f * c + d) * u * u * u)
        fun derivative(a: Float, b: Float, c: Float, d: Float): Float =
            0.5f * ((-a + c) + 2f * (2f * a - 5f * b + 4f * c - d) * u +
                3f * (-a + 3f * b - 3f * c + d) * u * u)
        val x = coord(p0.first, p1.first, p2.first, p3.first) * radius
        val y = coord(p0.second, p1.second, p2.second, p3.second) * radius
        val dx = derivative(p0.first, p1.first, p2.first, p3.first)
        val dy = derivative(p0.second, p1.second, p2.second, p3.second)
        return PathPoint(x, y, Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat())
    }

    private fun resolveColor(
        node: SceneNode,
        color: Int,
        params: ThemeParams,
        ringIndex: Int?,
        segmentIndex: Int?,
    ): Int {
        val selected = when {
            segmentIndex != null && params.segmentColors.isNotEmpty() ->
                params.segmentColors[segmentIndex % params.segmentColors.size]
            ringIndex != null && params.ringCount == 1 && params.custom -> params.color
            ringIndex != null -> params.ringColors.getOrNull(ringIndex)
                ?: params.color.takeIf { params.custom }
            else -> null
        }
        // Blend palette colors with the authored color for both solid fills and
        // gradient stops, preserving the illustration's original palette and shading.
        return if (selected != null) {
            mixColor(color, selected, 0.55f)
        } else if (node.tint && params.custom) mixColor(params.color, color, 0.28f) else color
    }

    private fun drawShape(
        canvas: Canvas,
        node: SceneNode,
        params: ThemeParams,
        animatedOpacity: Float = 1f,
        points: List<Pair<Float, Float>> = node.points,
        ringIndex: Int? = null,
        segmentIndex: Int? = null
    ) {
        val opacity = (node.opacity * animatedOpacity).coerceIn(0f, 1f)
        val base = node.fill?.let { resolveColor(node, it, params, ringIndex, segmentIndex) }
            ?: node.gradientColors.firstOrNull()?.let { resolveColor(node, it, params, ringIndex, segmentIndex) }
            ?: node.stroke?.let { resolveColor(node, it, params, ringIndex, segmentIndex) } ?: Color.WHITE
        paint.shader = null
        if (node.glow > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = max(node.strokeWidth * 5f, node.size * 0.65f)
            paint.color = withAlpha(base, 0.10f * node.glow * opacity)
            drawGeometry(canvas, node, points)
            paint.strokeWidth = max(node.strokeWidth * 2.4f, node.size * 0.22f)
            paint.color = withAlpha(base, 0.22f * node.glow * opacity)
            drawGeometry(canvas, node, points)
        }
        if (node.fill != null || node.gradientColors.size >= 2) {
            paint.style = Paint.Style.FILL
            if (node.gradientColors.size >= 2) {
                val extent = max(node.size, max(node.width, node.height) * 0.5f).coerceAtLeast(1f)
                val colors = node.gradientColors.map { withAlpha(resolveColor(node, it, params, ringIndex, segmentIndex), opacity) }.toIntArray()
                val angle = Math.toRadians(node.gradientAngle.toDouble())
                val dx = cos(angle).toFloat() * extent
                val dy = sin(angle).toFloat() * extent
                paint.shader = if (node.gradientType == "radial") {
                    RadialGradient(0f, 0f, extent, colors, null, Shader.TileMode.CLAMP)
                } else {
                    LinearGradient(-dx, -dy, dx, dy, colors, null, Shader.TileMode.CLAMP)
                }
                paint.color = Color.WHITE
            } else {
                paint.shader = null
                paint.color = withAlpha(resolveColor(node, node.fill ?: Color.WHITE, params, ringIndex, segmentIndex), opacity)
            }
            drawGeometry(canvas, node, points)
            paint.shader = null
        }
        node.stroke?.let {
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = node.strokeWidth
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = withAlpha(resolveColor(node, it, params, ringIndex, segmentIndex), opacity)
            drawGeometry(canvas, node, points)
        }
    }

    private fun drawGeometry(canvas: Canvas, node: SceneNode, points: List<Pair<Float, Float>> = node.points) {
        when (node.shape) {
            SceneShape.CIRCLE -> canvas.drawCircle(0f, 0f, node.size, paint)
            SceneShape.ELLIPSE -> {
                oval.set(-node.width / 2f, -node.height / 2f, node.width / 2f, node.height / 2f)
                canvas.drawOval(oval, paint)
            }
            SceneShape.RECT -> {
                oval.set(-node.width / 2f, -node.height / 2f, node.width / 2f, node.height / 2f)
                val corner = min(node.width, node.height) * 0.16f
                canvas.drawRoundRect(oval, corner, corner, paint)
            }
            SceneShape.LINE -> canvas.drawLine(-node.width / 2f, 0f, node.width / 2f, 0f, paint)
            SceneShape.STAR -> {
                path.rewind()
                val count = node.sides * 2
                for (i in 0 until count) {
                    val a = (-90.0 + 180.0 * i / node.sides) * PI / 180.0
                    val r = node.size * if (i % 2 == 0) 1f else node.inner
                    val x = cos(a).toFloat() * r
                    val y = sin(a).toFloat() * r
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                canvas.drawPath(path, paint)
            }
            SceneShape.HEART -> {
                path.rewind()
                val s = node.size
                path.moveTo(0f, s * 0.9f)
                path.cubicTo(-s * 1.4f, -s * 0.1f, -s * 0.9f, -s, 0f, -s * 0.35f)
                path.cubicTo(s * 0.9f, -s, s * 1.4f, -s * 0.1f, 0f, s * 0.9f)
                path.close()
                canvas.drawPath(path, paint)
            }
            SceneShape.PATH -> {
                if (points.size < 2) return
                path.rewind()
                val pts = points
                val s = node.size
                if (node.closed && pts.size >= 3) {
                    for (i in pts.indices) {
                        val current = pts[i]
                        val next = pts[(i + 1) % pts.size]
                        val mx = (current.first + next.first) * 0.5f * s
                        val my = (current.second + next.second) * 0.5f * s
                        if (i == 0) path.moveTo(mx, my)
                        path.quadTo(current.first * s, current.second * s, mx, my)
                    }
                    path.close()
                } else {
                    path.moveTo(pts.first().first * s, pts.first().second * s)
                    for (i in 1 until pts.size) path.lineTo(pts[i].first * s, pts[i].second * s)
                }
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun withAlpha(color: Int, alpha: Float): Int =
        Color.argb((Color.alpha(color) * alpha).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private companion object {
        const val SWEEP_SECONDS = 1.8f
    }
}
