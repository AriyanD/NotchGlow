package app.notchglow.ring

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import java.util.Random
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Poop: five lumpy brown pieces (with corn kernels and wet spots) wrap the camera, green
 * stink waves rise off them, and flies circle around and sometimes land on the pieces.
 * The palette is deliberately fixed (bright browns so it reads on a black screen); this theme ignores the chosen ring color.
 */
internal class PoopRenderer : ThemeRenderer() {
    private class Mark(val u: Float, val v: Float, val rx: Float, val ry: Float, val dark: Boolean)
    private class Corn(val u: Float, val v: Float, val size: Float, val rot: Float)
    private class Piece(
        val start: Float, val span: Float, val midR: Float, val halfW: Float, val tilt: Float,
        val flareEnd: Float = 0f, val droopEnd: Float = 0f, val pullXEnd: Float = 0f,
        val sCurve: Boolean = false, val roundStart: Boolean = false, val roundEnd: Boolean = false,
        val organic: Boolean = false, val mirror: Boolean = false, val phase: Float,
        val shade: IntArray, val corns: List<Corn>, val marks: List<Mark>
    )
    private class LandTarget(val piece: Int, val u: Float, val v: Float, val offset: Float)
    private class Fly(val baseR: Float, val speed: Float, val angle: Float, val freq: Float, val amp: Float,
                      val size: Float, val land: LandTarget?) {
        val tx = FloatArray(14); val ty = FloatArray(14); var n = 0
    }

    private val pieces = listOf(
        Piece(-0.55f, 1.68f, 51f, 11.2f, 1.5f, droopEnd = 32f, pullXEnd = 24f, sCurve = true, roundEnd = true,
            organic = true, phase = 0f, shade = shade("#6E3A16", "#B26B34", "#D98B4A", "#955320"),
            corns = listOf(Corn(0.24f, -0.18f, 3.4f, 0.4f), Corn(0.68f, 0.16f, 3.8f, -0.6f)),
            marks = listOf(Mark(0.12f, 0.10f, 4.5f, 2.2f, true), Mark(0.27f, -0.25f, 6f, 2.8f, false),
                Mark(0.48f, -0.05f, 7.2f, 3.2f, true), Mark(0.71f, 0.28f, 5.5f, 2.5f, false))),
        Piece(1.38f, 1.68f, 53f, 9.4f, -2.4f, roundStart = true, phase = 1.4f,
            shade = shade("#683614", "#A8622E", "#CF8444", "#8C4D1E"), corns = emptyList(),
            marks = listOf(Mark(0.24f, -0.16f, 4f, 2f, true), Mark(0.58f, 0.22f, 5.2f, 2.4f, false))),
        Piece(2.74f, 1.74f, 52f, 12.2f, -5.2f, organic = true, phase = 2.6f,
            shade = shade("#743F1A", "#BB7238", "#E3944F", "#9C5924"),
            corns = listOf(Corn(0.32f, -0.14f, 3.4f, 0.9f), Corn(0.72f, 0.20f, 4f, -0.4f)),
            marks = listOf(Mark(0.15f, 0.24f, 5.5f, 2.6f, true), Mark(0.34f, -0.22f, 6.8f, 3f, false),
                Mark(0.63f, 0.05f, 6.2f, 2.9f, true))),
        Piece(4.19f, 1.05f, 62f, 8.8f, 3.5f, flareEnd = 8f, mirror = true, phase = 3.9f,
            shade = shade("#6A3815", "#AF6A33", "#D68947", "#92501F"),
            corns = listOf(Corn(0.52f, 0.14f, 3.5f, 0.8f)),
            marks = listOf(Mark(0.80f, -0.22f, 4.2f, 2f, false), Mark(0.50f, 0.12f, 5.6f, 2.4f, true))),
        Piece(4.90f, 1.32f, 52f, 10.2f, -1.2f, phase = 5.1f,
            shade = shade("#703C18", "#B46C35", "#DC8D4C", "#97551F"),
            corns = listOf(Corn(0.56f, -0.16f, 3.6f, 0.5f)),
            marks = listOf(Mark(0.14f, 0.18f, 4.8f, 2.3f, true), Mark(0.41f, -0.12f, 6.4f, 2.7f, false)))
    )

