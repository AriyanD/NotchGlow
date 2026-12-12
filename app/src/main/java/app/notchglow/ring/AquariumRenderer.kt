package app.notchglow.ring

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Aquarium: a ring of undulating water around the camera, cream sea anemones swaying on the
 * lens rim, two clownfish swimming laps (they periodically roll onto their side) and bubbles
 * drifting outwards.
 *
 * Fish and water retain their natural palette; the sea-anemone tentacles can be recolored with
 * the selected app, contact or default ring color. The SVG turbulence filter of the original
 * artwork is not available on Android, so the water edge is animated with extra sine waves instead.
 */
internal class AquariumRenderer : ThemeRenderer() {
    private class Bubble(var angle: Float, var r: Float, val speed: Float, val size: Float, val wobble: Float)
    private class Tentacle(
        val angle: Float, val len: Float, val width: Float, val phase: Float,
        val curveBias: Float, val stem: Int, val layer: Int, val cluster: Int
    )

    private val rnd = Random(5L)
    private val bubbles = Array(34) {
        Bubble(
            rnd.nextFloat() * TAU, CAM + 12f + rnd.nextFloat() * 80f,
            14f + rnd.nextFloat() * 20f, 2.2f + rnd.nextFloat() * 4.8f, rnd.nextFloat() * TAU
        )
    }

    // 8 clusters of 9 tentacles around the lens; back layer first so the front layer overlaps it.
    private val tentacles: List<Tentacle> = buildList {
        for (c in 0 until 8) {
            val clusterA = c / 8f * TAU
            for (j in 0 until 9) {
                val spread = (j / 8f - 0.5f) * 0.58f
                val layer = j % 2
                add(
                    Tentacle(
                        clusterA + spread,
                        (if (layer == 0) 15f else 21f) + ((c * 7 + j * 3) % 5),
                        if (layer == 0) 3.2f else 2.5f,
                        c * 1.1f + j * 0.65f,
                        spread * 0.8f,
                        if (layer == 0) Color.rgb(214, 206, 190) else Color.rgb(234, 227, 210),
                        layer, c
                    )
                )
            }
        }
    }.sortedByDescending { it.layer }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val band = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private val outer = Path()
    private val ribbon = Path()
    private val body = Path()
    private val shape = Path()
    private val tent = Path()
    private val rect = RectF()

    private val glow: Shader = RadialGradient(
        0f, 0f, 126f,
        intArrayOf(argb(6, 182, 212, 0.18f), argb(6, 182, 212, 0.18f), argb(14, 165, 233, 0.34f), argb(0, 0, 0, 0f)),
        floatArrayOf(0f, CAM / 126f, (CAM + 44f) / 126f, 1f), Shader.TileMode.CLAMP
    )
    private val water: Shader = RadialGradient(
        0f, 0f, 90f,
        intArrayOf(argb(6, 182, 212, 0.36f), argb(6, 182, 212, 0.36f), argb(14, 165, 233, 0.50f), argb(56, 189, 248, 0.38f)),
        floatArrayOf(0f, 52f / 90f, 71f / 90f, 1f), Shader.TileMode.CLAMP
    )
    private val collar: Shader = RadialGradient(
        0f, 0f, CAM + 18f,
        intArrayOf(argb(140, 130, 112, 0.65f), argb(140, 130, 112, 0.65f), argb(195, 185, 165, 0.25f), argb(0, 0, 0, 0f)),
        floatArrayOf(0f, (CAM - 2f) / (CAM + 18f), 0.84f, 1f), Shader.TileMode.CLAMP
    )
    private val fishBody: Shader = LinearGradient(
        0f, -3.2f, 0f, 3.2f,
        intArrayOf(ORANGE_DARK, ORANGE_LIGHT, ORANGE_DEEP), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
    )

    override fun extent(p: ThemeParams): Float = 150f

