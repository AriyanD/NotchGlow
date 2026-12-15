package app.notchglow.ring

import android.app.Activity
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.drawable.toBitmap
import app.notchglow.data.RingSettings

/**
 * Settings preview used while the Accessibility service is NOT enabled.
 *
 * It draws the very same [RingView], configured exactly like the live preview of
 * RingAccessibilityService, but inside this app's own window instead of a system overlay,
 * so it needs no permission. The view covers the whole window (which the activity lays out
 * edge-to-edge, under the cutout), so the ring appears at the same screen position as the
 * live overlay. It is not touchable, so taps pass through to the settings underneath.
 */
class InAppRingPreview(private val activity: Activity) {
    private var view: RingView? = null

    /** Show the preview, or refresh it if it is already showing. */
    fun show(color: Int, forPackage: String? = null) {
        val settings = RingSettings(activity)
        view?.let {
            configure(it, settings, color, forPackage)
            return
        }
        val created = RingView(activity).apply {
            setBackgroundColor(Color.TRANSPARENT)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            // Same as the live preview: ring only, Pixel Art is never part of the preview.
            pixelArtEnabled = false
            showRingEffect = true
            configure(this, settings, color, forPackage)
        }
        activity.addContentView(
            created,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        view = created
        created.setPreview()
    }

    fun hide() {
        val current = view ?: return
        view = null
        current.stop()
        (current.parent as? ViewGroup)?.removeView(current)
    }

    /** Freeze/unfreeze the animation (the settings list pauses it while scrolling). */
    fun setPaused(paused: Boolean) {
        view?.animationPaused = paused
    }

    private fun configure(target: RingView, settings: RingSettings, color: Int, forPackage: String? = null) {
        val dm = activity.resources.displayMetrics
        // NotchGlow's own package means "global settings"; another package imitates that app's rules.
        val pkg = forPackage ?: activity.packageName
        target.ringColor = color or (0xFF shl 24)
        target.motionStyle = settings.resolveMotionStyle(pkg, null)
        target.visualStyle = settings.resolveVisualStyle(pkg, null)
        target.thicknessPx = settings.resolveThicknessDp(pkg) * dm.density
        target.gapPx = settings.gapDp * dm.density
        configureRingAppearance(target, settings, pkg, null, color, emptyList())
        target.showIcon = settings.showAppIcon
        if (!settings.showAppIcon) {
            target.appIcon = null
        } else if (target.appIcon == null) {
            target.appIcon = runCatching {
                activity.packageManager.getApplicationIcon(activity.packageName).toBitmap(96, 96)
            }.getOrNull()
        }
        target.manualCenterX = dm.widthPixels * settings.manualXFraction
        target.manualCenterY = settings.manualYDp * dm.density
        target.manualRadiusPx = settings.resolveRadiusDp(pkg) * dm.density
        target.requestApplyInsets()
        target.invalidate()
    }
}