    private val flies = listOf(
        Fly(102f, 1.45f, 0.2f, 4.2f, 11f, 1.0f, null),
        Fly(112f, -1.10f, 2.1f, 3.6f, 12f, 0.94f, LandTarget(0, 0.52f, 0.05f, 0f)),
        Fly(96f, 1.75f, 3.9f, 5.1f, 9f, 0.86f, null),
        Fly(120f, -0.95f, 5.0f, 3.1f, 14f, 1.02f, LandTarget(2, 0.46f, -0.10f, 4.2f)),
        Fly(108f, 1.30f, 1.4f, 4.7f, 10f, 0.88f, null)
    )
    private val wispAngle = FloatArray(7) { it / 7f * TAU + 0.25f }
    private val wispPhase = FloatArray(7) { it * 0.95f }
    private val wispSpeed = FloatArray(7) { 0.15f + (it % 3) * 0.04f }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val noisePaint = Paint().apply { shader = noiseShader() }
    private val outer = Path()
    private val body = Path()
    private val tmp = FloatArray(5)
    private val tmp2 = FloatArray(5)
    private val xs = FloatArray(STEPS + 1)
    private val ys = FloatArray(STEPS + 1)
    private val ix = FloatArray(STEPS + 1)
    private val iy = FloatArray(STEPS + 1)

    private val glow: Shader = RadialGradient(
        0f, 0f, 120f, intArrayOf(argb(150, 95, 40, 0f), argb(150, 95, 40, 0f), argb(160, 100, 40, 0.30f), argb(0, 0, 0, 0f)),
        floatArrayOf(0f, 0.317f, 0.67f, 1f), Shader.TileMode.CLAMP
    )
    private val markDark: Shader = RadialGradient(0f, 0f, 1f, argb(60, 28, 10, 0.34f), argb(60, 28, 10, 0f), Shader.TileMode.CLAMP)
    private val markLight: Shader = RadialGradient(0f, 0f, 1f, argb(255, 190, 130, 0.32f), argb(255, 190, 130, 0f), Shader.TileMode.CLAMP)
    private val wet: Shader = RadialGradient(
        0f, 0f, 13f, intArrayOf(argb(85, 42, 14, 0.55f), argb(120, 64, 24, 0.35f), argb(120, 64, 24, 0f)),
        floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
    )
    private val kernel: Shader = RadialGradient(
        -0.3f, -0.3f, 1.4f, intArrayOf(Color.rgb(255, 241, 153), Color.rgb(245, 197, 39), Color.rgb(196, 131, 11)),
        floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
    )
    private val kernelPath = Path().apply {
        moveTo(-0.75f, -0.6f); quadTo(0f, -0.95f, 0.75f, -0.6f); quadTo(0.95f, 0f, 0.6f, 0.75f)
        quadTo(0f, 0.9f, -0.6f, 0.75f); quadTo(-0.95f, 0f, -0.75f, -0.6f); close()
    }
    private val wingL = Path().apply {
        moveTo(0f, 0f); quadTo(-2.5f, -3.6f, -7.2f, -3.2f); quadTo(-8.6f, -1.6f, -6.8f, -0.3f); quadTo(-3.2f, 0.2f, 0f, 0f); close()
    }
    private val wingR = Path().apply {
        moveTo(0f, 0f); quadTo(-2.5f, 3.6f, -7.2f, 3.2f); quadTo(-8.6f, 1.6f, -6.8f, 0.3f); quadTo(-3.2f, -0.2f, 0f, 0f); close()
    }

    override fun extent(p: ThemeParams): Float = 160f