    override fun render(canvas: Canvas, p: ThemeParams) {
        drawWater(canvas)
        drawAnemones(canvas, p)
        drawFish(canvas, 0f, 2.5f, 0.82f, 1.95f, 0f)
        drawFish(canvas, -0.68f, -4.0f, 0.82f, 1.55f, 3.8f)
        drawBubbles(canvas)
        // The camera itself sits in the middle of the reef.
        paint.fill(Color.BLACK)
        canvas.drawCircle(0f, 0f, CAM, paint)
    }

    // ---------------------------------------------------------------- water

    private fun traceBand() {
        val steps = 120
        outer.rewind()
        band.rewind()
        for (i in 0..steps) {
            val a = i.toFloat() / steps * TAU
            val wave = sin(a * 6f + t * 2.8f) * 3.8f + cos(a * 4f - t * 2.1f) * 2.8f +
                sin(a * 11f + t * 4.1f) * 0.9f
            val r = 85f + wave
            val x = cos(a) * r
            val y = sin(a) * r
            if (i == 0) { band.moveTo(x, y); outer.moveTo(x, y) } else { band.lineTo(x, y); outer.lineTo(x, y) }
        }
        band.close()
        outer.close()
        for (i in steps downTo 0) {
            val a = i.toFloat() / steps * TAU
            val wave = sin(a * 5f - t * 2.4f) * 3.0f + cos(a * 7f + t * 1.9f) * 2.0f +
                sin(a * 13f - t * 3.7f) * 0.8f
            val r = 56f + wave
            val x = cos(a) * r
            val y = sin(a) * r
            if (i == steps) band.moveTo(x, y) else band.lineTo(x, y)
        }
        band.close()
    }

    private fun drawWater(canvas: Canvas) {
        paint.fillShader(glow)
        canvas.drawCircle(0f, 0f, 128f, paint)

        traceBand()
        paint.fillShader(water)
        canvas.drawPath(band, paint)
        paint.shader = null

        // Refracted caustic ribbons, clipped to the outer edge of the band.
        canvas.save()
        canvas.clipPath(outer)
        paint.style = Paint.Style.STROKE
        for (b in 0 until 3) {
            ribbon.rewind()
            val steps = 110
            for (i in 0..steps) {
                val a = i.toFloat() / steps * TAU
                val r = 64f + b * 8f +
                    sin(a * (5 + b * 2) + t * (3.2f - b * 0.7f)) * 4.2f +
                    cos(a * 3f - t * 2.5f + b) * 2.4f
                if (i == 0) ribbon.moveTo(cos(a) * r, sin(a) * r) else ribbon.lineTo(cos(a) * r, sin(a) * r)
            }
            ribbon.close()
            paint.strokeWidth = if (b == 1) 3.2f else 2.2f
            paint.color = if (b == 1) argb(224, 242, 254, 0.52f) else argb(125, 211, 252, 0.38f)
            canvas.drawPath(ribbon, paint)
        }
        canvas.restore()

        // Shimmering surface edge.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.8f
        paint.color = argb(186, 230, 253, 0.62f)
        canvas.drawPath(band, paint)
    }

    // ------------------------------------------------------------- anemones

