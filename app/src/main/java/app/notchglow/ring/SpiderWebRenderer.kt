package app.notchglow.ring

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Spider web: a 12-spoke web around the camera with a silk thread hanging at the bottom. In an
 * 11.2 s hunting cycle a fly buzzes in, gets caught and struggles, the spider climbs up, crosses
 * the web, eats it, walks back and hangs from its thread again.
 *
 * The silk (spokes, rings, thread, vibration ripple) is pale blue-white until an app, contact or
 * default ring color is chosen; then it takes that color. Spider and fly keep their own colors.
 */
internal class SpiderWebRenderer : ThemeRenderer() {
    private class Spot(val a: Float, val r: Float)

    private val spots = arrayOf(
        Spot(-PI.toFloat() * 0.25f, 78f), Spot(PI.toFloat() * 0.85f, 76f), Spot(-PI.toFloat() * 0.72f, 84f),
        Spot(PI.toFloat() * 0.12f, 74f), Spot(-PI.toFloat() * 0.48f, 82f)
    )

    // Hunting-cycle state, recomputed each frame (kept as fields to avoid per-frame allocations).
    private var hangX = 0f; private var hangY = 0f
    private var trapX = 0f; private var trapY = 0f
    private var webShake = 0f
    private var flyVisible = false
    private var flyX = 0f; private var flyY = 0f; private var flyHeading = 0f
    private var flyScale = 1f; private var flyTrapped = false
    private var spiderX = 0f; private var spiderY = 0f; private var spiderHeading = 0f
    private var spiderLegSpeed = 6f; private var spiderEating = false
    private var posX = 0f; private var posY = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private var silk = Color.rgb(220, 230, 245)
    private var sectorColors: List<Int> = emptyList()

    override fun extent(p: ThemeParams): Float = 180f

    override fun render(canvas: Canvas, p: ThemeParams) {
        // Keep custom colors light enough to read as silk on a dark screen.
        silk = if (p.custom) mixColor(p.color or (0xFF shl 24), Color.WHITE, 0.2f) else Color.rgb(220, 230, 245)
        sectorColors = p.segmentColors
        updateCycle()
        drawWeb(canvas)
        drawThreadAndRipple(canvas)
        if (flyVisible) drawFly(canvas, flyX, flyY, flyHeading, flyScale * 1.38f, flyTrapped)
        drawSpider(canvas, spiderX, spiderY, spiderHeading, 1.42f, spiderLegSpeed, spiderEating)
    }

    // ------------------------------------------------------------ cycle logic

    private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k

    private fun shortestAngleDiff(from: Float, to: Float): Float {
        var d = (to - from) % TAU
        if (d > PI.toFloat()) d -= TAU
        if (d < -PI.toFloat()) d += TAU
        return d
    }

    private fun easeInOut(k: Float) = if (k < 0.5f) 2f * k * k else 1f - (-2f * k + 2f).pow(2) / 2f
    private fun easeOutCubic(k: Float) = 1f - (1f - k).pow(3)

    private fun flyFlight(p: Float, tx: Float, ty: Float, entryAngle: Float, dir: Float) {
        val ep = easeInOut(p)
        val orbitA = entryAngle + dir * (p * PI.toFloat() * 1.45f)
        val orbitR = lerp(225f, 96f, ep) + sin(p * PI.toFloat() * 3f) * 18f
        val blend = p.pow(2.2f)
        posX = lerp(cos(orbitA) * orbitR, tx, blend)
        posY = lerp(sin(orbitA) * orbitR, ty, blend)
    }

