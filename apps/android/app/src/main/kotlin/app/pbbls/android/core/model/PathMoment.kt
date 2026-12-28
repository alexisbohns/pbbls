package app.pbbls.android.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.OffsetDateTime

/**
 * One row of `path_moments()`: the caller's moments, newest `happened_at`
 * first. A null [pebble] is an uncompleted moment, drawn as a blank stone.
 * [name] is null on a photo-only or voice-only moment (spec D3: a name, a photo or a voice).
 */
@Serializable
data class PathMoment(
    val id: String,
    val name: String? = null,
    @SerialName("happened_at")
    @Serializable(with = WholeSecondTimestampSerializer::class)
    val happenedAt: OffsetDateTime,
    @SerialName("created_at")
    @Serializable(with = WholeSecondTimestampSerializer::class)
    val createdAt: OffsetDateTime,
    /** Storage prefix `{user_id}/{snap_id}`; append `/thumb.jpg` or `/original.jpg` before signing. */
    @SerialName("first_snap_path")
    val firstSnapPath: String? = null,
    val pebble: PathPebble? = null,
    /** The moment has a voice (M71): a mark on the Path row, nothing more. Absent in pre-voice payloads. */
    @SerialName("has_voice")
    val hasVoice: Boolean = false,
    /**
     * The moment's words cut for the Path (`path_moments.excerpt`, [MomentExcerpt]); null when it has none.
     * Absent in pre-excerpt payloads.
     */
    val excerpt: String? = null,
) {
    val isCompleted: Boolean get() = pebble != null

    /** The stone's shape. An uncompleted moment uses the neutral medium stone (R4). */
    val valence: Valence get() = pebble?.valence ?: Valence.NEUTRAL_MEDIUM
}

/**
 * The caller's pebble on a Path row. Palette colours come from `EmotionPaletteService` by [emotion] id.
 * [souls] (#1121) are in server order and default empty for pre-key payloads.
 */
@Serializable
data class PathPebble(
    val id: String,
    val intensity: Int,
    val positiveness: Int,
    val visibility: Visibility = Visibility.SECRET,
    val emotion: EmotionRef? = null,
    /** The second emotion (#1876); null when there is none, and in pre-key payloads. It only changes the stone. */
    @SerialName("secondary_emotion")
    val secondaryEmotion: EmotionRef? = null,
    val glyph: PebbleGlyph? = null,
    val souls: List<PathSoul> = emptyList(),
    /**
     * The stored card model slug (`pebbles.skin`), raw: any string decodes, an unknown one is the resolver's
     * to ignore. Null when never stored or absent in pre-skin payloads.
     */
    val skin: String? = null,
) {
    val valence: Valence get() = Valence.fromOrDefault(positiveness, intensity)
}

/** A soul on a Path pebble (#1121): enough to name it and find its glyph in the souls list. */
@Serializable
data class PathSoul(
    val id: String,
    val name: String,
    @SerialName("glyph_id")
    val glyphId: String,
)
