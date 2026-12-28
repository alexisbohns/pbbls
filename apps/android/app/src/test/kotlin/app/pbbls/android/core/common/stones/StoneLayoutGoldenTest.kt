package app.pbbls.android.core.common.stones

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs

/** The stones of `packages/stones/golden/stones.json`. A number off means the port moved, never the number. */
class StoneLayoutGoldenTest {
    private val layouts = StoneLayouts(StoneFields(::stoneAsset))

    @Test
    fun `starry opal`() = assertStones(StoneMaterial.STARRY_OPAL, 8)

    @Test
    fun onyx() = assertStones(StoneMaterial.ONYX, 5)

    @Test
    fun malachite() = assertStones(StoneMaterial.MALACHITE, 10)

    @Test
    fun nicolo() = assertStones(StoneMaterial.NICOLO, 6)

    @Test
    fun `night opal`() = assertStones(StoneMaterial.NIGHT_OPAL, 6)

    @Test
    fun `veined pebble`() = assertStones(StoneMaterial.VEINED_PEBBLE, 10)

    @Test
    fun `mended basalt`() = assertStones(StoneMaterial.MENDED_BASALT, 5)

    @Test
    fun labradorite() = assertStones(StoneMaterial.LABRADORITE, 7)

    @Test
    fun `hot crack`() = assertStones(StoneMaterial.HOT_CRACK, 9)

    @Test
    fun `every material is held at the three sizes of layout`() {
        assertEquals(66, GoldenStones.stones.size)
        val seen = GoldenStones.stones.map { it.expect.material to it.expect.px }.toSet()
        val wanted = StoneMaterial.entries.flatMap { material -> listOf(44, 96, 240).map { material.id to it } }.toSet()
        assertEquals(wanted, seen)
    }

    @Test
    fun `the tones of every family`() {
        val golden = GoldenStones.stones.first { it.expect.material == StoneMaterial.NICOLO.id }
        val stone = stoneFor(golden.input.toStoneInputs())
        val found = stoneUniforms(stone, layouts.of(stone)).uFam.toList()
        assertEquals(emptyList<String>(), differences("/uFam", GoldenStones.uFam, found))
    }

    @Test
    fun `an emotion's tones are its family's, the last one repeated`() {
        for (golden in GoldenStones.stones) {
            val stone = stoneFor(golden.input.toStoneInputs())
            val emotions = golden.expect.emotions
            val expected =
                List(3) { slot -> StoneData.FAMILIES.indexOf(emotions[minOf(slot, emotions.size - 1)]) }
                    .flatMap { family -> GoldenStones.uFam.subList(family * TONES, (family + 1) * TONES) }
            val found = stoneUniforms(stone, layouts.of(stone))
            assertEquals(emptyList<String>(), differences("/uPal", expected, found.uPal.toList()))
            assertEquals("$emotions", if (golden.input.sign == null) 0.0 else 1.0, found.uGlyph, 0.0)
        }
    }

    /** The branches the reference stones miss, on stones and signs chosen to reach them. */
    @Test
    fun `the seats and planes no reference stone reaches`() {
        assertEquals(25, EngineNumbers.layouts.size)
        val wrong =
            EngineNumbers.layouts.flatMap { engine ->
                val stone = engine.toStone()
                val layout = layouts.of(stone)
                differences(engine.reaches, engine.expect, stoneUniforms(stone, layout), layout)
            }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test
    fun `a memory lets go of what was used the longest ago`() {
        val memory = Memory<Int, String>(2)
        memory.remember(1) { "one" }
        memory.remember(2) { "two" }
        assertEquals("one", memory.remember(1) { "again" })
        memory.remember(3) { "three" }
        assertEquals("one", memory.remember(1) { "again" })
        assertEquals("again", memory.remember(2) { "again" })
    }

    private fun assertStones(
        material: StoneMaterial,
        count: Int,
    ) {
        val stones = GoldenStones.stones.withIndex().filter { (_, stone) -> stone.expect.material == material.id }
        assertEquals("stones of ${material.id}", count, stones.size)
        val wrong =
            stones.flatMap { (i, golden) ->
                val stone = stoneFor(golden.input.toStoneInputs())
                val layout = layouts.of(stone)
                differences("/stones/$i", golden.expect, stoneUniforms(stone, layout), layout)
            }
        assertEquals("", wrong.joinToString("\n"))
    }

    private fun differences(
        path: String,
        expected: GoldenStones.Expected,
        found: StoneUniforms,
        layout: StoneLayout,
    ): List<String> =
        differences("$path/uSeed", expected.uSeed, found.uSeed) +
            differences("$path/uSize", expected.uSize.toDouble(), found.uSize.toDouble()) +
            differences("$path/uPol", expected.uPol.toDouble(), found.uPol.toDouble()) +
            differences("$path/uEmo", expected.uEmo.toDouble(), found.uEmo.toDouble()) +
            differences("$path/uWeight", expected.uWeight, found.uWeight.toList()) +
            differences("$path/uHalf", expected.uHalf, found.uHalf.toList()) +
            differences("$path/uGw", expected.uGw, found.uGw) +
            differences("$path/uGs", expected.uGs, found.uGs) +
            differences("$path/uGbox", expected.uGbox, found.uGbox.toList()) +
            differences("$path/planes", expected.planes, layout.planes.map { it.toList() }) +
            differences("$path/data", expected.data, layout.data.map { it.toList() })

    /** Every number apart by more than the tolerance, and everything missing or too much, with its path. */
    private fun differences(
        path: String,
        expected: Any?,
        found: Any?,
    ): List<String> =
        when {
            expected is Double && found is Double ->
                // Written this way round, so that a NaN is a difference.
                if (abs(expected - found) <= GoldenStones.tolerance) emptyList() else listOf("$path: $expected became $found")
            expected is List<*> && found is List<*> ->
                (0 until maxOf(expected.size, found.size)).flatMap {
                    differences("$path/$it", expected.getOrNull(it), found.getOrNull(it))
                }
            else -> listOf("$path: $expected became $found")
        }

    private companion object {
        /** Five tones of three numbers per family. */
        const val TONES = 15
    }
}
