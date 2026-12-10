package app.notchglow.ui

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.notchglow.data.RingSettings
import app.notchglow.ring.RingStyle
import app.notchglow.service.RingAccessibilityService
import app.notchglow.util.Permissions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private data class AppInfo(val pkg: String, val label: String)
private val palette = listOf(
    "#FF1744", "#FF9100", "#FFEA00", "#00E676", "#00E5FF", "#2979FF",
    "#651FFF", "#D500F9", "#F50057", "#FFFFFF", "#25D366", "#0088CC"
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
    var notifOk by remember { mutableStateOf(false) }
    var a11yOk by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        notifOk = Permissions.isNotificationListenerEnabled(ctx)
        a11yOk = Permissions.isAccessibilityEnabled(ctx)
        onPauseOrDispose { }
    }

    var enabled by remember { mutableStateOf(settings.enabled) }
    var durationSec by remember { mutableStateOf(settings.durationMs / 1000f) }
    var thickness by remember { mutableStateOf(settings.thicknessDp) }
    var gap by remember { mutableStateOf(settings.gapDp) }
    var style by remember { mutableStateOf(settings.style) }
    var wake by remember { mutableStateOf(settings.wakeScreen) }
    var useNotifColor by remember { mutableStateOf(settings.useNotificationColor) }
    var defaultColor by remember { mutableIntStateOf(settings.defaultColor) }
    var showIcon by remember { mutableStateOf(settings.showAppIcon) }
    var segmentCount by remember { mutableIntStateOf(settings.segmentCount) }
    var nestedCount by remember { mutableIntStateOf(settings.nestedRingCount) }
    var offsetX by remember { mutableStateOf(settings.offsetXDp) }
    var offsetY by remember { mutableStateOf(settings.offsetYDp) }
    var manual by remember { mutableStateOf(settings.manualCutout) }
    var manualX by remember { mutableStateOf(settings.manualXFraction) }
    var manualY by remember { mutableStateOf(settings.manualYDp) }
    var manualRadius by remember { mutableStateOf(settings.manualRadiusDp) }
    var colorRefresh by remember { mutableIntStateOf(0) }
    var rulesVersion by remember { mutableIntStateOf(0) }
    var dialogApp by remember { mutableStateOf<AppInfo?>(null) }

    val apps by produceState(emptyList<AppInfo>()) {
        value = withContext(Dispatchers.Default) { loadApps(ctx) }
    }

    fun testRing(delayMs: Long) {
        Handler(Looper.getMainLooper()).postDelayed({
            val svc = RingAccessibilityService.instance
            if (svc == null) Toast.makeText(ctx, "Enable the accessibility service first", Toast.LENGTH_SHORT).show()
            else svc.showRing(defaultColor)
        }, delayMs)
    }

    Scaffold { padding ->
        LazyColumn(
            contentPadding = padding,
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("NotchGlow", style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(top = 16.dp))
                Text("Customize the light around your camera cutout.", style = MaterialTheme.typography.bodyMedium)
            }

            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Permissions and setup", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Start with the first two permissions. The Xiaomi options are recommended so the service can keep working in the background.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        PermissionRow(
                            "Notification access",
                            "Required. Lets NotchGlow receive notification data. The app code uses the source app, notification color and status flags; it does not inspect message text. Android's notification-access permission itself can expose notification contents to the service. On the next screen, tap NotchGlow, switch on Allow notification access, then confirm Allow.",
                            if (notifOk) "Enabled" else "Required",
                            "Open settings"
                        ) { Permissions.openNotificationListenerSettings(ctx) }
                        PermissionRow(
                            "Accessibility service",
                            "Required only to draw the ring above other apps. NotchGlow does not inspect screen text, taps, or window content. In Settings, open Downloaded apps / Installed apps → NotchGlow → turn on Use service → confirm Allow.",
                            if (a11yOk) "Enabled" else "Required",
                            "Open settings"
                        ) { Permissions.openAccessibilitySettings(ctx) }
                        PermissionRow(
                            "Xiaomi autostart",
                            "Recommended on MIUI / HyperOS. Allows the notification listener to restart after the phone reboots. Path: Security app → Manage apps → NotchGlow → Autostart.",
                            "Recommended",
                            "Open settings"
                        ) { Permissions.openXiaomiAutostart(ctx) }
                        PermissionRow(
                            "Battery restrictions",
                            "Recommended. Helps prevent HyperOS from stopping the background service. After opening battery settings, select NotchGlow and choose No restrictions (or Don't optimize). On some HyperOS versions: Settings → Apps → Manage apps → NotchGlow → Battery saver.",
                            "Recommended",
                            "Open settings"
                        ) { Permissions.openBatterySettings(ctx) }
                        PermissionRow(
                            "App permissions",
                            "Optional device-specific settings. Use this if HyperOS shows an additional permission prompt or blocks background activity.",
                            "Optional",
                            "Open settings"
                        ) { Permissions.openXiaomiAppPermissions(ctx) }
                    }
                }
            }

            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("General", style = MaterialTheme.typography.titleMedium)
                        SwitchRow("Enable notification rings", enabled) { enabled = it; settings.enabled = it }
                        SwitchRow("Show source app icon below the ring", showIcon) { showIcon = it; settings.showAppIcon = it }
                        SwitchRow("Wake the display for notifications", wake) { wake = it; settings.wakeScreen = it }
                        Text("When off, notifications will not turn on the display. Android does not allow an ordinary app to draw over a fully powered-off screen; showing the ring then requires waking the display and will reveal the lock screen.", style = MaterialTheme.typography.bodySmall)
                        SwitchRow("Use notification app's accent color", useNotifColor) {
                            useNotifColor = it; settings.useNotificationColor = it
                        }
                        Text("Display duration: ${"%.1f".format(durationSec)} s")
                        Slider(durationSec, { durationSec = it; settings.durationMs = (it * 1000).roundToInt() }, valueRange = 1f..10f)
                        Text("Ring thickness: ${"%.1f".format(thickness)} dp")
                        Slider(thickness, { thickness = it; settings.thicknessDp = it }, valueRange = 1f..10f)
                        Text("Distance from camera: ${"%.1f".format(gap)} dp")
                        Slider(gap, { gap = it; settings.gapDp = it }, valueRange = 0f..14f)
                    }
                }
            }

            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Position and calibration", style = MaterialTheme.typography.titleMedium)
                        Text("Fine-tune the automatically detected camera position. Positive X moves right; positive Y moves down.", style = MaterialTheme.typography.bodySmall)
                        Text("Horizontal offset: ${offsetX.roundToInt()} dp")
                        Slider(offsetX, { offsetX = it; settings.offsetXDp = it }, valueRange = -80f..80f)
                        Text("Vertical offset: ${offsetY.roundToInt()} dp")
                        Slider(offsetY, { offsetY = it; settings.offsetYDp = it }, valueRange = -80f..120f)
                        SwitchRow("Set camera position manually", manual) { manual = it; settings.manualCutout = it }
                        if (manual) {
                            Text("Manual horizontal position: ${(manualX * 100).roundToInt()}%")
                            Slider(manualX, { manualX = it; settings.manualXFraction = it }, valueRange = 0.1f..0.9f)
                            Text("Manual vertical position: ${manualY.roundToInt()} dp")
                            Slider(manualY, { manualY = it; settings.manualYDp = it }, valueRange = 0f..120f)
                            Text("Camera cutout radius: ${manualRadius.roundToInt()} dp")
                            Slider(manualRadius, { manualRadius = it; settings.manualRadiusDp = it }, valueRange = 5f..32f)
                        }
                    }
                }
            }

            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Light appearance", style = MaterialTheme.typography.titleMedium)
                        Text("Glass adds a bright reflective highlight; Neon uses a stronger halo.", style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            RingStyle.entries.forEach { option ->
                                FilterChip(
                                    selected = style == option,
                                    onClick = { style = option; settings.style = option },
                                    label = { Text(option.name.lowercase().replaceFirstChar { it.uppercase() }) }
                                )
                            }
                        }
                        Text("Default ring color")
                        ColorPalette(defaultColor) { defaultColor = it; settings.defaultColor = it }
                    }
                }
            }

            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Multi-color ring", style = MaterialTheme.typography.titleMedium)
                        Text("Divide each ring into colored sections. Choose 1 for a normal single-color ring.", style = MaterialTheme.typography.bodySmall)
                        Text("Number of sections: $segmentCount")
                        Slider(segmentCount.toFloat(), {
                            segmentCount = it.roundToInt().coerceIn(1, 8)
                            settings.segmentCount = segmentCount
                        }, valueRange = 1f..8f, steps = 6)
                        if (segmentCount > 1) {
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
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Nested rings", style = MaterialTheme.typography.titleMedium)
                        Text("Draw multiple concentric rings. Each ring can have its own color.", style = MaterialTheme.typography.bodySmall)
                        Text("Number of rings: $nestedCount")
                        Slider(nestedCount.toFloat(), {
                            nestedCount = it.roundToInt().coerceIn(1, 4)
                            settings.nestedRingCount = nestedCount
                        }, valueRange = 1f..4f, steps = 2)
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

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ testRing(0) }) { Text("Test now") }
                    Button({ testRing(5000) }) { Text("Test in 5 s") }
                }
            }
            item { Text("Apps", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(apps, key = { it.pkg }) { app ->
                val refresh = rulesVersion
                val color = remember(app.pkg, refresh) { settings.appColor(app.pkg) }
                val appOn = remember(app.pkg, refresh) { settings.isAppEnabled(app.pkg) }
                AppRow(app, color, appOn) { dialogApp = app }
            }
        }
    }

    dialogApp?.let { app ->
        var appOn by remember(app.pkg) { mutableStateOf(settings.isAppEnabled(app.pkg)) }
        var color by remember(app.pkg) { mutableStateOf(settings.appColor(app.pkg)) }
        AlertDialog(
            onDismissRequest = { dialogApp = null; rulesVersion++ },
            title = { Text(app.label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SwitchRow("Show ring for this app", appOn) { appOn = it; settings.setAppEnabled(app.pkg, it) }
                    ColorPalette(color ?: 0) { color = it; settings.setAppColor(app.pkg, it) }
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

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    status: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(description, style = MaterialTheme.typography.bodySmall)
            Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Button(onAction) { Text(actionLabel) }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPalette(selected: Int, onPick: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        palette.forEach { color ->
            Box(
                Modifier.size(if (color == selected) 40.dp else 32.dp)
                    .clip(CircleShape).background(Color(color)).clickable { onPick(color) }
            )
        }
    }
}

@Composable
private fun AppRow(app: AppInfo, color: Int?, enabled: Boolean, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val icon = remember(app.pkg) {
        runCatching { ctx.packageManager.getApplicationIcon(app.pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Image(icon, null, Modifier.size(40.dp)) else Spacer(Modifier.size(40.dp))
        Spacer(Modifier.width(12.dp))
        Text(app.label, Modifier.weight(1f))
        when {
            !enabled -> Text("off", style = MaterialTheme.typography.labelMedium)
            color != null -> Box(Modifier.size(24.dp).clip(CircleShape).background(Color(color)))
            else -> Text("default", style = MaterialTheme.typography.labelMedium)
        }
    }
}
