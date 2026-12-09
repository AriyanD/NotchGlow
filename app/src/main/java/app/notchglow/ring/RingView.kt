package app.notchglow.ring

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.WindowInsets
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Draws an animated ring around the display cutout (punch-hole / notch).
 *
 * Cutout position comes from [WindowInsets.getDisplayCutout]; if the user enabled manual
 * calibration, [manualCenterX]/[manualCenterY]/[manualRadiusPx] are used instead.
 */
class RingView(context: Context) : View(context) {

    var ringColor: Int = Color.CYAN
    var ringStyle: RingStyle = RingStyle.PULSE
    var thicknessPx: Float = 8f
    var gapPx: Float = 8f

    var manualCenterX: Float? = null
    var manualCenterY: Float? = null
    var manualRadiusPx: Float? = null

    private var cx = 0f
    private var cy = 0f
    private var r = 0f
    private var t = 0f // animation progress 0..1
    private var animator: ValueAnimator? = null

    private val oval = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        locateCutout(insets)
        return super.onApplyWindowInsets(insets)
    }

    private fun locateCutout(insets: WindowInsets) {
        val mx = manualCenterX
        val my = manualCenterY
        if (mx != null && my != null) {
            cx = mx; cy = my; r = manualRadiusPx ?: (10 * resources.displayMetrics.density)
            return
        }
        val dm = resources.displayMetrics
        val rect = insets.displayCutout?.boundingRects
            ?.filter { it.top <= dm.heightPixels / 4 }   // top cutouts only (portrait)
            ?.minByOrNull { it.top }
        if (rect != null) {
            cx = rect.exactCenterX()
            cy = rect.exactCenterY()
            r = max(rect.width(), rect.height()) / 2f
        } else {
            // Fallback guess: centered punch-hole near the top.
            cx = dm.widthPixels / 2f
            cy = 24 * dm.density
            r = 10 * dm.density
        }
    }

    fun start(durationMs: Long) {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedFraction; invalidate() }
            start()
        }
    }

    fun stop() {
        animator?.cancel()
        animator = null
    }

    /** Fade in over the first 10%, fade out over the last 20%. */
    private fun envelope(t: Float): Float = min(1f, min(t / 0.1f, (1f - t) / 0.2f)).coerceIn(0f, 1f)

    override fun onDraw(canvas: Canvas) {
        val radius = r + gapPx + thicknessPx / 2f
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)
        paint.strokeWidth = thicknessPx

        val env = envelope(t)
        when (ringStyle) {
            RingStyle.SOLID -> {
                applyColor(env)
                canvas.drawCircle(cx, cy, radius, paint)
            }
            RingStyle.PULSE -> {
                val breath = 0.5f + 0.5f * sin(2.0 * PI * 3 * t - PI / 2).toFloat()
                applyColor(env * (0.25f + 0.75f * breath))
                canvas.drawCircle(cx, cy, radius, paint)
            }
            RingStyle.SWEEP -> {
                applyColor(env)
                val sweep = min(1f, t / 0.3f) * 360f
                canvas.drawArc(oval, -90f, sweep, false, paint)
            }
        }
    }

    private fun applyColor(alphaFraction: Float) {
        val a = (255 * alphaFraction).toInt().coerceIn(0, 255)
        val c = ColorUtils.setAlphaComponent(ringColor, a)
        paint.color = c
        paint.setShadowLayer(thicknessPx * 2f, 0f, 0f, c) // soft glow
    }
}
