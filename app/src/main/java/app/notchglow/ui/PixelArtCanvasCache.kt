package app.notchglow.ui

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import app.notchglow.util.LedGlow

/**
 * Cached raster of the drawing canvas.
 *
 * Drawing the LED grid straight in a Compose [androidx.compose.foundation.Canvas] meant creating
 * a radial-gradient brush and several rounded rects for every lit cell on every redraw. On a dense
 * 100 × 100 design that is tens of thousands of draw operations per frame and made the screen
 * sluggish. Here the grid is painted once into a bitmap and, while painting with a finger, only the
 * cells that actually changed are repainted.
 *
 * A lit cell is painted in three passes so that it reads as a diffused light instead of a grey
 * square: the dark empty cells first, then a wide additive halo (light spilling onto the
 * background and the neighbours), then the opaque LED body with a softly lit diffuser.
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
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = BlendMode.PLUS }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bodyShaders = HashMap<Int, RadialGradient>(8)
    private val haloShaders = HashMap<Int, RadialGradient>(8)
    private val cellRect = RectF()
    private val wipeRect = RectF()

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
        var minRow = rows
        var maxRow = -1
        var minColumn = columns
        var maxColumn = -1
        for (index in 0 until limit) {
            if (colors[index] != this.colors[index]) {
                changed.add(index)
                val row = index / columns
                val column = index % columns
                if (row < minRow) minRow = row
                if (row > maxRow) maxRow = row
                if (column < minColumn) minColumn = column
                if (column > maxColumn) maxColumn = column
                if (changed.size > 24) break
            }
        }
        if (colors.size != this.colors.size || changed.size > 24) {
            fullDraw(colors)
            return image
        }
        if (changed.isEmpty()) {
            this.colors = colors
            return image
        }
        // A lit cell spills light well past its own tile, so three rings around the changed cells
        // have to be repainted as well; otherwise an erased pixel would keep its halo.
        val fromRow = (minRow - 3).coerceAtLeast(0)
        val toRow = (maxRow + 3).coerceAtMost(rows - 1)
        val fromColumn = (minColumn - 3).coerceAtLeast(0)
        val toColumn = (maxColumn + 3).coerceAtMost(columns - 1)
        if ((toRow - fromRow + 1) * (toColumn - fromColumn + 1) > 400) {
            fullDraw(colors)
            return image
        }
        val canvas = Canvas(target)
        val cellWidth = widthPx.toFloat() / columns
        val cellHeight = heightPx.toFloat() / rows
        val gap = gapFor(cellWidth, cellHeight)
        val radius = radiusFor(cellWidth)
        // The halo reaches about one cell past the tile, so wiping the expanded block is enough.
        wipeRect.set(fromColumn * cellWidth, fromRow * cellHeight,
            (toColumn + 1) * cellWidth, (toRow + 1) * cellHeight)
        fillPaint.shader = null
        fillPaint.color = backgroundColor
        canvas.drawRect(wipeRect, fillPaint)
        val save = canvas.save()
        canvas.clipRect(wipeRect)
        for (row in fromRow..toRow) {
            for (column in fromColumn..toColumn) {
                drawEmptyCell(canvas, column, row, colors.getOrElse(row * columns + column) { 0 },
                    cellWidth, cellHeight, gap, radius)
            }
        }
        // Unchanged cells just outside the wiped block still spill halo into it, so their halos
        // are redrawn as well (clipped to the block) to avoid a dim band at the block's edge.
        val haloFromRow = (fromRow - 2).coerceAtLeast(0)
        val haloToRow = (toRow + 2).coerceAtMost(rows - 1)
        val haloFromColumn = (fromColumn - 2).coerceAtLeast(0)
        val haloToColumn = (toColumn + 2).coerceAtMost(columns - 1)
        for (row in haloFromRow..haloToRow) {
            for (column in haloFromColumn..haloToColumn) {
                drawHalo(canvas, column, row, colors.getOrElse(row * columns + column) { 0 },
                    cellWidth, cellHeight, gap)
            }
        }
        for (row in fromRow..toRow) {
            for (column in fromColumn..toColumn) {
                drawBody(canvas, column, row, colors.getOrElse(row * columns + column) { 0 },
                    cellWidth, cellHeight, gap, radius)
            }
        }
        canvas.restoreToCount(save)
        this.colors = colors
        return image
    }

    private fun gapFor(cellWidth: Float, cellHeight: Float): Float =
        minOf(3f * density, minOf(cellWidth, cellHeight) * 0.10f)

    private fun radiusFor(cellWidth: Float): Float = minOf(4f * density, cellWidth * 0.18f)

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
        bodyShaders.clear()
        haloShaders.clear()
        fullDraw(colors)
    }

    private fun fullDraw(colors: List<Int>) {
        val target = bitmap ?: return
        val canvas = Canvas(target)
        canvas.drawColor(backgroundColor)
        val cellWidth = width.toFloat() / columns
        val cellHeight = height.toFloat() / rows
        val gap = gapFor(cellWidth, cellHeight)
        val radius = radiusFor(cellWidth)
        // Pass 1: dark cells. Pass 2: additive halos, so the light spills over the grid instead of
        // being hidden underneath it. Pass 3: opaque LED bodies on top of everything.
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                drawEmptyCell(canvas, column, row, colors.getOrElse(row * columns + column) { 0 },
                    cellWidth, cellHeight, gap, radius)
            }
        }
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                drawHalo(canvas, column, row, colors.getOrElse(row * columns + column) { 0 },
                    cellWidth, cellHeight, gap)
            }
        }
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                drawBody(canvas, column, row, colors.getOrElse(row * columns + column) { 0 },
                    cellWidth, cellHeight, gap, radius)
            }
        }
        this.colors = colors
    }

    /** Unlit cell: a dark, recessed tile that only carries the grid structure. */
    private fun drawEmptyCell(canvas: Canvas, column: Int, row: Int, color: Int,
                              cellWidth: Float, cellHeight: Float, gap: Float, radius: Float) {
        if (color != 0) return
        val left = column * cellWidth + gap
        val top = row * cellHeight + gap
        cellRect.set(left, top, left + cellWidth - gap * 2f, top + cellHeight - gap * 2f)
        fillPaint.shader = null
        fillPaint.color = emptyFillColor
        canvas.drawRoundRect(cellRect, radius, radius, fillPaint)
        strokePaint.strokeWidth = 0.8f * density
        strokePaint.color = emptyStrokeColor
        canvas.drawRoundRect(cellRect, radius, radius, strokePaint)
    }

    /** Additive glow around a lit cell; drawn before the bodies so it only shows around them. */
    private fun drawHalo(canvas: Canvas, column: Int, row: Int, color: Int,
                         cellWidth: Float, cellHeight: Float, gap: Float) {
        if (color == 0) return
        val w = cellWidth - gap * 2f
        val h = cellHeight - gap * 2f
        // Same wide, soft falloff as the lock-screen matrix so the editor previews the real look.
        val radius = maxOf(cellWidth, cellHeight) * 1.55f
        haloPaint.shader = haloShaders.getOrPut(color) {
            RadialGradient(0f, 0f, radius, LedGlow.haloColors(color), LedGlow.haloStops, Shader.TileMode.CLAMP)
        }
        val centerX = column * cellWidth + cellWidth * 0.5f
        val centerY = row * cellHeight + cellHeight * 0.5f
        val save = canvas.save()
        canvas.translate(centerX, centerY)
        canvas.drawCircle(0f, 0f, radius, haloPaint)
        canvas.restoreToCount(save)
    }

    /** Opaque LED body: a softly lit diffuser, almost pure hue, with a slightly deeper rim. */
    private fun drawBody(canvas: Canvas, column: Int, row: Int, color: Int,
                         cellWidth: Float, cellHeight: Float, gap: Float, radius: Float) {
        if (color == 0) return
        val left = column * cellWidth + gap
        val top = row * cellHeight + gap
        val w = cellWidth - gap * 2f
        val h = cellHeight - gap * 2f
        cellRect.set(left, top, left + w, top + h)
        fillPaint.shader = bodyShaders.getOrPut(color) {
            RadialGradient(0f, 0f, maxOf(w, h) * 0.86f,
                LedGlow.bodyColors(color), LedGlow.bodyStops, Shader.TileMode.CLAMP)
        }
        val centerX = left + w * 0.5f
        val centerY = top + h * 0.5f
        val save = canvas.save()
        canvas.translate(centerX, centerY)
        canvas.drawRoundRect(left - centerX, top - centerY, left + w - centerX, top + h - centerY,
            radius, radius, fillPaint)
        canvas.restoreToCount(save)
        fillPaint.shader = null
    }
}
