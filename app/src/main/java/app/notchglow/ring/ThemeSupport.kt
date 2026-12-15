package app.notchglow.ring

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.os.SystemClock
import kotlin.math.PI

/** Radius of the camera cutout in the 360x360 design sheets these themes were drawn on. */
internal const val DESIGN_CAM_R = 38f
internal const val TAU = (2.0 * PI).toFloat()

/**
 * Everything a themed effect needs. The renderers draw in "design units" (the coordinate
 * system of the original artwork, origin at the camera); [unit] converts design units to
 * pixels so the effect scales with the Cutout radius setting.
 */
internal class ThemeParams(
    val cx: Float,
    val cy: Float,
    val unit: Float,
    /** Resolved ring color. Only meaningful when [custom] is true. */
    val color: Int,
    /** True when the user explicitly picked this color; false keeps the theme's natural palette. */
    val custom: Boolean,
    /** Nested "Number of rings" setting (1..4). */
    val ringCount: Int,
    val ringColors: List<Int>,
    /** Colors selected for individual visual sections (used by animated themes). */
    val segmentColors: List<Int>,
    val segmentCount: Int,
    val blendSegments: Boolean,
    /** Ring-thickness setting turned into a distance multiplier (1.0 at the default 3 dp). */
    val spread: Float,
    /** True while the "Sweep" motion effect is active. */
    val sweep: Boolean
)

internal abstract class ThemeRenderer {
    private val startMs = SystemClock.uptimeMillis()
    private var lastMs = startMs
    protected var t = 0f
    protected var dt = 0f

    /** Furthest distance from the camera (design units) this theme can draw at. */
    abstract fun extent(p: ThemeParams): Float

    fun draw(canvas: Canvas, p: ThemeParams) {
        val now = SystemClock.uptimeMillis()
        t = (now - startMs) / 1000f
        dt = ((now - lastMs) / 1000f).coerceIn(0f, 0.05f)
        lastMs = now
        canvas.save()
        canvas.translate(p.cx, p.cy)
        canvas.scale(p.unit, p.unit)
        render(canvas, p)
        canvas.restore()
    }

    protected abstract fun render(canvas: Canvas, p: ThemeParams)
}

internal val ADD_MODE = PorterDuffXfermode(PorterDuff.Mode.ADD)

internal fun argb(r: Int, g: Int, b: Int, a: Float): Int =
    Color.argb((a * 255f).toInt().coerceIn(0, 255), r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))

internal fun mixColor(a: Int, b: Int, f: Float): Int {
    val k = f.coerceIn(0f, 1f)
    fun ch(x: Int, y: Int) = (x + (y - x) * k).toInt().coerceIn(0, 255)
    return Color.argb(
        ch(Color.alpha(a), Color.alpha(b)), ch(Color.red(a), Color.red(b)),
        ch(Color.green(a), Color.green(b)), ch(Color.blue(a), Color.blue(b))
    )
}

internal fun withAlphaF(color: Int, a: Float): Int =
    Color.argb((a * 255f).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

internal fun Paint.fill(color: Int) { style = Paint.Style.FILL; shader = null; this.color = color }

/**
 * Fill with a gradient/bitmap shader. On Android the paint color's alpha *modulates* the shader,
 * so the color must stay opaque; leaving it at 0 (as `fill(0)` did) makes the shape invisible.
 */
internal fun Paint.fillShader(s: Shader) {
    style = Paint.Style.FILL
    color = Color.BLACK
    shader = s
}

/** Shifts the hue of an opaque [rgb] and scales its saturation; used to recolor natural theme palettes. */
internal fun tintColor(rgb: Int, hueShift: Float, satScale: Float): Int {
    if (hueShift == 0f && satScale == 1f) return rgb
    val hsv = FloatArray(3)
    Color.colorToHSV(rgb or (0xFF shl 24), hsv)
    hsv[0] = ((hsv[0] + hueShift) % 360f + 360f) % 360f
    hsv[1] = (hsv[1] * satScale).coerceIn(0f, 1f)
    return Color.HSVToColor(hsv)
}
