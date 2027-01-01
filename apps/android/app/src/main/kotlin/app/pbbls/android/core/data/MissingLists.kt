package app.pbbls.android.core.data

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Something the sentence's questions choose from has not been read on this phone. */
fun isMissingLists(
    palettes: EmotionPaletteService,
    refs: ReferenceDataServicing,
): Boolean = !palettes.hasLoaded || !refs.hasLoaded

/**
 * A page that needs the emotions and the domains asks for what is missing as it opens: the launch's own load may have ended
 * with nothing, and nobody else would. One under way is waited for.
 */
suspend fun loadMissingLists(
    palettes: EmotionPaletteService,
    refs: ReferenceDataServicing,
) = coroutineScope {
    launch { palettes.loadIfMissing() }
    launch { refs.loadIfMissing() }
}
