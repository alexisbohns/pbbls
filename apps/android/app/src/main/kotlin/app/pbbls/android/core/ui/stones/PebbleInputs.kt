package app.pbbls.android.core.ui.stones

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.pbbls.android.core.common.stones.StoneMaterial
import app.pbbls.android.core.common.stones.emotionsOf
import app.pbbls.android.core.common.stones.materialFor
import app.pbbls.android.core.common.stones.polarityOf
import app.pbbls.android.core.common.stones.sizeOf
import app.pbbls.android.core.data.EmotionPaletteService
import app.pbbls.android.core.model.EmotionWithPalette
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.PathMoment

/**
 * The families of a pebble's emotions, main one first, as the web's `pebbleInputs` hands them to the engine. An emotion
 * not in [byEmotionId] is left out. Two of one family are both listed: the engine counts it once (`emotionsOf`).
 */
fun familiesOf(
    main: String?,
    second: String?,
    byEmotionId: Map<String, EmotionWithPalette>,
): List<String> = listOfNotNull(main, second).mapNotNull { byEmotionId[it]?.categorySlug }

/**
 * The families of a moment's pebble, or null until the emotions have loaded, a failed load included: its stone would be
 * a grey one, kept for nothing.
 */
fun EmotionPaletteService.familiesOf(moment: PathMoment): List<String>? =
    familiesOf(moment.pebble?.emotion?.id, moment.pebble?.secondaryEmotion?.id)

/** As above, for a pebble read whole. */
fun EmotionPaletteService.familiesOf(pebble: MomentPebble): List<String>? = familiesOf(pebble.emotion.id, pebble.secondaryEmotion?.id)

/** As above, for these emotions, by id. */
fun EmotionPaletteService.familiesOf(
    main: String?,
    second: String?,
): List<String>? = if (hasLoaded) familiesOf(main, second, byEmotionId) else null

/**
 * [familiesFor] this [moment], as the list it gave before while it says the same: a new one, though equal, would have the
 * stone and its row composed again each time their screen is. Asked at each composition, so that it follows whatever
 * [familiesFor] reads: the emotions, and whether they have loaded.
 */
@Composable
fun rememberFamilies(
    moment: PathMoment,
    familiesFor: (PathMoment) -> List<String>?,
): List<String>? = rememberFamilies(familiesFor(moment))

/** [families] as the list it was before while it says the same, for the same reason. */
@Composable
fun rememberFamilies(families: List<String>?): List<String>? = remember(families) { families }

/** What the stones of these moments' pebbles are made of. */
fun materialsOf(
    moments: List<PathMoment>,
    byEmotionId: Map<String, EmotionWithPalette>,
): Set<StoneMaterial> =
    moments
        .mapNotNull { it.pebble }
        .mapTo(mutableSetOf()) { pebble ->
            val emotions = emotionsOf(familiesOf(pebble.emotion?.id, pebble.secondaryEmotion?.id, byEmotionId))
            materialFor(polarityOf(pebble.valence.positiveness), sizeOf(pebble.valence.intensity), emotions)
        }
