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
import androidx.compose.material3.OutlinedButton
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

    var rulesVersion by remember { mutableIntStateOf(0) } // bump to refresh per-app rows
    var dialogApp by remember { mutableStateOf<AppInfo?>(null) }

    val apps by produceState(emptyList<AppInfo>()) {
        value = withContext(Dispatchers.Default) { loadApps(ctx) }
    }

    fun testRing(delayMs: Long) {
        Handler(Looper.getMainLooper()).postDelayed({
            val svc = RingAccessibilityService.instance
            if (svc == null) {
                Toast.makeText(ctx, "Enable the accessibility service first", Toast.LENGTH_SHORT).show()
            } else svc.showRing(defaultColor)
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
            }

            // ---- Permissions ----
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Setup", style = MaterialTheme.typography.titleMedium)
                        PermissionRow("Notification access", notifOk) {
                            Permissions.openNotificationListenerSettings(ctx)
                        }
                        PermissionRow("Accessibility service (overlay only)", a11yOk) {
                            Permissions.openAccessibilitySettings(ctx)
                        }
                        Text("Xiaomi / HyperOS", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ Permissions.openXiaomiAutostart(ctx) }) { Text("Autostart") }
                            OutlinedButton({ Permissions.openBatterySettings(ctx) }) { Text("Battery") }
                            OutlinedButton({ Permissions.openXiaomiAppPermissions(ctx) }) { Text("Permissions") }
                        }
                    }
                }
            }

            // ---- General settings ----
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SwitchRow("Enabled", enabled) { enabled = it; settings.enabled = it }
                        SwitchRow("Wake screen (black bg, ring only)", wake) { wake = it; settings.wakeScreen = it }
                        SwitchRow("Use app's accent color by default", useNotifColor) {
                            useNotifColor = it; settings.useNotificationColor = it
                        }

                        Text("Style", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RingStyle.entries.forEach { s ->
                                FilterChip(
                                    selected = style == s,
                                    onClick = { style = s; settings.style = s },
                                    label = { Text(s.name.lowercase().replaceFirstChar { it.uppercase() }) }
                                )
                            }
                        }

                        Text("Duration: ${"%.1f".format(durationSec)} s")
                        Slider(durationSec, { durationSec = it; settings.durationMs = (it * 1000).roundToInt() },
                            valueRange = 1f..10f)
                        Text("Thickness: ${"%.1f".format(thickness)} dp")
                        Slider(thickness, { thickness = it; settings.thicknessDp = it }, valueRange = 1f..10f)
                        Text("Gap from cutout: ${"%.1f".format(gap)} dp")
                        Slider(gap, { gap = it; settings.gapDp = it }, valueRange = 0f..10f)

                        Text("Default color", style = MaterialTheme.typography.labelLarge)
                        ColorPalette(selected = defaultColor) { defaultColor = it; settings.defaultColor = it }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button({ testRing(0) }) { Text("Test now") }
                            OutlinedButton({ testRing(5000) }) { Text("Test in 5 s (lock screen)") }
                        }
                    }
                }
            }

            item {
                Text("Apps", style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp))
            }

            items(apps, key = { it.pkg }) { app ->
                val refresh = rulesVersion // read so this row recomposes after edits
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
                    SwitchRow("Show ring for this app", appOn) {
                        appOn = it; settings.setAppEnabled(app.pkg, it)
                    }
                    ColorPalette(selected = color ?: 0) {
                        color = it; settings.setAppColor(app.pkg, it)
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

@Composable
private fun PermissionRow(label: String, ok: Boolean, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        if (ok) Text("✓ OK") else Button(onFix) { Text("Enable") }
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
        palette.forEach { c ->
            Box(
                Modifier
                    .size(if (c == selected) 40.dp else 32.dp)
                    .clip(CircleShape)
                    .background(Color(c))
                    .clickable { onPick(c) }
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
