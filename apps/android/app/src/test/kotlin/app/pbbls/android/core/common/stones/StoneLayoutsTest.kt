package app.pbbls.android.core.common.stones

import app.pbbls.android.core.common.stones.StoneFamily.ANGER
import app.pbbls.android.core.common.stones.StoneFamily.FEAR
import app.pbbls.android.core.common.stones.StoneFamily.JOY
import app.pbbls.android.core.common.stones.StoneFamily.PEACE
import app.pbbls.android.core.common.stones.StoneFamily.PRIDE
import app.pbbls.android.core.common.stones.StoneFamily.SADNESS
import org.junit.Assert.assertEquals
import org.junit.Test

/** What must hold for the layout of any stone, whatever its numbers. */
class StoneLayoutsTest {
    private val fields = StoneFields(::stoneAsset)
    private val drawings = GoldenStones.floorDrawings

    /** `packages/stones/src/sign-floor.test.ts`: every drawing on every material, through the material's own layout. */
    @Test
    fun `a sign stays readable on every material`() {
        assertEquals(StoneMaterial.entries.toSet(), FLOOR.map { it.material }.toSet())
        val layouts = StoneLayouts(fields)
        val small =
            FLOOR.flatMap { set ->
                drawings.flatMap { (name, sign) ->
                    set.sizes.flatMap { size ->
                        SEEDS.mapNotNull { seed ->
                            val spec = EngineSpec(size, set.polarity, set.emotions, sign, seed)
                            // The shader's scale is a little larger than the layout's.
                            val scale = layouts.of(EngineStone(set.material, spec, 44)).signScale / 1.18
                            if (scale < SIGN_FLOOR * 0.99) "${set.material}, $name, $size, $seed: $scale" else null
                        }
                    }
                }
            }
        assertEquals(emptyList<String>(), small)
    }

    /** Two stones that differ by one thing must not be given each other's remembered seats. */
    @Test
    fun `one instance keeps its stones apart`() {
        for (material in StoneMaterial.entries) {
            val shapes = StoneIntensity.entries.flatMap { size -> StonePolarity.entries.map { size to it } }
            val stones =
                shapes.map { (size, polarity) -> stone(material, size, polarity) } +
                    StoneIntensity.entries.flatMap { size ->
                        listOf(
                            stone(material, size, px = 96),
                            stone(material, size, seed = 86570),
                            stone(material, size, emotions = listOf(SADNESS, JOY)),
                            stone(material, size, sign = drawings.getValue("face")),
                            stone(material, size, sign = null),
                        )
                    }
            val shared = StoneLayouts(fields)
            val fresh = stones.map { numbers(StoneLayouts(fields).of(it)) }
            assertEquals("$material", fresh, stones.map { numbers(shared.of(it)) })
            assertEquals("$material, remembered", fresh, stones.map { numbers(shared.of(it)) })
        }
    }

    private fun stone(
        material: StoneMaterial,
        size: StoneIntensity,
        polarity: StonePolarity = StonePolarity.LOWLIGHT,
        emotions: List<StoneFamily> = listOf(SADNESS),
        sign: StoneSign? = drawings.getValue("health"),
        seed: Int = 48272,
        px: Int = 44,
    ) = EngineStone(material, EngineSpec(size, polarity, emotions, sign, seed), px)

    private fun numbers(layout: StoneLayout): List<Double> =
        listOf(layout.signHalfWidth, layout.signScale) + layout.signBox.toList() + layout.data.flatMap { it.toList() }

    private class FloorSet(
        val material: StoneMaterial,
        val polarity: StonePolarity,
        val emotions: List<StoneFamily>,
        val sizes: List<StoneIntensity> = StoneIntensity.entries,
    )

    private companion object {
        /** The last three once left too little room. */
        val SEEDS = listOf(1, 48272, 96543, 96416, 93086)

        val FLOOR =
            listOf(
                FloorSet(StoneMaterial.STARRY_OPAL, StonePolarity.HIGHLIGHT, listOf(JOY)),
                FloorSet(StoneMaterial.ONYX, StonePolarity.HIGHLIGHT, listOf(JOY, SADNESS)),
                FloorSet(StoneMaterial.MALACHITE, StonePolarity.HIGHLIGHT, listOf(SADNESS)),
                FloorSet(StoneMaterial.VEINED_PEBBLE, StonePolarity.NEUTRAL, listOf(PEACE)),
                FloorSet(StoneMaterial.NICOLO, StonePolarity.NEUTRAL, listOf(PRIDE, FEAR)),
                FloorSet(StoneMaterial.NIGHT_OPAL, StonePolarity.LOWLIGHT, listOf(PEACE)),
                FloorSet(StoneMaterial.MENDED_BASALT, StonePolarity.LOWLIGHT, listOf(SADNESS, JOY)),
                FloorSet(StoneMaterial.LABRADORITE, StonePolarity.LOWLIGHT, listOf(FEAR)),
                FloorSet(StoneMaterial.HOT_CRACK, StonePolarity.LOWLIGHT, listOf(ANGER), listOf(StoneIntensity.LARGE)),
            )
    }
}
