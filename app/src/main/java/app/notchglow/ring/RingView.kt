package app.notchglow.ring

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SweepGradient
import android.view.View
import android.view.WindowInsets
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import kotlin.math.max
import kotlin.math.min
import kotlin.math.exp
import kotlin.math.floor

class RingView(context: Context) : View(context) {
    var ringColor: Int = Color.CYAN
    var motionStyle: RingStyle = RingStyle.SOLID
    var visualStyle: RingStyle = RingStyle.NEON
    var thicknessPx: Float = 8f
    var gapPx: Float = 8f
    var segmentCount: Int = 1
    var segmentColors: List<Int> = emptyList()
    var blendSegments: Boolean = false
    var nestedColors: List<Int> = emptyList()
    var showIcon: Boolean = true
    var previewMode: Boolean = false
    var appIcon: Bitmap? = null
    var manualCenterX: Float? = null
    var manualCenterY: Float? = null
    var manualRadiusPx: Float? = null

    private var cx = 0f
    private var cy = 0f
    private var r = 0f
    private var t = 0f
    private var animator: ValueAnimator? = null
    private var blinkAnimator: ValueAnimator? = null
    private var blinkAlpha = 1f
    private var persistentMode = false
    private val oval = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val iconPath = Path()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        rootWindowInsets?.let { locateCutout(it) }
        requestApplyInsets()
    }
    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        locateCutout(insets)
        invalidate()
        return super.onApplyWindowInsets(insets)
    }

    private fun locateCutout(insets: WindowInsets) {
        val mx = manualCenterX
        val my = manualCenterY
        if (mx != null && my != null) {
            cx = mx
            cy = my
            r = manualRadiusPx ?: (10 * resources.displayMetrics.density)
            return
        }
        val dm = resources.displayMetrics
        val rect = insets.displayCutout?.boundingRects?.filter { it.top <= dm.heightPixels / 4 }?.minByOrNull { it.top }
        if (rect != null) {
            cx = rect.exactCenterX()
            cy = rect.exactCenterY()
            r = max(rect.width(), rect.height()) / 2f
        } else {
            cx = dm.widthPixels / 2f
            cy = 24 * dm.density
            r = 10 * dm.density
        }
    }

    fun start(durationMs: Long) {
        animator?.cancel()
        previewMode = false
        persistentMode = false
        t = 0f
        invalidate()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedFraction; invalidate() }
            start()
        }
    }

    fun setPreview() {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1_800L
            repeatMode = ValueAnimator.RESTART
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                t = it.animatedValue as Float
                invalidate()
            }
            start()
        }
        blinkAnimator?.cancel()
        blinkAnimator = null
        blinkAlpha = 1f
        previewMode = true
        persistentMode = false
        t = 0f
        invalidate()
    }

    fun startPersistentMotion(cycleMs: Long) {
        animator?.cancel()
        animator = null
        previewMode = false
        persistentMode = true
        t = 0.5f
        when (motionStyle) {
            RingStyle.PULSE -> {
                animator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 1_200L
                    repeatMode = ValueAnimator.RESTART
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener { t = it.animatedValue as Float; invalidate() }
                    start()
                }
            }
            RingStyle.SWEEP -> {
                animator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 1_800L
                    repeatMode = ValueAnimator.RESTART
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener { t = it.animatedValue as Float; invalidate() }
                    start()
                }
            }
            else -> Unit
        }
        blinkAnimator?.cancel()
        blinkAlpha = 1f
        if (cycleMs > 0L) {
            blinkAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
                duration = (cycleMs / 2L).coerceAtLeast(250L)
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    blinkAlpha = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
        invalidate()
    }

    fun stop() {
        animator?.cancel()
        animator = null
        blinkAnimator?.cancel()
        blinkAnimator = null
        blinkAlpha = 1f
        persistentMode = false
    }

    /**
     * Force a final zero-opacity frame before the black OLED surface is left
     * on screen. This clears both the ring strokes and their Paint shadow glow.
     */
    fun finishAnimation() {
        animator?.cancel()
        animator = null
        previewMode = false
        t = 1f
        invalidate()
    }

    private fun envelope(progress: Float): Float = if (previewMode || persistentMode) 1f else
        min(1f, min(progress / 0.1f, (1f - progress) / 0.2f)).coerceIn(0f, 1f)

    // One strong beat, a softer secondary beat, then a short rest.
    private fun heartbeat(progress: Float): Float {
        val phase = progress - floor(progress.toDouble()).toFloat()
        fun peak(center: Float, width: Float, strength: Float): Float {
            val distance = (phase - center) / width
            return strength * exp(-(distance * distance).toDouble()).toFloat()
        }
        return (0.16f + peak(0.16f, 0.075f, 0.84f) + peak(0.34f, 0.055f, 0.38f)).coerceIn(0.16f, 1f)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (r <= 0f) return
        val env = envelope(t) * blinkAlpha
        val pulse = heartbeat(t)
        val count = nestedColors.size.coerceIn(1, 4)
        for (ringIndex in 0 until count) {
            val radius = r + gapPx + thicknessPx / 2f + ringIndex * (thicknessPx + gapPx * 0.85f)
            oval.set(cx - radius, cy - radius, cx + radius, cy + radius)
            var alpha = if (previewMode) 1f else env
            if (motionStyle == RingStyle.PULSE) alpha *= pulse
            if (!previewMode && visualStyle == RingStyle.SOFT) alpha *= 0.72f
            val baseColor = if (nestedColors.isNotEmpty()) nestedColors[ringIndex] else ringColor
            drawLayer(canvas, radius, baseColor, alpha, ringIndex)
        }
        if (showIcon) drawAppIcon(canvas)
    }

    private fun drawLayer(canvas: Canvas, radius: Float, color: Int, alpha: Float, ringIndex: Int) {
        val segments = segmentCount.coerceIn(1, 8)
        if (blendSegments && segments > 1 && segmentColors.size > 1) {
            drawBlendedLayer(canvas, radius, color, alpha, ringIndex)
            if (motionStyle == RingStyle.SWEEP) drawSweepTrail(canvas, radius, color, alpha)
            return
        }
        val gapAngle = if (segments > 1) 5f else 0f
        if (segments > 1) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = thicknessPx * 1.25f
            paint.color = ColorUtils.setAlphaComponent(color, (alpha * 105).toInt().coerceIn(0, 255))
            paint.setShadowLayer(thicknessPx * 2f, 0f, 0f, ColorUtils.setAlphaComponent(color, (alpha * 105).toInt().coerceIn(0, 255)))
            canvas.drawCircle(cx, cy, radius, paint)
            paint.clearShadowLayer()
        }
        val segmentSweep = (360f / segments) - gapAngle
        for (i in 0 until segments) {
            val start = -90f + i * 360f / segments + gapAngle / 2f
            val sweep = when (motionStyle) {
                else -> segmentSweep
                else -> segmentSweep
            }
            val segmentColor = if (segmentColors.isNotEmpty()) {
                val chosen = segmentColors[i % segmentColors.size]
                if (nestedColors.size > 1) ColorUtils.blendARGB(chosen, color, 0.35f) else chosen
            } else color
            when (visualStyle) {
                RingStyle.NEON -> {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = thicknessPx * 1.18f
                    paint.color = ColorUtils.setAlphaComponent(Color.BLACK, (alpha * 85).toInt().coerceIn(0,255))
                    paint.clearShadowLayer()
                    canvas.drawArc(oval, start, sweep, false, paint)
                    paint.strokeWidth = thicknessPx * 0.82f
                    paint.color = ColorUtils.setAlphaComponent(segmentColor, (alpha * 220).toInt().coerceIn(0,255))
                    paint.setShadowLayer(thicknessPx * 2.8f, 0f, 0f, ColorUtils.setAlphaComponent(segmentColor, (alpha * 220).toInt().coerceIn(0, 255)))
                    canvas.drawArc(oval, start, sweep, false, paint)
                    if (i == 0) {
                        paint.strokeWidth = max(1f, thicknessPx * 0.22f)
                        paint.color = ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 150).toInt().coerceIn(0,255))
                        paint.clearShadowLayer()
                        canvas.drawArc(oval, 0f, 360f, false, paint)
                    }
                }
                RingStyle.LED -> {
                    paint.strokeWidth = thicknessPx
                    paint.color = ColorUtils.setAlphaComponent(segmentColor, (alpha * 255).toInt().coerceIn(0,255))
                    paint.setShadowLayer(thicknessPx * 4f, 0f, 0f, ColorUtils.setAlphaComponent(segmentColor, (alpha * 255).toInt().coerceIn(0, 255)))
                    canvas.drawArc(oval, start, sweep, false, paint)
                    paint.clearShadowLayer()
                }
                RingStyle.SOFT -> {
                    paint.strokeWidth = thicknessPx * 1.25f
                    paint.color = ColorUtils.setAlphaComponent(segmentColor, (alpha * 170).toInt().coerceIn(0,255))
                    paint.setShadowLayer(thicknessPx * 3.5f, 0f, 0f, ColorUtils.setAlphaComponent(segmentColor, (alpha * 170).toInt().coerceIn(0, 255)))
                    canvas.drawArc(oval, start, sweep, false, paint)
                    paint.clearShadowLayer()
                }
                else -> {
                    paint.strokeWidth = thicknessPx
                    paint.color = ColorUtils.setAlphaComponent(segmentColor, (alpha * 255).toInt().coerceIn(0,255))
                    paint.setShadowLayer(thicknessPx * 2f, 0f, 0f, ColorUtils.setAlphaComponent(segmentColor, (alpha * 255).toInt().coerceIn(0, 255)))
                    canvas.drawArc(oval, start, sweep, false, paint)
                    paint.clearShadowLayer()
                }
            }
        }
        if (motionStyle == RingStyle.SWEEP) drawSweepTrail(canvas, radius, color, alpha)
    }

    private fun drawSweepTrail(canvas: Canvas, radius: Float, color: Int, alpha: Float) {
        val trailLength = 92f
        val headAngle = -90f + t * 360f
        val slices = 14
        val sliceSweep = trailLength / slices
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = thicknessPx * 1.28f
        for (index in 0 until slices) {
            val progress = (index + 1f) / slices
            val trailAlpha = alpha * (0.035f + 0.965f * progress * progress)
            val trailColor = ColorUtils.blendARGB(color, Color.WHITE, 0.18f + 0.72f * progress)
            paint.color = ColorUtils.setAlphaComponent(trailColor, (trailAlpha * 255f).toInt().coerceIn(0, 255))
            paint.setShadowLayer(thicknessPx * (1.5f + progress * 2.5f), 0f, 0f,
                ColorUtils.setAlphaComponent(trailColor, (trailAlpha * 230f).toInt().coerceIn(0, 255)))
            canvas.drawArc(oval, headAngle - trailLength + index * sliceSweep, sliceSweep * 1.3f, false, paint)
            paint.clearShadowLayer()
        }
    }

    private fun drawBlendedLayer(canvas: Canvas, radius: Float, baseColor: Int, alpha: Float, ringIndex: Int) {
        val blended = if (nestedColors.size > 1) segmentColors.map { ColorUtils.blendARGB(it, baseColor, 0.35f) } else segmentColors
        val colors = (blended.map { it or (0xFF shl 24) } + blended.first()).toIntArray()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = when (visualStyle) {
            RingStyle.NEON -> thicknessPx * 0.82f
            RingStyle.NEON -> thicknessPx * 0.82f
            else -> thicknessPx
        }
        paint.shader = SweepGradient(cx, cy, colors, null)
        paint.color = Color.WHITE
        paint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        val glowColor = blended.first()
        val blur = when (visualStyle) {
            RingStyle.LED -> thicknessPx * 4f
            RingStyle.SOFT -> thicknessPx * 5f
            RingStyle.NEON -> thicknessPx * 2.8f
            else -> thicknessPx * 2f
        }
        paint.setShadowLayer(blur, 0f, 0f, ColorUtils.setAlphaComponent(glowColor, (alpha * 210).toInt().coerceIn(0,255)))
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(oval, -90f, 360f, false, paint)
        paint.shader = null
        paint.clearShadowLayer()
        if (visualStyle == RingStyle.NEON) {
            paint.strokeWidth = max(1f, thicknessPx * 0.22f)
            paint.color = ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 155).toInt().coerceIn(0,255))
            canvas.drawArc(oval, 0f, 360f, false, paint)
        }
    }

    private fun drawAppIcon(canvas: Canvas) {
        val bitmap = appIcon ?: return
        // Keep the badge below the physical camera aperture; drawing in the cutout
        // itself would be invisible on displays where the camera hole has no pixels.
        val size = (thicknessPx * 4f).coerceIn(18f * resources.displayMetrics.density, 30f * resources.displayMetrics.density)
        val iconCx = cx
        val iconCy = cy + r + gapPx + thicknessPx + size * 1.45f
        val dst = RectF(iconCx - size / 2f, iconCy - size / 2f, iconCx + size / 2f, iconCy + size / 2f)
        paint.style = Paint.Style.FILL
        paint.clearShadowLayer()
        paint.color = ColorUtils.setAlphaComponent(Color.BLACK, (envelope(t) * 185).toInt().coerceIn(0, 255))
        canvas.drawRoundRect(dst, size * 0.28f, size * 0.28f, paint)
        iconPath.reset()
        iconPath.addRoundRect(dst, size * 0.24f, size * 0.24f, Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(iconPath)
        canvas.drawBitmap(bitmap, null, dst, iconPaint)
        canvas.restoreToCount(save)
        paint.style = Paint.Style.STROKE
    }
}
