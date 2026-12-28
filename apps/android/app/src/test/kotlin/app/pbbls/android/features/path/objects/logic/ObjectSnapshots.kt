package app.pbbls.android.features.path.objects.logic

import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PathPebble
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

/** Snapshots and Path rows with exactly the content a test names; every id is fresh. */
internal object ObjectSnapshots {
    private const val PHOTO_PATH = "owner/moment/photo.jpg"
    private const val WORDS = "A few words."
    private const val NAME = "A moment"
    private val HAPPENED_AT: Instant = Instant.ofEpochSecond(1_791_000_000)

    fun snapshot(
        photo: Boolean,
        words: Boolean,
        voice: Boolean,
        pebble: Boolean = true,
        intensity: Int = 2,
        positiveness: Int = 1,
        ratio: Float? = if (photo) 1.5f else null,
    ): MomentObjectSnapshot =
        MomentObjectSnapshot(
            momentId = UUID.randomUUID().toString(),
            pebbleId = if (pebble) UUID.randomUUID().toString() else null,
            name = NAME,
            happenedAt = HAPPENED_AT,
            photoPath = if (photo) PHOTO_PATH else null,
            photoRatio = ratio,
            excerpt = if (words) WORDS else null,
            hasVoice = voice,
            intensity = if (pebble) intensity else 2,
            positiveness = if (pebble) positiveness else 0,
            emotion = null,
            secondaryEmotion = null,
            glyph = null,
            souls = emptyList(),
        )

    fun moment(
        photo: Boolean,
        words: Boolean,
        voice: Boolean,
        pebble: Boolean = true,
        skin: String? = null,
    ): PathMoment {
        val at = OffsetDateTime.ofInstant(HAPPENED_AT, ZoneOffset.UTC)
        return PathMoment(
            id = UUID.randomUUID().toString(),
            name = NAME,
            happenedAt = at,
            createdAt = at,
            firstSnapPath = if (photo) PHOTO_PATH else null,
            pebble =
                if (pebble) {
                    PathPebble(id = UUID.randomUUID().toString(), intensity = 2, positiveness = 1, skin = skin)
                } else {
                    null
                },
            hasVoice = voice,
            excerpt = if (words) WORDS else null,
        )
    }
}
