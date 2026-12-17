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
import app.notchglow.service.RingAccessibilityService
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
            // Accent family: steel blue #2B5D7A for filled controls and text accents on
            // neutral gray surfaces (#212222 cards) so the UI stays readable and cohesive.
            MaterialTheme(colorScheme = darkColorScheme(
                primary = androidx.compose.ui.graphics.Color(0xFF2B5D7A),
                onPrimary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
                primaryContainer = androidx.compose.ui.graphics.Color(0xFF1D4157),
                onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFE6F2F9),
                secondary = androidx.compose.ui.graphics.Color(0xFF2B5D7A),
                onSecondary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
                secondaryContainer = androidx.compose.ui.graphics.Color(0xFF1D4157),
                onSecondaryContainer = androidx.compose.ui.graphics.Color(0xFFE6F2F9),
                tertiary = androidx.compose.ui.graphics.Color(0xFF2B5D7A),
                onTertiary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
                background = androidx.compose.ui.graphics.Color(0xFF000000),
                onBackground = androidx.compose.ui.graphics.Color(0xFFF2F2F2),
                surface = androidx.compose.ui.graphics.Color(0xFF0B0B0B),
                onSurface = androidx.compose.ui.graphics.Color(0xFFF2F2F2),
                surfaceVariant = androidx.compose.ui.graphics.Color(0xFF2A2A2A),
                onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFC6C6C6),
                outline = androidx.compose.ui.graphics.Color(0xFF3D3D3D)
            )) {
                Surface(color = androidx.compose.ui.graphics.Color(0xFF000000)) { MainScreen(settings) }
            }
        }
    }
    override fun onResume() {
        super.onResume()
        // If the process was killed while a ring had borrowed the system brightness, heal it here
        // as soon as the user opens the app, even if the overlay service is not connected yet.
        if (RingAccessibilityService.instance == null) {
            RingAccessibilityService.restoreBorrowedBrightness(this)
        }
        ServiceHealth.check(this)
    }
}

