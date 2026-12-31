package app.pbbls.android.features.path.card.logic

/** A block printed on the opened page below the card (iOS `PageBlock`). */
enum class PageBlock {
    NOTE,

    /** Who can see the moment. */
    SHARING,

    /** Who was there. */
    PEOPLE,

    VOICE,

    /** The pebble's collections, laid flat. */
    COLLECTIONS,
}

/**
 * Which blocks the opened page prints, top to bottom (iOS `PageBlocks`): the note when there are words, who can see the
 * moment once that is known, who was there, the voice when there is one, and last a pebble's collections when it is in any. The sharing
 * row stands under everything it speaks for (the card and the note) and over what stays private. A bare moment has no
 * collections; its empty pebble block and its call sit below these blocks.
 */
object PageBlocks {
    fun shown(
        words: String?,
        hasVoice: Boolean,
        hasSharing: Boolean = true,
        hasCollections: Boolean = false,
        hasPeople: Boolean = false,
    ): List<PageBlock> =
        listOfNotNull(
            PageBlock.NOTE.takeIf { !words.isNullOrBlank() },
            PageBlock.SHARING.takeIf { hasSharing },
            PageBlock.PEOPLE.takeIf { hasPeople },
            PageBlock.VOICE.takeIf { hasVoice },
            PageBlock.COLLECTIONS.takeIf { hasCollections },
        )
}
