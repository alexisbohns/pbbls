package app.pbbls.android.core.common.stones

import app.pbbls.android.core.common.stones.StoneFamily.ANGER
import app.pbbls.android.core.common.stones.StoneFamily.JOY
import app.pbbls.android.core.common.stones.StoneFamily.PEACE
import app.pbbls.android.core.common.stones.StoneFamily.PRIDE
import app.pbbls.android.core.common.stones.StoneIntensity.LARGE
import app.pbbls.android.core.common.stones.StoneMaterial.HOT_CRACK
import app.pbbls.android.core.common.stones.StoneMaterial.LABRADORITE
import app.pbbls.android.core.common.stones.StoneMaterial.MALACHITE
import app.pbbls.android.core.common.stones.StoneMaterial.MENDED_BASALT
import app.pbbls.android.core.common.stones.StoneMaterial.NICOLO
import app.pbbls.android.core.common.stones.StoneMaterial.NIGHT_OPAL
import app.pbbls.android.core.common.stones.StoneMaterial.ONYX
import app.pbbls.android.core.common.stones.StoneMaterial.STARRY_OPAL
import app.pbbls.android.core.common.stones.StoneMaterial.VEINED_PEBBLE
import app.pbbls.android.core.common.stones.StonePolarity.HIGHLIGHT
import app.pbbls.android.core.common.stones.StonePolarity.LOWLIGHT
import app.pbbls.android.core.common.stones.StonePolarity.NEUTRAL

/*
 * The settled rule, ported from `packages/stones/src/rule.ts`. The shape says how the moment was, the matter says what
 * was felt (only bright feelings, a mix, only heavy ones), the size says how strong it was. One exception: a very
 * strong hard moment with anger is a hot crack.
 */

private val BRIGHT_EMOTIONS = setOf(JOY, PRIDE, PEACE)

/** Whether the feelings are only bright, a mix, or only heavy. */
enum class Mix { BRIGHT, MIXED, HEAVY }

private val RULE: Map<StonePolarity, Map<Mix, StoneMaterial>> =
    mapOf(
        HIGHLIGHT to mapOf(Mix.BRIGHT to STARRY_OPAL, Mix.MIXED to ONYX, Mix.HEAVY to MALACHITE),
        NEUTRAL to mapOf(Mix.BRIGHT to VEINED_PEBBLE, Mix.MIXED to NICOLO, Mix.HEAVY to MALACHITE),
        LOWLIGHT to mapOf(Mix.BRIGHT to NIGHT_OPAL, Mix.MIXED to MENDED_BASALT, Mix.HEAVY to LABRADORITE),
    )

fun mixOf(emotions: List<StoneFamily>): Mix {
    val bright = emotions.count { it in BRIGHT_EMOTIONS }
    if (bright == emotions.size) return Mix.BRIGHT
    return if (bright > 0) Mix.MIXED else Mix.HEAVY
}

fun materialFor(
    polarity: StonePolarity,
    size: StoneIntensity,
    emotions: List<StoneFamily>,
): StoneMaterial {
    val material = RULE.getValue(polarity).getValue(mixOf(emotions))
    // The hot crack only answers anger: on grief or shame its lava reads as a burn.
    if (size == LARGE && material == LABRADORITE && ANGER in emotions) return HOT_CRACK
    return material
}
