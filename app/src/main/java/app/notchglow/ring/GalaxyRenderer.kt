package app.notchglow.ring

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.LinearGradient
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Galaxy: the camera is the Sun, a glowing Earth (with its Moon) orbits it among twinkling
 * stars, drifting dust and the odd shooting star.
 *  - Earth is a solid, bright blue/green ball by default; an explicitly chosen color recolors it
 *    (ocean in that color, continents in a shifted hue so it still reads as a planet).
 *  - "Number of rings" adds Mars, Jupiter and Saturn on orbits further out. They are drawn as
 *    solid, luminous balls (not just a trail) and are larger than in the first version.
 *  - Ring thickness pushes every orbit further from the Sun.
 */
internal class GalaxyRenderer : ThemeRenderer() {
    private class Star(val x: Float, val y: Float, val r: Float, val phase: Float, val speed: Float,
                       val sparkle: Boolean, val color: Int)
    private class Dust(val angle: Float, val offset: Float, val size: Float, val speed: Float, val alpha: Float)
    private class Meteor(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float,
                         var maxLife: Float, var length: Float, var active: Boolean)
    private class Planet(val orbit: Float, val radius: Float, val speed: Float, val phase: Float, val trail: Int)

    private val rnd = Random(20240607L)
    private val stars = Array(68) { i ->
        val a = rnd.nextFloat() * TAU
        val d = DESIGN_CAM_R + 10f + rnd.nextFloat() * 130f
        Star(
            cos(a) * d, sin(a) * d, 0.6f + rnd.nextFloat() * 1.5f, rnd.nextFloat() * TAU,
            1.0f + rnd.nextFloat() * 2.2f, i % 9 == 0,
            if (i % 5 == 0) Color.rgb(184, 216, 255) else if (i % 7 == 0) Color.rgb(255, 231, 196) else Color.WHITE
        )
    }
    private val dust = Array(30) {
        Dust(rnd.nextFloat() * TAU, (rnd.nextFloat() - 0.5f) * 26f, 0.8f + rnd.nextFloat() * 1.4f,
            0.08f + rnd.nextFloat() * 0.14f, 0.15f + rnd.nextFloat() * 0.35f)
    }
    private val meteors = Array(3) { Meteor(0f, 0f, 0f, 0f, 0f, 1f, 0f, false) }
    private var nextMeteorIn = 0.6f

