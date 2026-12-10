package app.notchglow.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.core.graphics.drawable.toBitmap
import app.notchglow.data.RingSettings
import app.notchglow.ring.RingView

class RingAccessibilityService : AccessibilityService() {
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var ringView: RingView? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val hideRunnable = Runnable { hideRing() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        instance = this
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        hideRing()
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun showRing(color: Int, sourcePackage: String? = null) {
        handler.post {
            if (!::wm.isInitialized) return@post
            val s = RingSettings(this)
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            val screenWasOff = !pm.isInteractive
            if (screenWasOff && !s.wakeScreen) return@post
            hideRing()
            if (screenWasOff) acquireWake(s.durationMs + 500L)

            val dm = resources.displayMetrics
            val icon = if (s.showAppIcon && !sourcePackage.isNullOrBlank()) {
                runCatching { packageManager.getApplicationIcon(sourcePackage).toBitmap(96, 96) }.getOrNull()
            } else null
            val view = RingView(this).apply {
                ringColor = color or (0xFF shl 24)
                ringStyle = s.style
                thicknessPx = s.thicknessDp * dm.density
                gapPx = s.gapDp * dm.density
                segmentCount = s.segmentCount
                segmentColors = if (s.segmentCount > 1) (0 until s.segmentCount).map { s.segmentColor(it) } else emptyList()
                nestedColors = (0 until s.nestedRingCount).map { s.nestedColor(it) }
                showIcon = s.showAppIcon
                appIcon = icon
                positionOffsetXPx = s.offsetXDp * dm.density
                positionOffsetYPx = s.offsetYDp * dm.density
                if (s.manualCutout) {
                    manualCenterX = dm.widthPixels * s.manualXFraction
                    manualCenterY = s.manualYDp * dm.density
                    manualRadiusPx = s.manualRadiusDp * dm.density
                }
                if (screenWasOff) setBackgroundColor(Color.BLACK)
            }

            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            try {
                wm.addView(view, lp)
                ringView = view
                view.start(s.durationMs.toLong())
                handler.postDelayed(hideRunnable, s.durationMs.toLong())
            } catch (e: Exception) {
                releaseWake()
            }
        }
    }

    private fun hideRing() {
        handler.removeCallbacks(hideRunnable)
        ringView?.let { it.stop(); runCatching { wm.removeView(it) } }
        ringView = null
        releaseWake()
    }

    @Suppress("DEPRECATION")
    private fun acquireWake(timeoutMs: Long) {
        releaseWake()
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "NotchGlow:wake"
        ).also { it.acquire(timeoutMs) }
    }
    private fun releaseWake() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    companion object {
        @Volatile var instance: RingAccessibilityService? = null
    }
}
