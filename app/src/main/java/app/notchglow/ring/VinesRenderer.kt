package app.notchglow.ring

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Vines: two green vines wrapped around the camera, sprouting swaying leaves and blooming
 * flowers, with a blue butterfly fluttering around the outside.
 *
 * Natural colors until an app, contact or default ring color is chosen; then vines, leaves,
 * flowers and glow shift towards that color (the butterfly keeps its blue).
 */
internal class VinesRenderer : ThemeRenderer() {
    private class Leaf(val angle: Float, val side: Float, val size: Float, val phase: Float, val gradient: Int)
    private class Flower(val angle: Float, val color: Int, val phase: Float)

    private val leaves = Array(14) { i ->
        Leaf(
            i / 14f * TAU + (i % 2) * 0.12f,
            if (i % 2 == 0) 1f else -1f,
            7f + (i % 3) * 2.2f,
            i * 0.7f,
            i % 3
        )
    }
    private val flowers = arrayOf(
        Flower(0.4f, Color.rgb(244, 114, 182), 0.2f),
        Flower(2.1f, Color.rgb(251, 191, 36), 1.5f),
        Flower(3.7f, Color.rgb(251, 113, 133), 2.8f),
        Flower(5.2f, Color.rgb(192, 132, 252), 4.1f)
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    private lateinit var glow: Shader
    private lateinit var leafShaders: Array<Shader>

    private fun buildShaders() {
        glow = RadialGradient(
        0f, 0f, 110f,
        intArrayOf(argb(34, 197, 94, 0f), argb(34, 197, 94, 0f), argb(34, 197, 94, 0.18f), argb(0, 0, 0, 0f)),
        floatArrayOf(0f, DESIGN_CAM_R / 110f, 0.64f, 1f), Shader.TileMode.CLAMP
        )

        // Leaf gradients run along the leaf's own x axis, so three shared shaders cover all sizes.
        leafShaders = Array(3) { k ->
            LinearGradient(
                0f, 0f, (7f + k * 2.2f) * 1.4f, 0f,
                rgbT(22, 101, 52), rgbT(74, 222, 128), Shader.TileMode.CLAMP
            )
        }
    }

    // ---- palette: natural colors until the user picks a color, then hue-shifted towards it.
    private var hs = 0f
    private var ss = 1f
    private var key = Int.MIN_VALUE
    private var sectionColors: List<Int> = emptyList()
    private fun sectionColor(angle: Float, fallback: Int): Int {
        if (sectionColors.isEmpty()) return fallback
        val normalized = ((angle % TAU) + TAU) % TAU
        val index = (normalized / TAU * sectionColors.size).toInt().coerceIn(0, sectionColors.lastIndex)
        return sectionColors[index]
    }

    private fun argb(r: Int, g: Int, b: Int, a: Float): Int = withAlphaF(tintColor(Color.rgb(r, g, b), hs, ss), a)
    private fun rgbT(r: Int, g: Int, b: Int): Int = tintColor(Color.rgb(r, g, b), hs, ss)

    private fun applyPalette(p: ThemeParams) {
        sectionColors = p.segmentColors.takeIf { p.segmentCount > 1 && it.size > 1 }.orEmpty()
        val k = (if (p.custom) (p.color or (0xFF shl 24)) else 0) * 31 + sectionColors.hashCode()
        if (k == key) return
        key = k
        if (p.custom) {
            val hsv = FloatArray(3)
            Color.colorToHSV(p.color or (0xFF shl 24), hsv)
            hs = hsv[0] - REF_HUE
            ss = hsv[1].coerceIn(0.15f, 1f)
        } else { hs = 0f; ss = 1f }
        buildShaders()
    }


    private val hindWing: Shader = RadialGradient(
        -3.2f, 4.2f, 7f,
        intArrayOf(Color.rgb(125, 211, 252), Color.rgb(56, 189, 248), Color.rgb(2, 132, 199)),
        floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP
    )
    private val foreWing: Shader = RadialGradient(
        2.6f, 5.4f, 9f,
        intArrayOf(Color.rgb(186, 230, 253), Color.rgb(56, 189, 248), Color.rgb(3, 105, 161)),
        floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
    )

    override fun extent(p: ThemeParams): Float = 125f

    override fun render(canvas: Canvas, p: ThemeParams) {
        applyPalette(p)
        drawGlow(canvas)
        drawVines(canvas)
        drawLeaves(canvas)
        drawFlowers(canvas)
        drawButterfly(canvas)
    }

    private fun drawGlow(canvas: Canvas) {
        paint.fillShader(glow)
        canvas.drawCircle(0f, 0f, 112f, paint)
        paint.shader = null
    }

    private fun drawVines(canvas: Canvas) {
        paint.style = Paint.Style.STROKE
        paint.shader = null
        val segments = sectionColors.size.coerceAtLeast(1)
        for (v in 0 until 2) {
            for (section in 0 until segments) {
                path.rewind()
                val steps = 120 / segments
                val start = section.toFloat() / segments * TAU
                val end = (section + 1).toFloat() / segments * TAU
                for (i in 0..steps) {
                    val a = start + (end - start) * i / steps
                    val r = 56f + sin(a * 5f + v * PI.toFloat() + t * 0.8f) * 5.5f
                    if (i == 0) path.moveTo(cos(a) * r, sin(a) * r) else path.lineTo(cos(a) * r, sin(a) * r)
                }
                paint.color = if (sectionColors.isNotEmpty()) sectionColors[section]
                    else if (v == 0) rgbT(21, 128, 61) else rgbT(34, 197, 94)
                paint.strokeWidth = if (v == 0) 4.2f else 3.0f
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun drawLeaves(canvas: Canvas) {
        for (lf in leaves) {
            val sway = sin(t * 2.0f + lf.phase) * 0.18f
            val r = 58f + lf.side * 6f
            canvas.save()
            canvas.translate(cos(lf.angle) * r, sin(lf.angle) * r)
            canvas.rotate((lf.angle + lf.side * 0.9f + sway) * DEG)
            val s = lf.size
            path.rewind()
            path.moveTo(0f, 0f)
            path.quadTo(s * 0.7f, -s * 0.55f, s * 1.4f, 0f)
            path.quadTo(s * 0.7f, s * 0.55f, 0f, 0f)
            if (sectionColors.isNotEmpty()) {
                paint.shader = null
                paint.color = sectionColor(lf.angle, rgbT(34, 197, 94))
            } else {
                paint.fillShader(leafShaders[lf.gradient])
            }
            canvas.drawPath(path, paint)
            paint.shader = null
            canvas.restore()
        }
    }

    private fun drawFlowers(canvas: Canvas) {
        for (fl in flowers) {
            val bloom = 0.78f + 0.22f * sin(t * 1.8f + fl.phase)
            canvas.save()
            canvas.translate(cos(fl.angle) * 60f, sin(fl.angle) * 60f)
            canvas.scale(bloom, bloom)
            canvas.rotate((t * 0.3f + fl.phase) * DEG)
            paint.fill(if (sectionColors.isNotEmpty()) sectionColor(fl.angle, tintColor(fl.color, hs, ss))
                else tintColor(fl.color, hs, ss))
            for (p in 0 until 5) {
                val pa = p / 5f * TAU
                canvas.save()
                canvas.translate(cos(pa) * 4.2f, sin(pa) * 4.2f)
                canvas.rotate(pa * DEG)
                rect.set(-3.2f, -2.2f, 3.2f, 2.2f)
                canvas.drawOval(rect, paint)
                canvas.restore()
            }
            paint.fill(rgbT(254, 240, 138))
            canvas.drawCircle(0f, 0f, 2.2f, paint)
            canvas.restore()
        }
    }

    private fun butterflyX(time: Float): Float = cos(time * 0.75f) * (86f + sin(time * 2.6f) * 8f)
    private fun butterflyY(time: Float): Float = sin(time * 0.75f) * (86f + sin(time * 2.6f) * 8f)

    private fun drawButterfly(canvas: Canvas) {
        val x = butterflyX(t)
        val y = butterflyY(t)
        val heading = atan2(butterflyY(t + 0.02f) - y, butterflyX(t + 0.02f) - x)
        val flap = abs(sin(t * 14f))

        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(heading * DEG)

        for (side in intArrayOf(-1, 1)) {
            canvas.save()
            canvas.scale(1f, (0.32f + flap * 0.68f) * side)

            // Hindwing (smaller, sweeping backwards).
            path.rewind()
            path.moveTo(-0.6f, 0.6f)
            path.cubicTo(-0.8f, 5.2f, -3.2f, 7.8f, -5.8f, 6.2f)
            path.cubicTo(-7.4f, 5.0f, -6.6f, 1.8f, -1.6f, 0.8f)
            path.close()
            paint.fillShader(hindWing)
            canvas.drawPath(path, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.6f
            paint.color = Color.rgb(186, 230, 253)
            canvas.drawPath(path, paint)

            // Forewing (larger, sweeping forwards and outwards).
            path.rewind()
            path.moveTo(1.2f, 0.6f)
            path.cubicTo(4.6f, 2.4f, 7.6f, 7.2f, 5.4f, 9.6f)
            path.cubicTo(3.4f, 11.4f, -0.4f, 9.2f, -1.2f, 3.6f)
            path.cubicTo(-1.4f, 2.0f, -0.2f, 0.9f, 1.2f, 0.6f)
            path.close()
            paint.fillShader(foreWing)
            canvas.drawPath(path, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.65f
            paint.color = Color.rgb(224, 242, 254)
            canvas.drawPath(path, paint)
            canvas.restore()
        }

        // Slim body, head at +x.
        paint.fill(Color.rgb(15, 23, 42))
        rect.set(-1.4f - 3.6f, -1.0f, -1.4f + 3.6f, 1.0f)
        canvas.drawOval(rect, paint)
        canvas.drawCircle(2.6f, 0f, 1.15f, paint)

        // Antennae.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.65f
        paint.color = Color.rgb(148, 163, 184)
        for (side in intArrayOf(-1, 1)) {
            val sd = side.toFloat()
            path.rewind()
            path.moveTo(3.3f, sd * 0.4f)
            path.quadTo(5.2f, sd * 1.4f, 6.6f, sd * 2.5f)
            canvas.drawPath(path, paint)
        }
        canvas.restore()
    }

    private companion object {
        const val REF_HUE = 142f // natural vine green
        const val DEG = (180.0 / PI).toFloat()
    }
}