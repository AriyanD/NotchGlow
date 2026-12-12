package app.notchglow.ring

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Jellyfish: a translucent neon jellyfish pulses its way around the camera, trailing seven
 * glowing tentacles along its wake through a dark, plankton-filled sea.
 *
 * Natural colors until an app, contact or default ring color is chosen; then the whole palette
 * shifts towards that color. Everything glowing is
 * drawn additively, so overlapping tentacles get brighter like in the original artwork.
 */
internal class JellyfishRenderer : ThemeRenderer() {
    private class Mote(val angle: Float, val r: Float, val size: Float, val speed: Float, val phase: Float, val cyan: Boolean)

    private val motes = Array(36) { i ->
        Mote(
            i / 36f * TAU + (i % 3) * 0.2f,
            48f + ((i * 19) % 88),
            0.7f + (i % 3) * 0.55f,
            0.12f + (i % 4) * 0.05f,
            i * 0.9f,
            i % 2 == 0
        )
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val addPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = ADD_MODE }
    private val path = Path()
    private val tentacle = Path()
    private val cur = FloatArray(2)
    private val nxt = FloatArray(2)

    // Per-frame samples of the wake: kind 0 = regular tentacles, kind 1 = the two oral arms.
    private val lagX = FloatArray(2 * (SEGS + 1))
    private val lagY = FloatArray(2 * (SEGS + 1))
    private val perpCos = FloatArray(2 * (SEGS + 1))
    private val perpSin = FloatArray(2 * (SEGS + 1))

    private lateinit var glow: Shader
    private lateinit var aura: Shader
    private lateinit var bell: Shader

    private fun buildShaders() {
        glow = RadialGradient(
        0f, 0f, 136f,
        intArrayOf(
            argb(34, 211, 238, 0.08f), argb(34, 211, 238, 0.08f), argb(139, 92, 246, 0.16f),
            argb(34, 211, 238, 0.06f), argb(0, 0, 0, 0f)
        ),
        floatArrayOf(0f, DESIGN_CAM_R / 136f, (DESIGN_CAM_R + 44f) / 136f, (DESIGN_CAM_R + 73.5f) / 136f, 1f),
        Shader.TileMode.CLAMP
        )
        aura = RadialGradient(
        1f, 0f, 28f,
        intArrayOf(argb(34, 211, 238, 0.45f), argb(34, 211, 238, 0.45f), argb(168, 85, 247, 0.22f), argb(0, 0, 0, 0f)),
        floatArrayOf(0f, 0.07f, 0.55f, 1f), Shader.TileMode.CLAMP
    )
        bell = RadialGradient(
        3f, 0f, 15f,
        intArrayOf(
            argb(224, 247, 255, 0.72f), argb(34, 211, 238, 0.46f),
            argb(168, 85, 247, 0.36f), argb(244, 114, 182, 0.55f)
        ),
        floatArrayOf(0f, 0.45f, 0.82f, 1f), Shader.TileMode.CLAMP
        )
    }

    // ---- palette: natural colors until the user picks a color, then hue-shifted towards it.
    private var hs = 0f
    private var ss = 1f
    private var key = Int.MIN_VALUE
    private var tentacleColors: List<Int> = emptyList()

    private fun argb(r: Int, g: Int, b: Int, a: Float): Int = withAlphaF(tintColor(Color.rgb(r, g, b), hs, ss), a)
    private fun rgbT(r: Int, g: Int, b: Int): Int = tintColor(Color.rgb(r, g, b), hs, ss)

