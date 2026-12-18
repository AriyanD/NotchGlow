package app.notchglow.ring

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.view.WindowInsets
import androidx.core.graphics.ColorUtils
import app.notchglow.util.LedGlow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Visual styles whose artwork stays inside the ring bounds, so a partial invalidate is safe. */
private val SIMPLE_RING_STYLES = setOf(RingStyle.LED, RingStyle.NEON, RingStyle.SOFT, RingStyle.TUNGSTEN)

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
    /** True when [ringColor] was explicitly chosen by the user (themes otherwise stay natural). */
    var customColor: Boolean = false
    var previewMode: Boolean = false
    /**
     * Freezes the *settings preview* animation. The preview is a full-screen overlay drawn on the
     * app's main thread, the same thread Compose scrolls on, so the settings screen pauses it
     * while the list is being scrolled. Ignored for real notification rings.
     */
    var animationPaused: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!previewMode) return
            val now = SystemClock.uptimeMillis()
            if (value) {
                if (animationRunning && animationPausedAtMs == 0L) {
                    animationPausedAtMs = now
                    Choreographer.getInstance().removeFrameCallback(animationFrame)
                }
            } else {
                if (animationPausedAtMs != 0L) {
                    animationPausedTotalMs += now - animationPausedAtMs
                    animationPausedAtMs = 0L
                }
                if (animationRunning) Choreographer.getInstance().postFrameCallback(animationFrame)
                invalidate()
            }
        }
    var appIcon: Bitmap? = null
    var manualCenterX: Float? = null
    var manualCenterY: Float? = null
    var manualRadiusPx: Float? = null
    var pixelArtEnabled: Boolean = false
    var showRingEffect: Boolean = true
    var pixelArtRows: Int = 20
    var pixelArtColumns: Int = 9
    var pixelArtColors: List<Int> = emptyList()
        set(value) {
            field = value
            pixelArtCacheKey = null
        }
    var pixelArtCompact: Boolean = false

    private var cx = 0f
    private var cy = 0f
    private var r = 0f
    private var t = 0f
    // Time-driven animation instead of ValueAnimator: ValueAnimator is paused or skipped
    // entirely when the system "Animator duration scale" is 0 ("Remove animations", some
    // battery savers). That left the black overlay on screen with the ring stuck at alpha 0,
    // i.e. a completely black screen. The frame clock below always advances while attached.
    private var animationRunning = false
    private var animationLoop = false
    private var animationDurationMs = 1L
    private var animationStartMs = 0L
    private var animationPausedAtMs = 0L
    private var animationPausedTotalMs = 0L
    private val animationFrame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!animationRunning) return
            if (previewMode && animationPaused) return
            val now = SystemClock.uptimeMillis()
            val elapsed = (now - animationStartMs - animationPausedTotalMs).coerceAtLeast(0L)
            if (animationDurationMs <= 0L) {
                t = 1f
                animationRunning = false
            } else if (animationLoop) {
                t = (elapsed % animationDurationMs).toFloat() / animationDurationMs.toFloat()
            } else {
                val fraction = elapsed.toFloat() / animationDurationMs.toFloat()
                t = fraction.coerceIn(0f, 1f)
                if (fraction >= 1f) animationRunning = false
            }
            invalidate()
            if (animationRunning) Choreographer.getInstance().postFrameCallback(this)
        }
    }
    private var blinkAlpha = 1f
    // Blink is derived from the clock on every frame (not from a ValueAnimator), so it cannot get
    // stuck at alpha 0 if the animator is ended/skipped by the system. The same alpha is applied
    // to the ring and to Pixel Art so both follow the selected display mode together.
    private var blinkOnMs = 0L
    private var blinkOffMs = 0L
    private var blinkStartMs = 0L
    private var persistentMode = false
    // Blink drawing budget: 0 means "every frame" (smooth), a positive value throttles redraws to
    // that interval, and [blinkFade] = false snaps between on and off with two redraws per cycle.
    private var blinkFrameMs = 0L
    private var blinkFade = true
    private var blinkTickScheduled = false
    private val blinkTick = Runnable {
        blinkTickScheduled = false
        invalidateForBlink()
    }
    private val ringBounds = Rect()
    private val oval = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val iconPath = Path()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        rootWindowInsets?.let { locateCutout(it) }
        requestApplyInsets()
    }
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopTimeAnimation()
        cancelBlinkTick()
        pixelArtBitmap?.recycle()
        pixelArtBitmap = null
        pixelArtCacheKey = null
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
            r = manualRadiusPx?.takeIf { it > 0f } ?: (10 * resources.displayMetrics.density)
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

    fun start(
        durationMs: Long,
        blinkOnMs: Long = 0L,
        blinkOffMs: Long = 0L,
        frameMs: Long = 0L,
        fade: Boolean = true
    ) {
        stopTimeAnimation()
        previewMode = false
        persistentMode = false
        configureBlink(blinkOnMs, blinkOffMs, frameMs, fade)
        t = 0f
        invalidate()
        startTimeAnimation(durationMs.coerceAtLeast(1L), loop = false)
    }

    fun setPreview() {
        stopTimeAnimation()
        configureBlink(0L, 0L)
        previewMode = true
        persistentMode = false
        t = 0f
        invalidate()
        startTimeAnimation(1_800L, loop = true)
    }

    fun startPersistentMotion(
        blinkOnMs: Long = 0L,
        blinkOffMs: Long = 0L,
        frameMs: Long = 0L,
        fade: Boolean = true
    ) {
        stopTimeAnimation()
        previewMode = false
        persistentMode = true
        configureBlink(blinkOnMs, blinkOffMs, frameMs, fade)
        t = 0.5f
        val loopMs = when (motionStyle) {
            RingStyle.PULSE -> 1_200L
            RingStyle.SWEEP -> 1_800L
            else -> 0L
        }
        if (loopMs > 0L) startTimeAnimation(loopMs, loop = true)
        invalidate()
    }

    private fun startTimeAnimation(durationMs: Long, loop: Boolean) {
        stopTimeAnimation()
        animationDurationMs = durationMs.coerceAtLeast(1L)
        animationLoop = loop
        animationStartMs = SystemClock.uptimeMillis()
        animationPausedTotalMs = 0L
        animationPausedAtMs = if (previewMode && animationPaused) animationStartMs else 0L
        animationRunning = true
        if (animationPausedAtMs == 0L) Choreographer.getInstance().postFrameCallback(animationFrame)
    }

    private fun stopTimeAnimation() {
        if (!animationRunning && animationPausedAtMs == 0L) return
        animationRunning = false
        animationPausedAtMs = 0L
        animationPausedTotalMs = 0L
        Choreographer.getInstance().removeFrameCallback(animationFrame)
    }

    private fun configureBlink(onMs: Long, offMs: Long, frameMs: Long = 0L, fade: Boolean = true) {
        cancelBlinkTick()
        val enabled = onMs > 0L && offMs > 0L
        blinkOnMs = if (enabled) onMs.coerceAtLeast(250L) else 0L
        blinkOffMs = if (enabled) offMs.coerceAtLeast(250L) else 0L
        blinkFrameMs = if (enabled) frameMs.coerceAtLeast(0L) else 0L
        blinkFade = fade
        blinkAlpha = 1f
        blinkStartMs = SystemClock.uptimeMillis()
    }

    private fun cancelBlinkTick() {
        removeCallbacks(blinkTick)
        blinkTickScheduled = false
    }

    fun stop() {
        stopTimeAnimation()
        cancelBlinkTick()
        blinkAlpha = 1f
        blinkOnMs = 0L
        blinkOffMs = 0L
        blinkStartMs = 0L
        blinkFrameMs = 0L
        blinkFade = true
        persistentMode = false
    }

    /**
     * Force a final zero-opacity frame before the black OLED surface is left
     * on screen. This clears both the ring strokes and their Paint shadow glow.
     */
    fun finishAnimation() {
        stopTimeAnimation()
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

    /** 1 during the ON time, 0 during the OFF time, with a soft fade at each edge. */
    private fun blinkOnOffAlpha(elapsedMs: Long, onMs: Long, offMs: Long): Float {
        val cycle = onMs + offMs
        if (cycle <= 0L) return 1f
        val pos = (elapsedMs % cycle).toFloat()
        if (pos >= onMs) return 0f
        if (!blinkFade) return 1f
        // Fade both edges so the ring dims down before going dark and comes back from a low glow
        // instead of snapping between fully on and fully off. Kept short so blinking still feels quick.
        val fade = (min(onMs, offMs) * 0.30f).coerceIn(150f, 450f).coerceAtMost(onMs / 2f)
        val up = (pos / fade).coerceIn(0f, 1f)
        val down = ((onMs - pos) / fade).coerceIn(0f, 1f)
        val k = min(up, down)
        return k * k * (3f - 2f * k)
    }

    private fun keepAnimating() {
        if (!(previewMode && animationPaused)) postInvalidateOnAnimation()
    }

    /**
     * Schedules the next blink redraw. Smooth draws on every frame; Balanced throttles to a fixed
     * interval; Battery saver only redraws at the on/off boundary (two draws per blink cycle).
     */
    private fun scheduleNextBlinkFrame(elapsedMs: Long) {
        if (previewMode && animationPaused) return
        if (blinkTickScheduled) return
        val cycle = blinkOnMs + blinkOffMs
        when {
            !blinkFade -> {
                val pos = elapsedMs % cycle
                val toBoundary = if (pos < blinkOnMs) blinkOnMs - pos else cycle - pos
                blinkTickScheduled = true
                postDelayed(blinkTick, toBoundary.coerceAtLeast(16L))
            }
            blinkFrameMs > 0L -> {
                blinkTickScheduled = true
                postDelayed(blinkTick, blinkFrameMs)
            }
            else -> postInvalidateOnAnimation()
        }
    }

    private fun invalidateForBlink() {
        if (pixelArtEnabled || visualStyle !in SIMPLE_RING_STYLES) {
            invalidate()
            return
        }
        val count = nestedColors.size.coerceIn(1, 4)
        val outer = r + gapPx + thicknessPx / 2f + (count - 1) * (thicknessPx + gapPx * 0.85f)
        val pad = thicknessPx * 6f + 12f
        ringBounds.set(
            (cx - outer - pad).toInt().coerceAtLeast(0),
            (cy - outer - pad).toInt().coerceAtLeast(0),
            (cx + outer + pad).toInt().coerceAtMost(width),
            (cy + outer + pad).toInt().coerceAtMost(height)
        )
        if (ringBounds.isEmpty) invalidate() else invalidate(ringBounds)
    }

    override fun onDraw(canvas: Canvas) {
        // An exception here would kill the whole process (and Android then stops rebinding the
        // accessibility service). Skip the frame instead.
        try {
            drawContent(canvas)
        } catch (t: Throwable) {
            android.util.Log.e("NotchGlow", "RingView draw failed", t)
        }
    }

    private fun drawContent(canvas: Canvas) {
        super.onDraw(canvas)
        // Never leave a black window with nothing drawn if the window insets never arrived
        // (some ROMs skip them for accessibility overlays). Fall back to the default camera spot.
        if (width > 0 && height > 0 && r <= 0f) {
            val dm = resources.displayMetrics
            cx = manualCenterX ?: (width / 2f)
            cy = manualCenterY ?: (24f * dm.density)
            r = manualRadiusPx?.takeIf { it > 0f } ?: (10f * dm.density)
        }
        if (blinkOnMs > 0L && blinkOffMs > 0L) {
            val elapsed = SystemClock.uptimeMillis() - blinkStartMs
            blinkAlpha = blinkOnOffAlpha(elapsed, blinkOnMs, blinkOffMs)
            scheduleNextBlinkFrame(elapsed)
        }
        if (r <= 0f && !pixelArtEnabled) return
        val env = envelope(t) * blinkAlpha
        val pulse = heartbeat(t)
        if (pixelArtEnabled) drawPixelArt(canvas, blinkAlpha)
        if (!showRingEffect) return
        if (visualStyle == RingStyle.ELECTRIC) {
            drawElectric(canvas, env * if (motionStyle == RingStyle.PULSE) pulse else 1f)
        } else if (visualStyle == RingStyle.CRYSTAL) {
            drawCrystal(canvas, env * if (motionStyle == RingStyle.PULSE) pulse else 1f)
        } else if (visualStyle == RingStyle.FROSTED) {
            drawFrosted(canvas, env * if (motionStyle == RingStyle.PULSE) pulse else 1f)
            // Time-driven style: keep animating while it is on screen.
            keepAnimating()
        } else if (visualStyle == RingStyle.LIQUID) {
            drawLiquid(canvas, env * if (motionStyle == RingStyle.PULSE) pulse else 1f)
            keepAnimating()
        } else if (visualStyle in RingStyle.themedStyles) {
            val themeAlpha = env * if (motionStyle == RingStyle.PULSE) pulse else 1f
            drawTheme(canvas, themeAlpha)
            // Time-driven themes keep animating while visible (blink/pulse animators cover alpha 0).
            if (themeAlpha > 0f) keepAnimating()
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

    private var themeStyle: RingStyle? = null
    private var themeRenderer: ThemeRenderer? = null

    private val customStore by lazy { app.notchglow.data.RingSettings(context) }
    private var themeJson: String? = null

    private fun rendererFor(style: RingStyle): ThemeRenderer {
        if (style in RingStyle.customSlots) {
            // User-added animation: rebuild when the slot was replaced or deleted.
            val json = customStore.customAnimationJson(style)
            themeRenderer?.let { if (themeStyle == style && themeJson == json) return it }
            val sceneSpec = json?.let { CustomSceneSpec.parse(it) }
            val legacySpec = json?.let { CustomAnimationSpec.parse(it) }
            val custom: ThemeRenderer = when {
                sceneSpec != null -> CustomSceneAnimationRenderer(sceneSpec)
                legacySpec != null -> CustomAnimationRenderer(legacySpec)
                else -> BlankThemeRenderer()
            }
            themeStyle = style
            themeJson = json
            themeRenderer = custom
            return custom
        }
        themeRenderer?.let { if (themeStyle == style) return it }
        val created: ThemeRenderer = when (style) {
            RingStyle.GALAXY -> GalaxyRenderer()
            RingStyle.FIRE -> FireRenderer()
            RingStyle.HEARTS -> HeartsRenderer()
            RingStyle.AQUARIUM -> AquariumRenderer()
            RingStyle.VINES -> VinesRenderer()
            RingStyle.BLACK_HOLE -> BlackHoleRenderer()
            RingStyle.JELLYFISH -> JellyfishRenderer()
            RingStyle.LIGHTNING -> LightningRenderer()
            RingStyle.SPIDER_WEB -> SpiderWebRenderer()
            else -> PoopRenderer()
        }
        themeStyle = style
        themeRenderer = created
        return created
    }

    /** Draw one of the animated themes; it scales with the cutout radius and fades as a whole. */
    private fun drawTheme(canvas: Canvas, alpha: Float) {
        if (alpha <= 0.003f || r <= 0f) return
        val density = resources.displayMetrics.density
        val unit = r / DESIGN_CAM_R
        // Ring thickness doubles as "distance": thicker settings push Galaxy's orbits outward.
        val spread = (0.6f + 0.4f * (thicknessPx / density) / 3f).coerceIn(0.7f, 2.0f)
        val params = ThemeParams(
            cx, cy, unit, ringColor, customColor,
            nestedColors.size.coerceIn(1, 4), nestedColors,
            if (segmentCount > 1) segmentColors.take(segmentCount) else emptyList(),
            segmentCount.coerceIn(1, 8), blendSegments, spread,
            motionStyle == RingStyle.SWEEP
        )
        val renderer = rendererFor(visualStyle)
        val reach = renderer.extent(params) * unit
        val layer = canvas.saveLayerAlpha(
            cx - reach, cy - reach, cx + reach, cy + reach, (alpha * 255f).toInt().coerceIn(0, 255)
        )
        renderer.draw(canvas, params)
        canvas.restoreToCount(layer)
    }

    private data class PixelArtCacheKey(
        val rows: Int,
        val columns: Int,
        val widthPx: Int,
        val heightPx: Int,
        val leftPx: Int,
        val topPx: Int,
        val densityKey: Int
    )

    private var pixelArtBitmap: Bitmap? = null
    private var pixelArtCacheKey: PixelArtCacheKey? = null
    private var pixelArtPad = 0
    private val pixelArtPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private fun drawPixelArt(canvas: Canvas, alpha: Float) {
        val rows = pixelArtRows.coerceIn(3, 100)
        val columns = pixelArtColumns.coerceIn(3, 100)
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
        val bitmapWidth = ceil(gridWidth).toInt().coerceAtLeast(1)
        val bitmapHeight = ceil(gridHeight).toInt().coerceAtLeast(1)
        val key = PixelArtCacheKey(rows, columns, bitmapWidth, bitmapHeight,
            left.toInt(), top.toInt(), (dm.density * 100f).toInt())
        if (key != pixelArtCacheKey) {
            // Rasterise the whole matrix once. Drawing thousands of per-cell glow shaders and
            // blurred shadow layers on every animation frame made dense designs very slow.
            pixelArtBitmap?.recycle()
            pixelArtBitmap = renderPixelArt(rows, columns, bitmapWidth, bitmapHeight, dm.density)
            pixelArtCacheKey = key
        }
        val bitmap = pixelArtBitmap ?: return
        pixelArtPaint.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        canvas.drawBitmap(bitmap, left - pixelArtPad, top - pixelArtPad, pixelArtPaint)
    }

    /** One-time rasterisation of the LED matrix into a bitmap that can be blitted per frame. */
    private fun renderPixelArt(rows: Int, columns: Int, gridWidth: Int, gridHeight: Int, density: Float): Bitmap? {
        if (gridWidth <= 0 || gridHeight <= 0) return null
        val cellWidth = gridWidth.toFloat() / columns
        val cellHeight = gridHeight.toFloat() / rows
        val gap = max(1.2f * density, min(cellWidth, cellHeight) * 0.055f)
        val cellW = cellWidth - gap * 2f
        val cellH = cellHeight - gap * 2f
        val radius = min(cellW, cellH) * 0.18f
        // The halo reaches well past the cell so the light of each pixel diffuses across its
        // neighbours instead of hugging its own tile.
        val haloRadius = max(cellWidth, cellHeight) * 1.55f
        // Room for the halo that spills past the outer cells of the matrix.
        val pad = ceil(haloRadius - min(cellW, cellH) * 0.5f - gap).toInt().coerceAtLeast(1) + 2
        pixelArtPad = pad
        val bitmap = Bitmap.createBitmap(gridWidth + pad * 2, gridHeight + pad * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(pad.toFloat(), pad.toFloat())
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            blendMode = BlendMode.PLUS
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val bodyShaders = HashMap<Int, RadialGradient>(8)
        val haloShaders = HashMap<Int, RadialGradient>(8)
        val cell = RectF()
        // Pass 1: additive halos first, so the light of every pixel spreads over the background and
        // the neighbouring cells before anything opaque is painted.
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val color = pixelArtColors.getOrElse(row * columns + column) { 0 }
                if (color == 0) continue
                halo.shader = haloShaders.getOrPut(color) {
                    RadialGradient(0f, 0f, haloRadius, LedGlow.haloColors(color), LedGlow.haloStops,
                        Shader.TileMode.CLAMP)
                }
                val save = canvas.save()
                canvas.translate(column * cellWidth + cellWidth * 0.5f, row * cellHeight + cellHeight * 0.5f)
                canvas.drawCircle(0f, 0f, haloRadius, halo)
                canvas.restoreToCount(save)
            }
        }
        // Pass 2: a dark seam in the gap between the LEDs, painted over the halo so the tiles keep
        // a soft groove instead of dissolving into one bright sheet. The opaque bodies painted next
        // cover the inner half of the stroke, so only the gap stays darkened.
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val color = pixelArtColors.getOrElse(row * columns + column) { 0 }
                if (color == 0) continue
                val x = column * cellWidth
                val y = row * cellHeight
                cell.set(x + gap, y + gap, x + cellWidth - gap, y + cellHeight - gap)
                stroke.strokeWidth = max(0.8f * density, gap * 0.55f)
                stroke.color = ColorUtils.setAlphaComponent(Color.BLACK, 200)
                canvas.drawRoundRect(cell, radius, radius, stroke)
            }
        }
        // Pass 3: opaque LED bodies, so the colour the user picked stays vivid and nothing of the
        // dark backdrop bleeds through it.
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val index = row * columns + column
                val color = pixelArtColors.getOrElse(index) { 0 }
                if (color == 0) continue
                val x = column * cellWidth
                val y = row * cellHeight
                cell.set(x + gap, y + gap, x + cellWidth - gap, y + cellHeight - gap)
                val centerX = cell.left + cellW * 0.5f
                val centerY = cell.top + cellH * 0.5f
                fill.shader = bodyShaders.getOrPut(color) {
                    RadialGradient(0f, 0f, max(cellW, cellH) * 0.86f,
                        LedGlow.bodyColors(color), LedGlow.bodyStops, Shader.TileMode.CLAMP)
                }
                val save = canvas.save()
                canvas.translate(centerX, centerY)
                canvas.drawRoundRect(cell.left - centerX, cell.top - centerY,
                    cell.right - centerX, cell.bottom - centerY, radius, radius, fill)
                canvas.restoreToCount(save)
                fill.shader = null
            }
        }
        return bitmap
    }

    private fun drawLayer(canvas: Canvas, radius: Float, color: Int, alpha: Float, ringIndex: Int) {
        val segments = segmentCount.coerceIn(1, 8)
        if (blendSegments && segments > 1 && segmentColors.size > 1) {
            drawBlendedLayer(canvas, radius, color, alpha, ringIndex)
            if (motionStyle == RingStyle.SWEEP) drawSweepTrail(canvas, radius, colorAtAngle(-90f + t * 360f, color), alpha)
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
        if (motionStyle == RingStyle.SWEEP) drawSweepTrail(canvas, radius, colorAtAngle(-90f + t * 360f, color), alpha)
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
            val density = resources.displayMetrics.density
            val heightScale = (thicknessPx / (4f * density)).coerceIn(0.55f, 1.8f)
            val length = lengths[index] * density * heightScale
            val width = widths[index] * density
            val start = r * 0.52f
            val color = base[index % base.size]
            val sweepBoost = if (motionStyle == RingStyle.SWEEP) {
                val head = -90f + t * 360f
                val behind = ((head - angle) % 360f + 360f) % 360f
                if (behind < 105f) { val q = 1f - behind / 105f; q * q } else 0f
            } else 0f
            val warmEdge = ColorUtils.blendARGB(color, Color.WHITE, 0.42f + sweepBoost * 0.48f)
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
            val shardAlpha = alpha * (1f + sweepBoost * 0.16f)
            paint.color = ColorUtils.setAlphaComponent(color, (shardAlpha * 105f).toInt().coerceIn(0, 255))
            paint.setShadowLayer(width * 2.4f, 0f, 0f,
                ColorUtils.setAlphaComponent(color, (shardAlpha * 220f).toInt().coerceIn(0, 255)))
            canvas.drawPath(shard, paint)
            paint.clearShadowLayer()
            paint.color = ColorUtils.setAlphaComponent(warmEdge, (alpha * 225f).toInt().coerceIn(0, 255))
            canvas.drawPath(shard, paint)

            // Uneven side branches make the growth look crystalline rather than radial rays.
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.SQUARE
            paint.strokeWidth = max(0.8f, width * 0.28f)
            paint.color = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(color, Color.WHITE, 0.38f + sweepBoost * 0.52f), (alpha * 210f).toInt().coerceIn(0, 255))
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
            paint.color = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(color, Color.WHITE, 0.28f + sweepBoost * 0.55f), (alpha * 150f).toInt().coerceIn(0, 255))
            canvas.drawLine(cx + start + length * 0.14f, cy - width * 0.12f,
                cx + start + length * 0.78f, cy + width * 0.12f, paint)
            canvas.restore()
        }
        if (motionStyle == RingStyle.SWEEP) {
            // A bright plasma arc travels around the cutout, lighting the shards as it passes.
            drawSweepTrail(canvas, r + gapPx + thicknessPx * 0.55f,
                colorAtAngle(-90f + t * 360f, ringColor), alpha)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
    }

    // ------------------------------------------------------------------------------------
    // Crystal: a natural quartz-like cluster. Hexagonal prisms with pyramid terminations
    // grow outward from the camera. Everything scales with the camera radius, so the
    // "Cutout radius" slider also controls how tall the crystals are.
    // ------------------------------------------------------------------------------------

    private class CrystalFacet(val path: Path, val brightness: Float, val tip: Boolean)

    private class CrystalShape(
        val x: Float,
        val y: Float,
        val axisDeg: Float,
        val angleDeg: Float,
        val length: Float,
        val small: Boolean,
        val fills: List<CrystalFacet>,
        val edges: Path,
        val outline: Path,
        val phantom: Path?,
        val streak: Path?,
    )

    private class CrystalCache(
        val cx: Float,
        val cy: Float,
        val r: Float,
        val gap: Float,
        val thickness: Float,
        val shapes: List<CrystalShape>,
        val haloRadius: Float,
    ) {
        var haloColor: Int = 0
        var haloShader: Shader? = null
    }

    private var crystalCache: CrystalCache? = null

    /** Deterministic pseudo-random value in [0, 1) so the cluster never changes between frames. */
    private fun crystalRnd(i: Int, salt: Int): Float {
        val v = sin(i * 12.9898 + salt * 78.233) * 43758.5453
        return (v - floor(v)).toFloat()
    }

    private fun rad(deg: Float): Float = (deg * (PI / 180.0)).toFloat()

    /** One hexagonal prism in local coordinates: +x runs along the crystal axis, away from the camera. */
    private fun buildCrystalShape(
        seed: Int,
        angleDeg: Float,
        length: Float,
        width: Float,
        lean: Float,
        small: Boolean,
        baseX: Float,
        baseY: Float,
    ): CrystalShape {
        val phi = crystalRnd(seed, if (small) 61 else 11) * 60f
        val axis = angleDeg + lean
        val tipHeight = width * (if (small) 0.9f else 0.85f + crystalRnd(seed, 12) * 0.55f)
        val shaft = max(length - tipHeight, length * 0.45f)
        val tipLength = length - shaft
        val apexY = (crystalRnd(seed, 13) - 0.5f) * width * 0.32f
        val blunt = !small && crystalRnd(seed, 14) > 0.78f

        var maxSin = 0f
        for (k in 0 until 6) maxSin = max(maxSin, abs(sin(rad(phi + 60f * k))))
        val scale = (width / 2f) / max(maxSin, 0.5f)
        val axisRad = rad(axis)
        val latX = -sin(axisRad)
        val latY = cos(axisRad)

        // Faces of the hexagon that point toward the viewer: [yStart, yEnd, brightness].
        val faces = ArrayList<FloatArray>(3)
        for (k in 0 until 6) {
            val normal = rad(phi + 60f * k + 30f)
            val facing = cos(normal)
            if (facing <= 0.03f) continue
            val ya = scale * sin(rad(phi + 60f * k))
            val yb = scale * sin(rad(phi + 60f * (k + 1)))
            val towardLight = sin(normal) * (latX * LIGHT_X + latY * LIGHT_Y)
            val b = (0.50f + 0.22f * facing + 0.50f * towardLight).coerceIn(0.12f, 1f)
            faces.add(floatArrayOf(min(ya, yb), max(ya, yb), b))
        }
        faces.sortBy { it[0] }
        if (faces.isEmpty()) faces.add(floatArrayOf(-width / 2f, width / 2f, 0.6f))

        val fills = ArrayList<CrystalFacet>(faces.size * 2)
        for (f in faces) {
            val y0 = f[0]
            val y1 = f[1]
            val shaftPath = Path().apply {
                moveTo(0f, y0); lineTo(shaft, y0); lineTo(shaft, y1); lineTo(0f, y1); close()
            }
            fills.add(CrystalFacet(shaftPath, f[2], false))
            val tipPath = Path().apply {
                moveTo(shaft, y0)
                if (blunt) {
                    lineTo(length, apexY + y0 * 0.32f)
                    lineTo(length, apexY + y1 * 0.32f)
                } else {
                    lineTo(length, apexY)
                }
                lineTo(shaft, y1)
                close()
            }
            fills.add(CrystalFacet(tipPath, min(1f, f[2] + 0.14f), true))
        }

        val yTop = faces.first()[0]
        val yBottom = faces.last()[1]

        // Edges between faces, running up the shaft and into the termination.
        val edges = Path()
        val boundaries = ArrayList<Float>(faces.size + 1)
        faces.forEachIndexed { index, f ->
            if (index == 0) boundaries.add(f[0])
            boundaries.add(f[1])
        }
        for (y in boundaries) {
            edges.moveTo(0f, y)
            edges.lineTo(shaft, y)
            edges.lineTo(length, if (blunt) apexY + y * 0.32f else apexY)
        }

        // Silhouette. The base is left open: it disappears into the cluster.
        val outline = Path().apply {
            moveTo(0f, yTop)
            lineTo(shaft, yTop)
            if (blunt) {
                lineTo(length, apexY + yTop * 0.32f)
                lineTo(length, apexY + yBottom * 0.32f)
            } else {
                lineTo(length, apexY)
            }
            lineTo(shaft, yBottom)
            lineTo(0f, yBottom)
        }

        // Growth "phantoms": faint nested terminations inside the crystal.
        var phantom: Path? = null
        if (!small && crystalRnd(seed, 16) > 0.35f) {
            phantom = Path().apply {
                val x0 = shaft * (0.38f + crystalRnd(seed, 17) * 0.3f)
                val half = (yBottom - yTop) * 0.30f
                val mid = (yTop + yBottom) / 2f
                moveTo(x0, mid - half)
                lineTo(x0 + tipLength * 0.7f, mid + (apexY - mid) * 0.4f)
                lineTo(x0, mid + half)
                if (crystalRnd(seed, 18) > 0.5f) {
                    val x1 = x0 - shaft * 0.2f
                    moveTo(x1, mid - half * 0.75f)
                    lineTo(x1 + tipLength * 0.55f, mid + (apexY - mid) * 0.3f)
                    lineTo(x1, mid + half * 0.75f)
                }
            }
        }

        // A bright glassy streak along the face that catches the most light.
        var streak: Path? = null
        if (!small) {
            val lit = faces.maxByOrNull { it[2] } ?: faces.first()
            val yy = lit[0] + (lit[1] - lit[0]) * 0.3f
            streak = Path().apply {
                moveTo(shaft * 0.08f, yy)
                lineTo(shaft * (0.55f + crystalRnd(seed, 19) * 0.35f), yy)
            }
        }

        return CrystalShape(baseX, baseY, axis, angleDeg, length, small, fills, edges, outline, phantom, streak)
    }

    private fun buildCrystalCache(): CrystalCache {
        val density = resources.displayMetrics.density
        val inner = r + gapPx * 0.6f
        // The thickness slider gently changes how fat the crystals are.
        val girth = (0.72f + thicknessPx / density * 0.09f).coerceIn(0.75f, 1.6f)
        val mainCount = 13
        val smallCount = 24
        val spacing = (2.0 * PI * inner / mainCount).toFloat()
        val shapes = ArrayList<CrystalShape>(mainCount + smallCount)

        // Short stubby crystals at the root of the cluster, drawn first (behind).
        for (i in 0 until smallCount) {
            val angle = -90f + (i + crystalRnd(i, 21) * 0.9f) * (360f / smallCount)
            val length = (1.0f + crystalRnd(i, 22) * 1.5f) * r
            val width = spacing * (0.75f + crystalRnd(i, 23) * 0.5f) * girth
            val lean = (crystalRnd(i, 24) - 0.5f) * 44f
            val a = rad(angle)
            val rootRadius = r + gapPx * 0.15f
            shapes.add(
                buildCrystalShape(100 + i, angle, length, width, lean, true,
                    cx + cos(a) * rootRadius, cy + sin(a) * rootRadius)
            )
        }

        // Main crystals: a few tall, several medium, some short. Shortest first so the tall ones sit in front.
        val mains = ArrayList<CrystalShape>(mainCount)
        val step = 360f / mainCount
        for (i in 0 until mainCount) {
            val angle = -90f + i * step + (crystalRnd(i, 1) - 0.5f) * step * 0.5f
            val pick = crystalRnd(i, 2)
            val units = when {
                pick < 0.28f -> 3.7f + crystalRnd(i, 3) * 1.2f
                pick < 0.68f -> 2.5f + crystalRnd(i, 3) * 1.0f
                else -> 1.5f + crystalRnd(i, 3) * 0.8f
            }
            val length = units * r
            val width = spacing * (1.2f + crystalRnd(i, 4) * 0.7f) * girth * (0.9f + 0.14f * (units - 2.5f))
            val lean = (crystalRnd(i, 5) - 0.5f) * 13f
            val a = rad(angle)
            mains.add(
                buildCrystalShape(i, angle, length, width, lean, false,
                    cx + cos(a) * inner, cy + sin(a) * inner)
            )
        }
        mains.sortBy { it.length }
        shapes.addAll(mains)
        val tallest = mains.maxOfOrNull { it.length } ?: r
        return CrystalCache(cx, cy, r, gapPx, thicknessPx, shapes, inner + tallest * 0.9f)
    }

    private fun drawCrystal(canvas: Canvas, alpha: Float) {
        val density = resources.displayMetrics.density
        var cache = crystalCache
        if (cache == null || cache.cx != cx || cache.cy != cy || cache.r != r ||
            cache.gap != gapPx || cache.thickness != thicknessPx
        ) {
            cache = buildCrystalCache()
            crystalCache = cache
        }

        // Soft halo behind the whole cluster.
        val haloColor = ringColor or (0xFF shl 24)
        if (cache.haloShader == null || cache.haloColor != haloColor) {
            cache.haloColor = haloColor
            cache.haloShader = RadialGradient(
                cx, cy, cache.haloRadius,
                intArrayOf(
                    ColorUtils.setAlphaComponent(haloColor, 87),
                    ColorUtils.setAlphaComponent(haloColor, 87),
                    ColorUtils.setAlphaComponent(haloColor, 31),
                    ColorUtils.setAlphaComponent(haloColor, 0)
                ),
                floatArrayOf(0f, (r * 0.8f / cache.haloRadius).coerceIn(0f, 0.3f), 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        paint.style = Paint.Style.FILL
        paint.clearShadowLayer()
        paint.shader = cache.haloShader
        paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, cache.haloRadius, paint)
        paint.shader = null

        val palette = segmentColors.takeIf { it.isNotEmpty() }
        val lineWidth = max(0.6f * density, thicknessPx * 0.1f)
        val sweeping = motionStyle == RingStyle.SWEEP
        val head = -90f + t * 360f

        for (shape in cache.shapes) {
            val base = (if (palette != null) {
                val turn = ((shape.angleDeg + 90f) % 360f + 360f) % 360f
                palette[(turn / 360f * palette.size).toInt().coerceIn(0, palette.size - 1)]
            } else ringColor) or (0xFF shl 24)

            var boost = 0f
            if (sweeping) {
                val behind = ((head - shape.angleDeg) % 360f + 360f) % 360f
                if (behind < 110f) {
                    val q = 1f - behind / 110f
                    boost = q * q
                }
            }
            val dim = if (shape.small) 0.72f else 1f

            canvas.save()
            canvas.translate(shape.x, shape.y)
            canvas.rotate(shape.axisDeg)

            paint.style = Paint.Style.FILL
            for (facet in shape.fills) {
                val b = facet.brightness
                var color = if (b > 0.5f) {
                    ColorUtils.blendARGB(base, Color.WHITE, ((b - 0.5f) * 1.8f).coerceIn(0f, 1f))
                } else {
                    ColorUtils.blendARGB(base, Color.BLACK, ((0.5f - b) * 1.5f).coerceIn(0f, 1f))
                }
                if (boost > 0f) color = ColorUtils.blendARGB(color, Color.WHITE, (boost * 0.6f).coerceIn(0f, 1f))
                val a = (0.26f + 0.68f * b + (if (facet.tip) 0.06f else 0f) + boost * 0.2f) * dim * alpha
                paint.color = ColorUtils.setAlphaComponent(color, (a * 255f).toInt().coerceIn(0, 255))
                canvas.drawPath(facet.path, paint)
            }

            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = lineWidth * 0.8f
            paint.color = ColorUtils.setAlphaComponent(
                ColorUtils.blendARGB(base, Color.WHITE, 0.7f), (0.55f * dim * alpha * 255f).toInt().coerceIn(0, 255))
            canvas.drawPath(shape.edges, paint)
            shape.phantom?.let {
                paint.strokeWidth = lineWidth * 0.7f
                paint.color = ColorUtils.setAlphaComponent(
                    ColorUtils.blendARGB(base, Color.WHITE, 0.8f), (0.32f * alpha * 255f).toInt().coerceIn(0, 255))
                canvas.drawPath(it, paint)
            }
            shape.streak?.let {
                paint.strokeWidth = lineWidth * 1.2f
                paint.color = ColorUtils.setAlphaComponent(
                    Color.WHITE, ((0.30f + boost * 0.3f) * alpha * 255f).toInt().coerceIn(0, 255))
                canvas.drawPath(it, paint)
            }
            paint.strokeWidth = lineWidth
            paint.color = ColorUtils.setAlphaComponent(
                ColorUtils.blendARGB(base, Color.WHITE, (0.55f + boost * 0.3f).coerceIn(0f, 1f)),
                (0.88f * dim * alpha * 255f).toInt().coerceIn(0, 255))
            canvas.drawPath(shape.outline, paint)
            canvas.restore()
        }
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.MITER
    }

    // ------------------------------------------------------------------------------------
    // Frosted glass and Liquid. Both are driven by wall-clock time (flowPhase) and keep
    // redrawing themselves while visible, independent of the motion style.
    // ------------------------------------------------------------------------------------

    private var paletteShaderCache: SweepGradient? = null
    private var paletteShaderList: List<Int>? = null
    private var paletteShaderCx = 0f
    private var paletteShaderCy = 0f

    // Frosted can draw up to four nested rings, so its caches are kept per ring.
    private val sheenShaderCache = arrayOfNulls<SweepGradient>(MAX_NESTED_RINGS)
    private val sheenShaderColor = IntArray(MAX_NESTED_RINGS)
    private val sheenShaderCx = FloatArray(MAX_NESTED_RINGS)
    private val sheenShaderCy = FloatArray(MAX_NESTED_RINGS)

    private var liquidShaderCache: SweepGradient? = null
    private var liquidShaderColor = 0
    private var liquidShaderCx = 0f
    private var liquidShaderCy = 0f

    private val grainDots = arrayOfNulls<FloatArray>(MAX_NESTED_RINGS)
    private val grainRadius = FloatArray(MAX_NESTED_RINGS)
    private val grainBand = FloatArray(MAX_NESTED_RINGS)
    private val grainCx = FloatArray(MAX_NESTED_RINGS)
    private val grainCy = FloatArray(MAX_NESTED_RINGS)

    private val shaderMatrix = Matrix()
    private val liquidPath = Path()
    private val liquidCenter = FloatArray(LIQUID_POINTS)
    private val liquidWidth = FloatArray(LIQUID_POINTS)

    private fun flowPhase(periodMs: Long): Float =
        (SystemClock.uptimeMillis() % periodMs).toFloat() / periodMs.toFloat()

    /** Multi-color gradient around the ring (null for a single color). Starts at the top like the arcs. */
    private fun paletteShader(): SweepGradient? {
        val list = segmentColors
        if (list.size < 2) return null
        val cached = paletteShaderCache
        if (cached != null && paletteShaderList === list && paletteShaderCx == cx && paletteShaderCy == cy) return cached
        val colors = IntArray(list.size + 1) { list[it % list.size] or (0xFF shl 24) }
        val shader = SweepGradient(cx, cy, colors, null)
        shaderMatrix.setRotate(-90f, cx, cy)
        shader.setLocalMatrix(shaderMatrix)
        paletteShaderCache = shader
        paletteShaderList = list
        paletteShaderCx = cx
        paletteShaderCy = cy
        return shader
    }

    private fun colorAtAngle(deg: Float, fallback: Int): Int {
        val list = segmentColors
        if (list.size < 2) return fallback
        val turn = (((deg + 90f) % 360f) + 360f) % 360f
        return list[(turn / 360f * list.size).toInt().coerceIn(0, list.size - 1)] or (0xFF shl 24)
    }

    private fun drawBand(canvas: Canvas, radius: Float, width: Float, color: Int, alpha: Float, shader: Shader?) {
        paint.style = Paint.Style.STROKE
        paint.shader = shader
        paint.strokeWidth = width
        paint.color = color or (0xFF shl 24)
        paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, radius, paint)
        paint.shader = null
    }

    private fun sheenShader(index: Int, base: Int): SweepGradient {
        val cached = sheenShaderCache[index]
        if (cached != null && sheenShaderColor[index] == base && sheenShaderCx[index] == cx && sheenShaderCy[index] == cy) return cached
        val clear = 0x00FFFFFF
        val white = ColorUtils.setAlphaComponent(Color.WHITE, 140)
        val tint = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(base, Color.WHITE, 0.5f), 90)
        val shader = SweepGradient(
            cx, cy,
            intArrayOf(clear, clear, white, clear, clear, tint, clear, clear),
            floatArrayOf(0f, 0.10f, 0.20f, 0.30f, 0.62f, 0.70f, 0.78f, 1f)
        )
        sheenShaderCache[index] = shader
        sheenShaderColor[index] = base
        sheenShaderCx[index] = cx
        sheenShaderCy[index] = cy
        return shader
    }

    private fun drawFrosted(canvas: Canvas, alpha: Float) {
        val density = resources.displayMetrics.density
        val band = max(thicknessPx * 1.9f, 3f * density)
        val count = nestedColors.size.coerceIn(1, MAX_NESTED_RINGS)
        paint.clearShadowLayer()
        for (ringIndex in 0 until count) {
            val radius = r + gapPx + band / 2f + ringIndex * (band + gapPx * 0.85f)
            val color = if (nestedColors.isNotEmpty()) nestedColors[ringIndex] else ringColor
            drawFrostedRing(canvas, alpha, ringIndex, count, radius, band, color or (0xFF shl 24), density)
        }
    }

    private fun drawFrostedRing(
        canvas: Canvas, alpha: Float, ringIndex: Int, ringCount: Int,
        radius: Float, band: Float, base: Int, density: Float
    ) {
        // Neighbouring rings turn in opposite directions so they never look locked together.
        val direction = if (ringIndex % 2 == 0) 1f else -1f
        val flow = flowPhase(if (motionStyle == RingStyle.SWEEP) 4_500L else 9_000L) * direction
        // Multi-color sections flow around every ring; each ring starts at a different angle so
        // nested rings never look like copies of one another.
        val palette = paletteShader()
        if (palette != null) {
            val phaseOffset = ringIndex * (360f / ringCount.coerceAtLeast(1))
            shaderMatrix.setRotate(flow * 360f + phaseOffset - 90f, cx, cy)
            palette.setLocalMatrix(shaderMatrix)
        }

        // Soft bloom, then the milky body of the glass.
        for (i in FROST_BLOOM_WIDTH.indices) {
            drawBand(canvas, radius, band * FROST_BLOOM_WIDTH[i], base, FROST_BLOOM_ALPHA[i] * alpha, palette)
        }
        drawBand(canvas, radius, band, ColorUtils.blendARGB(base, Color.WHITE, 0.30f), 0.44f * alpha, palette)
        drawBand(canvas, radius, band * 0.55f, ColorUtils.blendARGB(base, Color.WHITE, 0.62f), 0.22f * alpha, null)

        // A broad sheen slowly travelling around the glass.
        val sheen = sheenShader(ringIndex, base)
        shaderMatrix.setRotate(flow * 360f, cx, cy)
        sheen.setLocalMatrix(shaderMatrix)
        paint.style = Paint.Style.STROKE
        paint.shader = sheen
        paint.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
        paint.strokeWidth = band
        canvas.drawCircle(cx, cy, radius, paint)
        paint.strokeWidth = max(1f, band * 0.09f)
        canvas.drawCircle(cx, cy, radius + band / 2f, paint)
        paint.shader = null

        // Polished rims.
        val rimWidth = max(0.8f, band * 0.06f)
        drawBand(canvas, radius + band / 2f, rimWidth, Color.WHITE, 0.42f * alpha, null)
        drawBand(canvas, radius - band / 2f, rimWidth, Color.WHITE, 0.22f * alpha, null)

        // Fine frosted grain.
        var dots = grainDots[ringIndex]
        if (dots == null || grainRadius[ringIndex] != radius || grainBand[ringIndex] != band ||
            grainCx[ringIndex] != cx || grainCy[ringIndex] != cy) {
            dots = FloatArray(FROST_GRAIN_COUNT * 4)
            for (i in 0 until FROST_GRAIN_COUNT) {
                val a = crystalRnd(i, 31 + ringIndex * 7) * (2.0 * PI).toFloat()
                val offset = (crystalRnd(i, 32 + ringIndex * 7) - 0.5f) * band * 0.92f
                dots[i * 4] = cx + cos(a) * (radius + offset)
                dots[i * 4 + 1] = cy + sin(a) * (radius + offset)
                dots[i * 4 + 2] = (0.35f + crystalRnd(i, 33 + ringIndex * 7) * 0.7f) * density * 0.55f
                dots[i * 4 + 3] = 0.10f + crystalRnd(i, 34 + ringIndex * 7) * 0.28f
            }
            grainDots[ringIndex] = dots
            grainRadius[ringIndex] = radius
            grainBand[ringIndex] = band
            grainCx[ringIndex] = cx
            grainCy[ringIndex] = cy
        }
        paint.style = Paint.Style.FILL
        for (i in 0 until FROST_GRAIN_COUNT) {
            paint.color = ColorUtils.setAlphaComponent(
                Color.WHITE, (dots[i * 4 + 3] * alpha * 255f).toInt().coerceIn(0, 255))
            canvas.drawCircle(dots[i * 4], dots[i * 4 + 1], dots[i * 4 + 2], paint)
        }
        paint.style = Paint.Style.STROKE
        if (motionStyle == RingStyle.SWEEP) {
            val head = -90f + t * 360f * direction
            drawSweepTrail(canvas, radius, colorAtAngle(head, base), alpha)
        }
    }

    private fun liquidShader(base: Int): SweepGradient {
        val cached = liquidShaderCache
        if (cached != null && liquidShaderColor == base && liquidShaderCx == cx && liquidShaderCy == cy) return cached
        val dark = ColorUtils.blendARGB(base, Color.BLACK, 0.45f)
        val light = ColorUtils.blendARGB(base, Color.WHITE, 0.70f)
        val shader = SweepGradient(
            cx, cy,
            intArrayOf(dark, base, light, base, dark, dark),
            floatArrayOf(0f, 0.22f, 0.36f, 0.5f, 0.75f, 1f)
        )
        liquidShaderCache = shader
        liquidShaderColor = base
        liquidShaderCx = cx
        liquidShaderCy = cy
        return shader
    }

    private fun drawLiquid(canvas: Canvas, alpha: Float) {
        val density = resources.displayMetrics.density
        val tau = (2.0 * PI).toFloat()
        val band = max(thicknessPx * 1.8f, 3f * density)
        val radius = r + gapPx + band * 0.7f
        val flow = flowPhase(if (motionStyle == RingStyle.SWEEP) 3_500L else 7_000L)
        val base = ringColor or (0xFF shl 24)
        val palette = paletteShader()
        if (palette != null) {
            shaderMatrix.setRotate(-flow * 360f - 90f, cx, cy)
            palette.setLocalMatrix(shaderMatrix)
        }
        paint.clearShadowLayer()

        for (i in LIQUID_GLOW_WIDTH.indices) {
            drawBand(canvas, radius, band * LIQUID_GLOW_WIDTH[i], base, LIQUID_GLOW_ALPHA[i] * alpha, palette)
        }

        // The liquid body: a ring whose centerline and thickness slowly slosh.
        for (i in 0 until LIQUID_POINTS) {
            val theta = i.toFloat() / LIQUID_POINTS * tau
            liquidWidth[i] = band * (0.72f + 0.28f *
                (0.55f * sin(2f * theta - tau * flow) + 0.45f * sin(3f * theta + tau * 2f * flow)))
            liquidCenter[i] = radius +
                band * 0.14f * sin(5f * theta - tau * flow * 3f) +
                band * 0.10f * sin(2f * theta + tau * flow)
        }
        liquidPath.rewind()
        for (i in 0 until LIQUID_POINTS) {
            val theta = i.toFloat() / LIQUID_POINTS * tau
            val rr = liquidCenter[i] + liquidWidth[i] / 2f
            val x = cx + cos(theta) * rr
            val y = cy + sin(theta) * rr
            if (i == 0) liquidPath.moveTo(x, y) else liquidPath.lineTo(x, y)
        }
        liquidPath.close()
        for (i in LIQUID_POINTS - 1 downTo 0) {
            val theta = i.toFloat() / LIQUID_POINTS * tau
            val rr = liquidCenter[i] - liquidWidth[i] / 2f
            val x = cx + cos(theta) * rr
            val y = cy + sin(theta) * rr
            if (i == LIQUID_POINTS - 1) liquidPath.moveTo(x, y) else liquidPath.lineTo(x, y)
        }
        liquidPath.close()

        val body: Shader = palette ?: liquidShader(base).also {
            shaderMatrix.setRotate(-flow * 360f, cx, cy)
            it.setLocalMatrix(shaderMatrix)
        }
        paint.style = Paint.Style.FILL
        paint.shader = body
        paint.alpha = (0.93f * alpha * 255f).toInt().coerceIn(0, 255)
        canvas.drawPath(liquidPath, paint)
        paint.shader = null

        // Droplets drifting around the ring at different speeds.
        for (j in LIQUID_DROPLET_SPEED.indices) {
            val angle = tau * (flow * LIQUID_DROPLET_SPEED[j] + LIQUID_DROPLET_OFFSET[j])
            val dropRadius = radius + band * LIQUID_DROPLET_RADIAL[j]
            val px = cx + cos(angle) * dropRadius
            val py = cy + sin(angle) * dropRadius
            val size = band * LIQUID_DROPLET_SIZE[j]
            val tint = colorAtAngle(angle * (180f / PI.toFloat()), base)
            val light = ColorUtils.blendARGB(tint, Color.WHITE, 0.7f)
            paint.color = ColorUtils.setAlphaComponent(tint, (0.28f * alpha * 255f).toInt().coerceIn(0, 255))
            canvas.drawCircle(px, py, size * 1.5f, paint)
            paint.color = ColorUtils.setAlphaComponent(light, (0.60f * alpha * 255f).toInt().coerceIn(0, 255))
            canvas.drawCircle(px, py, size * 0.9f, paint)
            paint.color = ColorUtils.setAlphaComponent(Color.WHITE, (0.95f * alpha * 255f).toInt().coerceIn(0, 255))
            canvas.drawCircle(px - size * 0.12f, py - size * 0.14f, size * 0.42f, paint)
        }

        // Specular glints sliding over the surface.
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = max(1f, band * 0.10f)
        val glintRadius = radius + band * 0.17f
        oval.set(cx - glintRadius, cy - glintRadius, cx + glintRadius, cy + glintRadius)
        for (k in LIQUID_GLINT_OFFSET.indices) {
            val start = (flow + LIQUID_GLINT_OFFSET[k]) * 360f - 17f
            paint.color = ColorUtils.setAlphaComponent(
                Color.WHITE, (LIQUID_GLINT_ALPHA[k] * 0.85f * alpha * 255f).toInt().coerceIn(0, 255))
            canvas.drawArc(oval, start, LIQUID_GLINT_SWEEP[k], false, paint)
        }
        if (motionStyle == RingStyle.SWEEP) drawSweepTrail(canvas, radius, colorAtAngle(-90f + t * 360f, base), alpha)
    }

    private companion object {
        const val BLINK_MIN_ALPHA = 0.12f
        // Light comes from the upper left of the screen.
        const val LIGHT_X = -0.507f
        const val LIGHT_Y = -0.862f
        const val LIQUID_POINTS = 140
        const val MAX_NESTED_RINGS = 4
        const val FROST_GRAIN_COUNT = 110
        val FROST_BLOOM_WIDTH = floatArrayOf(3.4f, 2.5f, 1.75f)
        val FROST_BLOOM_ALPHA = floatArrayOf(0.05f, 0.08f, 0.12f)
        val LIQUID_GLOW_WIDTH = floatArrayOf(3.2f, 2.2f, 1.5f)
        val LIQUID_GLOW_ALPHA = floatArrayOf(0.06f, 0.10f, 0.14f)
        val LIQUID_DROPLET_SPEED = floatArrayOf(1f, -2f, 3f)
        val LIQUID_DROPLET_OFFSET = floatArrayOf(0f, 0.33f, 0.66f)
        val LIQUID_DROPLET_SIZE = floatArrayOf(0.50f, 0.34f, 0.26f)
        val LIQUID_DROPLET_RADIAL = floatArrayOf(0f, 0.5f, -0.4f)
        val LIQUID_GLINT_OFFSET = floatArrayOf(0f, 0.5f)
        val LIQUID_GLINT_SWEEP = floatArrayOf(70f, 38f)
        val LIQUID_GLINT_ALPHA = floatArrayOf(0.8f, 0.5f)
    }

    private fun drawSweepTrail(canvas: Canvas, radius: Float, color: Int, alpha: Float) {
        val trailLength = 92f
        val headAngle = -90f + t * 360f
        val slices = 14
        val sliceSweep = trailLength / slices
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = when (visualStyle) {
            RingStyle.NEON -> thicknessPx * 0.82f
            RingStyle.SOFT -> thicknessPx * 1.12f
            RingStyle.TUNGSTEN -> max(1.2f, thicknessPx * 0.48f)
            RingStyle.ELECTRIC -> max(1.2f, thicknessPx * 0.52f)
            else -> thicknessPx
        }
        for (index in 0 until slices) {
            val progress = (index + 1f) / slices
            val trailAlpha = alpha * (0.035f + 0.965f * progress * progress)
            val trailColor = ColorUtils.blendARGB(color, Color.WHITE, 0.14f + 0.58f * progress)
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
            val slices = (blended.size * 8).coerceIn(24, 64)
            for (index in 0 until slices) {
                val position = index.toFloat() / slices * blended.size
                val colorIndex = floor(position).toInt()
                val fraction = position - colorIndex
                val from = blended[colorIndex % blended.size]
                val to = blended[(colorIndex + 1) % blended.size]
                val sliceColor = ColorUtils.blendARGB(from, to, fraction)
                val start = -90f + index * 360f / slices
                drawTungstenArc(canvas, radius, start, 360f / slices + 0.7f, sliceColor, alpha)
            }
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

