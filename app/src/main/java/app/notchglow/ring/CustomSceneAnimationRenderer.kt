package app.notchglow.ring

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Renders a hierarchical scene graph. Parent transforms are inherited by child parts, so a
 * character can travel as one object while its tail/fins animate locally.
 */
internal class CustomSceneAnimationRenderer(private val spec: CustomSceneSpec) : ThemeRenderer() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val oval = RectF()

    override fun extent(p: ThemeParams): Float = spec.extent

    override fun render(canvas: Canvas, p: ThemeParams) {
        val time = if (spec.animated) t else 0f
        spec.nodes.forEach { drawNode(canvas, it, time, p, 0) }
        paint.shader = null
    }

    private fun drawNode(canvas: Canvas, node: SceneNode, time: Float, params: ThemeParams, depth: Int, parentOpacity: Float = 1f) {
        if (depth > 8) return
        when (node.kind) {
            SceneNodeKind.WATER, SceneNodeKind.PARTICLES -> {
                val motion = node.motion
                val bobPhase = if (spec.animated) TAU * time / motion.bobPeriod else 0f
                val swayPhase = if (spec.animated) TAU * time / motion.swayPeriod else 0f
                val pulsePhase = if (spec.animated) TAU * time / motion.pulsePeriod else 0f
                val x = node.x + if (spec.animated) motion.bobX * sin(bobPhase) else 0f
                val y = node.y + if (spec.animated) motion.bobY * sin(bobPhase) else 0f
                val rotation = node.rotation + if (spec.animated) {
                    motion.rotateSpeed * time + motion.swayAngle * sin(swayPhase)
                } else 0f
                val pulse = if (spec.animated) 1f + motion.pulse * sin(pulsePhase) else 1f
                canvas.save()
                canvas.translate(x, y)
                canvas.rotate(rotation)
                canvas.scale(node.scale * pulse, node.scale * pulse)
                if (node.kind == SceneNodeKind.WATER) drawWater(canvas, node, time, params)
                else drawParticles(canvas, node, time, params)
                canvas.restore()
            }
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
                if (node.kind == SceneNodeKind.SHAPE) drawShape(canvas, node, params, parentOpacity * (pose.opacity ?: 1f), pose.points ?: node.points)
                node.children.forEach { drawNode(canvas, it, time, params, depth + 1, childOpacity) }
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

    private fun resolveColor(node: SceneNode, color: Int, params: ThemeParams): Int =
        if (node.tint && params.custom) mixColor(params.color, color, 0.28f) else color

    private fun drawShape(canvas: Canvas, node: SceneNode, params: ThemeParams, animatedOpacity: Float = 1f, points: List<Pair<Float, Float>> = node.points) {
        val opacity = (node.opacity * animatedOpacity).coerceIn(0f, 1f)
        val base = node.fill?.let { resolveColor(node, it, params) }
            ?: node.gradientColors.firstOrNull()?.let { resolveColor(node, it, params) }
            ?: node.stroke?.let { resolveColor(node, it, params) } ?: Color.WHITE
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
                val colors = node.gradientColors.map { withAlpha(resolveColor(node, it, params), opacity) }.toIntArray()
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
                paint.color = withAlpha(resolveColor(node, node.fill ?: Color.WHITE, params), opacity)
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
            paint.color = withAlpha(resolveColor(node, it, params), opacity)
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

    /** A living annular water mass with independent moving contours and refracted highlights. */
    private fun drawWater(canvas: Canvas, node: SceneNode, time: Float, params: ThemeParams) {
        paint.shader = null
        val phase = if (spec.animated) time * node.speed else 0f
        val steps = 144
        path.rewind()
        for (i in 0..steps) {
            val a = i.toFloat() / steps * TAU
            val wave = wave(a, phase, node.waveCount)
            val r = node.outerRadius + wave * node.waveAmplitude
            val x = cos(a) * r
            val y = sin(a) * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        for (i in steps downTo 0) {
            val a = i.toFloat() / steps * TAU
            val wave = wave(a + 0.7f, -phase * 0.83f, node.waveCount + 2)
            val r = node.innerRadius + wave * node.waveAmplitude * 0.42f
            path.lineTo(cos(a) * r, sin(a) * r)
        }
        path.close()
        val water = node.fill?.let { resolveColor(node, it, params) } ?: Color.rgb(24, 155, 205)
        paint.style = Paint.Style.FILL
        paint.color = withAlpha(water, node.opacity * 0.38f)
        canvas.drawPath(path, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 2.1f
        paint.color = withAlpha(node.stroke?.let { resolveColor(node, it, params) } ?: Color.rgb(118, 230, 255), node.opacity * 0.52f)
        traceWave(canvas, node.outerRadius, node.waveAmplitude, phase, node.waveCount, steps)
        paint.strokeWidth = 1.1f
        paint.color = withAlpha(node.stroke?.let { resolveColor(node, it, params) } ?: Color.WHITE, node.opacity * 0.28f)
        traceWave(canvas, (node.innerRadius + node.outerRadius) * 0.5f, node.waveAmplitude * 0.35f, -phase * 1.3f, node.waveCount + 3, steps)
        // Moving caustic arcs provide direction and a sense of flowing water.
        for (i in 0 until 5) {
            val a = phase * (0.32f + i * 0.045f) + i * TAU / 5f
            val r = node.innerRadius + (node.outerRadius - node.innerRadius) * (0.28f + 0.11f * (i % 3))
            paint.strokeWidth = 1.3f + (i % 2) * 0.7f
            paint.color = withAlpha(Color.WHITE, node.opacity * 0.16f)
            oval.set(-r, -r, r, r)
            canvas.drawArc(oval, Math.toDegrees(a.toDouble()).toFloat(), 24f + i * 5f, false, paint)
        }
    }

    private fun wave(angle: Float, time: Float, count: Int): Float =
        sin(angle * count + time * 1.8f) * 0.58f +
            cos(angle * (count * 0.63f) - time * 1.25f) * 0.29f +
            sin(angle * (count * 1.7f) + time * 2.4f) * 0.13f

    private fun traceWave(canvas: Canvas, radius: Float, amplitude: Float, phase: Float, count: Int, steps: Int) {
        path.rewind()
        for (i in 0..steps) {
            val a = i.toFloat() / steps * TAU
            val r = radius + wave(a, phase, count) * amplitude
            val x = cos(a) * r
            val y = sin(a) * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        paint.style = Paint.Style.STROKE
        canvas.drawPath(path, paint)
    }

    /** Deterministic particles: no per-frame allocation or random-number generation. */
    private fun drawParticles(canvas: Canvas, node: SceneNode, time: Float, params: ThemeParams) {
        paint.shader = null
        paint.style = Paint.Style.FILL
        val color = node.fill?.let { resolveColor(node, it, params) } ?: Color.WHITE
        val period = max(0.5f, 5f / node.speed)
        for (i in 0 until node.particleCount) {
            val seed = i * 2.3999631f
            val phase = if (spec.animated) ((time / period + i * 0.6180339f) % 1f + 1f) % 1f else 0f
            val angle = when (node.behavior) {
                "orbit" -> seed + if (spec.animated) time * node.speed else 0f
                "flow" -> seed + sin(time * node.speed + i) * 0.35f
                else -> seed
            }
            val radial = node.radius + if (node.behavior == "rise") phase * node.travel else
                sin(phase * TAU) * node.travel * 0.5f
            val driftX = if (node.behavior == "rise") sin(seed * 1.7f + phase * TAU) * 5f else 0f
            val x = cos(angle) * radial + driftX
            val y = sin(angle) * radial - if (node.behavior == "rise") phase * node.travel * 0.7f else 0f
            val twinkle = if (spec.animated) 0.68f + 0.32f * sin(phase * TAU + seed) else 1f
            val radius = node.particleSize * (0.65f + 0.35f * ((i * 7 % 11) / 10f))
            if (node.glow > 0f) {
                paint.style = Paint.Style.FILL
                paint.color = withAlpha(color, 0.14f * node.glow * twinkle)
                canvas.drawCircle(x, y, radius * 3.2f, paint)
            }
            paint.color = withAlpha(color, node.opacity * twinkle)
            canvas.drawCircle(x, y, radius, paint)
        }
    }

    private fun withAlpha(color: Int, alpha: Float): Int =
        Color.argb((Color.alpha(color) * alpha).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
