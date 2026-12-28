package app.pbbls.android.core.common.stones

import app.pbbls.android.core.common.UuidHash

/*
 * The stone of a real pebble: from what the database holds to what the renderer draws. Ported from
 * `packages/stones/src/stone-for.ts`: the same seven inputs on every platform, and nothing else (N3).
 */

data class StoneInputs(
    /** `pebbles.positiveness`: -1, 0 or 1. */
    val positiveness: Int,
    /** `pebbles.intensity`: 1, 2 or 3. */
    val intensity: Int,
    /** Category slugs of the one or two emotions, the main one first. */
    val families: List<String>,
    /** `glyphs.strokes` of the sign the server resolved; empty when there is none. */
    val strokes: List<SignStroke>,
    val pebbleId: String,
    /** The size it is shown at: dp of the stone's longest side. */
    val displayed: Int,
)

/**
 * The size a stone is laid out at. The layout and the finest grain change with the size, so every platform picks the
 * size here, then scales the picture (N4). 44 is a simpler drawing: at 56 dp a phone has the pixels for the full one,
 * and shows the difference.
 */
fun detailClass(displayed: Int): Int =
    when {
        displayed <= 40 -> 44
        displayed <= 140 -> 96
        else -> 240
    }

private const val DRAWS = 99999

/**
 * The draw of a pebble's stone, 1 to 99999: the widest range that repeats nothing (`stone-for.ts` says why). The
 * engine hashes the low byte of each letter and [UuidHash] the whole one, which is the same for hexadecimal and dashes.
 */
fun seedOfPebble(id: String): Int = 1 + (UuidHash.fnv1a(id.lowercase()) % DRAWS).toInt()

/**
 * The emotions of the stone. A family this build does not know is left out. With none left the stone is grey: the one
 * palette with no hue, so it claims no feeling it was not told.
 */
fun emotionsOf(families: List<String>): List<StoneFamily> {
    val known = families.mapNotNull { family -> StoneFamily.entries.find { it.slug == family } }
    return known.distinct().take(2).ifEmpty { listOf(StoneFamily.SHAME) }
}

fun polarityOf(positiveness: Int): StonePolarity =
    when {
        positiveness > 0 -> StonePolarity.HIGHLIGHT
        positiveness < 0 -> StonePolarity.LOWLIGHT
        else -> StonePolarity.NEUTRAL
    }

fun sizeOf(intensity: Int): StoneIntensity =
    when {
        intensity >= 3 -> StoneIntensity.LARGE
        intensity >= 2 -> StoneIntensity.MEDIUM
        else -> StoneIntensity.SMALL
    }

/** What the stone of a pebble is made of. Cheap, unlike [stoneFor]. */
fun materialOf(inputs: StoneInputs): StoneMaterial =
    materialFor(polarityOf(inputs.positiveness), sizeOf(inputs.intensity), emotionsOf(inputs.families))

/**
 * The stone of a pebble. It reads the sign's drawing again at every call, which can be slow on a dense one: call it off
 * the main thread and keep the result.
 */
fun stoneFor(inputs: StoneInputs): EngineStone {
    val polarity = polarityOf(inputs.positiveness)
    val size = sizeOf(inputs.intensity)
    val emotions = emotionsOf(inputs.families)
    return EngineStone(
        material = materialOf(inputs),
        spec =
            EngineSpec(
                size = size,
                polarity = polarity,
                emotions = emotions,
                sign = signFrom(inputs.strokes),
                seed = seedOfPebble(inputs.pebbleId),
            ),
        px = detailClass(inputs.displayed),
    )
}
