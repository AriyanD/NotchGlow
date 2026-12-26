package app.notchglow.ring

enum class RingStyle {
    SOLID, PULSE, SWEEP,
    NEON, LED, SOFT, TUNGSTEN, CRYSTAL,
    FROSTED, LIQUID,
    // Animated themes (artwork-style effects around the camera).
    GALAXY, FIRE, HEARTS, POOP, AQUARIUM, VINES, BLACK_HOLE, JELLYFISH,
    LIGHTNING, SPIDER_WEB, WAVES, VOLCANO,
    // Slots for animations the user adds from an AI-made JSON file ("Add new animations").
    // Each slot is bound to one stored animation; see RingSettings.addCustomAnimation.
    CUSTOM_1, CUSTOM_2, CUSTOM_3, CUSTOM_4, CUSTOM_5, CUSTOM_6,
    CUSTOM_7, CUSTOM_8, CUSTOM_9, CUSTOM_10, CUSTOM_11, CUSTOM_12,
    // Legacy values retained only to decode old saved preferences during migration.
    GLASS, FROSTED_GLASS, PRISM;

    val supportsMultiColor: Boolean
        get() = this in setOf(SOLID, PULSE, SWEEP, NEON, LED, SOFT, TUNGSTEN, FROSTED,
            AQUARIUM, VINES, FIRE, JELLYFISH, LIGHTNING, SPIDER_WEB) || this in sceneStyles || this in customSlots

    /**
     * Whether the "Ring thickness" setting changes this effect. Animated themes draw fixed artwork
     * that scales with the cutout radius only; Galaxy is the exception (thickness moves its orbits).
     */
    val supportsThickness: Boolean
        get() = this !in themedStyles || this == GALAXY

    val supportsNestedRings: Boolean
        get() = this !in themedStyles || this == GALAXY || this == HEARTS ||
            this in sceneStyles || this in customSlots

    /**
     * Whether the "Sweep" motion effect has a visible effect on this visual style. Styles that
     * ignore it must disable the Sweep button instead of pretending to run it.
     */
    val supportsSweep: Boolean
        get() = this in setOf(LED, NEON, SOFT, TUNGSTEN, CRYSTAL, FROSTED,
            FIRE, LIGHTNING)

    companion object {
        /** Slots that hold user-added (AI-made) animations. */
        val customSlots: List<RingStyle> =
            listOf(CUSTOM_1, CUSTOM_2, CUSTOM_3, CUSTOM_4, CUSTOM_5, CUSTOM_6,
                CUSTOM_7, CUSTOM_8, CUSTOM_9, CUSTOM_10, CUSTOM_11, CUSTOM_12)

        /** The built-in styles shown in the fixed "Visual effects" grid. */
        val builtinVisualStyles: List<RingStyle> =
            listOf(
                LED, NEON, TUNGSTEN, SOFT, FROSTED,
                LIGHTNING, WAVES, JELLYFISH, AQUARIUM, LIQUID, VINES, SPIDER_WEB,
                GALAXY, BLACK_HOLE, VOLCANO, FIRE, CRYSTAL, HEARTS, POOP
            )

        /** Styles offered (and accepted from saved preferences) as the "visual effect". */
        val visualStyles: List<RingStyle> = builtinVisualStyles + customSlots

        /** Built-in animations stored as scene JSON files under assets/scenes. */
        val sceneStyles: Set<RingStyle> = setOf(WAVES, LIQUID, VOLCANO, CRYSTAL)

        /** Themes that draw their own artwork and manage their own palette and motion. */
        val themedStyles: Set<RingStyle> =
            setOf(GALAXY, FIRE, HEARTS, POOP, AQUARIUM, VINES, BLACK_HOLE, JELLYFISH, LIGHTNING, SPIDER_WEB) +
                sceneStyles + customSlots

        /** Themes with a fixed palette: the ring color setting does not apply to them. */
        val fixedPaletteStyles: Set<RingStyle> = setOf(POOP, BLACK_HOLE)
    }
}
