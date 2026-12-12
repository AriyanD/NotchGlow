package app.notchglow.ring

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Black hole: the camera is the event horizon. A slowly turning, twinkling starfield is
 * gravitationally lensed close to the hole (stars stretch into short tangential streaks), with
 * glowing bright stars, two olive-gold Einstein-ring arcs and a lensed amber galaxy streak.
 *
 * Fixed palette: the ring color setting does not apply to this theme. The deep-space backdrop
 * fades to transparent so it blends with whatever is behind the ring.
 */
internal class BlackHoleRenderer : ThemeRenderer() {
    private class Star(
        val r: Float, val angle: Float, val size: Float, val alpha: Float,
        val speed: Float, val phase: Float, val drift: Float, val rgb: Int
    )
    private class Bright(val angle: Float, val r: Float, val size: Float, val drift: Float, val glow: Shader)
    private class Dust(val angle: Float, val r: Float, val size: Float, val color: Int)

    private val rnd = Random(4217L)

    private val stars = Array(280) {
        val r = R + 10f + rnd.nextFloat().pow(0.72f) * 150f
        val roll = rnd.nextFloat()
        Star(
            r, rnd.nextFloat() * TAU,
            0.45f + rnd.nextFloat().pow(2.2f) * 1.65f,
            0.28f + rnd.nextFloat() * 0.72f,
            1.0f + rnd.nextFloat() * 2.5f,
            rnd.nextFloat() * TAU,
            (0.012f + rnd.nextFloat() * 0.025f) * (if (r < 95f) 1.5f else 0.6f),
            when {
                roll < 0.65f -> Color.rgb(235, 245, 255)
                roll < 0.88f -> Color.rgb(175, 210, 255)
                else -> Color.rgb(250, 220, 165)
            }
        )
    }

    private val bright: Array<Bright> = arrayOf(
        brightStar(-PI.toFloat() * 0.78f, 74f, 7.5f, 0.018f),
        brightStar(PI.toFloat() * 0.24f, 70f, 6.8f, 0.018f),
        brightStar(-PI.toFloat() * 0.06f, 102f, 5.2f, 0.010f),
        brightStar(-PI.toFloat() * 0.68f, 132f, 4.0f, 0.008f)
    )

