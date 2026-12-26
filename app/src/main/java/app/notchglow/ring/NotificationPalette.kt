package app.notchglow.ring

import app.notchglow.data.RingSettings

/** One still-posted notification that can contribute its color(s) to a shared ring. */
data class ColorSource(val pkg: String, val sender: String?, val color: Int)

/** Notifications may share a ring only when both the visual effect and the motion match. */
fun RingSettings.ringLook(pkg: String, sender: String?): Pair<RingStyle, RingStyle> {
    val visual = resolveVisualStyle(pkg, sender)
    var motion = resolveMotionStyle(pkg, sender)
    if (motion == RingStyle.SWEEP && !visual.supportsSweep) motion = RingStyle.SOLID
    return visual to motion
}

/**
 * Colors of every active notification that looks like the target one, oldest first.
 * Empty when there is nothing to combine, so the normal contact/app/global rules apply.
 */
fun RingSettings.sharedPalette(pkg: String, sender: String?, sources: List<ColorSource>): List<Int> {
    if (!splitNotificationColors) return emptyList()
    val look = ringLook(pkg, sender)
    if (!look.first.supportsMultiColor) return emptyList()
    val colors = sources.filter { ringLook(it.pkg, it.sender) == look }
        .flatMap { colorsOf(it) }
        .map { it or (0xFF shl 24) }
        .distinct()
        .takeLast(5)
    return if (colors.size > 1) colors else emptyList()
}

/** A source with its own multi-color sections brings all of them; otherwise its single color. */
private fun RingSettings.colorsOf(source: ColorSource): List<Int> {
    val pkg = source.pkg
    val sender = source.sender
    if (!sender.isNullOrBlank()) {
        if (isContactCustomized(pkg, sender) && isContactMultiColorEnabled(pkg, sender)) {
            val count = contactSegmentCount(pkg, sender)
            if (count > 1) return (0 until count).map { contactSegmentColor(pkg, sender, it) }
        }
        if (contactColor(pkg, sender) != null) return listOf(source.color)
    }
    if (isAppMultiColorEnabled(pkg)) {
        val count = appSegmentCount(pkg)
        if (count > 1) return (0 until count).map { appSegmentColor(pkg, it) }
    }
    return listOf(source.color)
}