    private val planets = arrayOf(
        Planet(90f, 19.5f, 0.42f, -0.94f, 24),
        Planet(124f, 14.5f, 0.30f, 2.4f, 16),
        Planet(160f, 23f, 0.20f, 4.6f, 12),
        Planet(198f, 16.5f, 0.14f, 1.0f, 10)
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val addPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = ADD_MODE }
    private val path = Path()
    private val oval = RectF()
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1f
        color = argb(125, 175, 255, 0.16f)
        pathEffect = DashPathEffect(floatArrayOf(4f, 6f), 0f)
    }

    // Shaders in design space, built once.
    private val nebula: Shader = RadialGradient(
        0f, 0f, 134f,
        intArrayOf(
            argb(30, 60, 140, 0f), argb(30, 60, 140, 0f), argb(56, 102, 214, 0.24f),
            argb(116, 62, 198, 0.16f), argb(42, 142, 204, 0.07f), argb(0, 0, 0, 0f)
        ),
        floatArrayOf(0f, 0.2687f, 0.469f, 0.663f, 0.856f, 1f), Shader.TileMode.CLAMP
    )
    private val sunGlow: Shader = RadialGradient(
        0f, 0f, DESIGN_CAM_R + 30f,
        intArrayOf(
            argb(255, 235, 120, 0.72f), argb(255, 235, 120, 0.72f), argb(255, 195, 55, 0.38f),
            argb(255, 145, 20, 0.12f), argb(0, 0, 0, 0f)
        ),
        floatArrayOf(0f, 0.529f, 0.68f, 0.85f, 1f), Shader.TileMode.CLAMP
    )
    private val moonShader: Shader = RadialGradient(
        -1.5f, -1.5f, 7f,
        intArrayOf(Color.rgb(245, 247, 250), Color.rgb(196, 203, 214), Color.rgb(104, 112, 128)),
        floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP
    )

    // Planet look, in "base planet" coordinates (radius BALL) so every planet scales alike.
    // Colors are deliberately light and saturated so the balls read well on a black screen.
    private val nightShade: Shader = RadialGradient(
        7f, 7f, 24f, intArrayOf(argb(10, 30, 70, 0f), argb(10, 30, 70, 0.08f), argb(10, 30, 70, 0.30f)),
        floatArrayOf(0.35f, 0.7f, 1f), Shader.TileMode.CLAMP
    )
    private val marsShader: Shader = sphere(Color.rgb(255, 196, 156), Color.rgb(244, 124, 84), Color.rgb(188, 76, 48))
    private val jupiterShader: Shader = sphere(Color.rgb(255, 238, 205), Color.rgb(236, 184, 126), Color.rgb(186, 126, 80))
    private val saturnShader: Shader = sphere(Color.rgb(255, 246, 206), Color.rgb(246, 216, 144), Color.rgb(204, 164, 96))
    private val planetHalos = HashMap<Int, Shader>()

    private var oceanKey = Int.MIN_VALUE
    private var oceanShader: Shader = sphere(Color.WHITE, Color.GRAY, Color.BLACK)
    private var landA = 0
    private var landB = 0
    private var rim = 0
    private var trailColor = 0
    private var earthHalo = 0

    private fun sphere(light: Int, mid: Int, dark: Int): Shader = RadialGradient(
        -5.4f, -5.4f, 24f, intArrayOf(light, mid, dark), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
    )

    override fun extent(p: ThemeParams): Float = 240f * p.spread.coerceAtLeast(1f) + 20f

    private fun hsv(h: Float, sat: Float, v: Float): Int =
        Color.HSVToColor(floatArrayOf(((h % 360f) + 360f) % 360f, sat.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))

    private fun applyPalette(p: ThemeParams) {
        val key = if (p.custom) (p.color or (0xFF shl 24)) else 0
        if (key == oceanKey) return
        oceanKey = key
        if (p.custom) {
            val c = p.color or (0xFF shl 24)
            val hv = FloatArray(3)
            Color.colorToHSV(c, hv)
            if (hv[1] < 0.15f) {
                // White / grey pick: keep it neutral but bright.
                oceanShader = sphere(Color.WHITE, mixColor(c, Color.WHITE, 0.55f), mixColor(c, Color.BLACK, 0.2f))
                landA = mixColor(c, Color.BLACK, 0.25f)
                landB = mixColor(c, Color.BLACK, 0.4f)
                rim = argb(255, 255, 255, 0.7f)
                trailColor = Color.WHITE
                earthHalo = Color.WHITE
            } else {
                val h = hv[0]
                val sMid = hv[1].coerceIn(0.55f, 0.95f)
                // Always light: value stays high no matter how dark the picked color is.
                oceanShader = sphere(hsv(h, sMid * 0.45f, 1f), hsv(h, sMid, 1f), hsv(h, sMid, 0.8f))
                // Continents sit 60 degrees down the wheel (blue -> green, like the default).
                landA = hsv(h - 60f, 0.6f, 1f)
                landB = hsv(h - 60f, 0.8f, 0.9f)
                rim = withAlphaF(hsv(h, 0.25f, 1f), 0.7f)
                trailColor = hsv(h, 0.6f, 1f)
                earthHalo = hsv(h, 0.5f, 1f)
            }
        } else {
            oceanShader = sphere(Color.rgb(160, 228, 255), Color.rgb(64, 190, 255), Color.rgb(24, 142, 232))
            landA = Color.rgb(104, 242, 150)
            landB = Color.rgb(56, 214, 112)
            rim = argb(190, 240, 255, 0.7f)
            trailColor = Color.rgb(80, 185, 255)
            earthHalo = Color.rgb(110, 210, 255)
        }
    }

    override fun render(canvas: Canvas, p: ThemeParams) {
        applyPalette(p)
        drawStars(canvas)
        paint.fillShader(nebula)
        canvas.drawCircle(0f, 0f, 134f, paint)
        paint.shader = null
        drawMeteors(canvas)
        drawSun(canvas)
        val count = p.ringCount.coerceIn(1, 4)
        drawDust(canvas, planets[0].orbit * p.spread)
        // Far planets first so nearer ones overlap them.
        for (i in count - 1 downTo 0) drawPlanet(canvas, i, p.spread)
    }

    private fun drawStars(canvas: Canvas) {
        for (s in stars) {
            val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * s.speed + s.phase))
            paint.fill(withAlphaF(s.color, tw))
            if (s.sparkle) {
                val l = s.r * 3.2f
                path.rewind()
                path.moveTo(s.x, s.y - l)
                path.quadTo(s.x, s.y, s.x + l, s.y)
                path.quadTo(s.x, s.y, s.x, s.y + l)
                path.quadTo(s.x, s.y, s.x - l, s.y)
                path.quadTo(s.x, s.y, s.x, s.y - l)
                canvas.drawPath(path, paint)
            } else canvas.drawCircle(s.x, s.y, s.r, paint)
        }
    }

    private fun drawDust(canvas: Canvas, orbit: Float) {
        for (d in dust) {
            val a = d.angle + t * d.speed
            val rr = orbit + d.offset
            paint.fill(argb(170, 210, 255, d.alpha))
            canvas.drawCircle(cos(a) * rr, sin(a) * rr, d.size, paint)
        }
    }

    private fun drawMeteors(canvas: Canvas) {
        nextMeteorIn -= dt
        if (nextMeteorIn <= 0f) {
            val m = meteors.firstOrNull { !it.active }
            if (m != null) {
                val start = rnd.nextFloat() * TAU
                val rs = 145f + rnd.nextFloat() * 25f
                val dir = start + PI.toFloat() * (0.68f + rnd.nextFloat() * 0.45f)
                val sp = 220f + rnd.nextFloat() * 110f
                m.x = cos(start) * rs; m.y = sin(start) * rs
                m.vx = cos(dir) * sp; m.vy = sin(dir) * sp
                m.life = 0f; m.maxLife = 0.55f + rnd.nextFloat() * 0.35f
                m.length = 34f + rnd.nextFloat() * 22f; m.active = true
            }
            nextMeteorIn = 1.6f + rnd.nextFloat() * 2.2f
        }
        for (m in meteors) {
            if (!m.active) continue
            m.life += dt
            if (m.life >= m.maxLife) { m.active = false; continue }
            m.x += m.vx * dt; m.y += m.vy * dt
            val a = sin(m.life / m.maxLife * PI.toFloat()) * 0.95f
            val sp = hypot(m.vx, m.vy)
            val tx = m.x - m.vx / sp * m.length
            val ty = m.y - m.vy / sp * m.length
            addPaint.style = Paint.Style.STROKE
            addPaint.color = Color.BLACK // opaque: the paint alpha would otherwise dim the gradient
            addPaint.strokeWidth = 2.2f
            addPaint.strokeCap = Paint.Cap.ROUND
            addPaint.shader = LinearGradient(
                m.x, m.y, tx, ty,
                intArrayOf(argb(255, 250, 220, a), argb(140, 210, 255, a * 0.65f), argb(80, 140, 255, 0f)),
                floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawLine(m.x, m.y, tx, ty, addPaint)
            addPaint.shader = null
            addPaint.style = Paint.Style.FILL
            addPaint.color = argb(255, 255, 240, a)
            canvas.drawCircle(m.x, m.y, 1.8f, addPaint)
        }
    }

    private fun drawSun(canvas: Canvas) {
        val pulse = 1f + sin(t * 2.4f) * 2.5f / (DESIGN_CAM_R + 30f)
        canvas.save()
        canvas.scale(pulse, pulse)
        addPaint.style = Paint.Style.FILL
        addPaint.color = Color.BLACK
        addPaint.shader = sunGlow
        canvas.drawCircle(0f, 0f, DESIGN_CAM_R + 30f, addPaint)
        addPaint.shader = null
        canvas.restore()
        paint.style = Paint.Style.STROKE
        paint.shader = null
        paint.strokeWidth = 2f
        paint.color = argb(255, 220, 100, 0.78f)
        canvas.drawCircle(0f, 0f, DESIGN_CAM_R + 1.2f, paint)
    }

    private fun drawPlanet(canvas: Canvas, index: Int, spread: Float) {
        val pl = planets[index]
        val orbit = pl.orbit * spread
        val angle = t * pl.speed + pl.phase
        val x = cos(angle) * orbit
        val y = sin(angle) * orbit

        // Faint orbit path, then a fading comet-like trail behind the planet.
        canvas.drawCircle(0f, 0f, orbit, dashPaint)
        val tc = when (index) { 0 -> trailColor; 1 -> Color.rgb(255, 150, 100); 2 -> Color.rgb(255, 215, 160); else -> Color.rgb(255, 235, 170) }
        paint.style = Paint.Style.STROKE
        paint.shader = null
        paint.strokeCap = Paint.Cap.ROUND
        oval.set(-orbit, -orbit, orbit, orbit)
        val trailLen = 0.85f
        for (i in 0 until pl.trail) {
            val f0 = i.toFloat() / pl.trail
            val a0 = angle - trailLen * (1f - f0)
            paint.strokeWidth = 2.5f * f0 + 0.2f
            paint.color = withAlphaF(tc, f0 * 0.32f)
            canvas.drawArc(oval, a0 * 180f / PI.toFloat(), trailLen / pl.trail * 180f / PI.toFloat() + 0.6f, false, paint)
        }
        paint.strokeCap = Paint.Cap.BUTT

        canvas.save()
        canvas.translate(x, y)
        val s = pl.radius / BALL
        if (index == 0) drawMoon(canvas, pl.radius)
        canvas.scale(s, s)
        when (index) {
            0 -> drawEarth(canvas)
            1 -> drawMars(canvas)
            2 -> drawJupiter(canvas)
            else -> drawSaturn(canvas)
        }
        canvas.restore()
    }

    private fun halo(canvas: Canvas, color: Int) {
        if (planetHalos.size > 16) planetHalos.clear()
        val shader = planetHalos.getOrPut(color) {
            RadialGradient(0f, 0f, 30f, intArrayOf(withAlphaF(color, 0.45f), withAlphaF(color, 0f)),
                floatArrayOf(0.5f, 1f), Shader.TileMode.CLAMP)
        }
        paint.fillShader(shader)
        canvas.drawCircle(0f, 0f, 30f, paint)
        paint.shader = null
    }

    /** Clip to the planet disc (base coordinates) while [block] paints its surface. */
    private inline fun onBall(canvas: Canvas, block: () -> Unit) {
        canvas.save()
        path.rewind(); path.addCircle(0f, 0f, BALL, Path.Direction.CW); canvas.clipPath(path)
        block()
        canvas.restore()
    }

    private fun blob(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, rot: Float, color: Int) {
        paint.fill(color)
        canvas.save(); canvas.translate(cx, cy); canvas.rotate(rot * 180f / PI.toFloat())
        canvas.drawOval(-rx, -ry, rx, ry, paint); canvas.restore()
    }

    /** Wraps a scrolling x into [-22, 22) so a surface feature re-enters just after leaving the disc. */
    private fun wrap(x: Float): Float {
        var v = (x + 22f) % 44f
        if (v < 0f) v += 44f
        return v - 22f
    }

    private fun drawEarth(canvas: Canvas) {
        halo(canvas, earthHalo)
        paint.fillShader(oceanShader)
        canvas.drawCircle(0f, 0f, BALL, paint)
        paint.shader = null

        onBall(canvas) {
            val sx = t * 2.2f
            // Four continents spread over one full turn, so there is always green in view.
            blob(canvas, wrap(-3f + sx), -4f, 6.8f, 4.8f, 0.4f, landA)
            blob(canvas, wrap(6f + sx), 4f, 5.5f, 4.2f, -0.3f, landB)
            blob(canvas, wrap(-18f + sx), 2f, 5.2f, 4.0f, 0.2f, landA)
            blob(canvas, wrap(14f + sx), -2f, 4.6f, 3.6f, 0.5f, landB)
            val cl = argb(255, 255, 255, 0.5f)
            blob(canvas, wrap(-6f - sx * 0.5f), -7f, 7f, 1.8f, -0.2f, cl)
            blob(canvas, wrap(4f - sx * 0.4f), 8f, 6f, 1.6f, 0.15f, cl)
            paint.fillShader(nightShade)
            canvas.drawRect(-BALL, -BALL, BALL, BALL, paint)
            paint.shader = null
        }

        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1f; paint.color = rim
        canvas.drawCircle(0f, 0f, BALL - 0.3f, paint)
    }

    private fun drawMoon(canvas: Canvas, earthRadius: Float) {
        val orbit = earthRadius + 12f
        paint.style = Paint.Style.STROKE; paint.shader = null; paint.strokeWidth = 0.8f
        paint.color = argb(200, 215, 240, 0.2f)
        canvas.drawCircle(0f, 0f, orbit, paint)
        val a = t * 2.1f
        canvas.save(); canvas.translate(cos(a) * orbit, sin(a) * orbit)
        paint.fillShader(moonShader)
        canvas.drawCircle(0f, 0f, 5.6f, paint)
        paint.shader = null
        paint.fill(argb(90, 98, 115, 0.45f))
        canvas.drawCircle(-1.4f, -0.8f, 1.1f, paint)
        canvas.drawCircle(1.5f, 1.2f, 0.9f, paint)
        canvas.restore()
    }

    private fun drawMars(canvas: Canvas) {
        halo(canvas, Color.rgb(255, 140, 90))
        paint.fillShader(marsShader)
        canvas.drawCircle(0f, 0f, BALL, paint)
        paint.shader = null
        onBall(canvas) {
            val sx = wrap(t * 1.2f - 6f)
            blob(canvas, sx, -2f, 6.5f, 3.2f, 0.2f, argb(168, 62, 36, 0.5f))
            blob(canvas, wrap(sx + 17f), 5f, 4.5f, 2.4f, -0.2f, argb(168, 62, 36, 0.4f))
            paint.fill(argb(255, 245, 238, 0.85f)); canvas.drawOval(-6.5f, -15.5f, 6.5f, -11f, paint)
            paint.fill(argb(255, 245, 238, 0.6f)); canvas.drawOval(-4.5f, 12.5f, 4.5f, 15.5f, paint)
        }
    }

    private fun drawJupiter(canvas: Canvas) {
        halo(canvas, Color.rgb(255, 205, 145))
        paint.fillShader(jupiterShader)
        canvas.drawCircle(0f, 0f, BALL, paint)
        paint.shader = null
        onBall(canvas) {
            paint.fill(argb(222, 150, 96, 0.6f)); canvas.drawRect(-16f, -13f, 16f, -11f, paint)
            paint.fill(argb(205, 128, 78, 0.7f)); canvas.drawRect(-16f, -9f, 16f, -5.5f, paint)
            paint.fill(argb(255, 242, 220, 0.65f)); canvas.drawRect(-16f, -2.5f, 16f, 1f, paint)
            paint.fill(argb(198, 118, 72, 0.7f)); canvas.drawRect(-16f, 3.5f, 16f, 7f, paint)
            paint.fill(argb(226, 160, 108, 0.55f)); canvas.drawRect(-16f, 10f, 16f, 12.5f, paint)
            val spot = wrap(t * 1.6f - 6f)
            paint.fill(argb(232, 88, 52, 0.95f))
            canvas.drawOval(spot - 3.2f, 3.8f, spot + 3.2f, 6.8f, paint)
        }
    }

    private fun drawSaturn(canvas: Canvas) {
        halo(canvas, Color.rgb(255, 232, 160))
        canvas.save()
        canvas.rotate(-20f)
        // Back half of the rings (above the planet), then the ball, then the front half.
        saturnRings(canvas, 180f)
        paint.fillShader(saturnShader)
        canvas.drawCircle(0f, 0f, BALL, paint)
        paint.shader = null
        onBall(canvas) {
            paint.fill(argb(214, 168, 96, 0.4f)); canvas.drawRect(-16f, -7f, 16f, -4.5f, paint)
            paint.fill(argb(255, 240, 200, 0.4f)); canvas.drawRect(-16f, 0f, 16f, 2.5f, paint)
            paint.fill(argb(206, 156, 90, 0.4f)); canvas.drawRect(-16f, 6f, 16f, 8.5f, paint)
        }
        saturnRings(canvas, 0f)
        canvas.restore()
    }

    /** One half of Saturn's rings: [startAngle] 180 = far side (top), 0 = near side (bottom). */
    private fun saturnRings(canvas: Canvas, startAngle: Float) {
        paint.style = Paint.Style.STROKE; paint.shader = null
        oval.set(-31f, -8.4f, 31f, 8.4f)
        paint.strokeWidth = 3.4f; paint.color = argb(246, 212, 140, if (startAngle == 0f) 0.95f else 0.7f)
        canvas.drawArc(oval, startAngle, 180f, false, paint)
        oval.set(-24f, -6.4f, 24f, 6.4f)
        paint.strokeWidth = 3.2f; paint.color = argb(255, 236, 184, if (startAngle == 0f) 1f else 0.78f)
        canvas.drawArc(oval, startAngle, 180f, false, paint)
        oval.set(-27.5f, -7.4f, 27.5f, 7.4f) // thin dark gap between the two bands
        paint.strokeWidth = 0.8f; paint.color = argb(120, 80, 30, 0.45f)
        canvas.drawArc(oval, startAngle, 180f, false, paint)
    }

    private companion object {
        const val BALL = 15.5f
    }
}
