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
 *  - Earth is blue/green by default; an explicitly chosen color tints it.
 *  - "Number of rings" adds Mars, Jupiter and Saturn on orbits further out.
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
        Planet(88f, 15.5f, 0.42f, -0.94f, 24),
        Planet(114f, 10f, 0.30f, 2.4f, 16),
        Planet(142f, 19f, 0.20f, 4.6f, 12),
        Planet(170f, 14f, 0.14f, 1.0f, 10)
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

    // Planet look, in "base planet" coordinates (radius 15.5) so every planet scales alike.
    private val earthHalo: Shader = RadialGradient(
        0f, 0f, 30f, intArrayOf(argb(90, 200, 255, 0.55f), argb(90, 200, 255, 0f)),
        floatArrayOf(0.5f, 1f), Shader.TileMode.CLAMP
    )
    private val nightShade: Shader = RadialGradient(
        7f, 7f, 24f, intArrayOf(argb(2, 10, 30, 0f), argb(2, 10, 30, 0.12f), argb(2, 10, 30, 0.42f)),
        floatArrayOf(0.35f, 0.7f, 1f), Shader.TileMode.CLAMP
    )
    private val marsShader: Shader = sphere(Color.rgb(240, 150, 110), Color.rgb(210, 96, 58), Color.rgb(112, 42, 22))
    private val jupiterShader: Shader = sphere(Color.rgb(236, 208, 168), Color.rgb(201, 143, 90), Color.rgb(112, 74, 42))
    private val saturnShader: Shader = sphere(Color.rgb(246, 226, 172), Color.rgb(217, 183, 106), Color.rgb(128, 98, 44))
    private val planetHalos = HashMap<Int, Shader>()

    private var oceanKey = Int.MIN_VALUE
    private var oceanShader: Shader = sphere(Color.WHITE, Color.GRAY, Color.BLACK)
    private var landA = 0
    private var landB = 0
    private var rim = 0
    private var trailColor = 0

    private fun sphere(light: Int, mid: Int, dark: Int): Shader = RadialGradient(
        -5.4f, -5.4f, 24f, intArrayOf(light, mid, dark), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
    )

    override fun extent(p: ThemeParams): Float = 215f * p.spread.coerceAtLeast(1f) + 30f

    private fun applyPalette(p: ThemeParams) {
        val key = if (p.custom) (p.color or (0xFF shl 24)) else 0
        if (key == oceanKey) return
        oceanKey = key
        if (p.custom) {
            val c = p.color or (0xFF shl 24)
            oceanShader = sphere(mixColor(c, Color.WHITE, 0.5f), c, mixColor(c, Color.BLACK, 0.45f))
            landA = mixColor(c, Color.WHITE, 0.6f)
            landB = mixColor(c, Color.BLACK, 0.3f)
            rim = withAlphaF(mixColor(c, Color.WHITE, 0.65f), 0.65f)
            trailColor = c
        } else {
            oceanShader = sphere(Color.rgb(125, 211, 252), Color.rgb(56, 189, 248), Color.rgb(2, 132, 199))
            landA = Color.rgb(74, 222, 128)
            landB = Color.rgb(34, 197, 94)
            rim = argb(165, 232, 255, 0.65f)
            trailColor = Color.rgb(80, 185, 255)
        }
    }

    override fun render(canvas: Canvas, p: ThemeParams) {
        applyPalette(p)
        drawStars(canvas)
        paint.fill(0)
        paint.shader = nebula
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
        val tc = when (index) { 0 -> trailColor; 1 -> Color.rgb(255, 130, 90); 2 -> Color.rgb(255, 200, 140); else -> Color.rgb(250, 225, 150) }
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
        if (index == 0) drawMoon(canvas)
        val s = pl.radius / 15.5f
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
        val shader = planetHalos.getOrPut(color) {
            RadialGradient(0f, 0f, 30f, intArrayOf(withAlphaF(color, 0.45f), withAlphaF(color, 0f)),
                floatArrayOf(0.5f, 1f), Shader.TileMode.CLAMP)
        }
        paint.fill(0); paint.shader = shader
        canvas.drawCircle(0f, 0f, 30f, paint)
        paint.shader = null
    }

    private fun drawEarth(canvas: Canvas) {
        paint.fill(0); paint.shader = earthHalo
        canvas.drawCircle(0f, 0f, 30f, paint)
        paint.shader = oceanShader
        canvas.drawCircle(0f, 0f, 15.5f, paint)
        paint.shader = null

        canvas.save()
        path.rewind(); path.addCircle(0f, 0f, 15.5f, Path.Direction.CW)
        canvas.clipPath(path)
        val off = ((t * 2.2f) % 37.2f) - 18.6f
        fun land(cx: Float, cy: Float, rx: Float, ry: Float, rot: Float, color: Int) {
            paint.fill(color)
            canvas.save(); canvas.translate(cx, cy); canvas.rotate(rot * 180f / PI.toFloat())
            canvas.drawOval(-rx, -ry, rx, ry, paint); canvas.restore()
        }
        land(off - 3f, -4f, 6.8f, 4.8f, 0.4f, landA)
        land(off + 6f, 4f, 5.5f, 4.2f, -0.3f, landB)
        land(off - 18f, 2f, 5.2f, 4.0f, 0.2f, landA)
        land(-off * 0.5f, -6f, 7f, 1.8f, -0.2f, argb(255, 255, 255, 0.45f))
        land(off * 0.4f, 7f, 6f, 1.6f, 0.15f, argb(255, 255, 255, 0.45f))
        paint.fill(0); paint.shader = nightShade
        canvas.drawRect(-15.5f, -15.5f, 15.5f, 15.5f, paint)
        paint.shader = null
        canvas.restore()

        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1f; paint.color = rim
        canvas.drawCircle(0f, 0f, 15.2f, paint)
    }

    private fun drawMoon(canvas: Canvas) {
        paint.style = Paint.Style.STROKE; paint.shader = null; paint.strokeWidth = 0.8f
        paint.color = argb(200, 215, 240, 0.15f)
        canvas.drawCircle(0f, 0f, 28f, paint)
        val a = t * 2.1f
        val mx = cos(a) * 28f
        val my = sin(a) * 28f
        canvas.save(); canvas.translate(mx, my)
        paint.fill(0); paint.shader = moonShader
        canvas.drawCircle(0f, 0f, 5.2f, paint)
        paint.shader = null
        paint.fill(argb(90, 98, 115, 0.45f))
        canvas.drawCircle(-1.4f, -0.8f, 1.1f, paint)
        canvas.drawCircle(1.5f, 1.2f, 0.9f, paint)
        canvas.restore()
    }

    private fun drawMars(canvas: Canvas) {
        halo(canvas, Color.rgb(255, 140, 90))
        paint.fill(0); paint.shader = marsShader
        canvas.drawCircle(0f, 0f, 15.5f, paint)
        paint.shader = null
        canvas.save()
        path.rewind(); path.addCircle(0f, 0f, 15.5f, Path.Direction.CW); canvas.clipPath(path)
        paint.fill(argb(120, 50, 30, 0.35f)); canvas.drawOval(-9f + (t * 1.2f) % 18f - 4f, -3f, -2f + (t * 1.2f) % 18f - 4f, 3f, paint)
        paint.fill(argb(255, 240, 230, 0.7f)); canvas.drawOval(-6f, -15.5f, 6f, -11f, paint)
        canvas.restore()
    }

    private fun drawJupiter(canvas: Canvas) {
        halo(canvas, Color.rgb(255, 200, 140))
        paint.fill(0); paint.shader = jupiterShader
        canvas.drawCircle(0f, 0f, 15.5f, paint)
        paint.shader = null
        canvas.save()
        path.rewind(); path.addCircle(0f, 0f, 15.5f, Path.Direction.CW); canvas.clipPath(path)
        paint.fill(argb(181, 115, 63, 0.5f)); canvas.drawRect(-16f, -9f, 16f, -5.5f, paint)
        paint.fill(argb(240, 220, 185, 0.55f)); canvas.drawRect(-16f, -2.5f, 16f, 1f, paint)
        paint.fill(argb(168, 100, 58, 0.55f)); canvas.drawRect(-16f, 3.5f, 16f, 7f, paint)
        paint.fill(argb(184, 74, 42, 0.8f))
        val spot = ((t * 1.6f) % 40f) - 20f
        canvas.drawOval(spot - 2.4f, 4.2f, spot + 2.4f, 6.4f, paint)
        canvas.restore()
    }

    private fun drawSaturn(canvas: Canvas) {
        halo(canvas, Color.rgb(250, 225, 150))
        canvas.save()
        canvas.rotate(-20f)
        oval.set(-29f, -7.5f, 29f, 7.5f)
        paint.style = Paint.Style.STROKE; paint.shader = null
        // Back half of the rings, then the planet, then the front half.
        paint.strokeWidth = 3.4f; paint.color = argb(230, 200, 140, 0.55f)
        canvas.drawArc(oval, 180f, 180f, false, paint)
        paint.fill(0); paint.shader = saturnShader
        canvas.drawCircle(0f, 0f, 15.5f, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3.4f; paint.color = argb(240, 215, 160, 0.8f)
        canvas.drawArc(oval, 0f, 180f, false, paint)
        paint.strokeWidth = 1f; paint.color = argb(120, 90, 40, 0.5f)
        oval.set(-24f, -6.2f, 24f, 6.2f)
        canvas.drawArc(oval, 0f, 180f, false, paint)
        canvas.restore()
    }
}
