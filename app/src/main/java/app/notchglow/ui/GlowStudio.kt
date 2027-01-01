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
import androidx.compose.ui.graphics.lerp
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

private val Charcoal = Color(0xFF0F0F0F)
private val Pine = Color(0xFF0B2416)
private val Forest = Color(0xFF1F4D2E)
private val Leaf = Color(0xFF4C8C4A)
private val Sage = Color(0xFFA3C585)
private val Paper = Color(0xFFE4F0D0)

internal val StudioColors = darkColorScheme(
    primary = Sage, onPrimary = Pine, surfaceTint = Sage, inversePrimary = Forest,
    primaryContainer = Forest, onPrimaryContainer = Paper,
    secondary = Sage, onSecondary = Pine,
    secondaryContainer = Forest, onSecondaryContainer = Paper,
    tertiary = Color(0xFFFFC187), onTertiary = Color(0xFF3A1900),
    background = Charcoal, onBackground = Paper, surface = Pine, onSurface = Paper,
    surfaceVariant = lerp(Charcoal, Pine, .52f), onSurfaceVariant = lerp(Sage, Paper, .60f),
    surfaceContainerLowest = Charcoal, surfaceContainerLow = lerp(Charcoal, Pine, .45f),
    surfaceContainer = Pine, surfaceContainerHigh = lerp(Pine, Forest, .25f),
    surfaceContainerHighest = lerp(Pine, Forest, .50f), surfaceDim = Charcoal, surfaceBright = Forest,
    inverseSurface = Paper, inverseOnSurface = Pine,
    outline = Sage, outlineVariant = lerp(Pine, Leaf, .72f)
)
internal val ControlShape = RoundedCornerShape(10.dp)
internal val ActiveBrush = Brush.linearGradient(listOf(lerp(Sage, Paper, .32f), Sage))
internal val SelectedBrush = Brush.linearGradient(listOf(lerp(Pine, Forest, .72f), Pine))
private val Frost = Brush.verticalGradient(listOf(Paper.copy(alpha = .97f), lerp(Sage, Paper, .42f).copy(alpha = .92f)))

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
                .border(1.dp, if (held) Sage else Paper.copy(alpha = .60f), lens),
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
                    drawLine(Leaf, start, Offset(size.width, center.y), size.height, StrokeCap.Round)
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
