package app.pbbls.android.features.path.card.block.logic

import androidx.compose.runtime.Immutable
import app.pbbls.android.core.model.DomainRef
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.ValencePolarity
import app.pbbls.android.core.model.ValenceSizeGroup

/**
 * The pebble block's five cells, in reading order: the stone spans the two top rows of the first column, the
 * emotion and the domains sit beside it, the polarity and the intensity make the bottom band.
 */
enum class PebbleBlockCell { STONE, EMOTION, DOMAINS, POLARITY, INTENSITY }

/**
 * What the block shows, as data: the pebble's stone (valence), emotion and domains, or nothing at all on a bare
 * moment. Pure, so the words, the figures and the TalkBack reading are tested without a composable. Mirrors iOS
 * `PebbleBlockContent`.
 */
@Immutable
data class PebbleBlockContent(
    val valence: Valence?,
    val emotion: EmotionRef?,
    val domains: List<DomainRef>,
) {
    /** A bare moment has no valence, so no stone: the block asks to be filled. */
    val isEmpty: Boolean get() = valence == null

    val polarity: ValencePolarity? get() = valence?.polarity

    val intensity: ValenceSizeGroup? get() = valence?.sizeGroup

    companion object {
        /** The block lists three domains at most; a payload carrying more shows its first three. */
        const val MAX_DOMAINS = 3

        val EMPTY = PebbleBlockContent(valence = null, emotion = null, domains = emptyList())

        fun of(pebble: MomentPebble?): PebbleBlockContent {
            if (pebble == null) return EMPTY
            return PebbleBlockContent(
                valence = pebble.valence,
                emotion = pebble.emotion,
                domains = pebble.domains.take(MAX_DOMAINS),
            )
        }
    }
}
