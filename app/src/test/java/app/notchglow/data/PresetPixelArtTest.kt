package app.notchglow.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetPixelArtTest {
    @Test
    fun hasSixteenTwentyByTwentyDesigns() {
        assertEquals(16, PresetPixelArt.designs.size)
        PresetPixelArt.designs.forEach {
            assertEquals(20, it.rows)
            assertEquals(20, it.columns)
            assertEquals(400, it.colors.size)
            assertTrue("${it.name} has no lit pixels", it.colors.any { c -> c != 0 })
        }
    }

    @Test
    fun namesAndIdsAreUniqueAndRecognisedAsPresets() {
        assertEquals(16, PresetPixelArt.designs.map { it.id }.toSet().size)
        assertEquals(16, PresetPixelArt.designs.map { it.name.lowercase() }.toSet().size)
        PresetPixelArt.designs.forEach {
            assertTrue(PresetPixelArt.isPreset(it.id))
            assertEquals(it, PresetPixelArt.byId(it.id))
            assertTrue(PresetPixelArt.isPresetName(" ${it.name.uppercase()} "))
        }
        assertFalse(PresetPixelArt.isPreset("1700000000000"))
        assertFalse(PresetPixelArt.isPresetName("My own design"))
    }
}
