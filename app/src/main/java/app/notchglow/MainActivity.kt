package app.notchglow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.material3.MaterialTheme
import app.notchglow.ui.StudioColors
import androidx.compose.material3.Surface
import app.notchglow.data.RingSettings
import app.notchglow.service.RingAccessibilityService
import app.notchglow.ui.MainScreen
import app.notchglow.util.ServiceHealth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        // Lay the window out under the camera cutout so the in-app ring preview (shown before the
        // Accessibility permission is granted) sits exactly where the live overlay ring appears.
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        val settings = RingSettings(this)
        setContent {
            MaterialTheme(colorScheme = StudioColors) {
                Surface(color = MaterialTheme.colorScheme.background) { MainScreen(settings) }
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

