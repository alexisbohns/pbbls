package app.pbbls.android.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.OffsetDateTime

/**
 * One row of `v_moments_full`: the moment, its snaps, and the CALLER's pebble
 * on it (null when uncompleted). Used by the read page, the edit form and the
 * soul and collection lists.
 */
@Serializable
data class MomentDetail(
    val id: String,
    val name: String? = null,
    val description: String? = null,
    @SerialName("happened_at")
    @Serializable(with = WholeSecondTimestampSerializer::class)
    val happenedAt: OffsetDateTime,
    @SerialName("created_at")
    @Serializable(with = WholeSecondTimestampSerializer::class)
    val createdAt: OffsetDateTime,
    val snaps: List<MomentSnap> = emptyList(),
    val pebble: MomentPebble? = null,
    /** The moment's voice (M71), null when it has none; an explicit null and a missing key read the same. */
    val voice: VoiceNote? = null,
    /** `moments.audience`, raw: an audience this build does not know still decodes. Read [sharing]. */
    val audience: String? = null,
    @SerialName("audience_connection_ids")
    val audienceConnectionIds: List<String>? = null,
    @SerialName("photos_shared")
    val photosShared: Boolean? = null,
    /** Who was there, as the view answers it (#1871). Null when the payload has no such key. Read [people]. */
    val souls: List<SoulRef>? = null,
) {
    /** Who was there, with or without a pebble. The pebble's own list stands in only for a payload from before [souls]. */
    val people: List<SoulRef> get() = souls ?: pebble?.souls.orEmpty()

    val sortedSnaps: List<MomentSnap> get() = snaps.sortedBy { it.sortOrder }

    /**
     * Who can read the moment. Null on a payload without the columns and on an audience this build does not know:
     * the page then says nothing rather than understate it.
     */
    val sharing: MomentSharing?
        get() =
            MomentAudience.fromWire(audience)?.let {
                MomentSharing.of(it, audienceConnectionIds.orEmpty().toSet(), photosShared == true)
            }

    /** This moment with what is known of who sees it instead of what it was read with; null says nothing. */
    fun withSharing(sharing: MomentSharing?): MomentDetail =
        copy(
            audience = sharing?.level?.wire,
            audienceConnectionIds = sharing?.connectionIds?.toList(),
            photosShared = sharing?.photosShared,
        )

    /** [people] as just saved, before a reload brings it back. The server keeps the pebble's own list in step. */
    fun withPeople(people: List<SoulRef>): MomentDetail = copy(souls = people, pebble = pebble?.copy(souls = people))

    /** The moment has words of its own: a description that is more than blanks. */
    val hasWords: Boolean get() = !description.isNullOrBlank()

    /** Carries no `souls` (`SoulRef` has no `glyph_id`): never feed the Spine's people line with it. */
    fun toPathMoment(): PathMoment =
        PathMoment(
            id = id,
            name = name,
            happenedAt = happenedAt,
            createdAt = createdAt,
            firstSnapPath = sortedSnaps.firstOrNull()?.storagePath,
            pebble =
                pebble?.let {
                    PathPebble(
                        id = it.id,
                        intensity = it.intensity,
                        positiveness = it.positiveness,
                        visibility = it.visibility,
                        emotion = it.emotion,
                        secondaryEmotion = it.secondaryEmotion,
                        glyph = it.glyph,
                        skin = it.skin,
                    )
                },
            hasVoice = voice != null,
            excerpt = MomentExcerpt.make(description),
        )
}

@Serializable
data class MomentSnap(
    val id: String,
    @SerialName("storage_path")
    val storagePath: String,
    @SerialName("sort_order")
    val sortOrder: Int = 0,
)

@Serializable
data class MomentPebble(
    val id: String,
    val intensity: Int,
    val positiveness: Int,
    val visibility: Visibility,
    val emotion: EmotionRef,
    /** The second emotion, as [PathPebble.secondaryEmotion]. */
    @SerialName("secondary_emotion")
    val secondaryEmotion: EmotionRef? = null,
    val glyph: PebbleGlyph? = null,
    val souls: List<SoulRef> = emptyList(),
    val domains: List<DomainRef> = emptyList(),
    val collections: List<PebbleCollection> = emptyList(),
    /** The stored card model slug (`pebbles.skin`), raw like [PathPebble.skin]. */
    val skin: String? = null,
) {
    val valence: Valence get() = Valence.fromOrDefault(positiveness, intensity)
}

/** The view projects souls as `{id, name}`; glyphs come from the souls cache (A-15). */
@Serializable
data class SoulRef(
    val id: String,
    val name: String,
)