    private fun updateCycle() {
        val cycle = 11.2f
        val idx = floor(t / cycle).toInt()
        val ct = t % cycle

        val sway = sin(t * 1.4f) * 1.5f
        val dropY = 104f + 28f + sin(t * 1.8f) * 5f + sway
        hangX = sin(t * 1.5f) * 3f
        hangY = dropY
        val anchorX = 0f
        val anchorY = ANCHOR_R

        val spot = spots[idx % spots.size]
        trapX = cos(spot.a) * spot.r
        trapY = sin(spot.a) * spot.r
        val dir = if (idx % 2 == 0) 1f else -1f
        val entryAngle = spot.a - dir * PI.toFloat() * 1.45f

        flyVisible = false; flyX = trapX; flyY = trapY; flyHeading = 0f; flyScale = 1f; flyTrapped = false
        spiderX = hangX; spiderY = hangY; spiderHeading = PI.toFloat() / 2f
        spiderLegSpeed = 6f; spiderEating = false; webShake = 0f

        if (ct < 3.4f) {
            // Fly buzzes in from outside and loops towards the trap spot.
            val p = ct / 3.4f
            flyFlight(p, trapX, trapY, entryAngle, dir)
            flyX = posX; flyY = posY
            flyFlight(min(1f, p + 0.015f), trapX, trapY, entryAngle, dir)
            flyHeading = atan2(posY - flyY, posX - flyX)
            flyVisible = true
        } else if (ct < 4.4f) {
            // Trapped and struggling; the hanging spider turns upwards.
            val p = ct - 3.4f
            flyVisible = true; flyTrapped = true
            flyX = trapX + sin(t * 55f) * 1.8f * (1f - p * 0.2f)
            flyY = trapY + cos(t * 48f) * 1.8f * (1f - p * 0.2f)
            flyHeading = spot.a + PI.toFloat() * 0.5f + sin(t * 32f) * 0.25f
            webShake = sin(t * 42f) * 2.4f * exp(-p * 1.1f)
            val turnP = easeOutCubic(min(1f, p / 0.55f))
            spiderHeading = PI.toFloat() / 2f + shortestAngleDiff(PI.toFloat() / 2f, -PI.toFloat() / 2f) * turnP
            spiderLegSpeed = 12f
        } else if (ct < 6.4f) {
            flyVisible = true; flyTrapped = true
            flyX = trapX + sin(t * 60f) * 1.4f
            flyY = trapY + cos(t * 52f) * 1.4f
            flyHeading = spot.a + PI.toFloat() * 0.5f + sin(t * 35f) * 0.2f
            webShake = sin(t * 38f) * 1.3f
            if (ct < 5.05f) {
                // Up the thread.
                val p = easeInOut((ct - 4.4f) / 0.65f)
                spiderX = lerp(hangX, anchorX, p)
                spiderY = lerp(hangY, anchorY, p)
                spiderHeading = -PI.toFloat() / 2f
                spiderLegSpeed = 18f
            } else {
                // Across the web to the prey.
                val p = (ct - 5.05f) / 1.35f
                val ep = easeInOut(p)
                val dA = shortestAngleDiff(ANCHOR_A, spot.a)
                val curA = ANCHOR_A + dA * ep
                val curR = lerp(ANCHOR_R, spot.r, ep)
                spiderX = cos(curA) * curR
                spiderY = sin(curA) * curR
                val nep = easeInOut(min(1f, p + 0.03f))
                val nA = ANCHOR_A + dA * nep
                val nR = lerp(ANCHOR_R, spot.r, nep)
                spiderHeading = atan2(sin(nA) * nR - spiderY, cos(nA) * nR - spiderX)
                spiderLegSpeed = 20f
            }
        } else if (ct < 8.0f) {
            // Eating.
            val p = (ct - 6.4f) / 1.6f
            flyVisible = p < 0.92f; flyTrapped = true
            flyScale = max(0f, 1f - easeInOut(p))
            flyX = trapX; flyY = trapY
            flyHeading = spot.a + PI.toFloat() * 0.5f
            val dA = shortestAngleDiff(ANCHOR_A, spot.a)
            val ax = cos(ANCHOR_A + dA * 0.95f) * lerp(ANCHOR_R, spot.r, 0.95f)
            val ay = sin(ANCHOR_A + dA * 0.95f) * lerp(ANCHOR_R, spot.r, 0.95f)
            val approach = atan2(trapY - ay, trapX - ax)
            spiderX = trapX - cos(approach) * 5.5f + sin(t * 18f) * 0.7f
            spiderY = trapY - sin(approach) * 5.5f + cos(t * 18f) * 0.7f
            spiderHeading = approach + sin(t * 14f) * 0.08f
            spiderLegSpeed = 16f
            spiderEating = true
        } else if (ct < 10.4f) {
            if (ct < 9.45f) {
                // Back along the web.
                val p = (ct - 8.0f) / 1.45f
                val ep = easeInOut(p)
                val dA = shortestAngleDiff(spot.a, ANCHOR_A)
                val curA = spot.a + dA * ep
                val curR = lerp(spot.r, ANCHOR_R, ep)
                spiderX = cos(curA) * curR
                spiderY = sin(curA) * curR
                val nep = easeInOut(min(1f, p + 0.03f))
                val nA = spot.a + dA * nep
                val nR = lerp(spot.r, ANCHOR_R, nep)
                spiderHeading = atan2(sin(nA) * nR - spiderY, cos(nA) * nR - spiderX)
                spiderLegSpeed = 14f
            } else {
                // Down the thread.
                val p = easeInOut((ct - 9.45f) / 0.95f)
                spiderX = lerp(anchorX, hangX, p)
                spiderY = lerp(anchorY, hangY, p)
                spiderHeading = PI.toFloat() / 2f
                spiderLegSpeed = 12f
            }
        }
    }