    private fun applyPalette(p: ThemeParams) {
        val k = if (p.custom) (p.color or (0xFF shl 24)) else 0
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

    override fun extent(p: ThemeParams): Float = 150f

    /** Centre of the bell at [time]: a lap with a small surge right after each contraction. */
    private fun swim(time: Float, out: FloatArray) {
        val a = time * 0.62f + sin(time * 2.8f - 0.6f) * 0.08f
        val r = 90f + sin(time * 1.4f) * 6f
        out[0] = cos(a) * r
        out[1] = sin(a) * r
    }

    override fun render(canvas: Canvas, p: ThemeParams) {
        applyPalette(p)
        tentacleColors = p.segmentColors
        drawSea(canvas)
        drawJellyfish(canvas)
    }

    private fun drawSea(canvas: Canvas) {
        paint.fillShader(glow)
        canvas.drawCircle(0f, 0f, 138f, paint)
        paint.shader = null
        for (m in motes) {
            val a = m.angle + t * m.speed
            val alpha = 0.25f + 0.55f * (0.5f + 0.5f * sin(t * 2.4f + m.phase))
            paint.fill(if (m.cyan) argb(103, 232, 249, alpha) else argb(192, 132, 252, alpha))
            canvas.drawCircle(cos(a) * m.r, sin(a) * m.r, m.size, paint)
        }
    }

    private fun sampleWake() {
        for (kind in 0..1) {
            val maxLag = if (kind == 1) 1.35f else 1.75f
            for (s in 0..SEGS) {
                val lagT = t - s.toFloat() / SEGS * maxLag
                swim(lagT, cur)
                swim(lagT + 0.02f, nxt)
                val perp = atan2(nxt[1] - cur[1], nxt[0] - cur[0]) + PI.toFloat() / 2f
                val i = kind * (SEGS + 1) + s
                lagX[i] = cur[0]
                lagY[i] = cur[1]
                perpCos[i] = cos(perp)
                perpSin[i] = sin(perp)
            }
        }
    }

    private fun drawJellyfish(canvas: Canvas) {
        swim(t, cur)
        swim(t + 0.02f, nxt)
        val px = cur[0]
        val py = cur[1]
        val heading = atan2(nxt[1] - py, nxt[0] - px)
        val pulse = sin(t * 2.8f) // -1 contracted .. +1 relaxed
        val bw = 10.5f + pulse * 2.4f
        val bh = 14.5f - pulse * 2.0f

        sampleWake()

        // Long tentacles trailing along the swim path (world space), glow pass then core pass.
        addPaint.style = Paint.Style.STROKE
        addPaint.strokeCap = Paint.Cap.ROUND
        addPaint.shader = null
        for (k in 0 until TENTACLES) {
            val offsetFrac = k.toFloat() / (TENTACLES - 1) - 0.5f
            val oral = k == 2 || k == 4
            val base = if (oral) SEGS + 1 else 0
            tentacle.rewind()
            for (s in 0..SEGS) {
                val frac = s.toFloat() / SEGS
                val rootSpread = offsetFrac * (bw * 2f) * 1.02f * (1f - frac * 0.45f)
                val wave = sin(t * 5.2f - frac * 7.5f + k * 1.1f) * (4.2f + frac * 10f)
                val off = rootSpread + wave
                val x = lagX[base + s] + perpCos[base + s] * off
                val y = lagY[base + s] + perpSin[base + s] * off
                if (s == 0) tentacle.moveTo(x, y) else tentacle.lineTo(x, y)
            }
            val alpha = if (oral) 0.55f else 0.42f
            val cyan = k % 2 == 0
            val width = if (oral) 3.8f else 2.0f
            val selected = tentacleColors.getOrNull(k % tentacleColors.size.coerceAtLeast(1))
            val coreColor = selected ?: if (cyan) rgbT(56, 189, 248) else rgbT(192, 132, 252)
            val glowColor = mixColor(coreColor, Color.WHITE, 0.28f)
            addPaint.strokeWidth = width * 2.6f
            addPaint.color = withAlphaF(glowColor, alpha * 0.3f)
            canvas.drawPath(tentacle, addPaint)
            addPaint.strokeWidth = width
            addPaint.color = withAlphaF(coreColor, alpha)
            canvas.drawPath(tentacle, addPaint)
        }
        addPaint.strokeCap = Paint.Cap.BUTT

        // The bell, drawn at 2x, head towards +x.
        canvas.save()
        canvas.translate(px, py)
        canvas.rotate(heading * DEG)
        canvas.scale(2f, 2f)

        addPaint.fillShader(aura)
        canvas.drawCircle(0f, 0f, 28f, addPaint)

        path.rewind()
        path.moveTo(0f, -bw)
        path.cubicTo(bh * 1.15f, -bw * 0.95f, bh * 1.15f, bw * 0.95f, 0f, bw)
        path.quadTo(-2.5f, bw * 0.5f, 0f, 0f) // scalloped underside
        path.quadTo(-2.5f, -bw * 0.5f, 0f, -bw)
        path.close()
        addPaint.fillShader(bell)
        canvas.drawPath(path, addPaint)
        addPaint.shader = null
        addPaint.style = Paint.Style.STROKE
        addPaint.strokeWidth = 3.6f
        addPaint.color = argb(34, 211, 238, 0.28f)
        canvas.drawPath(path, addPaint)
        addPaint.strokeWidth = 1.4f
        addPaint.color = argb(165, 243, 252, 0.85f)
        canvas.drawPath(path, addPaint)

        // Glowing core.
        addPaint.style = Paint.Style.FILL
        addPaint.color = argb(244, 114, 182, 0.65f)
        for (sd in intArrayOf(-1, 1)) {
            canvas.save()
            canvas.translate(4.5f, sd * 3.2f)
            canvas.rotate(sd * 0.3f * DEG)
            canvas.drawOval(-3.2f, -1.8f, 3.2f, 1.8f, addPaint)
            canvas.restore()
        }
        canvas.restore()
    }

    private companion object {
        const val REF_HUE = 187f // natural cyan
        const val SEGS = 24
        const val TENTACLES = 7
        const val DEG = (180.0 / PI).toFloat()
    }
}