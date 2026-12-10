package app.notchglow.ring

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RadialGradient
import android.graphics.Shader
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
    var pixelArtEnabled: Boolean = false
    var showRingEffect: Boolean = true
    var pixelArtRows: Int = 20
    var pixelArtColumns: Int = 9
    var pixelArtColors: List<Int> = emptyList()
    var pixelArtCompact: Boolean = false
    var pixelArtBlinkAlpha: Float = 1f

    private var cx = 0f
    private var cy = 0f
    private var r = 0f
    private var t = 0f
    private var animator: ValueAnimator? = null
    private var blinkAnimator: ValueAnimator? = null
    private var blinkAlpha = 1f
    private var pixelArtBlinkAnimator: ValueAnimator? = null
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

    fun startPixelArtBlink(cycleMs: Long) {
        pixelArtBlinkAnimator?.cancel()
        pixelArtBlinkAnimator = null
        pixelArtBlinkAlpha = 1f
        if (cycleMs > 0L) {
            pixelArtBlinkAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
                duration = (cycleMs / 2L).coerceAtLeast(250L)
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    pixelArtBlinkAlpha = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
        invalidate()
    }

    fun stopPixelArtBlink() {
        pixelArtBlinkAnimator?.cancel()
        pixelArtBlinkAnimator = null
        pixelArtBlinkAlpha = 1f
        invalidate()
    }

    fun stop() {
        animator?.cancel()
        animator = null
        blinkAnimator?.cancel()
        blinkAnimator = null
        pixelArtBlinkAnimator?.cancel()
        pixelArtBlinkAnimator = null
        blinkAlpha = 1f
        pixelArtBlinkAlpha = 1f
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
        if (r <= 0f && !pixelArtEnabled) return
        val env = envelope(t) * blinkAlpha
        val pulse = heartbeat(t)
        if (pixelArtEnabled) drawPixelArt(canvas, pixelArtBlinkAlpha)
        if (!showRingEffect) return
        if (visualStyle == RingStyle.ELECTRIC) {
            drawElectric(canvas, env * if (motionStyle == RingStyle.PULSE) pulse else 1f)
        } else if (visualStyle == RingStyle.CRYSTAL) {
            drawCrystal(canvas, env * if (motionStyle == RingStyle.PULSE) pulse else 1f)
        } else {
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
        }
        if (showIcon) drawAppIcon(canvas)
    }

    private fun drawPixelArt(canvas: Canvas, alpha: Float) {
        val rows = pixelArtRows.coerceIn(3, 60)
        val columns = pixelArtColumns.coerceIn(3, 60)
        if (pixelArtColors.isEmpty()) return
        val dm = resources.displayMetrics
        val sizeFactor = if (pixelArtCompact) 0.36f else 0.68f
        val widthFactor = if (pixelArtCompact) 0.50f else 0.90f
        val preferredTop = if (pixelArtCompact) 0f else max(height * 0.17f, cy + r + 18f * dm.density)
        val availableHeight = (height - preferredTop - 16f * dm.density).coerceAtLeast(1f)
        // Fit either portrait or landscape artwork without changing its selected aspect ratio.
        val gridHeight = min(availableHeight * sizeFactor, width * widthFactor * rows / columns)
        val gridWidth = gridHeight * columns / rows
        val left = (width - gridWidth) / 2f
        val top = if (pixelArtCompact) (height - gridHeight) / 2f else preferredTop
        val cellWidth = gridWidth / columns
        val cellHeight = gridHeight / rows
        val gap = max(1.4f * dm.density, min(cellWidth, cellHeight) * 0.075f)
        val radius = min(cellWidth, cellHeight) * 0.16f
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val index = row * columns + column
                val color = pixelArtColors.getOrElse(index) { 0 }
                val x = left + column * cellWidth
                val y = top + row * cellHeight
                val cell = RectF(x + gap, y + gap, x + cellWidth - gap, y + cellHeight - gap)
                cellPaint.shader = null
                cellPaint.style = Paint.Style.FILL
                cellPaint.clearShadowLayer()
                if (color != 0) {
                    val glow = RectF(cell).apply { inset(-gap * 0.55f, -gap * 0.55f) }
                    cellPaint.color = ColorUtils.setAlphaComponent(color, (alpha * 38f).toInt().coerceIn(0, 255))
                    cellPaint.setShadowLayer(min(cellWidth, cellHeight) * 0.72f, 0f, 0f,
                        ColorUtils.setAlphaComponent(color, (alpha * 125f).toInt().coerceIn(0, 255)))
                    canvas.drawRoundRect(glow, radius * 1.25f, radius * 1.25f, cellPaint)
                    cellPaint.clearShadowLayer()
                    val centerX = cell.centerX()
                    val centerY = cell.centerY()
                    val core = ColorUtils.blendARGB(color, Color.WHITE, 0.36f)
                    cellPaint.shader = RadialGradient(
                        centerX, centerY, max(cell.width(), cell.height()) * 0.76f,
                        intArrayOf(
                            ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 185f).toInt().coerceIn(0, 255)),
                            ColorUtils.setAlphaComponent(core, (alpha * 205f).toInt().coerceIn(0, 255)),
                            ColorUtils.setAlphaComponent(color, (alpha * 185f).toInt().coerceIn(0, 255)),
                            ColorUtils.setAlphaComponent(color, (alpha * 125f).toInt().coerceIn(0, 255))
                        ),
                        floatArrayOf(0f, 0.25f, 0.62f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRoundRect(cell, radius, radius, cellPaint)
                    cellPaint.shader = null
                }
                // A dark bezel and a thin upper highlight make each LED a separate physical pixel.
                cellPaint.style = Paint.Style.STROKE
                cellPaint.strokeWidth = max(0.7f * dm.density, gap * 0.42f)
                cellPaint.color = ColorUtils.setAlphaComponent(Color.BLACK, (alpha * 230f).toInt().coerceIn(0, 255))
                canvas.drawRoundRect(cell, radius, radius, cellPaint)
                if (color != 0) {
                    cellPaint.strokeWidth = max(0.45f * dm.density, gap * 0.22f)
                    cellPaint.color = ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 72f).toInt().coerceIn(0, 255))
                    val inset = RectF(cell).apply { inset(gap * 0.8f, gap * 0.8f) }
                    canvas.drawRoundRect(inset, radius * 0.7f, radius * 0.7f, cellPaint)
                }
            }
        }
        cellPaint.shader = null
        cellPaint.clearShadowLayer()
    }

    private fun drawLayer(canvas: Canvas, radius: Float, color: Int, alpha: Float, ringIndex: Int) {
        if (motionStyle == RingStyle.SWEEP) {
            val sweepColor = segmentColors.firstOrNull() ?: color
            drawSweepTrail(canvas, radius, sweepColor, alpha)
            return
        }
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
            val sweep = segmentSweep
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
                RingStyle.TUNGSTEN -> drawTungstenArc(canvas, radius, start, sweep, segmentColor, alpha)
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

    private fun drawTungstenArc(canvas: Canvas, radius: Float, start: Float, sweep: Float, color: Int, alpha: Float) {
        val warm = ColorUtils.blendARGB(color, Color.rgb(255, 139, 43), 0.30f)
        val hot = ColorUtils.blendARGB(warm, Color.WHITE, 0.58f)
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND

        // Broad amber bloom, a compact orange filament glow, then the hair-thin hot wire.
        paint.strokeWidth = max(2f, thicknessPx * 1.65f)
        paint.color = ColorUtils.setAlphaComponent(warm, (alpha * 48f).toInt().coerceIn(0, 255))
        paint.setShadowLayer(thicknessPx * 5.5f, 0f, 0f,
            ColorUtils.setAlphaComponent(Color.rgb(255, 112, 24), (alpha * 125f).toInt().coerceIn(0, 255)))
        canvas.drawArc(oval, start, sweep, false, paint)
        paint.clearShadowLayer()

        paint.strokeWidth = max(1.5f, thicknessPx * 0.62f)
        paint.color = ColorUtils.setAlphaComponent(warm, (alpha * 205f).toInt().coerceIn(0, 255))
        paint.setShadowLayer(thicknessPx * 2.4f, 0f, 0f,
            ColorUtils.setAlphaComponent(warm, (alpha * 235f).toInt().coerceIn(0, 255)))
        canvas.drawArc(oval, start, sweep, false, paint)
        paint.clearShadowLayer()

        paint.strokeWidth = max(0.8f, thicknessPx * 0.16f)
        paint.color = ColorUtils.setAlphaComponent(hot, (alpha * 255f).toInt().coerceIn(0, 255))
        paint.setShadowLayer(thicknessPx * 1.1f, 0f, 0f,
            ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 180f).toInt().coerceIn(0, 255)))
        canvas.drawArc(oval, start, sweep, false, paint)
        paint.clearShadowLayer()
    }

    private fun drawElectric(canvas: Canvas, alpha: Float) {
        val shardCount = 11
        val lengths = floatArrayOf(20f, 34f, 26f, 43f, 23f, 38f, 29f, 47f, 25f, 36f, 21f)
        val widths = floatArrayOf(3.2f, 4.5f, 2.8f, 5.1f, 3.5f, 4.2f, 2.6f, 4.8f, 3.1f, 4.4f, 2.9f)
        val base = (if (segmentColors.isNotEmpty()) segmentColors else listOf(ringColor))
        for (index in 0 until shardCount) {
            val angle = index * (360f / shardCount) + floatArrayOf(-11f, 7f, -4f, 13f, -8f, 3f, -14f, 9f, -2f, 12f, -6f)[index]
            val length = lengths[index] * resources.displayMetrics.density
            val width = widths[index] * resources.displayMetrics.density
            val start = r * 0.52f
            val color = base[index % base.size]
            val warmEdge = ColorUtils.blendARGB(color, Color.WHITE, 0.52f)
            canvas.save()
            canvas.rotate(angle, cx, cy)

            val shard = Path().apply {
                moveTo(cx + start, cy)
                lineTo(cx + start + length * 0.28f, cy - width * 0.52f)
                lineTo(cx + start + length * 0.66f, cy - width * 0.22f)
                lineTo(cx + start + length, cy - width * 0.035f)
                lineTo(cx + start + length * 0.76f, cy + width * 0.28f)
                lineTo(cx + start + length * 0.34f, cy + width * 0.46f)
                close()
            }
            paint.style = Paint.Style.FILL
            paint.color = ColorUtils.setAlphaComponent(color, (alpha * 105f).toInt().coerceIn(0, 255))
            paint.setShadowLayer(width * 2.4f, 0f, 0f,
                ColorUtils.setAlphaComponent(color, (alpha * 220f).toInt().coerceIn(0, 255)))
            canvas.drawPath(shard, paint)
            paint.clearShadowLayer()
            paint.color = ColorUtils.setAlphaComponent(warmEdge, (alpha * 225f).toInt().coerceIn(0, 255))
            canvas.drawPath(shard, paint)

            // Uneven side branches make the growth look crystalline rather than radial rays.
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.SQUARE
            paint.strokeWidth = max(0.8f, width * 0.28f)
            paint.color = ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 210f).toInt().coerceIn(0, 255))
            val branch = Path().apply {
                moveTo(cx + start + length * 0.38f, cy)
                lineTo(cx + start + length * 0.52f, cy - width * 1.35f)
                lineTo(cx + start + length * 0.77f, cy - width * 1.62f)
                moveTo(cx + start + length * 0.62f, cy + width * 0.12f)
                lineTo(cx + start + length * 0.75f, cy + width * 0.9f)
                lineTo(cx + start + length * 0.91f, cy + width * 1.12f)
            }
            canvas.drawPath(branch, paint)
            paint.strokeWidth = max(0.6f, width * 0.13f)
            paint.color = ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 150f).toInt().coerceIn(0, 255))
            canvas.drawLine(cx + start + length * 0.14f, cy - width * 0.12f,
                cx + start + length * 0.78f, cy + width * 0.12f, paint)
            canvas.restore()
        }
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        if (motionStyle == RingStyle.SWEEP) {
            val sweepRadius = r + gapPx + 28f * resources.displayMetrics.density
            drawSweepTrail(canvas, sweepRadius, ringColor, alpha)
        }
    }

    private fun drawCrystal(canvas: Canvas, alpha: Float) {
        // A dense crown of broad, adjoining crystal prisms radiating from the camera.
        val shardCount = 24
        val density = resources.displayMetrics.density
        val inner = r + 1.5f * density
        val heights = floatArrayOf(34f, 48f, 39f, 57f, 43f, 32f, 52f, 41f, 61f, 36f, 49f, 40f,
            55f, 33f, 46f, 59f, 38f, 51f, 35f, 63f, 42f, 54f, 37f, 47f)
        val colors = if (segmentColors.isNotEmpty()) segmentColors else listOf(ringColor)
        for (i in 0 until shardCount) {
            val centerAngle = -90f + i * (360f / shardCount)
            val halfAngle = 180f / shardCount
            val height = heights[i] * density
            val sideHeight = heights[(i + 1) % shardCount] * density
            val left = Math.toRadians((centerAngle - halfAngle).toDouble())
            val right = Math.toRadians((centerAngle + halfAngle).toDouble())
            val mid = Math.toRadians(centerAngle.toDouble())
            val leftX = cx + kotlin.math.cos(left).toFloat() * inner
            val leftY = cy + kotlin.math.sin(left).toFloat() * inner
            val rightX = cx + kotlin.math.cos(right).toFloat() * inner
            val rightY = cy + kotlin.math.sin(right).toFloat() * inner
            val tipX = cx + kotlin.math.cos(mid).toFloat() * (inner + height)
            val tipY = cy + kotlin.math.sin(mid).toFloat() * (inner + height)
            val leftOuterX = cx + kotlin.math.cos(left).toFloat() * (inner + height * 0.82f)
            val leftOuterY = cy + kotlin.math.sin(left).toFloat() * (inner + height * 0.82f)
            val rightOuterX = cx + kotlin.math.cos(right).toFloat() * (inner + sideHeight * 0.82f)
            val rightOuterY = cy + kotlin.math.sin(right).toFloat() * (inner + sideHeight * 0.82f)
            val path = Path().apply {
                moveTo(leftX, leftY)
                lineTo(leftOuterX, leftOuterY)
                if (i % 3 == 1) {
                    lineTo(tipX, tipY)
                } else {
                    // Alternating clipped/flat tops and sharp facets.
                    lineTo(tipX - kotlin.math.cos(mid).toFloat() * 3f * density,
                        tipY - kotlin.math.sin(mid).toFloat() * 3f * density)
                    lineTo(tipX + kotlin.math.cos(mid).toFloat() * 3f * density,
                        tipY + kotlin.math.sin(mid).toFloat() * 3f * density)
                }
                lineTo(rightOuterX, rightOuterY)
                lineTo(rightX, rightY)
                close()
            }
            val color = colors[i % colors.size]
            val facet = ColorUtils.blendARGB(color, Color.WHITE, if (i % 3 == 1) 0.38f else 0.20f)
            paint.style = Paint.Style.FILL
            paint.color = ColorUtils.setAlphaComponent(color, (alpha * 165f).toInt().coerceIn(0, 255))
            paint.setShadowLayer(5f * density, 0f, 0f,
                ColorUtils.setAlphaComponent(color, (alpha * 145f).toInt().coerceIn(0, 255)))
            canvas.drawPath(path, paint)
            paint.clearShadowLayer()
            paint.color = ColorUtils.setAlphaComponent(facet, (alpha * 205f).toInt().coerceIn(0, 255))
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = max(0.7f * density, thicknessPx * 0.12f)
            canvas.drawPath(path, paint)
            // A central facet line gives each broad prism a glass-like cut surface.
            paint.color = ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 95f).toInt().coerceIn(0, 255))
            paint.strokeWidth = max(0.5f * density, thicknessPx * 0.08f)
            canvas.drawLine(cx + kotlin.math.cos(mid).toFloat() * inner,
                cy + kotlin.math.sin(mid).toFloat() * inner,
                tipX, tipY, paint)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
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
        if (visualStyle == RingStyle.TUNGSTEN) {
            drawTungstenArc(canvas, radius, -90f, 360f, blended.firstOrNull() ?: baseColor, alpha)
            return
        }
        val colors = (blended.map { it or (0xFF shl 24) } + blended.first()).toIntArray()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (visualStyle == RingStyle.NEON) thicknessPx * 0.82f else thicknessPx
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
