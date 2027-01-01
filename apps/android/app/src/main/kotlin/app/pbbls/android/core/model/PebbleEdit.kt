package app.pbbls.android.core.model

/**
 * The pebble half of a moment as Edit pebble holds it. All of it, whatever this phone could not have made: four domains, or
 * several collections, which are here and not in the [sentence]'s one.
 */
data class PebbleEdit(
    val sentence: SentenceDraft,
    val collectionIds: List<String>,
) {
    /** Saving one over the other would change the pebble. The main emotion is the first; domains and collections have no order. */
    fun differsFrom(other: PebbleEdit): Boolean =
        sentence.intensity != other.sentence.intensity ||
            sentence.positiveness != other.sentence.positiveness ||
            sentence.emotionIds != other.sentence.emotionIds ||
            hasOtherDomains(other) ||
            hasOtherCollections(other)

    fun hasOtherDomains(other: PebbleEdit): Boolean = sentence.domainIds.toSet() != other.sentence.domainIds.toSet()

    fun hasOtherCollections(other: PebbleEdit): Boolean = collectionIds.toSet() != other.collectionIds.toSet()

    companion object {
        fun from(pebble: MomentPebble): PebbleEdit =
            PebbleEdit(
                sentence =
                    SentenceDraft(
                        intensity = pebble.intensity,
                        positiveness = pebble.positiveness,
                        emotionIds = listOfNotNull(pebble.emotion.id, pebble.secondaryEmotion?.id),
                        domainIds = pebble.domains.map { it.id },
                    ),
                collectionIds = pebble.collections.map { it.id },
            )
    }
}
