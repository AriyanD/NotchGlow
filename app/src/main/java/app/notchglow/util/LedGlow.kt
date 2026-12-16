package app.notchglow.util

import android.graphics.Color
import androidx.core.graphics.ColorUtils

/**
 * Colour maths shared by the drawing canvas and the on-screen LED matrix, so a lit cell looks the
 * same in both places: an opaque, saturated body with a white-hot core and a soft additive halo.
 *
 * Every stop returned here is fully opaque. The previous look built the cell out of translucent
 * layers, which let the dark background bleed through and turned every pixel into a muddy grey
 * version of the chosen colour.
 */
internal object LedGlow {
    /** Gradient stops of the cell body, from the hot core (0f) to the darker rim (1f). */
    val bodyStops = floatArrayOf(0f, 0.28f, 0.58f, 1f)

    /** Gradient stops of the halo that spills onto the background and the neighbouring cells. */
    val haloStops = floatArrayOf(0f, 0.55f, 0.82f, 1f)

    /**
     * The colour an LED actually emits: the hue the user picked is kept exactly, while a dark pick
     * is lifted toward full brightness so the cell still reads as a light source.
     */
    fun lit(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hsv[2] += (1f - hsv[2]) * 0.45f
        return Color.HSVToColor(255, hsv)
    }

    /** Opaque body colours: hot core, tinted middle, the chosen colour, slightly darker rim. */
    fun bodyColors(color: Int): IntArray {
        val base = lit(color)
        return intArrayOf(
            ColorUtils.blendARGB(base, Color.WHITE, 0.70f),
            ColorUtils.blendARGB(base, Color.WHITE, 0.30f),
            base,
            ColorUtils.blendARGB(base, Color.BLACK, 0.26f)
        )
    }

    /** Translucent halo colours, meant to be drawn with additive blending behind the cells. */
    fun haloColors(color: Int): IntArray {
        val base = lit(color)
        return intArrayOf(
            ColorUtils.setAlphaComponent(base, 92),
            ColorUtils.setAlphaComponent(base, 50),
            ColorUtils.setAlphaComponent(base, 15),
            ColorUtils.setAlphaComponent(base, 0)
        )
    }
}
