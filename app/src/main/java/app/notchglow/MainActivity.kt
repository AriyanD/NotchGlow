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
            MaterialTheme(colorScheme = darkColorScheme(
                primary = androidx.compose.ui.graphics.Color(0xFF6F9B84),
                onPrimary = androidx.compose.ui.graphics.Color(0xFF08110C),
                secondary = androidx.compose.ui.graphics.Color(0xFF425951),
                onSecondary = androidx.compose.ui.graphics.Color(0xFFF2F5F3),
                background = androidx.compose.ui.graphics.Color(0xFF121516),
                onBackground = androidx.compose.ui.graphics.Color(0xFFF2F2F2),
                surface = androidx.compose.ui.graphics.Color(0xFF1A1E20),
                onSurface = androidx.compose.ui.graphics.Color(0xFFF2F2F2),
                surfaceVariant = androidx.compose.ui.graphics.Color(0xFF292F2D),
                onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFC0C9C4),
                outline = androidx.compose.ui.graphics.Color(0xFF46524C)
            )) {
                Surface(color = androidx.compose.ui.graphics.Color(0xFF121516)) { MainScreen(settings) }
            }
        }
    }
    override fun onResume() {
        super.onResume()
        ServiceHealth.check(this)
    }
}