    private fun drawAnemones(canvas: Canvas, p: ThemeParams) {
        paint.fillShader(collar)
        canvas.drawCircle(0f, 0f, CAM + 18f, paint)
        paint.shader = null

        val baseR = CAM - 1f
        val chosen = p.color or (0xFF shl 24)
        val sectionColors = p.segmentColors.takeIf { p.segmentCount > 1 && it.size > 1 }.orEmpty()
        for (ten in tentacles) {
            val sectionColor = sectionColors.getOrNull((ten.cluster * sectionColors.size / 8).coerceAtMost(sectionColors.lastIndex))
            val tentacleColor = sectionColor ?: if (p.custom) chosen else null
            val baseColor = tentacleColor?.let { mixColor(it, Color.BLACK, 0.32f) } ?: Color.rgb(158, 149, 132)
            val tipColor = tentacleColor?.let { mixColor(it, Color.WHITE, 0.36f) } ?: Color.rgb(255, 253, 247)
            val sway = sin(t * 2.2f + ten.phase) * 0.22f + cos(t * 1.3f - ten.phase) * 0.1f
            val bx = cos(ten.angle) * baseR
            val by = sin(ten.angle) * baseR
            val midA = ten.angle + sway * 0.45f + ten.curveBias * 0.25f
            val midR = baseR + ten.len * 0.55f
            val mx = cos(midA) * midR
            val my = sin(midA) * midR
            val tipA = ten.angle + sway + ten.curveBias * 0.45f
            val tipR = baseR + ten.len
            val tx = cos(tipA) * tipR
            val ty = sin(tipA) * tipR

            tent.rewind()
            tent.moveTo(bx, by)
            tent.quadTo(mx, my, tx, ty)
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = ten.width
            paint.color = tentacleColor?.let { mixColor(it, Color.WHITE, 0.12f) } ?: ten.stem
            canvas.drawPath(tent, paint)

            // Cheap gradient: dark root and bright tip painted over the stem colour.
            val k0 = 0.25f
            val rx = (1 - k0) * (1 - k0) * bx + 2 * (1 - k0) * k0 * mx + k0 * k0 * tx
            val ry = (1 - k0) * (1 - k0) * by + 2 * (1 - k0) * k0 * my + k0 * k0 * ty
            paint.color = baseColor
            canvas.drawLine(bx, by, rx, ry, paint)
            val k1 = 0.58f
            val ux = (1 - k1) * (1 - k1) * bx + 2 * (1 - k1) * k1 * mx + k1 * k1 * tx
            val uy = (1 - k1) * (1 - k1) * by + 2 * (1 - k1) * k1 * my + k1 * k1 * ty
            paint.color = tipColor
            paint.strokeWidth = ten.width * 0.85f
            canvas.drawLine(ux, uy, tx, ty, paint)

            paint.style = Paint.Style.FILL
            paint.color = argb(254, 249, 235, 0.22f)
            canvas.drawCircle(tx, ty, ten.width * 1.25f, paint)
            paint.color = tipColor
            canvas.drawCircle(tx, ty, ten.width * 0.62f, paint)
        }
        paint.strokeCap = Paint.Cap.BUTT
    }

