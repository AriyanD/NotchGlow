package app.notchglow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Surface
import app.notchglow.data.RingSettings
import app.notchglow.ui.MainScreen
import app.notchglow.util.ServiceHealth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Lay the window out under the camera cutout so the in-app ring preview (shown before the
        // Accessibility permission is granted) sits exactly where the live overlay ring appears.
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        val settings = RingSettings(this)
        setContent {
            // Accent family: deep wine #300F20 for filled controls and a readable tone of the
            // same hue (#B37C9C) for text, sliders and switches, so nothing sits unreadable on
            // the near-black surfaces.
            MaterialTheme(colorScheme = darkColorScheme(
                primary = androidx.compose.ui.graphics.Color(0xFFB37C9C),
                onPrimary = androidx.compose.ui.graphics.Color(0xFF2A0D1B),
                primaryContainer = androidx.compose.ui.graphics.Color(0xFF300F20),
                onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFF2E4EA),
                secondary = androidx.compose.ui.graphics.Color(0xFFB37C9C),
                onSecondary = androidx.compose.ui.graphics.Color(0xFF2A0D1B),
                secondaryContainer = androidx.compose.ui.graphics.Color(0xFF300F20),
                onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFFF2E4EA),
                tertiary = androidx.compose.ui.graphics.Color(0xFFB37C9C),
                onTertiary = androidx.compose.ui.graphics.Color(0xFF2A0D1B),
                background = androidx.compose.ui.graphics.Color(0xFF000000),
                onBackground = androidx.compose.ui.graphics.Color(0xFFF2F2F2),
                surface = androidx.compose.ui.graphics.Color(0xFF0B0B0B),
                onSurface = androidx.compose.ui.graphics.Color(0xFFF2F2F2),
                surfaceVariant = androidx.compose.ui.graphics.Color(0xFF241C21),
                onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFC9BFC3),
                outline = androidx.compose.ui.graphics.Color(0xFF3E2F37)
            )) {
                Surface(color = androidx.compose.ui.graphics.Color(0xFF000000)) { MainScreen(settings) }
            }
        }
    }
    override fun onResume() {
        super.onResume()
        ServiceHealth.check(this)
    }
}

