package app.notchglow.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF0F0F0F)
private val Graphite = Color(0xFF202020)
private val Lime = Color(0xFF5DD62C)
private val Leaf = Color(0xFF337418)
private val Paper = Color(0xFFF8F8F8)

internal val StudioColors = darkColorScheme(
    primary = Lime, onPrimary = Ink, surfaceTint = Lime, inversePrimary = Leaf,
    primaryContainer = Leaf, onPrimaryContainer = Paper,
    secondary = Lime, onSecondary = Ink,
    secondaryContainer = Color(0xFF28431F), onSecondaryContainer = Paper,
    tertiary = Color(0xFFFFA65C), onTertiary = Color(0xFF3A1900),
    background = Ink, onBackground = Paper, surface = Graphite, onSurface = Paper,
    surfaceVariant = Color(0xFF303030), onSurfaceVariant = Color(0xFFC2C6BF),
    surfaceContainerLowest = Ink, surfaceContainerLow = Color(0xFF191919),
    surfaceContainer = Graphite, surfaceContainerHigh = Color(0xFF292929),
    surfaceContainerHighest = Color(0xFF353535), surfaceDim = Ink, surfaceBright = Color(0xFF383838),
    inverseSurface = Paper, inverseOnSurface = Ink,
    outline = Color(0xFF80867C), outlineVariant = Color(0xFF40443D)
)
internal val ControlShape = RoundedCornerShape(10.dp)
internal val ActiveBrush = Brush.linearGradient(listOf(Color(0xFF78E34C), Lime))
internal val SelectedBrush = Brush.linearGradient(listOf(Color(0xFF294820), Color(0xFF1C3018)))
private val Frost = Brush.verticalGradient(listOf(Color(0xF1E1EEDA), Color(0xE8B7D5AB)))

@Composable
internal fun StudioTitle(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.semantics { heading() }, fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.headlineMedium, letterSpacing = (-0.8).sp)
}

internal enum class RingPanel(val title: String) { LOOK("Style"), FIT("Size & fit"), APPS("Apps") }

@Composable
internal fun PanelSelector(current: RingPanel, onChange: (RingPanel) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup().background(StudioColors.surface, RoundedCornerShape(14.dp)).padding(4.dp)) {
        RingPanel.entries.forEach { panel ->
            val active = panel == current
            Box(Modifier.weight(1f).clip(ControlShape)
                .then(if (active) Modifier.background(ActiveBrush) else Modifier)
                .selectable(active, role = Role.Tab) { onChange(panel) }
                .heightIn(min = 48.dp).padding(3.dp), contentAlignment = Alignment.Center) {
                Text(panel.title, color = if (active) StudioColors.onPrimary else StudioColors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
    }
}

// The parent owns one 48dp toggleable target and the accessibility state.
@Composable
internal fun StudioSwitch(checked: Boolean, enabled: Boolean) {
    val fraction by animateFloatAsState(if (checked) 1f else 0f, label = "Switch position")
    val track = RoundedCornerShape(8.dp)
    Box(Modifier.size(46.dp, 26.dp).alpha(if (enabled) 1f else .46f).clip(track)
        .then(if (checked) Modifier.background(ActiveBrush) else Modifier.background(StudioColors.surfaceVariant))
        .border(1.dp, if (checked) StudioColors.primary else StudioColors.outline, track).padding(4.dp)) {
        Box(Modifier.offset(x = 20.dp * fraction).size(18.dp)
            .background(if (checked) StudioColors.onPrimary else StudioColors.onSurfaceVariant, RoundedCornerShape(5.dp)))
    }
}

// Retain Material's gestures, discrete steps, keyboard and SetProgress semantics.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudioSlider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, valueRange: ClosedFloatingPointRange<Float>, steps: Int = 0
) {
    val source = remember { MutableInteractionSource() }
    val held by source.collectIsDraggedAsState()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Slider(value = value, onValueChange = onValueChange, enabled = enabled, steps = steps,
        valueRange = valueRange, interactionSource = source,
        modifier = modifier.fillMaxWidth().alpha(if (enabled) 1f else .42f),
        thumb = {
            val lens = RoundedCornerShape(8.dp)
            Box(Modifier.size(23.dp, 29.dp).clip(lens).background(Frost)
                .border(1.dp, if (held) Lime else Paper.copy(alpha = .60f), lens),
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(2.dp, 10.dp)
                    .background(Leaf.copy(alpha = if (held) .95f else .54f), RoundedCornerShape(1.dp)))
            }
        },
        track = { state ->
            Canvas(Modifier.fillMaxWidth().height(7.dp)) {
                val f = ((state.value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
                scale(if (rtl) -1f else 1f, 1f, center) {
                    val start = Offset(0f, center.y)
                    drawLine(Color(0xFF565953), start, Offset(size.width, center.y), size.height, StrokeCap.Round)
                    drawLine(ActiveBrush, start, Offset(size.width * f, center.y), size.height, StrokeCap.Round)
                    if (steps in 1..12) for (i in 1..steps) {
                        val tick = i.toFloat() / (steps + 1)
                        drawCircle(if (tick <= f) StudioColors.onPrimary else StudioColors.onSurfaceVariant,
                            1.3.dp.toPx(), Offset(size.width * tick, center.y))
                    }
                }
            }
        })
}
