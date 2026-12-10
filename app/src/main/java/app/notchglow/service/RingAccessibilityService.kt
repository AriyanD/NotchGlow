package app.notchglow.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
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
    private var keepBlackUntilScreenOff = false
    private var screenOffReceiverRegistered = false

    private val hideRunnable = Runnable { finishRingAnimation() }
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> handler.post { hideRing() }
                Intent.ACTION_USER_PRESENT -> handler.post {
                    if (keepBlackUntilScreenOff) hideRing()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        instance = this
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenOffReceiver, filter)
        }
        screenOffReceiverRegistered = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!keepBlackUntilScreenOff || event == null) return

        // Let Android's biometric UI appear above the black OLED layer. This
        // keeps the fingerprint affordance visible and lets the user unlock early.
        val sourcePackage = event.packageName?.toString().orEmpty()
        val sourceClass = event.className?.toString()?.lowercase().orEmpty()
        val biometricUi = sourcePackage == "com.android.systemui" &&
            (sourceClass.contains("fingerprint") || sourceClass.contains("biometric"))
        val unlocked = !(getSystemService(KEYGUARD_SERVICE) as android.app.KeyguardManager).isKeyguardLocked

        if (biometricUi || unlocked) {
            handler.post { hideRing() }
        }
    }
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (screenOffReceiverRegistered) {
            runCatching { unregisterReceiver(screenOffReceiver) }
            screenOffReceiverRegistered = false
        }
        hideRing()
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun showRing(color: Int, sourcePackage: String? = null) {
        showOverlay(color, sourcePackage, preview = false)
    }

    private var previewActive = false
    private var previewRequested = false
    private var previewColor = Color.CYAN

    fun showPreviewRing(color: Int) {
        previewRequested = true
        previewColor = color
        showOverlay(color, packageName, preview = true)
    }

    fun hidePreviewRing() {
        handler.post {
            previewRequested = false
            if (previewActive) hideRing()
        }
    }

    private fun showOverlay(color: Int, sourcePackage: String?, preview: Boolean) {
        handler.post {
            if (!::wm.isInitialized) return@post
            val settings = RingSettings(this)
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            val screenWasOff = !powerManager.isInteractive

            // A settings preview is only shown while the app is visible. A real
            // notification always wakes the display, with a black OLED background.
            if (preview && screenWasOff) return@post
            if (!preview && screenWasOff) keepBlackUntilScreenOff = true
            removeOverlay(clearBlackSession = false)
            previewActive = preview
            if (!preview && screenWasOff) acquireWake(settings.durationMs.toLong() + 1500L)

            val dm = resources.displayMetrics
            val icon = if (settings.showAppIcon && !sourcePackage.isNullOrBlank()) {
                runCatching { packageManager.getApplicationIcon(sourcePackage).toBitmap(96, 96) }.getOrNull()
            } else null
            val view = RingView(this).apply {
                setBackgroundColor(if (keepBlackUntilScreenOff && !preview) Color.BLACK else Color.TRANSPARENT)
                ringColor = color or (0xFF shl 24)
                ringStyle = settings.style
                thicknessPx = settings.thicknessDp * dm.density
                gapPx = settings.gapDp * dm.density
                segmentCount = settings.segmentCount
                segmentColors = if (settings.segmentCount > 1) {
                    (0 until settings.segmentCount).map { settings.segmentColor(it) }
                } else emptyList()
                blendSegments = settings.blendSegments
                // A single ring must use the resolved notification/default color.
                // Per-ring colors only apply when there are actually multiple rings.
                nestedColors = if (settings.nestedRingCount > 1) {
                    (0 until settings.nestedRingCount).map { settings.nestedColor(it) }
                } else emptyList()
                showIcon = settings.showAppIcon
                appIcon = icon
                positionOffsetXPx = settings.offsetXDp * dm.density
                positionOffsetYPx = settings.offsetYDp * dm.density
                if (settings.manualCutout) {
                    manualCenterX = dm.widthPixels * settings.manualXFraction
                    manualCenterY = settings.manualYDp * dm.density
                    manualRadiusPx = settings.manualRadiusDp * dm.density
                }
            }

            val layoutParams = WindowManager.LayoutParams(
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
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }

            try {
                wm.addView(view, layoutParams)
                ringView = view
                if (preview) {
                    view.setPreview()
                } else {
                    view.start(settings.durationMs.toLong())
                    handler.postDelayed(hideRunnable, settings.durationMs.toLong())
                }
            } catch (_: Exception) {
                removeOverlay(clearBlackSession = true)
            }
        }
    }

    private fun finishRingAnimation() {
        // Draw an explicit zero-alpha frame so no colored shadow/halo is left
        // behind when the ring animation ends.
        ringView?.finishAnimation()
        if (keepBlackUntilScreenOff) {
            // Leave only the black surface on OLED; ring and halo disappear together.
            releaseWake()
        } else if (previewRequested) {
            showPreviewRing(previewColor)
        } else {
            hideRing()
        }
    }

    private fun hideRing() {
        handler.removeCallbacks(hideRunnable)
        previewActive = false
        removeOverlay(clearBlackSession = true)
    }

    private fun removeOverlay(clearBlackSession: Boolean) {
        ringView?.let {
            it.stop()
            runCatching { wm.removeView(it) }
        }
        ringView = null
        releaseWake()
        if (clearBlackSession) keepBlackUntilScreenOff = false
    }

    @Suppress("DEPRECATION")
    private fun acquireWake(timeoutMs: Long) {
        releaseWake()
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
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
