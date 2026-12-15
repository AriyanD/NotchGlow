package app.notchglow.ring

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

/**
 * Fire: a white-hot corona at the cutout edge, flame tongues, rising embers and sparks.
 * Everything is additive so overlapping flames get brighter, like the original artwork.
 * The natural palette is yellow-white -> orange -> crimson; a chosen color shifts its hue.
 */
internal class FireRenderer : ThemeRenderer() {
    private class Flame(var angle: Float = 0f, var angVel: Float = 0f, var r: Float = 0f, var speed: Float = 0f,
                        var size: Float = 0f, var life: Float = 0f, var maxLife: Float = 1f,
                        var phase: Float = 0f, var freq: Float = 1f)
    private class Spark(var angle: Float = 0f, var angVel: Float = 0f, var r: Float = 0f, var speed: Float = 0f,
                        var size: Float = 0f, var life: Float = 0f, var maxLife: Float = 1f)

    private val rnd = Random(7L)
    private val flames = Array(120) { Flame() }
    private val sparks = Array(34) { Spark() }
    private var primed = false
    private var flameColors: List<Int> = emptyList()

    private val addPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = ADD_MODE; isFilterBitmap = true }
    private val blackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = ADD_MODE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val sweepOval = RectF()
    private val dst = RectF()

    private val STAGES = 12
    private val SWEEP_TRAIL_DEG = 118f
    private var key = Int.MIN_VALUE
    private val sprites = arrayOfNulls<Bitmap>(STAGES)
    private var rayBitmap: Bitmap? = null
    private var corona: Shader? = null

    override fun extent(p: ThemeParams): Float = 175f

    private fun spawnFlame(f: Flame, prewarm: Boolean) {
        f.angle = rnd.nextFloat() * TAU
        f.speed = 0.48f + rnd.nextFloat() * 0.72f
        f.maxLife = 1.15f + rnd.nextFloat() * 0.95f
        f.life = if (prewarm) rnd.nextFloat() * f.maxLife else 0f
        f.angVel = (rnd.nextFloat() - 0.5f) * 0.28f
        f.r = DESIGN_CAM_R - 2f + if (prewarm) f.life * f.speed * 60f else 0f
        f.size = 14f + rnd.nextFloat() * 16f
        f.phase = rnd.nextFloat() * TAU
        f.freq = 1.6f + rnd.nextFloat() * 2.2f
    }

    private fun spawnSpark(s: Spark, prewarm: Boolean) {
        s.angle = rnd.nextFloat() * TAU
        s.speed = 0.85f + rnd.nextFloat() * 1.1f
        s.maxLife = 1.0f + rnd.nextFloat()
        s.life = if (prewarm) rnd.nextFloat() * s.maxLife else 0f
        s.angVel = (rnd.nextFloat() - 0.5f) * 0.45f
        s.r = DESIGN_CAM_R + if (prewarm) s.life * s.speed * 60f else 0f
        s.size = 1.2f + rnd.nextFloat() * 2f
    }

    /** Shift the natural fire hue towards the chosen color (keeps white -> white-ish, not red). */
    private fun tint(rgb: Int, hueShift: Float, satScale: Float): Int {
        if (hueShift == 0f && satScale == 1f) return rgb
        val hsv = FloatArray(3)
        Color.colorToHSV(rgb, hsv)
        hsv[0] = ((hsv[0] + hueShift) % 360f + 360f) % 360f
        hsv[1] = (hsv[1] * satScale).coerceIn(0f, 1f)
        return Color.HSVToColor(hsv)
    }

    private fun buildPalette(p: ThemeParams) {
        val k = if (p.custom) (p.color or (0xFF shl 24)) else 0
        if (k == key) return
        key = k
        var shift = 0f
        var sat = 1f
        if (p.custom) {
            val hsv = FloatArray(3)
            Color.colorToHSV(p.color, hsv)
            shift = hsv[0] - 29f
            sat = hsv[1].coerceIn(0.15f, 1f)
        }
        sprites.forEach { it?.recycle() }
        for (i in 0 until STAGES) {
            val prog = (i + 0.5f) / STAGES
            val (r, g, b) = stageRgb(prog)
            val c = tint(Color.rgb(r, g, b), shift, sat)
            val edge = tint(Color.rgb(r, (g - 35).coerceAtLeast(0), 0), shift, sat)
            val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bmp)
            val pt = Paint(Paint.ANTI_ALIAS_FLAG)
            pt.shader = RadialGradient(24f, 24f, 24f, intArrayOf(c, withAlphaF(edge, 0.5f), withAlphaF(edge, 0f)),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            cv.drawCircle(24f, 24f, 24f, pt)
            sprites[i] = bmp
        }
        // Flame tongue: bright at the root, fading outward, soft on the sides.
        val w = 64
        val h = 16
        val px = IntArray(w * h)
        val c0 = tint(Color.rgb(255, 240, 175), shift, sat)
        val c1 = tint(Color.rgb(255, 130, 20), shift, sat)
        val c2 = tint(Color.rgb(220, 35, 5), shift, sat)
        for (x in 0 until w) {
            val f = x / (w - 1f)
            val (col, a) = when {
                f < 0.35f -> mixColor(c0, c1, f / 0.35f) to (0.30f + (0.22f - 0.30f) * f / 0.35f)
                f < 0.72f -> mixColor(c1, c2, (f - 0.35f) / 0.37f) to (0.22f + (0.09f - 0.22f) * (f - 0.35f) / 0.37f)
                else -> c2 to (0.09f * (1f - (f - 0.72f) / 0.28f))
            }
            for (y in 0 until h) {
                val v = (y - (h - 1) / 2f) / (h / 2f)
                val side = (1f - v * v).coerceAtLeast(0f)
                px[y * w + x] = withAlphaF(col, a * side * 1.7f)
            }
        }
        rayBitmap?.recycle()
        rayBitmap = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        corona = RadialGradient(
            0f, 0f, DESIGN_CAM_R + 30f,
            intArrayOf(
                withAlphaF(tint(Color.rgb(255, 250, 210), shift, sat), 0.95f),
                withAlphaF(tint(Color.rgb(255, 250, 210), shift, sat), 0.95f),
                withAlphaF(tint(Color.rgb(255, 175, 45), shift, sat), 0.72f),
                withAlphaF(tint(Color.rgb(255, 70, 10), shift, sat), 0.28f),
                argb(0, 0, 0, 0f)
            ),
            floatArrayOf(0f, 0.5f, 0.625f, 0.8f, 1f), Shader.TileMode.CLAMP
        )
    }

    // Same color story as the artwork: white-yellow core -> bright orange -> deep crimson.
    private fun stageRgb(prog: Float): Triple<Int, Int, Int> = when {
        prog < 0.22f -> Triple(255, (235 - prog * 250).toInt(), (150 - prog * 600).toInt().coerceAtLeast(0))
        prog < 0.6f -> { val k = (prog - 0.22f) / 0.38f; Triple(255, (180 - k * 125).toInt(), (20 - k * 20).toInt()) }
        else -> { val k = (prog - 0.6f) / 0.4f; Triple((255 - k * 90).toInt(), (55 - k * 45).toInt(), 0) }
    }

    private fun stageAlpha(prog: Float): Float = when {
        prog < 0.22f -> 0.52f
        prog < 0.6f -> 0.42f * (1f - (prog - 0.22f) / 0.38f * 0.35f)
        else -> 0.26f * (1f - (prog - 0.6f) / 0.4f)
    }

    override fun render(canvas: Canvas, p: ThemeParams) {
        buildPalette(p)
        flameColors = p.segmentColors
        if (!primed) {
            flames.forEach { spawnFlame(it, true) }
            sparks.forEach { spawnSpark(it, true) }
            primed = true
        }
        drawTongues(canvas, p)
        drawEmbers(canvas, p)
        drawCorona(canvas)
        if (p.sweep) drawSweepFront(canvas, p)
    }

    /** 0..1 brightness boost for artwork sitting inside the sweeping flame front. */
    private fun sweepBoost(angleDeg: Float): Float {
        val head = -90f + (t * 220f) % 360f
        val behind = ((head - angleDeg) % 360f + 360f) % 360f
        if (behind >= SWEEP_TRAIL_DEG) return 0f
        val q = 1f - behind / SWEEP_TRAIL_DEG
        return q * q
    }

    private fun drawSweepFront(canvas: Canvas, p: ThemeParams) {
        val head = -90f + (t * 220f) % 360f
        val slices = 18
        val slice = SWEEP_TRAIL_DEG / slices
        val radius = DESIGN_CAM_R + 14f
        sweepOval.set(-radius, -radius, radius, radius)
        sweepPaint.shader = null
        for (i in 0 until slices) {
            val progress = (i + 1f) / slices
            val start = head - SWEEP_TRAIL_DEG + i * slice
            val sectionColor = p.segmentColors.takeIf { it.isNotEmpty() }?.let { colors ->
                val turn = ((start + 90f) % 360f + 360f) % 360f
                colors[(turn / 360f * colors.size).toInt().coerceIn(0, colors.size - 1)]
            } ?: Color.rgb(255, 150, 40)
            val color = mixColor(sectionColor, Color.WHITE, 0.25f + 0.55f * progress)
            sweepPaint.strokeWidth = 8f + 10f * progress
            sweepPaint.color = withAlphaF(color, progress * progress * 0.62f)
            canvas.drawArc(sweepOval, start, slice * 1.35f, false, sweepPaint)
        }
        sweepPaint.shader = null
    }

    private fun drawTongues(canvas: Canvas, p: ThemeParams) {
        val ray = rayBitmap ?: return
        val rays = 40
        for (i in 0 until rays) {
            val base = i.toFloat() / rays * TAU
            val fl = sin(t * 2.4f + i * 1.7f) * 0.5f + cos(t * 3.5f - i * 2.3f) * 0.35f + sin(t * 1.5f + i * 0.7f) * 0.15f
            val a = base + fl * 0.045f
            val angleDeg = a * 180f / Math.PI.toFloat()
            val boost = if (p.sweep) sweepBoost(angleDeg) else 0f
            val reach = DESIGN_CAM_R + 38f + (fl + 1f) * 30f + boost * 26f
            val width = 10f + fl * 2.5f
            canvas.save()
            canvas.rotate(angleDeg)
            dst.set(DESIGN_CAM_R - 2f, -width * 0.6f, reach, width * 0.6f)
            val color = flameColors.getOrNull(i % flameColors.size.coerceAtLeast(1))
            addPaint.colorFilter = color?.let { PorterDuffColorFilter(it, PorterDuff.Mode.MULTIPLY) }
            addPaint.alpha = 255
            canvas.drawBitmap(ray, null, dst, addPaint)
            if (boost > 0.02f) {
                addPaint.alpha = (255f * boost * 0.85f).toInt().coerceIn(0, 255)
                canvas.drawBitmap(ray, null, dst, addPaint)
            }
            addPaint.alpha = 255
            addPaint.colorFilter = null
            canvas.restore()
        }
    }

    private fun drawEmbers(canvas: Canvas, p: ThemeParams) {
        for (f in flames) {
            f.life += dt
            if (f.life >= f.maxLife) { spawnFlame(f, false); continue }
            val prog = f.life / f.maxLife
            f.r += f.speed * (dt * 60f) * (1f + prog * 0.25f)
            f.angle += f.angVel * dt + sin(t * f.freq + f.phase) * 0.005f
            val radius = f.size * (1f - prog * 0.58f)
            if (radius <= 0.5f) continue
            val sprite = sprites[(prog * STAGES).toInt().coerceIn(0, STAGES - 1)] ?: continue
            val x = cos(f.angle) * f.r
            val y = sin(f.angle) * f.r
            val boost = if (p.sweep) sweepBoost(f.angle * 180f / Math.PI.toFloat()) else 0f
            addPaint.alpha = (stageAlpha(prog) * 255f * 1.9f * (1f + boost * 0.9f)).toInt().coerceIn(0, 255)
            dst.set(x - radius, y - radius, x + radius, y + radius)
            val color = flameColors.getOrNull((f.angle / TAU * flameColors.size).toInt().mod(flameColors.size.coerceAtLeast(1)))
            addPaint.colorFilter = color?.let { PorterDuffColorFilter(it, PorterDuff.Mode.MULTIPLY) }
            canvas.drawBitmap(sprite, null, dst, addPaint)
            addPaint.colorFilter = null
        }
        addPaint.alpha = 255
        for (s in sparks) {
            s.life += dt
            if (s.life >= s.maxLife) { spawnSpark(s, false); continue }
            val prog = s.life / s.maxLife
            s.r += s.speed * (dt * 60f)
            s.angle += s.angVel * dt
            val x = cos(s.angle) * s.r
            val y = sin(s.angle) * s.r
            addPaint.style = Paint.Style.FILL
            val color = flameColors.getOrNull((s.angle / TAU * flameColors.size).toInt().mod(flameColors.size.coerceAtLeast(1)))
            val sparkBoost = if (p.sweep) sweepBoost(s.angle * 180f / Math.PI.toFloat()) else 0f
            addPaint.color = color?.let { withAlphaF(it, ((1f - prog) * 0.85f * (1f + sparkBoost)).coerceAtMost(1f)) }
                ?: argb(255, (220 - prog * 140).toInt(), 60, ((1f - prog) * 0.85f * (1f + sparkBoost)).coerceAtMost(1f))
            canvas.drawCircle(x, y, s.size * (1f - prog * 0.4f), addPaint)
        }
        addPaint.color = Color.WHITE
        addPaint.alpha = 255
    }

    private fun drawCorona(canvas: Canvas) {
        val pulse = 1f + sin(t * 2.8f) * 2.2f / (DESIGN_CAM_R + 30f)
        canvas.save()
        canvas.scale(pulse, pulse)
        addPaint.shader = corona
        canvas.drawCircle(0f, 0f, DESIGN_CAM_R + 30f, addPaint)
        addPaint.shader = null
        canvas.restore()
        // Solid black centre, as in the artwork: the camera sits inside the fire ring.
        canvas.drawCircle(0f, 0f, DESIGN_CAM_R, blackPaint)
    }
}
