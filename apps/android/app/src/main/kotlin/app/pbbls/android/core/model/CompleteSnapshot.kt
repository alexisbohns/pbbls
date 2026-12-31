package app.pbbls.android.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * A half-finished pebble, kept on the device per moment (F23). Not a wire shape: it never leaves the device, but its keys
 * are `complete_pebble`'s and the web's, so one description serves the three clients. See [CompleteSnapshotSerializer] for
 * the older keys it still reads.
 */
@Serializable(with = CompleteSnapshotSerializer::class)
data class CompleteSnapshot(
    /** 1 to 3; it and [positiveness] are two answers, each kept without the other. */
    val intensity: Int? = null,
    val positiveness: Int? = null,
    /** The main one first. */
    val emotionIds: List<String> = emptyList(),
    val domainIds: List<String> = emptyList(),
    /** People to add to the moment's: never replacing them, and kept here until they are written (#1871). */
    val soulIds: List<String> = emptyList(),
    val collectionIds: List<String> = emptyList(),
) {
    /** Nothing picked: an untouched sentence is no draft. */
    val isEmpty: Boolean get() = this == CompleteSnapshot()

    /**
     * Back to a sentence. A domain missing from [knownDomainIds] was retired: nothing could untick it, and the server would
     * refuse it for ever. Null or an empty list proves nothing, and keeps them all. Nothing else is checked: a collection, a
     * person or an emotion may only be newer than what this phone has read, and only the server's refusal proves one gone.
     */
    fun toSentence(knownDomainIds: Set<String>?): SentenceDraft =
        SentenceDraft(
            intensity = intensity,
            positiveness = positiveness,
            emotionIds = emotionIds.distinct().take(SentenceDraft.MAX_EMOTIONS),
            domainIds =
                domainIds
                    .distinct()
                    .filter { knownDomainIds.isNullOrEmpty() || it in knownDomainIds }
                    .take(SentenceDraft.MAX_DOMAINS),
            collectionId = collectionIds.firstOrNull(),
            pendingSoulIds = soulIds,
        )

    /** For the flow the sentence replaces, which holds one emotion and a duration and polarity in one answer. */
    fun toAnswers(knownDomainIds: Set<String>?): PebbleAnswers {
        val sentence = toSentence(knownDomainIds)
        return PebbleAnswers(
            valence = sentence.valence,
            emotionId = sentence.emotionIds.firstOrNull(),
            domainIds = sentence.domainIds,
            soulIds = sentence.pendingSoulIds,
            collectionId = sentence.collectionId,
        )
    }

    /** Without the people who are dealt with, on the moment or taken off it: a later visit must not add them back. */
    fun withoutPeople(handled: Iterable<String>): CompleteSnapshot = copy(soulIds = soulIds - handled.lowercased().toSet())

    companion object {
        fun from(sentence: SentenceDraft): CompleteSnapshot =
            CompleteSnapshot(
                intensity = sentence.intensity,
                positiveness = sentence.positiveness,
                emotionIds = sentence.emotionIds.lowercased(),
                domainIds = sentence.domainIds.lowercased(),
                soulIds = sentence.pendingSoulIds.lowercased(),
                collectionIds = listOfNotNull(sentence.collectionId).lowercased(),
            )

        fun from(answers: PebbleAnswers): CompleteSnapshot =
            from(
                SentenceDraft(
                    intensity = answers.valence?.intensity,
                    positiveness = answers.valence?.positiveness,
                    emotionIds = listOfNotNull(answers.emotionId),
                    domainIds = answers.domainIds,
                    collectionId = answers.collectionId,
                    pendingSoulIds = answers.soulIds,
                ),
            )
    }
}

private fun Iterable<String>.lowercased(): List<String> = map { it.lowercase() }

/**
 * Writes only what was picked. Reads by hand, since a draft crosses builds: `emotion_id`, `domain_id` and `collection_id` are
 * how one was kept before each was a list, a null is an absent key, and an answer that is not one is dropped rather than the
 * whole draft. Json only.
 */
object CompleteSnapshotSerializer : KSerializer<CompleteSnapshot> {
    private val body = JsonObject.serializer()
    override val descriptor: SerialDescriptor = SerialDescriptor("app.pbbls.android.CompleteSnapshot", body.descriptor)

    override fun serialize(
        encoder: Encoder,
        value: CompleteSnapshot,
    ) {
        val keys =
            buildMap {
                value.intensity?.let { put("intensity", JsonPrimitive(it)) }
                value.positiveness?.let { put("positiveness", JsonPrimitive(it)) }
                put("emotion_ids", value.emotionIds.toJson())
                put("domain_ids", value.domainIds.toJson())
                put("soul_ids", value.soulIds.toJson())
                put("collection_ids", value.collectionIds.toJson())
            }
        encoder.encodeSerializableValue(body, JsonObject(keys.filterValues { it != JsonArray(emptyList()) }))
    }

    override fun deserialize(decoder: Decoder): CompleteSnapshot {
        val keys = decoder.decodeSerializableValue(body)
        return CompleteSnapshot(
            intensity = keys.number("intensity", 1..3),
            positiveness = keys.number("positiveness", -1..1),
            emotionIds = keys.ids("emotion_ids", "emotion_id"),
            domainIds = keys.ids("domain_ids", "domain_id"),
            soulIds = keys.ids("soul_ids"),
            collectionIds = keys.ids("collection_ids", "collection_id"),
        )
    }

    private fun List<String>.toJson() = JsonArray(map(::JsonPrimitive))

    private fun JsonObject.number(
        key: String,
        range: IntRange,
    ): Int? = (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull?.takeIf { it in range }

    /** The list, or the one id [olderKey] holds when there is no list or it is empty. */
    private fun JsonObject.ids(
        key: String,
        olderKey: String? = null,
    ): List<String> {
        val listed = (get(key) as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.idOrNull() }
        return listed.ifEmpty { listOfNotNull((get(olderKey) as? JsonPrimitive)?.idOrNull()) }
    }

    private fun JsonPrimitive.idOrNull(): String? = contentOrNull?.takeIf { isString }?.lowercase()
}