    private fun noiseShader(): Shader {
        val rnd = Random(3L)
        val px = IntArray(128 * 128)
        for (i in px.indices) {
            val r = rnd.nextFloat()
            px[i] = when {
                r < 0.34f -> argb(60, 28, 8, 0.06f + rnd.nextFloat() * 0.12f)
                r > 0.72f -> argb(240, 175, 115, 0.10f + rnd.nextFloat() * 0.18f)
                else -> 0
            }
        }
        return BitmapShader(Bitmap.createBitmap(px, 128, 128, Bitmap.Config.ARGB_8888), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    /** Point on a piece: out = x, y, angle, radius, half width. u runs along it, v across it (-1..1). */
    private fun point(pc: Piece, u: Float, v: Float, out: FloatArray) {
        val a = pc.start + u * pc.span
        val pulse = sin(t * 2f + pc.phase) * 1.1f
        val lump = if (pc.organic) sin(u * PI.toFloat() * 5f + pc.phase) * 1.35f + cos(u * PI.toFloat() * 8f - pc.phase * 1.7f) * 0.85f
        else sin(u * PI.toFloat() * 3f + pc.phase) * 0.5f
        val wiggle = if (pc.organic) sin(u * PI.toFloat() * 3.5f + pc.phase * 1.3f) * 2f + cos(u * PI.toFloat() * 6.2f - pc.phase) * 0.9f
        else sin(u * PI.toFloat() * 2f) * 1.2f
        val taper: Float = if (pc.roundEnd && u > 0.72f) {
            val k = (u - 0.72f) / 0.28f
            sin(0.72f * PI.toFloat()).pow(0.75f) * sqrt(max(0f, 1f - k * k))
        } else if (pc.roundStart && u < 0.28f) {
            val k = (0.28f - u) / 0.28f
            sin(0.28f * PI.toFloat()).pow(0.75f) * sqrt(max(0f, 1f - k * k))
        } else {
            // sin(PI.toFloat()) is slightly negative (-8.7e-8); pow(negative, 0.75) is NaN, which
            // used to poison the whole path of every piece that ends at u = 1 and make it vanish.
            sin(u * PI.toFloat()).coerceAtLeast(0f).pow(0.75f)
        }
        val halfW = pc.halfW * taper + if (taper > 0.12f) lump * 0.5f else 0f
        val flareEnd = if (pc.flareEnd != 0f) u.pow(2.2f) * pc.flareEnd else 0f
        val centerR = max(DESIGN_CAM_R + 9f, pc.midR + pulse + (u - 0.5f) * pc.tilt + wiggle + flareEnd)
        val r = centerR + v * halfW
        val sway = sin(t * 1.3f + pc.phase) * 2f
        var dx = 0f
        var dy = 0f
        if (pc.sCurve && u > 0.42f) {
            val k = (u - 0.42f) / 0.58f
            val sk = k * k * (3f - 2f * k)
            dx = sk * (pc.pullXEnd + sway)
            dy = sk * pc.droopEnd
        } else {
            if (pc.droopEnd != 0f) dy = u.pow(2.1f) * pc.droopEnd
            if (pc.pullXEnd != 0f) dx = u.pow(2.1f) * (pc.pullXEnd + sway)
        }
        var px = cos(a) * r + dx
        var py = sin(a) * r + dy
        if (pc.mirror) {
            val a0 = pc.start
            val a1 = pc.start + pc.span
            val r0 = pc.midR + pulse - 0.5f * pc.tilt
            val r1 = pc.midR + pulse + 0.5f * pc.tilt + pc.flareEnd
            val x0 = cos(a0) * r0; val y0 = sin(a0) * r0
            val x1 = cos(a1) * r1; val y1 = sin(a1) * r1
            val ddx = x1 - x0; val ddy = y1 - y0
            val len2 = ddx * ddx + ddy * ddy
            val tp = ((px - x0) * ddx + (py - y0) * ddy) / (if (len2 == 0f) 1f else len2)
            px = 2f * (x0 + tp * ddx) - px
            py = 2f * (y0 + tp * ddy) - py
        }
        out[0] = px; out[1] = py; out[2] = a; out[3] = r; out[4] = halfW
    }

    override fun render(canvas: Canvas, p: ThemeParams) {
        drawWisps(canvas)
        drawPieces(canvas)
        paint.fill(Color.rgb(13, 14, 18))
        canvas.drawCircle(0f, 0f, DESIGN_CAM_R + 1.5f, paint)
        paint.fill(Color.rgb(2, 2, 3))
        canvas.drawCircle(0f, 0f, DESIGN_CAM_R, paint)
        drawFlies(canvas)
    }

    private fun drawPieces(canvas: Canvas) {
        paint.fillShader(glow)
        canvas.drawCircle(0f, 0f, 120f, paint)
        paint.shader = null

        pieces.forEachIndexed { idx, pc ->
            for (i in 0..STEPS) {
                val u = i.toFloat() / STEPS
                point(pc, u, 1f, tmp); xs[i] = tmp[0]; ys[i] = tmp[1]
                point(pc, u, -1f, tmp); ix[i] = tmp[0]; iy[i] = tmp[1]
            }
            body.rewind()
            body.moveTo(xs[0], ys[0])
            for (i in 1..STEPS) body.lineTo(xs[i], ys[i])
            for (i in STEPS downTo 0) body.lineTo(ix[i], iy[i])
            body.close()

            point(pc, 0.5f, 0f, tmp)
            val s = pc.shade
            paint.fillShader(RadialGradient(tmp[0] - 3f, tmp[1] - 3f, pc.halfW * 2.2f,
                intArrayOf(s[2], s[1], s[3], s[0]), floatArrayOf(0f, 0.45f, 0.85f, 1f), Shader.TileMode.CLAMP))
            paint.setShadowLayer(10f, 0f, 2f, argb(10, 4, 1, 0.8f))
            canvas.drawPath(body, paint)
            paint.clearShadowLayer()
            paint.shader = null

            canvas.save()
            canvas.clipPath(body)
            canvas.drawRect(-190f, -190f, 190f, 190f, noisePaint)
            strokePaint.shader = null
            strokePaint.strokeWidth = 2f
            strokePaint.color = argb(70, 34, 12, 0.6f)
            canvas.drawPath(body, strokePaint)

            for (m in pc.marks) {
                point(pc, m.u, m.v, tmp)
                canvas.save()
                canvas.translate(tmp[0], tmp[1])
                canvas.rotate((tmp[2] + PI.toFloat() / 2f) * 180f / PI.toFloat())
                canvas.scale(m.rx, m.ry)
                paint.fillShader(if (m.dark) markDark else markLight)
                canvas.drawCircle(0f, 0f, 1f, paint)
                paint.shader = null
                canvas.restore()
            }

            val wetU = if (idx == 0) 0.14f else if (idx <= 3) 0.82f else -1f
            if (wetU >= 0f) {
                point(pc, wetU, 0f, tmp)
                canvas.save()
                canvas.translate(tmp[0], tmp[1])
                canvas.rotate((tmp[2] + PI.toFloat() / 2f) * 180f / PI.toFloat())
                paint.fillShader(wet)
                canvas.save(); canvas.rotate(0.15f * 180f / PI.toFloat())
                canvas.drawOval(-12.5f, -7.5f, 12.5f, 7.5f, paint)
                canvas.restore()
                paint.shader = null
                paint.fill(argb(255, 225, 185, 0.38f))
                canvas.save(); canvas.translate(-2.5f, -1.8f); canvas.rotate(-0.35f * 180f / PI.toFloat())
                canvas.drawOval(-3.6f, -1.3f, 3.6f, 1.3f, paint); canvas.restore()
                paint.fill(argb(255, 240, 215, 0.55f))
                canvas.drawCircle(1.8f, 1.4f, 1.1f, paint)
                canvas.restore()
            }

            for (c in pc.corns) {
                point(pc, c.u, c.v, tmp)
                drawKernel(canvas, tmp[0], tmp[1], tmp[2] + c.rot, c.size)
            }
            canvas.restore()
        }
    }

    private fun drawKernel(canvas: Canvas, x: Float, y: Float, angle: Float, size: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(angle * 180f / PI.toFloat())
        paint.fill(argb(32, 15, 5, 0.7f))
        canvas.drawOval(-size * 0.68f, -size * 0.56f, size * 0.68f, size * 0.56f, paint)
        val s = size * 0.52f
        canvas.scale(s, s)
        paint.fillShader(kernel)
        canvas.drawPath(kernelPath, paint)
        paint.shader = null
        paint.fill(argb(255, 255, 255, 0.65f))
        canvas.save(); canvas.translate(-0.25f, -0.28f); canvas.rotate(-0.5f * 180f / PI.toFloat())
        canvas.drawOval(-0.28f, -0.16f, 0.28f, 0.16f, paint); canvas.restore()
        canvas.restore()
    }

    private fun drawWisps(canvas: Canvas) {
        strokePaint.shader = null
        strokePaint.strokeWidth = 2.3f
        for (i in wispAngle.indices) {
            val life = (t * wispSpeed[i] + wispPhase[i]) % 1f
            val alpha = sin(life * PI.toFloat()) * 0.62f
            if (alpha <= 0.01f) continue
            val baseR = 76f + life * 36f
            val a = wispAngle[i] + sin(t * 1.4f + wispPhase[i]) * 0.08f
            canvas.save()
            canvas.translate(cos(a) * baseR, sin(a) * baseR)
            canvas.rotate((a + PI.toFloat() / 2f) * 180f / PI.toFloat())
            strokePaint.color = argb(110, 225, 50, alpha)
            outer.rewind()
            for (k in 0..14) {
                val frac = k / 14f
                val wy = (frac - 0.5f) * 20f
                val wx = sin(frac * PI.toFloat() * 2.5f - t * 3.8f + wispPhase[i]) * 4.2f
                if (k == 0) outer.moveTo(wx, wy) else outer.lineTo(wx, wy)
            }
            canvas.drawPath(outer, strokePaint)
            canvas.restore()
        }
    }

    private fun drawFlies(canvas: Canvas) {
        flies.forEachIndexed { idx, f ->
            val cur = f.angle + t * f.speed
            val r = f.baseR + sin(t * f.freq + idx) * f.amp
            var x = cos(cur) * r
            var y = sin(cur) * r
            val nextA = cur + 0.04f * sign(f.speed)
            val nextR = f.baseR + sin((t + 0.03f) * f.freq + idx) * f.amp
            var heading = atan2(sin(nextA) * nextR - y, cos(nextA) * nextR - x)
            var landed = false
            var lw = 0f
            val lt = f.land
            if (lt != null) {
                val cycle = (t + lt.offset) % 8.5f
                if (cycle < 3.4f) {
                    lw = if (cycle < 0.7f) cycle / 0.7f else if (cycle < 2.7f) 1f else 1f - (cycle - 2.7f) / 0.7f
                    lw = lw * lw * (3f - 2f * lw)
                    point(pieces[lt.piece], lt.u, lt.v, tmp2)
                    x = x * (1f - lw) + tmp2[0] * lw
                    y = y * (1f - lw) + tmp2[1] * lw
                    if (lw > 0.85f) { landed = true; heading = tmp2[2] + PI.toFloat() * 0.35f }
                }
            }
            if (!landed) {
                if (f.n == 14) { System.arraycopy(f.tx, 1, f.tx, 0, 13); System.arraycopy(f.ty, 1, f.ty, 0, 13); f.n = 13 }
                f.tx[f.n] = x; f.ty[f.n] = y; f.n++
            } else if (f.n > 0) {
                System.arraycopy(f.tx, 1, f.tx, 0, f.n - 1); System.arraycopy(f.ty, 1, f.ty, 0, f.n - 1); f.n--
            }
            if (f.n > 2) {
                strokePaint.strokeWidth = 1f
                for (i in 1 until f.n) {
                    strokePaint.color = argb(180, 185, 165, (i.toFloat() / f.n) * 0.22f * (1f - lw))
                    canvas.drawLine(f.tx[i - 1], f.ty[i - 1], f.tx[i], f.ty[i], strokePaint)
                }
            }
            drawFly(canvas, x, y, heading, f.size, landed, idx)
        }
    }

    private fun drawFly(canvas: Canvas, x: Float, y: Float, heading: Float, size: Float, landed: Boolean, idx: Int) {
        canvas.save()
        canvas.translate(x, y)
        canvas.rotate(heading * 180f / PI.toFloat())
        canvas.scale(size, size)
        val spread = if (landed) 0.25f else 0.58f + sin(t * 58f + idx * 2.1f) * 0.34f
        val deg = spread * 180f / PI.toFloat()
        for (side in 0..1) {
            canvas.save()
            canvas.translate(0.8f, 0f)
            canvas.rotate(if (side == 0) -deg else deg)
            paint.fill(argb(220, 235, 255, 0.62f))
            canvas.drawPath(if (side == 0) wingL else wingR, paint)
            strokePaint.strokeWidth = 0.6f
            strokePaint.color = argb(255, 255, 255, 0.35f)
            canvas.drawPath(if (side == 0) wingL else wingR, strokePaint)
            canvas.restore()
        }
        paint.fill(Color.rgb(78, 82, 92)); canvas.drawOval(-6.1f, -2.4f, 1.1f, 2.4f, paint)
        paint.fill(Color.rgb(50, 52, 60)); canvas.drawOval(-0.7f, -2f, 3.7f, 2f, paint)
        paint.fill(Color.rgb(168, 50, 45))
        canvas.drawCircle(3.2f, -1.1f, 0.9f, paint)
        canvas.drawCircle(3.2f, 1.1f, 0.9f, paint)
        canvas.restore()
    }

    private companion object {
        const val STEPS = 42
        fun shade(vararg hex: String) = IntArray(hex.size) { Color.parseColor(hex[it]) }
    }
}
