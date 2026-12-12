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
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.input.pointer.pointerInput
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.notchglow.data.RingSettings
import app.notchglow.data.PixelArtMode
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
private enum class MainTab { NOTCH_GLOW, PIXEL_ART, ABOUT_APP }
private val palette = listOf(
    "#FF1744", "#FF9100", "#FFEA00", "#00E676", "#00E5FF", "#2979FF",
    "#651FFF", "#D500F9", "#F50057", "#FFFFFF", "#25D366", "#0088CC",
    "#00BFA5", "#FF6D00", "#90A4AE"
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
    var appResumed by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        appResumed = true
        notifOk = Permissions.isNotificationListenerEnabled(ctx)
        a11yOk = Permissions.isAccessibilityEnabled(ctx)
        a11yRunning = RingAccessibilityService.instance != null
        onPauseOrDispose {
            appResumed = false
            RingAccessibilityService.instance?.hidePreviewRing()
        }
    }

    LaunchedEffect(appResumed, a11yOk) {
        if (appResumed && a11yOk) {
            delay(1200)
            a11yRunning = RingAccessibilityService.instance != null
        }
    }

    var enabled by remember { mutableStateOf(settings.enabled) }
    var durationSec by remember { mutableStateOf(settings.durationMs / 1000f) }
    var keepUntilUnlock by remember { mutableStateOf(settings.keepUntilUnlock) }
    var doubleTapReveal by remember { mutableStateOf(settings.doubleTapReveal) }
    var blinkWhileLocked by remember { mutableStateOf(settings.blinkWhileLocked) }
    var blinkCycleSeconds by remember { mutableIntStateOf(settings.blinkCycleSeconds) }
    var alwaysOnBrightnessPercent by remember { mutableIntStateOf(settings.alwaysOnBrightnessPercent) }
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
    var appSearchQuery by remember { mutableStateOf("") }
    val notchListState = rememberLazyListState()
    var splitNotificationColors by remember { mutableStateOf(settings.splitNotificationColors) }
    var skipAlarmsAndCalls by remember { mutableStateOf(settings.skipAlarmsAndCalls) }
    var allAppsDefaultEnabled by remember { mutableStateOf(settings.allAppsDefaultEnabled) }
    var sensitiveWarningExpanded by remember { mutableStateOf(true) }
    var permissionsExpanded by remember { mutableStateOf(settings.permissionsExpanded) }
    var showServiceHelp by remember { mutableStateOf(false) }
    var showPreviewPermissionHelp by remember { mutableStateOf(false) }
    var autoAccessibilityRecovery by remember { mutableStateOf(settings.autoAccessibilityRecovery) }
    var selectedTab by remember { mutableStateOf(MainTab.NOTCH_GLOW) }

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
    val previewAllowed = appResumed && a11yOk && selectedTab == MainTab.NOTCH_GLOW &&
        settings.pixelArtMode != PixelArtMode.ALONE
    LaunchedEffect(previewAllowed) {
        if (!previewAllowed) {
            RingAccessibilityService.instance?.hidePreviewRing()
            return@LaunchedEffect
        }
        snapshotFlow {
            listOf<Any?>(
                defaultColor, showIcon, segmentCount, nestedCount, thickness, motionStyle,
                visualStyle, manualX, manualY, manualRadius, blendSegments, colorRefresh
            )
        }.collectLatest {
            delay(24)
            repeat(12) {
                val service = RingAccessibilityService.instance
                if (service != null) {
                    service.refreshPreviewRing(defaultColor)
                    return@collectLatest
                }
                delay(250)
            }
        }
    }
    // Perf: the live preview ring is a full-screen animated overlay drawn on this same main
    // thread. Freeze it while the settings list is scrolling so scrolling gets the frame budget.
    LaunchedEffect(notchListState) {
        snapshotFlow { notchListState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling -> RingAccessibilityService.instance?.setPreviewPaused(scrolling) }
    }
    LaunchedEffect(visualStyle) {
        if (visualStyle in setOf(RingStyle.ELECTRIC, RingStyle.CRYSTAL, RingStyle.LIQUID) && nestedCount > 1) {
            nestedCount = 1
            settings.nestedRingCount = 1
        }
    }
    DisposableEffect(Unit) {
        onDispose { RingAccessibilityService.instance?.hidePreviewRing() }
    }

    LaunchedEffect(appSearchQuery) {
        if (appSearchQuery.isNotBlank()) {
            delay(100)
            val lastIndex = notchListState.layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) notchListState.animateScrollToItem(lastIndex)
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(selected = selectedTab == MainTab.NOTCH_GLOW,
                    onClick = { selectedTab = MainTab.NOTCH_GLOW },
                    icon = { Text("◉", fontSize = 26.sp, color = if (selectedTab == MainTab.NOTCH_GLOW) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.height(32.dp)) }, label = { Text("Notch Glow") })
                NavigationBarItem(selected = selectedTab == MainTab.PIXEL_ART,
                    onClick = { selectedTab = MainTab.PIXEL_ART },
                    icon = { Text("▦", fontSize = 26.sp, color = if (selectedTab == MainTab.PIXEL_ART) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.height(32.dp)) }, label = { Text("Pixel Art") })
                NavigationBarItem(selected = selectedTab == MainTab.ABOUT_APP,
                    onClick = { selectedTab = MainTab.ABOUT_APP },
                    icon = { Text("ⓘ", fontSize = 26.sp, color = if (selectedTab == MainTab.ABOUT_APP) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.height(32.dp)) }, label = { Text("About app") })
            }
        }
    ) { padding ->
        when (selectedTab) {
            MainTab.NOTCH_GLOW -> LazyColumn(
                state = notchListState,
                contentPadding = padding,
                modifier = Modifier.padding(horizontal = 16.dp).imePadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            item {
                Text("NotchGlow", style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(top = 16.dp))
                Text("Customize the light around your camera cutout.", style = MaterialTheme.typography.bodyMedium)
            }

            if (!a11yOk) item {
                Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Canvas(Modifier.size(68.dp)) {
                            val c = Color(defaultColor)
                            drawCircle(c.copy(alpha = 0.18f), radius = size.minDimension * 0.43f)
                            drawCircle(c, radius = size.minDimension * 0.31f, style = Stroke(width = 5.dp.toPx()))
                            drawCircle(Color.Black, radius = size.minDimension * 0.22f)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Ring preview", style = MaterialTheme.typography.titleSmall)
                            Text(visualStyle.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("⚠", modifier = Modifier.clickable { showPreviewPermissionHelp = true }.padding(8.dp), color = Color(0xFFFFB300), fontSize = 24.sp)
                    }
                }
                if (showPreviewPermissionHelp) AlertDialog(
                    onDismissRequest = { showPreviewPermissionHelp = false },
                    title = { Text("Permissions required for live rings") },
                    text = { Text("This is an in-app preview only. To show a real ring over other apps when a notification arrives, grant Notification access and Accessibility in the Necessary permissions section.") },
                    confirmButton = { TextButton(onClick = { showPreviewPermissionHelp = false }) { Text("Got it") } }
                )
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth().clickable {
                            permissionsExpanded = !permissionsExpanded
                            settings.permissionsExpanded = permissionsExpanded
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Text("Necessary permissions", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(if (permissionsExpanded) "▼" else "▶", color = MaterialTheme.colorScheme.primary, fontSize = 24.sp)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                Modifier.fillMaxWidth().clickable { sensitiveWarningExpanded = !sensitiveWarningExpanded },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Important: turn the ring OFF for Clock and Phone apps",
                                    modifier = Modifier.weight(1f), color = Color(0xFFFFB300),
                                    fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Text(if (sensitiveWarningExpanded) "▼" else "▶", color = Color(0xFFFFB300))
                            }
                            if (sensitiveWarningExpanded) {
                                Text("NotchGlow uses a black overlay. For apps that ring or show a full-screen call UI, this can hide alarms or incoming calls. In the app list below, open Clock and Phone apps and switch off Show ring for this app.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(if (sensitiveAppLabels.isEmpty()) "Alarm and call notifications are also skipped automatically."
                                    else "Already OFF by default: " + sensitiveAppLabels.joinToString(", ") + ". Alarm and call notifications are also skipped automatically.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = {
                                    uiScope.launch {
                                        val last = notchListState.layoutInfo.totalItemsCount - 1
                                        if (last >= 0) notchListState.animateScrollToItem(last)
                                    }
                                }) { Text("Go to app list", color = Color(0xFFFFB300)) }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Complete the setup steps in order: allow restricted settings first on Android 13+ when installed from an APK, then grant Notification access and Accessibility. Xiaomi options help keep the service running in the background.",
                                modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall
                            )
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
                                        when {
                                            !autoAccessibilityRecovery -> Text("Accessibility auto-recovery is turned off. NotchGlow will not automatically re-enable the Accessibility service if Android or the phone manufacturer disables it.")
                                            ServiceHealth.canWriteSecureSettings(ctx) -> Text("Accessibility auto-recovery is enabled and its optional system permission is granted.")
                                            else -> {
                                                Text("Accessibility auto-recovery is enabled, but needs a one-time optional ADB permission. Connect the phone to a PC and run:")
                                                Text("adb shell pm grant app.notchglow android.permission.WRITE_SECURE_SETTINGS")
                                            }
                                        }
                                        Text("The extra ADB permission is not required for normal ring display or notification monitoring.")
                                    }
                                },
                                confirmButton = { TextButton(onClick = { showServiceHelp = false }) { Text("Got it") } }
                            )
                        }
                        if (permissionsExpanded) {
                        SwitchRow("Skip alarm and call notifications", skipAlarmsAndCalls) {
                            skipAlarmsAndCalls = it
                            settings.skipAlarmsAndCalls = it
                        }
                        SwitchRow("Automatically restore Accessibility", autoAccessibilityRecovery) {
                            autoAccessibilityRecovery = it
                            settings.autoAccessibilityRecovery = it
                            ServiceHealth.check(ctx)
                        }
                        Text(
                            if (autoAccessibilityRecovery) {
                                "When enabled, NotchGlow can restore its Accessibility service if Android or the phone manufacturer turns it off. This requires the optional one-time ADB permission shown in the service help."
                            } else {
                                "When disabled, NotchGlow will respect manual deactivation and will not automatically turn Accessibility back on."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                            warn = !notifOk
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
                            warn = !a11yOk
                        ) { Permissions.openAccessibilitySettings(ctx) }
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
                            "Open settings"
                        ) { Permissions.openBatterySettings(ctx) }
                        PermissionRow(
                            "App permissions",
                            "Optional device-specific permissions. Open this if HyperOS shows an extra permission prompt or blocks background activity.",
                            "Optional",
                            "Open settings"
                        ) { Permissions.openXiaomiAppPermissions(ctx) }
                    }
                    }
                }
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeading("General")
                        SwitchRow("Enable notification rings", enabled) {
                            enabled = it
                            settings.enabled = it
                            ServiceHealth.check(ctx)
                        }
                        SwitchRow("Show app icon below the ring", showIcon) { showIcon = it; settings.showAppIcon = it }
                        SwitchRow("Use notification app's accent color", useNotifColor) {
                            useNotifColor = it; settings.useNotificationColor = it
                        }
                        Text("Display duration: ${"%.1f".format(durationSec)} s")
                        Slider(durationSec, { durationSec = it; settings.durationMs = (it * 1000).roundToInt() }, valueRange = 1f..10f)
                        SwitchRow("Keep ring visible until the phone is unlocked", keepUntilUnlock) {
                            keepUntilUnlock = it
                            settings.keepUntilUnlock = it
                        }
                        if (keepUntilUnlock) {
                            Text("This applies when the notification arrives while the screen is locked. If the phone is already unlocked, the normal display duration is used.", style = MaterialTheme.typography.bodySmall)
                            SwitchRow("Blink while waiting for unlock", blinkWhileLocked) {
                                blinkWhileLocked = it
                                settings.blinkWhileLocked = it
                            }
                            if (blinkWhileLocked) {
                                Text("Blink cycle: $blinkCycleSeconds s")
                                Slider(
                                    blinkCycleSeconds.toFloat(),
                                    {
                                        blinkCycleSeconds = it.roundToInt().coerceIn(1, 10)
                                        settings.blinkCycleSeconds = blinkCycleSeconds
                                    },
                                    valueRange = 1f..10f,
                                    steps = 8
                                )
                            }
                            Text("Always-on screen brightness: $alwaysOnBrightnessPercent%")
                            Slider(
                                alwaysOnBrightnessPercent.toFloat(),
                                {
                                    alwaysOnBrightnessPercent = it.roundToInt().coerceIn(0, 100)
                                    settings.alwaysOnBrightnessPercent = alwaysOnBrightnessPercent
                                },
                                valueRange = 0f..100f,
                                steps = 99
                            )
                            Text("Controls the phone display brightness while the black screen is kept on until unlock. This is an AOD-like fallback, not hardware Always-On Display, and it can use more battery.", style = MaterialTheme.typography.bodySmall)
                        }
                        SwitchRow("Split ring colors for simultaneous app notifications", splitNotificationColors) {
                            splitNotificationColors = it
                            settings.splitNotificationColors = it
                        }
                        if (splitNotificationColors) {
                            Text("When 2–5 different apps have active notifications, the ring can be divided into sections using each app's color. This global behavior is used only when the notifying app has no app-specific appearance or contact color.", style = MaterialTheme.typography.bodySmall)
                        }
                        SwitchRow("Double-tap to show the real screen", doubleTapReveal) {
                            doubleTapReveal = it
                            settings.doubleTapReveal = it
                        }
                        Text("While the ring is showing, double-tap the upper part of the screen to remove the black overlay and see the normal lock screen. The bottom part is left untouched for fingerprint and swipe-up gestures.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeading("Position & ring size")
                        Text("Adjust the camera center and ring dimensions here. Manual positioning replaces automatic cutout detection.", style = MaterialTheme.typography.bodySmall)
                        Text("Ring thickness: ${"%.1f".format(thickness)} dp")
                        Slider(thickness, { thickness = it; settings.thicknessDp = it }, valueRange = 1f..10f)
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
                Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeading("Light appearance")
                        Text("Motion effects", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf(RingStyle.SOLID, RingStyle.PULSE, RingStyle.SWEEP).forEach { option ->
                                FilterChip(selected = motionStyle == option, onClick = { motionStyle = option; settings.motionStyle = option },
                                    label = { Text(option.name.lowercase().replaceFirstChar { it.uppercase() }) })
                            }
                        }
                        Text("Visual effects", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            RingStyle.visualStyles.forEach { option ->
                                FilterChip(selected = visualStyle == option, onClick = {
                                    visualStyle = option
                                    settings.visualStyle = option
                                    if (option in setOf(RingStyle.ELECTRIC, RingStyle.CRYSTAL, RingStyle.LIQUID)) {
                                        if (nestedCount > 1) {
                                            nestedCount = 1
                                            settings.nestedRingCount = 1
                                            Toast.makeText(ctx, "${option.name.lowercase().replaceFirstChar { it.uppercase() }} does not support multiple nested rings. Nested rings have been turned off.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                    label = { Text(option.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }) })
                            }
                        }
                        when (visualStyle) {
                            RingStyle.GALAXY -> Text("Galaxy: Earth is blue and green by default. Pick an app color, a contact color or a default ring color (with \"Use notification app's accent color\" off) to recolor it. More rings add Mars, Jupiter and Saturn; a thicker ring moves the orbits further from the Sun.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            RingStyle.ELECTRIC -> Text("Electric: a bright animated plasma halo with branching arcs and lightning bolts. When multi-color sections are enabled, each arc and bolt uses its own selected color.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            RingStyle.CRYSTAL -> Text("Crystal: a cluster of faceted quartz-like crystals grows around the camera. Multi-color sections tint crystals by their angle, while the sweep motion adds moving highlights.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            RingStyle.LIQUID -> Text("Liquid: a flowing, fluid ring with a shifting contour and a smooth color gradient. Add section colors to create a blended multi-color flow.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            RingStyle.FROSTED -> Text("Frosted: translucent frosted-glass rings with soft highlights and a flowing color sheen. Multiple nested rings can be styled independently.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            RingStyle.AQUARIUM -> Text("Aquarium: animated clownfish, bubbles and sea anemones surround the camera. Choose a ring color to recolor the anemone tentacles; the fish and water retain their natural colors.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            RingStyle.JELLYFISH -> Text("Jellyfish: a glowing jellyfish swims around the camera with seven flowing tentacles. Multi-color sections assign different colors to its tentacles.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            RingStyle.LIGHTNING -> Text("Lightning: four animated electric arcs and branching bolts crackle around the camera. Multi-color sections give each arc and bolt its own color.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            RingStyle.SPIDER_WEB -> Text("Spider web: a spider hunts across a detailed web. Multi-color sections divide the web into colored radial sectors, like slices of a pie chart.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            RingStyle.FIRE -> Text("Fire: a bright corona, animated flame tongues and rising embers surround the camera. Multi-color sections color the flames by their angular position.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            RingStyle.HEARTS, RingStyle.VINES -> Text("Natural colors are used until you pick an app, contact or default ring color. Hearts: more rings add extra heart rings.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            in RingStyle.fixedPaletteStyles -> Text("Fixed colors; the ring color setting does not apply to this theme.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            else -> Unit
                        }
                        if ((segmentCount == 1 && nestedCount == 1) ||
                            (visualStyle in RingStyle.themedStyles && visualStyle !in RingStyle.fixedPaletteStyles)) {
                            Text("Default ring color")
                            ColorPalette(defaultColor) { defaultColor = it; settings.defaultColor = it }
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeading("Multi-color ring")
                        Text("Divide each ring into colored sections. Choose 1 for a normal single-color ring.", style = MaterialTheme.typography.bodySmall)
                        Text("Number of sections: $segmentCount")
                        Slider(segmentCount.toFloat(), {
                            segmentCount = it.roundToInt().coerceIn(1, 8)
                            settings.segmentCount = segmentCount
                        }, modifier = Modifier.padding(horizontal = 12.dp), valueRange = 1f..8f, steps = 6)
                        if (segmentCount > 1) {
                            SwitchRow("Blend section colors smoothly", blendSegments) {
                                blendSegments = it
                                settings.blendSegments = it
                            }
                            for (index in 0 until segmentCount) {
                                Text("Section ${index + 1} color")
                                ColorPalette(remember(index, colorRefresh) { settings.segmentColor(index) }) {
                                    settings.setSegmentColor(index, it)
                                    colorRefresh++
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeading("Nested rings")
                        Text("Draw multiple concentric rings. Each ring can have its own color.", style = MaterialTheme.typography.bodySmall)
                        Text("Number of rings: $nestedCount")
                        val nestedRingsSupported = visualStyle !in setOf(RingStyle.ELECTRIC, RingStyle.CRYSTAL, RingStyle.LIQUID)
                        Slider(nestedCount.toFloat(), {
                            nestedCount = it.roundToInt().coerceIn(1, 4)
                            settings.nestedRingCount = nestedCount
                        }, enabled = nestedRingsSupported, modifier = Modifier.padding(horizontal = 12.dp), valueRange = 1f..4f, steps = 2)
                        if (!nestedRingsSupported) Text("${visualStyle.name.lowercase().replaceFirstChar { it.uppercase() }} does not support multiple nested rings.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        if (nestedCount > 1) {
                            for (index in 0 until nestedCount) {
                                Text("Ring ${index + 1} color")
                                ColorPalette(remember(index, colorRefresh) { settings.nestedColor(index) }) {
                                    settings.setNestedColor(index, it)
                                    colorRefresh++
                                }
                            }
                        }
                    }
                }
            }

            item(key = "ring_apps_assignments") {
                Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeading("Apps and contact assignments")
                        SwitchRow("Default: enable ring for all apps", allAppsDefaultEnabled) {
                            allAppsDefaultEnabled = it
                            settings.allAppsDefaultEnabled = it
                            rulesVersion++
                        }
                        Text(
                            if (allAppsDefaultEnabled) "All apps are enabled by default except Phone and Clock. Changing this mode resets individual app on/off overrides."
                            else "All apps are OFF by default. Enable each app separately below. Changing this mode resets individual app on/off overrides; Phone and Clock stay OFF by default.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = appSearchQuery,
                            onValueChange = { appSearchQuery = it },
                            placeholder = { Text("Search apps", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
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
                            Modifier.fillMaxWidth().heightIn(max = 360.dp),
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
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))), colors = CardDefaults.cardColors(containerColor = Color.Transparent)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeading("Backup and restore")
                        Text("Backup includes all preferences, app/contact customizations and saved Pixel Art designs.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { exportBackupLauncher.launch("notchglow-settings-backup.json") }) { Text("Export backup") }
                            Spacer(Modifier.width(10.dp))
                            TextButton(onClick = { importBackupLauncher.launch(arrayOf("application/json", "text/*")) }) { Text("Restore backup") }
                        }
                    }
                }
            }
            }
            MainTab.PIXEL_ART -> PixelArtScreen(settings, apps, Modifier.padding(padding))
            MainTab.ABOUT_APP -> AboutAppScreen(Modifier.padding(padding))
        }
    }

    dialogApp?.let { app ->
        var appOn by remember(app.pkg) { mutableStateOf(settings.isAppEnabled(app.pkg)) }
        var color by remember(app.pkg) { mutableStateOf(settings.appColor(app.pkg)) }
        var appMotion by remember(app.pkg, rulesVersion) { mutableStateOf(settings.appMotionStyle(app.pkg)) }
        var appVisual by remember(app.pkg, rulesVersion) { mutableStateOf(settings.appVisualStyle(app.pkg)) }
        var appMultiColorEnabled by remember(app.pkg, rulesVersion) { mutableStateOf(settings.isAppMultiColorEnabled(app.pkg)) }
        var appSegmentCount by remember(app.pkg, rulesVersion) { mutableIntStateOf(settings.appSegmentCount(app.pkg)) }
        var appBlendSegments by remember(app.pkg, rulesVersion) { mutableStateOf(settings.appBlendSegments(app.pkg)) }
        var appNestedRingsEnabled by remember(app.pkg, rulesVersion) { mutableStateOf(settings.isAppNestedRingsEnabled(app.pkg)) }
        var appNestedRingCount by remember(app.pkg, rulesVersion) { mutableIntStateOf(settings.appNestedRingCount(app.pkg)) }
        AlertDialog(
            onDismissRequest = { dialogApp = null; rulesVersion++ },
            containerColor = Color(0xFF292929),
            title = { Text(app.label) },
            text = {
                var contactName by remember(app.pkg) { mutableStateOf("") }
                var contactColor by remember(app.pkg) { mutableIntStateOf(android.graphics.Color.CYAN) }
                var contactMotion by remember(app.pkg) { mutableStateOf<RingStyle?>(null) }
                var contactVisual by remember(app.pkg) { mutableStateOf<RingStyle?>(null) }
                val contactRules = remember(app.pkg, rulesVersion) {
                    settings.contactNames(app.pkg).map { it to settings.contactColor(app.pkg, it) }
                }
                Column(
                    Modifier.widthIn(min = 300.dp, max = 480.dp).heightIn(max = 600.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SwitchRow("Show ring for this app", appOn) { appOn = it; settings.setAppEnabled(app.pkg, it) }
                    Text("Default color for this app")
                    ColorPalette(color ?: 0) { color = it; settings.setAppColor(app.pkg, it) }

                    Text("Motion mode for this app", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = appMotion == null, onClick = {
                            appMotion = null; settings.setAppMotionStyle(app.pkg, null)
                        }, label = { Text("Default") })
                        listOf(RingStyle.SOLID, RingStyle.PULSE, RingStyle.SWEEP).forEach { option ->
                            FilterChip(selected = appMotion == option, onClick = {
                                appMotion = option; settings.setAppMotionStyle(app.pkg, option)
                            }, label = { Text(option.name.lowercase().replaceFirstChar { it.uppercase() }) })
                        }
                    }
                    Text("Visual mode for this app", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = appVisual == null, onClick = {
                            appVisual = null; settings.setAppVisualStyle(app.pkg, null)
                        }, label = { Text("Default") })
                        RingStyle.visualStyles.forEach { option ->
                            FilterChip(selected = appVisual == option, onClick = {
                                appVisual = option; settings.setAppVisualStyle(app.pkg, option)
                            }, label = { Text(option.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }) })
                        }
                    }

                    SwitchRow("Use app-specific multi-color sections", appMultiColorEnabled) {
                        appMultiColorEnabled = it
                        settings.setAppMultiColorEnabled(app.pkg, it)
                    }
                    if (appMultiColorEnabled) {
                        Text("Number of sections: $appSegmentCount")
                        Slider(
                            appSegmentCount.toFloat(),
                            {
                                appSegmentCount = it.roundToInt().coerceIn(1, 8)
                                settings.setAppSegmentCount(app.pkg, appSegmentCount)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                            valueRange = 1f..8f,
                            steps = 6
                        )
                        if (appSegmentCount > 1) {
                            SwitchRow("Blend this app's section colors", appBlendSegments) {
                                appBlendSegments = it
                                settings.setAppBlendSegments(app.pkg, it)
                            }
                            for (index in 0 until appSegmentCount) {
                                Text("Section ${index + 1} color")
                                ColorPalette(remember(index, colorRefresh) { settings.appSegmentColor(app.pkg, index) }) {
                                    settings.setAppSegmentColor(app.pkg, index, it)
                                    colorRefresh++
                                }
                            }
                        }
                    }

                    SwitchRow("Use app-specific nested rings", appNestedRingsEnabled) {
                        appNestedRingsEnabled = it
                        settings.setAppNestedRingsEnabled(app.pkg, it)
                    }
                    if (appNestedRingsEnabled) {
                        Text("Number of rings: $appNestedRingCount")
                        Slider(
                            appNestedRingCount.toFloat(),
                            {
                                appNestedRingCount = it.roundToInt().coerceIn(1, 4)
                                settings.setAppNestedRingCount(app.pkg, appNestedRingCount)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                            valueRange = 1f..4f,
                            steps = 2
                        )
                        if (appNestedRingCount > 1) {
                            for (index in 0 until appNestedRingCount) {
                                Text("Ring ${index + 1} color")
                                ColorPalette(remember(index, colorRefresh) { settings.appNestedColor(app.pkg, index) }) {
                                    settings.setAppNestedColor(app.pkg, index, it)
                                    colorRefresh++
                                }
                            }
                        }
                    }

                    Text("Contact-specific colors", style = MaterialTheme.typography.titleSmall)
                    Text("Enter the sender name as it appears in notifications. A matching contact color has the highest priority and replaces multi-color palettes with that contact's color. Sender matching depends on what the messaging app exposes to Android.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = contactName,
                        onValueChange = { contactName = it },
                        label = { Text("Contact or sender name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Motion mode for this contact", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = contactMotion == null, onClick = { contactMotion = null }, label = { Text("App/default") })
                        listOf(RingStyle.SOLID, RingStyle.PULSE, RingStyle.SWEEP).forEach { option ->
                            FilterChip(selected = contactMotion == option, onClick = { contactMotion = option },
                                label = { Text(option.name.lowercase().replaceFirstChar { it.uppercase() }) })
                        }
                    }
                    Text("Visual mode for this contact", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = contactVisual == null, onClick = { contactVisual = null }, label = { Text("App/default") })
                        RingStyle.visualStyles.forEach { option ->
                            FilterChip(selected = contactVisual == option, onClick = { contactVisual = option },
                                label = { Text(option.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }) })
                        }
                    }
                    ColorPalette(contactColor) { contactColor = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (contactName.isNotBlank()) {
                                    settings.setContactColor(app.pkg, contactName, contactColor)
                                    contactName = ""
                                    rulesVersion++
                                }
                            },
                            enabled = contactName.isNotBlank()
                        ) { Text("Save contact color") }
                        TextButton(
                            onClick = {
                                if (contactName.isNotBlank()) {
                                    settings.setContactMotionStyle(app.pkg, contactName, contactMotion)
                                    settings.setContactVisualStyle(app.pkg, contactName, contactVisual)
                                    contactName = ""
                                    rulesVersion++
                                }
                            },
                            enabled = contactName.isNotBlank()
                        ) { Text("Save contact modes") }
                    }
                    contactRules.forEach { (name, ruleColor) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(22.dp).clip(CircleShape).background(Color(ruleColor ?: android.graphics.Color.CYAN)))
                            Text(name, Modifier.weight(1f).padding(start = 10.dp))
                            TextButton(onClick = {
                                settings.setContactColor(app.pkg, name, null)
                                rulesVersion++
                            }) { Text("Remove") }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ dialogApp = null; rulesVersion++ }) { Text("Done") } },
            dismissButton = {
                TextButton({ color = null; settings.setAppColor(app.pkg, null); dialogApp = null; rulesVersion++ }) {
                    Text("Use default color")
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PixelArtScreen(settings: RingSettings, apps: List<AppInfo>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(settings.pixelArtMode) }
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
    var editingId by remember { mutableStateOf<String?>(initialEditingDesign?.id) }
    var locked by remember { mutableStateOf(initialEditingDesign != null) }
    var designs by remember { mutableStateOf(settings.pixelArtDesigns()) }
    var deleteDesign by remember { mutableStateOf<String?>(null) }
    var pixelDuration by remember { mutableStateOf(settings.pixelArtDurationMs / 1000f) }
    var keepPixelUntilUnlock by remember { mutableStateOf(settings.pixelArtKeepUntilUnlock) }
    var blinkPixel by remember { mutableStateOf(settings.pixelArtBlink) }
    var blinkCycle by remember { mutableIntStateOf(settings.pixelArtBlinkCycleSeconds) }
    var pixelBrightness by remember { mutableIntStateOf(settings.pixelArtAlwaysOnBrightnessPercent) }
    var compact by remember { mutableStateOf(settings.pixelArtCompact) }
    var pixelAppSearch by remember { mutableStateOf("") }
    var dialogPixelApp by remember { mutableStateOf<AppInfo?>(null) }
    var assignmentRefresh by remember { mutableIntStateOf(0) }
    val appSearchRequester = remember { BringIntoViewRequester() }

    LaunchedEffect(pixelAppSearch) {
        if (pixelAppSearch.isNotBlank()) {
            delay(100)
            appSearchRequester.bringIntoView()
        }
    }

    fun snapshot() {
        undoStack = (undoStack + listOf(cells.toList())).takeLast(40)
    }
    fun paintCell(index: Int, color: Int) {
        if (locked || index !in cells.indices || cells[index] == color) return
        cells = cells.toMutableList().also { it[index] = color }
        settings.setPixelArtColors(cells)
    }
    fun undo() {
        val previous = undoStack.lastOrNull() ?: return
        undoStack = undoStack.dropLast(1)
        cells = previous
        settings.setPixelArtColors(cells)
    }
    fun resizeGrid(nextRows: Int, nextColumns: Int) {
        if (locked || (nextRows == rows && nextColumns == columns)) return
        settings.resizePixelArtGrid(nextRows, nextColumns)
        rows = nextRows
        columns = nextColumns
        cells = settings.pixelArtColors()
        undoStack = emptyList()
    }
    fun saveDesign() {
        val id = settings.savePixelArtDesign(designName, rows, columns, cells, existingId = editingId)
        editingId = id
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
        locked = false
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Pixel Art", style = MaterialTheme.typography.headlineMedium)
        Text("Designs are saved in your gallery. After saving, a design is protected from accidental edits; tap the pencil to change it.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                SectionHeading("Display mode")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = mode == PixelArtMode.WITH_RING, onClick = { setMode(PixelArtMode.WITH_RING) }, label = { Text("With ring") })
                    FilterChip(selected = mode == PixelArtMode.ALONE, onClick = { setMode(PixelArtMode.ALONE) }, label = { Text("Pixel Art alone") })
                    FilterChip(selected = mode == PixelArtMode.OFF, onClick = { setMode(PixelArtMode.OFF) }, label = { Text("Off") })
                }
                Text(when (mode) {
                    PixelArtMode.WITH_RING -> "Pixel Art and the camera ring work together, with independent display timing."
                    PixelArtMode.ALONE -> "Only Pixel Art is shown; the camera ring remains independent and hidden for this mode."
                    PixelArtMode.OFF -> "Pixel Art is disabled. The camera ring works normally."
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeading("Pixel Art display")
                Text("Display duration: ${"%.1f".format(pixelDuration)} s")
                Slider(pixelDuration, {
                    pixelDuration = it
                    settings.pixelArtDurationMs = (it * 1000).roundToInt()
                }, valueRange = 1f..30f)
                SwitchRow("Keep Pixel Art visible until unlock", keepPixelUntilUnlock) {
                    keepPixelUntilUnlock = it
                    settings.pixelArtKeepUntilUnlock = it
                }
                if (keepPixelUntilUnlock) {
                    Text("Pixel Art always-on brightness: $pixelBrightness%")
                    Slider(pixelBrightness.toFloat(), {
                        pixelBrightness = it.roundToInt().coerceIn(1, 30)
                        settings.pixelArtAlwaysOnBrightnessPercent = pixelBrightness
                    }, valueRange = 0f..100f, steps = 99)
                }
                SwitchRow("Blink Pixel Art independently", blinkPixel) {
                    blinkPixel = it
                    settings.pixelArtBlink = it
                }
                if (blinkPixel) {
                    Text("Blink cycle: $blinkCycle s")
                    Slider(blinkCycle.toFloat(), {
                        blinkCycle = it.roundToInt().coerceIn(1, 10)
                        settings.pixelArtBlinkCycleSeconds = blinkCycle
                    }, valueRange = 1f..10f, steps = 8)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Overlay size", Modifier.weight(1f))
                    FilterChip(selected = !compact, onClick = { compact = false; settings.pixelArtCompact = false }, label = { Text("Full screen") })
                    FilterChip(selected = compact, onClick = { compact = true; settings.pixelArtCompact = true }, label = { Text("Compact") })
                }
                Text("The Pixel Art timer, blink and keep-until-unlock options do not change the ring's settings.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeading("LED matrix · ${columns} × ${rows}")
                Text("Rows: $rows")
                Slider(rows.toFloat(), { resizeGrid(it.roundToInt().coerceIn(3, 60), columns) }, enabled = !locked, valueRange = 3f..60f, steps = 56)
                Text("Columns: $columns")
                Slider(columns.toFloat(), { resizeGrid(rows, it.roundToInt().coerceIn(3, 60)) }, enabled = !locked, valueRange = 3f..60f, steps = 56)
                fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
                val divisor = gcd(columns, rows).coerceAtLeast(1)
                Text("Canvas ratio: ${columns / divisor}:${rows / divisor}. The drawing surface follows the selected row and column counts. New installations start at 9:16.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeading("Drawing tools")
                ColorPalette(selectedColor) { selectedColor = it; settings.pixelArtSelectedColor = it }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = selectedColor == 0, onClick = { selectedColor = 0; settings.pixelArtSelectedColor = 0 }, label = { Text("Eraser") })
                    Text(if (selectedColor == 0) "Erase cells" else "#%06X".format(0xFFFFFF and selectedColor),
                        style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { snapshot(); cells = List(rows * columns) { 0 }; settings.setPixelArtColors(cells) }, enabled = !locked) { Text("Clear") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { undo() }, enabled = undoStack.isNotEmpty() && !locked) { Text("↶ Undo") }
                    TextButton(onClick = {
                        cells = List(rows * columns) { 0 }
                        settings.setPixelArtColors(cells)
                        undoStack = emptyList()
                        editingId = null
                        settings.selectedPixelArtDesignId = null
                        designName = ""
                        locked = false
                    }) { Text("＋ New") }
                    Spacer(Modifier.weight(1f))
                    if (locked) {
                        TextButton(onClick = { locked = false }) { Text("✎") }
                    } else {
                        Button(onClick = { saveDesign() }) { Text("Save") }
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
                if (locked) Text("Saved and locked. Choose Edit to make changes, or New to start another design.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }

        SectionHeading("Design canvas")
        Canvas(
            Modifier.fillMaxWidth(0.78f).align(Alignment.CenterHorizontally)
                .aspectRatio(columns.toFloat() / rows.toFloat())
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF18191B))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                .pointerInput(rows, columns, selectedColor, locked) {
                    fun paintAt(point: Offset) {
                        if (locked) return
                        val column = (point.x / size.width * columns).toInt().coerceIn(0, columns - 1)
                        val row = (point.y / size.height * rows).toInt().coerceIn(0, rows - 1)
                        paintCell(row * columns + column, selectedColor)
                    }
                    detectTapGestures { point -> if (!locked) { snapshot(); paintAt(point) } }
                }
                .pointerInput(rows, columns, selectedColor, locked) {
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
                }
        ) {
            val cellWidth = size.width / columns
            val cellHeight = size.height / rows
            val gap = minOf(3.dp.toPx(), minOf(cellWidth, cellHeight) * 0.12f)
            val corner = CornerRadius(minOf(4.dp.toPx(), cellWidth * 0.18f))
            for (row in 0 until rows) for (column in 0 until columns) {
                val index = row * columns + column
                val left = column * cellWidth + gap
                val top = row * cellHeight + gap
                val w = cellWidth - gap * 2f
                val h = cellHeight - gap * 2f
                val color = cells.getOrElse(index) { 0 }
                if (color == 0) {
                    drawRoundRect(Color(0xFF252629), Offset(left, top), androidx.compose.ui.geometry.Size(w, h), corner)
                    drawRoundRect(Color(0xFF45474A), Offset(left, top), androidx.compose.ui.geometry.Size(w, h), corner, style = Stroke(width = 0.8.dp.toPx()))
                } else {
                    val light = Color(color)
                    drawRoundRect(light.copy(alpha = 0.16f), Offset(left - gap * 0.35f, top - gap * 0.35f),
                        androidx.compose.ui.geometry.Size(w + gap * 0.7f, h + gap * 0.7f), corner)
                    drawRoundRect(Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.78f), light.copy(alpha = 0.88f), light.copy(alpha = 0.68f)),
                        center = Offset(left + w * 0.46f, top + h * 0.42f), radius = maxOf(w, h) * 0.82f
                    ), Offset(left, top), androidx.compose.ui.geometry.Size(w, h), corner)
                    drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(left + gap, top + gap),
                        androidx.compose.ui.geometry.Size(w - gap * 2f, h - gap * 2f), corner, style = Stroke(width = 0.7.dp.toPx()))
                }
            }
        }

        SectionHeading("Saved gallery · ${designs.size}")
        if (designs.isEmpty()) {
            Text("Saved designs will appear here as numbered thumbnails.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

        Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeading("Apps and contact assignments")
                Text("Choose an app to configure its Pixel Art design and contact-specific overrides.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = pixelAppSearch,
                    onValueChange = { pixelAppSearch = it },
                    placeholder = { Text("Search apps", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().bringIntoViewRequester(appSearchRequester)
                )
                val matchingApps = remember(apps, pixelAppSearch) {
                    apps.filter {
                        it.label.contains(pixelAppSearch, ignoreCase = true) ||
                            it.pkg.contains(pixelAppSearch, ignoreCase = true)
                    }
                }
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    items(matchingApps, key = { it.pkg }) { app ->
                        val refresh = assignmentRefresh
                        val pixelOn = remember(app.pkg, refresh) { settings.isAppPixelArtEnabled(app.pkg) }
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
        var appEnabled by remember(app.pkg, assignmentRefresh) {
            mutableStateOf(settings.isAppPixelArtEnabled(app.pkg))
        }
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
            containerColor = Color(0xFF292929),
            title = { Text(app.label) },
            text = {
                Column(
                    Modifier.widthIn(min = 300.dp, max = 480.dp).fillMaxWidth().heightIn(max = 600.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SwitchRow("Show Pixel Art for this app", appEnabled) {
                        appEnabled = it
                        settings.setAppPixelArtEnabled(app.pkg, it)
                    }
                    PixelArtDesignDropdown("Design for this app", designs, appDesignId) {
                        appDesignId = it
                        settings.setAppPixelArtDesign(app.pkg, it)
                    }
                    Text("Contact-specific Pixel Art", style = MaterialTheme.typography.titleSmall)
                    Text("A contact design overrides the app's selected design.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    contactNames.forEach { contact ->
                        var contactEnabled by remember(app.pkg, contact, assignmentRefresh) {
                            mutableStateOf(settings.isContactPixelArtEnabled(app.pkg, contact))
                        }
                        var contactDesignId by remember(app.pkg, contact, assignmentRefresh) {
                            mutableStateOf(settings.contactPixelArtDesign(app.pkg, contact))
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SwitchRow("Show Pixel Art for $contact", contactEnabled) {
                                contactEnabled = it
                                settings.setContactPixelArtEnabled(app.pkg, contact, it)
                            }
                            PixelArtDesignDropdown(contact, designs, contactDesignId) {
                                contactDesignId = it
                                settings.setContactPixelArtDesign(app.pkg, contact, it)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = contactName,
                        onValueChange = { contactName = it },
                        placeholder = { Text("Contact or sender name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    PixelArtDesignDropdown("Design for new contact", designs, newContactDesignId) {
                        newContactDesignId = it
                    }
                    Button(
                        onClick = {
                            if (contactName.isNotBlank()) {
                                settings.setContactPixelArtDesign(app.pkg, contactName, newContactDesignId)
                                settings.setContactPixelArtEnabled(app.pkg, contactName, true)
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

    deleteDesign?.let { id ->
        val design = designs.firstOrNull { it.id == id }
        AlertDialog(
            onDismissRequest = { deleteDesign = null },
            title = { Text("Delete design?") },
            text = { Text("Delete \"${design?.name ?: "this design"}\" from the gallery? This cannot be undone.") },
            confirmButton = { TextButton(onClick = {
                settings.deletePixelArtDesign(id)
                designs = settings.pixelArtDesigns()
                if (editingId == id) { editingId = null; locked = false; designName = "" }
                deleteDesign = null
                assignmentRefresh++
            }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleteDesign = null }) { Text("Cancel") } }
        )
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
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("💜 Support NotchGlow", style = MaterialTheme.typography.titleLarge)
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
                Text("NotchGlow is free and built in spare time. If it is useful to you and you would like to support further development, you can use one of the options below.",
                    style = MaterialTheme.typography.bodyMedium)
                Text("USDT · TRC-20", style = MaterialTheme.typography.titleSmall)
                Text("TRON network", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("TA1Sy5jxd1EM6tMiuAV186ginYpVCdE6TP", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { copyAddress("USDT TRC-20", "TA1Sy5jxd1EM6tMiuAV186ginYpVCdE6TP") }) { Text("Copy") }
                }
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
                Text("BNB · BEP-20", style = MaterialTheme.typography.titleSmall)
                Text("BNB Smart Chain", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("0x8417CBbeafDB90Cd92105DEA44eEEb2434901b39", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { copyAddress("BNB BEP-20", "0x8417CBbeafDB90Cd92105DEA44eEEb2434901b39") }) { Text("Copy") }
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
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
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
                        .background(Brush.verticalGradient(listOf(Color(0xFF2A2E30), Color(0xFF1D2123)))),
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

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    status: String,
    actionLabel: String,
    warn: Boolean = false,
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
        Box(
            Modifier.size(30.dp).clip(CircleShape)
                .background(if (warn) Color.Red.copy(alpha = if (warnPulse) 0.95f else 0.25f) else MaterialTheme.colorScheme.surfaceVariant)
                .border(if (warn) 1.5.dp else 0.dp, if (warn) Color.Red else Color.Transparent, CircleShape)
                .clickable { showInfo = true },
            contentAlignment = Alignment.Center
        ) {
            Text("i", color = if (warn) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.titleSmall)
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

@Composable
private fun SectionHeading(title: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.75f), thickness = 1.dp)
    }
}

@Composable
private fun InfoButton(onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.9f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text("i", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange, modifier = Modifier.scale(0.84f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPalette(selected: Int, onPick: (Int) -> Unit) {
    var showPicker by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        palette.forEach { color ->
            Box(Modifier.size(if (color == selected) 40.dp else 32.dp)
                .clip(CircleShape).background(Color(color)).clickable { onPick(color) })
        }
        Box(Modifier.size(36.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer).clickable { showPicker = true },
            contentAlignment = Alignment.Center) { Text("+", style = MaterialTheme.typography.titleLarge) }
    }
    if (showPicker) CustomColorDialog(selected, onDismiss = { showPicker = false }) {
        onPick(it)
        showPicker = false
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
