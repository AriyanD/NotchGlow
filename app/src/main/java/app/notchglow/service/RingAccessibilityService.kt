package app.notchglow.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.core.graphics.drawable.toBitmap
import app.notchglow.data.RingDisplayMode
import app.notchglow.data.RingSettings
import app.notchglow.data.PixelArtMode
import app.notchglow.ring.ContactPreviewDraft
import app.notchglow.ring.RingView
import app.notchglow.ring.configureRingAppearance

/** A notification ring queued briefly while Android reconnects the overlay service. */
data class RingRequest(
    val color: Int,
    val sourcePackage: String?,
    val notificationColors: List<Int> = emptyList(),
    val senderName: String? = null,
    /** Display state captured at the moment the notification was posted (before any wake). */
    val screenOffAtPost: Boolean = true,
    val createdAt: Long = SystemClock.elapsedRealtime()
) {
    /**
     * The captured screen state is only trusted for a short time. A request that sat in the
     * queue while the service reconnected must be judged by the live screen state instead.
     */
    fun screenOffStillValid(): Boolean =
        screenOffAtPost && SystemClock.elapsedRealtime() - createdAt <= SCREEN_STATE_TRUST_MS

    private companion object {
        const val SCREEN_STATE_TRUST_MS = 2_000L
    }
}

class RingAccessibilityService : AccessibilityService() {
    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var ringView: RingView? = null
    private var touchCatcher: View? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var keepBlackUntilScreenOff = false
    /** Mode 3: keep the overlay until unlock (or until the Always-on timeout expires). */
    private var persistentUntilUnlock = false
    private var activeMode: RingDisplayMode? = null
    private var screenOffReceiverRegistered = false
    // The first SCREEN_ON after a notification wake belongs to our own wake lock,
    // not to the user. Consume it so the overlay remains visible for its window.
    @Volatile private var ignoreNextScreenOn = false
    // The "ignore" mark expires, so a SCREEN_ON that never arrived can never swallow
    // a real user wake much later.
    @Volatile private var ignoreScreenOnUntil = 0L
    @Volatile private var userWakePending = false

    // Mode 2 (Periodic): one visible window followed by a sleep interval, repeated.
    private var periodicActive = false
    /** 0 = unlimited (until the user turns the screen on). */
    private var periodicTotal = 0
    private var periodicShown = 0
    private var periodicPulseStartedAt = 0L

