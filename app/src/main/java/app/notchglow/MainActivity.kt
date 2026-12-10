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
        val settings = RingSettings(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = androidx.compose.ui.graphics.Color(0xFFFF8A00),
                onPrimary = androidx.compose.ui.graphics.Color(0xFF101010),
                secondary = androidx.compose.ui.graphics.Color(0xFFFFA726),
                onSecondary = androidx.compose.ui.graphics.Color(0xFF101010),
                background = androidx.compose.ui.graphics.Color(0xFF000000),
                onBackground = androidx.compose.ui.graphics.Color(0xFFF2F2F2),
                surface = androidx.compose.ui.graphics.Color(0xFF101010),
                onSurface = androidx.compose.ui.graphics.Color(0xFFF2F2F2),
                surfaceVariant = androidx.compose.ui.graphics.Color(0xFF242424),
                onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFBDBDBD),
                outline = androidx.compose.ui.graphics.Color(0xFF505050)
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
