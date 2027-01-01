package app.notchglow.ui

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notchglow.R
import app.notchglow.data.CustomAnimationEntry
import app.notchglow.data.RingSettings
import app.notchglow.ring.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Static frames drawn by RingView at default colors. Do not run 19 frame clocks while scrolling.
internal val effectFrames = mapOf(
    RingStyle.LED to R.drawable.fx_led, RingStyle.NEON to R.drawable.fx_neon,
    RingStyle.TUNGSTEN to R.drawable.fx_tungsten, RingStyle.SOFT to R.drawable.fx_soft,
    RingStyle.FROSTED to R.drawable.fx_frosted, RingStyle.LIGHTNING to R.drawable.fx_lightning,
    RingStyle.WAVES to R.drawable.fx_waves, RingStyle.JELLYFISH to R.drawable.fx_jellyfish,
    RingStyle.AQUARIUM to R.drawable.fx_aquarium, RingStyle.LIQUID to R.drawable.fx_liquid,
    RingStyle.VINES to R.drawable.fx_vines, RingStyle.SPIDER_WEB to R.drawable.fx_spider_web,
    RingStyle.GALAXY to R.drawable.fx_galaxy, RingStyle.BLACK_HOLE to R.drawable.fx_black_hole,
    RingStyle.VOLCANO to R.drawable.fx_volcano, RingStyle.FIRE to R.drawable.fx_fire,
    RingStyle.CRYSTAL to R.drawable.fx_crystal, RingStyle.HEARTS to R.drawable.fx_hearts,
    RingStyle.POOP to R.drawable.fx_poop
)

// Imported scenes use the same parser, native canvas and scene renderer as the actual overlay.
internal fun sceneFrame(json: String): ImageBitmap? {
    val spec = CustomSceneSpec.parse(json) ?: return null
    val bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
    val renderer = CustomSceneAnimationRenderer(spec)
    val params = ThemeParams(96f, 96f, 91f / spec.extent.coerceAtLeast(38f), 0xFF00E5FF.toInt(),
        false, 1, emptyList(), emptyList(), 1, false, 1f, false)
    val canvas = android.graphics.Canvas(bitmap)
    // Fade-ins and delayed entrances can be fully transparent at time zero.
    val samples = if (spec.animated) floatArrayOf(.125f, .375f, .625f, .875f, 0f) else floatArrayOf(0f)
    val pixels = IntArray(bitmap.width * bitmap.height)
    for (phase in samples) {
        bitmap.eraseColor(0)
        renderer.thumbnailTimeSeconds = phase * spec.duration
        renderer.draw(canvas, params)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        if (pixels.any { (it ushr 24) > 30 }) break
    }
    return bitmap.asImageBitmap()
}

@Composable
internal fun EffectGallery(
    store: RingSettings, customs: List<CustomAnimationEntry>, selected: RingStyle, expanded: Boolean,
    allowDelete: Boolean, label: (RingStyle) -> String, onSelect: (RingStyle) -> Unit, onDelete: (RingStyle) -> Unit
) {
    val options = remember(customs) { RingStyle.builtinVisualStyles + customs.map { it.slot } }
    val rows = remember(options) { options.chunked(3) }
    val cache = remember(customs) { mutableMapOf<RingStyle, ImageBitmap>() }
    val selectedRow = options.indexOf(selected).coerceAtLeast(0) / 3
    val state = rememberLazyListState(initialFirstVisibleItemIndex = selectedRow.coerceAtMost(rows.size - 2))
    val gap = 6.dp
    val cell = 64.dp + with(LocalDensity.current) { 32.sp.toDp() }
    val stride = with(LocalDensity.current) { (cell.roundToPx() + gap.roundToPx()).toFloat() }
    val viewport = with(LocalDensity.current) { (2 * cell.roundToPx() + gap.roundToPx()).toDp() }
    val rowContent: @Composable (List<RingStyle>) -> Unit = { items ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            items.forEach { style ->
                val custom = customs.firstOrNull { it.slot == style }
                val name = custom?.name ?: label(style)
                val frame = effectFrames[style]
                Box(Modifier.weight(1f)) {
                    EffectTile(name, style == selected, cell, { onSelect(style) }) {
                        if (frame != null) {
                            Image(painterResource(frame), null, Modifier.size(52.dp))
                        } else {
                            // A deletion can shift another slot into this cell. Never reuse its old image.
                            key(style, customs) {
                                val preview by produceState(cache[style]) {
                                    if (value == null) {
                                        val json = store.customAnimationJson(style)
                                        val rendered = withContext(Dispatchers.Default) {
                                            try { json?.let(::sceneFrame) } catch (_: RuntimeException) { null }
                                        }
                                        if (rendered != null) cache[style] = rendered
                                        value = rendered
                                    }
                                }
                                preview?.let { Image(it, null, Modifier.size(52.dp)) }
                            }
                        }
                    }
                    if (custom != null && allowDelete) {
                        Box(Modifier.align(Alignment.TopEnd).size(32.dp).clip(ControlShape)
                            .background(StudioColors.background.copy(alpha = .86f)).semantics { contentDescription = "Delete $name" }
                            .clickable(role = Role.Button) { onDelete(style) }, contentAlignment = Alignment.Center) {
                            Text("×", color = StudioColors.onSurface, fontSize = 18.sp)
                        }
                    }
                }
            }
            repeat(3 - items.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    if (expanded) {
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(gap)) {
            rows.forEach { rowContent(it) }
        }
    } else {
        LaunchedEffect(selected, rows.size) {
            if (selectedRow !in state.firstVisibleItemIndex..state.firstVisibleItemIndex + 1) {
                state.scrollToItem(selectedRow.coerceAtMost(rows.size - 2))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            LazyColumn(Modifier.weight(1f).height(viewport).selectableGroup().testTag("effect-grid"), state = state,
                verticalArrangement = Arrangement.spacedBy(gap)) {
                items(rows.size) { index -> rowContent(rows[index]) }
            }
            Spacer(Modifier.width(3.dp).height(viewport).drawBehind {
                val total = stride * rows.size - gap.toPx()
                val position = stride * state.firstVisibleItemIndex + state.firstVisibleItemScrollOffset
                val h = size.height * size.height / total
                val top = (position / (total - size.height)).coerceIn(0f, 1f) * (size.height - h)
                drawRoundRect(StudioColors.outlineVariant, cornerRadius = CornerRadius(size.width))
                drawRoundRect(StudioColors.primary, Offset(0f, top), Size(size.width, h), CornerRadius(size.width))
            })
        }
    }
}

@Composable
private fun EffectTile(name: String, selected: Boolean, height: Dp, onClick: () -> Unit, art: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.fillMaxWidth().height(height).clip(shape)
        .then(if (selected) Modifier.background(SelectedBrush) else Modifier.background(StudioColors.background))
        .border(if (selected) 1.5.dp else 1.dp, if (selected) StudioColors.primary else StudioColors.outlineVariant, shape)
        .selectable(selected, role = Role.RadioButton, onClick = onClick)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 3.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) { art() }
            Text(name, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                color = if (selected) StudioColors.primary else StudioColors.onSurface)
        }
        if (selected) Text("✓", Modifier.align(Alignment.TopStart).padding(start = 7.dp, top = 2.dp),
            style = MaterialTheme.typography.labelMedium, color = StudioColors.primary)
    }
}