    // Runs shortly after the last notification behind the ring disappeared.
    private val ringNotificationsClearedRunnable = Runnable {
        // Some apps cancel and immediately re-post a notification; a fresh one means keep going.
        if (RingNotificationListener.trackedRingKeyCount > 0) return@Runnable
        if (previewActive) return@Runnable
        cancelPeriodicSchedule()
        val view = ringView ?: return@Runnable
        finishEffectsAndSleep(view)
    }
    // The screen is being put to sleep after a display window ended; drop the overlay once it is off.
    @Volatile private var sleepingAfterClear = false
    private val sleepFallbackRunnable = Runnable {
        // Sleep request did not take effect in time: stop holding a black screen.
        if (sleepingAfterClear) hideRing()
    }
    private val displayEndRunnable = Runnable { onDisplayWindowEnded() }
    private val alwaysOnTimeoutRunnable = Runnable { onAlwaysOnTimeout() }
    private val periodicNextRunnable = Runnable { startNextPeriodicPulse() }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> handler.post {
                    // A persistent notification remains queued across screen-off;
                    // the next user-driven screen-on will reveal the real keyguard.
                    userWakePending = false
                    ignoreNextScreenOn = false
                    if (sleepingAfterClear) {
                        hideRing()
                    } else if (!persistentUntilUnlock) {
                        // A timed window ended or the user turned the display off. Do not leave a
                        // black overlay behind. A user power-off during a Periodic pulse stops the
                        // repetition as well; our own sleep path sets sleepingAfterClear first.
                        if (periodicActive && ringView != null) cancelPeriodicSchedule()
                        hideRing()
                    }
                }
                Intent.ACTION_SCREEN_ON -> {
                    val ownWake = ignoreNextScreenOn && SystemClock.elapsedRealtime() <= ignoreScreenOnUntil
                    ignoreNextScreenOn = false
                    if (ownWake) {
                        // Wake caused by our own wake lock; keep the overlay.
                    } else {
                        // Any real user wake reveals the normal lock screen and ends a Periodic
                        // schedule, including when it happens during the off interval.
                        cancelPeriodicSchedule()
                        if (ringView != null && !previewActive) {
                            userWakePending = true
                            handler.post { hideRing() }
                        }
                    }
                }
                Intent.ACTION_USER_PRESENT -> handler.post {
                    cancelPeriodicSchedule()
                    if (ringView != null || previewActive) hideRing()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        instance = this
        runCatching { RingSettings(this).accessibilityWasGranted = true }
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
        takePending()?.let {
            showRing(it.color, it.sourcePackage, it.notificationColors, it.senderName, it.screenOffStillValid())
        }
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
        // The real incoming-call or alarm screen must never sit under our black overlay, whatever
        // notification (or none) announced it, and whether or not Do Not Disturb is on.
        // Safety net: a ring/black overlay must never survive while the phone is ringing or in a
        // call (VoIP calls and some OEM dialers announce themselves with no usable notification).
        if (event != null && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            ringView != null && !previewActive && phoneIsRingingOrInCall()
        ) {
            handler.post {
                cancelPeriodicSchedule()
                hideRing()
            }
        }
        if (event != null && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && isCallOrAlarmUi(event)) {
            callUiSeenAt = SystemClock.elapsedRealtime()
            val packageName = event.packageName?.toString()
            // Phone and Clock are excluded by default in the per-app list. Respect an
            // explicit opt-in instead of imposing a separate global skip switch.
            if (packageName == null || !RingSettings(this).isAppEnabled(packageName)) {
                if (ringView != null && !previewActive) handler.post {
                    cancelPeriodicSchedule()
                    hideRing()
                }
                return
            }
        }
        if ((!persistentUntilUnlock && !keepBlackUntilScreenOff) || event == null) return

        // Keep biometric UI usable on devices that need a black OLED backing layer.
        val sourcePackage = event.packageName?.toString().orEmpty()
        val sourceClass = event.className?.toString()?.lowercase().orEmpty()
        val biometricUi = keepBlackUntilScreenOff && sourcePackage == "com.android.systemui" &&
            (sourceClass.contains("fingerprint") || sourceClass.contains("biometric"))
        val unlocked = !(getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked

        if (biometricUi || (persistentUntilUnlock && unlocked)) {
            handler.post {
                cancelPeriodicSchedule()
                hideRing()
            }
        }
    }
    override fun onInterrupt() = Unit

    @Volatile private var callUiSeenAt = 0L

    private fun isCallOrAlarmUi(event: AccessibilityEvent): Boolean {
        val pkg = event.packageName?.toString() ?: return false
        val cls = event.className?.toString()?.lowercase().orEmpty()
        val callOrClockApp = pkg in CALL_AND_CLOCK_PACKAGES || pkg == defaultDialerPackage()
        return callOrClockApp && (cls.contains("call") || cls.contains("alarm") || cls.contains("alert") ||
            cls.contains("ring") || cls.contains("answer"))
    }

    private fun defaultDialerPackage(): String? =
        runCatching { (getSystemService(TELECOM_SERVICE) as android.telecom.TelecomManager).defaultDialerPackage }.getOrNull()

    /** True while the phone is ringing or in a call (works without any extra permission). */
    private fun phoneIsRingingOrInCall(): Boolean {
        val mode = runCatching { (getSystemService(AUDIO_SERVICE) as AudioManager).mode }.getOrDefault(AudioManager.MODE_NORMAL)
        return mode == AudioManager.MODE_RINGTONE || mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION
    }

    override fun onDestroy() {
        if (screenOffReceiverRegistered) {
            runCatching { unregisterReceiver(screenOffReceiver) }
            screenOffReceiverRegistered = false
        }
        cancelPeriodicSchedule()
        hideRing()
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun showRing(
        color: Int,
        sourcePackage: String? = null,
        notificationColors: List<Int> = emptyList(),
        senderName: String? = null,
        screenOffAtPost: Boolean = true,
    ) {
        showOverlay(
            color = color,
            sourcePackage = sourcePackage,
            preview = false,
            notificationColors = notificationColors,
            senderName = senderName,
            screenOffAtPost = screenOffAtPost
        )
    }

    private var previewActive = false
    private var previewRequested = false
    private var previewColor = Color.CYAN
    private var currentSourcePackage: String? = null
    private var currentSenderName: String? = null
    private var currentBaseColor: Int = Color.CYAN
    private var currentNotificationColors: List<Int> = emptyList()

    /** App whose appearance the settings preview imitates (NotchGlow itself = global settings). */
    private var previewPackage: String? = null
    /** Contact (sender name) whose settings the preview imitates, or null for app/global mode. */
    private var previewSender: String? = null
    private var previewContactDraft: ContactPreviewDraft? = null

    fun showPreviewRing(
        color: Int,
        forPackage: String? = null,
        forSender: String? = null,
        contactDraft: ContactPreviewDraft? = null
    ) {
        previewRequested = true
        previewColor = color
        previewPackage = forPackage ?: packageName
        previewSender = forSender
        previewContactDraft = contactDraft
        showOverlay(color, previewPackage, preview = true)
    }

    fun refreshPreviewRing(
        color: Int,
        forPackage: String? = null,
        forSender: String? = null,
        contactDraft: ContactPreviewDraft? = null
    ) {
        previewColor = color
        val targetPackage = forPackage ?: packageName
        handler.post {
            previewSender = forSender
            previewContactDraft = contactDraft
            val view = ringView
            if (!previewActive || view == null) {
                showPreviewRing(color, targetPackage, forSender, contactDraft)
                return@post
            }
            previewPackage = targetPackage
            currentSourcePackage = targetPackage
            currentSenderName = forSender
            val settings = RingSettings(this)
            val draft = contactDraft
            currentBaseColor = color
            view.ringColor = color or (0xFF shl 24)
            view.motionStyle = if (draft != null) {
                if (draft.customized) draft.motionStyle else settings.resolveMotionStyle(targetPackage, null)
            } else settings.resolveMotionStyle(currentSourcePackage, forSender)
            view.visualStyle = if (draft != null) {
                if (draft.customized) draft.visualStyle else settings.effectiveAppVisualStyle(targetPackage)
            } else settings.resolveVisualStyle(currentSourcePackage, forSender)
            view.thicknessPx = (if (draft != null && draft.customized && draft.sizeEnabled) draft.thicknessDp
                else settings.resolveThicknessDp(currentSourcePackage, null)) * resources.displayMetrics.density
            view.gapPx = settings.gapDp * resources.displayMetrics.density
            configureAppearance(view, settings, currentSourcePackage, currentSenderName, color, currentNotificationColors, draft)
            view.showIcon = settings.showAppIcon
            if (!settings.showAppIcon) {
                view.appIcon = null
            } else if (view.appIcon == null) {
                view.appIcon = runCatching {
                    packageManager.getApplicationIcon(packageName).toBitmap(96, 96)
                }.getOrNull()
            }
            val dm = resources.displayMetrics
            view.manualCenterX = dm.widthPixels * settings.manualXFraction
            view.manualCenterY = settings.manualYDp * dm.density
            view.manualRadiusPx = (if (draft != null && draft.customized && draft.sizeEnabled) draft.radiusDp
                else settings.resolveRadiusDp(currentSourcePackage, null)) * dm.density
            view.requestApplyInsets()
            view.invalidate()
        }
    }

    fun hidePreviewRing() {
        handler.post {
            previewRequested = false
            if (previewActive) hideRing()
        }
    }

    /** Freeze/unfreeze the settings preview (the settings list pauses it while scrolling). */
    fun setPreviewPaused(paused: Boolean) {
        handler.post {
            if (previewActive) ringView?.animationPaused = paused
        }
    }

    /** Re-resolve the visible ring after one of the active notifications is dismissed. */
    fun updateNotificationColors(colors: List<Int>) {
        handler.post {
            if (previewActive || userWakePending) return@post
            val settings = RingSettings(this)
            if (colors.size == 1) {
                val pkg = currentSourcePackage
                val sender = currentSenderName
                val hasContactRule = pkg != null && !sender.isNullOrBlank() &&
                    settings.contactColor(pkg, sender) != null
                val hasAppRule = pkg?.let(settings::hasAppAppearanceOverride) == true
                if (!hasContactRule && !hasAppRule) currentBaseColor = colors.first()
            }
            currentNotificationColors = colors
            val view = ringView ?: return@post
            configureAppearance(view, settings, currentSourcePackage, currentSenderName,
                currentBaseColor, currentNotificationColors)
            view.invalidate()
        }
    }

    /** Contact color > per-app options > global options (shared with the in-app preview). */
    private fun configureAppearance(
        view: RingView,
        settings: RingSettings,
        sourcePackage: String?,
        senderName: String?,
        notificationColor: Int,
        notificationColors: List<Int>,
        contactDraft: ContactPreviewDraft? = null
    ) = configureRingAppearance(view, settings, sourcePackage, senderName, notificationColor, notificationColors, contactDraft)

    private fun showOverlay(
        color: Int,
        sourcePackage: String?,
        preview: Boolean,
        notificationColors: List<Int> = emptyList(),
        senderName: String? = null,
        screenOffAtPost: Boolean = true,
        continuePeriodic: Boolean = false,
    ) {
        postGuarded {
            if (!::wm.isInitialized) return@postGuarded
            val settings = RingSettings(this)
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            val keyguardManager = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
            val screenWasOff = !powerManager.isInteractive
            val keyguardLocked = keyguardManager.isKeyguardLocked
            val now = SystemClock.elapsedRealtime()

            // Re-check at display time so queued notifications never appear after unlock.
            if (!preview && !keyguardLocked) {
                if (continuePeriodic) cancelPeriodicSchedule()
                return@postGuarded
            }

            // Suppress unrelated notifications while a call/alarm UI is active, but let
            // Phone or Clock through when the user explicitly enabled that app in its row.
            val explicitlyEnabledSensitiveApp = sourcePackage != null &&
                settings.isSensitivePackage(sourcePackage) && settings.isAppEnabled(sourcePackage)
            if (!preview && (phoneIsRingingOrInCall() || now - callUiSeenAt <= CALL_UI_TRUST_MS) &&
                !explicitlyEnabledSensitiveApp
            ) {
                if (continuePeriodic) cancelPeriodicSchedule()
                return@postGuarded
            }

            // The light is only for a dark, sleeping display. When the user is already
            // looking at the lock screen (screen on, locked) the notification is left to
            // the normal lock screen. The only exceptions:
            //  * the display was off when the notification was posted (an OEM or our own
            //    wake may have turned it on a few ms before this code ran), and
            //  * the overlay session we started ourselves is still up and the screen is
            //    only on because of it (a second notification arriving during a ring).
            val ownSessionActive = !preview && !previewActive && ringView != null &&
                keepBlackUntilScreenOff && !userWakePending
            if (!preview && !screenWasOff && !screenOffAtPost && !ownSessionActive) {
                if (continuePeriodic) cancelPeriodicSchedule()
                return@postGuarded
            }

            // A settings preview is only shown while the app is visible.
            if (preview && screenWasOff) return@postGuarded
            val effectiveSender = if (preview) previewSender else senderName
            val draft = if (preview) previewContactDraft else null
            // Pixel Art follows the ring's per-app enablement and has no separate schedule.
            val appSelectedForEffects = sourcePackage == null || settings.isAppEnabled(sourcePackage)
            val pixelArtActive = !preview && settings.pixelArtMode != PixelArtMode.OFF && appSelectedForEffects
            val pixelArtDesign = if (pixelArtActive)
                settings.resolvePixelArtDesign(sourcePackage, effectiveSender) else null
            val ringActive = preview || (settings.enabled && settings.pixelArtMode != PixelArtMode.ALONE &&
                appSelectedForEffects)
            if (!preview && !ringActive && !pixelArtActive) {
                if (continuePeriodic) cancelPeriodicSchedule()
                return@postGuarded
            }
            // A SCREEN_ON still in flight from the wake of the session we are about to
            // replace must stay ignored, otherwise it looks like the user waking the phone.
            val carriedIgnore = ignoreNextScreenOn && now <= ignoreScreenOnUntil
            // The panel was dark before this overlay: off, woken by someone else a moment
            // ago, or kept lit only by our own session that is still showing.
            val displayWasDark = screenWasOff || screenOffAtPost || ownSessionActive
            val mode = settings.ringDisplayMode
            if (continuePeriodic && mode != RingDisplayMode.PERIODIC) {
                cancelPeriodicSchedule()
                return@postGuarded
            }
            if (!continuePeriodic) cancelPeriodicSchedule()
            // A new notification starts a fresh overlay session; do not carry
            // a stale black-screen state over from the previous ring.
            removeOverlay(clearBlackSession = true)
            previewActive = preview
            activeMode = if (preview) null else mode
            currentSourcePackage = sourcePackage
            currentSenderName = effectiveSender
            currentBaseColor = color
            currentNotificationColors = notificationColors
            persistentUntilUnlock = !preview && mode == RingDisplayMode.ALWAYS_ON && keyguardLocked
            // A locked notification always gets an opaque black backing, even if
            // the display was already awake. Never expose the normal lock screen.
            keepBlackUntilScreenOff = !preview && (displayWasDark || persistentUntilUnlock)
            userWakePending = false
            // Consume the SCREEN_ON generated by our wake lock, not a later user wake.
            val ownWakeExpected = screenWasOff || screenOffAtPost
            ignoreNextScreenOn = !preview && (ownWakeExpected || carriedIgnore)
            if (!preview && ownWakeExpected) {
                val window = if (screenWasOff) SCREEN_ON_IGNORE_MS else SCREEN_ON_IGNORE_SHORT_MS
                ignoreScreenOnUntil = maxOf(if (carriedIgnore) ignoreScreenOnUntil else 0L, now + window)
            }

            val dm = resources.displayMetrics
            val icon = if (settings.showAppIcon && !sourcePackage.isNullOrBlank()) {
                runCatching { packageManager.getApplicationIcon(sourcePackage).toBitmap(96, 96) }.getOrNull()
            } else null
            val view = RingView(this).apply {
                setBackgroundColor(if (!preview && keyguardLocked) Color.BLACK else Color.TRANSPARENT)
                ringColor = color or (0xFF shl 24)
                motionStyle = if (draft != null) {
                    if (draft.customized) draft.motionStyle else settings.resolveMotionStyle(sourcePackage, null)
                } else settings.resolveMotionStyle(sourcePackage, effectiveSender)
                visualStyle = if (draft != null) {
                    if (draft.customized) draft.visualStyle else settings.effectiveAppVisualStyle(sourcePackage ?: packageName)
                } else settings.resolveVisualStyle(sourcePackage, effectiveSender)
                thicknessPx = (if (draft != null && draft.customized && draft.sizeEnabled) draft.thicknessDp
                    else settings.resolveThicknessDp(sourcePackage, effectiveSender)) * dm.density
                gapPx = settings.gapDp * dm.density
                configureAppearance(this, settings, sourcePackage, effectiveSender, color, notificationColors, draft)
                showIcon = settings.showAppIcon
                appIcon = icon
                manualCenterX = dm.widthPixels * settings.manualXFraction
                manualCenterY = settings.manualYDp * dm.density
                manualRadiusPx = (if (draft != null && draft.customized && draft.sizeEnabled) draft.radiusDp
                    else settings.resolveRadiusDp(sourcePackage, effectiveSender)) * dm.density
                // The settings preview is intentionally ring-only. Pixel Art is
                // rendered only by real notification overlays and in its own tab.
                pixelArtEnabled = pixelArtActive
                showRingEffect = ringActive
                val selectedArt = pixelArtDesign
                pixelArtRows = selectedArt?.rows ?: settings.pixelArtRows
                pixelArtColumns = selectedArt?.columns ?: settings.pixelArtColumns
                pixelArtColors = selectedArt?.colors ?: settings.pixelArtColors()
                // Pixel Art follows the ring display settings; its old compact layout is gone.
                pixelArtCompact = false
            }

            val layoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    (if (persistentUntilUnlock) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0) or
                    (if (!preview && keyguardLocked) WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED else 0),
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                // The brightness control is general and applies to every display mode.
                if (!preview) screenBrightness = settings.alwaysOnBrightnessPercent.coerceIn(0, 100) / 100f
            }

            try {
                wm.addView(view, layoutParams)
                ringView = view
                if (!preview && keyguardLocked && settings.doubleTapReveal) addRevealCatcher()
                // Attach the black, show-when-locked overlay before waking the panel.
                // This avoids a visible interval where the normal keyguard is exposed.
                if (!preview && displayWasDark) {
                    val windowMs = when (mode) {
                        RingDisplayMode.LIMITED -> settings.limitedDurationMs.toLong() + 1500L
                        RingDisplayMode.PERIODIC -> settings.periodicOnMs.toLong() + 1500L
                        RingDisplayMode.ALWAYS_ON -> 2500L
                    }
                    acquireWake(windowMs, dim = persistentUntilUnlock)
                }
                if (preview) {
                    view.setPreview()
                } else {
                    val blink = settings.blinkConfigFor(mode)
                    val blinkOn = if (blink.enabled) blink.onMs else 0L
                    val blinkOff = if (blink.enabled) blink.offMs else 0L
                    when (mode) {
                        RingDisplayMode.LIMITED -> {
                            val duration = settings.limitedDurationMs.toLong()
                            view.start(duration, blinkOn, blinkOff)
                            handler.postDelayed(displayEndRunnable, duration)
                        }
                        RingDisplayMode.PERIODIC -> {
                            if (!continuePeriodic) {
                                periodicActive = true
                                periodicTotal = settings.periodicRepeatCount
                                periodicShown = 0
                            }
                            if (!periodicActive) {
                                hideRing()
                                return@postGuarded
                            }
                            periodicShown++
                            periodicPulseStartedAt = now
                            val duration = settings.periodicOnMs.toLong()
                            view.start(duration, blinkOn, blinkOff)
                            handler.postDelayed(displayEndRunnable, duration)
                        }
                        RingDisplayMode.ALWAYS_ON -> {
                            view.startPersistentMotion(blinkOn, blinkOff)
                            val timeoutMinutes = settings.alwaysOnTimeoutMinutes
                            if (timeoutMinutes > 0) {
                                handler.postDelayed(alwaysOnTimeoutRunnable, timeoutMinutes * 60_000L)
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                cancelPeriodicSchedule()
                removeOverlay(clearBlackSession = true)
            }
        }
    }

    private fun startNextPeriodicPulse() {
        if (!periodicActive) return
        val settings = RingSettings(this)
        if (settings.ringDisplayMode != RingDisplayMode.PERIODIC) {
            cancelPeriodicSchedule()
            return
        }
        if (RingNotificationListener.trackedRingKeyCount <= 0) {
            cancelPeriodicSchedule()
            return
        }
        val keyguardLocked = (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        if (!keyguardLocked) {
            cancelPeriodicSchedule()
            return
        }
        val interactive = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
        if (interactive) {
            // The user turned the screen on during the off interval: stop repeating and let
            // the normal lock screen/phone UI stay visible.
            cancelPeriodicSchedule()
            hideRing()
            return
        }
        showOverlay(
            color = currentBaseColor,
            sourcePackage = currentSourcePackage,
            preview = false,
            notificationColors = currentNotificationColors,
            senderName = currentSenderName,
            screenOffAtPost = false,
            continuePeriodic = true,
        )
    }

    /** Called when the visible window of Limited time or one Periodic pulse reaches its end. */
    private fun onDisplayWindowEnded() {
        if (previewActive) return
        val view = ringView ?: return
        val mode = activeMode ?: RingSettings(this).ringDisplayMode
        if (mode == RingDisplayMode.PERIODIC && periodicActive) {
            if (periodicTotal != 0 && periodicShown >= periodicTotal) {
                cancelPeriodicSchedule()
            } else {
                val interval = RingSettings(this).periodicIntervalMs.toLong().coerceAtLeast(1000L)
                val elapsed = SystemClock.elapsedRealtime() - periodicPulseStartedAt
                val delay = (interval - elapsed).coerceAtLeast(1000L)
                handler.removeCallbacks(periodicNextRunnable)
                handler.postDelayed(periodicNextRunnable, delay)
            }
        }
        finishEffectsAndSleep(view)
    }

    /** Always-on mode reached its optional time limit. */
    private fun onAlwaysOnTimeout() {
        if (previewActive) return
        val view = ringView ?: return
        persistentUntilUnlock = false
        finishEffectsAndSleep(view)
    }

    private fun finishEffectsAndSleep(view: RingView) {
        handler.removeCallbacks(displayEndRunnable)
        handler.removeCallbacks(alwaysOnTimeoutRunnable)
        view.stop()
        view.finishAnimation()
        view.showRingEffect = false
        view.showIcon = false
        view.pixelArtEnabled = false
        view.invalidate()
        endSessionDisplay()
    }

    /**
     * Turn the panel back off when the timed window ends (or after Always-on's timeout), keeping
     * the black backing until SCREEN_OFF so the normal lock screen never flashes at full brightness.
     */
    private fun endSessionDisplay() {
        handler.removeCallbacks(displayEndRunnable)
        handler.removeCallbacks(alwaysOnTimeoutRunnable)
        val keyguardLocked = (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        val interactive = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
        val canSleep = keyguardLocked && interactive && !userWakePending
        if (canSleep) {
            val requested = runCatching { performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }.getOrDefault(false)
            if (requested) {
                sleepingAfterClear = true
                persistentUntilUnlock = false
                releaseWake()
                handler.removeCallbacks(sleepFallbackRunnable)
                handler.postDelayed(sleepFallbackRunnable, SLEEP_FALLBACK_MS)
                return
            }
        }
        hideRing()
    }

    /** Transparent upper-screen touch layer; the bottom 30% remains available for system gestures. */
    private fun addRevealCatcher() {
        removeRevealCatcher()
        val dm = resources.displayMetrics
        val detector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onDoubleTap(e: MotionEvent): Boolean {
                handler.post { revealRealScreen() }
                return true
            }
        })
        val catcher = View(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setOnTouchListener { _, event -> detector.onTouchEvent(event); true }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            (dm.heightPixels * REVEAL_AREA_FRACTION).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        runCatching {
            wm.addView(catcher, params)
            touchCatcher = catcher
        }.onFailure { Log.w(TAG, "reveal catcher failed", it) }
    }

    private fun removeRevealCatcher() {
        touchCatcher?.let { runCatching { wm.removeView(it) } }
        touchCatcher = null
    }

    private fun revealRealScreen() {
        if (previewActive || ringView == null) return
        cancelPeriodicSchedule()
        hideRing()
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

    private fun cancelPeriodicSchedule() {
        periodicActive = false
        periodicTotal = 0
        periodicShown = 0
        periodicPulseStartedAt = 0L
        handler.removeCallbacks(periodicNextRunnable)
    }

    private fun hideRing() {
        handler.removeCallbacks(sleepFallbackRunnable)
        sleepingAfterClear = false
        previewActive = false
        removeOverlay(clearBlackSession = true)
    }

    private fun removeOverlay(clearBlackSession: Boolean) {
        handler.removeCallbacks(sleepFallbackRunnable)
        sleepingAfterClear = false
        handler.removeCallbacks(displayEndRunnable)
        handler.removeCallbacks(alwaysOnTimeoutRunnable)
        ringView?.let {
            it.stop()
            runCatching { wm.removeView(it) }
        }
        ringView = null
        removeRevealCatcher()
        releaseWake()
        if (clearBlackSession) {
            keepBlackUntilScreenOff = false
            persistentUntilUnlock = false
            activeMode = null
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
        private const val SCREEN_ON_IGNORE_MS = 6_000L
        private const val SCREEN_ON_IGNORE_SHORT_MS = 2_000L
        private const val REVEAL_AREA_FRACTION = 0.7f
        private const val CALL_UI_TRUST_MS = 5_000L
        private val CALL_AND_CLOCK_PACKAGES = setOf(
            "com.android.incallui", "com.android.server.telecom", "com.android.phone",
            "com.android.dialer", "com.google.android.dialer",
            "com.samsung.android.incallui", "com.samsung.android.dialer",
            "com.android.deskclock", "com.google.android.deskclock", "com.sec.android.app.clockpackage",
            "com.oneplus.deskclock", "com.coloros.alarmclock", "com.huawei.deskclock"
        )
        @Volatile var instance: RingAccessibilityService? = null
        @Volatile private var pending: RingRequest? = null

        /**
         * Every notification that triggered the ring is gone (dismissed, or cancelled because it
         * was read elsewhere): drop any queued request and switch the visible ring off.
         */
        fun onRingNotificationsCleared() {
            pending = null
            instance?.let { svc ->
                svc.handler.removeCallbacks(svc.ringNotificationsClearedRunnable)
                svc.handler.postDelayed(svc.ringNotificationsClearedRunnable, RING_CLEAR_DEBOUNCE_MS)
            }
        }

        private const val RING_CLEAR_DEBOUNCE_MS = 600L
        private const val SLEEP_FALLBACK_MS = 2_000L

        /** An incoming call/alarm needs the real lock screen: drop queued and visible rings. */
        fun yieldToCall() {
            pending = null
            instance?.let { svc -> svc.handler.post {
                svc.cancelPeriodicSchedule()
                svc.hideRing()
            } }
        }

        fun dispatch(request: RingRequest) {
            val service = instance
            if (service != null) {
                service.showRing(request.color, request.sourcePackage,
                    request.notificationColors, request.senderName, request.screenOffStillValid())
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
