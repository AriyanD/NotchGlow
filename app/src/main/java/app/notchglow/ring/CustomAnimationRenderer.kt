package app.notchglow.ring

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Draws a [CustomAnimationSpec] (the JSON an AI chat produced) in the same "design units" the
 * built-in themes use: origin at the camera, camera cutout radius [DESIGN_CAM_R].
 */
internal class CustomAnimationRenderer(private val spec: CustomAnimationSpec) : ThemeRenderer() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oval = RectF()
    private val shapePaths: List<Path?> = spec.layers.map { buildPath(it) }

    override fun extent(p: ThemeParams): Float = spec.extent

    override fun render(canvas: Canvas, p: ThemeParams) {
        // A static design is simply drawn at time zero.
        val time = if (spec.animated) t else 0f
        spec.ring?.let { drawRing(canvas, p, it, time) }
        for (i in spec.layers.indices) drawLayer(canvas, p, spec.layers[i], shapePaths[i], time)
        paint.shader = null
    }

    /** Opaque color of a layer/ring: the user's ring color when tinted and picked, else the design's own. */
    private fun resolve(tint: Boolean, color: Int?, p: ThemeParams): Int? {
        if (color == null) return null
        return if (tint && p.custom) p.color or (0xFF shl 24) else color
    }

    private fun buildPath(l: CustomLayer): Path? = when (l.shape) {
        CustomShape.POLYGON -> Path().apply {
            for (i in 0 until l.sides) {
                val a = (-90.0 + 360.0 * i / l.sides) * PI / 180.0
                val x = cos(a).toFloat(); val y = sin(a).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        CustomShape.STAR -> Path().apply {
            val n = l.sides.coerceAtLeast(3)
            for (i in 0 until n * 2) {
                val a = (-90.0 + 180.0 * i / n) * PI / 180.0
                val r = if (i % 2 == 0) 1f else l.inner
                val x = (cos(a) * r).toFloat(); val y = (sin(a) * r).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        CustomShape.HEART -> Path().apply {
            moveTo(0f, 0.9f)
            cubicTo(-1.4f, -0.1f, -0.9f, -1.0f, 0f, -0.35f)
            cubicTo(0.9f, -1.0f, 1.4f, -0.1f, 0f, 0.9f)
            close()
        }
        CustomShape.PATH -> Path().apply {
            var i = 0
            while (i + 1 < l.points.size) {
                if (i == 0) moveTo(l.points[0], l.points[1]) else lineTo(l.points[i], l.points[i + 1])
                i += 2
            }
            close()
        }
        else -> null
    }

    private fun drawRing(canvas: Canvas, p: ThemeParams, ring: CustomRing, time: Float) {
        val color = resolve(ring.tint, ring.color, p) ?: return
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.BUTT
        if (ring.glow > 0f && ring.dashes == 0) {
            paint.strokeWidth = ring.width * 3.2f
            paint.color = withAlphaF(color, 0.12f * ring.glow)
            canvas.drawCircle(0f, 0f, ring.radius, paint)
            paint.strokeWidth = ring.width * 1.9f
            paint.color = withAlphaF(color, 0.26f * ring.glow)
            canvas.drawCircle(0f, 0f, ring.radius, paint)
        }
        paint.strokeWidth = ring.width
        paint.color = color
        if (ring.dashes <= 0) {
            canvas.drawCircle(0f, 0f, ring.radius, paint)
        } else {
            val step = 360f / ring.dashes
            val sweep = step * 0.6f
            val first = ring.spin * time
            oval.set(-ring.radius, -ring.radius, ring.radius, ring.radius)
            for (i in 0 until ring.dashes) canvas.drawArc(oval, first + i * step, sweep, false, paint)
        }
    }

    private fun drawLayer(canvas: Canvas, p: ThemeParams, l: CustomLayer, path: Path?, time: Float) {
        val fill = resolve(l.tint, l.fill, p)
        val stroke = resolve(l.tint, l.stroke, p)
        val n = l.count
        for (i in 0 until n) {
            val phase = if (n > 1) i.toFloat() / n else 0f
            val offset = i * 0.9f
            var radius = l.radius
            var alpha = l.alpha
            var scale = 1f
            if (spec.animated) {
                l.wobble?.let { radius += it.amount * sin(TAU * it.speed * time + offset) }
                l.pulse?.let { scale *= 1f + it.amount * sin(TAU * it.speed * time + offset) }
                l.blink?.let { alpha *= 1f - it.amount * (0.5f + 0.5f * sin(TAU * it.speed * time + offset)) }
                if (l.driftDistance > 0f) {
                    val prog = (time / l.driftPeriod + phase) % 1f
                    radius += prog * l.driftDistance
                    alpha *= sin(prog * PI.toFloat())
                    scale *= 1f - 0.3f * prog
                }
            }
            if (alpha <= 0.01f) continue
            val angleDeg = l.startAngle + phase * 360f + if (spec.animated) l.orbit * time else 0f
            val rad = (angleDeg * PI / 180.0).toFloat()
            val px = l.x + cos(rad) * radius
            val py = l.y + sin(rad) * radius
            val turn = (if (l.outward) angleDeg + 90f else 0f) + l.rotation + if (spec.animated) l.spin * time else 0f

            canvas.save()
            canvas.translate(px, py)
            canvas.rotate(turn)
            canvas.scale(scale, scale)
            drawShape(canvas, l, path, fill, stroke, alpha)
            canvas.restore()
        }
    }

    private fun drawShape(canvas: Canvas, l: CustomLayer, path: Path?, fill: Int?, stroke: Int?, alpha: Float) {
        val isLine = l.shape == CustomShape.LINE
        val isRing = l.shape == CustomShape.RING
        // Ring and line have no interior: they use the stroke color, falling back to the fill color.
        val strokeColor = stroke ?: if (isLine || isRing) fill else null
        val fillColor = if (isLine || isRing) null else fill
        val reach = when (l.shape) {
            CustomShape.ELLIPSE, CustomShape.RECT -> max(l.w, l.h) / 2f
            CustomShape.LINE -> l.w / 2f
            else -> l.size
        }

        paint.shader = null
        paint.strokeCap = Paint.Cap.ROUND
        if (l.glow > 0f) {
            val base = fillColor ?: strokeColor
            if (base != null) {
                paint.style = Paint.Style.FILL
                paint.color = withAlphaF(base, 0.15f * l.glow * alpha)
                canvas.drawCircle(0f, 0f, reach * 1.9f, paint)
                paint.color = withAlphaF(base, 0.28f * l.glow * alpha)
                canvas.drawCircle(0f, 0f, reach * 1.3f, paint)
            }
        }

        if (fillColor != null) {
            paint.style = Paint.Style.FILL
            paint.color = withAlphaF(fillColor, alpha)
            drawBody(canvas, l, path, reach)
        }
        if (strokeColor != null) {
            paint.style = Paint.Style.STROKE
            paint.color = withAlphaF(strokeColor, alpha)
            paint.strokeWidth = l.strokeWidth
            drawBody(canvas, l, path, reach)
        }
        paint.strokeCap = Paint.Cap.BUTT
    }

    /** Draws the outline/shape with the paint as currently configured (fill or stroke). */
    private fun drawBody(canvas: Canvas, l: CustomLayer, path: Path?, reach: Float) {
        when (l.shape) {
            CustomShape.CIRCLE, CustomShape.RING -> canvas.drawCircle(0f, 0f, l.size, paint)
            CustomShape.ELLIPSE -> {
                oval.set(-l.w / 2f, -l.h / 2f, l.w / 2f, l.h / 2f)
                canvas.drawOval(oval, paint)
            }
            CustomShape.RECT -> {
                oval.set(-l.w / 2f, -l.h / 2f, l.w / 2f, l.h / 2f)
                val corner = minOf(l.w, l.h) * 0.18f
                canvas.drawRoundRect(oval, corner, corner, paint)
            }
            CustomShape.LINE -> canvas.drawLine(-l.w / 2f, 0f, l.w / 2f, 0f, paint)
            else -> if (path != null) {
                // Paths live in unit coordinates; keep the stroke width in design units.
                val isStroke = paint.style == Paint.Style.STROKE
                val width = paint.strokeWidth
                canvas.save()
                canvas.scale(l.size, l.size)
                if (isStroke) paint.strokeWidth = width / l.size
                canvas.drawPath(path, paint)
                if (isStroke) paint.strokeWidth = width
                canvas.restore()
            }
        }
    }
}

/** Drawn when a custom slot has no (valid) animation stored, so nothing is shown instead of a wrong effect. */
internal class BlankThemeRenderer : ThemeRenderer() {
    override fun extent(p: ThemeParams): Float = 60f
    override fun render(canvas: Canvas, p: ThemeParams) = Unit
}

