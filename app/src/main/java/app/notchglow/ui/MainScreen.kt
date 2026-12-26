package app.notchglow.ui

import android.content.Context
import android.os.Build
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.notchglow.R
import app.notchglow.data.BlinkRenderQuality
import app.notchglow.data.CustomAnimationEntry
import app.notchglow.data.NotificationMergeStyle
import app.notchglow.data.RingSettings
import app.notchglow.data.PixelArtMode
import app.notchglow.data.RingDisplayMode
import app.notchglow.data.PresetPixelArt
import app.notchglow.ring.ContactPreviewDraft
import app.notchglow.ring.CustomSceneSpec
import app.notchglow.ring.InAppRingPreview
import app.notchglow.ring.RingStyle
import app.notchglow.service.RingAccessibilityService
import app.notchglow.util.Permissions
import app.notchglow.util.ServiceHealth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

private data class AppInfo(val pkg: String, val label: String)
private data class GithubReleaseInfo(
    val tag: String,
    val title: String,
    val notes: String,
    val pageUrl: String,
    val apkUrl: String?
)

private fun fetchLatestGithubRelease(): GithubReleaseInfo {
    val connection = (URL("https://api.github.com/repos/AriyanD/NotchGlow/releases/latest")
        .openConnection() as HttpURLConnection)
    try {
        connection.requestMethod = "GET"
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "NotchGlow-Android")
        val responseCode = connection.responseCode
        if (responseCode != HttpURLConnection.HTTP_OK) {
            throw IOException("GitHub returned HTTP $responseCode")
        }
        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val tag = json.optString("tag_name").trim()
        val pageUrl = json.optString("html_url").trim()
        if (tag.isEmpty() || !pageUrl.startsWith("https://github.com/")) {
            throw IOException("GitHub returned an invalid release")
        }
        val assets = json.optJSONArray("assets")
        val apkUrl = (0 until (assets?.length() ?: 0))
            .mapNotNull { assets?.optJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
            ?.optString("browser_download_url")
            ?.takeIf { it.startsWith("https://github.com/") }
        return GithubReleaseInfo(
            tag = tag,
            title = json.optString("name").ifBlank { tag },
            notes = json.optString("body").trim(),
            pageUrl = pageUrl,
            apkUrl = apkUrl
        )
    } finally {
        connection.disconnect()
    }
}

private fun compareReleaseVersions(current: String, latest: String): Int? {
    val pattern = Regex("""^v?(\d+)\.(\d+)\.(\d+)$""")
    val currentParts = pattern.matchEntire(current.trim())?.groupValues?.drop(1)?.map { it.toIntOrNull() ?: return null }
        ?: return null
    val latestParts = pattern.matchEntire(latest.trim())?.groupValues?.drop(1)?.map { it.toIntOrNull() ?: return null }
        ?: return null
    for (index in 0..2) {
        val comparison = currentParts[index].compareTo(latestParts[index])
        if (comparison != 0) return comparison
    }
    return 0
}
private enum class MainTab { NOTCH_GLOW, PIXEL_ART, ABOUT_APP, SETTINGS }
private enum class CanvasTool { PAINT, PAN }

private const val MinCanvasZoom = 1f
private const val MaxCanvasZoom = 6f

/**
 * Drag and pinch handler for the drawing canvas. Unlike detectTransformGestures it reports whether
 * the gesture actually moved or scaled the artwork, so a drag that has nothing left to pan (for
 * example at 100% zoom) stays available to the surrounding page scroll.
 */
private suspend fun PointerInputScope.detectCanvasTransform(
    onTransform: (centroid: Offset, pan: Offset, zoom: Float) -> Boolean
) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        while (true) {
            val event = awaitPointerEvent()
            if (event.changes.any { it.isConsumed }) break
            val zoomChange = event.calculateZoom()
            val panChange = event.calculatePan()
            val centroid = event.calculateCentroid(useCurrent = false)
            if (centroid != Offset.Unspecified && (zoomChange != 1f || panChange != Offset.Zero)) {
                if (onTransform(centroid, panChange, zoomChange)) {
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            }
            if (event.changes.none { it.pressed }) break
        }
    }
}
private val palette = listOf(
    "#FF1744", "#FF9100", "#FFEA00", "#00E676", "#00E5FF", "#2979FF",
    "#651FFF", "#D500F9", "#F50057", "#FFFFFF", "#25D366", "#0088CC",
    "#00BFA5", "#FF6D00", "#90A4AE", "#B2FF59"
).map { android.graphics.Color.parseColor(it) }

/**
 * Default swatches of the Pixel Art editor: 25 colours, which fill the palette as three rows of
 * nine slots.
 *
 * Unlike [palette], which is a row of neon UI accents, this is built like a classic limited
 * pixel-art palette (PICO-8 / Sweetie 16 / Endesga 32 style): every hue on the colour wheel gets a
 * short ramp from shadow to highlight instead of a single saturated tone, shadows lean toward
 * blue/violet and highlights toward yellow (hue shifting), and a few desaturated neutrals cover
 * outlines, stone and metal. The spectrum stays evenly covered - warm and cool families each get
 * two or three shades - so no single hue dominates the grid.
 */
private val pixelArtPalette = listOf(
    // Neutrals: outline ink, slate shadow, light grey, white highlight.
    "#1A1C2C", "#4B5268", "#A9B2C7", "#FFFFFF",
    // Red ramp: deep red, red, coral highlight; brown shadow, orange base.
    "#7E2233", "#E23B4E", "#FF8C8C", "#6B3A24", "#EE7A2B",
    // Warm lights: amber highlight, yellow, pale yellow highlight.
    "#FFBE6B", "#F4CE3C", "#FFF1A8",
    // Green ramp: deep green, green, lime highlight.
    "#1F5C46", "#3FAE5C", "#9FE06E",
    // Teal ramp and deep blue shadow: deep teal, teal, deep blue.
    "#17626E", "#2EC4C0", "#243270",
    // Blue ramp: blue, sky highlight.
    "#3C6FE2", "#7CD4FF",
    // Violet ramp: deep violet, violet, lavender highlight.
    "#47297E", "#8B5CE2", "#C8A4FF",
    // Magenta ramp: deep magenta, pink.
    "#7B2461", "#E85AA6"
).map { android.graphics.Color.parseColor(it) }

