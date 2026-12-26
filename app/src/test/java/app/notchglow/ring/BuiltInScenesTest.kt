package app.notchglow.ring

import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File

class BuiltInScenesTest {
    @Test
    fun bundledScenesPassTheParser() {
        for (name in listOf("water_waves", "liquid", "volcano", "crystal")) {
            val json = File("src/main/assets/scenes/$name.json").readText()
            assertNotNull(name, CustomSceneSpec.parse(json))
        }
    }
}
