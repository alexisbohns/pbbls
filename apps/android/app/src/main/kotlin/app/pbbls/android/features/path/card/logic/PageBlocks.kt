package app.pbbls.android.features.path.card.logic

/** A block printed on the opened page below the card (iOS `PageBlock`). */
enum class PageBlock {
    /** A pebble's grade: who can see it. */
    SHARING,

    NOTE,
    VOICE,

    /** The pebble's collections, laid flat. */
    COLLECTIONS,
}

/**
 * Which blocks the opened page prints, top to bottom (iOS `PageBlocks`): a pebble's sharing row, the note when there are
 * words, the voice when there is one, and last a pebble's collections when it is in any; the pebble block follows them. A
 * bare moment has neither sharing nor collections.
 */
object PageBlocks {
    fun shown(
        words: String?,
        hasVoice: Boolean,
        isPebble: Boolean = true,
        hasCollections: Boolean = false,
    ): List<PageBlock> =
        listOfNotNull(
            PageBlock.SHARING.takeIf { isPebble },
            PageBlock.NOTE.takeIf { !words.isNullOrBlank() },
            PageBlock.VOICE.takeIf { hasVoice },
            PageBlock.COLLECTIONS.takeIf { isPebble && hasCollections },
        )
}
