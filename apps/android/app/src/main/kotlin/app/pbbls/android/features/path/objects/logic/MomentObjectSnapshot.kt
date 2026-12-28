package app.pbbls.android.features.path.objects.logic

import androidx.compose.runtime.Immutable
import app.pbbls.android.core.common.UuidHash
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentExcerpt
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PebbleGlyph
import app.pbbls.android.core.model.Valence
import java.time.Instant
import java.time.temporal.ChronoUnit

/**
 * A soul as a model reads it: who, by name. Its mark comes from the context's
 * soulsById, so a `path_moments` soul's `glyph_id` (which `v_moments_full` does
 * not carry) never makes the Path's snapshot differ from the opened page's.
 */
@Immutable
data class ObjectSoul(
    val id: String,
    val name: String,
)

/**
 * Everything a moment object draws that is content. Port of iOS
 * `MomentObjectSnapshot`: built from a Path row or from the opened page's detail,
 * and equal for the same moment from either.
 *
 * A moment with no pebble still gets a snapshot (the Spine draws every bare
 * moment as its proposal's object, unsealed): intensity 2, positiveness 0, no
 * emotion, no glyph, no souls, [hasPebble] false.
 *
 * Hosts key on [momentId], never on the snapshot: [photoRatio] changes when the
 * probe lands, and the seed's snapshot is replaced by the loaded detail's.
 *
 * [happenedAt] is an [Instant] truncated to whole seconds: a Path row and a
 * detail may carry different UTC offsets or fractions of the same instant, and
 * the opened object must not swap model or reflow for that.
 */
@Immutable
data class MomentObjectSnapshot(
    val momentId: String,
    /** Null: no pebble yet, the object is unsealed. */
    val pebbleId: String?,
    val name: String?,
    val happenedAt: Instant,
    /** The first photo's storage prefix, as [PathMoment.firstSnapPath]. */
    val photoPath: String?,
    /** The photo's probed ratio (width over height); null while pending. */
    val photoRatio: Float?,
    val excerpt: String?,
    val hasVoice: Boolean,
    /** 2 for a moment with no pebble. */
    val intensity: Int,
    /** 0 for a moment with no pebble. */
    val positiveness: Int,
    val emotion: EmotionRef?,
    /** The second emotion, for the stone; null with none. */
    val secondaryEmotion: EmotionRef?,
    val glyph: PebbleGlyph?,
    /** Server order. */
    val souls: List<ObjectSoul>,
) {
    val hasPhoto: Boolean get() = photoPath != null

    val hasPebble: Boolean get() = pebbleId != null

    /** The pebble's valence; neutral medium for a moment with no pebble. */
    val valence: Valence get() = Valence.fromOrDefault(positiveness, intensity)

    /** The souls' ids lowercased, as the Spine's people line takes them. */
    val soulIds: List<String> get() = souls.map { it.id.lowercase() }

    /** What the stone is seeded from, as `SpinePebble` takes it: the pebble's id, or the moment's. */
    val stoneSeed: Long get() = UuidHash.fnv1a(pebbleId ?: momentId)

    /** The same content at a photo ratio a host probed after building it. */
    fun withRatio(ratio: Float?): MomentObjectSnapshot = copy(photoRatio = ratio)

    companion object {
        fun from(
            moment: PathMoment,
            ratio: Float?,
        ): MomentObjectSnapshot {
            val pebble = moment.pebble
            return MomentObjectSnapshot(
                momentId = moment.id,
                pebbleId = pebble?.id,
                name = moment.name,
                happenedAt = moment.happenedAt.toInstant().truncatedTo(ChronoUnit.SECONDS),
                photoPath = moment.firstSnapPath,
                photoRatio = ratio,
                excerpt = moment.excerpt,
                hasVoice = moment.hasVoice,
                intensity = pebble?.intensity ?: BARE_INTENSITY,
                positiveness = pebble?.positiveness ?: BARE_POSITIVENESS,
                emotion = pebble?.emotion,
                secondaryEmotion = pebble?.secondaryEmotion,
                glyph = pebble?.glyph,
                souls = pebble?.souls.orEmpty().map { ObjectSoul(it.id, it.name) },
            )
        }

        fun from(
            detail: MomentDetail,
            ratio: Float?,
        ): MomentObjectSnapshot {
            val pebble = detail.pebble
            return MomentObjectSnapshot(
                momentId = detail.id,
                pebbleId = pebble?.id,
                name = detail.name,
                happenedAt = detail.happenedAt.toInstant().truncatedTo(ChronoUnit.SECONDS),
                photoPath = detail.sortedSnaps.firstOrNull()?.storagePath,
                photoRatio = ratio,
                excerpt = MomentExcerpt.make(detail.description),
                hasVoice = detail.voice != null,
                intensity = pebble?.intensity ?: BARE_INTENSITY,
                positiveness = pebble?.positiveness ?: BARE_POSITIVENESS,
                emotion = pebble?.emotion,
                secondaryEmotion = pebble?.secondaryEmotion,
                glyph = pebble?.glyph,
                souls = pebble?.souls.orEmpty().map { ObjectSoul(it.id, it.name) },
            )
        }

        private const val BARE_INTENSITY = 2
        private const val BARE_POSITIVENESS = 0
    }
}