    // ---------------------------------------------------------------- the web

    private fun drawWeb(canvas: Canvas) {
        paint.style = Paint.Style.STROKE
        paint.shader = null
        paint.strokeCap = Paint.Cap.BUTT

        // Radial spokes.
        for (i in 0 until SPOKES) {
            val a = i.toFloat() / SPOKES * TAU
            val outer = 108f + (i % 2) * 12f
            path.rewind()
            path.moveTo(cos(a) * DESIGN_CAM_R, sin(a) * DESIGN_CAM_R)
            path.lineTo(cos(a) * outer, sin(a) * outer)
            val color = sectorColors.getOrNull(i % sectorColors.size.coerceAtLeast(1)) ?: silk
            paint.strokeWidth = 1.6f
            paint.color = withAlphaF(color, 0.58f)
            canvas.drawPath(path, paint)
        }

        // Scalloped rings that shiver near the trapped fly.
        val radii = floatArrayOf(52f, 68f, 86f, 104f)
        for (ringIdx in radii.indices) {
            val r = radii[ringIdx]
            for (i in 0 until SPOKES) {
                val a0 = i.toFloat() / SPOKES * TAU
                val a1 = (i + 1f) / SPOKES * TAU
                val aMid = (a0 + a1) / 2f
                val midX = cos(aMid) * r
                val midY = sin(aMid) * r
                val dist = hypot(midX - trapX, midY - trapY)
                val localShake = webShake * max(0f, 1f - dist / 65f)
                val sag = r - 6f + sin(t * 1.6f + i + ringIdx) * 1.0f + localShake
                path.rewind()
                path.moveTo(cos(a0) * r, sin(a0) * r)
                path.quadTo(cos(aMid) * sag, sin(aMid) * sag, cos(a1) * r, sin(a1) * r)
                val color = sectorColors.getOrNull(i % sectorColors.size.coerceAtLeast(1)) ?: silk
                paint.strokeWidth = 1.45f
                paint.color = withAlphaF(color, 0.30f + ringIdx * 0.045f)
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun drawThreadAndRipple(canvas: Canvas) {
        paint.style = Paint.Style.STROKE
        paint.shader = null
        if (flyTrapped && webShake > 0.15f) {
            val rippleR = 8f + ((t * 42f) % 24f)
            val alpha = max(0f, 0.42f * (1f - (rippleR - 8f) / 24f))
            paint.strokeWidth = 1.25f
            paint.color = withAlphaF(silk, alpha)
            canvas.drawCircle(trapX, trapY, rippleR, paint)
        }
        paint.strokeWidth = 1.6f
        paint.color = withAlphaF(silk, 0.52f)
        canvas.drawLine(0f, 102f, hangX, hangY, paint)
    }

    // ------------------------------------------------------------- fly, spider

    private fun drawFly(canvas: Canvas, x: Float, y: Float, heading: Float, scale: Float, trapped: Boolean) {
        if (scale <= 0.02f) return
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(heading * DEG)
        canvas.scale(scale, scale)

        val buzz = sin(t * (if (trapped) 78f else 55f))
        for (side in floatArrayOf(-1f, 1f)) {
            canvas.save()
            canvas.translate(1.2f, side * 0.8f)
            canvas.rotate(side * (0.42f + buzz * 0.28f) * DEG)
            path.rewind()
            path.moveTo(0f, 0f)
            path.cubicTo(-2.2f, side * 1.1f, -6.2f, side * 3.8f, -7.2f, side * 1.9f)
            path.cubicTo(-7.8f, side * 0.5f, -4.2f, -side * 0.3f, 0f, 0f)
            paint.fill(argb(210, 228, 250, 0.55f))
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 0.6f
            paint.color = argb(241, 245, 249, 0.65f)
            canvas.drawPath(path, paint)
            canvas.restore()
        }

        paint.fill(Color.rgb(51, 65, 85))
        rect.set(-2.8f - 2.8f, -1.9f, -2.8f + 2.8f, 1.9f)
        canvas.drawOval(rect, paint)
        paint.fill(Color.rgb(30, 41, 59))
        canvas.drawCircle(0.4f, 0f, 1.7f, paint)
        paint.fill(Color.rgb(15, 23, 42))
        canvas.drawCircle(2.4f, 0f, 1.2f, paint)
        paint.fill(Color.rgb(220, 38, 38))
        canvas.drawCircle(2.9f, -0.7f, 0.55f, paint)
        canvas.drawCircle(2.9f, 0.7f, 0.55f, paint)
        canvas.restore()
    }

    private fun drawSpider(canvas: Canvas, x: Float, y: Float, heading: Float, scale: Float, legSpeed: Float, eating: Boolean) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(heading * DEG)
        canvas.scale(scale, scale)

        val body = Color.rgb(203, 213, 225)
        paint.style = Paint.Style.STROKE
        paint.shader = null
        paint.color = body
        paint.strokeWidth = 1.15f
        paint.strokeCap = Paint.Cap.ROUND
        path.rewind()
        for (side in floatArrayOf(-1f, 1f)) {
            for (l in 0 until 4) {
                val wiggle = sin(t * legSpeed + l * 1.4f + (if (side > 0f) 0f else PI.toFloat())) * (if (eating) 0.22f else 0.16f)
                val reach = if (eating && l == 0) -0.25f else 0f
                val a = (LEG_ANGLES[l] + wiggle + reach) * side
                val rootX = 1.2f
                val rootY = side * 1.1f
                val kneeX = rootX + cos(a) * 4.8f
                val kneeY = rootY + sin(a) * 4.8f
                val tipA = a + side * 0.28f
                path.moveTo(rootX, rootY)
                path.lineTo(kneeX, kneeY)
                path.lineTo(kneeX + cos(tipA) * 4.2f, kneeY + sin(tipA) * 4.2f)
            }
        }
        canvas.drawPath(path, paint)
        paint.strokeCap = Paint.Cap.BUTT

        paint.fill(body)
        rect.set(-2.8f - 3.8f, -2.9f, -2.8f + 3.8f, 2.9f)
        canvas.drawOval(rect, paint)
        canvas.drawCircle(1.8f, 0f, 2.1f, paint)
        canvas.restore()
    }

    private companion object {
        const val SPOKES = 12
        const val ANCHOR_A = (PI / 2.0).toFloat()
        const val ANCHOR_R = 104f
        const val DEG = (180.0 / PI).toFloat()
        val LEG_ANGLES = floatArrayOf(0.55f, 1.12f, 1.68f, 2.25f)
    }
}
