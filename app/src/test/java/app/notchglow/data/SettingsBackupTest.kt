package app.notchglow.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsBackupTest {
    @Test
    fun roundTripsPixelArtGalleryAndAssignments() {
        val design = "1700000000000~TXVsdGljb2xvcg~2~2~-65536,0,0,-16711936"
        val preferences = mapOf<String, Any>(
            "pixel_art_designs" to design,
            "pixel_art_selected_design" to "1700000000000",
            "pixel_art_default_design" to "1700000000000",
            "pixel_art_colors" to "-65536,0,0,-16711936",
            "pixel_art_rows" to 2,
            "pixel_art_columns" to 2,
            "pixel_art_mode" to "ALONE",
            "pixel_app_design_com.example.chat" to "1700000000000",
            "pixel_contact_design_com.example.chat_YWxpY2U" to "1700000000000",
            "contact_names_com.example.chat" to setOf("Alice", "Bob"),
            "ring_display_mode" to "LIMITED",
            "enabled" to true,
            "thickness_dp" to 3.5f,
            "notification_cooldown_sec" to 30,
            "some_long" to 1234567890123L,
            "sys_brightness_backup" to 128,
            "sys_brightness_mode_backup" to 1
        )
        val restored = SettingsBackup.decode(SettingsBackup.encode(preferences))
        assertNotNull(restored)
        restored!!
        assertEquals(design, restored["pixel_art_designs"])
        assertEquals("1700000000000", restored["pixel_art_selected_design"])
        assertEquals("1700000000000", restored["pixel_art_default_design"])
        assertEquals("-65536,0,0,-16711936", restored["pixel_art_colors"])
        assertEquals("1700000000000", restored["pixel_app_design_com.example.chat"])
        assertEquals("1700000000000", restored["pixel_contact_design_com.example.chat_YWxpY2U"])
        assertEquals(setOf("Alice", "Bob"), restored["contact_names_com.example.chat"])
        assertEquals(3.5f, restored["thickness_dp"] as Float, 0.0001f)
        assertEquals(1234567890123L, restored["some_long"])
        assertEquals(true, restored["enabled"])
        assertFalse(restored.containsKey("sys_brightness_backup"))
        assertFalse(restored.containsKey("sys_brightness_mode_backup"))
    }

    @Test
    fun rejectsInvalidOrUnsupportedDocuments() {
        assertNull(SettingsBackup.decode("not json"))
        assertNull(SettingsBackup.decode("""{"format":"other","version":1,"preferences":{}}"""))
        assertNull(SettingsBackup.decode("""{"format":"notchglow-settings-backup","version":2,"preferences":{}}"""))
        assertNull(SettingsBackup.decode("""{"format":"notchglow-settings-backup","version":1,"preferences":{"x":{"type":"unknown"}}}"""))
    }
}