    private val dust = Array(95) {
        val tp = rnd.nextFloat()
        val angle = -PI.toFloat() * 0.92f + tp * 1.15f
        val edge = sin(tp * PI.toFloat())
        val a = (0.18f + rnd.nextFloat() * 0.5f) * edge
        val warm = rnd.nextFloat() < 0.75f
        val size = 0.6f + rnd.nextFloat() * 1.5f
        Dust(angle, 118f + edge * 10f + (rnd.nextFloat() - 0.5f) * 9f, size,
            if (warm) argb(235, 185, 105, a) else argb(225, 235, 255, a))
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val oval = RectF()

    private val backdrop: Shader = RadialGradient(
        0f, 0f, 200f,
        intArrayOf(argb(14, 25, 45, 0.92f), argb(14, 25, 45, 0.92f), argb(10, 19, 36, 0.80f), argb(5, 9, 20, 0.45f), argb(2, 4, 8, 0f)),
        floatArrayOf(0f, R / 200f, 0.38f, 0.75f, 1f), Shader.TileMode.CLAMP
    )

    // Amber galaxy streak, drawn in a frame that turns very slowly.
    private val galaxyShader: Shader = LinearGradient(
        -135f, -35f, 35f, -135f,
        intArrayOf(argb(195, 135, 65, 0f), argb(210, 155, 80, 0.24f), argb(185, 145, 85, 0.16f), argb(160, 120, 70, 0f)),
        floatArrayOf(0f, 0.28f, 0.55f, 1f), Shader.TileMode.CLAMP
    )

    private val arcA = Arc(-PI.toFloat() * 0.82f, -PI.toFloat() * 0.16f, 73f, 5.5f, 0.42f)
    private val arcB = Arc(PI.toFloat() * 0.14f, PI.toFloat() * 0.82f, 74f, 6.0f, 0.38f)

    // Silver-blue halo hugging the horizon; stops are positioned between R-1 and R+28.
    private val halo: Shader = run {
        val inner = R - 1f
        val outerR = R + 28f
        fun off(s: Float) = (inner + (outerR - inner) * s) / outerR
        RadialGradient(
            0f, 0f, outerR,
            intArrayOf(
                argb(215, 230, 248, 0.58f), argb(215, 230, 248, 0.58f), argb(155, 185, 225, 0.32f),
                argb(95, 130, 185, 0.12f), argb(5, 10, 20, 0f)
            ),
            floatArrayOf(0f, off(0f), off(0.28f), off(0.65f), 1f), Shader.TileMode.CLAMP
        )
    }

    override fun extent(p: ThemeParams): Float = 205f

    override fun render(canvas: Canvas, p: ThemeParams) {
        paint.fillShader(backdrop)
        canvas.drawCircle(0f, 0f, 200f, paint)
        paint.shader = null
        drawGalaxyAndArcs(canvas)
        drawStars(canvas)
        drawHorizon(canvas)
    }

    private fun brightStar(angle: Float, r: Float, size: Float, drift: Float): Bright {
        val rad = size * 2.2f
        val glow = RadialGradient(
            0f, 0f, rad,
            intArrayOf(
                argb(255, 255, 255, 0.98f), argb(220, 238, 255, 0.72f),
                argb(140, 185, 255, 0.2f), argb(0, 0, 0, 0f)
            ),
            floatArrayOf(0f, 0.32f, 0.65f, 1f), Shader.TileMode.CLAMP
        )
        return Bright(angle, r, size, drift, glow)
    }

    private fun drawStars(canvas: Canvas) {
        paint.strokeCap = Paint.Cap.ROUND
        for (s in stars) {
            val a = s.angle + t * s.drift
            val x = cos(a) * s.r
            val y = sin(a) * s.r
            val tw = 0.72f + 0.28f * sin(t * s.speed + s.phase)
            val alpha = s.alpha * tw
            if (s.r < 92f) {
                // Tangential stretch for stars near the horizon.
                val stretch = (1f - (s.r - R) / 55f) * 3.8f + 1.2f
                val ta = a + PI.toFloat() / 2f
                paint.style = Paint.Style.STROKE
                paint.shader = null
                paint.strokeWidth = s.size * 0.95f
                paint.color = withAlphaF(s.rgb, alpha * 0.85f)
                canvas.drawLine(
                    x - cos(ta) * stretch, y - sin(ta) * stretch,
                    x + cos(ta) * stretch, y + sin(ta) * stretch, paint
                )
            } else {
                paint.fill(withAlphaF(s.rgb, alpha))
                canvas.drawCircle(x, y, s.size, paint)
            }
        }
        paint.strokeCap = Paint.Cap.BUTT

        for (b in bright) {
            val a = b.angle + t * b.drift
            canvas.save()
            canvas.translate(cos(a) * b.r, sin(a) * b.r)
            paint.fillShader(b.glow)
            canvas.drawCircle(0f, 0f, b.size * 2.2f, paint)
            paint.shader = null
            canvas.restore()
        }
    }

    private class Arc(val start: Float, val end: Float, val radius: Float, val width: Float, val peak: Float)

    private fun strokeShader(canvas: Canvas, shader: Shader, width: Float, alpha: Int, radius: Float, startRad: Float, endRad: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = width
        paint.color = Color.BLACK // opaque: the paint alpha modulates the shader
        paint.shader = shader
        paint.alpha = alpha
        oval.set(-radius, -radius, radius, radius)
        canvas.drawArc(oval, startRad * DEG, (endRad - startRad) * DEG, false, paint)
        paint.shader = null
        paint.strokeCap = Paint.Cap.BUTT
    }

    private val arcShaders = HashMap<Arc, Shader>()

    private fun arcShader(a: Arc): Shader = arcShaders.getOrPut(a) {
        val x0 = cos(a.start) * a.radius
        val y0 = sin(a.start) * a.radius
        val x1 = cos(a.end) * a.radius
        val y1 = sin(a.end) * a.radius
        LinearGradient(
            x0, y0, x1, y1,
            intArrayOf(
                argb(185, 182, 110, 0f), argb(185, 182, 110, a.peak * 0.72f), argb(195, 192, 122, a.peak),
                argb(185, 182, 110, a.peak * 0.72f), argb(185, 182, 110, 0f)
            ),
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f), Shader.TileMode.CLAMP
        )
    }

    private fun drawGalaxyAndArcs(canvas: Canvas) {
        val rot = t * 0.025f

        // Lensed amber galaxy streak with a soft under-glow and scattered dust.
        canvas.save()
        canvas.rotate(rot * 0.4f * DEG)
        val gs = -PI.toFloat() * 0.92f
        val ge = -PI.toFloat() * 0.26f
        strokeShader(canvas, galaxyShader, 16f, 70, 124f, gs, ge)
        strokeShader(canvas, galaxyShader, 8f, 255, 124f, gs, ge)
        for (d in dust) {
            paint.fill(d.color)
            canvas.drawCircle(cos(d.angle) * d.r, sin(d.angle) * d.r, d.size, paint)
        }
        canvas.restore()

        // Feathered Einstein-ring arcs above and below the hole.
        canvas.save()
        canvas.rotate(rot * DEG)
        for (a in arrayOf(arcA, arcB)) {
            val sh = arcShader(a)
            strokeShader(canvas, sh, a.width * 2.4f, 80, a.radius, a.start, a.end)
            strokeShader(canvas, sh, a.width, 255, a.radius, a.start, a.end)
        }
        canvas.restore()
    }

    private fun drawHorizon(canvas: Canvas) {
        paint.fillShader(halo)
        canvas.drawCircle(0f, 0f, R + 28f, paint)
        paint.shader = null

        // Razor-thin photon ring with a soft glow.
        val pulse = sin(t * 2.0f) * 0.06f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3.4f
        paint.color = argb(185, 215, 255, 0.22f)
        canvas.drawCircle(0f, 0f, R + 0.6f, paint)
        paint.strokeWidth = 1.25f
        paint.color = argb(220, 235, 255, 0.68f + pulse)
        canvas.drawCircle(0f, 0f, R + 0.6f, paint)

        // Pitch-black shadow swallowing all light.
        paint.fill(Color.BLACK)
        canvas.drawCircle(0f, 0f, R, paint)
    }

    private companion object {
        const val R = DESIGN_CAM_R
        const val DEG = (180.0 / PI).toFloat()
    }
}