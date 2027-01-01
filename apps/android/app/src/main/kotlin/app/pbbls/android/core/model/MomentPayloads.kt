package app.pbbls.android.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.OffsetDateTime

/**
 * The encoder for both writers. Absent optional keys are left out rather than
 * sent as JSON null (A-16): the RPCs read null as absent anyway
 * (`private.jsonb_has`), and leaving them out matches what Swift's synthesized
 * encoder sends, so the two surfaces put identical bytes on the wire.
 * Non-null defaults are always encoded, so a key that equals its default
 * still reaches the server.
 */
internal val MomentWireJson =
    Json {
        explicitNulls = false
        encodeDefaults = true
    }

/** `save_moment(payload)`: create without [id], update your own with it. */
@Serializable
data class MomentSavePayload(
    val id: String? = null,
    val name: String? = null,
    val description: String? = null,
    @SerialName("happened_at")
    @Serializable(with = WholeSecondTimestampSerializer::class)
    val happenedAt: OffsetDateTime? = null,
    val snaps: List<PebbleSnapPayload>? = null,
    /** A voice uploaded in this form. Absent for an untouched one; never together with [removeVoice]. */
    val voice: VoiceSavePayload? = null,
    /** True when the form dropped the moment's saved voice and nothing replaced it. */
    @SerialName("remove_voice")
    val removeVoice: Boolean? = null,
) {
    init {
        require(voice == null || removeVoice != true) { "a save sends a voice or removes one, never both" }
    }

    companion object {
        /**
         * Capture creates, as iOS `SaveMomentPayload(capture:)`. A blank name is left out: a photo-only
         * moment is valid (D3). A blank description is left out too, and a typed one is trimmed.
         */
        fun capture(
            name: String,
            description: String,
            happenedAt: OffsetDateTime,
            snap: PebbleSnapPayload?,
            voice: VoiceSavePayload? = null,
        ): MomentSavePayload =
            MomentSavePayload(
                name = name.trim().ifEmpty { null },
                description = description.trim().ifEmpty { null },
                happenedAt = happenedAt,
                snaps = snap?.let { listOf(it) },
                voice = voice,
            )

        /**
         * Edit sends every moment key so the row ends up exactly as the form
         * shows it: `""` clears a text field (null would mean "keep"), and
         * `snaps` is the whole set, `[]` when the photo was removed (R5, R6). The voice is the exception to
         * "every key": an untouched one sends neither [voice] nor [removeVoice].
         */
        fun edit(
            id: String,
            name: String,
            description: String,
            happenedAt: OffsetDateTime,
            snaps: List<PebbleSnapPayload>,
            voice: VoiceSavePayload? = null,
            removeVoice: Boolean = false,
        ): MomentSavePayload =
            MomentSavePayload(
                id = id,
                name = name.trim(),
                description = description.trim(),
                happenedAt = happenedAt,
                snaps = snaps,
                voice = voice,
                removeVoice = removeVoice.takeIf { it },
            )
    }
}

/** The `voice` object `save_moment` reads: a file already in Storage at [storagePath]. */
@Serializable
data class VoiceSavePayload(
    val id: String,
    @SerialName("storage_path")
    val storagePath: String,
    @SerialName("duration_ms")
    val durationMs: Int,
)

/**
 * `complete_pebble(payload)`: inserts or updates the caller's one pebble on
 * [momentId]. A key left null is omitted from the JSON, and the server keeps
 * what it is not sent; an empty list clears. [from] sends the four answers, and
 * the collection only when one was chosen: an empty list would erase those of a
 * pebble made meanwhile on another device. [edit] omits every answer the
 * user left as it was read, and a set emptied by hand is sent empty. `new_souls`, `new_collections` and `cards` are never sent (A-6), nor `visibility`: who sees the
 * moment is `set_moment_audience`'s (#1849), nor `soul_ids`: who was there is `set_moment_souls`'s (#1871). A stale
 * edit must never share again what was withdrawn on another device, nor bring back someone taken off. [skin] rides the first completion
 * (the proposal) and the picker's second call ([skinOnly]); neither [from] nor [edit] sets it.
 */
@Serializable
data class PebbleCompletePayload(
    @SerialName("moment_id")
    val momentId: String,
    val intensity: Int? = null,
    val positiveness: Int? = null,
    @SerialName("domain_ids")
    val domainIds: List<String>? = null,
    @SerialName("collection_ids")
    val collectionIds: List<String>? = null,
    /** A card model's slug from `MomentObjects`; absent means keep (iOS `CompletePebblePayload.skin`). */
    val skin: String? = null,
    /** One or two, the main one first: the whole answer, so a second left out is cleared. */
    @SerialName("emotion_ids")
    val emotionIds: List<String>? = null,
) {
    /** [pebble] says what every key sent here says. A key left out is not looked at, nor is the card, which the server may keep. */
    fun isHeldBy(pebble: MomentPebble): Boolean =
        (intensity == null || intensity == pebble.intensity) &&
            (positiveness == null || positiveness == pebble.positiveness) &&
            (emotionIds == null || emotionIds == listOfNotNull(pebble.emotion, pebble.secondaryEmotion).map { it.id.lowercase() }) &&
            (domainIds == null || domainIds.toSet() == pebble.domains.map { it.id.lowercase() }.toSet()) &&
            (collectionIds == null || collectionIds.toSet() == pebble.collections.map { it.id.lowercase() }.toSet())

    companion object {
        /** A first completion, from a complete sentence. Its pending people are not here: they are the moment's. */
        fun from(
            momentId: String,
            sentence: SentenceDraft,
        ): PebbleCompletePayload {
            require(sentence.isComplete) { "complete without the four answers" }
            return PebbleCompletePayload(
                momentId = momentId.lowercase(),
                emotionIds = sentence.emotionIds.map { it.lowercase() },
                intensity = sentence.intensity,
                positiveness = sentence.positiveness,
                domainIds = sentence.domainIds.map { it.lowercase() },
                collectionIds = sentence.collectionId?.let { listOf(it.lowercase()) },
            )
        }

        /** The picker's second call: `moment_id` and `skin` alone, so nothing else of the pebble is touched. */
        fun skinOnly(
            momentId: String,
            skin: String,
        ): PebbleCompletePayload = PebbleCompletePayload(momentId, skin = skin)

        /**
         * Edit pebble: only the answers that changed, since absent means keep. A fourth old domain survives an edit of the
         * duration, and so does what another device changed meanwhile. The emotions go whole, and collections all taken off
         * are an empty list.
         *
         * @param possible what the server may hold: the pebble as it was read, and every edit whose answer was lost.
         */
        fun edit(
            momentId: String,
            edited: PebbleEdit,
            possible: List<PebbleEdit>,
        ): PebbleCompletePayload {
            val whole = from(momentId, edited.sentence)
            return whole.copy(
                intensity = whole.intensity.takeIf { possible.any { it.sentence.intensity != edited.sentence.intensity } },
                positiveness = whole.positiveness.takeIf { possible.any { it.sentence.positiveness != edited.sentence.positiveness } },
                emotionIds = whole.emotionIds.takeIf { possible.any { it.sentence.emotionIds != edited.sentence.emotionIds } },
                domainIds = whole.domainIds.takeIf { possible.any(edited::hasOtherDomains) },
                collectionIds = edited.collectionIds.map { it.lowercase() }.takeIf { possible.any(edited::hasOtherCollections) },
            )
        }
    }
}
