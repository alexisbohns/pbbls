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
 * what it is not sent; an empty list clears. [from] sends every key so a first
 * completion ends up exactly as answered; [edit] omits a set the user left as
 * prefilled. `new_souls`, `new_collections` and `cards` are never sent (A-6), nor `visibility`: who sees the
 * moment is `set_moment_audience`'s (#1849), and a stale edit must never share again what was withdrawn on another
 * device. [skin] rides the first completion
 * (the proposal) and the picker's second call ([skinOnly]); neither [from] nor [edit] sets it.
 */
@Serializable
data class PebbleCompletePayload(
    @SerialName("moment_id")
    val momentId: String,
    @SerialName("emotion_id")
    val emotionId: String? = null,
    val intensity: Int? = null,
    val positiveness: Int? = null,
    @SerialName("domain_ids")
    val domainIds: List<String>? = null,
    @SerialName("soul_ids")
    val soulIds: List<String>? = null,
    @SerialName("collection_ids")
    val collectionIds: List<String>? = null,
    /** A card model's slug from `MomentObjects`; absent means keep (iOS `CompletePebblePayload.skin`). */
    val skin: String? = null,
) {
    companion object {
        /** The picker's second call: `moment_id` and `skin` alone, so nothing else of the pebble is touched. */
        fun skinOnly(
            momentId: String,
            skin: String,
        ): PebbleCompletePayload = PebbleCompletePayload(momentId, skin = skin)

        /** A first completion: every key, so the join tables end up exactly as answered. */
        fun from(
            momentId: String,
            answers: PebbleAnswers,
        ): PebbleCompletePayload {
            val valence = requireNotNull(answers.valence) { "complete without a valence" }
            require(answers.domainIds.isNotEmpty()) { "complete without a domain" }
            return PebbleCompletePayload(
                momentId = momentId,
                emotionId = requireNotNull(answers.emotionId) { "complete without an emotion" },
                intensity = valence.intensity,
                positiveness = valence.positiveness,
                domainIds = answers.domainIds,
                soulIds = answers.soulIds,
                collectionIds = listOfNotNull(answers.collectionId),
            )
        }

        /**
         * Edit pebble (#1099 D8, as iOS): a set left as prefilled is omitted, and absent means keep,
         * so a pebble with three domains survives an edit of its emotion. Touching the field replaces
         * the set with the pick. A draft with no prefill (nothing loaded) always sends.
         */
        fun edit(
            momentId: String,
            draft: PebbleDraft,
        ): PebbleCompletePayload {
            val full = from(momentId, draft.answers)
            val domainsUntouched = draft.prefilled && draft.domainId == draft.prefillDomainId
            val collectionUntouched = draft.prefilled && draft.collectionId == draft.prefillCollectionId
            return full.copy(
                domainIds = if (domainsUntouched) null else full.domainIds,
                collectionIds = if (collectionUntouched) null else full.collectionIds,
            )
        }
    }
}
