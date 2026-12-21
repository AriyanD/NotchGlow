package app.notchglow.ring

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomSceneAnimationTest {
    @Test
    fun parsesHierarchicalCharacterAndGenericAnimatedDetails() {
        val json = """
            {
              "format":"notchglow-scene","version":1,"name":"Test Fish","animated":true,
              "scene":{"objects":[
                {"id":"fish","type":"group","radius":110,
                 "motion":{"path":[[0,-1],[1,0],[0,1],[-1,0]],"pathPeriod":12,"orientToPath":true},
                 "children":[
                   {"id":"body","type":"shape","shape":"path","size":16,
                    "points":[[-1,0],[-0.5,-0.6],[0.6,-0.5],[1,0],[0.6,0.5],[-0.5,0.6]],
                    "fill":"#FF963C","gradient":{"type":"linear","angle":15,"colors":["#FF963C","#FFF0D5"]}},
                   {"id":"tail-joint","type":"group","x":-14,"motion":{"sway":30,"swayPeriod":0.6},
                    "children":[{"id":"tail","type":"shape","shape":"path","size":7,
                     "points":[[0,0],[-1,-1],[-0.8,0],[-1,1]],"fill":"#F47B32"}]}
                 ]},
                {"id":"bubble","type":"shape","shape":"circle","x":58,"y":12,"size":2,
                 "stroke":"#C7F8FF","glow":0.5,"motion":{"bobY":8,"bobPeriod":2.5},
                 "keyframes":[{"at":0,"y":12,"opacity":0.2},{"at":4,"y":-12,"opacity":0.9},{"at":8,"y":12,"opacity":0.2}]}
              ]}
            }
        """.trimIndent()
        val spec = CustomSceneSpec.parse(json)
        assertNotNull(spec)
        assertEquals("Test Fish", spec!!.name)
        assertEquals(2, spec.nodes.size)
        val fish = spec.nodes[0]
        assertEquals(SceneNodeKind.GROUP, fish.kind)
        assertEquals(2, fish.children.size)
        assertEquals(4, fish.motion.path.size)
        assertEquals(2, fish.children[0].gradientColors.size)
        assertEquals("linear", fish.children[0].gradientType)
        assertTrue(fish.motion.orientToPath)
        assertEquals(30f, fish.children[1].motion.swayAngle, 0.001f)
        assertEquals(SceneNodeKind.SHAPE, spec.nodes[1].kind)
        assertEquals(3, spec.nodes[1].keyframes.size)
        assertTrue(spec.extent > 100f)
    }

    @Test
    fun rejectsUnsupportedNodeInsteadOfSilentlyDroppingIt() {
        val json = """
            {"format":"notchglow-scene","version":1,"name":"Bad",
             "scene":{"objects":[{"id":"bad","type":"magic-effect"}]}}
        """.trimIndent()
        assertNull(CustomSceneSpec.parse(json))
    }

    @Test
    fun rejectsMalformedShapePath() {
        val json = """
            {"format":"notchglow-scene","version":1,"name":"Bad",
             "scene":{"objects":[{"id":"shape","type":"shape","shape":"path",
             "size":8,"points":[[0,0],[1,1]]}]}}
        """.trimIndent()
        assertNull(CustomSceneSpec.parse(json))
    }

    @Test
    fun rejectsRemovedSpecializedEnvironmentNodeTypes() {
        for (type in listOf("water", "water_ring", "particles", "emitter")) {
            val json = """{"format":"notchglow-scene","version":1,
                "scene":{"objects":[{"id":"legacy","type":"$type"}]}}"""
            assertNull("Expected $type to be rejected", CustomSceneSpec.parse(json))
        }
    }

    @Test
    fun parsesSmoothTransformKeyframes() {
        val json = """
            {"format":"notchglow-scene","version":1,"duration":6,
             "scene":{"objects":[
               {"id":"character","type":"group",
                "keyframes":[
                  {"at":0,"x":-20,"y":0,"rotation":0,"scale":1,"opacity":1},
                  {"at":3,"x":20,"y":-8,"rotation":45,"scale":1.2,"opacity":0.7},
                  {"at":6,"x":-20,"y":0,"rotation":0,"scale":1,"opacity":1}
                ],
                "children":[{"id":"body","type":"shape","shape":"circle","size":8,"fill":"#FFFFFF"}]}
             ]}}
        """.trimIndent()
        val spec = CustomSceneSpec.parse(json)
        assertNotNull(spec)
        assertEquals(6f, spec!!.duration, 0.001f)
        assertEquals(3, spec.nodes.single().keyframes.size)
        assertEquals(20f, spec.nodes.single().keyframes[1].x!!, 0.001f)
    }

    @Test
    fun rejectsUnorderedKeyframes() {
        val json = """
            {"format":"notchglow-scene","version":1,
             "scene":{"objects":[
               {"id":"character","type":"group",
                "keyframes":[{"at":2,"x":0},{"at":1,"x":5}],
                "children":[{"id":"body","type":"shape","shape":"circle","size":8,"fill":"#FFFFFF"}]}
             ]}}
        """.trimIndent()
        assertNull(CustomSceneSpec.parse(json))
    }
    @Test
    fun acceptsMorphKeyframesWithMatchingPointCounts() {
        val json = """
            {"format":"notchglow-scene","version":1,"duration":4,
             "scene":{"objects":[
               {"id":"shape","type":"shape","shape":"path","size":10,
                "points":[[-1,0],[0,-1],[1,0],[0,1]],
                "keyframes":[
                  {"at":0,"points":[[-1,0],[0,-1],[1,0],[0,1]]},
                  {"at":2,"points":[[-1,0.2],[0,-0.5],[1,0.2],[0,0.7]]},
                  {"at":4,"points":[[-1,0],[0,-1],[1,0],[0,1]]}
                ],
                "fill":"#55AAFF"}
             ]}}
        """.trimIndent()
        val spec = CustomSceneSpec.parse(json)
        assertNotNull(spec)
        assertEquals(4, spec!!.nodes.single().keyframes[1].points!!.size)
    }

    @Test
    fun rejectsMorphKeyframesWithDifferentPointCounts() {
        val json = """
            {"format":"notchglow-scene","version":1,
             "scene":{"objects":[
               {"id":"shape","type":"shape","shape":"path","size":10,
                "points":[[-1,0],[0,-1],[1,0],[0,1]],
                "keyframes":[
                  {"at":0,"points":[[-1,0],[0,-1],[1,0],[0,1]]},
                  {"at":2,"points":[[-1,0],[0,-1],[1,0]]}
                ],
                "fill":"#55AAFF"}
             ]}}
        """.trimIndent()
        assertNull(CustomSceneSpec.parse(json))
    }

    @Test
    fun rootOrbitIsMovedOutsideCameraUsingFullSubjectBoundsAndFacesAlongPathByDefault() {
        val json = """
            {"format":"notchglow-scene","version":1,"scene":{"objects":[
              {"id":"bug","type":"group","radius":17,
               "motion":{"path":[[-1,0],[0,-1],[1,0],[0,1]]},
               "children":[{"id":"body","type":"shape","shape":"ellipse",
                 "width":30,"height":16,"fill":"#FFAA33"}]}
            ]}}
        """.trimIndent()
        val spec = CustomSceneSpec.parse(json)
        assertNotNull(spec)
        val bug = spec!!.nodes.single()
        assertEquals(80f, bug.radius, 0.001f)
        assertTrue(bug.motion.orientToPath)
    }

    @Test
    fun orbitAlwaysUsesTangentFacingAndPaletteIndicesArePreserved() {
        val json = """
            {"format":"notchglow-scene","version":1,"scene":{"objects":[
              {"id":"creature","type":"group","ringIndex":2,"segmentIndex":5,
               "motion":{"path":[[-1,0],[0,-1],[1,0],[0,1]],"orientToPath":false},
               "children":[{"id":"body","type":"shape","shape":"ellipse",
                 "width":20,"height":12,"fill":"#FFAA33"}]}
            ]}}
        """.trimIndent()
        val spec = CustomSceneSpec.parse(json)
        assertNotNull(spec)
        val creature = spec!!.nodes.single()
        assertEquals(2, creature.ringIndex)
        assertEquals(5, creature.segmentIndex)
        assertTrue(creature.motion.orientToPath)
        assertTrue(creature.radius >= 60f)
    }

    @Test
    fun customScenesExposeNestedAndMulticolorSettings() {
        assertTrue(RingStyle.CUSTOM_1.supportsNestedRings)
        assertTrue(RingStyle.CUSTOM_1.supportsMultiColor)
    }

    @Test
    fun rejectsOutOfRangePaletteIndices() {
        val badRing = """{"format":"notchglow-scene","version":1,"scene":{"objects":[
            {"id":"ring","type":"shape","shape":"circle","size":8,"fill":"#FFFFFF","ringIndex":4}]}}"""
        val badSegment = """{"format":"notchglow-scene","version":1,"scene":{"objects":[
            {"id":"segment","type":"shape","shape":"circle","size":8,"fill":"#FFFFFF","segmentIndex":8}]}}"""
        assertNull(CustomSceneSpec.parse(badRing))
        assertNull(CustomSceneSpec.parse(badSegment))
    }

    @Test
    fun rejectsGeometricNamesAsNodeTypesAndAcceptsCanonicalShapeTypes() {
        for (invalidType in listOf("circle", "star", "ellipse", "rectangle")) {
            val invalid = """{"format":"notchglow-scene","version":1,"scene":{"objects":[
                {"id":"bad","type":"$invalidType","size":8,"fill":"#FFFFFF"}]}}"""
            assertNull("Geometric name $invalidType must not be used as node type",
                CustomSceneSpec.parse(invalid))
        }

        val valid = """{"format":"notchglow-scene","version":1,"scene":{"objects":[
            {"id":"disc","type":"shape","shape":"circle","size":8,"fill":"#FFFFFF"},
            {"id":"spark","type":"shape","shape":"star","size":8,"sides":4,"fill":"#FFD700"}
        ]}}"""
        val spec = CustomSceneSpec.parse(valid)
        assertNotNull(spec)
        assertEquals(2, spec!!.nodes.size)
        assertEquals(SceneShape.CIRCLE, spec.nodes[0].shape)
        assertEquals(SceneShape.STAR, spec.nodes[1].shape)
    }

    @Test
    fun readsMotionPropertiesOnlyFromTheNestedMotionObject() {
        val misplaced = """{"format":"notchglow-scene","version":1,"scene":{"objects":[
            {"id":"spark","type":"shape","shape":"star","size":8,"fill":"#FFFFFF","rotateSpeed":60}
        ]}}"""
        val nested = """{"format":"notchglow-scene","version":1,"scene":{"objects":[
            {"id":"spark","type":"shape","shape":"star","size":8,"fill":"#FFFFFF",
             "motion":{"rotateSpeed":60}}
        ]}}"""
        val misplacedSpec = CustomSceneSpec.parse(misplaced)
        val nestedSpec = CustomSceneSpec.parse(nested)
        assertNotNull(misplacedSpec)
        assertNotNull(nestedSpec)
        assertEquals(0f, misplacedSpec!!.nodes.single().motion.rotateSpeed, 0.001f)
        assertEquals(60f, nestedSpec!!.nodes.single().motion.rotateSpeed, 0.001f)
    }

}
