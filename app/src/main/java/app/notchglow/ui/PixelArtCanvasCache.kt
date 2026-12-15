package app.notchglow.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.ColorUtils

/**
 * Cached raster of the drawing canvas.
 *
 * Drawing the LED grid straight in a Compose [androidx.compose.foundation.Canvas] meant creating
 * a radial-gradient brush and several rounded rects for every lit cell on every redraw. On a dense
 * 100 × 100 design that is tens of thousands of draw operations per frame and made the screen
 * sluggish. Here the grid is painted once into a bitmap and, while painting with a finger, only the
 * cell that actually changed is repainted.
 */
internal class PixelArtCanvasCache {
    private var bitmap: Bitmap? = null
    private var image: ImageBitmap? = null
    private var width = 0
    private var height = 0
    private var rows = 0
    private var columns = 0
    private var colors: List<Int> = emptyList()
    private var density = 0f

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shaders = HashMap<Int, RadialGradient>(8)
    private val cellRect = RectF()
    private val glowRect = RectF()
    private val innerRect = RectF()

    private val backgroundColor = 0xFF18191B.toInt()
    private val emptyFillColor = 0xFF252629.toInt()
    private val emptyStrokeColor = 0xFF45474A.toInt()

    fun image(widthPx: Int, heightPx: Int, rows: Int, columns: Int, colors: List<Int>, density: Float): ImageBitmap? {
        if (widthPx <= 0 || heightPx <= 0 || rows <= 0 || columns <= 0) return null
        val target = bitmap
        if (target == null || widthPx != width || heightPx != height || rows != this.rows ||
            columns != this.columns || density != this.density
        ) {
            recreate(widthPx, heightPx, rows, columns, colors, density)
            return image
        }
        if (colors === this.colors) return image
        // Repaint only the cells that changed since the previous call (finger drag / tap).
        val changed = ArrayList<Int>(8)
        val limit = minOf(colors.size, this.colors.size)
        for (index in 0 until limit) {
            if (colors[index] != this.colors[index]) {
                changed.add(index)
                if (changed.size > 24) break
            }
        }
        if (changed.size > 24 || colors.size != this.colors.size) {
            fullDraw(colors)
        } else {
            val canvas = Canvas(target)
            val cellWidth = widthPx.toFloat() / columns
            val cellHeight = heightPx.toFloat() / rows
            val gap = minOf(3f * density, minOf(cellWidth, cellHeight) * 0.12f)
            val radius = minOf(4f * density, cellWidth * 0.18f)
            for (index in changed) {
                val row = index / columns
                val column = index % columns
                if (row !in 0 until rows || column !in 0 until columns) continue
                // Wipe the cell (and its faint glow) before repainting it so an erased pixel
                // cannot leave a halo behind.
                val left = column * cellWidth + gap
                val top = row * cellHeight + gap
                val margin = gap * 0.45f
                fillPaint.shader = null
                fillPaint.color = backgroundColor
                canvas.drawRect(left - margin, top - margin,
                    left + cellWidth - gap + margin, top + cellHeight - gap + margin, fillPaint)
                drawCell(canvas, column, row, colors[index], cellWidth, cellHeight, gap, radius)
            }
            this.colors = colors
        }
        return image
    }

    private fun recreate(widthPx: Int, heightPx: Int, rows: Int, columns: Int, colors: List<Int>, density: Float) {
        val old = bitmap
        bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        old?.recycle()
        width = widthPx
        height = heightPx
        this.rows = rows
        this.columns = columns
        this.density = density
        image = bitmap?.asImageBitmap()
        shaders.clear()
        fullDraw(colors)
    }

    private fun fullDraw(colors: List<Int>) {
        val target = bitmap ?: return
        val canvas = Canvas(target)
        canvas.drawColor(backgroundColor)
        val cellWidth = width.toFloat() / columns
        val cellHeight = height.toFloat() / rows
        val gap = minOf(3f * density, minOf(cellWidth, cellHeight) * 0.12f)
        val radius = minOf(4f * density, cellWidth * 0.18f)
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val index = row * columns + column
                drawCell(canvas, column, row, colors.getOrElse(index) { 0 }, cellWidth, cellHeight, gap, radius)
            }
        }
        this.colors = colors
    }

    private fun drawCell(canvas: Canvas, column: Int, row: Int, color: Int,
                         cellWidth: Float, cellHeight: Float, gap: Float, radius: Float) {
        val left = column * cellWidth + gap
        val top = row * cellHeight + gap
        val w = cellWidth - gap * 2f
        val h = cellHeight - gap * 2f
        cellRect.set(left, top, left + w, top + h)
        if (color == 0) {
            fillPaint.shader = null
            fillPaint.color = emptyFillColor
            canvas.drawRoundRect(cellRect, radius, radius, fillPaint)
            strokePaint.strokeWidth = 0.8f * density
            strokePaint.color = emptyStrokeColor
            canvas.drawRoundRect(cellRect, radius, radius, strokePaint)
            return
        }
        fillPaint.shader = null
        glowRect.set(cellRect)
        glowRect.inset(-gap * 0.35f, -gap * 0.35f)
        fillPaint.color = ColorUtils.setAlphaComponent(color, 41)
        canvas.drawRoundRect(glowRect, radius, radius, fillPaint)
        val shader = shaders.getOrPut(color) {
            RadialGradient(0f, 0f, maxOf(w, h) * 0.82f,
                intArrayOf(
                    ColorUtils.setAlphaComponent(Color.WHITE, 199),
                    ColorUtils.setAlphaComponent(color, 224),
                    ColorUtils.setAlphaComponent(color, 173)
                ),
                floatArrayOf(0f, 0.3f, 1f), Shader.TileMode.CLAMP)
        }
        fillPaint.shader = shader
        val centerX = left + w * 0.46f
        val centerY = top + h * 0.42f
        val save = canvas.save()
        canvas.translate(centerX, centerY)
        canvas.drawRoundRect(left - centerX, top - centerY, left + w - centerX, top + h - centerY,
            radius, radius, fillPaint)
        canvas.restoreToCount(save)
        fillPaint.shader = null
        strokePaint.strokeWidth = 0.7f * density
        strokePaint.color = ColorUtils.setAlphaComponent(Color.WHITE, 56)
        innerRect.set(left + gap, top + gap, left + w - gap, top + h - gap)
        canvas.drawRoundRect(innerRect, radius, radius, strokePaint)
    }
}