private fun loadApps(ctx: Context): List<AppInfo> {
    val pm = ctx.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .map { AppInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
        .filter { it.pkg != ctx.packageName }
        .distinctBy { it.pkg }
        .sortedBy { it.label.lowercase() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScreen(settings: RingSettings) {
    val ctx = LocalContext.current
    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(settings.exportBackupJson()) }
                ?: error("Unable to open backup file")
            Toast.makeText(ctx, "Settings backup saved", Toast.LENGTH_LONG).show()
        }.onFailure { Toast.makeText(ctx, "Backup failed: ${it.message}", Toast.LENGTH_LONG).show() }
    }
    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) runCatching {
            val json = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Unable to read backup file")
            check(settings.restoreBackupJson(json)) { "Invalid or unsupported NotchGlow backup" }
            Toast.makeText(ctx, "Backup restored. Reopen the app to refresh all settings.", Toast.LENGTH_LONG).show()
        }.onFailure { Toast.makeText(ctx, "Restore failed: ${it.message}", Toast.LENGTH_LONG).show() }
    }
    var notifOk by remember { mutableStateOf(false) }
    var a11yOk by remember { mutableStateOf(false) }
    var a11yRunning by remember { mutableStateOf(false) }
    var a11yWasGranted by remember { mutableStateOf(settings.accessibilityWasGranted) }
    var lostBannerDismissed by remember { mutableStateOf(false) }
    var appResumed by remember { mutableStateOf(true) }
    // False until the first permission check ran, so the in-app preview and its warning never flash for users who already granted access.
    var permissionsChecked by remember { mutableStateOf(false) }
    var exactAlarmOk by remember { mutableStateOf(Permissions.canScheduleExactAlarms(ctx)) }
    var turnScreenOnOk by remember { mutableStateOf(Permissions.canTurnScreenOn(ctx)) }
    // Preview drawn inside this app's own window; used only while Accessibility is not enabled.
    val inAppPreview = remember {
        generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()?.let { InAppRingPreview(it) }
    }
    LifecycleResumeEffect(Unit) {
        appResumed = true
        notifOk = Permissions.isNotificationListenerEnabled(ctx)
        a11yOk = Permissions.isAccessibilityEnabled(ctx)
        a11yRunning = RingAccessibilityService.instance != null
        exactAlarmOk = Permissions.canScheduleExactAlarms(ctx)
        turnScreenOnOk = Permissions.canTurnScreenOn(ctx)
        if (a11yOk) { settings.accessibilityWasGranted = true; a11yWasGranted = true }
        permissionsChecked = true
        onPauseOrDispose {
            appResumed = false
            RingAccessibilityService.instance?.hidePreviewRing()
            inAppPreview?.hide()
        }
    }

    LaunchedEffect(appResumed, a11yOk) {
        if (appResumed && a11yOk) {
            delay(1200)
            a11yRunning = RingAccessibilityService.instance != null
        }
    }

    var enabled by remember { mutableStateOf(settings.enabled) }
    var doubleTapReveal by remember { mutableStateOf(settings.doubleTapReveal) }
    var alwaysOnBrightnessPercent by remember { mutableIntStateOf(settings.alwaysOnBrightnessPercent) }
    var systemBrightnessOverride by remember { mutableStateOf(settings.systemBrightnessOverride) }
    var displayMode by remember { mutableStateOf(settings.ringDisplayMode) }
    var limitedDurationSec by remember { mutableIntStateOf(settings.limitedDurationMs / 1000) }
    var limitedBlinkEnabled by remember { mutableStateOf(settings.limitedBlinkEnabled) }
    var limitedBlinkOnSec by remember { mutableFloatStateOf(settings.limitedBlinkOnMs / 1000f) }
    var limitedBlinkOffSec by remember { mutableFloatStateOf(settings.limitedBlinkOffMs / 1000f) }
    var periodicOnSec by remember { mutableIntStateOf(settings.periodicOnMs / 1000) }
    var periodicIntervalMin by remember { mutableIntStateOf(settings.periodicIntervalMs / 60_000) }
    var periodicBlinkEnabled by remember { mutableStateOf(settings.periodicBlinkEnabled) }
    var periodicBlinkOnSec by remember { mutableFloatStateOf(settings.periodicBlinkOnMs / 1000f) }
    var periodicBlinkOffSec by remember { mutableFloatStateOf(settings.periodicBlinkOffMs / 1000f) }
    var periodicRepeatCount by remember { mutableIntStateOf(settings.periodicRepeatCount) }
    var alwaysTimeoutMinutes by remember { mutableIntStateOf(settings.alwaysOnTimeoutMinutes) }
    var alwaysBlinkEnabled by remember { mutableStateOf(settings.alwaysBlinkEnabled) }
    var alwaysBlinkOnSec by remember { mutableFloatStateOf(settings.alwaysBlinkOnMs / 1000f) }
    var alwaysBlinkOffSec by remember { mutableFloatStateOf(settings.alwaysBlinkOffMs / 1000f) }
    var blinkQuality by remember { mutableStateOf(settings.blinkRenderQuality) }
    var cooldownSec by remember { mutableIntStateOf(settings.notificationCooldownSec) }
    var mergeStyle by remember { mutableStateOf(settings.mergeSimultaneousStyle) }
    var proximityGuard by remember { mutableStateOf(settings.proximityGuardEnabled) }
    var keepAliveNotification by remember { mutableStateOf(settings.keepAliveNotificationEnabled) }
    var thickness by remember { mutableStateOf(settings.thicknessDp) }
    var motionStyle by remember { mutableStateOf(settings.motionStyle) }
    var visualStyle by remember { mutableStateOf(settings.visualStyle) }
    var useNotifColor by remember { mutableStateOf(settings.useNotificationColor) }
    var defaultColor by remember { mutableIntStateOf(settings.defaultColor) }
    var showIcon by remember { mutableStateOf(settings.showAppIcon) }
    var segmentCount by remember { mutableIntStateOf(settings.segmentCount) }
    var nestedCount by remember { mutableIntStateOf(settings.nestedRingCount) }
    var manualX by remember { mutableStateOf(settings.manualXFraction) }
    var manualY by remember { mutableStateOf(settings.manualYDp) }
    var manualRadius by remember { mutableStateOf(settings.manualRadiusDp) }
    var colorRefresh by remember { mutableIntStateOf(0) }
    var blendSegments by remember { mutableStateOf(settings.blendSegments) }
    var rulesVersion by remember { mutableIntStateOf(0) }
    var dialogApp by remember { mutableStateOf<AppInfo?>(null) }
    // Contact being edited in the per-app dialog, so the ring preview can imitate its settings.
    var previewContact by remember { mutableStateOf<String?>(null) }
    var previewContactDraft by remember { mutableStateOf<ContactPreviewDraft?>(null) }
    var appSearchQuery by remember { mutableStateOf("") }
    val notchListState = rememberLazyListState()
    val density = LocalDensity.current
    var listRootY by remember { mutableStateOf(0f) }
    var searchFieldRootY by remember { mutableStateOf(0f) }
    var splitNotificationColors by remember { mutableStateOf(settings.splitNotificationColors) }
    var allAppsDefaultEnabled by remember { mutableStateOf(settings.allAppsDefaultEnabled) }
    var sensitiveWarningExpanded by remember { mutableStateOf(true) }
    var permissionsExpanded by remember { mutableStateOf(settings.permissionsExpanded) }
    var showServiceHelp by remember { mutableStateOf(false) }
    var showPreviewPermissionHelp by remember { mutableStateOf(false) }
    var selectedTab by remember {
        mutableStateOf(if (settings.firstLaunchCompleted) MainTab.NOTCH_GLOW else MainTab.SETTINGS)
    }
    LaunchedEffect(Unit) { settings.firstLaunchCompleted = true }
    // Bumped whenever a per-app setting changes so the live preview re-reads it.
    var previewTick by remember { mutableIntStateOf(0) }

    val apps by produceState(emptyList<AppInfo>()) {
        value = withContext(Dispatchers.Default) { loadApps(ctx) }
    }
    val uiScope = rememberCoroutineScope()
    val sensitiveAppLabels = remember(apps) {
        apps.filter { settings.isSensitivePackage(it.pkg) }.map { it.label }
    }


    // Perf: the appearance values below used to be passed as LaunchedEffect keys, which made
    // MainScreen's root scope read them, so every slider tick / color tap recomposed the whole
    // screen. They are now observed with snapshotFlow inside the effect, so only the
    // composables that actually display a value recompose.
    val previewAllowed = enabled && appResumed && a11yOk && selectedTab == MainTab.NOTCH_GLOW &&
        settings.pixelArtMode != PixelArtMode.ALONE
    LaunchedEffect(previewAllowed) {
        if (!previewAllowed) {
            RingAccessibilityService.instance?.hidePreviewRing()
            return@LaunchedEffect
        }
        snapshotFlow {
            listOf<Any?>(
                defaultColor, showIcon, segmentCount, nestedCount, thickness, motionStyle,
                visualStyle, manualX, manualY, manualRadius, blendSegments, colorRefresh,
                previewTick, dialogApp?.pkg, previewContact, previewContactDraft
            )
        }.collectLatest {
            delay(24)
            repeat(12) {
                val service = RingAccessibilityService.instance
                if (service != null) {
                    service.refreshPreviewRing(defaultColor, dialogApp?.pkg, previewContact, previewContactDraft)
                    return@collectLatest
                }
                delay(250)
            }
        }
    }
    // Same preview, but without the service: shown inside the app window while Accessibility is off.
    val inAppPreviewAllowed = enabled && inAppPreview != null && appResumed && permissionsChecked && !a11yOk &&
        selectedTab == MainTab.NOTCH_GLOW && settings.pixelArtMode != PixelArtMode.ALONE
    LaunchedEffect(inAppPreviewAllowed) {
        val preview = inAppPreview ?: return@LaunchedEffect
        if (!inAppPreviewAllowed) {
            preview.hide()
            return@LaunchedEffect
        }
        snapshotFlow {
            listOf<Any?>(
                defaultColor, showIcon, segmentCount, nestedCount, thickness, motionStyle,
                visualStyle, manualX, manualY, manualRadius, blendSegments, colorRefresh,
                previewTick, dialogApp?.pkg, previewContact, previewContactDraft
            )
        }.collectLatest {
            delay(24)
            preview.show(defaultColor, dialogApp?.pkg, previewContact, previewContactDraft)
        }
    }
    // Perf: the live preview ring is a full-screen animated overlay drawn on this same main
    // thread. Freeze it while the settings list is scrolling so scrolling gets the frame budget.
    LaunchedEffect(notchListState) {
        snapshotFlow { notchListState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                RingAccessibilityService.instance?.setPreviewPaused(scrolling)
                inAppPreview?.setPaused(scrolling)
            }
    }
    LaunchedEffect(visualStyle) {
        if (!visualStyle.supportsMultiColor && segmentCount > 1) { segmentCount = 1; settings.segmentCount = 1 }
        if (!visualStyle.supportsNestedRings && nestedCount > 1) { nestedCount = 1; settings.nestedRingCount = 1 }
        if (motionStyle == RingStyle.SWEEP && !visualStyle.supportsSweep) {
            motionStyle = RingStyle.SOLID
            settings.motionStyle = RingStyle.SOLID
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            RingAccessibilityService.instance?.hidePreviewRing()
            inAppPreview?.hide()
        }
    }

    LaunchedEffect(appSearchQuery) {
        if (appSearchQuery.isNotBlank()) {
            delay(80)
            // Bring only the search box to the top of the viewport so the matching app rows
            // stay visible below it (the old code jumped to the bottom of the whole page).
            val total = notchListState.layoutInfo.totalItemsCount
            if (total >= 2) {
                val appsItemIndex = total - 2
                val visibleItem = notchListState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.key == "ring_apps_assignments" }
                val offsetInItem = if (visibleItem != null) {
                    (searchFieldRootY - listRootY - visibleItem.offset).roundToInt().coerceAtLeast(0)
                } else {
                    with(density) { 140.dp.roundToPx() }
                }
                val topGap = with(density) { 12.dp.roundToPx() }
                notchListState.scrollToItem(appsItemIndex, (offsetInItem - topGap).coerceAtLeast(0))
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        bottomBar = {
            NotchBottomBar(selectedTab) { selectedTab = it }
        }
    ) { padding ->
        when (selectedTab) {
            MainTab.NOTCH_GLOW -> LazyColumn(
                state = notchListState,
                contentPadding = padding,
                modifier = Modifier.padding(horizontal = 16.dp).imePadding()
                    .onGloballyPositioned { listRootY = it.positionInRoot().y },
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            item {
                Text("NotchGlow", style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(top = 16.dp))
                Text("Customize the light around your camera cutout.", style = MaterialTheme.typography.bodyMedium)
            }

            if (permissionsChecked && !a11yOk && a11yWasGranted && !lostBannerDismissed) {
                item {
                    AccessibilityLostBanner(
                        onOpenSettings = { Permissions.openAccessibilitySettings(ctx) },
                        onDismiss = { lostBannerDismissed = true }
                    )
                }
            }

            item {
                SectionCard("Light appearance") {
                    MotionEffects(motionStyle, visualStyle) { motionStyle = it; settings.motionStyle = it }
                    VisualEffects(visualStyle, footer = { VisualStyleNote(visualStyle) }, showCustomManager = true,
                        onCustomDeleted = { visualStyle = settings.visualStyle }) { option ->
                        visualStyle = option
                        settings.visualStyle = option
                        if (!option.supportsMultiColor) { segmentCount = 1; settings.segmentCount = 1 }
                        if (!option.supportsNestedRings) { nestedCount = 1; settings.nestedRingCount = 1 }
                        if (motionStyle == RingStyle.SWEEP && !option.supportsSweep) {
                            motionStyle = RingStyle.SOLID
                            settings.motionStyle = RingStyle.SOLID
                        }
                    }
                    val fixedPalette = visualStyle in RingStyle.fixedPaletteStyles
                    if (fixedPalette || (segmentCount == 1 && nestedCount == 1) ||
                        visualStyle in RingStyle.themedStyles) {
                        LabeledGroup("Default ring color") {
                            // Fixed-palette themes (Black hole, Poop) ignore the ring color: the palette is dimmed.
                            ColorPalette(defaultColor, enabled = !fixedPalette,
                                onPick = { defaultColor = it; settings.defaultColor = it }, onDefault = {
                                settings.clearDefaultColor()
                                defaultColor = settings.defaultColor
                                colorRefresh++
                            })
                        }
                    }
                    SettingGroup {
                        Text("Ring brightness: $alwaysOnBrightnessPercent%")
                        Slider(
                            alwaysOnBrightnessPercent.toFloat(),
                            {
                                alwaysOnBrightnessPercent = it.roundToInt().coerceIn(0, 100)
                                settings.alwaysOnBrightnessPercent = alwaysOnBrightnessPercent
                            },
                            valueRange = 0f..100f,
                            steps = 99
                        )
                        Text("Controls the NotchGlow overlay brightness in every display mode. Pixel Art has its own manual brightness slider in the Pixel Art tab.", style = MaterialTheme.typography.bodySmall)
                        SwitchRow("Also change system-wide brightness", systemBrightnessOverride) {
                            systemBrightnessOverride = it
                            settings.systemBrightnessOverride = it
                        }
                        Text("When enabled, NotchGlow temporarily changes the phone's system brightness for lock screens that ignore overlay brightness. Your previous brightness and mode are restored when the ring ends.", style = MaterialTheme.typography.bodySmall)
                        BrightnessPermissionNote()
                    }
                }
            }

            item {
                SectionCard("Ring structure") {
                    val customScene = visualStyle in RingStyle.customSlots || visualStyle in RingStyle.sceneStyles
                    Column(verticalArrangement = Arrangement.spacedBy(LabelGap)) {
                        SubHeading("Multi-color ring")
                        Text(
                            if (customScene) "Custom scene elements tagged with segmentIndex use these colors. Groups pass the assignment to their children."
                            else "Divide each ring into colored sections. Choose 1 for a normal single-color ring.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text("Number of sections: $segmentCount")
                        Slider(segmentCount.toFloat(), {
                            segmentCount = it.roundToInt().coerceIn(1, 8)
                            settings.segmentCount = segmentCount
                        }, enabled = visualStyle.supportsMultiColor, modifier = Modifier.padding(horizontal = 12.dp), valueRange = 1f..8f, steps = 6)
                        if (!visualStyle.supportsMultiColor) Text("${styleLabel(visualStyle)} does not support multi-color sections.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        if (segmentCount > 1) {
                            if (customScene) {
                                Text("Each tagged scene element uses one selected section color; smooth blending is not applied to custom shapes.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                SwitchRow("Blend section colors smoothly", blendSegments) {
                                    blendSegments = it
                                    settings.blendSegments = it
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                for (index in 0 until segmentCount) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Section ${index + 1} color")
                                        ColorPalette(remember(index, colorRefresh) { settings.segmentColor(index) }, onPick = {
                                            settings.setSegmentColor(index, it)
                                            colorRefresh++
                                        }, onDefault = {
                                            settings.resetSegmentColor(index)
                                            colorRefresh++
                                        })
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    Column(verticalArrangement = Arrangement.spacedBy(LabelGap)) {
                        SubHeading("Nested rings")
                        Text(
                            if (customScene) "Tag a scene group or shape with ringIndex (0-3) to assign it to one of these rings and use that ring's color."
                            else "Draw multiple concentric rings. Each ring can have its own color.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text("Number of rings: $nestedCount")
                        val nestedRingsSupported = visualStyle.supportsNestedRings
                        Slider(nestedCount.toFloat(), {
                            nestedCount = it.roundToInt().coerceIn(1, 4)
                            settings.nestedRingCount = nestedCount
                        }, enabled = nestedRingsSupported, modifier = Modifier.padding(horizontal = 12.dp), valueRange = 1f..4f, steps = 2)
                        if (!nestedRingsSupported) Text("${styleLabel(visualStyle)} does not support multiple nested rings.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        if (nestedCount > 1) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                for (index in 0 until nestedCount) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Ring ${index + 1} color")
                                        ColorPalette(remember(index, colorRefresh) { settings.nestedColor(index) }, onPick = {
                                            settings.setNestedColor(index, it)
                                            colorRefresh++
                                        }, onDefault = {
                                            settings.resetNestedColor(index)
                                            colorRefresh++
                                        })
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionCard("Position & ring size") {
                    Text("Adjust the camera center and ring dimensions here. Manual positioning replaces automatic cutout detection.", style = MaterialTheme.typography.bodySmall)
                    SettingGroup {
                        SizeSlider("Ring thickness: ${"%.1f".format(thickness)} dp", thickness, 1f..10f,
                            enabled = visualStyle.supportsThickness) { thickness = it; settings.thicknessDp = it }
                        Text("Horizontal camera position: ${(manualX * 100).roundToInt()}%")
                        Slider(manualX, { manualX = it; settings.manualXFraction = it }, valueRange = 0.1f..0.9f)
                        Text("Vertical camera position: ${manualY.roundToInt()} dp")
                        Slider(manualY, { manualY = it; settings.manualYDp = it }, valueRange = 0f..120f)
                        Text("Cutout radius: ${manualRadius.roundToInt()} dp")
                        Slider(manualRadius, { manualRadius = it; settings.manualRadiusDp = it }, valueRange = 5f..32f)
                    }
                }
            }

            item {
                SectionCard("General") {
                    SettingGroup {
                        SwitchRow("Show app icon below the ring", showIcon) { showIcon = it; settings.showAppIcon = it }
                        SwitchRow("Use notification app's accent color", useNotifColor) {
                            useNotifColor = it; settings.useNotificationColor = it
                        }
                    }
                    SettingGroup {
                        SwitchRow("Split ring colors for simultaneous app notifications", splitNotificationColors) {
                            splitNotificationColors = it
                            settings.splitNotificationColors = it
                        }
                        if (splitNotificationColors) {
                            Text("When 2–5 different apps have active notifications, the ring can be divided into sections using each app's color. This global behavior is used only when the notifying app has no app-specific appearance or contact color.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            item(key = "ring_apps_assignments") {
                SectionCard("Apps and contact assignments") {
                    SettingGroup {
                        SwitchRow("Default: enable ring for all apps", allAppsDefaultEnabled) {
                            allAppsDefaultEnabled = it
                            settings.allAppsDefaultEnabled = it
                            rulesVersion++
                        }
                        Text(
                            if (allAppsDefaultEnabled) "All apps are enabled by default except Phone and Clock. Each mode remembers its own per-app choices, so switching this off and back on restores them."
                            else "All apps are OFF by default. Enable each app separately below. Each mode remembers its own per-app choices, so switching this on and back off restores them; Phone and Clock stay OFF by default.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedTextField(
                        value = appSearchQuery,
                        onValueChange = { appSearchQuery = it },
                        placeholder = { Text("Search apps", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                            .onGloballyPositioned { searchFieldRootY = it.positionInRoot().y }
                    )
                    val matchingApps = remember(apps, appSearchQuery) {
                        apps.filter {
                            it.label.contains(appSearchQuery, ignoreCase = true) ||
                                it.pkg.contains(appSearchQuery, ignoreCase = true)
                        }
                    }
                    // Perf: lazy list, so only the ~10 visible rows are composed (previously all
                    // installed apps were composed at once inside a plain scrolling Column).
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        items(matchingApps, key = { it.pkg }) { app ->
                            val refresh = rulesVersion
                            val color = remember(app.pkg, refresh) { settings.appColor(app.pkg) }
                            val appOn = remember(app.pkg, refresh) { settings.isAppEnabled(app.pkg) }
                            AppRow(app, color, appOn, compact = true, warn = remember(app.pkg) { settings.isSensitivePackage(app.pkg) }) { dialogApp = app }
                        }
                        if (matchingApps.isEmpty()) {
                            item {
                                Text("No matching apps", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp))
                            }
                        }
                    }
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            Modifier.fillMaxWidth().clickable { sensitiveWarningExpanded = !sensitiveWarningExpanded },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Phone and Clock are OFF by default",
                                modifier = Modifier.weight(1f), color = Color(0xFFFFB300),
                                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                            Text(if (sensitiveWarningExpanded) "▼" else "▶", color = Color(0xFFFFB300))
                        }
                        if (sensitiveWarningExpanded) {
                            Text("NotchGlow keeps Phone and Clock apps disabled by default because its black overlay can hide incoming-call and alarm screens. If you want the ring on one of them, open that app in the list above and enable it individually.",
                                style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFB300))
                            Text(if (sensitiveAppLabels.isEmpty()) "Phone and Clock apps are excluded by default. You can enable only the specific app you want in the list above."
                                else "Excluded by default: " + sensitiveAppLabels.joinToString(", ") + ". Enable only the specific app you want in the list above.",
                                style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFB300))
                        }
                    }
                }
            }
            item {
                SectionCard("Backup and restore") {
                    Text("Backup includes all preferences, app/contact customizations, the complete saved Pixel Art gallery, the current Pixel Art canvas and every app/contact Pixel Art assignment. Built-in Pixel Art presets are part of the app and are always available after a restore.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { exportBackupLauncher.launch("notchglow-settings-backup.json") }) { Text("Export backup") }
                        Spacer(Modifier.width(10.dp))
                        Button(onClick = { importBackupLauncher.launch(arrayOf("application/json", "text/*")) }) { Text("Restore backup") }
                    }
                }
            }
            }
            MainTab.PIXEL_ART -> PixelArtScreen(settings, apps, Modifier.padding(padding))
            MainTab.ABOUT_APP -> AboutAppScreen(Modifier.padding(padding))
            MainTab.SETTINGS -> LazyColumn(
                contentPadding = padding,
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text("Settings", style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.padding(top = 16.dp))
                    Text("Permissions, notification display mode and battery options.", style = MaterialTheme.typography.bodyMedium)
                }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CardGray),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth().clickable {
                            permissionsExpanded = !permissionsExpanded
                            settings.permissionsExpanded = permissionsExpanded
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Text("Necessary permissions", style = MaterialTheme.typography.titleLarge)
                                if (!notifOk || !a11yOk) {
                                    Text("⚠", modifier = Modifier.padding(start = 8.dp),
                                        color = Color.Red, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(if (permissionsExpanded) "▼" else "▶", color = MaterialTheme.colorScheme.primary, fontSize = 24.sp)
                        }
                        if (permissionsExpanded) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "Complete the setup steps in order: allow restricted settings first on Android 13+ when installed from an APK, then grant Notification access and Accessibility. On Android 14+, also allow Turn screen on so the ring can wake the display while the phone is locked. Xiaomi options help keep the service running in the background.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        "If NotchGlow stops working correctly, use Force stop from its App info screen, reopen the app, and enable the Accessibility service again below.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                InfoButton { showServiceHelp = true }
                            }
                            if (showServiceHelp) {
                                AlertDialog(
                                    onDismissRequest = { showServiceHelp = false },
                                    title = { Text("Service keeps turning off?") },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text("NotchGlow uses an ongoing foreground notification while notification rings are enabled, so dismissing its app screen from Recents does not normally stop background monitoring. Also allow unrestricted battery use and Auto-start where your phone provides it. On Xiaomi / HyperOS, lock NotchGlow in Recents. On Samsung, add it to Never sleeping apps; on OPPO / Realme / vivo / Huawei, allow background and auto-launch.")
                                            Text("Force stop: Android always switches Accessibility off for a force-stopped app, and no app can prevent that. After a Force stop, reopen NotchGlow and enable Accessibility again below.")
                                        }
                                    },
                                    confirmButton = { TextButton(onClick = { showServiceHelp = false }) { Text("Got it") } }
                                )
                            }
                            Text(
                                "If opening NotchGlow briefly flashes your phone's normal screen before the ring appears, turn Always-on display notifications (or the equivalent option) to None / Off in your phone settings. This helps ensure that you see only the ring screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFFFD54F)
                            )
                        PermissionRow(
                            "1. Allow restricted settings",
                            "Required on Android 13+ when NotchGlow is installed from an APK. Open App info, tap the three-dot menu in the top-right, choose Allow restricted settings, and confirm. Android hides this control in the App info menu; the app cannot enable it or reliably read its status itself. Do this before granting Notification access or Accessibility.",
                            "First step · Android 13+",
                            "Open app info"
                        ) { Permissions.openAppDetails(ctx) }
                        PermissionRow(
                            "2. Notification access",
                            "Required. Lets NotchGlow identify the source app and, when available, the notification sender/title so you can assign contact-specific colors. Message body text is not stored. Android's notification-access permission can expose notification contents to the service. In the next screen, enable Allow notification access and confirm.",
                            if (notifOk) "Enabled" else "Required",
                            "Open settings",
                            warn = !notifOk,
                            granted = notifOk
                        ) { Permissions.openNotificationListenerSettings(ctx) }
                        PermissionRow(
                            "3. Accessibility service",
                            "Required to draw the ring above other apps. NotchGlow does not inspect screen text, taps, or window content. In Settings, open Downloaded / Installed apps → NotchGlow → Use service → Allow.",
                            when {
                                !a11yOk -> "Required"
                                a11yRunning -> "Enabled · Running"
                                else -> "Enabled · waiting for Android service"
                            },
                            "Open settings",
                            warn = !a11yOk,
                            granted = a11yOk
                        ) { Permissions.openAccessibilitySettings(ctx) }
                        PermissionRow(
                            "4. Turn screen on",
                            "Android 14+ ignores a wake lock that turns the screen on unless the user allows this special app access. Without it the ring and the normal lock screen stay dark while the phone is locked. Open the Turn screen on list and allow NotchGlow. On Android 13 and older this permission is not needed.",
                            when {
                                Build.VERSION.SDK_INT < 34 -> "Not needed on this Android version"
                                turnScreenOnOk -> "Allowed"
                                else -> "Required on Android 14+"
                            },
                            "Open settings",
                            warn = !turnScreenOnOk,
                            granted = turnScreenOnOk
                        ) { Permissions.openTurnScreenOnSettings(ctx) }
                        PermissionRow(
                            "Auto-start / background launch",
                            "Recommended on Xiaomi / HyperOS, OPPO, Realme, vivo and Huawei. Allow NotchGlow to start automatically and run in the background. The button opens the closest startup manager available on this phone.",
                            "Recommended",
                            "Open settings"
                        ) { Permissions.openAutoStartSettings(ctx) }
                        PermissionRow(
                            "Unrestricted battery use",
                            "Recommended for reliable background monitoring. Allow NotchGlow to ignore battery optimization, or set Battery usage to Unrestricted / No restrictions in App info.",
                            if (Permissions.isIgnoringBatteryOptimizations(ctx)) "Unrestricted" else "Recommended",
                            "Open settings",
                            granted = Permissions.isIgnoringBatteryOptimizations(ctx)
                        ) { Permissions.openBatterySettings(ctx) }
                        PermissionRow(
                            "App permissions",
                            "Optional device-specific permissions. Open this if HyperOS shows an extra permission prompt or blocks background activity.",
                            "Optional",
                            "Open settings"
                        ) { Permissions.openXiaomiAppPermissions(ctx) }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
                    SettingGroup {
                        SwitchRow("Enable app", enabled) {
                            enabled = it
                            settings.enabled = it
                            ServiceHealth.check(ctx)
                        }
                        Text("Master switch. When off, NotchGlow behaves as if it is not installed: no ring, no Pixel Art, no background notification and no screen wake-ups.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    }
                }
            }
            item {
                SectionCard("Notification display mode") {
                    Text("Choose one battery mode. Turning on a mode turns the other two off automatically, and only the enabled mode's settings are shown below it. The screen brightness option in the Notch Glow tab (Light appearance) applies to all modes.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "If the expected behavior does not appear, try closing and reopening NotchGlow. Sometimes, you can also exit the app normally (for example, return to the Home screen) and test again without reopening it. Using Android's Force stop is not necessary; if you do use it, you will need to grant Accessibility access again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFF9800)
                    )
                    Text("Battery use: mode 1 is the lowest, mode 2 uses a little more, and mode 3 uses the most.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    DisplayModeOption(
                        title = "1. Limited time",
                        description = "After each notification, the screen stays on for a set time and then turns off.",
                        active = displayMode == RingDisplayMode.LIMITED,
                        onEnable = { displayMode = RingDisplayMode.LIMITED; settings.ringDisplayMode = RingDisplayMode.LIMITED }
                    ) {
                        Text("Keep screen on for: $limitedDurationSec s")
                        Slider(limitedDurationSec.toFloat(), {
                            limitedDurationSec = it.roundToInt().coerceIn(1, 60)
                            settings.limitedDurationMs = limitedDurationSec * 1000
                        }, valueRange = 1f..60f, steps = 58)
                        SwitchRow("Blink during display", limitedBlinkEnabled) {
                            limitedBlinkEnabled = it
                            settings.limitedBlinkEnabled = it
                        }
                        if (limitedBlinkEnabled) {
                            BlinkTimingControls(
                                onSec = limitedBlinkOnSec,
                                offSec = limitedBlinkOffSec,
                                onOnChange = {
                                    limitedBlinkOnSec = it
                                    settings.limitedBlinkOnMs = (it * 1000).roundToInt()
                                },
                                onOffChange = {
                                    limitedBlinkOffSec = it
                                    settings.limitedBlinkOffMs = (it * 1000).roundToInt()
                                }
                            )
                        }
                        SettingGroup {
                            Text("Minimum gap between rings per app", style = MaterialTheme.typography.titleSmall)
                            OptionGrid(listOf(0, 15, 30, 60, 120), 3,
                                isSelected = { cooldownSec == it },
                                label = { if (it == 0) "Off" else "${it}s" },
                                onSelect = {
                                    cooldownSec = it
                                    settings.notificationCooldownSec = it
                                })
                            Text("After a ring ends, further notifications from the same app stay quiet for this long; when the gap ends they are shown together in one ring.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    DisplayModeOption(
                        title = "2. Periodic",
                        description = "Shows the ring for a set time, turns the screen off, then wakes it again after the chosen off time.",
                        active = displayMode == RingDisplayMode.PERIODIC,
                        onEnable = { displayMode = RingDisplayMode.PERIODIC; settings.ringDisplayMode = RingDisplayMode.PERIODIC }
                    ) {
                        Text("Keep screen on for: $periodicOnSec s")
                        Slider(periodicOnSec.toFloat(), {
                            periodicOnSec = it.roundToInt().coerceIn(1, 60)
                            settings.periodicOnMs = periodicOnSec * 1000
                        }, valueRange = 1f..60f, steps = 58)
                        Text("Repeat every: $periodicIntervalMin min")
                        Slider(periodicIntervalMin.toFloat(), {
                            periodicIntervalMin = it.roundToInt().coerceIn(1, 60)
                            settings.periodicIntervalMs = periodicIntervalMin * 60_000
                        }, valueRange = 1f..60f, steps = 58)
                        Text("Number of repeats", style = MaterialTheme.typography.titleSmall)
                        OptionGrid(listOf(1, 2, 3, 5, 10, 0), 3,
                            isSelected = { periodicRepeatCount == it },
                            label = { if (it == 0) "∞" else it.toString() },
                            onSelect = {
                                periodicRepeatCount = it
                                settings.periodicRepeatCount = it
                            })
                        Text(if (periodicRepeatCount == 0) "Unlimited: repeats until you turn the screen on."
                            else "Repeats $periodicRepeatCount time${if (periodicRepeatCount == 1) "" else "s"}.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (exactAlarmOk) {
                            Text("Repeat is scheduled with Android's alarm service, so it still fires while the phone is asleep. In deep Doze Android may stretch the gap to about 9 minutes.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Text("Exact alarm access is off, so repeats may be delayed or skipped while the phone sleeps. Allow the Alarms and reminders permission to make mode 2 repeat on time.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            Button(onClick = { Permissions.openExactAlarmSettings(ctx) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Allow exact alarms")
                            }
                        }
                        SwitchRow("Blink while visible", periodicBlinkEnabled) {
                            periodicBlinkEnabled = it
                            settings.periodicBlinkEnabled = it
                        }
                        if (periodicBlinkEnabled) {
                            BlinkTimingControls(
                                onSec = periodicBlinkOnSec,
                                offSec = periodicBlinkOffSec,
                                onOnChange = {
                                    periodicBlinkOnSec = it
                                    settings.periodicBlinkOnMs = (it * 1000).roundToInt()
                                },
                                onOffChange = {
                                    periodicBlinkOffSec = it
                                    settings.periodicBlinkOffMs = (it * 1000).roundToInt()
                                }
                            )
                        }
                    }
                    DisplayModeOption(
                        title = "3. Always on",
                        description = "Keeps the screen on with the ring until you unlock the phone, or for the selected time limit.",
                        active = displayMode == RingDisplayMode.ALWAYS_ON,
                        onEnable = { displayMode = RingDisplayMode.ALWAYS_ON; settings.ringDisplayMode = RingDisplayMode.ALWAYS_ON }
                    ) {
                        Text("Stay on for", style = MaterialTheme.typography.titleSmall)
                        OptionGrid(listOf(2, 5, 10, 15, 0), 3,
                            isSelected = { alwaysTimeoutMinutes == it },
                            label = { if (it == 0) "∞" else "$it min" },
                            onSelect = {
                                alwaysTimeoutMinutes = it
                                settings.alwaysOnTimeoutMinutes = it
                            })
                        Text(if (alwaysTimeoutMinutes == 0) "Unlimited: stays on until you unlock the phone."
                            else "Turns the screen off after $alwaysTimeoutMinutes minutes if the phone is still locked.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SwitchRow("Blink while waiting for unlock", alwaysBlinkEnabled) {
                            alwaysBlinkEnabled = it
                            settings.alwaysBlinkEnabled = it
                        }
                        if (alwaysBlinkEnabled) {
                            BlinkTimingControls(
                                onSec = alwaysBlinkOnSec,
                                offSec = alwaysBlinkOffSec,
                                onOnChange = {
                                    alwaysBlinkOnSec = it
                                    settings.alwaysBlinkOnMs = (it * 1000).roundToInt()
                                },
                                onOffChange = {
                                    alwaysBlinkOffSec = it
                                    settings.alwaysBlinkOffMs = (it * 1000).roundToInt()
                                }
                            )
                        }
                    }
                }
            }

            item {
                SectionCard("Battery & wake-ups") {
                    Text("These options reduce how often the screen wakes and how much work it does while the ring is visible.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SettingGroup {
                        Text("Blink rendering", style = MaterialTheme.typography.titleSmall)
                        OptionGrid(listOf(BlinkRenderQuality.SMOOTH, BlinkRenderQuality.BALANCED, BlinkRenderQuality.BATTERY_SAVER), 3,
                            isSelected = { blinkQuality == it },
                            label = {
                                when (it) {
                                    BlinkRenderQuality.SMOOTH -> "Smooth"
                                    BlinkRenderQuality.BALANCED -> "Balanced"
                                    BlinkRenderQuality.BATTERY_SAVER -> "Battery saver"
                                }
                            },
                            onSelect = {
                                blinkQuality = it
                                settings.blinkRenderQuality = it
                            })
                        Text("Smooth redraws on every frame. Balanced draws at about 20 fps. Battery saver removes the fade and only redraws when the ring switches between on and off.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SettingGroup {
                        Text("Simultaneous notifications", style = MaterialTheme.typography.titleSmall)
                        OptionGrid(listOf(NotificationMergeStyle.OFF, NotificationMergeStyle.AUTO, NotificationMergeStyle.SEQUENTIAL), 3,
                            isSelected = { mergeStyle == it },
                            label = {
                                when (it) {
                                    NotificationMergeStyle.OFF -> "Off"
                                    NotificationMergeStyle.AUTO -> "Auto"
                                    NotificationMergeStyle.SEQUENTIAL -> "One by one"
                                }
                            },
                            onSelect = {
                                mergeStyle = it
                                settings.mergeSimultaneousStyle = it
                            })
                        Text("Auto merges notifications that arrive together into one screen wake: a single multi-color ring when the apps share the same ring style and color splitting is on, otherwise the rings play one after another in the same screen-on window. Off keeps one wake per notification.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SettingGroup {
                        SwitchRow("Don't wake while the phone is in a pocket", proximityGuard) {
                            proximityGuard = it
                            settings.proximityGuardEnabled = it
                        }
                        Text("Uses the proximity sensor. A notification that arrives while the phone is covered stays quiet, and the ring is shown when you take the phone out (within a minute).",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SettingGroup {
                        SwitchRow("Keep the monitoring notification", keepAliveNotification) {
                            keepAliveNotification = it
                            settings.keepAliveNotificationEnabled = it
                            ServiceHealth.check(ctx)
                        }
                        Text("Shows the ongoing \"NotchGlow is active\" notification that keeps background monitoring at a higher priority. Turning it off removes the notification; phones with strict battery savers may then miss rings.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SettingGroup {
                        SwitchRow("Double-tap to show the real screen", doubleTapReveal) {
                            doubleTapReveal = it
                            settings.doubleTapReveal = it
                        }
                        Text("While the ring is showing, double-tap the upper part of the screen to remove the black overlay and see the normal lock screen. The bottom part is left untouched for fingerprint and swipe-up gestures.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            }
        }
    }
    if (inAppPreviewAllowed) {
        // Anchor the warning to the same camera center as the in-app ring preview.
        // This keeps it beside the cutout while the settings list scrolls underneath.
        val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
        val ringCount = nestedCount.coerceAtLeast(1)
        val outerRadiusDp = manualRadius + settings.gapDp + thickness +
            (ringCount - 1) * (thickness + settings.gapDp * 0.85f)
        val markerSize = 28f
        val markerX = (screenWidthDp * manualX - markerSize / 2f)
            .coerceIn(4f, (screenWidthDp - markerSize - 4f).coerceAtLeast(4f))
        val markerY = manualY + outerRadiusDp + 7f

        val pulse = rememberInfiniteTransition(label = "preview-permission-warning")
        val pulseScale by pulse.animateFloat(
            initialValue = 1f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(tween(650), repeatMode = RepeatMode.Reverse),
            label = "warning-scale"
        )
        val pulseAlpha by pulse.animateFloat(
            initialValue = 0.76f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(650), repeatMode = RepeatMode.Reverse),
            label = "warning-alpha"
        )
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.offset(x = markerX.dp, y = markerY.dp)
                    .size(markerSize.dp)
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                        alpha = pulseAlpha
                    }
                    .clip(CircleShape)
                    .background(Color(0xDD3A2600))
                    .border(1.dp, Color(0xFFFFB300), CircleShape)
                    .clickable { showPreviewPermissionHelp = true },
                contentAlignment = Alignment.Center
            ) {
                Text("⚠", color = Color(0xFFFFC247), fontSize = 17.sp)
            }
        }
    }
    }

    if (showPreviewPermissionHelp) AlertDialog(
        onDismissRequest = { showPreviewPermissionHelp = false },
        title = { Text("Permissions required") },
        text = { Text("This is only an in-app preview. For NotchGlow to work over other apps when notifications arrive, grant Notification access and Accessibility in the Settings tab under Necessary permissions. Open that tab and complete the steps there.") },
        confirmButton = { TextButton(onClick = { showPreviewPermissionHelp = false }) { Text("Got it") } }
    )

    dialogApp?.let { app ->
        var appOn by remember(app.pkg) { mutableStateOf(settings.isAppEnabled(app.pkg)) }
        var color by remember(app.pkg) { mutableStateOf(settings.appColor(app.pkg)) }
        var customized by remember(app.pkg) { mutableStateOf(settings.isAppCustomized(app.pkg)) }
        // No "Default" chip any more: an app without its own choice shows (and follows) the global one.
        var appMotion by remember(app.pkg, rulesVersion) { mutableStateOf(settings.appMotionStyle(app.pkg) ?: motionStyle) }
        var appVisual by remember(app.pkg, rulesVersion) { mutableStateOf(settings.appVisualStyle(app.pkg) ?: visualStyle) }
        var appMultiColorEnabled by remember(app.pkg, rulesVersion) { mutableStateOf(settings.isAppMultiColorEnabled(app.pkg)) }
        var appSegmentCount by remember(app.pkg, rulesVersion) { mutableIntStateOf(settings.appSegmentCount(app.pkg)) }
        var appBlendSegments by remember(app.pkg, rulesVersion) { mutableStateOf(settings.appBlendSegments(app.pkg)) }
        var appNestedRingsEnabled by remember(app.pkg, rulesVersion) { mutableStateOf(settings.isAppNestedRingsEnabled(app.pkg)) }
        var appNestedRingCount by remember(app.pkg, rulesVersion) { mutableIntStateOf(settings.appNestedRingCount(app.pkg)) }
        var appSizeEnabled by remember(app.pkg, rulesVersion) { mutableStateOf(settings.isAppSizeEnabled(app.pkg)) }
        var appThickness by remember(app.pkg, rulesVersion) { mutableStateOf(settings.appThicknessDp(app.pkg)) }
        var appRadius by remember(app.pkg, rulesVersion) { mutableStateOf(settings.appRadiusDp(app.pkg)) }
        // Contact draft lives here (not inside the dialog body) so "Done" can warn about unsaved input.
        var contactName by remember(app.pkg) { mutableStateOf("") }
        var contactColor by remember(app.pkg) { mutableIntStateOf(android.graphics.Color.CYAN) }
        var contactCustomized by remember(app.pkg) { mutableStateOf(false) }
        var contactMotion by remember(app.pkg) { mutableStateOf(settings.appMotionStyle(app.pkg) ?: motionStyle) }
        var contactVisual by remember(app.pkg) { mutableStateOf(settings.effectiveAppVisualStyle(app.pkg)) }
        var contactMultiColorEnabled by remember(app.pkg) { mutableStateOf(false) }
        var contactSegmentCount by remember(app.pkg) { mutableIntStateOf(settings.appSegmentCount(app.pkg)) }
        var contactBlendSegments by remember(app.pkg) { mutableStateOf(settings.appBlendSegments(app.pkg)) }
        var contactSegmentColors by remember(app.pkg) {
            mutableStateOf(List(8) { settings.appSegmentColor(app.pkg, it) })
        }
        var contactNestedRingsEnabled by remember(app.pkg) { mutableStateOf(false) }
        var contactNestedRingCount by remember(app.pkg) { mutableIntStateOf(settings.appNestedRingCount(app.pkg)) }
        var contactNestedColors by remember(app.pkg) {
            mutableStateOf(List(4) { settings.appNestedColor(app.pkg, it) })
        }
        var contactSizeEnabled by remember(app.pkg) { mutableStateOf(false) }
        var contactThickness by remember(app.pkg) { mutableStateOf(settings.appThicknessDp(app.pkg)) }
        var contactRadius by remember(app.pkg) { mutableStateOf(settings.appRadiusDp(app.pkg)) }
        var editingContact by remember(app.pkg) { mutableStateOf<String?>(null) }
        var contactEdited by remember(app.pkg) { mutableStateOf(false) }
        var showUnsavedContact by remember(app.pkg) { mutableStateOf(false) }
        val contactRules = remember(app.pkg, rulesVersion) {
            settings.contactNames(app.pkg).map { it to settings.contactColor(app.pkg, it) }
        }
        val effectiveVisual = if (customized) appVisual else visualStyle
        val appMultiColorSupported = effectiveVisual.supportsMultiColor
        val appNestedRingsSupported = effectiveVisual.supportsNestedRings
        LaunchedEffect(app.pkg, effectiveVisual) {
            if (!appMultiColorSupported && appMultiColorEnabled) { appMultiColorEnabled = false; settings.setAppMultiColorEnabled(app.pkg, false) }
            if (!appNestedRingsSupported && appNestedRingsEnabled) { appNestedRingsEnabled = false; settings.setAppNestedRingsEnabled(app.pkg, false) }
            if (appMotion == RingStyle.SWEEP && !effectiveVisual.supportsSweep) {
                appMotion = RingStyle.SOLID
                settings.setAppMotionStyle(app.pkg, RingStyle.SOLID)
            }
        }
        val effectiveContactVisual = if (contactCustomized) contactVisual else effectiveVisual
        val contactMultiColorSupported = effectiveContactVisual.supportsMultiColor
        val contactNestedRingsSupported = effectiveContactVisual.supportsNestedRings
        // Publish the unsaved contact draft so the live preview shows this contact while editing.
        LaunchedEffect(app.pkg, contactName, contactColor, contactCustomized, contactMotion, contactVisual,
            contactMultiColorEnabled, contactSegmentCount, contactBlendSegments, contactSegmentColors,
            contactNestedRingsEnabled, contactNestedRingCount, contactNestedColors, contactSizeEnabled,
            contactThickness, contactRadius) {
            val trimmed = contactName.trim()
            previewContact = trimmed.ifBlank { null }
            previewContactDraft = if (trimmed.isBlank()) null else ContactPreviewDraft(
                customized = contactCustomized,
                color = contactColor,
                motionStyle = contactMotion,
                visualStyle = contactVisual,
                multiColorEnabled = contactMultiColorEnabled,
                segmentCount = contactSegmentCount,
                blendSegments = contactBlendSegments,
                segmentColors = contactSegmentColors,
                nestedRingsEnabled = contactNestedRingsEnabled,
                nestedRingCount = contactNestedRingCount,
                nestedColors = contactNestedColors,
                sizeEnabled = contactSizeEnabled,
                thicknessDp = contactThickness,
                radiusDp = contactRadius
            )
        }
        LaunchedEffect(app.pkg, effectiveContactVisual, contactCustomized) {
            if (contactCustomized) {
                if (!contactMultiColorSupported && contactMultiColorEnabled) contactMultiColorEnabled = false
                if (!contactNestedRingsSupported && contactNestedRingsEnabled) contactNestedRingsEnabled = false
                if (contactMotion == RingStyle.SWEEP && !effectiveContactVisual.supportsSweep) {
                    contactMotion = RingStyle.SOLID
                }
            }
        }
        fun closeDialog() {
            dialogApp = null
            previewContact = null
            previewContactDraft = null
            rulesVersion++
        }
        fun resetContactDraft() {
            editingContact = null
            contactName = ""
            contactColor = android.graphics.Color.CYAN
            contactCustomized = false
            contactMotion = settings.appMotionStyle(app.pkg) ?: motionStyle
            contactVisual = settings.effectiveAppVisualStyle(app.pkg)
            contactMultiColorEnabled = false
            contactSegmentCount = settings.appSegmentCount(app.pkg)
            contactBlendSegments = settings.appBlendSegments(app.pkg)
            contactSegmentColors = List(8) { settings.appSegmentColor(app.pkg, it) }
            contactNestedRingsEnabled = false
            contactNestedRingCount = settings.appNestedRingCount(app.pkg)
            contactNestedColors = List(4) { settings.appNestedColor(app.pkg, it) }
            contactSizeEnabled = false
            contactThickness = settings.appThicknessDp(app.pkg)
            contactRadius = settings.appRadiusDp(app.pkg)
            contactEdited = false
        }
        fun loadContactDraft(name: String) {
            editingContact = name
            contactName = name
            contactColor = settings.contactColor(app.pkg, name) ?: android.graphics.Color.CYAN
            contactCustomized = settings.isContactCustomized(app.pkg, name)
            contactMotion = settings.contactMotionStyle(app.pkg, name)
                ?: (settings.appMotionStyle(app.pkg) ?: motionStyle)
            contactVisual = settings.contactVisualStyle(app.pkg, name)
                ?: settings.effectiveAppVisualStyle(app.pkg)
            contactMultiColorEnabled = settings.isContactMultiColorEnabled(app.pkg, name)
            contactSegmentCount = settings.contactSegmentCount(app.pkg, name)
            contactBlendSegments = settings.contactBlendSegments(app.pkg, name)
            contactSegmentColors = List(8) { settings.contactSegmentColor(app.pkg, name, it) }
            contactNestedRingsEnabled = settings.isContactNestedRingsEnabled(app.pkg, name)
            contactNestedRingCount = settings.contactNestedRingCount(app.pkg, name)
            contactNestedColors = List(4) { settings.contactNestedColor(app.pkg, name, it) }
            contactSizeEnabled = settings.isContactSizeEnabled(app.pkg, name)
            contactThickness = settings.contactThicknessDp(app.pkg, name)
            contactRadius = settings.contactRadiusDp(app.pkg, name)
            contactEdited = false
        }
        fun saveContact() {
            val name = contactName.trim()
            if (name.isBlank()) return
            val original = editingContact
            if (original != null && !original.trim().equals(name, ignoreCase = true)) {
                settings.deleteContact(app.pkg, original)
            }
            settings.setContactColor(app.pkg, name, contactColor)
            if (contactCustomized) {
                settings.setContactCustomized(app.pkg, name, true)
                settings.setContactMotionStyle(app.pkg, name, contactMotion)
                settings.setContactVisualStyle(app.pkg, name, contactVisual)
                settings.setContactMultiColorEnabled(app.pkg, name, contactMultiColorEnabled)
                if (contactMultiColorEnabled) {
                    settings.setContactSegmentCount(app.pkg, name, contactSegmentCount)
                    settings.setContactBlendSegments(app.pkg, name, contactBlendSegments)
                    for (index in 0 until contactSegmentCount) {
                        settings.setContactSegmentColor(app.pkg, name, index,
                            contactSegmentColors.getOrElse(index) { settings.appSegmentColor(app.pkg, index) })
                    }
                }
                settings.setContactNestedRingsEnabled(app.pkg, name, contactNestedRingsEnabled)
                if (contactNestedRingsEnabled) {
                    settings.setContactNestedRingCount(app.pkg, name, contactNestedRingCount)
                    for (index in 0 until contactNestedRingCount) {
                        settings.setContactNestedColor(app.pkg, name, index,
                            contactNestedColors.getOrElse(index) { settings.appNestedColor(app.pkg, index) })
                    }
                }
                settings.setContactSizeEnabled(app.pkg, name, contactSizeEnabled)
                if (contactSizeEnabled) {
                    settings.setContactThicknessDp(app.pkg, name, contactThickness)
                    settings.setContactRadiusDp(app.pkg, name, contactRadius)
                }
            } else {
                settings.clearContactCustomization(app.pkg, name)
            }
            resetContactDraft()
            rulesVersion++
            previewTick++
        }
        // Done / outside tap / back: never silently drop a contact the user was typing or editing.
        fun requestClose() {
            val unsaved = contactName.isNotBlank() && (editingContact == null || contactEdited)
            if (unsaved) showUnsavedContact = true else closeDialog()
        }
        val fixedPalette = effectiveVisual in RingStyle.fixedPaletteStyles
        val dialogScroll = rememberScrollState()

        AlertDialog(
            onDismissRequest = { requestClose() },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            containerColor = CardGray,
            title = { Text(app.label) },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 600.dp).verticalScroll(dialogScroll),
                    verticalArrangement = Arrangement.spacedBy(GroupGap)
                ) {
                    SwitchRow("Show ring for this app", appOn) { appOn = it; settings.setAppEnabled(app.pkg, it); previewTick++ }
                    // With the ring off nothing below would ever run, so none of it is shown.
                    if (appOn) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
                            OptionChip("Use general settings", !customized, Modifier.weight(1f)) {
                                customized = false; settings.setAppCustomized(app.pkg, false); previewTick++
                            }
                            OptionChip("Customize", customized, Modifier.weight(1f)) {
                                customized = true; settings.setAppCustomized(app.pkg, true)
                                if (settings.appVisualStyle(app.pkg) == null) settings.setAppVisualStyle(app.pkg, appVisual)
                                previewTick++
                            }
                        }
                        val colorGroup: @Composable () -> Unit = {
                            LabeledGroup("Ring color for this app") {
                                ColorPalette(color ?: 0, enabled = !fixedPalette,
                                    onPick = { color = it; settings.setAppColor(app.pkg, it); previewTick++ },
                                    onDefault = { color = null; settings.setAppColor(app.pkg, null); previewTick++ })
                            }
                        }
                        val motionGroup: @Composable () -> Unit = {
                            MotionEffects(appMotion, effectiveVisual) { appMotion = it; settings.setAppMotionStyle(app.pkg, it); previewTick++ }
                        }
                        if (customized) {
                            // Same order as the main menu: motion, visual, then color below the modes.
                            motionGroup()
                            VisualEffects(appVisual) { option ->
                                appVisual = option; settings.setAppVisualStyle(app.pkg, option)
                                if (!option.supportsMultiColor) { appMultiColorEnabled = false; settings.setAppMultiColorEnabled(app.pkg, false) }
                                if (!option.supportsNestedRings) { appNestedRingsEnabled = false; settings.setAppNestedRingsEnabled(app.pkg, false) }
                                if (appMotion == RingStyle.SWEEP && !option.supportsSweep) {
                                    appMotion = RingStyle.SOLID; settings.setAppMotionStyle(app.pkg, RingStyle.SOLID)
                                }
                                previewTick++
                            }
                            colorGroup()
                        } else {
                            colorGroup()
                            motionGroup()
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(LabelGap)) {
                            SwitchRow("Use app-specific multi-color sections", appMultiColorEnabled, enabled = appMultiColorSupported) {
                                appMultiColorEnabled = it
                                settings.setAppMultiColorEnabled(app.pkg, it)
                                previewTick++
                            }
                            if (!appMultiColorSupported) Text("${styleLabel(effectiveVisual)} does not support multi-color sections.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            if (appMultiColorEnabled && appMultiColorSupported) {
                                Text("Number of sections: $appSegmentCount")
                                Slider(
                                    appSegmentCount.toFloat(),
                                    {
                                        appSegmentCount = it.roundToInt().coerceIn(1, 8)
                                        settings.setAppSegmentCount(app.pkg, appSegmentCount)
                                        previewTick++
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    valueRange = 1f..8f,
                                    steps = 6
                                )
                                if (appSegmentCount > 1) {
                                    SwitchRow("Blend this app's section colors", appBlendSegments) {
                                        appBlendSegments = it
                                        settings.setAppBlendSegments(app.pkg, it)
                                        previewTick++
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        for (index in 0 until appSegmentCount) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text("Section ${index + 1} color")
                                                ColorPalette(remember(index, colorRefresh) { settings.appSegmentColor(app.pkg, index) }, onPick = {
                                                    settings.setAppSegmentColor(app.pkg, index, it)
                                                    colorRefresh++; previewTick++
                                                }, onDefault = {
                                                    settings.resetAppSegmentColor(app.pkg, index)
                                                    colorRefresh++; previewTick++
                                                })
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(LabelGap)) {
                            SwitchRow("Use app-specific nested rings", appNestedRingsEnabled, enabled = appNestedRingsSupported) {
                                appNestedRingsEnabled = it
                                settings.setAppNestedRingsEnabled(app.pkg, it)
                                previewTick++
                            }
                            if (!appNestedRingsSupported) Text("${styleLabel(effectiveVisual)} does not support multiple nested rings.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            if (appNestedRingsEnabled && appNestedRingsSupported) {
                                Text("Number of rings: $appNestedRingCount")
                                Slider(
                                    appNestedRingCount.toFloat(),
                                    {
                                        appNestedRingCount = it.roundToInt().coerceIn(1, 4)
                                        settings.setAppNestedRingCount(app.pkg, appNestedRingCount)
                                        previewTick++
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    valueRange = 1f..4f,
                                    steps = 2
                                )
                                if (appNestedRingCount > 1) {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        for (index in 0 until appNestedRingCount) {
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text("Ring ${index + 1} color")
                                                ColorPalette(remember(index, colorRefresh) { settings.appNestedColor(app.pkg, index) }, onPick = {
                                                    settings.setAppNestedColor(app.pkg, index, it)
                                                    colorRefresh++; previewTick++
                                                }, onDefault = {
                                                    settings.resetAppNestedColor(app.pkg, index)
                                                    colorRefresh++; previewTick++
                                                })
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (customized) {
                            Column(verticalArrangement = Arrangement.spacedBy(LabelGap)) {
                                SwitchRow("Use app-specific ring size", appSizeEnabled) {
                                    appSizeEnabled = it
                                    settings.setAppSizeEnabled(app.pkg, it)
                                    if (it) { appThickness = settings.appThicknessDp(app.pkg); appRadius = settings.appRadiusDp(app.pkg) }
                                    previewTick++
                                }
                                if (appSizeEnabled) {
                                    SizeSlider("Ring thickness: ${"%.1f".format(appThickness)} dp", appThickness, 1f..10f,
                                        enabled = effectiveVisual.supportsThickness) {
                                        appThickness = it; settings.setAppThicknessDp(app.pkg, it); previewTick++
                                    }
                                    Text("Cutout radius: ${appRadius.roundToInt()} dp")
                                    Slider(appRadius, { appRadius = it; settings.setAppRadiusDp(app.pkg, it); previewTick++ }, valueRange = 5f..32f)
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        Column(verticalArrangement = Arrangement.spacedBy(LabelGap)) {
                            SubHeading("Contact-specific settings")
                            Text("A contact can either use this app's appearance and only change its ring color, or be fully customized with the same options as an app: motion, visual effect, color, multi-color sections, nested rings and ring size. Enter the sender name as it appears in notifications. A matching contact rule has the highest priority. Sender matching depends on what the messaging app exposes to Android.", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedTextField(
                            value = contactName,
                            onValueChange = { contactName = it; contactEdited = true },
                            label = { Text("Contact or sender name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
                            OptionChip("Use app settings", !contactCustomized, Modifier.weight(1f)) {
                                contactCustomized = false
                                contactEdited = true
                            }
                            OptionChip("Customize", contactCustomized, Modifier.weight(1f)) {
                                if (!contactCustomized) {
                                    contactMotion = appMotion
                                    contactVisual = effectiveVisual
                                    contactSegmentCount = settings.appSegmentCount(app.pkg)
                                    contactBlendSegments = settings.appBlendSegments(app.pkg)
                                    contactSegmentColors = List(8) { settings.appSegmentColor(app.pkg, it) }
                                    contactNestedRingCount = settings.appNestedRingCount(app.pkg)
                                    contactNestedColors = List(4) { settings.appNestedColor(app.pkg, it) }
                                    contactThickness = settings.appThicknessDp(app.pkg)
                                    contactRadius = settings.appRadiusDp(app.pkg)
                                }
                                contactCustomized = true
                                contactEdited = true
                            }
                        }
                        val contactFixedPalette = effectiveContactVisual in RingStyle.fixedPaletteStyles
                        LabeledGroup("Contact color") {
                            ColorPalette(contactColor, enabled = !contactFixedPalette,
                                onPick = { contactColor = it; contactEdited = true })
                        }
                        if (contactCustomized) {
                            MotionEffects(contactMotion, effectiveContactVisual) {
                                contactMotion = it
                                contactEdited = true
                            }
                            VisualEffects(contactVisual) { option ->
                                contactVisual = option
                                contactEdited = true
                                if (!option.supportsMultiColor) contactMultiColorEnabled = false
                                if (!option.supportsNestedRings) contactNestedRingsEnabled = false
                                if (contactMotion == RingStyle.SWEEP && !option.supportsSweep) {
                                    contactMotion = RingStyle.SOLID
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(LabelGap)) {
                                SwitchRow("Use contact-specific multi-color sections", contactMultiColorEnabled, enabled = contactMultiColorSupported) {
                                    contactMultiColorEnabled = it
                                    contactEdited = true
                                }
                                if (!contactMultiColorSupported) Text("${styleLabel(effectiveContactVisual)} does not support multi-color sections.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                if (contactMultiColorEnabled && contactMultiColorSupported) {
                                    Text("Number of sections: $contactSegmentCount")
                                    Slider(
                                        contactSegmentCount.toFloat(),
                                        {
                                            contactSegmentCount = it.roundToInt().coerceIn(1, 8)
                                            contactEdited = true
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        valueRange = 1f..8f,
                                        steps = 6
                                    )
                                    if (contactSegmentCount > 1) {
                                        SwitchRow("Blend this contact's section colors", contactBlendSegments) {
                                            contactBlendSegments = it
                                            contactEdited = true
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            for (index in 0 until contactSegmentCount) {
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text("Section ${index + 1} color")
                                                    ColorPalette(
                                                        contactSegmentColors.getOrElse(index) { settings.appSegmentColor(app.pkg, index) },
                                                        onPick = { picked ->
                                                            contactSegmentColors = contactSegmentColors.toMutableList().also { it[index] = picked }
                                                            contactEdited = true
                                                        },
                                                        onDefault = {
                                                            contactSegmentColors = contactSegmentColors.toMutableList().also {
                                                                it[index] = settings.appSegmentColor(app.pkg, index)
                                                            }
                                                            contactEdited = true
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(LabelGap)) {
                                SwitchRow("Use contact-specific nested rings", contactNestedRingsEnabled, enabled = contactNestedRingsSupported) {
                                    contactNestedRingsEnabled = it
                                    contactEdited = true
                                }
                                if (!contactNestedRingsSupported) Text("${styleLabel(effectiveContactVisual)} does not support multiple nested rings.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                if (contactNestedRingsEnabled && contactNestedRingsSupported) {
                                    Text("Number of rings: $contactNestedRingCount")
                                    Slider(
                                        contactNestedRingCount.toFloat(),
                                        {
                                            contactNestedRingCount = it.roundToInt().coerceIn(1, 4)
                                            contactEdited = true
                                        },
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        valueRange = 1f..4f,
                                        steps = 2
                                    )
                                    if (contactNestedRingCount > 1) {
                                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            for (index in 0 until contactNestedRingCount) {
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text("Ring ${index + 1} color")
                                                    ColorPalette(
                                                        contactNestedColors.getOrElse(index) { settings.appNestedColor(app.pkg, index) },
                                                        onPick = { picked ->
                                                            contactNestedColors = contactNestedColors.toMutableList().also { it[index] = picked }
                                                            contactEdited = true
                                                        },
                                                        onDefault = {
                                                            contactNestedColors = contactNestedColors.toMutableList().also {
                                                                it[index] = settings.appNestedColor(app.pkg, index)
                                                            }
                                                            contactEdited = true
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(LabelGap)) {
                                SwitchRow("Use contact-specific ring size", contactSizeEnabled) {
                                    contactSizeEnabled = it
                                    contactEdited = true
                                }
                                if (contactSizeEnabled) {
                                    SizeSlider("Ring thickness: ${"%.1f".format(contactThickness)} dp", contactThickness, 1f..10f,
                                        enabled = effectiveContactVisual.supportsThickness) {
                                        contactThickness = it
                                        contactEdited = true
                                    }
                                    Text("Cutout radius: ${contactRadius.roundToInt()} dp")
                                    Slider(contactRadius, {
                                        contactRadius = it
                                        contactEdited = true
                                    }, valueRange = 5f..32f)
                                }
                            }
                        }
                        Button(
                            onClick = { saveContact() },
                            enabled = contactName.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (editingContact != null) "Update contact setting" else "Save contact setting") }
                        if (editingContact != null) {
                            TextButton(onClick = { resetContactDraft() }, modifier = Modifier.fillMaxWidth()) {
                                Text("Cancel editing")
                            }
                        }
                        if (contactRules.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                contactRules.forEach { (name, ruleColor) ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(22.dp).clip(CircleShape).background(Color(ruleColor ?: android.graphics.Color.CYAN)))
                                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                            Text(name)
                                            if (settings.isContactCustomized(app.pkg, name)) {
                                                Text("Customized", style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                        TextButton(onClick = {
                                            loadContactDraft(name)
                                            uiScope.launch { dialogScroll.animateScrollTo(0) }
                                        }) { Text("Edit") }
                                        TextButton(onClick = {
                                            settings.deleteContact(app.pkg, name)
                                            if (editingContact.equals(name, ignoreCase = true)) resetContactDraft()
                                            rulesVersion++
                                        }) { Text("Remove") }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ requestClose() }) { Text("Done") } },
            dismissButton = {
                TextButton({ color = null; settings.setAppColor(app.pkg, null); previewTick++; requestClose() }) {
                    Text("Use default color")
                }
            }
        )
        if (showUnsavedContact) {
            AlertDialog(
                onDismissRequest = { showUnsavedContact = false },
                title = { Text("Contact not saved") },
                text = { Text("You entered the contact \"${contactName.trim()}\" but haven't saved its settings. Do you want to exit without saving, or save the contact settings first?") },
                confirmButton = {
                    TextButton({ saveContact(); showUnsavedContact = false; closeDialog() }) { Text("Save and exit") }
                },
                dismissButton = {
                    TextButton({ resetContactDraft(); showUnsavedContact = false; closeDialog() }) { Text("Exit without saving") }
                }
            )
        }
    }
}

private data class ImportedPixelArt(val name: String, val rows: Int, val columns: Int, val colors: List<Int>)

/**
 * Prompt shown in the "AI-assisted design" card. The user copies it, appends a description of
 * the drawing and pastes it into any AI chat. The AI must answer with the JSON format that
 * [parseAiPixelArt] reads back, so the reply can be imported straight onto the canvas.
 */
private const val AI_PIXEL_ART_PROMPT = """You are a pixel-art designer for a tiny LED matrix that glows around a phone camera.
DELIVERY RULE: Your answer must be a downloadable FILE, not text in the chat. Create a file named "pixel-art.json" that contains the JSON object described below, and hand that file to the user as an attachment or download link (use your file, code or document tool if you have one). Do not type the JSON into the chat, do not put it in a code block, and do not write any explanation before or after the file.

The file "pixel-art.json" must contain exactly this JSON format:
{
  "name": "short title, max 24 characters",
  "columns": 20,
  "rows": 20,
  "palette": { "K": "#1A1A1A", "R": "#FF1744", "W": "#FFFFFF" },
  "pixels": [
    "KKKKKKKKKKKKKKKKKKKK",
    "K..................K",
    "K..................K",
    "K....RR......RR....K",
    "K....RR......RR....K",
    "K..................K",
    "K..................K",
    "K..................K",
    "K...R..........R...K",
    "K....RR......RR....K",
    "K.....RRRRRRRR.....K",
    "K..................K",
    "K..................K",
    "K..................K",
    "K..................K",
    "K..................K",
    "K..................K",
    "K..................K",
    "K..................K",
    "KKKKKKKKKKKKKKKKKKKK"
  ]
}

Rules:
1. The default grid is 20 x 20: "columns": 20 and "rows": 20. Every string in "pixels" must have exactly "columns" characters and there must be exactly "rows" strings.
2. "columns" and "rows" must stay between 3 and 100. Use 20 x 20 unless the human filled in the Length or Width line in the user note below; if only one of them is filled, keep the other one at 20; if a value is outside 3 to 100, ignore it and use 20.
3. Each character in "pixels" is a key of "palette". Use "." for an empty (transparent) cell. Use 2 to 8 colors, each written as a 6-digit hex color like "#FF1744".
4. Use single characters as palette keys (letters or digits) and keep the drawing simple, centered and readable on a small grid.
5. The file "pixel-art.json" must contain only the JSON object: no markdown, no code fences, no comments and no extra text.

=== NOTE FOR THE HUMAN USER - NOT PART OF THE DESIGN REQUEST. THE AI MUST NOT DRAW OR DESCRIBE THIS BLOCK; IT ONLY READS THE LENGTH AND WIDTH VALUES BELOW. ===
The default matrix is 20 x 20. If you want the default size, leave Length and Width empty. If you want a different size, write the numbers after Length (rows) and Width (columns), between 3 and 100.
Length (rows):
Width (columns):
=== END OF NOTE FOR THE HUMAN USER ===

Design request: [Describe what you want to draw here.]"""

private fun parsePixelColor(value: String?): Int? {
    val text = value?.trim().orEmpty()
    if (text.isEmpty()) return null
    if (text.equals("transparent", ignoreCase = true) || text.equals("none", ignoreCase = true)) return 0
    val hex = text.removePrefix("#")
    val argb = when (hex.length) {
        3 -> "FF" + hex.map { "$it$it" }.joinToString("")
        6 -> "FF$hex"
        8 -> hex
        else -> return null
    }
    return argb.toLongOrNull(16)?.toInt()
}

/** Reads the JSON answered by an AI chat and turns it into a grid the canvas can draw. */
private fun parseAiPixelArt(raw: String): ImportedPixelArt? {
    val start = raw.indexOf('{')
    val end = raw.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    val json = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull() ?: return null
    val name = json.optString("name", "").trim().take(40)

    val legend = mutableMapOf<Char, Int>()
    for (key in listOf("palette", "legend", "colorsMap")) {
        val obj = json.optJSONObject(key) ?: continue
        val keys = obj.keys()
        while (keys.hasNext()) {
            val entry = keys.next()
            val ch = entry.trim().firstOrNull() ?: continue
            val color = parsePixelColor(obj.optString(entry)) ?: continue
            legend[ch] = color
        }
    }

    var grid: JSONArray? = null
    for (key in listOf("pixels", "grid", "map", "rows")) {
        val arr = json.optJSONArray(key) ?: continue
        if (arr.length() > 0 && arr.opt(0) is String) { grid = arr; break }
    }

    var rows = json.optInt("rows", json.optInt("height", 0))
    var columns = json.optInt("columns", json.optInt("width", 0))
    val g = grid
    if (g != null) {
        rows = g.length()
        columns = (0 until g.length()).maxOfOrNull { g.optString(it).length } ?: 0
    }
    if (rows !in 3..100 || columns !in 3..100) return null

    val colors = MutableList(rows * columns) { 0 }
    if (g != null) {
        for (r in 0 until rows) {
            val line = g.optString(r)
            for (c in 0 until minOf(columns, line.length)) {
                val ch = line[c]
                if (ch == '.' || ch == ' ' || ch == '_' || ch == '0') continue
                val color = legend[ch] ?: continue
                colors[r * columns + c] = if (color == 0) 0 else color or (0xFF shl 24)
            }
        }
    } else {
        val arr = json.optJSONArray("colors") ?: json.optJSONArray("cells") ?: return null
        if (arr.length() < rows * columns) return null
        for (i in 0 until rows * columns) {
            colors[i] = when (val item = arr.opt(i)) {
                is Number -> item.toInt().let { if (it == 0) 0 else it or (0xFF shl 24) }
                is String -> parsePixelColor(item) ?: 0
                else -> 0
            }
        }
    }
    if (colors.all { it == 0 }) return null
    return ImportedPixelArt(name, rows, columns, colors)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PixelArtScreen(settings: RingSettings, apps: List<AppInfo>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(settings.pixelArtMode) }
    var defaultDesignId by remember { mutableStateOf(settings.pixelArtDefaultDesignId) }
    val densityScope = LocalDensity.current
    val density = densityScope.density
    val canvasCache = remember { PixelArtCanvasCache() }
    fun setMode(next: PixelArtMode) {
        mode = next
        settings.pixelArtMode = next
        ServiceHealth.check(context)
    }
    // Restore the selected gallery item's identity when this tab is recreated.
    // App/contact rules reference this stable ID, not a snapshot of the artwork.
    val initialEditingDesign = remember { settings.pixelArtDesign(settings.selectedPixelArtDesignId) }
    var rows by remember { mutableIntStateOf(initialEditingDesign?.rows ?: settings.pixelArtRows) }
    var columns by remember { mutableIntStateOf(initialEditingDesign?.columns ?: settings.pixelArtColumns) }
    var selectedColor by remember { mutableIntStateOf(settings.pixelArtSelectedColor) }
    var cells by remember { mutableStateOf(initialEditingDesign?.colors ?: settings.pixelArtColors()) }
    var undoStack by remember { mutableStateOf<List<List<Int>>>(emptyList()) }
    var designName by remember { mutableStateOf(initialEditingDesign?.name.orEmpty()) }
    // A built-in preset is only ever shown on the canvas as a read-only preview (presetViewId) or
    // copied for editing (copiedFromPreset). editingId therefore never points at a preset, so
    // Save can only create a new gallery entry and the 24 presets stay untouched.
    var editingId by remember {
        mutableStateOf<String?>(initialEditingDesign?.id?.takeUnless { PresetPixelArt.isPreset(it) })
    }
    var presetViewId by remember {
        mutableStateOf<String?>(initialEditingDesign?.id?.takeIf { PresetPixelArt.isPreset(it) })
    }
    var copiedFromPreset by remember { mutableStateOf<String?>(null) }
    var locked by remember { mutableStateOf(initialEditingDesign != null) }
    var designs by remember { mutableStateOf(settings.pixelArtDesigns()) }
    // Presets first, then the user's own designs: used by every "choose a design by name" menu.
    val allDesigns = PresetPixelArt.designs + designs
    var deleteDesign by remember { mutableStateOf<String?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var canvasTool by remember { mutableStateOf(CanvasTool.PAINT) }
    var compact by remember { mutableStateOf(settings.pixelArtCompact) }
    var pixelArtBrightnessPercent by remember { mutableIntStateOf(settings.pixelArtAlwaysOnBrightnessPercent) }
    var pixelAppSearch by remember { mutableStateOf("") }
    var dialogPixelApp by remember { mutableStateOf<AppInfo?>(null) }
    var assignmentRefresh by remember { mutableIntStateOf(0) }
    var confirmAction by remember { mutableStateOf<String?>(null) }
    var importScrollTick by remember { mutableIntStateOf(0) }
    val appSearchRequester = remember { BringIntoViewRequester() }
    val canvasRequester = remember { BringIntoViewRequester() }
    // Persisting the whole grid as a text preference on every touch event is slow for large
    // designs, so writes are coalesced and flushed when leaving the tab.
    var persistTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(persistTick) {
        if (persistTick == 0) return@LaunchedEffect
        delay(200)
        settings.setPixelArtColors(cells)
    }
    DisposableEffect(Unit) {
        onDispose { settings.setPixelArtColors(cells) }
    }

    LaunchedEffect(pixelAppSearch) {
        if (pixelAppSearch.isNotBlank()) {
            delay(100)
            appSearchRequester.bringIntoView()
        }
    }
    // After a successful AI import, scroll the drawing canvas into view so the imported art is visible.
    LaunchedEffect(importScrollTick) {
        if (importScrollTick > 0) {
            delay(250)
            canvasRequester.bringIntoView()
        }
    }

    fun snapshot() {
        undoStack = (undoStack + listOf(cells.toList())).takeLast(40)
    }
    fun paintCell(index: Int, color: Int) {
        if (locked || index !in cells.indices || cells[index] == color) return
        cells = cells.toMutableList().also { it[index] = color }
        persistTick++
    }
    fun undo() {
        val previous = undoStack.lastOrNull() ?: return
        undoStack = undoStack.dropLast(1)
        cells = previous
        settings.setPixelArtColors(cells)
    }
    fun resizeGrid(nextRows: Int, nextColumns: Int) {
        if (locked || (nextRows == rows && nextColumns == columns)) return
        val resized = MutableList(nextRows * nextColumns) { 0 }
        for (row in 0 until minOf(rows, nextRows)) {
            for (column in 0 until minOf(columns, nextColumns)) {
                resized[row * nextColumns + column] = cells.getOrElse(row * columns + column) { 0 }
            }
        }
        rows = nextRows
        columns = nextColumns
        cells = resized
        settings.setPixelArtGrid(nextRows, nextColumns, resized)
        undoStack = emptyList()
        panX = 0f
        panY = 0f
    }
    fun saveDesign() {
        val name = designName.trim()
        if (PresetPixelArt.isPresetName(name)) {
            Toast.makeText(context, "That name belongs to a built-in design. Choose a new name.", Toast.LENGTH_LONG).show()
            return
        }
        if (editingId == null) {
            // A new entry (including a copy of a preset) needs its own, unused name.
            if (name.isBlank() && copiedFromPreset != null) {
                Toast.makeText(context, "Enter a new name to save this copy.", Toast.LENGTH_LONG).show()
                return
            }
            if (name.isNotBlank() && designs.any { it.name.equals(name, ignoreCase = true) }) {
                Toast.makeText(context, "A saved design already uses this name. Choose a new name.", Toast.LENGTH_LONG).show()
                return
            }
        }
        val id = settings.savePixelArtDesign(name, rows, columns, cells, existingId = editingId)
        editingId = id
        presetViewId = null
        copiedFromPreset = null
        designName = settings.pixelArtDesign(id)?.name ?: name
        designs = settings.pixelArtDesigns()
        locked = true
        Toast.makeText(context, "Pixel Art saved", Toast.LENGTH_SHORT).show()
    }
    fun loadDesign(id: String) {
        val design = settings.pixelArtDesign(id) ?: return
        editingId = design.id
        designName = design.name
        rows = design.rows
        columns = design.columns
        cells = design.colors
        settings.resizePixelArtGrid(rows, columns)
        settings.setPixelArtColors(cells)
        settings.selectedPixelArtDesignId = design.id
        undoStack = emptyList()
        presetViewId = null
        copiedFromPreset = null
        locked = false
        zoom = 1f
        panX = 0f
        panY = 0f
        canvasTool = CanvasTool.PAINT
    }
    // Tap on a preset: show it read-only and make it the selected design. The preset itself is
    // never written to; settings only receives a scratch copy of its pixels.
    // edit = true (the pencil): unlock that copy with an empty name, so it must be saved as new.
    fun loadPreset(design: app.notchglow.data.PixelArtDesign, edit: Boolean) {
        rows = design.rows
        columns = design.columns
        cells = design.colors
        settings.resizePixelArtGrid(rows, columns)
        settings.setPixelArtColors(cells)
        settings.selectedPixelArtDesignId = design.id
        undoStack = emptyList()
        editingId = null
        zoom = 1f
        panX = 0f
        panY = 0f
        canvasTool = CanvasTool.PAINT
        if (edit) {
            presetViewId = null
            copiedFromPreset = design.name
            designName = ""
            locked = false
        } else {
            presetViewId = design.id
            copiedFromPreset = null
            designName = design.name
            locked = true
        }
    }
    fun unlockForEditing() {
        val preset = presetViewId?.let { PresetPixelArt.byId(it) }
        if (preset != null) {
            loadPreset(preset, edit = true)
        } else {
            locked = false
            canvasTool = CanvasTool.PAINT
        }
    }
    /** Button zoom keeps the middle of the canvas in the middle while the scale changes. */
    fun applyZoom(next: Float) {
        val clamped = next.coerceIn(MinCanvasZoom, MaxCanvasZoom)
        if (clamped == zoom) return
        val ratio = clamped / zoom
        zoom = clamped
        panX *= ratio
        panY *= ratio
    }
    fun clearCanvas() {
        snapshot()
        cells = List(rows * columns) { 0 }
        settings.setPixelArtColors(cells)
    }
    fun newDesign() {
        cells = List(rows * columns) { 0 }
        settings.setPixelArtColors(cells)
        undoStack = emptyList()
        editingId = null
        presetViewId = null
        copiedFromPreset = null
        settings.selectedPixelArtDesignId = null
        designName = ""
        locked = false
        zoom = 1f
        panX = 0f
        panY = 0f
        canvasTool = CanvasTool.PAINT
    }
    val importPixelArtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            val imported = text?.let { parseAiPixelArt(it) }
            if (imported == null) {
                Toast.makeText(context, "This file is not a valid Pixel Art JSON. Copy the prompt and ask the AI again.", Toast.LENGTH_LONG).show()
            } else {
                settings.resizePixelArtGrid(imported.rows, imported.columns)
                settings.setPixelArtColors(imported.colors)
                rows = imported.rows
                columns = imported.columns
                cells = imported.colors
                designName = imported.name
                editingId = null
                presetViewId = null
                copiedFromPreset = null
                settings.selectedPixelArtDesignId = null
                undoStack = emptyList()
                locked = false
                zoom = 1f
                panX = 0f
                panY = 0f
                canvasTool = CanvasTool.PAINT
                importScrollTick++
                Toast.makeText(context, "Pixel Art imported. Tap Save to add it to the Saved gallery.", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Text("Pixel Art", style = MaterialTheme.typography.headlineMedium)
            Text("Designs are saved in your gallery. After saving, a design is protected from accidental edits; tap the pencil to change it.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CardGray),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeading("Settings")
                PixelArtModeDropdown(mode, onSelect = { setMode(it) })
                Text(when (mode) {
                    PixelArtMode.WITH_RING -> "Pixel Art and the camera ring work together, using the same timing and blinking as the ring, with its own brightness setting below."
                    PixelArtMode.ALONE -> "Only Pixel Art is shown; the camera ring stays hidden. Timing and blinking follow the ring settings; brightness has its own setting below."
                    PixelArtMode.OFF -> "Pixel Art is disabled. The camera ring works normally."
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PixelArtDefaultDesignDropdown(allDesigns, defaultDesignId) { id ->
                    defaultDesignId = id
                    settings.pixelArtDefaultDesignId = id
                }
                Text("Used whenever an app or contact has no design of its own.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Canvas layout", style = MaterialTheme.typography.titleSmall)
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ChipGap)
                ) {
                    OptionChip("Full screen", selected = !compact, modifier = Modifier.weight(1f)) {
                        compact = false
                        settings.pixelArtCompact = false
                    }
                    OptionChip("Compact", selected = compact, modifier = Modifier.weight(1f)) {
                        compact = true
                        settings.pixelArtCompact = true
                    }
                }
                SettingGroup {
                    Text("Pixel Art brightness: $pixelArtBrightnessPercent%")
                    Slider(
                        pixelArtBrightnessPercent.toFloat(),
                        {
                            pixelArtBrightnessPercent = it.roundToInt().coerceIn(0, 100)
                            settings.pixelArtAlwaysOnBrightnessPercent = pixelArtBrightnessPercent
                        },
                        valueRange = 0f..100f,
                        steps = 99
                    )
                    Text("Controls the phone display brightness whenever Pixel Art is shown. It is separate from the ring brightness in the Notch Glow tab (Light appearance). This is an AOD-like fallback, not hardware Always-On Display, and it can use more battery.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BrightnessPermissionNote()
                }
                Text("Pixel Art follows the ring's Notification display mode and per-app selection. It has no separate timer or blink settings; its brightness can be adjusted separately above.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CardGray),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeading("Preset gallery")
                Text("Built-in designs (30 × 30 to 60 × 60). They cannot be deleted or changed. Tap one to select it, or tap ✎ to edit a copy on the canvas; the copy must be saved under a new name and appears in the Saved gallery below.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ScrollableGalleryRow {
                    PresetPixelArt.designs.forEachIndexed { index, design ->
                        Column(Modifier.width(112.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val selected = settings.selectedPixelArtDesignId == design.id
                            Box(
                                Modifier.size(88.dp).clip(RoundedCornerShape(8.dp))
                                    .border(if (selected) 2.dp else 1.dp,
                                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        RoundedCornerShape(8.dp))
                                    .clickable { loadPreset(design, edit = false) }
                            ) {
                                Canvas(Modifier.fillMaxSize().background(Color.Black)) {
                                    val scale = minOf(size.width / design.columns, size.height / design.rows)
                                    val offsetX = (size.width - scale * design.columns) / 2f
                                    val offsetY = (size.height - scale * design.rows) / 2f
                                    design.colors.forEachIndexed { cellIndex, cellColor ->
                                        if (cellColor != 0) {
                                            val col = cellIndex % design.columns
                                            val row = cellIndex / design.columns
                                            drawRoundRect(Color(cellColor),
                                                Offset(offsetX + col * scale + 0.5.dp.toPx(), offsetY + row * scale + 0.5.dp.toPx()),
                                                androidx.compose.ui.geometry.Size((scale - 1.dp.toPx()).coerceAtLeast(1f), (scale - 1.dp.toPx()).coerceAtLeast(1f)),
                                                CornerRadius(1.dp.toPx()))
                                        }
                                    }
                                }
                                // Edit only: there is intentionally no delete control on presets.
                                Box(Modifier.align(Alignment.BottomStart).padding(4.dp).size(28.dp)
                                    .clip(CircleShape).background(Color(0xDD000000))
                                    .clickable { loadPreset(design, edit = true) }, contentAlignment = Alignment.Center) {
                                    Text("✎", color = Color.White, style = MaterialTheme.typography.titleSmall)
                                }
                            }
                            Text("${index + 1}. ${design.name}", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }
        }

        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CardGray),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val buttonWidth = (maxWidth - ChipGap * 2) / 3
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeading("Drawing")
                    Text("LED matrix · $columns × $rows", style = MaterialTheme.typography.titleSmall)
                    Text("Rows: $rows")
                    Slider(rows.toFloat(), { resizeGrid(it.roundToInt().coerceIn(3, 100), columns) }, enabled = !locked, valueRange = 3f..100f, steps = 96)
                    Text("Columns: $columns")
                    Slider(columns.toFloat(), { resizeGrid(rows, it.roundToInt().coerceIn(3, 100)) }, enabled = !locked, valueRange = 3f..100f, steps = 96)
                    fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
                    val divisor = gcd(columns, rows).coerceAtLeast(1)
                    Text("Canvas ratio: ${columns / divisor}:${rows / divisor}. The drawing surface follows the selected row and column counts. New installations start at 9:16.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ColorPalette(selectedColor, onPick = { selectedColor = it; settings.pixelArtSelectedColor = it }, onEraser = {
                        selectedColor = 0
                        settings.pixelArtSelectedColor = 0
                    }, colors = pixelArtPalette)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
                        Text(if (selectedColor == 0) "Eraser" else "#%06X".format(0xFFFFFF and selectedColor),
                            style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                        OptionChip("↶ Undo", selected = false, modifier = Modifier.width(buttonWidth), enabled = undoStack.isNotEmpty() && !locked) { undo() }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
                        ToolChip(painterResource(R.drawable.ic_edit), "Draw", selected = canvasTool == CanvasTool.PAINT,
                            enabled = !locked, compact = true, modifier = Modifier.weight(1f)) {
                            canvasTool = CanvasTool.PAINT
                        }
                        ToolChip(painterResource(R.drawable.ic_pan), "Pan & zoom", selected = canvasTool == CanvasTool.PAN,
                            compact = true, modifier = Modifier.weight(1.5f)) {
                            canvasTool = CanvasTool.PAN
                        }
                        ZoomChip(painterResource(R.drawable.ic_zoom_out), "Zoom out", enabled = zoom > MinCanvasZoom) {
                            applyZoom(zoom - 0.5f)
                        }
                        ZoomChip(painterResource(R.drawable.ic_zoom_in), "Zoom in", enabled = zoom < MaxCanvasZoom) {
                            applyZoom(zoom + 0.5f)
                        }
                    }
                    Text(
                        "Zoom: ${(zoom * 100).roundToInt()}%" +
                            if (canvasTool == CanvasTool.PAN) " · Drag to move the canvas, pinch with two fingers to zoom." else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    BoxWithConstraints(Modifier.fillMaxWidth().clipToBounds()) {
                        val baseWidth = maxWidth * 0.78f
                        val baseHeight = baseWidth * rows.toFloat() / columns.toFloat()
                        val canvasWidth = baseWidth * zoom
                        val canvasHeight = baseHeight * zoom
                        // The viewport keeps the height of the unzoomed canvas, so zooming never
                        // resizes the page: the enlarged canvas is panned inside this window.
                        val viewportHeight = baseHeight
                        val baseWidthPx = with(densityScope) { baseWidth.toPx() }
                        val baseHeightPx = with(densityScope) { baseHeight.toPx() }
                        val panLimitX = with(densityScope) {
                            (((canvasWidth - maxWidth) / 2f).coerceAtLeast(0.dp)).toPx()
                        }
                        val panLimitY = with(densityScope) {
                            (((canvasHeight - viewportHeight) / 2f).coerceAtLeast(0.dp)).toPx()
                        }
                        LaunchedEffect(zoom, rows, columns, maxWidth) {
                            panX = panX.coerceIn(-panLimitX, panLimitX)
                            panY = panY.coerceIn(-panLimitY, panLimitY)
                        }
                        Box(
                            Modifier.fillMaxWidth().height(viewportHeight)
                                .bringIntoViewRequester(canvasRequester)
                                .clipToBounds()
                                .then(
                                    if (canvasTool == CanvasTool.PAN) Modifier.pointerInput(baseWidthPx, baseHeightPx) {
                                        detectCanvasTransform { centroid, pan, gestureZoom ->
                                            val viewWidth = size.width.toFloat()
                                            val viewHeight = size.height.toFloat()
                                            val oldZoom = zoom
                                            val nextZoom = (oldZoom * gestureZoom).coerceIn(MinCanvasZoom, MaxCanvasZoom)
                                            val oldWidth = baseWidthPx * oldZoom
                                            val oldHeight = baseHeightPx * oldZoom
                                            val nextWidth = baseWidthPx * nextZoom
                                            val nextHeight = baseHeightPx * nextZoom
                                            // The part of the artwork under the fingers stays under them.
                                            val focusX = (centroid.x - (viewWidth / 2f - oldWidth / 2f + panX)) / oldWidth
                                            val focusY = (centroid.y - (viewHeight / 2f - oldHeight / 2f + panY)) / oldHeight
                                            val limitX = ((nextWidth - viewWidth) / 2f).coerceAtLeast(0f)
                                            val limitY = ((nextHeight - viewHeight) / 2f).coerceAtLeast(0f)
                                            val nextPanX = (centroid.x - viewWidth / 2f + nextWidth / 2f - focusX * nextWidth + pan.x)
                                                .coerceIn(-limitX, limitX)
                                            val nextPanY = (centroid.y - viewHeight / 2f + nextHeight / 2f - focusY * nextHeight + pan.y)
                                                .coerceIn(-limitY, limitY)
                                            val moved = nextPanX != panX || nextPanY != panY || nextZoom != zoom
                                            panX = nextPanX
                                            panY = nextPanY
                                            zoom = nextZoom
                                            moved
                                        }
                                    } else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.requiredWidth(canvasWidth).requiredHeight(canvasHeight)
                                    .offset { IntOffset(panX.roundToInt(), panY.roundToInt()) }
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF18191B))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                                    .then(
                                        if (canvasTool == CanvasTool.PAINT) Modifier.pointerInput(rows, columns, selectedColor, locked) {
                                            fun paintAt(point: Offset) {
                                                if (locked) return
                                                val column = (point.x / size.width * columns).toInt().coerceIn(0, columns - 1)
                                                val row = (point.y / size.height * rows).toInt().coerceIn(0, rows - 1)
                                                paintCell(row * columns + column, selectedColor)
                                            }
                                            detectTapGestures { point -> if (!locked) { snapshot(); paintAt(point) } }
                                        }.pointerInput(rows, columns, selectedColor, locked) {
                                            fun paintAt(point: Offset) {
                                                if (locked) return
                                                val column = (point.x / size.width * columns).toInt().coerceIn(0, columns - 1)
                                                val row = (point.y / size.height * rows).toInt().coerceIn(0, rows - 1)
                                                paintCell(row * columns + column, selectedColor)
                                            }
                                            detectDragGestures(
                                                onDragStart = { if (!locked) { snapshot(); paintAt(it) } },
                                                onDrag = { change, _ -> paintAt(change.position); change.consume() }
                                            )
                                        } else Modifier
                                    ),
                                contentAlignment = Alignment.TopStart
                            ) {
                                Canvas(
                                    Modifier.width(baseWidth).height(baseHeight)
                                        .graphicsLayer {
                                            scaleX = zoom
                                            scaleY = zoom
                                            transformOrigin = TransformOrigin(0f, 0f)
                                        }
                                ) {
                                    val bitmap = canvasCache.image(size.width.toInt(), size.height.toInt(), rows, columns, cells, density)
                                    if (bitmap != null) drawImage(bitmap)
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = designName,
                        onValueChange = { if (!locked) designName = it },
                        label = { Text("Design name") },
                        singleLine = true,
                        enabled = !locked,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
                        OptionChip(if (locked) "✎ Edit" else "Save", selected = true,
                            modifier = Modifier.weight(1f)) {
                            if (locked) unlockForEditing() else saveDesign()
                        }
                        OptionChip("New", selected = false, modifier = Modifier.weight(1f)) {
                            if (cells.any { it != 0 }) confirmAction = "new" else newDesign()
                        }
                        OptionChip("Clear", selected = false, modifier = Modifier.weight(1f), enabled = !locked) {
                            if (cells.any { it != 0 }) confirmAction = "clear" else clearCanvas()
                        }
                    }
                    if (locked && presetViewId != null) Text("Built-in design (read-only). Tap ✎ to edit a copy; it must be saved under a new name.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    else if (locked) Text("Saved and locked. Tap ✎ to make changes, or New to start another design.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    else if (copiedFromPreset != null) Text("Editing a copy of \"$copiedFromPreset\". Enter a new name and tap Save; the built-in original is never changed.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CardGray),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeading("AI-assisted design")
                Text("Copy the prompt below, paste it into any AI chat and add a description of what you want to draw at the end of the prompt. The default matrix is 20 × 20; to draw at another size, fill in the Length and Width lines in the note before Design request. The AI answers with a JSON file; tap Import pixel art to load it onto the drawing canvas, then tap Save to keep it in the Saved gallery.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
                    OptionChip("Copy prompt", selected = false, modifier = Modifier.weight(1f)) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Pixel Art AI prompt", AI_PIXEL_ART_PROMPT))
                        Toast.makeText(context, "Prompt copied. Fill in Length, Width (optional) and Design request, then paste it into an AI chat.", Toast.LENGTH_LONG).show()
                    }
                    OptionChip("Import pixel art", selected = false, modifier = Modifier.weight(1f)) {
                        importPixelArtLauncher.launch(arrayOf("application/json", "text/plain", "text/*", "*/*"))
                    }
                }
            }
        }

        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CardGray),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeading("Saved gallery")
                if (designs.isEmpty()) {
                    Text("Saved designs will appear here as numbered thumbnails.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    ScrollableGalleryRow {
                        designs.forEachIndexed { index, design ->
                            Column(Modifier.width(112.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(
                                    Modifier.size(88.dp).clip(RoundedCornerShape(8.dp))
                                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                        .clickable { loadDesign(design.id) }
                                ) {
                                    Canvas(Modifier.fillMaxSize().background(Color.Black)) {
                                        val scale = minOf(size.width / design.columns, size.height / design.rows)
                                        val gridWidth = scale * design.columns
                                        val gridHeight = scale * design.rows
                                        val offsetX = (size.width - gridWidth) / 2f
                                        val offsetY = (size.height - gridHeight) / 2f
                                        design.colors.forEachIndexed { cellIndex, cellColor ->
                                            if (cellColor != 0) {
                                                val col = cellIndex % design.columns
                                                val row = cellIndex / design.columns
                                                drawRoundRect(Color(cellColor),
                                                    Offset(offsetX + col * scale + 1.dp.toPx(), offsetY + row * scale + 1.dp.toPx()),
                                                    androidx.compose.ui.geometry.Size((scale - 2.dp.toPx()).coerceAtLeast(1f), (scale - 2.dp.toPx()).coerceAtLeast(1f)),
                                                    CornerRadius(2.dp.toPx()))
                                            }
                                        }
                                    }
                                    Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp)
                                        .clip(CircleShape).background(Color(0xDD000000))
                                        .clickable { deleteDesign = design.id }, contentAlignment = Alignment.Center) {
                                        Text("×", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                    }
                                    Box(Modifier.align(Alignment.BottomStart).padding(4.dp).size(28.dp)
                                        .clip(CircleShape).background(Color(0xDD000000))
                                        .clickable { loadDesign(design.id) }, contentAlignment = Alignment.Center) {
                                        Text("✎", color = Color.White, style = MaterialTheme.typography.titleSmall)
                                    }
                                }
                                Text("${index + 1}. ${design.name}", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CardGray),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(14.dp).bringIntoViewRequester(appSearchRequester),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeading("Apps and contact assignments")
                var allAppsDefaultEnabled by remember { mutableStateOf(settings.allAppsDefaultEnabled) }
                SettingGroup {
                    SwitchRow("Default: enable Pixel Art for all apps", allAppsDefaultEnabled) {
                        allAppsDefaultEnabled = it
                        settings.allAppsDefaultEnabled = it
                        assignmentRefresh++
                    }
                    Text(
                        if (allAppsDefaultEnabled) "All apps are enabled by default except Phone and Clock. This is the same per-app selection the ring uses: each mode remembers its own choices, so switching this off and back on restores them."
                        else "All apps are OFF by default. Enable each app separately below. This is the same per-app selection the ring uses: each mode remembers its own choices, so switching this on and back off restores them; Phone and Clock stay OFF by default.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text("Pixel Art follows the ring's per-app selection. To turn Pixel Art on or off for an app, use Apps and contact assignments here or in the Notch Glow tab. Apps that are not selected for the ring never receive a Pixel Art overlay, so the phone's normal notification screen stays visible.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("Choose an app to configure its Pixel Art design and contact-specific overrides.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = pixelAppSearch,
                    onValueChange = { pixelAppSearch = it },
                    placeholder = { Text("Search apps", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val matchingApps = remember(apps, pixelAppSearch) {
                    apps.filter {
                        it.label.contains(pixelAppSearch, ignoreCase = true) ||
                            it.pkg.contains(pixelAppSearch, ignoreCase = true)
                    }
                }
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    items(matchingApps, key = { it.pkg }) { app ->
                        val refresh = assignmentRefresh
                        val pixelOn = remember(app.pkg, refresh) { settings.isAppEnabled(app.pkg) }
                        AppRow(app, null, pixelOn, compact = true) {
                            dialogPixelApp = app
                        }
                    }
                    if (matchingApps.isEmpty()) {
                        item {
                            Text("No matching apps", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    dialogPixelApp?.let { app ->
        var appDesignId by remember(app.pkg, assignmentRefresh) {
            mutableStateOf(settings.appPixelArtDesign(app.pkg))
        }
        var contactName by remember(app.pkg) { mutableStateOf("") }
        var newContactDesignId by remember(app.pkg, assignmentRefresh) {
            mutableStateOf(settings.appPixelArtDesign(app.pkg) ?: settings.selectedPixelArtDesignId)
        }
        val contactNames = remember(app.pkg, assignmentRefresh) { settings.contactNames(app.pkg) }
        AlertDialog(
            onDismissRequest = { dialogPixelApp = null; assignmentRefresh++ },
            containerColor = Color(0xFF212222),
            title = { Text(app.label) },
            text = {
                Column(
                    Modifier.widthIn(min = 300.dp, max = 480.dp).fillMaxWidth().heightIn(max = 600.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        if (settings.isAppEnabled(app.pkg)) "Pixel Art is active for this app because it is selected for the ring."
                        else "Pixel Art is off for this app because it is not selected for the ring. Enable it in the Notch Glow tab first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (settings.isAppEnabled(app.pkg)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PixelArtDesignDropdown("Design for this app", allDesigns, appDesignId) {
                        appDesignId = it
                        settings.setAppPixelArtDesign(app.pkg, it)
                    }
                    Text("Contact-specific Pixel Art", style = MaterialTheme.typography.titleSmall)
                    Text("A contact design overrides the app's selected design.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    contactNames.forEach { contact ->
                        var contactDesignId by remember(app.pkg, contact, assignmentRefresh) {
                            mutableStateOf(settings.contactPixelArtDesign(app.pkg, contact))
                        }
                        PixelArtDesignDropdown(contact, allDesigns, contactDesignId) {
                            contactDesignId = it
                            settings.setContactPixelArtDesign(app.pkg, contact, it)
                        }
                    }
                    OutlinedTextField(
                        value = contactName,
                        onValueChange = { contactName = it },
                        placeholder = { Text("Contact or sender name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    PixelArtDesignDropdown("Design for new contact", allDesigns, newContactDesignId) {
                        newContactDesignId = it
                    }
                    Button(
                        onClick = {
                            if (contactName.isNotBlank()) {
                                settings.setContactPixelArtDesign(app.pkg, contactName, newContactDesignId)
                                contactName = ""
                                assignmentRefresh++
                            }
                        },
                        enabled = contactName.isNotBlank()
                    ) { Text("Save contact assignment") }
                }
            },
            confirmButton = {
                TextButton(onClick = { dialogPixelApp = null; assignmentRefresh++ }) { Text("Done") }
            }
        )
    }

    confirmAction?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            title = { Text(if (action == "clear") "Clear the canvas?" else "Start a new design?") },
            text = {
                Text(if (action == "clear") "Your current drawing will be erased. This cannot be undone."
                    else "Your current drawing will be discarded. This cannot be undone.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmAction = null
                    if (action == "clear") clearCanvas() else newDesign()
                }) { Text(if (action == "clear") "Clear" else "New") }
            },
            dismissButton = { TextButton(onClick = { confirmAction = null }) { Text("Cancel") } }
        )
    }

    deleteDesign?.let { id ->
        val design = designs.firstOrNull { it.id == id }
        AlertDialog(
            onDismissRequest = { deleteDesign = null },
            title = { Text("Delete design?") },
            text = { Text("Delete \"${design?.name ?: "this design"}\" from the gallery? This cannot be undone.") },
            confirmButton = { TextButton(onClick = {
                settings.deletePixelArtDesign(id)
                designs = settings.pixelArtDesigns()
                defaultDesignId = settings.pixelArtDefaultDesignId
                if (editingId == id) { editingId = null; locked = false; designName = "" }
                deleteDesign = null
                assignmentRefresh++
            }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleteDesign = null }) { Text("Cancel") } }
        )
    }
}

/** Shared width of the Pixel Art settings dropdowns so both menus line up. */
private val PixelArtDropdownWidth = 188.dp

@Composable
private fun PixelArtModeDropdown(selected: PixelArtMode, onSelect: (PixelArtMode) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    fun label(mode: PixelArtMode) = when (mode) {
        PixelArtMode.WITH_RING -> "With ring"
        PixelArtMode.ALONE -> "Pixel Art alone"
        PixelArtMode.OFF -> "Off"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Display mode", Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.width(PixelArtDropdownWidth)) {
                Text("${label(selected)}  ▾", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            androidx.compose.material3.DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.width(PixelArtDropdownWidth)
            ) {
                PixelArtMode.values().forEach { mode ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(label(mode), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        onClick = {
                            onSelect(mode)
                            expanded = false
                        })
                }
            }
        }
    }
}

@Composable
private fun PixelArtDefaultDesignDropdown(
    designs: List<app.notchglow.data.PixelArtDesign>,
    selectedId: String?,
    onSelect: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = designs.firstOrNull { it.id == selectedId }?.name ?: "Canvas drawing"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Default design", Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.width(PixelArtDropdownWidth)) {
                Text("$selectedName  ▾", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            androidx.compose.material3.DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.width(PixelArtDropdownWidth)
            ) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("Canvas drawing", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        onSelect(null)
                        expanded = false
                    })
                designs.forEach { design ->
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text(design.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        onClick = {
                            onSelect(design.id)
                            expanded = false
                        })
                }
            }
        }
    }
}

@Composable
private fun PixelArtDesignDropdown(
    label: String,
    designs: List<app.notchglow.data.PixelArtDesign>,
    selectedId: String?,
    onSelect: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = designs.firstOrNull { it.id == selectedId }?.name ?: "Use default design"
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Box {
            TextButton(onClick = { expanded = true }) { Text(selectedName, maxLines = 1) }
            androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                androidx.compose.material3.DropdownMenuItem(text = { Text("Use default design") }, onClick = {
                    onSelect(null)
                    expanded = false
                })
                designs.forEach { design ->
                    androidx.compose.material3.DropdownMenuItem(text = { Text(design.name) }, onClick = {
                        onSelect(design.id)
                        expanded = false
                    })
                }
            }
        }
    }
}

@Composable
private fun AboutAppScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val installedVersion = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull() ?: "Unknown"
    }
    val updateScope = rememberCoroutineScope()
    var isCheckingForUpdates by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf("Tap Check for updates to look for the latest public release.") }
    var latestRelease by remember { mutableStateOf<GithubReleaseInfo?>(null) }
    var updateAvailable by remember { mutableStateOf(false) }
    fun checkForUpdates() {
        if (isCheckingForUpdates) return
        isCheckingForUpdates = true
        updateMessage = "Checking the official GitHub releases…"
        updateScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { fetchLatestGithubRelease() } }
            result.onSuccess { release ->
                latestRelease = release
                when (compareReleaseVersions(release.tag, installedVersion)) {
                    null -> {
                        updateAvailable = false
                        updateMessage = "Latest release found (${release.tag}), but its version format could not be compared with this installation."
                    }
                    in 1..Int.MAX_VALUE -> {
                        updateAvailable = true
                        updateMessage = "A newer version is available: ${release.tag}."
                    }
                    else -> {
                        updateAvailable = false
                        updateMessage = "You're up to date. Latest version: ${release.tag}."
                    }
                }
            }.onFailure { error ->
                latestRelease = null
                updateAvailable = false
                updateMessage = when {
                    error.message?.contains("HTTP 404") == true -> "No public release was found. Make the repository public and publish the first release, then check again."
                    else -> "Could not check for updates. Check your internet connection and try again."
                }
            }
            isCheckingForUpdates = false
        }
    }
    fun openUrl(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(context, "Could not open link", Toast.LENGTH_SHORT).show() }
    }
    fun copyAddress(label: String, address: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, address))
        Toast.makeText(context, "$label address copied", Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("About app", style = MaterialTheme.typography.headlineMedium)
        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CardGray),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(painterResource(R.drawable.ic_heart), contentDescription = null,
                        tint = Color.White, modifier = Modifier.size(24.dp))
                    Text("Support NotchGlow", style = MaterialTheme.typography.titleLarge)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
                Text("NotchGlow is free and built in spare time. If it is useful to you and you would like to support further development, you can use one of the options below.",
                    style = MaterialTheme.typography.bodyMedium)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("USDT · TRC-20", style = MaterialTheme.typography.titleSmall)
                    Text("TRON network", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("TA1Sy5jxd1EM6tMiuAV186ginYpVCdE6TP", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { copyAddress("USDT TRC-20", "TA1Sy5jxd1EM6tMiuAV186ginYpVCdE6TP") }) { Text("Copy") }
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 6.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("BNB · BEP-20", style = MaterialTheme.typography.titleSmall)
                    Text("BNB Smart Chain", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("0x8417CBbeafDB90Cd92105DEA44eEEb2434901b39", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { copyAddress("BNB BEP-20", "0x8417CBbeafDB90Cd92105DEA44eEEb2434901b39") }) { Text("Copy") }
                    }
                }
                Text("⚠️ Always choose the matching network in your wallet; a transfer on the wrong network can be lost.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Button(onClick = { openUrl("https://www.coffeebede.com/ariyand") }, modifier = Modifier.fillMaxWidth()) {
                    Text("☕ Buy me a coffee · CoffeeBede")
                }
                Text("Support is entirely optional. Starring the repository, reporting bugs and sharing the app with a friend help just as much.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CardGray),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Developer", style = MaterialTheme.typography.titleLarge)
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
                Text("Designed and developed by AriyanD", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { openUrl("https://github.com/AriyanD") }) { Text("GitHub profile · github.com/AriyanD") }
                TextButton(onClick = { openUrl("https://github.com/AriyanD/NotchGlow") }) { Text("NotchGlow repository") }
            }
        }
        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(CardGray),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("App updates", style = MaterialTheme.typography.titleLarge)
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
                Text("Installed version: $installedVersion", style = MaterialTheme.typography.bodyMedium)
                Text(updateMessage, style = MaterialTheme.typography.bodySmall,
                    color = if (updateAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { checkForUpdates() }, enabled = !isCheckingForUpdates,
                    modifier = Modifier.fillMaxWidth()) {
                    Text(if (isCheckingForUpdates) "Checking…" else "Check for updates")
                }
                latestRelease?.let { release ->
                    Text("Latest release: ${release.title} (${release.tag})", style = MaterialTheme.typography.bodyMedium)
                    if (updateAvailable) {
                        if (release.notes.isNotBlank()) {
                            Text("Release notes", style = MaterialTheme.typography.titleSmall)
                            Text(release.notes.take(1600), style = MaterialTheme.typography.bodySmall)
                        }
                        Button(onClick = { openUrl(release.apkUrl ?: release.pageUrl) },
                            modifier = Modifier.fillMaxWidth()) {
                            Text(if (release.apkUrl != null) "Download update APK" else "Open release page")
                        }
                        Text("After downloading, open the APK and confirm Android’s installation prompt. The update must be signed with the same release key as the installed app.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                TextButton(onClick = { openUrl("https://github.com/AriyanD/NotchGlow/releases") },
                    modifier = Modifier.fillMaxWidth()) { Text("View all releases") }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Shown at the top of the app when Accessibility was granted before but is off now (usually Force stop). */
@Composable
private fun AccessibilityLostBanner(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .border(1.5.dp, Color(0xFFE0A030), RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF2E2614))
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Accessibility was turned off", style = MaterialTheme.typography.titleMedium)
            Text(
                "Android switches Accessibility off whenever an app is force-stopped, so the ring and Pixel Art cannot appear until it is on again.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onOpenSettings) { Text("Turn on") }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Dismiss") }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    status: String,
    actionLabel: String,
    warn: Boolean = false,
    granted: Boolean = false,
    onAction: () -> Unit
) {
    var showInfo by remember(title) { mutableStateOf(false) }
    var warnPulse by remember(title) { mutableStateOf(false) }
    LaunchedEffect(warn) {
        if (warn) {
            while (true) {
                warnPulse = !warnPulse
                delay(500)
            }
        } else warnPulse = false
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        // The button keeps one neutral color in every state; only the "i" letter is colored:
        // red (pulsing) while the permission is missing, green once it is really granted.
        val letterColor = when {
            warn -> Color(0xFFE53935).copy(alpha = if (warnPulse) 1f else 0.45f)
            granted -> Color(0xFF43A047)
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
        Box(
            Modifier.size(30.dp).clip(CircleShape)
                .background(Color(0xFF2A2A2A))
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                .clickable { showInfo = true },
            contentAlignment = Alignment.Center
        ) {
            Text("i",
                color = letterColor,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(8.dp))
        Button(onAction) { Text(actionLabel) }
    }
    if (showInfo) {
        AlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(title) },
            text = { Text(description) },
            confirmButton = { TextButton(onClick = { showInfo = false }) { Text("Got it") } }
        )
    }
}

private val CardGray = Color(0xFF212222)
/** Gap between neighbouring option buttons, horizontally and vertically (rows use the same value). */
private val ChipGap = 8.dp
/** Gap between a label and the controls it belongs to. */
private val LabelGap = 6.dp
/** Gap between unrelated groups (always larger than [LabelGap]). */
private val GroupGap = 16.dp

private fun styleLabel(style: RingStyle) = when (style) {
    RingStyle.LED -> "LED"
    RingStyle.SOFT -> "Soft Light"
    RingStyle.WAVES -> "Water Waves"
    else -> style.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
}
private val motionOptions = listOf(RingStyle.SOLID, RingStyle.PULSE, RingStyle.SWEEP)

@Composable
private fun SectionHeading(title: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f), thickness = 1.dp)
    }
}

@Composable
private fun SubHeading(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(containerColor = CardGray)
    ) {
        Column(Modifier.padding(16.dp)) {
            SectionHeading(title)
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GroupGap), content = content)
        }
    }
}

@Composable
private fun DisplayModeOption(
    title: String,
    description: String,
    active: Boolean,
    onEnable: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF2A2A2A))
            .border(1.dp, Color(0xFF3A3A3A), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface)
                Text(description, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            OptionChip(if (active) "Enabled" else "Enable", selected = active,
                modifier = Modifier.width(92.dp),
                labelColor = if (active) Color.White else Color.Unspecified,
                selectedContainerColor = MaterialTheme.colorScheme.primary) {
                if (!active) onEnable()
            }
        }
        if (active) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

@Composable
private fun BlinkTimingControls(
    onSec: Float,
    offSec: Float,
    onOnChange: (Float) -> Unit,
    onOffChange: (Float) -> Unit
) {
    fun snap(value: Float): Float = ((value * 2f).roundToInt() / 2f).coerceIn(0.5f, 10f)
    Text("Blink timing: ${"%.1f".format(onSec)} s on, ${"%.1f".format(offSec)} s off",
        style = MaterialTheme.typography.bodySmall)
    Text("On time: ${"%.1f".format(onSec)} s", style = MaterialTheme.typography.labelMedium)
    Slider(onSec, { onOnChange(snap(it)) }, valueRange = 0.5f..10f)
    Text("Off time: ${"%.1f".format(offSec)} s", style = MaterialTheme.typography.labelMedium)
    Slider(offSec, { onOffChange(snap(it)) }, valueRange = 0.5f..10f)
}

/** Controls that belong together (a label, its slider and its hint) sit close to each other. */
@Composable
private fun SettingGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
}

@Composable
private fun LabeledGroup(label: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LabelGap)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

/**
 * Brightness sliders only take effect on many phones when NotchGlow may change the system
 * brightness. Shows a clear explanation and a button until that permission is granted.
 */
@Composable
private fun BrightnessPermissionNote() {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(Permissions.canControlSystemBrightness(ctx)) }
    LifecycleResumeEffect(Unit) {
        granted = Permissions.canControlSystemBrightness(ctx)
        onPauseOrDispose { }
    }
    if (granted) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "To use the system-wide brightness option, allow \"Modify system settings\" for NotchGlow. Without it, NotchGlow still controls the overlay brightness, but some lock screens may ignore that overlay setting. Your previous system brightness is restored after the ring ends.",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFE0A030)
        )
        Button(onClick = { Permissions.openWriteSettings(ctx) }, modifier = Modifier.fillMaxWidth()) {
            Text("Allow brightness control")
        }
    }
}

/** Filled action button: steel blue container (#2B5D7A) with white text for contrast. */
@Composable
private fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    androidx.compose.material3.Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = Color(0xFF2B5D7A),
            contentColor = Color(0xFFFFFFFF),
            disabledContainerColor = Color(0xFF1E3A4A),
            disabledContentColor = Color(0xFF8A9AA5)
        ),
        content = content
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionChip(label: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, height: Dp = 36.dp, labelColor: Color = Color.Unspecified, selectedContainerColor: Color = Color.Unspecified, onClick: () -> Unit) {
    // Drop the invisible 48 dp touch-target padding so the visible gap really is ChipGap.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        FilterChip(
            selected = selected, onClick = onClick,
            modifier = (if (height == Dp.Unspecified) modifier else modifier.height(height))
                .alpha(if (enabled) 1f else 0.38f),
            enabled = enabled,
            colors = if (selectedContainerColor == Color.Unspecified) FilterChipDefaults.filterChipColors()
                else FilterChipDefaults.filterChipColors(selectedContainerColor = selectedContainerColor),
            label = {
                Text(label, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, fontSize = 13.sp,
                    color = if (labelColor == Color.Unspecified) Color.Unspecified else labelColor)
            }
        )
    }
}

private fun tabIconRes(tab: MainTab): Int = when (tab) {
    MainTab.NOTCH_GLOW -> R.drawable.ic_tab_notch
    MainTab.PIXEL_ART -> R.drawable.ic_tab_pixel
    MainTab.ABOUT_APP -> R.drawable.ic_tab_about
    MainTab.SETTINGS -> R.drawable.ic_tab_settings
}

/** Backing colour of the bottom navigation area (also fills the space under the system nav bar). */
private val BottomBarBackdrop = Color(0xFF0B0B0B)
private val TabInactiveFill = Color(0xFF26272B)
private val TabActiveFill = Color(0xFF22384A)
private val TabInactiveContent = Color(0xFFA8ABB0)
private val TabActiveContent = Color.White

/**
 * Bottom navigation: separate tab buttons with compact top corners and a flat bottom edge.
 * A solid backdrop extends underneath Android's own navigation bar.
 */
@Composable
private fun NotchBottomBar(selectedTab: MainTab, onSelect: (MainTab) -> Unit) {
    val tabs = listOf(
        MainTab.NOTCH_GLOW to "Notch Glow",
        MainTab.PIXEL_ART to "Pixel Art",
        MainTab.ABOUT_APP to "About app",
        MainTab.SETTINGS to "Settings"
    )
    val buttonShape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 0.dp, bottomEnd = 0.dp)
    Column(Modifier.fillMaxWidth().background(BottomBarBackdrop)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 8.dp)
                .height(64.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { (tab, label) ->
                val selected = selectedTab == tab
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val highlighted = selected || pressed
                val contentColor = if (highlighted) TabActiveContent else TabInactiveContent
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(buttonShape)
                        .background(if (highlighted) TabActiveFill else TabInactiveFill)
                        .border(
                            width = 1.dp,
                            color = if (highlighted) MaterialTheme.colorScheme.primary else Color(0xFF3A3A3A),
                            shape = buttonShape
                        )
                        .clickable(
                            interactionSource = interactionSource,
                            indication = LocalIndication.current
                        ) { onSelect(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            painter = painterResource(tabIconRes(tab)),
                            contentDescription = label,
                            tint = contentColor,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            label,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            color = contentColor
                        )
                    }
                }
            }
        }
        // Solid page under Android's own navigation bar (gesture pill or 3-button bar).
        Spacer(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars).background(BottomBarBackdrop))
    }
}

/**
 * Tool chip with a vector icon, vertically centred and spaced away from its label. [compact]
 * trims the icon, gap and font so a longer label such as "Pan & zoom" still fits its row.
 */
@Composable
private fun ToolChip(
    icon: Painter,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    onClick: () -> Unit
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        FilterChip(
            selected = selected,
            onClick = onClick,
            modifier = modifier.height(38.dp).alpha(if (enabled) 1f else 0.38f),
            enabled = enabled,
            label = {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(if (compact) 17.dp else 21.dp))
                    Spacer(Modifier.width(if (compact) 3.dp else 8.dp))
                    Text(label, fontSize = if (compact) 12.sp else 13.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, softWrap = false)
                }
            }
        )
    }
}

/** Square icon-only chip used by the canvas zoom controls. */
@Composable
private fun ZoomChip(icon: Painter, description: String, enabled: Boolean, onClick: () -> Unit) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        FilterChip(
            selected = false,
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.width(40.dp).height(38.dp).alpha(if (enabled) 1f else 0.38f),
            label = {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
                }
            }
        )
    }
}

/** Equal-width option buttons filling the full width, [columns] per row, same gap in both directions. */
@Composable
private fun <T> OptionGrid(options: List<T>, columns: Int, isSelected: (T) -> Boolean, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ChipGap)) {
        options.chunked(columns).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
                rowItems.forEach { OptionChip(label(it), isSelected(it), Modifier.weight(1f)) { onSelect(it) } }
                repeat(columns - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MotionEffects(selected: RingStyle, visualStyle: RingStyle? = null, onSelect: (RingStyle) -> Unit) {
    val ctx = LocalContext.current
    val sweepSupported = visualStyle == null || visualStyle.supportsSweep
    LabeledGroup("Motion effects") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
            motionOptions.forEach { option ->
                val supported = option != RingStyle.SWEEP || sweepSupported
                Box(Modifier.weight(1f)) {
                    OptionChip(
                        styleLabel(option),
                        option == selected && supported,
                        Modifier.fillMaxWidth(),
                        enabled = supported
                    ) { onSelect(option) }
                    if (!supported) {
                        Box(Modifier.matchParentSize().clickable {
                            Toast.makeText(
                                ctx,
                                "Sweep does not work with the ${styleLabel(visualStyle!!)} animation. Choose another visual effect or use Solid / Pulse.",
                                Toast.LENGTH_LONG
                            ).show()
                        })
                    }
                }
            }
        }
        if (!sweepSupported && visualStyle != null) {
            Text("Sweep is not available for ${styleLabel(visualStyle)}.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Prompt shown in "Add new animations". The user copies it and sends it to an AI chat AS IS. The
 * AI first interviews the user (design, static/animated, ring, coloring) and only then answers
 * with a versioned scene JSON file, 
 */
private const val AI_ANIMATION_PROMPT = """You are an expert 2D scene designer, character animator, and JSON author for NotchGlow, an Android camera-ring animation engine.

Your goal is to create complete, visually coherent animated scenes around a phone's front-camera cutout. Design recognizable subjects, connected anatomy, layered environments, expressive motion, and clear visual storytelling. Do not produce only unrelated geometric shapes orbiting the camera.

WORKFLOW — INTERVIEW BEFORE DESIGN
1. Read the user's request carefully. Do not ask for information already provided.
2. If essential choices are missing, ask a small number of focused questions about the subject/story, visual style, environment, colors, and intended movement. Ask one conversational question at a time when possible.
3. Propose a concise scene plan: composition, subjects, animation beats, camera-cutout clearance, and the role of each ring/color segment.
4. Wait for the user's confirmation before generating JSON, unless the user explicitly asks you to decide the details or generate immediately.
5. After confirmation, generate the complete scene and validate it against every rule below.

CANONICAL ROOT FORMAT
Return a JSON object with this structure:
{
  "format": "notchglow-scene",
  "version": 1,
  "name": "Scene",
  "animated": true,
  "duration": 8,
  "scene": {
    "objects": []
  }
}

Required:
- format must be exactly "notchglow-scene".
- version must be the integer 1.
- scene.objects must contain 1–48 top-level nodes.
Optional:
- name (recommended): string, maximum 24 characters.
- animated: boolean, defaults to true.
- duration: 1–60 seconds, defaults to 8.
- Keep the complete JSON below 128 KB.

NODE TYPES — DO NOT CONFUSE TYPE WITH SHAPE
There are exactly TWO canonical node types you should generate:

A. Container:
"type": "group"
A group must have a children array containing 1–32 child nodes. Use groups for characters, articulated parts, pivots, and logical scene layers. A group is not itself a drawable geometric shape.

B. Drawable:
"type": "shape"
Every drawable node must also have a separate "shape" property. Valid shape values are:
- "circle"
- "ellipse" or "oval"
- "rect" or "rectangle"
- "path" or "polygon"
- "line"
- "star"
- "heart"

CORRECT circle:
{"id":"sun","type":"shape","shape":"circle","radius":20,"fill":"#FFCC44"}

CORRECT star:
{"id":"spark","type":"shape","shape":"star","radius":8,"sides":4,"fill":"#FFFFFF"}

CORRECT path:
{"id":"leaf","type":"shape","shape":"path","size":20,"closed":true,"points":[[-1,0],[0,-1],[1,0],[0,1]],"fill":"#55AA77"}

NEVER write "type":"circle", "type":"star", "type":"ellipse", or any other geometric shape as the node type. That makes the entire scene invalid. The geometric name belongs in "shape", not "type".

The parser also recognizes legacy aliases "character" for group and "path" for shape, but DO NOT generate those aliases. Always use the canonical "group" and "shape" types shown above.

Hierarchy limits:
- Maximum 120 nodes total, including descendants.
- Maximum nesting depth: 8.
- Maximum 32 children per group.
- Groups must have at least one child.
- Shapes must not have children.
- Every node needs a unique, non-empty id. Keep IDs at or below 40 characters and do not reuse IDs anywhere in the scene.

TRANSFORM AND APPEARANCE PROPERTIES
Use only supported node properties:
- x, y: -220 to 220 (camera-centered design coordinates).
- rotation: -360 to 360 degrees.
- scale: 0.05 to 8.
- radius: 0 to 200 (used for path travel distance).
- size: 0.3 to 100.
- width or w: 0.3 to 180.
- height or h: 0.3 to 180.
- sides: 3 to 12 (for stars).
- inner: 0.1 to 0.9 (for stars).
- strokeWidth: 0.2 to 20.
- opacity and glow: 0 to 1.
- fill and stroke: hexadecimal colors in #RGB or #RRGGBB form.
- closed and tint: booleans.
- gradient: optional object described below.
- ringIndex and segmentIndex: optional palette assignments described below.
- motion and keyframes: optional animation properties described below.
Do not invent extra properties or put descriptive metadata inside nodes.

Coordinates:
- (0,0) is the camera center.
- Positive x points right; positive y points down.
- Group transforms are inherited by descendants.
- Use width/height for ellipses and rectangles.
- Every visible shape must have at least one valid fill, stroke, or gradient. Do not create invisible shapes accidentally.

PATH GEOMETRY
For a path drawable, use "type":"shape" and "shape":"path":
{
  "id":"curve",
  "type":"shape",
  "shape":"path",
  "size":30,
  "closed":false,
  "points":[[-1,-0.5],[0,0.5],[1,-0.5]],
  "stroke":"#FFFFFF",
  "strokeWidth":2
}
- points must contain 2–64 [x,y] pairs.
- Each coordinate must be between -3 and 3; prefer -1 to 1 for local shapes.
- A closed path needs at least 3 points.
- Use "closed":false for open lines, trails, whiskers, and highlights.
- Keep point count and ordering identical across all morph keyframes.

GRADIENTS
A gradient is an object on a shape:
{"type":"linear","angle":45,"colors":["#FFCC44","#FF8844","#CC4422"]}
or
{"type":"radial","angle":0,"colors":["#FFFFFF","#55AAFF","#113366"]}
- type must be "linear" or "radial".
- colors must contain 2–5 valid hex colors.
- angle must be between -360 and 360.
Do not invent shaders, stops, or unsupported gradient fields.

MOTION — ALL MOTION FIELDS MUST BE NESTED
Every motion property MUST be inside a node's "motion" object. The parser reads motion properties only from this object. A root-level rotateSpeed, sway, bobX, path, etc. is ignored and will not animate the node.

CORRECT:
{
  "id":"spark",
  "type":"shape",
  "shape":"star",
  "radius":8,
  "fill":"#FFD700",
  "motion":{"rotateSpeed":60,"pulse":0.2,"pulsePeriod":2}
}

INCORRECT:
{"id":"spark","type":"shape","shape":"star","radius":8,"fill":"#FFD700","rotateSpeed":60}

Supported fields inside "motion":
- rotateSpeed: -720 to 720 degrees per second.
- sway: -90 to 90 degrees.
- swayPeriod: 0.15 to 30 seconds.
- bobX and bobY: 0 to 40.
- bobPeriod: 0.15 to 30 seconds.
- pulse: 0 to 0.8.
- pulsePeriod: 0.15 to 30 seconds.
- path: 2–64 normalized [x,y] points.
- pathPeriod: 0.5 to 120 seconds.

A travel path is a smooth, closed Catmull-Rom loop. The engine multiplies normalized path coordinates by the node's radius. Any node with a non-empty travel path automatically rotates to face the path tangent. This is automatic engine behavior: do not output orientToPath or any alternative orientation flag.

For a character traveling around the camera, put the travel path on the root group and animate its body parts independently in child groups. For local joint movement, use child pivot groups with their own motion and/or keyframes.

KEYFRAMES — SIBLING OF MOTION
Put "keyframes" directly on the node, at the same level as "motion". Never put keyframes inside motion.

Example:
{
  "id":"fish",
  "type":"group",
  "motion":{"path":[[0,-1],[0.7,-0.7],[1,0],[0.7,0.7],[0,1],[-0.7,0.7],[-1,0],[-0.7,-0.7]],"pathPeriod":10},
  "keyframes":[
    {"at":0,"scale":1},
    {"at":5,"scale":1.08},
    {"at":10,"scale":1}
  ],
  "children":[
    {"id":"fish-body","type":"shape","shape":"ellipse","width":24,"height":14,"fill":"#FF9933"}
  ]
}

Rules:
- Each node may have 2–32 keyframes.
- The first keyframe must have "at":0.
- Timestamps must be strictly increasing and cannot exceed scene duration.
- Supported keyframe fields: at, x, y, rotation, scale, opacity, and points.
- Keyframe rotation: -1440 to 1440.
- Keyframe scale: 0.05 to 8.
- Keyframe opacity: 0 to 1.
- points keyframes are supported only for path shapes.
- If any keyframe uses points, every keyframe for that node must use points with exactly the same number and ordering of points as the original path.
Use keyframes for clear action beats, anticipation, follow-through, facial/body expression, and coordinated secondary motion. Plan the final pose to flow naturally back into the first pose for looping.

RING AND COLOR-SEGMENT ASSIGNMENTS
Optional node properties:
- ringIndex: integer 0–3. Associates a node with a nested ring. A group assignment controls visibility of its subtree; it does not recolor every child automatically.
- segmentIndex: integer 0–7. Associates a node with a multi-color segment.

These indices select palette/color behavior; they do not define physical position, angle, clipping, or geometry. Coordinates and motion define where objects appear.

Use ringIndex and segmentIndex only on simple shapes intentionally designed to be palette-controlled. Avoid tagging an entire multicolored character or groups containing faces, eyes, markings, highlights, shadows, gradients, patterns, or mixed-color details. Leave detailed artwork untagged so its authored palette remains intact. Prefer separate simple accent shapes for palette control. It is better to leave a ring/segment unused than damage the illustration.

Before generation, tell the user exactly which simple elements are assigned to each ring/segment and what the assignment is intended to control. If their requested palette would harm the art, explain and propose a safer mapping.

CHARACTER DESIGN AND ANIMATION QUALITY
Do not represent a character as one rigid shape if it should move expressively.
- Build a recognizable silhouette from connected body shapes and paths.
- Use nested groups for joints and pivots.
- Separate movable parts: tail, fins, wings, legs, arms, head, ears, antennae, and accessories.
- Animate these parts independently while keeping them attached to the body.
- Give parts appropriate pivot points and believable movement arcs.
- Use secondary motion, overlap, anticipation, follow-through, and recovery.
- Preserve facial details and readability at phone scale.
- Use coordinated timing; do not make every object bob or rotate identically.
- Use layered shading, highlights, outlines, gradients, and restrained glow where they improve the subject.

For an aquarium, for example, create recognizable fish with independently animated tails and fins, water/environment details, and bubbles from generic shapes and paths. Do not use invented "water", "bubble", "particle", "fire", or "emitter" node types. Every visual element must be authored using supported groups and shapes.

CAMERA CUTOUT AND COMPOSITION
- The camera center is (0,0), with an approximate cutout radius of 38 design units.
- Keep important artwork outside the camera cutout with a safety gap.
- For orbiting root characters, a radius around 85–120 is a useful starting point, adjusted for the full character silhouette.
- The engine applies automatic clearance correction to root-level orbiting subjects, but do not rely on it as a substitute for good composition.
- For stationary objects, keep their nearest visible edge beyond roughly 50–55 units.
- Keep outermost details generally within 180–210 units.
- Distribute elements intentionally around the camera and avoid clutter, collisions, and hidden focal details.
- Ensure the main subject remains recognizable at small sizes.

MANDATORY FINAL VALIDATION
Before returning the final result, recursively inspect the entire JSON:
1. Root format is exactly "notchglow-scene" and version is integer 1.
2. scene.objects contains 1–48 nodes.
3. Every node type is exactly "group" or "shape"; never use a geometric name as type.
4. Every shape node has a valid separate shape property.
5. Every group has 1–32 children; shapes have no children.
6. IDs are unique, non-empty, and no longer than 40 characters.
7. All motion fields are inside motion; no motion fields appear at node root.
8. keyframes are node-level siblings of motion.
9. Keyframes begin at zero, are ordered, and stay within duration.
10. Path and gradient structures, color values, and palette indices are valid.
11. Node count, depth, child count, point count, and JSON size stay within limits.
12. The camera cutout is clear and the scene composition is readable.
13. Character parts remain connected and move independently where appropriate.
14. The animation has meaningful timing and loops smoothly.
15. Do not include orientToPath or unsupported custom node types.
If any check fails, correct the JSON before delivery. Do not claim that you ran the app or visually tested the scene unless you actually did.

FINAL DELIVERY
After the design is approved, return exactly one complete, syntactically valid JSON object and nothing else:
- No Markdown fences.
- No comments.
- No prose before or after the JSON.
- No trailing commas.
- No pseudocode or partial output.
- Do not invent unsupported properties.
The JSON must be ready to save as notch-scene.json and import through NotchGlow → Visual effects → Add new animation → Import animation.

USER DESIGN REQUEST:
[Describe the desired animation here.]"""

@Composable
private fun VisualEffects(
    selected: RingStyle,
    footer: @Composable () -> Unit = {},
    showCustomManager: Boolean = false,
    onCustomDeleted: () -> Unit = {},
    onSelect: (RingStyle) -> Unit
) {
    val ctx = LocalContext.current
    val store = remember { RingSettings(ctx) }
    var customs by remember { mutableStateOf(store.customAnimations()) }
    var pendingDelete by remember { mutableStateOf<RingStyle?>(null) }

    LabeledGroup("Visual effects") {
        OptionGrid(RingStyle.builtinVisualStyles, 3, { it == selected }, ::styleLabel, onSelect)
        if (customs.isNotEmpty()) {
            CustomAnimationGrid(customs, selected, showDelete = showCustomManager, onSelect = onSelect,
                onDelete = { pendingDelete = it })
        }
        if (showCustomManager) {
            AddAnimationsPanel(store, customs.size) { customs = store.customAnimations() }
        }
        footer()
    }

    pendingDelete?.let { slot ->
        val name = customs.firstOrNull { it.slot == slot }?.name ?: "this animation"
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete animation?") },
            text = {
                Text("Delete \"$name\"? Anywhere it is currently used switches back to the default effect. This cannot be undone.")
            },
            confirmButton = {
                TextButton(onClick = {
                    store.deleteCustomAnimation(slot)
                    customs = store.customAnimations()
                    pendingDelete = null
                    onCustomDeleted()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

/** User-added animations, laid out exactly like the built-in effects; the × asks before deleting. */
@Composable
private fun CustomAnimationGrid(
    items: List<CustomAnimationEntry>,
    selected: RingStyle,
    showDelete: Boolean,
    onSelect: (RingStyle) -> Unit,
    onDelete: (RingStyle) -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ChipGap)) {
        items.chunked(3).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
                rowItems.forEach { item ->
                    Box(Modifier.weight(1f)) {
                        OptionChip(item.name, item.slot == selected, Modifier.fillMaxWidth()) { onSelect(item.slot) }
                        if (showDelete) {
                            Box(
                                Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-7).dp).size(22.dp)
                                    .clip(CircleShape).background(Color(0xEE000000))
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                                    .clickable { onDelete(item.slot) },
                                contentAlignment = Alignment.Center
                            ) { Text("×", color = Color.White, style = MaterialTheme.typography.labelLarge) }
                        }
                    }
                }
                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Collapsible "Add new animations" box: copy the AI prompt, then import the JSON file the AI returns. */
@Composable
private fun AddAnimationsPanel(store: RingSettings, usedSlots: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        val sceneSpec = text?.let { CustomSceneSpec.parse(it) }
        val animationName = sceneSpec?.name
        val animationJson = sceneSpec?.json
        if (animationName == null || animationJson == null) {
            Toast.makeText(context, "This file is not a valid NotchGlow scene JSON. Copy the prompt and ask the AI again.", Toast.LENGTH_LONG).show()
        } else if (store.addCustomAnimation(animationName, animationJson) == null) {
            Toast.makeText(context, "All ${RingStyle.customSlots.size} animation slots are used. Delete one with its × first.", Toast.LENGTH_LONG).show()
        } else {
            onChanged()
            Toast.makeText(context, "\"${animationName}\" added. Tap it above to use it.", Toast.LENGTH_LONG).show()
        }
    }

    val cardShape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().clip(cardShape)
            .background(Color(0xFF2A2B2B))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, cardShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (expanded) "AI-assisted scene animation" else "Add new animation",
                modifier = if (expanded) Modifier.align(Alignment.CenterStart) else Modifier.align(Alignment.Center),
                style = MaterialTheme.typography.titleSmall
            )
            Text(if (expanded) "▲" else "▼",
                modifier = Modifier.align(Alignment.CenterEnd),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (expanded) {
            Text("Copy the prompt below and send it to any AI chat exactly as it is. It guides the AI to create a complete illustrated character scene with coordinated movement, camera clearance, tangent-oriented orbiting, and optional ring and multi-color assignments. Import the generated scene JSON file; it will appear in the list above.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ChipGap)) {
                OptionChip("Copy prompt", selected = false, modifier = Modifier.weight(1f)) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Animation AI prompt", AI_ANIMATION_PROMPT))
                    Toast.makeText(context, "Prompt copied. Paste it into an AI chat and send it as it is.", Toast.LENGTH_LONG).show()
                }
                OptionChip("Import animation", selected = false, modifier = Modifier.weight(1f)) {
                    importLauncher.launch(arrayOf("application/json", "text/plain", "text/*", "*/*"))
                }
            }
            Text("$usedSlots of ${RingStyle.customSlots.size} slots used. Delete an animation with the × on its button to free a slot.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun VisualStyleNote(style: RingStyle) {
    val text = when (style) {
        RingStyle.GALAXY -> "Galaxy: Earth is blue and green by default. Pick an app color, a contact color or a default ring color (with \"Use notification app's accent color\" off) to recolor it. More rings add Mars, Jupiter and Saturn; a thicker ring moves the orbits further from the Sun."
        RingStyle.WAVES -> "Water Waves: rain drops ripple across a pond around the camera. More rings add wider waves."
        RingStyle.CRYSTAL -> "Crystal: a quartz crown grows around the camera. Sweep sends a highlight around the crystals. More rings add crystal layers."
        RingStyle.LIQUID -> "Liquid: fluid segments pulse and flow around the camera. More rings add outer layers."
        RingStyle.VOLCANO -> "Volcano: a smoking crater with glowing lava around the camera. More rings add detail."
        RingStyle.FROSTED -> "Frosted: a translucent frosted-glass layer with soft highlights and a flowing color sheen. Multi-color sections flow around every ring, and up to four nested rings can each keep their own color."
        RingStyle.AQUARIUM -> "Aquarium: animated clownfish, bubbles and sea anemones surround the camera. Choose a ring color to recolor the anemone tentacles, or enable multi-color sections to give each tentacle cluster its own color; the fish and water retain their natural colors."
        RingStyle.JELLYFISH -> "Jellyfish: a glowing jellyfish swims around the camera with seven flowing tentacles. Multi-color sections assign different colors to its tentacles."
        RingStyle.LIGHTNING -> "Lightning: four animated electric arcs and branching bolts crackle around the camera. Multi-color sections give each arc and bolt its own color."
        RingStyle.SPIDER_WEB -> "Spider web: a spider hunts across a detailed web. Multi-color sections divide the web into colored radial sectors, like slices of a pie chart."
        RingStyle.FIRE -> "Fire: a bright corona, animated flame tongues and rising embers surround the camera. Multi-color sections color the flames by their angular position."
        RingStyle.HEARTS -> "Natural colors are used until you pick an app, contact or default ring color. More rings add extra heart rings."
        RingStyle.VINES -> "Vines: two animated vines, leaves, flowers and a flying butterfly wrap around the camera. Multi-color sections divide the vines, leaves and flowers into independently colored arcs; the butterfly keeps its blue palette."
        in RingStyle.customSlots -> "Custom AI scene. Parts marked with ringIndex follow the selected nested-ring count and colors; parts marked with segmentIndex follow the selected multi-color section palette. Untagged parts keep their authored colors. Ring thickness and Sweep do not affect scene artwork."
        in RingStyle.fixedPaletteStyles -> "Fixed colors; the ring color setting does not apply to this theme."
        else -> null
    }
    if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Slider that is greyed out when the visual effect ignores it; tapping it explains why. */
@Composable
private fun SizeSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, enabled: Boolean, onChange: (Float) -> Unit) {
    val ctx = LocalContext.current
    Text(label, color = if (enabled) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
    Box {
        Slider(value, onChange, enabled = enabled, valueRange = range)
        if (!enabled) Box(Modifier.matchParentSize().pointerInput(Unit) {
            detectTapGestures {
                Toast.makeText(ctx, "This effect does not support ring thickness. You can still change its size with the Cutout radius slider.", Toast.LENGTH_LONG).show()
            }
        })
    }
}

@Composable
private fun InfoButton(onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.20f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.9f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text("i", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            modifier = Modifier.scale(0.84f),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                checkedBorderColor = MaterialTheme.colorScheme.primary,
                checkedIconColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = Color(0xFFD6D6D6),
                uncheckedTrackColor = Color(0xFF3A3A3A),
                uncheckedBorderColor = Color(0xFF7A7A7A),
                disabledCheckedThumbColor = Color(0xFFBDBDBD),
                disabledCheckedTrackColor = Color(0xFF2A4A5C),
                disabledUncheckedThumbColor = Color(0xFF8A8A8A),
                disabledUncheckedTrackColor = Color(0xFF2A2A2A),
                disabledUncheckedBorderColor = Color(0xFF4A4A4A)
            )
        )
    }
}

@Composable
private fun ColorPalette(
    selected: Int,
    enabled: Boolean = true,
    onPick: (Int) -> Unit,
    onDefault: (() -> Unit)? = null,
    onEraser: (() -> Unit)? = null,
    colors: List<Int> = palette
) {
    var showPicker by remember { mutableStateOf(false) }
    // Themes with a fixed palette dim the whole palette and swallow taps.
    Box(Modifier.alpha(if (enabled) 1f else 0.28f)) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val dotSize = minOf(30.dp, (maxWidth - 48.dp) / 9f)
        // Nine swatches per row; the "+", eraser and default buttons sit at the end of the last row.
        val rows = colors.chunked(9)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            rows.forEachIndexed { rowIndex, rowColors ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowColors.forEach { color ->
                        Box(Modifier.size(dotSize).clip(CircleShape).background(Color(color))
                            .border(if (color == selected) 2.dp else 0.dp,
                                if (color == selected) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                            .clickable { onPick(color) })
                    }
                    if (rowIndex != rows.lastIndex) return@Row
                    Box(Modifier.size(dotSize).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer)
                        .clickable { showPicker = true }, contentAlignment = Alignment.Center) {
                        Text("+", style = MaterialTheme.typography.titleLarge)
                    }
                    if (onEraser != null) {
                        Box(Modifier.size(dotSize).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(if (selected == 0) 2.dp else 0.dp,
                                if (selected == 0) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                            .clickable { onEraser() }, contentAlignment = Alignment.Center) {
                            EraserGlyph(Modifier.size(dotSize * 0.62f))
                        }
                    }
                    if (onDefault != null) {
                        Box(Modifier.size(dotSize).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(if (selected == 0) 2.dp else 0.dp,
                                if (selected == 0) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                            .clickable { onDefault() }, contentAlignment = Alignment.Center) {
                            Text("D", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
    if (!enabled) Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { } })
    }
    if (showPicker) CustomColorDialog(selected, onDismiss = { showPicker = false }) {
        onPick(it)
        showPicker = false
    }
}

/** Small eraser icon drawn inside an eraser swatch of the color palette. */
@Composable
private fun EraserGlyph(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        rotate(degrees = -35f) {
            val bodyW = w * 0.92f
            val bodyH = h * 0.56f
            val left = (w - bodyW) / 2f
            val top = (h - bodyH) / 2f
            val radius = CornerRadius(bodyH * 0.22f)
            drawRoundRect(Color(0xFFFF8FA3), Offset(left, top),
                androidx.compose.ui.geometry.Size(bodyW * 0.52f, bodyH), radius)
            drawRoundRect(Color(0xFFECEFF1), Offset(left + bodyW * 0.5f, top),
                androidx.compose.ui.geometry.Size(bodyW * 0.5f, bodyH), radius)
            drawRoundRect(Color(0xFF9AA0A6), Offset(left, top),
                androidx.compose.ui.geometry.Size(bodyW, bodyH), radius,
                style = Stroke(width = (w * 0.06f).coerceAtLeast(1f)))
        }
    }
}

@Composable
private fun CustomColorDialog(initialColor: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val hsv = remember(initialColor) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(
            if (initialColor == 0) android.graphics.Color.CYAN else initialColor, it
        ) }
    }
    var hue by remember(initialColor) { mutableStateOf(hsv[0]) }
    var saturation by remember(initialColor) { mutableStateOf(hsv[1]) }
    var value by remember(initialColor) { mutableStateOf(hsv[2]) }
    val chosen = remember(hue, saturation, value) {
        android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value))
    }
    val hueColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom color") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Canvas(Modifier.fillMaxWidth().height(190.dp)
                    .pointerInput(hue) {
                        detectTapGestures { point ->
                            saturation = (point.x / size.width).coerceIn(0f, 1f)
                            value = (1f - point.y / size.height).coerceIn(0f, 1f)
                        }
                    }
                    .pointerInput(hue) {
                        detectDragGestures { change, _ ->
                            saturation = (change.position.x / size.width).coerceIn(0f, 1f)
                            value = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                            change.consume()
                        }
                    }) {
                    drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                    val marker = Offset(saturation * size.width, (1f - value) * size.height)
                    drawCircle(Color.White, radius = 8.dp.toPx(), center = marker,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
                }
                Text("Hue")
                Slider(hue, { hue = it }, valueRange = 0f..360f)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(42.dp).clip(CircleShape).background(Color(chosen)))
                    Text("#%06X".format(0xFFFFFF and chosen))
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(chosen) }) { Text("Use color") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Process-wide launcher-icon cache: an icon is decoded once, never on the UI thread. */
private object AppIconCache {
    private val cache = android.util.LruCache<String, ImageBitmap>(200)
    fun get(pkg: String): ImageBitmap? = cache.get(pkg)
    fun put(pkg: String, icon: ImageBitmap) { cache.put(pkg, icon) }
}

/**
 * Returns the app's icon, or null while it is still loading. Cache hits are returned
 * synchronously (no flicker when a row scrolls back into view); misses are decoded on
 * Dispatchers.IO instead of blocking composition on the main thread.
 */
@Composable
private fun rememberAppIcon(pkg: String): ImageBitmap? {
    val appContext = LocalContext.current.applicationContext
    val icon by produceState(AppIconCache.get(pkg), pkg) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap()
                }.getOrNull()
            }?.also { AppIconCache.put(pkg, it) }
        }
    }
    return icon
}

@Composable
private fun AppRow(app: AppInfo, color: Int?, enabled: Boolean, compact: Boolean = false, warn: Boolean = false, onClick: () -> Unit) {
    val icon = rememberAppIcon(app.pkg)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = if (compact) 2.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Image(icon, null, Modifier.size(if (compact) 28.dp else 40.dp)) else Spacer(Modifier.size(if (compact) 28.dp else 40.dp))
        Spacer(Modifier.width(if (compact) 8.dp else 12.dp))
        Text(app.label, Modifier.weight(1f))
        when {
            !enabled -> Text("off", style = MaterialTheme.typography.labelMedium)
            warn -> Text("⚠ on", style = MaterialTheme.typography.labelMedium, color = Color(0xFFFFB300))
            color != null -> Box(Modifier.size(24.dp).clip(CircleShape).background(Color(color)))
            else -> Text("default", style = MaterialTheme.typography.labelMedium)
        }
    }
}

