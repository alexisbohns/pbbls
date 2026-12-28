package app.pbbls.android.core.ui.stones

import app.pbbls.android.core.model.EmotionWithPalette

/**
 * The families of a pebble's emotions, main one first, as the web's `pebbleInputs` hands them to the engine. An emotion
 * not in [byEmotionId] is left out. Two of one family are both listed: the engine counts it once (`emotionsOf`).
 */
fun familiesOf(
    main: String?,
    second: String?,
    byEmotionId: Map<String, EmotionWithPalette>,
): List<String> = listOfNotNull(main, second).mapNotNull { byEmotionId[it]?.categorySlug }
