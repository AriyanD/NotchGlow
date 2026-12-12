package app.notchglow.ring

import app.notchglow.data.RingSettings

/** Contact color > per-app options > global options. */
fun configureRingAppearance(
    view: RingView,
    settings: RingSettings,
    sourcePackage: String?,
    senderName: String?,
    notificationColor: Int,
    notificationColors: List<Int>
) {
    val pkg = sourcePackage
    val contactColor = if (pkg != null && !senderName.isNullOrBlank()) settings.contactColor(pkg, senderName) else null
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
        settings.splitNotificationColors && !hasAppOverride && notificationColors.size in 2..5 -> {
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

    val effectiveStyle = settings.resolveVisualStyle(pkg, senderName)
    if (!effectiveStyle.supportsMultiColor) {
        view.segmentCount = 1
        view.segmentColors = emptyList()
        view.blendSegments = false
    }
    val nestedCount = if (appNestedRings && pkg != null) settings.appNestedRingCount(pkg) else settings.nestedRingCount
    val supportedNestedCount = if (effectiveStyle.supportsNestedRings) nestedCount else 1
    view.nestedColors = if (supportedNestedCount > 1) {
        when {
            contactColor != null -> List(supportedNestedCount) { contactColor }
            appNestedRings && pkg != null -> (0 until supportedNestedCount).map { settings.appNestedColor(pkg, it) }
            appColor != null -> List(supportedNestedCount) { appColor }
            else -> (0 until supportedNestedCount).map { settings.nestedColor(it) }
        }
    } else emptyList()
}
