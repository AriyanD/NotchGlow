package app.notchglow.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Horizontally scrolling gallery that makes its scrollability obvious:
 *  - the tiles fade out on every edge that still has hidden content,
 *  - small ‹ › buttons appear on those edges and scroll the row by about two tiles,
 *  - a thin scrollbar underneath shows the visible portion and the current position.
 * Everything hides itself when all tiles fit on screen. Works in both LTR and RTL layouts.
 */
@Composable
fun ScrollableGalleryRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val fadePx = with(density) { 40.dp.toPx() }
    val stepPx = with(density) { 240.dp.toPx() }
    val minThumbPx = with(density) { 28.dp.toPx() }

    // ScrollState.maxValue is Int.MAX_VALUE until the first layout pass.
    val overflow by remember { derivedStateOf { scrollState.maxValue in 1 until Int.MAX_VALUE } }
    val canGoStart by remember { derivedStateOf { overflow && scrollState.value > 0 } }
    val canGoEnd by remember { derivedStateOf { overflow && scrollState.value < scrollState.maxValue } }

    val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val thumbColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    // Offscreen layer so DstIn only erases the tiles, never the card behind them.
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val w = size.width
                        val h = size.height
                        val fade = minOf(fadePx, w / 3f)
                        // Physical left edge is the start edge in LTR and the end edge in RTL.
                        val fadeLeft = if (rtl) canGoEnd else canGoStart
                        val fadeRight = if (rtl) canGoStart else canGoEnd
                        if (fadeLeft) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0f to Color.Transparent, 1f to Color.Black,
                                    startX = 0f, endX = fade
                                ),
                                topLeft = Offset.Zero,
                                size = Size(fade, h),
                                blendMode = BlendMode.DstIn
                            )
                        }
                        if (fadeRight) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0f to Color.Black, 1f to Color.Transparent,
                                    startX = w - fade, endX = w
                                ),
                                topLeft = Offset(w - fade, 0f),
                                size = Size(fade, h),
                                blendMode = BlendMode.DstIn
                            )
                        }
                    }
                    .horizontalScroll(scrollState),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )

            // Alignment.CenterStart / CenterEnd follow the layout direction; scrolling by a negative
            // delta always moves toward the start edge, also in RTL.
            if (canGoStart) {
                GalleryArrow(
                    glyph = if (rtl) "›" else "‹",
                    label = "Scroll gallery back",
                    modifier = Modifier.align(Alignment.TopStart).padding(start = 2.dp, top = 30.dp)
                ) { scope.launch { scrollState.animateScrollBy(-stepPx) } }
            }
            if (canGoEnd) {
                GalleryArrow(
                    glyph = if (rtl) "‹" else "›",
                    label = "Scroll gallery forward",
                    modifier = Modifier.align(Alignment.TopEnd).padding(end = 2.dp, top = 30.dp)
                ) { scope.launch { scrollState.animateScrollBy(stepPx) } }
            }
        }

        // Scrollbar. The space is always reserved so the layout never jumps when it appears.
        Box(
            Modifier.fillMaxWidth().height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .drawBehind {
                    if (!overflow) return@drawBehind
                    drawRect(trackColor)
                    val maxScroll = scrollState.maxValue.toFloat()
                    val viewport = size.width
                    val thumb = (viewport * viewport / (viewport + maxScroll))
                        .coerceIn(minThumbPx, viewport)
                    val travel = viewport - thumb
                    val fraction = (scrollState.value / maxScroll).coerceIn(0f, 1f)
                    val left = if (rtl) travel * (1f - fraction) else travel * fraction
                    drawRoundRect(
                        color = thumbColor,
                        topLeft = Offset(left, 0f),
                        size = Size(thumb, size.height),
                        cornerRadius = CornerRadius(size.height / 2f)
                    )
                }
        )
    }
}

@Composable
private fun GalleryArrow(glyph: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(28.dp).clip(CircleShape)
            .background(Color(0xCC000000))
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(glyph, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}
