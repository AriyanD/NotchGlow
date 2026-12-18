package app.notchglow.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetPixelArtTest {
    @Test
    fun hasTwentyFourSquareDesigns() {
        assertEquals(24, PresetPixelArt.designs.size)
        PresetPixelArt.designs.forEach {
            assertTrue("${it.name} has an unexpected size", it.rows in listOf(30, 40, 60))
            assertEquals(it.rows, it.columns)
            assertEquals(it.rows * it.columns, it.colors.size)
            assertTrue("${it.name} has no lit pixels", it.colors.any { c -> c != 0 })
        }
    }

    @Test
    fun namesAndIdsAreUniqueAndRecognisedAsPresets() {
        assertEquals(24, PresetPixelArt.designs.map { it.id }.toSet().size)
        assertEquals(24, PresetPixelArt.designs.map { it.name.lowercase() }.toSet().size)
        PresetPixelArt.designs.forEach {
            assertTrue(PresetPixelArt.isPreset(it.id))
            assertEquals(it, PresetPixelArt.byId(it.id))
            assertTrue(PresetPixelArt.isPresetName(" ${it.name.uppercase()} "))
        }
        assertFalse(PresetPixelArt.isPreset("1700000000000"))
        assertFalse(PresetPixelArt.isPresetName("My own design"))
    }
}
