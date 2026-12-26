package app.notchglow.service

import android.accessibilityservice.AccessibilityService
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.core.graphics.drawable.toBitmap
import app.notchglow.ring.ColorSource
import app.notchglow.ring.ringLook
import app.notchglow.ring.sharedPalette
import app.notchglow.data.BlinkRenderQuality
import app.notchglow.data.NotificationMergeStyle
import app.notchglow.data.PixelArtDesign
import app.notchglow.data.RingDisplayMode
import app.notchglow.data.RingSettings
import app.notchglow.data.PixelArtMode
import app.notchglow.ring.ContactPreviewDraft
import app.notchglow.ring.RingView
import app.notchglow.ring.configureRingAppearance
import app.notchglow.util.ServiceHealth
import app.notchglow.util.Watchdog

/** One ring appearance to show; a sequence of them is shown inside a single screen wake. */
private data class OverlaySpec(
    val color: Int,
    val pkg: String?,
    val colors: List<Int> = emptyList(),
    val sender: String? = null,
)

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
    private val handler: Handler = GuardedHandler()

    /**
     * Every runnable of this service runs through here. An uncaught exception in any of them used
     * to kill the process: Android then marks the accessibility service as crashed (never rebound
     * until toggled by hand) and the borrowed system brightness was never given back, leaving the
     * phone dark even with NotchGlow switched off. Now the failure is contained and the overlay
     * and brightness are cleaned up.
     */
    private inner class GuardedHandler : Handler(Looper.getMainLooper()) {
        override fun dispatchMessage(msg: Message) {
            try {
                super.dispatchMessage(msg)
            } catch (t: Throwable) {
                Log.e(TAG, "Service task failed; clearing overlay", t)
                runCatching {
                    cancelPeriodicSchedule()
                    previewActive = false
                    removeOverlay(clearBlackSession = true)
                }
            }
        }
    }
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

    // Mode 2 (Periodic): one visible window followed by a sleep interval, repeated. The next
    // pulse is scheduled with AlarmManager so it still fires while the CPU is in deep sleep.
    private var periodicActive = false
    /** 0 = unlimited (until the user turns the screen on). */
    private var periodicTotal = 0
    private var periodicShown = 0
    /** Specs of the notification session Periodic repeats; survives the screen going off between pulses. */
    private var periodicSpecs: List<OverlaySpec> = emptyList()

    /**
     * True while the phone's normal lock screen is shown instead of a NotchGlow overlay, after a
     * notification from an app NotchGlow is not handling. While it is set, no overlay may cover
     * the lock screen. It is cleared when the display goes dark again or the user unlocks.
     */
    private var normalScreenOverride = false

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
    /**
     * Safety net for [normalScreenOverride]: if the wake for an unhandled notification did not
     * turn the display on (for example on Android 14+ without the "Turn screen on" permission),
     * or the normal lock screen was left (unlocked) without the expected broadcast, the flag
     * must not stay set forever and block every later ring and wake-up.
     */
    private val normalScreenCheckRunnable: Runnable = Runnable {
        if (!normalScreenOverride) return@Runnable
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        val interactive = powerManager.isInteractive
        val keyguardLocked = (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        if (!interactive || !keyguardLocked) {
            normalScreenOverride = false
            releaseWake()
            resumePeriodicAfterNormalScreen()
        } else {
            // Still on the normal lock screen: keep checking so a missed SCREEN_OFF or
            // USER_PRESENT can never leave the override set for good.
            handler.removeCallbacks(normalScreenCheckRunnable)
            handler.postDelayed(normalScreenCheckRunnable, NORMAL_SCREEN_RECHECK_MS)
        }
    }
    private val displayEndRunnable = Runnable { onDisplayWindowEnded() }
    private val alwaysOnTimeoutRunnable = Runnable { onAlwaysOnTimeout() }

    // Notifications arriving together are collected for a short moment, then shown in one wake.
    private val pendingRequests = mutableListOf<RingRequest>()
    private var flushScheduled = false
    private val flushRunnable = Runnable { flushPending() }

    // Limited time: after a window ends, the same app is kept quiet for a while. Notifications that
    // arrive during that gap are collected and shown once when it ends.
    private val cooldownUntil = HashMap<String, Long>()
    private val suppressed = HashMap<String, RingRequest>()
    private val digestRunnables = HashMap<String, Runnable>()

    // Sequence of appearances currently on screen (one spec, or several shown one after another).
    private var currentSpecs: List<OverlaySpec> = emptyList()
    private var currentSpecIndex = 0
    private var sequenceSlotMs = 0L

    // Proximity guard: keep the screen dark while the phone is in a pocket.
    private var proximityListening = false
    private var proximityDeferred: List<OverlaySpec> = emptyList()
    private val proximityTimeoutRunnable = Runnable { resolveProximity(far = true) }
    private val proximityGiveUpRunnable = Runnable { resolveProximity(far = false) }
    private val proximityListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (event.sensor.type != Sensor.TYPE_PROXIMITY) return
            val max = event.sensor.maximumRange.coerceAtLeast(0.1f)
            val near = (event.values.firstOrNull() ?: max) < max
            resolveProximity(far = !near)
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    // Settings changes (master switch, Pixel Art mode, per-app selection) must take effect on an
    // overlay session that is already queued or showing. SharedPreferences keeps only a weak
    // reference to its listeners, so this one is held in a field.
    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == "enabled" || key == "pixel_art_mode" ||
            key == "all_apps_default_enabled" || key.startsWith("app_override_")
        ) {
            handler.post { revalidateSession() }
        } else if (key == "always_on_brightness_percent" ||
            key == "pixel_art_always_on_brightness_percent" ||
            key == "system_brightness_override"
        ) {
            handler.post { refreshOverlayBrightness() }
        }
    }
    private var settingsListenerRegistered = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> handler.post {
                    // A persistent notification remains queued across screen-off;
                    // the next user-driven screen-on will reveal the real keyguard.
                    userWakePending = false
                    ignoreNextScreenOn = false
                    // A held Always-on wake lock must not survive a user power-off.
                    if (persistentUntilUnlock) releaseWake()
                    if (sleepingAfterClear) {
                        hideRing()
                    } else if (normalScreenOverride) {
                        // The normal lock screen was shown for an unhandled notification and the
                        // display is dark again. End the override; the ring that was interrupted is
                        // NOT resumed, because bringing the black overlay back would hide the normal
                        // lock screen and the notification that interrupted it.
                        normalScreenOverride = false
                        handler.removeCallbacks(normalScreenCheckRunnable)
                        hideRing()
                        resumePeriodicAfterNormalScreen()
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
                    RingNotificationListener.unlockedAt = SystemClock.elapsedRealtime()
                    cancelPeriodicSchedule()
                    cooldownUntil.clear()
                    suppressed.clear()
                    digestRunnables.values.forEach { handler.removeCallbacks(it) }
                    digestRunnables.clear()
                    // The user unlocked the phone: the normal lock screen is gone.
                    normalScreenOverride = false
                    handler.removeCallbacks(normalScreenCheckRunnable)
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
        // A previous run may have been killed while it still held the borrowed brightness.
        restoreSystemBrightness()
        // If the notification listener was unbound while the app was in the background, ask
        // Android to bind it again now that the overlay service is alive.
        runCatching { ServiceHealth.requestListenerRebindIfNeeded(this, escalate = false) }
        // If the listener is still unbound a few seconds later (typical after Force stop), force it.
        handler.postDelayed({ runCatching { ServiceHealth.requestListenerRebindIfNeeded(this) } }, 5_000L)
        runCatching { if (RingSettings(this).enabled) Watchdog.scheduleHealthCheck(this) }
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
        if (!settingsListenerRegistered) {
            runCatching {
                getSharedPreferences(SETTINGS_PREFS_NAME, MODE_PRIVATE)
                    .registerOnSharedPreferenceChangeListener(settingsListener)
                settingsListenerRegistered = true
            }
        }
        takePending()?.let {
            enqueueRequest(RingRequest(
                color = it.color,
                sourcePackage = it.sourcePackage,
                notificationColors = it.notificationColors,
                senderName = it.senderName,
                screenOffAtPost = it.screenOffStillValid(),
                createdAt = it.createdAt
            ))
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

        // Keep an actual biometric prompt/dialog usable on devices that need a black OLED backing
        // layer. Only real prompt windows count: the always-present lock-screen fingerprint icon
        // or UDFPS window also reports classes containing "fingerprint"/"biometric", and hiding the
        // ring for those made every ring vanish a moment after the screen woke up.
        val sourcePackage = event.packageName?.toString().orEmpty()
        val sourceClass = event.className?.toString()?.lowercase().orEmpty()
        val biometricUi = keepBlackUntilScreenOff && sourcePackage == "com.android.systemui" &&
            (sourceClass.contains("biometricprompt") || sourceClass.contains("fingerprintdialog") ||
                sourceClass.contains("authcontainer"))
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
        restoreSystemBrightness()
        if (screenOffReceiverRegistered) {
            runCatching { unregisterReceiver(screenOffReceiver) }
            screenOffReceiverRegistered = false
        }
        if (settingsListenerRegistered) {
            runCatching {
                getSharedPreferences(SETTINGS_PREFS_NAME, MODE_PRIVATE)
                    .unregisterOnSharedPreferenceChangeListener(settingsListener)
            }
            settingsListenerRegistered = false
        }
        stopProximity()
        handler.removeCallbacks(normalScreenCheckRunnable)
        normalScreenOverride = false
        cancelPeriodicSchedule()
        digestRunnables.values.forEach { handler.removeCallbacks(it) }
        digestRunnables.clear()
        suppressed.clear()
        hideRing()
        if (instance === this) instance = null
        super.onDestroy()
    }

    /**
     * Alarm-driven safety check while a ring has borrowed the system brightness. Gives the
     * brightness back if no overlay is showing, drops an overlay that outlived its screen-on
     * period, and otherwise re-arms itself.
     */
    fun onBrightnessGuardTick() {
        handler.post {
            if (ringView == null) {
                restoreSystemBrightness()
                return@post
            }
            val interactive = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
            if (!interactive && !previewActive) {
                cancelPeriodicSchedule()
                hideRing()
            } else {
                Watchdog.armBrightnessGuard(this)
            }
        }
    }

    /**
     * Queues a real notification ring. A short batch window lets notifications that arrive
     * together share a single screen wake instead of waking the panel once per app.
     */
    private fun enqueueRequest(request: RingRequest) {
        handler.post {
            val settings = RingSettings(this)
            pendingRequests.add(request)
            while (pendingRequests.size > MAX_PENDING_REQUESTS) pendingRequests.removeAt(0)
            if (settings.mergeSimultaneousStyle == NotificationMergeStyle.OFF) {
                flushPending()
            } else if (!flushScheduled) {
                flushScheduled = true
                handler.postDelayed(flushRunnable, MERGE_WINDOW_MS)
            }
        }
    }

    private fun flushPending() {
        flushScheduled = false
        handler.removeCallbacks(flushRunnable)
        if (pendingRequests.isEmpty()) return
        val requests = pendingRequests.toList()
        pendingRequests.clear()
        if (previewActive) return
        val settings = RingSettings(this)
        val style = settings.mergeSimultaneousStyle
        val mode = settings.ringDisplayMode

        // Cooldown: only Limited time ends on its own, so only it can suppress a follow-up ring.
        val allowed = ArrayList<RingRequest>()
        val now = SystemClock.elapsedRealtime()
        for (request in requests) {
            val pkg = request.sourcePackage
            // A ring for this app is already on screen: refresh it in place. No new wake, no
            // rebuilt overlay and no extra screen-on time; the running timer still ends on time.
            if (pkg != null && refreshVisibleRing(request.toSpec())) continue
            val until = if (pkg != null && mode == RingDisplayMode.LIMITED) cooldownUntil[pkg] ?: 0L else 0L
            if (pkg != null && until > now) suppressForCooldown(request, until) else allowed.add(request)
        }
        if (allowed.isEmpty()) return

        val specs = when {
            allowed.size == 1 -> listOf(allowed[0].toSpec())
            style == NotificationMergeStyle.AUTO && canMergeVisually(allowed, settings) ->
                listOf(mergeSpecs(allowed))
            else -> allowed.map { it.toSpec() }
        }
        val visible = specs.filter { effectsWanted(settings, it.pkg) }
        if (visible.isEmpty()) return

        // Screen state captured when the notification was posted; a stale capture is not trusted.
        val screenOffAtPost = allowed.first().screenOffStillValid()
        if (proximityGuard(visible)) return
        showOverlay(visible, screenOffAtPost = screenOffAtPost)
    }

    /**
     * Single source of truth for "should NotchGlow touch the lock screen for this app?".
     * Mirrors the gate in RingNotificationListener: the master ring switch or Pixel Art must be
     * on, and the app must be selected (respecting the "enable for all apps" default mode).
     */
    private fun effectsWanted(settings: RingSettings, pkg: String?): Boolean {
        if (!settings.enabled) return false
        return pkg == null || settings.isAppEnabled(pkg)
    }

    /**
     * True when the resolved Pixel Art (saved design or the current canvas) has at least one lit
     * cell. An empty design would otherwise paint nothing on the opaque black overlay, leaving a
     * completely black screen until the window ends.
     */
    private fun pixelArtHasContent(settings: RingSettings, design: PixelArtDesign?): Boolean =
        (design?.colors ?: settings.pixelArtColors()).any { it != 0 }

    /**
     * Called whenever a relevant setting changes. Anything queued or already on screen for an app
     * that is no longer wanted is dropped, so a black overlay can never outlive the switch that
     * turned it off and hide the normal lock-screen notification.
     */
    private fun revalidateSession() {
        if (previewActive) return
        val settings = RingSettings(this)

        pendingRequests.removeAll { !effectsWanted(settings, it.sourcePackage) }
        if (pendingRequests.isEmpty()) {
            flushScheduled = false
            handler.removeCallbacks(flushRunnable)
        }
        pending = pending?.takeIf { effectsWanted(settings, it.sourcePackage) }

        val unwanted = suppressed.keys.filter { !effectsWanted(settings, it) }
        unwanted.forEach { pkg ->
            suppressed.remove(pkg)
            digestRunnables.remove(pkg)?.let { handler.removeCallbacks(it) }
        }

        proximityDeferred = proximityDeferred.filter { effectsWanted(settings, it.pkg) }
        if (proximityListening && proximityDeferred.isEmpty()) stopProximity()

        periodicSpecs = periodicSpecs.filter { effectsWanted(settings, it.pkg) }
        if (periodicActive && periodicSpecs.isEmpty()) cancelPeriodicSchedule()

        if (ringView != null && currentSpecs.none { effectsWanted(settings, it.pkg) }) {
            cancelPeriodicSchedule()
            hideRing()
        }
    }

    /**
     * Window brightness for the overlay, as a WindowManager value.
     * Settings preview: never overridden, so adjusting the ring brightness slider does not dim
     * or brighten the whole screen while the user is editing. Real notifications use the Pixel
     * Art brightness when Pixel Art is shown, otherwise the ring brightness.
     */
    private fun overlayBrightness(settings: RingSettings, preview: Boolean, pixelArt: Boolean): Float {
        if (preview) return WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        val percent = if (pixelArt) settings.pixelArtAlwaysOnBrightnessPercent
        else settings.alwaysOnBrightnessPercent
        return percent.coerceIn(0, 100) / 100f
    }

    /** True while the real (non-preview) overlay is showing Pixel Art. */
    private var overlayShowsPixelArt = false

    /**
     * Re-applies the brightness setting to an overlay that is already on screen. Two layers are
     * used because many ROMs ignore the per-window brightness of an accessibility overlay on the
     * lock screen: the window value (works on stock Android) and the system brightness itself,
     * which is borrowed for the duration of the session and always restored afterwards.
     */
    private fun refreshOverlayBrightness() {
        val view = ringView ?: return
        val settings = RingSettings(this)
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return
        params.screenBrightness = overlayBrightness(settings, previewActive, overlayShowsPixelArt)
        runCatching { wm.updateViewLayout(view, params) }
        if (previewActive) {
            restoreSystemBrightness()
        } else {
            val percent = if (overlayShowsPixelArt) settings.pixelArtAlwaysOnBrightnessPercent
            else settings.alwaysOnBrightnessPercent
            applySystemBrightness(percent)
        }
    }

    private val brightnessPrefs get() = getSharedPreferences(SETTINGS_PREFS_NAME, MODE_PRIVATE)

    /**
     * Sets the phone's own brightness (manual mode) to [percent] while a real notification
     * overlay is showing. The user's previous brightness and mode are stored in preferences the
     * first time, so they can be restored even if the service is killed mid-session.
     * Needs WRITE_SECURE_SETTINGS or the "Modify system settings" permission; without either the
     * call fails quietly and only the window brightness is used.
     */
    private fun applySystemBrightness(percent: Int) {
        if (!RingSettings(this).systemBrightnessOverride) {
            restoreSystemBrightness()
            return
        }
        val resolver = contentResolver
        val prefs = brightnessPrefs
        val hadBackup = prefs.contains(KEY_BRIGHTNESS_BACKUP)
        val originalMode: Int
        val originalValue: Int
        try {
            originalMode = if (hadBackup) {
                prefs.getInt(KEY_BRIGHTNESS_MODE_BACKUP, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            } else {
                Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            }
            originalValue = if (hadBackup) prefs.getInt(KEY_BRIGHTNESS_BACKUP, -1)
            else Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to read system brightness: $t")
            return
        }
        if (!hadBackup) {
            prefs.edit()
                .putInt(KEY_BRIGHTNESS_BACKUP, originalValue)
                .putInt(KEY_BRIGHTNESS_MODE_BACKUP, originalMode)
                .commit()
        }
        val target = (percent.coerceIn(0, 100) * 255 / 100).coerceIn(1, 255)
        val applied = runCatching {
            val modeOk = Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            val valueOk = Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, target)
            modeOk && valueOk
        }.getOrElse {
            Log.w(TAG, "System brightness not applied (grant WRITE_SECURE_SETTINGS or WRITE_SETTINGS): $it")
            false
        }
        if (applied) {
            // Remember exactly what NotchGlow wrote so a manual user adjustment is not overwritten
            // when the session ends. The mode is tracked separately for mode-only user changes.
            prefs.edit()
                .putInt(KEY_BRIGHTNESS_LAST_APPLIED, target)
                .putInt(KEY_BRIGHTNESS_MODE_LAST_APPLIED, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                .commit()
            // If this process dies before the session ends, an alarm still gives the brightness back.
            Watchdog.armBrightnessGuard(this)
        }
        if (!applied) {
            // Never leave the phone darker than the user had it: put the original values back.
            runCatching {
                if (originalValue >= 0) {
                    Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, originalValue)
                }
                Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, originalMode)
            }
            if (!hadBackup) {
                prefs.edit()
                    .remove(KEY_BRIGHTNESS_BACKUP)
                    .remove(KEY_BRIGHTNESS_MODE_BACKUP)
                    .remove(KEY_BRIGHTNESS_LAST_APPLIED)
                    .remove(KEY_BRIGHTNESS_MODE_LAST_APPLIED)
                    .apply()
            }
        }
    }

    /** Gives the phone back the brightness and mode it had before NotchGlow borrowed it. */
    private fun restoreSystemBrightness() {
        restoreBorrowedBrightness(this)
    }

    /**
     * A notification from an app NotchGlow is NOT handling (app switched off, rings disabled, or
     * "Enable app" off) arrived. The phone must show it exactly like a normal phone would, even
     * while a ring is on screen: any visible ring/black overlay is removed and the normal lock
     * screen is left alone. The interrupted ring is not resumed later; otherwise its black overlay
     * would come back over the normal lock screen and hide the notification that interrupted it.
     */
    private fun yieldToNormalLockScreen() {
        // Called on the service handler: remove our overlay and let Android show the alert.
        wakeForUnhandledNotification()
    }

    private fun wakeForUnhandledNotification() {
        if (previewActive) return
        val now = SystemClock.elapsedRealtime()
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        val interactive = powerManager.isInteractive
        if (ringView == null) {
            // Nothing of ours is on screen: when the display is already on, the normal screen is
            // already showing this notification. Only a sleeping display needs a wake.
            if (interactive || normalScreenOverride) return
            normalScreenOverride = true
            ignoreNextScreenOn = true
            ignoreScreenOnUntil = now + SCREEN_ON_IGNORE_SHORT_MS
            acquireWake(UNHANDLED_WAKE_TIMEOUT_MS)
            scheduleNormalScreenCheck()
            return
        }
        // A ring is on screen: stop it for good, then step aside completely.
        val interruptedMode = activeMode
        if (interruptedMode == RingDisplayMode.PERIODIC) {
            // Keep the Periodic schedule data; the next pulse is planned after the normal
            // screen goes dark again (never an immediate overlay over the notification).
            cancelPeriodicAlarm()
        } else {
            cancelPeriodicSchedule()
        }
        handler.removeCallbacks(displayEndRunnable)
        handler.removeCallbacks(alwaysOnTimeoutRunnable)
        hideRing()
        normalScreenOverride = true
        scheduleNormalScreenCheck()
        if (interactive) return
        // This wake is ours: it must not look like the user waking the phone.
        ignoreNextScreenOn = true
        ignoreScreenOnUntil = now + SCREEN_ON_IGNORE_SHORT_MS
        acquireWake(UNHANDLED_WAKE_TIMEOUT_MS)
    }

    private fun scheduleNormalScreenCheck() {
        handler.removeCallbacks(normalScreenCheckRunnable)
        handler.postDelayed(normalScreenCheckRunnable, NORMAL_SCREEN_CHECK_MS)
    }

    /**
     * Continues a Periodic schedule after the normal lock screen was shown for an unhandled app.
     * The pulse that was interrupted is not shown again immediately; only the next pulse, after
     * the configured off interval, is planned.
     */
    private fun resumePeriodicAfterNormalScreen() {
        if (!periodicActive) return
        val settings = RingSettings(this)
        if (!settings.enabled || settings.ringDisplayMode != RingDisplayMode.PERIODIC ||
            RingNotificationListener.trackedRingKeyCount <= 0 ||
            (periodicTotal != 0 && periodicShown >= periodicTotal) ||
            !(getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        ) {
            cancelPeriodicSchedule()
            return
        }
        schedulePeriodicAlarm(settings.periodicIntervalMs.toLong().coerceAtLeast(1000L))
    }

    private fun RingRequest.toSpec() = OverlaySpec(color, sourcePackage, notificationColors, senderName)

    /** Updates the ring that is already showing for the same app without waking or rebuilding it. */
    private fun refreshVisibleRing(spec: OverlaySpec): Boolean {
        val view = ringView ?: return false
        if (previewActive || userWakePending || !keepBlackUntilScreenOff) return false
        if (activeMode != RingDisplayMode.LIMITED) return false
        if (currentSpecs.size != 1 || currentSpecs[0].pkg != spec.pkg) return false
        val settings = RingSettings(this)
        if (spec.pkg != null && !settings.isAppEnabled(spec.pkg)) return false
        currentSpecs = listOf(spec)
        currentBaseColor = spec.color
        currentSenderName = spec.sender
        currentNotificationColors = spec.colors
        val appSelected = spec.pkg == null || settings.isAppEnabled(spec.pkg)
        val pixelArtRequested = settings.enabled &&
            settings.pixelArtMode != PixelArtMode.OFF && appSelected
        val resolvedPixelArt = if (pixelArtRequested)
            settings.resolvePixelArtDesign(spec.pkg, spec.sender) else null
        val pixelArtActive = pixelArtRequested && pixelArtHasContent(settings, resolvedPixelArt)
        val pixelArtDesign = if (pixelArtActive) resolvedPixelArt else null
        // Pixel Art ALONE with an empty design must never leave a blank black screen: fall back to
        // the ring so the user still sees something on the lock screen.
        val ringActive = settings.enabled && appSelected &&
            (settings.pixelArtMode != PixelArtMode.ALONE || !pixelArtActive)
        applySpecAppearance(view, settings, spec, null, resources.displayMetrics, spec.sender,
            pixelArtActive, ringActive, pixelArtDesign)
        overlayShowsPixelArt = pixelArtActive
        refreshOverlayBrightness()
        view.invalidate()
        return true
    }

    /** True when the ring can be drawn as one multi-color ring for every request in the batch. */
    private fun canMergeVisually(requests: List<RingRequest>, settings: RingSettings): Boolean {
        if (!settings.splitNotificationColors) return false
        if (settings.pixelArtMode != PixelArtMode.OFF) {
            val designs = requests.map { settings.resolvePixelArtDesign(it.sourcePackage, it.senderName)?.id }
            if (designs.distinct().size > 1) return false
        }
        val looks = requests.map { request ->
            val pkg = request.sourcePackage ?: return false
            settings.ringLook(pkg, request.senderName)
        }
        // Different effects or motions keep their separate (sequential) rings.
        return looks.distinct().size == 1 && requests.last().notificationColors.size > 1
    }

    private fun mergeSpecs(requests: List<RingRequest>): OverlaySpec = requests.last().toSpec()

    private fun suppressForCooldown(request: RingRequest, until: Long) {
        val pkg = request.sourcePackage ?: return
        suppressed[pkg] = request
        digestRunnables.remove(pkg)?.let { handler.removeCallbacks(it) }
        val delay = (until - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        val runnable = Runnable {
            digestRunnables.remove(pkg)
            val pendingRequest = suppressed.remove(pkg) ?: return@Runnable
            if (previewActive || userWakePending) return@Runnable
            val settings = RingSettings(this)
            if (!settings.enabled || settings.ringDisplayMode != RingDisplayMode.LIMITED) return@Runnable
            if (RingNotificationListener.trackedRingKeyCount <= 0) return@Runnable
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            if (powerManager.isInteractive) return@Runnable
            if (!(getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked) return@Runnable
            if (settings.notificationCooldownSec <= 0) return@Runnable
            cooldownUntil.remove(pkg)
            showOverlay(listOf(pendingRequest.toSpec()), screenOffAtPost = true)
        }
        digestRunnables[pkg] = runnable
        handler.postDelayed(runnable, delay)
    }

    // ----- Proximity guard -----

    /** Returns true when the ring was deferred because the proximity sensor reports "covered". */
    private fun proximityGuard(specs: List<OverlaySpec>): Boolean {
        val settings = RingSettings(this)
        if (!settings.proximityGuardEnabled) return false
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        if (powerManager.isInteractive) return false
        val sensorManager = getSystemService(SENSOR_SERVICE) as? SensorManager ?: return false
        val sensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY) ?: return false
        if (proximityListening) {
            proximityDeferred = (proximityDeferred + specs).takeLast(MAX_PENDING_REQUESTS)
            return true
        }
        proximityDeferred = specs
        proximityListening = true
        val registered = runCatching {
            sensorManager.registerListener(proximityListener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }.getOrDefault(false)
        if (!registered) {
            proximityListening = false
            proximityDeferred = emptyList()
            return false
        }
        handler.removeCallbacks(proximityTimeoutRunnable)
        handler.removeCallbacks(proximityGiveUpRunnable)
        // No reading in time: assume the phone is not covered and show the ring normally.
        handler.postDelayed(proximityTimeoutRunnable, PROXIMITY_READ_TIMEOUT_MS)
        return true
    }

    private fun resolveProximity(far: Boolean) {
        if (!proximityListening) return
        if (!far) {
            // Covered. Wait (bounded) for the phone to be taken out, then show the ring.
            if (handler.hasCallbacks(proximityGiveUpRunnable)) return
            handler.removeCallbacks(proximityTimeoutRunnable)
            handler.postDelayed(proximityGiveUpRunnable, PROXIMITY_MAX_WAIT_MS)
            return
        }
        stopProximity()
        val specs = proximityDeferred
        proximityDeferred = emptyList()
        if (specs.isEmpty()) return
        if (RingNotificationListener.trackedRingKeyCount <= 0) return
        if (previewActive) return
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        if (powerManager.isInteractive) return
        showOverlay(specs, screenOffAtPost = true)
    }

    private fun stopProximity() {
        handler.removeCallbacks(proximityTimeoutRunnable)
        handler.removeCallbacks(proximityGiveUpRunnable)
        if (!proximityListening) return
        proximityListening = false
        runCatching {
            (getSystemService(SENSOR_SERVICE) as? SensorManager)?.unregisterListener(proximityListener)
        }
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
        showOverlay(listOf(OverlaySpec(color, previewPackage)), preview = true, contactDraft = contactDraft)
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
    fun updateNotificationColors(sources: List<ColorSource>) {
        handler.post {
            if (previewActive || userWakePending) return@post
            val settings = RingSettings(this)
            val pkg = currentSourcePackage ?: return@post
            // If the shown notification is gone, hand the ring to a remaining one with the same look.
            if (currentSpecs.size == 1 && sources.none { it.pkg == pkg && it.sender == currentSenderName }) {
                val look = settings.ringLook(pkg, currentSenderName)
                sources.lastOrNull { settings.ringLook(it.pkg, it.sender) == look }?.let {
                    currentSourcePackage = it.pkg
                    currentSenderName = it.sender
                    currentBaseColor = it.color
                    currentSpecs = listOf(OverlaySpec(it.color, it.pkg, emptyList(), it.sender))
                    currentSpecIndex = 0
                    periodicSpecs = periodicSpecs.take(1).map { _ -> currentSpecs[0] }
                }
            }
            val recolor = { spec: OverlaySpec ->
                spec.pkg?.let { spec.copy(colors = settings.sharedPalette(it, spec.sender, sources)) } ?: spec
            }
            currentSpecs = currentSpecs.map(recolor)
            periodicSpecs = periodicSpecs.map(recolor)
            val shownPkg = currentSourcePackage ?: return@post
            currentNotificationColors = settings.sharedPalette(shownPkg, currentSenderName, sources)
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
        specs: List<OverlaySpec>,
        preview: Boolean = false,
        screenOffAtPost: Boolean = true,
        continuePeriodic: Boolean = false,
        contactDraft: ContactPreviewDraft? = null,
    ) {
        if (specs.isEmpty()) return
        postGuarded {
            if (!::wm.isInitialized) return@postGuarded
            val settings = RingSettings(this)
            if (!preview && !settings.enabled) {
                if (continuePeriodic) cancelPeriodicSchedule()
                return@postGuarded
            }
            // The normal lock screen is showing for an unhandled notification: never cover it.
            if (!preview && normalScreenOverride) {
                if (continuePeriodic) cancelPeriodicSchedule()
                return@postGuarded
            }
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            val keyguardManager = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
            val screenWasOff = !powerManager.isInteractive
            val keyguardLocked = keyguardManager.isKeyguardLocked
            val now = SystemClock.elapsedRealtime()
            val primarySpec = specs.first()
            val sourcePackage = primarySpec.pkg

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
            val effectiveSender = if (preview) previewSender else primarySpec.sender
            val draft = if (preview) previewContactDraft else contactDraft
            // Pixel Art follows the ring's per-app enablement and has no separate schedule.
            val appSelectedForEffects = sourcePackage == null || settings.isAppEnabled(sourcePackage)
            val pixelArtRequested = !preview && settings.enabled &&
                settings.pixelArtMode != PixelArtMode.OFF && appSelectedForEffects
            val resolvedPixelArt = if (pixelArtRequested)
                settings.resolvePixelArtDesign(sourcePackage, effectiveSender) else null
            val pixelArtActive = pixelArtRequested && pixelArtHasContent(settings, resolvedPixelArt)
            val pixelArtDesign = if (pixelArtActive) resolvedPixelArt else null
            // Fall back to the ring when Pixel Art ALONE has no lit pixels to draw.
            val ringActive = preview || (settings.enabled && appSelectedForEffects &&
                (settings.pixelArtMode != PixelArtMode.ALONE || !pixelArtActive))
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
            // Keep the outgoing black overlay attached until its replacement has drawn.
            val outgoing = if (ownSessionActive) ringView else null
            if (outgoing != null) ringView = null
            removeOverlay(clearBlackSession = true, handover = outgoing != null)
            retiringView = outgoing
            previewActive = preview
            activeMode = if (preview) null else mode
            currentSpecs = specs
            currentSpecIndex = 0
            currentSourcePackage = sourcePackage
            currentSenderName = effectiveSender
            currentBaseColor = primarySpec.color
            currentNotificationColors = primarySpec.colors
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
            val view = RingView(this).apply {
                setBackgroundColor(if (!preview && keyguardLocked) Color.BLACK else Color.TRANSPARENT)
                applySpecAppearance(this, settings, primarySpec, draft, dm, effectiveSender,
                    pixelArtActive, ringActive, pixelArtDesign)
                pixelArtCompact = settings.pixelArtCompact
            }

            val layoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    (if (!preview) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0) or
                    (if (!preview && keyguardLocked) WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED else 0),
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                // The settings preview never overrides the screen brightness.
                screenBrightness = overlayBrightness(settings, preview, pixelArtActive)
            }
            overlayShowsPixelArt = !preview && pixelArtActive

            try {
                wm.addView(view, layoutParams)
                ringView = view
                if (outgoing != null) handler.postDelayed(retireViewRunnable, HANDOVER_MS)
                if (!preview) refreshOverlayBrightness()
                if (!preview && keyguardLocked && settings.doubleTapReveal) addRevealCatcher()
                // Attach the black, show-when-locked overlay before waking the panel.
                // This avoids a visible interval where the normal keyguard is exposed.
                if (!preview) {
                    if (persistentUntilUnlock) {
                        // Always on: hold the wake lock for the whole session. A short timeout let
                        // the panel sleep after a couple of seconds, and a dim wake lock forced the
                        // brightness to a fixed dim value regardless of the brightness slider.
                        val limitMs = settings.alwaysOnTimeoutMinutes
                            .takeIf { it > 0 }?.let { it * 60_000L } ?: 0L
                        acquireWake(limitMs, hold = true)
                    } else if (displayWasDark) {
                        val windowMs = when (mode) {
                            RingDisplayMode.LIMITED -> settings.limitedDurationMs.toLong() + 1500L
                            RingDisplayMode.PERIODIC -> settings.periodicOnMs.toLong() + 1500L
                            else -> 2500L
                        }
                        acquireWake(windowMs)
                    }
                }
                if (preview) {
                    view.setPreview()
                } else {
                    val blink = settings.blinkConfigFor(mode)
                    val blinkOn = if (blink.enabled) blink.onMs else 0L
                    val blinkOff = if (blink.enabled) blink.offMs else 0L
                    val quality = settings.blinkRenderQuality
                    val frameMs = if (quality == BlinkRenderQuality.BALANCED) BALANCED_FRAME_MS else 0L
                    val fade = quality != BlinkRenderQuality.BATTERY_SAVER
                    if (mode == RingDisplayMode.PERIODIC) {
                        if (!continuePeriodic) {
                            periodicActive = true
                            periodicTotal = settings.periodicRepeatCount
                            periodicShown = 0
                            periodicSpecs = specs
                        }
                        if (!periodicActive) {
                            hideRing()
                            return@postGuarded
                        }
                        periodicShown++
                    }
                    val count = specs.size.coerceAtLeast(1)
                    val windowMs = when (mode) {
                        RingDisplayMode.LIMITED -> settings.limitedDurationMs.toLong()
                        RingDisplayMode.PERIODIC -> settings.periodicOnMs.toLong()
                        RingDisplayMode.ALWAYS_ON -> 0L
                    }
                    sequenceSlotMs = when {
                        mode == RingDisplayMode.ALWAYS_ON -> ALWAYS_SEQUENCE_SLOT_MS
                        count > 1 -> (windowMs / count).coerceAtLeast(600L)
                        else -> windowMs
                    }
                    if (mode == RingDisplayMode.ALWAYS_ON && count == 1) {
                        view.startPersistentMotion(blinkOn, blinkOff, frameMs, fade)
                    } else {
                        view.start(sequenceSlotMs, blinkOn, blinkOff, frameMs, fade)
                        handler.postDelayed(displayEndRunnable, sequenceSlotMs)
                    }
                    if (mode == RingDisplayMode.ALWAYS_ON) {
                        val timeoutMinutes = settings.alwaysOnTimeoutMinutes
                        if (timeoutMinutes > 0) {
                            handler.postDelayed(alwaysOnTimeoutRunnable, timeoutMinutes * 60_000L)
                        }
                    }
                }
            } catch (_: Exception) {
                cancelPeriodicSchedule()
                removeOverlay(clearBlackSession = true)
            }
        }
    }

    /** Applies one spec's colours, style, size, icon and Pixel Art to an existing view. */
    private fun applySpecAppearance(
        view: RingView,
        settings: RingSettings,
        spec: OverlaySpec,
        draft: ContactPreviewDraft?,
        dm: DisplayMetrics,
        effectiveSender: String?,
        pixelArtActive: Boolean,
        ringActive: Boolean,
        pixelArtDesign: PixelArtDesign?
    ) {
        val pkg = spec.pkg
        val icon = if (settings.showAppIcon && !pkg.isNullOrBlank()) {
            runCatching { packageManager.getApplicationIcon(pkg).toBitmap(96, 96) }.getOrNull()
        } else null
        view.ringColor = spec.color or (0xFF shl 24)
        view.motionStyle = if (draft != null) {
            if (draft.customized) draft.motionStyle else settings.resolveMotionStyle(pkg, null)
        } else settings.resolveMotionStyle(pkg, effectiveSender)
        view.visualStyle = if (draft != null) {
            if (draft.customized) draft.visualStyle else settings.effectiveAppVisualStyle(pkg ?: packageName)
        } else settings.resolveVisualStyle(pkg, effectiveSender)
        view.thicknessPx = (if (draft != null && draft.customized && draft.sizeEnabled) draft.thicknessDp
            else settings.resolveThicknessDp(pkg, effectiveSender)) * dm.density
        view.gapPx = settings.gapDp * dm.density
        configureAppearance(view, settings, pkg, effectiveSender, spec.color, spec.colors, draft)
        view.showIcon = settings.showAppIcon
        view.appIcon = icon
        view.manualCenterX = dm.widthPixels * settings.manualXFraction
        view.manualCenterY = settings.manualYDp * dm.density
        view.manualRadiusPx = (if (draft != null && draft.customized && draft.sizeEnabled) draft.radiusDp
            else settings.resolveRadiusDp(pkg, effectiveSender)) * dm.density
        view.pixelArtEnabled = pixelArtActive
        view.showRingEffect = ringActive
        view.pixelArtRows = pixelArtDesign?.rows ?: settings.pixelArtRows
        view.pixelArtColumns = pixelArtDesign?.columns ?: settings.pixelArtColumns
        view.pixelArtColors = pixelArtDesign?.colors ?: settings.pixelArtColors()
    }

    /** Fires when the AlarmManager pulse alarm goes off (works while the CPU sleeps). */
    fun onPeriodicAlarm() {
        handler.post {
            if (!periodicActive) return@post
            val settings = RingSettings(this)
            if (!settings.enabled || settings.ringDisplayMode != RingDisplayMode.PERIODIC) {
                cancelPeriodicSchedule()
                return@post
            }
            if (RingNotificationListener.trackedRingKeyCount <= 0) {
                cancelPeriodicSchedule()
                return@post
            }
            val keyguardLocked = (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
            if (!keyguardLocked) {
                cancelPeriodicSchedule()
                return@post
            }
            val interactive = (getSystemService(POWER_SERVICE) as PowerManager).isInteractive
            if (interactive) {
                if (normalScreenOverride) {
                    // The normal lock screen is showing an unhandled app's notification. Do not
                    // pulse over it and do not stop repeating: resume when the screen goes dark.
                    return@post
                }
                // The user turned the screen on during the off interval: stop repeating and let
                // the normal lock screen/phone UI stay visible.
                cancelPeriodicSchedule()
                hideRing()
                return@post
            }
            val specs = periodicSpecs.ifEmpty { currentSpecs }
            if (specs.isEmpty()) {
                cancelPeriodicSchedule()
                return@post
            }
            showOverlay(
                specs = specs,
                screenOffAtPost = false,
                continuePeriodic = true,
            )
        }
    }

    private fun periodicPendingIntent(): PendingIntent? = runCatching {
        val intent = Intent(this, PeriodicPulseReceiver::class.java).setAction(ACTION_PERIODIC_PULSE)
        PendingIntent.getBroadcast(
            this, PERIODIC_REQUEST_CODE, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }.getOrNull()

    private fun schedulePeriodicAlarm(delayMs: Long) {
        val alarmManager = getSystemService(ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = periodicPendingIntent() ?: return
        val triggerAt = System.currentTimeMillis() + delayMs.coerceAtLeast(1000L)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                // Without the exact-alarm permission Android still wakes us, but may drift.
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent)
            }
        }.onFailure { Log.w(TAG, "periodic alarm failed", it) }
    }

    private fun cancelPeriodicAlarm() {
        val alarmManager = getSystemService(ALARM_SERVICE) as? AlarmManager ?: return
        periodicPendingIntent()?.let { runCatching { alarmManager.cancel(it) } }
    }

    /** Called when the visible window of Limited time or one Periodic pulse reaches its end. */
    private fun onDisplayWindowEnded() {
        if (previewActive) return
        val view = ringView ?: return
        val mode = activeMode ?: RingSettings(this).ringDisplayMode
        // Several apps combined into one wake: move to the next ring in the same screen-on window.
        if (nextWantedSpecIndex(RingSettings(this)) >= 0) {
            advanceSpec(view, mode)
            return
        }
        if (mode == RingDisplayMode.PERIODIC && periodicActive) {
            if (periodicTotal != 0 && periodicShown >= periodicTotal) {
                cancelPeriodicSchedule()
            } else {
                // The interval is the screen-off time: it starts counting after this window ends
                // and the display goes dark, not from the moment the ring appeared.
                val interval = RingSettings(this).periodicIntervalMs.toLong().coerceAtLeast(1000L)
                schedulePeriodicAlarm(interval)
            }
        }
        finishEffectsAndSleep(view)
    }

    /** Index of the next spec in the running sequence that is still wanted, or -1 if none is left. */
    private fun nextWantedSpecIndex(settings: RingSettings): Int {
        for (i in currentSpecIndex + 1..currentSpecs.lastIndex) {
            if (effectsWanted(settings, currentSpecs[i].pkg)) return i
        }
        return -1
    }

    /** Shows the next ring of a combined wake without turning the screen off in between. */
    private fun advanceSpec(view: RingView, mode: RingDisplayMode) {
        val settings = RingSettings(this)
        val nextIndex = nextWantedSpecIndex(settings)
        if (nextIndex < 0) {
            finishEffectsAndSleep(view)
            return
        }
        currentSpecIndex = nextIndex
        val spec = currentSpecs.getOrNull(currentSpecIndex) ?: return
        currentSourcePackage = spec.pkg
        currentSenderName = spec.sender
        currentBaseColor = spec.color
        currentNotificationColors = spec.colors
        val appSelected = spec.pkg == null || settings.isAppEnabled(spec.pkg)
        val pixelArtRequested = settings.enabled && settings.pixelArtMode != PixelArtMode.OFF && appSelected
        val resolvedPixelArt = if (pixelArtRequested) settings.resolvePixelArtDesign(spec.pkg, spec.sender) else null
        val pixelArtActive = pixelArtRequested && pixelArtHasContent(settings, resolvedPixelArt)
        val pixelArtDesign = if (pixelArtActive) resolvedPixelArt else null
        val ringActive = settings.enabled && appSelected &&
            (settings.pixelArtMode != PixelArtMode.ALONE || !pixelArtActive)
        applySpecAppearance(view, settings, spec, null, resources.displayMetrics, spec.sender,
            pixelArtActive, ringActive, pixelArtDesign)
        overlayShowsPixelArt = pixelArtActive
        refreshOverlayBrightness()
        view.pixelArtCompact = settings.pixelArtCompact
        val blink = settings.blinkConfigFor(mode)
        val blinkOn = if (blink.enabled) blink.onMs else 0L
        val blinkOff = if (blink.enabled) blink.offMs else 0L
        val quality = settings.blinkRenderQuality
        val frameMs = if (quality == BlinkRenderQuality.BALANCED) BALANCED_FRAME_MS else 0L
        val fade = quality != BlinkRenderQuality.BATTERY_SAVER
        if (mode == RingDisplayMode.ALWAYS_ON && nextWantedSpecIndex(settings) < 0) {
            view.startPersistentMotion(blinkOn, blinkOff, frameMs, fade)
        } else {
            view.start(sequenceSlotMs, blinkOn, blinkOff, frameMs, fade)
            handler.postDelayed(displayEndRunnable, sequenceSlotMs)
        }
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
        recordCooldown()
        view.stop()
        view.finishAnimation()
        view.showRingEffect = false
        view.showIcon = false
        view.pixelArtEnabled = false
        view.invalidate()
        endSessionDisplay()
    }

    /** Starts the quiet period for the apps that were just shown (Limited time only). */
    private fun recordCooldown() {
        if (previewActive || activeMode != RingDisplayMode.LIMITED) return
        recordCooldownFor(currentSpecs)
    }

    /** Starts the Limited-mode quiet period for a specific interrupted or completed session. */
    private fun recordCooldownFor(specs: List<OverlaySpec>) {
        val cooldown = RingSettings(this).notificationCooldownSec
        if (cooldown <= 0) return
        val until = SystemClock.elapsedRealtime() + cooldown * 1000L
        specs.forEach { spec -> spec.pkg?.let { cooldownUntil[it] = until } }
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
        cancelPeriodicAlarm()
    }

    private fun hideRing() {
        handler.removeCallbacks(sleepFallbackRunnable)
        sleepingAfterClear = false
        previewActive = false
        removeOverlay(clearBlackSession = true)
    }

    /** Previous overlay, kept underneath until its replacement has drawn. */
    private var retiringView: RingView? = null
    private val retireViewRunnable = Runnable { removeRetiringView() }

    private fun removeRetiringView() {
        handler.removeCallbacks(retireViewRunnable)
        retiringView?.let {
            it.stop()
            runCatching { wm.removeView(it) }
        }
        retiringView = null
    }

    private fun removeOverlay(clearBlackSession: Boolean, handover: Boolean = false) {
        removeRetiringView()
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
        // Keep the current brightness during a seamless overlay handover.
        if (!handover) restoreSystemBrightness()
        if (clearBlackSession) {
            keepBlackScreenSessionCleanup()
        }
    }

    private fun keepBlackScreenSessionCleanup() {
        keepBlackUntilScreenOff = false
        persistentUntilUnlock = false
        activeMode = null
        userWakePending = false
        ignoreNextScreenOn = false
        currentSpecs = emptyList()
        currentSpecIndex = 0
    }

    @Suppress("DEPRECATION")
    private fun acquireWake(timeoutMs: Long, hold: Boolean = false) {
        releaseWake()
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        // Always a full-brightness wake lock: brightness is decided only by the brightness
        // setting applied to the overlay window, never by a dim wake lock.
        wakeLock = powerManager.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "NotchGlow:wake"
        ).also {
            if (hold && timeoutMs <= 0L) it.acquire() else it.acquire(timeoutMs.coerceAtLeast(1000L))
        }
    }

    private fun releaseWake() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    companion object {
        private const val HANDOVER_MS = 350L
        private const val TAG = "NotchGlow"
        private const val PENDING_TTL_MS = 15_000L
        /** Must match the preferences file used by RingSettings. */
        private const val SETTINGS_PREFS_NAME = "notchglow"
        private const val KEY_BRIGHTNESS_BACKUP = "sys_brightness_backup"
        private const val KEY_BRIGHTNESS_MODE_BACKUP = "sys_brightness_mode_backup"
        private const val KEY_BRIGHTNESS_LAST_APPLIED = "sys_brightness_last_applied"
        private const val KEY_BRIGHTNESS_MODE_LAST_APPLIED = "sys_brightness_mode_last_applied"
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
        private const val MERGE_WINDOW_MS = 400L
        private const val MAX_PENDING_REQUESTS = 6
        private const val BALANCED_FRAME_MS = 50L
        private const val ALWAYS_SEQUENCE_SLOT_MS = 3_000L
        private const val PROXIMITY_READ_TIMEOUT_MS = 300L
        /** How long the display stays awake for an unhandled app notification (normal screen). */
        private const val UNHANDLED_WAKE_TIMEOUT_MS = 5_000L
        /** How long to wait for that wake before giving up the normal-screen reservation. */
        private const val NORMAL_SCREEN_CHECK_MS = 2_500L
        /** Re-check interval while the normal lock screen is still showing. */
        private const val NORMAL_SCREEN_RECHECK_MS = 5_000L
        private const val PROXIMITY_MAX_WAIT_MS = 60_000L
        private const val PERIODIC_REQUEST_CODE = 4102
        private const val ACTION_PERIODIC_PULSE = "app.notchglow.action.PERIODIC_PULSE"

        /** An incoming call/alarm needs the real lock screen: drop queued and visible rings. */
        fun yieldToCall() {
            pending = null
            instance?.let { svc -> svc.handler.post {
                svc.cancelPeriodicSchedule()
                svc.hideRing()
            } }
        }

        /** The listener saw an alerting notification from an app NotchGlow does not handle. */
        fun onUnhandledNotification() {
            instance?.let { svc -> svc.handler.post { svc.yieldToNormalLockScreen() } }
        }

        fun dispatch(request: RingRequest) {
            val service = instance
            if (service != null) {
                service.enqueueRequest(request)
            } else {
                pending = request
                Log.w(TAG, "Accessibility service not connected; ring queued")
            }
        }

        /**
         * Restores a brightness/mode borrowed by a ring session, even if the service process was
         * killed before it could restore it itself. Keeps the backup when Android rejects the write
         * so a later call can retry instead of leaving the screen permanently dim.
         */
        fun restoreBorrowedBrightness(context: Context) {
            val prefs = context.getSharedPreferences(SETTINGS_PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.contains(KEY_BRIGHTNESS_BACKUP)) return
            val value = prefs.getInt(KEY_BRIGHTNESS_BACKUP, -1)
            val mode = prefs.getInt(KEY_BRIGHTNESS_MODE_BACKUP, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            val lastAppliedValue = prefs.getInt(KEY_BRIGHTNESS_LAST_APPLIED, -1)
            val lastAppliedMode = prefs.getInt(
                KEY_BRIGHTNESS_MODE_LAST_APPLIED,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            val resolver = context.contentResolver

            // Restore each setting only if it still has the value NotchGlow last wrote. If reading
            // fails, still attempt restoration: leaving a dim display is worse than a best-effort
            // restore. Tracking mode separately also preserves a user's Auto/Manual-only change.
            val currentValue = runCatching {
                Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
            }.getOrNull()
            val currentMode = runCatching {
                Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
            }.getOrNull()
            val restoreValue = currentValue == null || lastAppliedValue < 0 || currentValue == lastAppliedValue
            val restoreMode = currentMode == null || currentMode == lastAppliedMode

            val valueOk = !restoreValue || value < 0 || runCatching {
                Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, value)
            }.getOrDefault(false)
            val modeOk = !restoreMode || runCatching {
                Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, mode)
            }.getOrDefault(false)

            if (valueOk && modeOk) {
                prefs.edit()
                    .remove(KEY_BRIGHTNESS_BACKUP)
                    .remove(KEY_BRIGHTNESS_MODE_BACKUP)
                    .remove(KEY_BRIGHTNESS_LAST_APPLIED)
                    .remove(KEY_BRIGHTNESS_MODE_LAST_APPLIED)
                    .commit()
                Watchdog.cancelBrightnessGuard(context)
            } else {
                Log.w(TAG, "System brightness restore was rejected; keeping the backup for a retry")
            }
        }

        private fun takePending(): RingRequest? {
            val request = pending
            pending = null
            return request?.takeIf { SystemClock.elapsedRealtime() - it.createdAt <= PENDING_TTL_MS }
        }
    }
}

