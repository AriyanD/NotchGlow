package app.notchglow.ring

enum class RingStyle {
    SOLID, PULSE, SWEEP,
    NEON, LED, SOFT, TUNGSTEN, ELECTRIC, CRYSTAL,
    FROSTED, LIQUID,
    // Animated themes (artwork-style effects around the camera).
    GALAXY, FIRE, HEARTS, POOP, AQUARIUM, VINES, BLACK_HOLE, JELLYFISH,
    LIGHTNING, SPIDER_WEB,
    // Legacy values retained only to decode old saved preferences during migration.
    GLASS, FROSTED_GLASS, PRISM;

    companion object {
        /** Styles offered (and accepted from saved preferences) as the "visual effect". */
        val visualStyles: List<RingStyle> =
            listOf(
                LED, NEON, SOFT, TUNGSTEN, ELECTRIC, CRYSTAL, FROSTED, LIQUID,
                GALAXY, FIRE, HEARTS, POOP, AQUARIUM, VINES, BLACK_HOLE, JELLYFISH,
                LIGHTNING, SPIDER_WEB
            )

        /** Themes that draw their own artwork and manage their own palette and motion. */
        val themedStyles: Set<RingStyle> =
            setOf(GALAXY, FIRE, HEARTS, POOP, AQUARIUM, VINES, BLACK_HOLE, JELLYFISH, LIGHTNING, SPIDER_WEB)

        /** Themes with a fixed palette: the ring color setting does not apply to them. */
        val fixedPaletteStyles: Set<RingStyle> = setOf(POOP, AQUARIUM, BLACK_HOLE)
    }
}