    // ----------------------------------------------------------------- fish

    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val u = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }

    private fun fillPath(canvas: Canvas, p: Path, color: Int, alpha: Float = 1f) {
        paint.fill(withAlphaF(color, alpha))
        canvas.drawPath(p, paint)
    }

    private fun strokePath(canvas: Canvas, p: Path, color: Int, width: Float, alpha: Float = 1f) {
        paint.style = Paint.Style.STROKE
        paint.shader = null
        paint.strokeWidth = width
        paint.color = withAlphaF(color, alpha)
        canvas.drawPath(p, paint)
    }

    private fun traceBody(w: Float) {
        body.rewind()
        body.moveTo(7.4f, 0f)
        body.cubicTo(7.2f, -2.5f * w, 3.8f, -3.1f * w, 0.2f, -2.65f * w)
        body.cubicTo(-3.2f, -2.15f * w, -5.6f, -1.15f * w, -6.5f, -0.85f * w)
        body.lineTo(-6.5f, 0.85f * w)
        body.cubicTo(-5.6f, 1.15f * w, -3.2f, 2.15f * w, 0.2f, 2.65f * w)
        body.cubicTo(3.8f, 3.1f * w, 7.2f, 2.5f * w, 7.4f, 0f)
        body.close()
    }

    private fun drawFish(canvas: Canvas, angleOffset: Float, radiusOffset: Float, speed: Float, scale: Float, rollOffset: Float) {
        val a = t * speed + angleOffset
        val r = 70f + radiusOffset + sin(a * 6f + t * 2.8f) * 2.6f
        val heading = a + PI.toFloat() / 2f
        val tailWag = sin(t * 10f + rollOffset) * 0.34f

        // Mostly seen from above (roll = 0), periodically rolling onto its side (roll = 1).
        val rt = (t + rollOffset) % 9f
        val roll = when {
            rt >= 5.8f && rt < 6.45f -> smoothstep(5.8f, 6.45f, rt)
            rt >= 6.45f && rt < 8.15f -> 1f
            rt >= 8.15f && rt < 8.8f -> 1f - smoothstep(8.15f, 8.8f, rt)
            else -> 0f
        }
        val w = 1f + roll * 0.42f

        canvas.save()
        canvas.translate(cos(a) * r, sin(a) * r)
        canvas.rotate(heading * DEG)
        canvas.scale(scale, scale)

        // Tail fin.
        canvas.save()
        canvas.translate(-6.3f, 0f)
        canvas.rotate(tailWag * DEG)
        canvas.scale(1f, 0.28f + roll * 0.72f)
        shape.rewind()
        shape.moveTo(0f, -0.8f)
        shape.cubicTo(-2.2f, -2.8f, -4.6f, -3.9f, -5.8f, -2.6f)
        shape.cubicTo(-6.4f, -1.0f, -6.4f, 1.0f, -5.8f, 2.6f)
        shape.cubicTo(-4.6f, 3.9f, -2.2f, 2.8f, 0f, 0.8f)
        shape.close()
        fillPath(canvas, shape, ORANGE_DARK)
        strokePath(canvas, shape, INK, 1.05f)
        canvas.restore()

        // Pectoral fins seen from above.
        if (roll < 0.92f) {
            val alpha = 1f - roll
            val paddle = sin(t * 8f + rollOffset) * 0.24f
            for (side in intArrayOf(-1, 1)) {
                val sd = side.toFloat()
                canvas.save()
                canvas.translate(1.8f, sd * 2.1f)
                canvas.rotate(sd * (0.52f + paddle) * DEG)
                shape.rewind()
                shape.moveTo(-0.8f, 0f)
                shape.cubicTo(-1.2f, sd * 2.4f, 0.6f, sd * 3.4f, 1.5f, sd * 2.2f)
                shape.cubicTo(1.8f, sd * 1.1f, 0.8f, sd * 0.2f, -0.8f, 0f)
                shape.close()
                fillPath(canvas, shape, ORANGE_DARK, alpha)
                strokePath(canvas, shape, INK, 0.85f, alpha)
                canvas.restore()
            }
        }

        // Dorsal / anal / pelvic fins seen from the side.
        if (roll > 0.08f) {
            shape.rewind()
            shape.moveTo(2.4f, -2.9f); shape.quadTo(0.8f, -5.3f, -0.8f, -3.2f); shape.close()
            shape.moveTo(-1.4f, -2.8f); shape.quadTo(-3.4f, -5.0f, -4.6f, -2.0f); shape.close()
            shape.moveTo(2.4f, 2.9f); shape.quadTo(1.0f, 5.1f, -0.2f, 3.0f); shape.close()
            shape.moveTo(-1.8f, 2.7f); shape.quadTo(-3.6f, 4.8f, -4.8f, 1.8f); shape.close()
            fillPath(canvas, shape, ORANGE_DARK, roll)
            strokePath(canvas, shape, INK, 0.9f, roll)
        }

        // Body.
        traceBody(w)
        paint.fillShader(fishBody)
        canvas.drawPath(body, paint)
        paint.shader = null

        // Three white bands, clipped to the body.
        canvas.save()
        canvas.clipPath(body)
        val bands = floatArrayOf(3.6f, 1.05f, 4.6f, -0.5f, 1.2f, 4.6f, -5.1f, 0.78f, 3.5f)
        for (i in 0 until 3) {
            rect.set(bands[i * 3] - bands[i * 3 + 1], -bands[i * 3 + 2], bands[i * 3] + bands[i * 3 + 1], bands[i * 3 + 2])
            paint.fill(WHITE_BAND)
            canvas.drawOval(rect, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.75f
            paint.color = INK
            canvas.drawOval(rect, paint)
        }
        if (roll < 0.85f) {
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = 0.75f
            paint.color = withAlphaF(Color.rgb(254, 215, 170), (1f - roll) * 0.28f)
            canvas.drawLine(-4.8f, 0f, 5f, 0f, paint)
            paint.strokeCap = Paint.Cap.BUTT
        }
        canvas.restore()

        // Pectoral fin over the body when seen from the side.
        if (roll > 0.15f) {
            canvas.save()
            canvas.translate(1.4f, 0.9f)
            canvas.rotate((0.25f + sin(t * 8f + rollOffset) * 0.16f) * DEG)
            shape.rewind()
            shape.moveTo(0.8f, -0.4f)
            shape.cubicTo(-1.8f, -1.6f, -2.8f, 1.4f, -0.8f, 2.4f)
            shape.cubicTo(0.6f, 2.2f, 1.2f, 0.8f, 0.8f, -0.4f)
            shape.close()
            fillPath(canvas, shape, ORANGE_LIGHT, roll)
            strokePath(canvas, shape, INK, 0.85f, roll)
            canvas.restore()
        }

        // Eyes: two from above, one in profile.
        if (roll < 0.5f) {
            val ea = max(0f, 1f - roll * 1.4f)
            for (side in intArrayOf(-1, 1)) {
                paint.fill(withAlphaF(INK, ea))
                canvas.drawCircle(5.1f, side * 1.35f, 0.72f, paint)
                paint.fill(withAlphaF(Color.WHITE, ea))
                canvas.drawCircle(5.32f, side * 1.42f, 0.22f, paint)
            }
        } else {
            val ea = ((roll - 0.5f) * 2f).coerceAtMost(1f)
            paint.fill(withAlphaF(INK, ea))
            canvas.drawCircle(5.1f, -1.15f, 0.9f, paint)
            paint.fill(withAlphaF(Color.WHITE, ea))
            canvas.drawCircle(5.35f, -1.35f, 0.28f, paint)
        }
        canvas.restore()
    }

    // -------------------------------------------------------------- bubbles

    private fun drawBubbles(canvas: Canvas) {
        for (b in bubbles) {
            b.r += b.speed * dt
            if (b.r > 145f) {
                b.r = CAM + 10f + rnd.nextFloat() * 14f
                b.angle = rnd.nextFloat() * TAU
            }
            val a = b.angle + sin(t * 3f + b.wobble) * 0.06f
            val x = cos(a) * b.r
            val y = sin(a) * b.r
            val alpha = max(0f, 1f - (b.r - CAM) / 115f) * 0.85f
            if (alpha <= 0.01f) continue
            paint.fill(argb(103, 232, 249, 0.18f * alpha))
            canvas.drawCircle(x, y, b.size, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.1f
            paint.color = argb(165, 243, 252, alpha)
            canvas.drawCircle(x, y, b.size, paint)
            paint.fill(argb(255, 255, 255, 0.75f * alpha))
            canvas.drawCircle(x - b.size * 0.35f, y - b.size * 0.35f, b.size * 0.25f, paint)
        }
    }

    private companion object {
        const val CAM = DESIGN_CAM_R
        const val DEG = (180.0 / PI).toFloat()
        val ORANGE_DARK = Color.rgb(234, 88, 12)
        val ORANGE_LIGHT = Color.rgb(249, 115, 22)
        val ORANGE_DEEP = Color.rgb(194, 65, 12)
        val INK = Color.rgb(9, 13, 22)
        val WHITE_BAND = Color.rgb(248, 250, 252)
    }
}