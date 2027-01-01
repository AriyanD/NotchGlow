package app.notchglow.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notchglow.ring.RingStyle
import kotlin.math.cos
import kotlin.math.sin

internal val StudioColors = darkColorScheme(
    primary = Color(0xFFC5B5FF), onPrimary = Color(0xFF231744),
    primaryContainer = Color(0xFF403467), onPrimaryContainer = Color(0xFFF0EAFF),
    secondary = Color(0xFF81E7DD), onSecondary = Color(0xFF073C3D),
    secondaryContainer = Color(0xFF3A305A), onSecondaryContainer = Color(0xFFE8DFFF),
    tertiary = Color(0xFFFFB487), onTertiary = Color(0xFF462000),
    background = Color(0xFF0B0C14), onBackground = Color(0xFFF6F4FF),
    surface = Color(0xFF161822), onSurface = Color(0xFFF6F4FF),
    surfaceVariant = Color(0xFF232634), onSurfaceVariant = Color(0xFFB7B9CD),
    surfaceContainer = Color(0xFF1C1E2B), surfaceContainerHigh = Color(0xFF232634),
    outline = Color(0xFF75798E), outlineVariant = Color(0xFF303346)
)

@Composable
internal fun StudioTitle(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.semantics { heading() }, fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.headlineMedium, letterSpacing = (-0.8).sp)
}

// An accent swatch, not a second animation engine. The real preview stays at the cutout.
@Composable
private fun Orbit(color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val r = size.minDimension * .279f
        val lilac = Color(0xFFB391FF)
        val ice = Color(0xFF8CFFF6)
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .5f), Color.Transparent), center, r * 1.86f), r * 1.86f)
        for (i in 0..2) drawCircle(Color.White.copy(alpha = .12f - .03f * i), r * (1.32f + .21f * i), style = Stroke(.7.dp.toPx()))
        repeat(56) { i ->
            val a = i * 2.39996f
            val d = r * (1.18f + (i * 17 % 31) / 32f)
            drawCircle(Color.White.copy(alpha = .2f + (i % 5) * .12f), (if (i % 9 == 0) 1.3f else .55f).dp.toPx(),
                center + Offset(cos(a) * d, sin(a) * d))
        }
        rotate(-32f) {
            val edge = Offset(1.99f * r, .51f * r)
            drawOval(Brush.horizontalGradient(listOf(lilac, Color.White, ice)), center - edge,
                androidx.compose.ui.geometry.Size(edge.x * 2, edge.y * 2), style = Stroke(1.dp.toPx()))
            drawCircle(ice, 2.2.dp.toPx(), center + Offset(edge.x, 0f))
        }
        drawCircle(Color(0xFF090A16), r)
        val glow = Brush.sweepGradient(listOf(lilac, color, ice, color, lilac), center)
        for (width in listOf(16, 10, 6)) drawCircle(glow, r, style = Stroke(width.dp.toPx()), alpha = .13f)
        drawCircle(glow, r, style = Stroke(3.5.dp.toPx()))
        drawCircle(Color.White.copy(alpha = .72f), r, style = Stroke(.8.dp.toPx()))
        drawCircle(color.copy(alpha = .35f), r * .85f, style = Stroke(.8.dp.toPx()))
        drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .27f), Color.Transparent), center + Offset(-r * .25f, -r * .4f), r * .6f), r * .8f)
    }
}

@Composable
internal fun RingSummary(effect: String, motion: String, brightness: Int, accent: Color,
                         status: String, action: String?, onAction: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(
        Color(0xFF2F2550), Color(0xFF1F1D38), Color(0xFF122B37))))
        .border(1.dp, Color(0xFF40395D), shape).padding(start = 20.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 14.dp)) {
            Text(status, style = MaterialTheme.typography.labelMedium,
                color = if (action == null) StudioColors.secondary else StudioColors.tertiary)
            Text(effect, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("$motion  ·  $brightness% brightness", color = Color(0xFFD4CFE9), style = MaterialTheme.typography.bodySmall)
            if (action != null) TextButton(onClick = onAction, contentPadding = PaddingValues(0.dp)) { Text(action) }
        }
        Orbit(accent, Modifier.fillMaxWidth(.43f).aspectRatio(1f))
    }
}

internal enum class RingPanel(val title: String) { LOOK("Style"), FIT("Size & fit"), APPS("Apps") }

@Composable
internal fun PanelSelector(current: RingPanel, onChange: (RingPanel) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup().background(StudioColors.surface, RoundedCornerShape(18.dp)).padding(4.dp)) {
        RingPanel.entries.forEach { panel ->
            val active = panel == current
            Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                .background(if (active) StudioColors.primary else Color.Transparent)
                .selectable(active, role = Role.Tab) { onChange(panel) }
                .heightIn(min = 48.dp).padding(4.dp), contentAlignment = Alignment.Center) {
                Text(panel.title, color = if (active) StudioColors.onPrimary else StudioColors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun EffectTile(style: RingStyle, name: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val accent = when (style) {
        RingStyle.LED, RingStyle.VINES -> StudioColors.secondary
        RingStyle.TUNGSTEN, RingStyle.VOLCANO, RingStyle.FIRE -> StudioColors.tertiary
        RingStyle.HEARTS, RingStyle.JELLYFISH, RingStyle.GALAXY -> Color(0xFFFF9ED5)
        RingStyle.WAVES, RingStyle.AQUARIUM, RingStyle.LIQUID -> Color(0xFF8DCFFF)
        else -> StudioColors.primary
    }
    Column(modifier.clip(shape).background(if (selected) StudioColors.secondaryContainer else StudioColors.surfaceVariant)
        .border(1.dp, if (selected) StudioColors.primary else Color.Transparent, shape)
        .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 9.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(Modifier.size(30.dp)) {
            val r = size.width * .36f
            drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = .55f), Color.Transparent)), size.width / 2)
            when (style) {
                RingStyle.LED -> repeat(16) { rotate(it * 22.5f) { drawCircle(accent, 1.45.dp.toPx(), center - Offset(0f, r)) } }
                RingStyle.TUNGSTEN -> repeat(32) { rotate(it * 11.25f) { drawLine(accent, center - Offset(0f, r * .78f), center - Offset(0f, r * 1.16f), 1.dp.toPx()) } }
                else -> {
                    drawCircle(accent.copy(alpha = .24f), r, style = Stroke(5.dp.toPx()))
                    drawCircle(Brush.sweepGradient(listOf(accent, Color.White, accent)), r, style = Stroke(2.dp.toPx()))
                }
            }
        }
        Text(name, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
            color = if (selected) StudioColors.onSecondaryContainer else StudioColors.onSurface)
        if (selected) Canvas(Modifier.size(15.dp, 3.dp)) {
            drawLine(StudioColors.primary, Offset(0f, center.y), Offset(size.width, center.y), size.height, StrokeCap.Round)
        } else Spacer(Modifier.height(3.dp))
    }
}