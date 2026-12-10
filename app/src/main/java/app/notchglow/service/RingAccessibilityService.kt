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
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.core.graphics.drawable.toBitmap
import app.notchglow.data.RingSettings
import app.notchglow.ring.RingView

/** A notification ring queued briefly while Android reconnects the overlay service. */
data class RingRequest(
    val color: Int,
    val sourcePackage: String?,
    val keepUntilUnlock: Boolean,
    val blinkCycleMs: Long,
    val notificationColors: List<Int> = emptyList(),
    val arrivedWhileScreenOff: Boolean = false,
    val createdAt: Long = SystemClock.elapsedRealtime()
)

class RingAccessibilityService : AccessibilityService() {
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var ringView: RingView? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var keepBlackUntilScreenOff = false
    private var persistentUntilUnlock = false
    private var screenOffReceiverRegistered = false
    // The first SCREEN_ON after a notification wake belongs to our own wake lock,
    // not to the user. Consume it so the persistent overlay remains visible.
    @Volatile private var ignoreNextScreenOn = false
    @Volatile private var blackNotificationSessionActive = false
    @Volatile private var userWakePending = false

    /** True only while our own black notification canvas, rather than a normal keyguard, is visible. */
    fun hasBlackNotificationSession(): Boolean = blackNotificationSessionActive && !userWakePending

