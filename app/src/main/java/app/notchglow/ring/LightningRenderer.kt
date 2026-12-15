package app.notchglow.ring

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lightning: a blue-violet plasma aura around the camera, four crackling electric arcs that
 * circle the lens and random bolts that shoot outwards.
 *
 * Natural colors until an app, contact or default ring color is chosen; then the whole palette
 * (aura, arcs and bolts) shifts towards that color. Everything glowing is drawn additively.
 */
internal class LightningRenderer : ThemeRenderer() {
    private class Bolt {
        val pts = FloatArray(2 * (SEGS + 1))
        var life = 0f
        var maxLife = 1f
        var active = false
    }

    private val rnd = Random(77L)
    private val bolts = Array(6) { Bolt() }
    private var nextBoltIn = 0.25f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val addPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = ADD_MODE }
    private val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = ADD_MODE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val sweepOval = RectF()
    private val path = Path()
    private lateinit var aura: Shader

    override fun extent(p: ThemeParams): Float = 135f

    // ---- palette: natural colors until the user picks a color, then hue-shifted towards it.
    private var hs = 0f
    private var ss = 1f
    private var key = Int.MIN_VALUE
    private var arcColors: List<Int> = emptyList()

    private fun argb(r: Int, g: Int, b: Int, a: Float): Int = withAlphaF(tintColor(Color.rgb(r, g, b), hs, ss), a)
    private fun rgbLightning(r: Int, g: Int, b: Int): Int = tintColor(Color.rgb(r, g, b), hs, ss)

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
        val inner = CAM - 2f
        fun off(s: Float) = (inner + (110f - inner) * s) / 110f
        aura = RadialGradient(
            0f, 0f, 110f,
            intArrayOf(
                argb(130, 225, 255, 0.72f), argb(130, 225, 255, 0.72f), argb(65, 145, 255, 0.38f),
                argb(138, 60, 255, 0.16f), argb(0, 0, 0, 0f)
            ),
            floatArrayOf(0f, off(0f), off(0.28f), off(0.62f), 1f), Shader.TileMode.CLAMP
        )
    }

    override fun render(canvas: Canvas, p: ThemeParams) {
        applyPalette(p)
        arcColors = p.segmentColors
        drawPlasma(canvas)
        if (p.sweep) drawSweep(canvas, p)
        drawBolts(canvas)
        drawCutout(canvas)
    }

    /** A crackling plasma arc that races around the camera while Sweep motion is active. */
    private fun drawSweep(canvas: Canvas, p: ThemeParams) {
        val head = -90f + (t * 220f) % 360f
        val trail = SWEEP_TRAIL_DEG
        val slices = 16
        val slice = trail / slices
        val radius = CAM + 13f
        sweepOval.set(-radius, -radius, radius, radius)
        for (i in 0 until slices) {
            val progress = (i + 1f) / slices
            val start = head - trail + i * slice
            val sectionColor = p.segmentColors.takeIf { it.isNotEmpty() }?.let { colors ->
                val turn = ((start + 90f) % 360f + 360f) % 360f
                colors[(turn / 360f * colors.size).toInt().coerceIn(0, colors.size - 1)]
            } ?: rgbLightning(120, 215, 255)
            val color = mixColor(sectionColor, Color.WHITE, 0.28f + 0.58f * progress)
            sweepPaint.strokeWidth = 2.4f + 5.2f * progress
            sweepPaint.color = withAlphaF(color, progress * progress * 0.72f)
            canvas.drawArc(sweepOval, start, slice * 1.35f, false, sweepPaint)
        }
    }

    private fun drawPlasma(canvas: Canvas) {
        addPaint.fillShader(aura)
        canvas.drawCircle(0f, 0f, 112f, addPaint)
        addPaint.shader = null

        addPaint.style = Paint.Style.STROKE
        addPaint.strokeCap = Paint.Cap.BUTT
        for (arc in 0 until 4) {
            val steps = 42
            val startA = t * (1.2f + arc * 0.4f) + arc * 1.5f
            path.rewind()
            for (i in 0..steps) {
                val u = i.toFloat() / steps
                val a = startA + u * PI.toFloat() * 1.15f
                val jitter = (sin(i * 13.7f + t * 28f + arc * 7f) * 4.5f + cos(i * 23f + t * 35f) * 2.5f) *
                    sin(u * PI.toFloat())
                val r = CAM + 12f + arc * 4f + jitter
                if (i == 0) path.moveTo(cos(a) * r, sin(a) * r) else path.lineTo(cos(a) * r, sin(a) * r)
            }
            val cyan = arc % 2 == 0
            val width = if (arc == 0) 2.2f else 1.4f
            val selected = arcColors.getOrNull(arc % arcColors.size.coerceAtLeast(1))
            val coreColor = selected ?: if (cyan) rgbLightning(56, 189, 248) else rgbLightning(168, 85, 247)
            val glowColor = mixColor(coreColor, Color.WHITE, 0.34f)
            addPaint.strokeWidth = width * 3.4f
            addPaint.color = withAlphaF(glowColor, 0.22f)
            canvas.drawPath(path, addPaint)
            addPaint.strokeWidth = width
            addPaint.color = withAlphaF(coreColor, if (cyan) 0.85f else 0.65f)
            canvas.drawPath(path, addPaint)
        }
    }

    private fun spawnBolt(b: Bolt) {
        var curR = CAM + 4f
        var curA = rnd.nextFloat() * TAU
        b.pts[0] = cos(curA) * curR
        b.pts[1] = sin(curA) * curR
        for (i in 1..SEGS) {
            curR += 8f + rnd.nextFloat() * 11f
            curA += (rnd.nextFloat() - 0.5f) * 0.24f
            b.pts[2 * i] = cos(curA) * curR
            b.pts[2 * i + 1] = sin(curA) * curR
        }
        b.life = 0f
        b.maxLife = 0.22f + rnd.nextFloat() * 0.16f
        b.active = true
    }

    private fun drawBolts(canvas: Canvas) {
        nextBoltIn -= dt
        if (nextBoltIn <= 0f) {
            bolts.firstOrNull { !it.active }?.let { spawnBolt(it) }
            nextBoltIn = 0.25f + rnd.nextFloat() * 0.45f
        }
        addPaint.style = Paint.Style.STROKE
        addPaint.strokeCap = Paint.Cap.ROUND
        for ((boltIndex, b) in bolts.withIndex()) {
            if (!b.active) continue
            b.life += dt
            if (b.life >= b.maxLife) { b.active = false; continue }
            val alpha = 1f - b.life / b.maxLife
            path.rewind()
            path.moveTo(b.pts[0], b.pts[1])
            for (i in 1..SEGS) path.lineTo(b.pts[2 * i], b.pts[2 * i + 1])
            val selected = arcColors.getOrNull(boltIndex % arcColors.size.coerceAtLeast(1))
            val boltColor = selected ?: rgbLightning(180, 240, 255)
            addPaint.strokeWidth = (2f * alpha + 0.6f) * 3.2f
            addPaint.color = withAlphaF(mixColor(boltColor, Color.WHITE, 0.3f), alpha * 0.25f)
            canvas.drawPath(path, addPaint)
            addPaint.strokeWidth = 2f * alpha + 0.6f
            addPaint.color = withAlphaF(boltColor, alpha)
            canvas.drawPath(path, addPaint)
        }
        addPaint.strokeCap = Paint.Cap.BUTT
    }

    private fun drawCutout(canvas: Canvas) {
        paint.style = Paint.Style.STROKE
        paint.shader = null
        paint.strokeWidth = 1.6f
        paint.color = argb(145, 225, 255, 0.65f)
        canvas.drawCircle(0f, 0f, CAM + 1f, paint)
        paint.fill(Color.BLACK)
        canvas.drawCircle(0f, 0f, CAM, paint)
    }

    private companion object {
        const val CAM = DESIGN_CAM_R
        const val SEGS = 7
        const val REF_HUE = 200f // natural electric blue
        const val SWEEP_TRAIL_DEG = 108f
    }
}
