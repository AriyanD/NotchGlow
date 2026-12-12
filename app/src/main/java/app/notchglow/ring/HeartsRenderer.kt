package app.notchglow.ring

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Hearts: a ring of glossy hearts that beat (lub-dub) around the camera, with small hearts
 * floating outwards. "Number of rings" adds extra concentric rings of hearts that turn the
 * other way. Pink by default; a chosen color re-tints the hearts.
 */
internal class HeartsRenderer : ThemeRenderer() {
    private class Floater(var angle: Float = 0f, var angVel: Float = 0f, var r: Float = 0f, var speed: Float = 0f,
                          var size: Float = 0f, var life: Float = 0f, var maxLife: Float = 1f, var soft: Boolean = false)
    private class Palette(val fill: Shader, val halo: Shader)

    private val rnd = Random(14L)
    private val floaters = Array(28) { Floater() }
    private var primed = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val heart = Path().apply {
        moveTo(0f, 0.35f)
        cubicTo(-0.1f, -0.15f, -0.95f, -0.1f, -0.95f, 0.42f)
        cubicTo(-0.95f, 0.88f, -0.25f, 1.15f, 0f, 1.42f)
        cubicTo(0.25f, 1.15f, 0.95f, 0.88f, 0.95f, 0.42f)
        cubicTo(0.95f, -0.1f, 0.1f, -0.15f, 0f, 0.35f)
        close()
    }
    private val palettes = HashMap<Int, Palette>()
    private val natural = intArrayOf(
        Color.rgb(255, 61, 127), Color.rgb(192, 77, 255), Color.rgb(255, 59, 59), Color.rgb(255, 138, 92)
    )

    override fun extent(p: ThemeParams): Float = 230f

    private fun palette(base: Int): Palette = palettes.getOrPut(base) {
        val light = mixColor(base, Color.WHITE, 0.62f)
        val dark = mixColor(base, Color.BLACK, 0.42f)
        Palette(
            RadialGradient(-0.25f, -0.1f, 1.7f, intArrayOf(light, base, dark), floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP),
            RadialGradient(0f, 0.12f, 1.9f, intArrayOf(withAlphaF(base, 0.5f), withAlphaF(base, 0f)), floatArrayOf(0.25f, 1f), Shader.TileMode.CLAMP)
        )
    }

    private fun beat(): Float {
        val cycle = (t * 1.15f) % 1f
        val b1 = exp(-((cycle - 0.14f) / 0.06f).pow(2))
        val b2 = exp(-((cycle - 0.30f) / 0.07f).pow(2)) * 0.65f
        return (b1 + b2).coerceAtMost(1f)
    }

    private fun spawn(f: Floater, prewarm: Boolean) {
        f.angle = rnd.nextFloat() * TAU
        f.speed = 0.45f + rnd.nextFloat() * 0.65f
        f.maxLife = 1.4f + rnd.nextFloat() * 1.1f
        f.life = if (prewarm) rnd.nextFloat() * f.maxLife else 0f
        f.angVel = (rnd.nextFloat() - 0.5f) * 0.35f
        f.r = RING_R + 6f + if (prewarm) f.life * f.speed * 45f else 0f
        f.size = 3.5f + rnd.nextFloat() * 4.5f
        f.soft = rnd.nextFloat() <= 0.35f
    }

    /** Draw one heart pointing outwards at (x, y). */
    private fun drawHeart(canvas: Canvas, x: Float, y: Float, size: Float, rot: Float, alpha: Float, pal: Palette, glow: Boolean) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(rot * 180f / PI.toFloat())
        canvas.scale(size, size)
        canvas.translate(0f, -0.58f)
        paint.style = Paint.Style.FILL
        if (glow) {
            paint.shader = pal.halo
            paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
            canvas.drawCircle(0f, 0.12f, 1.9f, paint)
        }
        paint.shader = pal.fill
        paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawPath(heart, paint)
        paint.shader = null
        paint.color = argb(255, 255, 255, 0.48f * alpha)
        canvas.save()
        canvas.translate(-0.38f, 0.35f)
        canvas.rotate(-0.5f * 180f / PI.toFloat())
        canvas.drawOval(-0.18f, -0.1f, 0.18f, 0.1f, paint)
        canvas.restore()
        canvas.restore()
    }

    override fun render(canvas: Canvas, p: ThemeParams) {
        if (!primed) { floaters.forEach { spawn(it, true) }; primed = true }
        val b = beat()
        val rings = p.ringCount.coerceIn(1, 4)
        val ringBase = IntArray(rings) { i ->
            if (p.custom && i == 0) p.color or (0xFF shl 24)
            else if (p.custom && i < p.ringColors.size) p.ringColors[i] or (0xFF shl 24)
            else natural[i % natural.size]
        }
        val main = palette(ringBase[0])
        val soft = palette(mixColor(ringBase[0], Color.WHITE, 0.25f))

        // Beating aura behind everything.
        val aura = 112f + b * 16f
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            0f, 0f, aura,
            intArrayOf(withAlphaF(ringBase[0], 0f), withAlphaF(ringBase[0], 0f), withAlphaF(ringBase[0], 0.28f + b * 0.18f),
                withAlphaF(mixColor(ringBase[0], Color.BLACK, 0.2f), 0.14f + b * 0.08f), argb(0, 0, 0, 0f)),
            floatArrayOf(0f, 0.28f, 0.4f, 0.68f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, aura, paint)
        paint.shader = null

        // Small hearts drifting outwards.
        for (f in floaters) {
            f.life += dt
            if (f.life >= f.maxLife) { spawn(f, false); continue }
            val prog = f.life / f.maxLife
            f.r += f.speed * (dt * 45f)
            f.angle += f.angVel * dt
            val alpha = sin(prog * PI.toFloat()) * 0.78f
            drawHeart(canvas, cos(f.angle) * f.r, sin(f.angle) * f.r, f.size * (1f - prog * 0.35f),
                f.angle + PI.toFloat() / 2f, alpha, if (f.soft) soft else main, false)
        }

        // The main rings of hearts.
        for (ring in 0 until rings) {
            val pal = palette(ringBase[ring])
            val count = 12 + ring * 4
            val dir = if (ring % 2 == 0) 1f else -1f
            val baseRot = t * 0.35f * dir
            val ringR = RING_R + ring * 30f
            val scale = 0.86f.pow(ring)
            for (i in 0 until count) {
                val a = baseRot + i.toFloat() / count * TAU
                val rr = ringR + b * 3.5f + sin(t * 2.5f + i) * 1.5f
                val size = (10.5f + b * 2.2f + sin(t * 3f + i * 1.2f) * 0.8f) * scale
                drawHeart(canvas, cos(a) * rr, sin(a) * rr, size, a + PI.toFloat() / 2f, 0.96f, pal, true)
            }
        }

        // Soft pink rim around the camera.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.6f
        paint.color = withAlphaF(mixColor(ringBase[0], Color.WHITE, 0.45f), 0.35f + b * 0.3f)
        canvas.drawCircle(0f, 0f, DESIGN_CAM_R + 1.5f, paint)
    }

    private companion object { const val RING_R = 68f }
}
