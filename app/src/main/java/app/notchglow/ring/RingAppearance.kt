package app.notchglow.ring

import app.notchglow.data.RingSettings

/** Unsaved contact edits passed to the settings preview while a contact is being configured. */
data class ContactPreviewDraft(
    val customized: Boolean,
    val color: Int,
    val motionStyle: RingStyle,
    val visualStyle: RingStyle,
    val multiColorEnabled: Boolean,
    val segmentCount: Int,
    val blendSegments: Boolean,
    val segmentColors: List<Int>,
    val nestedRingsEnabled: Boolean,
    val nestedRingCount: Int,
    val nestedColors: List<Int>,
    val sizeEnabled: Boolean,
    val thicknessDp: Float,
    val radiusDp: Float
)

/** Contact options > app options > global options. */
fun configureRingAppearance(
    view: RingView,
    settings: RingSettings,
    sourcePackage: String?,
    senderName: String?,
    notificationColor: Int,
    notificationColors: List<Int>,
    contactDraft: ContactPreviewDraft? = null
) {
    val pkg = sourcePackage
    val hasSender = pkg != null && !senderName.isNullOrBlank()
    val draft = contactDraft
    val contactCustomized = if (draft != null) draft.customized
        else hasSender && settings.isContactCustomized(pkg!!, senderName!!)
    val contactColor = if (draft != null) draft.color
        else if (hasSender) settings.contactColor(pkg!!, senderName!!) else null
    val contactMultiColor = if (draft != null) draft.customized && draft.multiColorEnabled
        else contactCustomized && settings.isContactMultiColorEnabled(pkg!!, senderName!!)
    val contactNestedRings = if (draft != null) draft.customized && draft.nestedRingsEnabled
        else contactCustomized && settings.isContactNestedRingsEnabled(pkg!!, senderName!!)
    val appColor = pkg?.let(settings::appColor)
    val appMultiColor = pkg?.let(settings::isAppMultiColorEnabled) == true
    val appNestedRings = pkg?.let(settings::isAppNestedRingsEnabled) == true
    val hasAppOverride = pkg?.let(settings::hasAppAppearanceOverride) == true

    val baseColor = contactColor ?: appColor ?: notificationColor
    view.ringColor = baseColor or (0xFF shl 24)
    // Keep natural theme palettes unless a user-selected contact, app or default color applies.
    view.customColor = contactColor != null || appColor != null ||
        (settings.hasCustomDefaultColor() && notificationColor == settings.defaultColor)

    when {
        contactMultiColor && hasSender -> {
            val count = if (draft != null) draft.segmentCount else settings.contactSegmentCount(pkg!!, senderName!!)
            view.segmentCount = count
            view.segmentColors = if (count > 1) (0 until count).map {
                if (draft != null) draft.segmentColors.getOrElse(it) { 0 }
                else settings.contactSegmentColor(pkg, senderName!!, it)
            } else emptyList()
            view.blendSegments = count > 1 &&
                (if (draft != null) draft.blendSegments else settings.contactBlendSegments(pkg, senderName!!))
        }
        contactColor != null -> {
            view.segmentCount = 1
            view.segmentColors = emptyList()
            view.blendSegments = false
        }
        appMultiColor && pkg != null -> {
            val count = settings.appSegmentCount(pkg)
            view.segmentCount = count
            view.segmentColors = if (count > 1) (0 until count).map { settings.appSegmentColor(pkg, it) } else emptyList()
            view.blendSegments = count > 1 && settings.appBlendSegments(pkg)
        }
        appColor != null -> {
            view.segmentCount = 1
            view.segmentColors = emptyList()
            view.blendSegments = false
        }
        settings.splitNotificationColors && !hasAppOverride && !contactCustomized && notificationColors.size in 2..5 -> {
            view.segmentCount = notificationColors.size
            view.segmentColors = notificationColors.take(5)
            view.blendSegments = false
        }
        else -> {
            view.segmentCount = settings.segmentCount
            view.segmentColors = if (settings.segmentCount > 1) (0 until settings.segmentCount).map { settings.segmentColor(it) } else emptyList()
            view.blendSegments = settings.blendSegments
        }
    }

    val effectiveStyle = if (draft != null) {
        if (draft.customized) draft.visualStyle else pkg?.let { settings.effectiveAppVisualStyle(it) } ?: settings.visualStyle
    } else settings.resolveVisualStyle(pkg, senderName)
    if (!effectiveStyle.supportsMultiColor) {
        view.segmentCount = 1
        view.segmentColors = emptyList()
        view.blendSegments = false
    }
    if (view.motionStyle == RingStyle.SWEEP && !effectiveStyle.supportsSweep) {
        view.motionStyle = RingStyle.SOLID
    }
    val nestedCount = when {
        contactNestedRings && hasSender -> if (draft != null) draft.nestedRingCount
            else settings.contactNestedRingCount(pkg!!, senderName!!)
        appNestedRings && pkg != null -> settings.appNestedRingCount(pkg)
        else -> settings.nestedRingCount
    }
    val supportedNestedCount = if (effectiveStyle.supportsNestedRings) nestedCount else 1
    view.nestedColors = if (supportedNestedCount > 1) {
        when {
            contactNestedRings && hasSender -> (0 until supportedNestedCount).map {
                if (draft != null) draft.nestedColors.getOrElse(it) { contactColor ?: 0 }
                else settings.contactNestedColor(pkg!!, senderName!!, it)
            }
            contactColor != null -> List(supportedNestedCount) { contactColor }
            appNestedRings && pkg != null -> (0 until supportedNestedCount).map { settings.appNestedColor(pkg, it) }
            appColor != null -> List(supportedNestedCount) { appColor }
            else -> (0 until supportedNestedCount).map { settings.nestedColor(it) }
        }
    } else emptyList()
}
