package app.pbbls.android.core.common.stones

import app.pbbls.android.core.common.UuidHash
import app.pbbls.android.core.common.stones.StoneFamily.ANGER
import app.pbbls.android.core.common.stones.StoneFamily.FEAR
import app.pbbls.android.core.common.stones.StoneFamily.JOY
import app.pbbls.android.core.common.stones.StoneFamily.PEACE
import app.pbbls.android.core.common.stones.StoneFamily.PRIDE
import app.pbbls.android.core.common.stones.StoneFamily.SADNESS
import app.pbbls.android.core.common.stones.StoneFamily.SHAME
import app.pbbls.android.core.common.stones.StoneIntensity.LARGE
import app.pbbls.android.core.common.stones.StoneIntensity.MEDIUM
import app.pbbls.android.core.common.stones.StoneIntensity.SMALL
import app.pbbls.android.core.common.stones.StonePolarity.HIGHLIGHT
import app.pbbls.android.core.common.stones.StonePolarity.LOWLIGHT
import app.pbbls.android.core.common.stones.StonePolarity.NEUTRAL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The 66 reference stones, and the cases of `stone-for.test.ts` and `rule.test.ts` in `packages/stones/src`. */
class StoneInputsTest {
    private val id = "0f8fad5b-d9cb-469f-a165-70867728950e"

    private fun stone(
        positiveness: Int = 1,
        intensity: Int = 2,
        families: List<String> = listOf("joy"),
        strokes: List<SignStroke> = listOf(SignStroke("M10,10 L90,90", 6.0)),
        displayed: Int = 44,
    ) = stoneFor(StoneInputs(positiveness, intensity, families, strokes, id, displayed))

    // The golden set

    @Test
    fun `the 66 reference stones have the engine's material, seed, class and emotions`() {
        assertEquals(66, GoldenStones.stones.size)
        GoldenStones.stones.forEachIndexed { i, golden ->
            val (input, expected) = golden.input to golden.expect
            val stone = stoneFor(input.toStoneInputs())
            assertEquals("stone $i material", expected.material, stone.material.id)
            assertEquals("stone $i seed", expected.seed, stone.spec.seed)
            assertEquals("stone $i px", expected.px, stone.px)
            assertEquals("stone $i emotions", expected.emotions, stone.spec.emotions.map { it.slug })
            assertEquals("stone $i sign", input.sign?.let { GoldenStones.signs.getValue(it).key }, stone.spec.sign?.key)
        }
    }

    // stone-for.ts

    @Test
    fun `families are in the order the shaders index them in`() {
        assertEquals(StoneData.FAMILIES, StoneFamily.entries.map { it.slug })
    }

    @Test
    fun `the shape comes from positiveness and the size from intensity`() {
        assertEquals(listOf(LOWLIGHT, NEUTRAL, HIGHLIGHT), listOf(-1, 0, 1).map { stone(positiveness = it).spec.polarity })
        assertEquals(listOf(SMALL, MEDIUM, LARGE), listOf(1, 2, 3).map { stone(intensity = it).spec.size })
    }

    @Test
    fun `the material comes from the families, the main one first`() {
        assertEquals(StoneMaterial.STARRY_OPAL, stone().material)
        val mixed = stone(families = listOf("sadness", "joy"))
        assertEquals(StoneMaterial.ONYX, mixed.material)
        assertEquals(listOf(SADNESS, JOY), mixed.spec.emotions)
    }

    @Test
    fun `two at most, no double, unknown left out, and grey with none left`() {
        assertEquals(listOf(JOY), emotionsOf(listOf("joy", "joy")))
        assertEquals(listOf(JOY, FEAR), emotionsOf(listOf("joy", "joy", "fear", "peace")))
        assertEquals(listOf(JOY), emotionsOf(listOf("wonder", "joy")))
        assertEquals(listOf(SHAME), emotionsOf(listOf("wonder")))
        assertEquals(listOf(SHAME), emotionsOf(emptyList()))
    }

    @Test
    fun `engraves the strokes, or nothing`() {
        val sign = stone().spec.sign
        assertNotNull(sign)
        assertEquals(160.0, sign!!.width, 0.0)
        assertEquals(160.0, sign.height, 0.0)
        assertNull(stone(strokes = emptyList()).spec.sign)
        assertNull(stone(strokes = listOf(SignStroke("?", 6.0))).spec.sign)
    }

    @Test
    fun `the draw is the engine's FNV-1a`() {
        // The published test values.
        assertEquals(0x811c9dc5L, UuidHash.fnv1a(""))
        assertEquals(0xe40c292cL, UuidHash.fnv1a("a"))
        assertEquals(0xbf9cf968L, UuidHash.fnv1a("foobar"))
    }

    @Test
    fun `the seed does not depend on the case of the id`() {
        assertEquals(seedOfPebble(id), seedOfPebble(id.uppercase()))
    }

    @Test
    fun `seeds stay where the layouts are exact, and rarely repeat`() {
        val seeds = List(5000) { seedOfPebble("${UuidHash.fnv1a("$it").toString(16)}-0000-4000-8000-$it") }
        assertTrue(seeds.all { it in 1..99999 })
        assertTrue(5000 - seeds.toSet().size < 180)
    }

    @Test
    fun `the detail class changes after 40 and 140`() {
        assertEquals(listOf(44, 44, 96, 96, 96, 240, 240), listOf(12, 40, 41, 60, 140, 141, 400).map(::detailClass))
        assertEquals(96, stone(displayed = 52).px)
    }

    // rule.ts

    @Test
    fun `reads only bright, mixed and only heavy feelings`() {
        assertEquals(Mix.BRIGHT, mixOf(listOf(JOY, PRIDE, PEACE)))
        assertEquals(Mix.MIXED, mixOf(listOf(JOY, FEAR)))
        assertEquals(Mix.HEAVY, mixOf(listOf(ANGER, SHAME)))
    }

    @Test
    fun `fills the nine cells`() {
        val mixes = listOf(listOf(JOY, PRIDE), listOf(JOY, SADNESS), listOf(FEAR, SADNESS))
        val cells = listOf(HIGHLIGHT, NEUTRAL, LOWLIGHT).map { polarity -> mixes.map { materialFor(polarity, MEDIUM, it).id } }
        assertEquals(
            listOf(
                listOf("starry-opal", "onyx", "malachite"),
                listOf("veined-pebble", "nicolo", "malachite"),
                listOf("night-opal", "mended-basalt", "labradorite"),
            ),
            cells,
        )
    }

    @Test
    fun `cracks hot only for a very strong hard moment with anger and no bright feeling`() {
        assertEquals(StoneMaterial.HOT_CRACK, materialFor(LOWLIGHT, LARGE, listOf(SADNESS, ANGER)))
        assertEquals(StoneMaterial.LABRADORITE, materialFor(LOWLIGHT, MEDIUM, listOf(SADNESS, ANGER)))
        assertEquals(StoneMaterial.LABRADORITE, materialFor(LOWLIGHT, LARGE, listOf(SADNESS, SHAME)))
        assertEquals(StoneMaterial.MENDED_BASALT, materialFor(LOWLIGHT, LARGE, listOf(ANGER, JOY)))
        assertEquals(StoneMaterial.MALACHITE, materialFor(NEUTRAL, LARGE, listOf(SADNESS, ANGER)))
    }
}
