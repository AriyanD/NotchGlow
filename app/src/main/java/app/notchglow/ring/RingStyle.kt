package app.notchglow.ring

enum class RingStyle {
    SOLID, PULSE, SWEEP,
    NEON, LED, SOFT, TUNGSTEN, ELECTRIC, CRYSTAL,
    FROSTED, LIQUID,
    // Animated themes (artwork-style effects around the camera).
    GALAXY, FIRE, HEARTS, POOP,
    // Legacy values retained only to decode old saved preferences during migration.
    GLASS, FROSTED_GLASS, PRISM;

    companion object {
        /** Styles offered (and accepted from saved preferences) as the "visual effect". */
        val visualStyles: List<RingStyle> =
            listOf(LED, NEON, SOFT, TUNGSTEN, ELECTRIC, CRYSTAL, FROSTED, LIQUID, GALAXY, FIRE, HEARTS, POOP)

        /** Themes that draw their own artwork and manage their own palette and motion. */
        val themedStyles: Set<RingStyle> = setOf(GALAXY, FIRE, HEARTS, POOP)
    }
}
