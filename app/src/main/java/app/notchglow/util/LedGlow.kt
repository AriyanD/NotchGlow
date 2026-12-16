package app.notchglow.util

import android.graphics.Color
import androidx.core.graphics.ColorUtils

/**
 * Colour maths shared by the drawing canvas and the on-screen LED matrix, so a lit cell looks the
 * same in both places: an opaque, saturated body with a softly lit diffuser and a wide additive
 * halo that lets the light of each pixel bleed into its neighbours.
 *
 * The body deliberately carries no white-hot core any more. A bright white dot in the middle of
 * every cell read as a glossy lamp or a highlight rather than light shining through a diffuser,
 * and on a dense design those dots turned the whole matrix into a field of white specks. Instead
 * the centre is lifted only slightly towards white, the base hue fills most of the cell, and the
 * rim sinks a little so neighbouring cells stay separated by a soft seam.
 *
 * Every stop returned here is fully opaque (body) or a pure tint of the chosen hue (halo), so the
 * additive halo never greys out the background.
 */
internal object LedGlow {
    /** Gradient stops of the cell body, from the gently lit centre (0f) to the deeper rim (1f). */
    val bodyStops = floatArrayOf(0f, 0.45f, 0.78f, 1f)

    /**
     * Gradient stops of the halo. The falloff is spread over a radius well beyond the cell itself
     * and eased out with six stops, so overlapping halos blend into one soft cloud of light instead
     * of a hard ring around every pixel.
     */
    val haloStops = floatArrayOf(0f, 0.30f, 0.50f, 0.70f, 0.87f, 1f)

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

    /** Opaque body colours: softly lit centre, almost pure base hue, slightly deeper rim. */
    fun bodyColors(color: Int): IntArray {
        val base = lit(color)
        return intArrayOf(
            ColorUtils.blendARGB(base, Color.WHITE, 0.09f),
            ColorUtils.blendARGB(base, Color.WHITE, 0.035f),
            base,
            ColorUtils.blendARGB(base, Color.BLACK, 0.10f)
        )
    }

    /** Translucent halo colours, meant to be drawn with additive blending behind the cells. */
    fun haloColors(color: Int): IntArray {
        val base = lit(color)
        return intArrayOf(
            ColorUtils.setAlphaComponent(base, 61),
            ColorUtils.setAlphaComponent(base, 46),
            ColorUtils.setAlphaComponent(base, 32),
            ColorUtils.setAlphaComponent(base, 18),
            ColorUtils.setAlphaComponent(base, 7),
            ColorUtils.setAlphaComponent(base, 0)
        )
    }
}