    private val hideRunnable = Runnable { finishRingAnimation() }
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> handler.post {
                    // A persistent notification remains queued across screen-off;
                    // the next user-driven screen-on will reveal the real keyguard.
                    userWakePending = false
                    if (!persistentUntilUnlock) hideRing()
                }
                Intent.ACTION_SCREEN_ON -> {
                    if (ignoreNextScreenOn) {
                        ignoreNextScreenOn = false
                    } else if (persistentUntilUnlock) {
                        // Set this before posting cleanup so a notification arriving in
                        // the same moment cannot mistake the user's wake for our own.
                        userWakePending = true
                        handler.post { hideRing() }
                    }
                }
                Intent.ACTION_USER_PRESENT -> handler.post {
                    if (persistentUntilUnlock || keepBlackUntilScreenOff) hideRing()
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
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenOffReceiver, filter)
        }
        screenOffReceiverRegistered = true
        takePending()?.let { showRing(it.color, it.sourcePackage, it.keepUntilUnlock, it.blinkCycleMs, it.notificationColors, it.arrivedWhileScreenOff) }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            handleEvent(event)
        } catch (t: Throwable) {
            Log.e(TAG, "onAccessibilityEvent failed", t)
        }
    }

    private fun handleEvent(event: AccessibilityEvent?) {
        if ((!persistentUntilUnlock && !keepBlackUntilScreenOff) || event == null) return

        // Keep biometric UI usable on devices that need a black OLED backing layer.
        val sourcePackage = event.packageName?.toString().orEmpty()
        val sourceClass = event.className?.toString()?.lowercase().orEmpty()
        val biometricUi = keepBlackUntilScreenOff && sourcePackage == "com.android.systemui" &&
            (sourceClass.contains("fingerprint") || sourceClass.contains("biometric"))
        val unlocked = !(getSystemService(KEYGUARD_SERVICE) as android.app.KeyguardManager).isKeyguardLocked

        if (biometricUi || (persistentUntilUnlock && unlocked)) {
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

    fun showRing(
        color: Int,
        sourcePackage: String? = null,
        keepUntilUnlock: Boolean = false,
        blinkCycleMs: Long = 0L,
        notificationColors: List<Int> = emptyList(),
        arrivedWhileScreenOff: Boolean = false
    ) {
        showOverlay(
            color = color,
            sourcePackage = sourcePackage,
            preview = false,
            keepUntilUnlock = keepUntilUnlock,
            blinkCycleMs = blinkCycleMs,
            notificationColors = notificationColors,
            arrivedWhileScreenOff = arrivedWhileScreenOff
        )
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

    /** Update app-colored arcs when one of the active notifications is dismissed. */
    fun updateNotificationColors(colors: List<Int>) {
        handler.post {
            val view = ringView ?: return@post
            if (!blackNotificationSessionActive || userWakePending) return@post
            when (colors.size) {
                1 -> {
                    val settings = RingSettings(this)
                    view.ringColor = colors.first() or (0xFF shl 24)
                    view.segmentCount = 1
                    view.segmentColors = emptyList()
                    view.blendSegments = false
                    view.nestedColors = if (settings.nestedRingCount > 1) {
                        (0 until settings.nestedRingCount).map { settings.nestedColor(it) }
                    } else emptyList()
                }
                in 2..5 -> {
                    view.segmentCount = colors.size
                    view.segmentColors = colors.take(5)
                    view.blendSegments = false
                }
                else -> return@post
            }
            view.invalidate()
        }
    }

    private fun showOverlay(
        color: Int,
        sourcePackage: String?,
        preview: Boolean,
        keepUntilUnlock: Boolean = false,
        blinkCycleMs: Long = 0L,
        notificationColors: List<Int> = emptyList(),
        arrivedWhileScreenOff: Boolean = false
    ) {
        postGuarded {
            if (!::wm.isInitialized) return@postGuarded
            val settings = RingSettings(this)
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            // Use the display state captured when Android posted the notification.
            // Android may already have changed OFF to DOZE/ON by the time this main-thread
            // overlay task runs; the listener snapshot distinguishes that from a screen
            // that was already showing content before the notification arrived.
            val screenWasOff = !powerManager.isInteractive
            val updatingBlackSession = !preview && blackNotificationSessionActive &&
                !userWakePending && ringView != null
            val startBlackSession = !preview && arrivedWhileScreenOff && !userWakePending
            val keyguardLocked = (getSystemService(KEYGUARD_SERVICE) as android.app.KeyguardManager).isKeyguardLocked

            // Re-check at display time: queued notifications must not appear after
            // unlock, and must never cover an already-visible lock screen.
            if (!preview && (!keyguardLocked || (!startBlackSession && !updatingBlackSession))) return@postGuarded

            // A settings preview is only shown while the app is visible.
            if (preview && screenWasOff) return@postGuarded
            // A new notification starts a fresh overlay session; do not carry
            // a stale black-screen state over from the previous ring.
            removeOverlay(clearBlackSession = true)
            previewActive = preview
            persistentUntilUnlock = !preview && keepUntilUnlock && keyguardLocked &&
                (startBlackSession || updatingBlackSession)
            // Keep the black backing only for notifications that arrived while the
            // display was non-interactive, or updates to that same app-owned session.
            if (startBlackSession || updatingBlackSession) keepBlackUntilScreenOff = true
            blackNotificationSessionActive = !preview && keepBlackUntilScreenOff
            userWakePending = false
            // acquireWake() below causes the initial SCREEN_ON. Do not mistake it
            // for the user's later action to reveal the actual lock screen.
            ignoreNextScreenOn = !preview && screenWasOff && (startBlackSession || updatingBlackSession)
            if (!preview && (startBlackSession || updatingBlackSession)) {
                acquireWake(
                    if (persistentUntilUnlock) 2000L else settings.durationMs.toLong() + 1500L,
                    dim = persistentUntilUnlock
                )
            }

            val dm = resources.displayMetrics
            val icon = if (settings.showAppIcon && !sourcePackage.isNullOrBlank()) {
                runCatching { packageManager.getApplicationIcon(sourcePackage).toBitmap(96, 96) }.getOrNull()
            } else null
            val view = RingView(this).apply {
                setBackgroundColor(if (!preview && (keepBlackUntilScreenOff || persistentUntilUnlock)) Color.BLACK else Color.TRANSPARENT)
                ringColor = color or (0xFF shl 24)
                motionStyle = settings.motionStyle
                visualStyle = settings.visualStyle
                thicknessPx = settings.thicknessDp * dm.density
                gapPx = settings.gapDp * dm.density
                val appColors = notificationColors.take(5)
                val useAppSplit = appColors.size >= 2
                segmentCount = if (useAppSplit) appColors.size else settings.segmentCount
                segmentColors = if (useAppSplit) appColors else if (settings.segmentCount > 1) {
                    (0 until settings.segmentCount).map { settings.segmentColor(it) }
                } else emptyList()
                blendSegments = if (useAppSplit) false else settings.blendSegments
                nestedColors = if (!useAppSplit && settings.nestedRingCount > 1) {
                    (0 until settings.nestedRingCount).map { settings.nestedColor(it) }
                } else emptyList()
                showIcon = settings.showAppIcon
                appIcon = icon
                manualCenterX = dm.widthPixels * settings.manualXFraction
                manualCenterY = settings.manualYDp * dm.density
                manualRadiusPx = settings.manualRadiusDp * dm.density
            }

            val layoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    (if (persistentUntilUnlock && keepBlackUntilScreenOff)
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0),
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                if (persistentUntilUnlock && keepBlackUntilScreenOff) {
                    // Keep the black OLED canvas awake at the lowest window brightness.
                    // This is an app-level AOD-like fallback, not hardware Doze/AOD.
                    screenBrightness = 0.01f
                }
            }

            try {
                wm.addView(view, layoutParams)
                ringView = view
                if (preview) {
                    view.setPreview()
                } else if (persistentUntilUnlock) {
                    view.startPersistentMotion(blinkCycleMs)
                } else {
                    view.start(settings.durationMs.toLong())
                    handler.postDelayed(hideRunnable, settings.durationMs.toLong())
                }
            } catch (_: Exception) {
                removeOverlay(clearBlackSession = true)
            }
        }
    }

    private fun postGuarded(block: () -> Unit) {
        handler.post {
            try {
                block()
            } catch (t: Throwable) {
                Log.e(TAG, "overlay task failed", t)
                runCatching { removeOverlay(clearBlackSession = true) }
            }
        }
    }

    private fun finishRingAnimation() {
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
        handler.removeCallbacks(hideRunnable)
        ringView?.let {
            it.stop()
            runCatching { wm.removeView(it) }
        }
        ringView = null
        releaseWake()
        if (clearBlackSession) {
            keepBlackUntilScreenOff = false
            persistentUntilUnlock = false
            blackNotificationSessionActive = false
            userWakePending = false
            ignoreNextScreenOn = false
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireWake(timeoutMs: Long, dim: Boolean = false) {
        releaseWake()
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        val screenLock = if (dim) PowerManager.SCREEN_DIM_WAKE_LOCK else PowerManager.SCREEN_BRIGHT_WAKE_LOCK
        wakeLock = powerManager.newWakeLock(
            screenLock or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "NotchGlow:wake"
        ).also { it.acquire(timeoutMs) }
    }

    private fun releaseWake() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    companion object {
        private const val TAG = "NotchGlow"
        private const val PENDING_TTL_MS = 15_000L
        @Volatile var instance: RingAccessibilityService? = null
        @Volatile private var pending: RingRequest? = null

        fun dispatch(request: RingRequest) {
            val service = instance
            if (service != null) {
                service.showRing(request.color, request.sourcePackage, request.keepUntilUnlock, request.blinkCycleMs, request.notificationColors)
            } else {
                pending = request
                Log.w(TAG, "Accessibility service not connected; ring queued")
            }
        }

        private fun takePending(): RingRequest? {
            val request = pending
            pending = null
            return request?.takeIf { SystemClock.elapsedRealtime() - it.createdAt <= PENDING_TTL_MS }
        }
    }
}
