package app.pbbls.android.features.path.objects.logic

import app.pbbls.android.core.common.UuidHash
import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PebbleSkinFixtures
import app.pbbls.android.core.model.Valence
import app.pbbls.android.features.path.objects.logic.ObjectSnapshots.snapshot
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

/** Ports of iOS `MomentObjectsTests` "Snapshot" and "Bare moments", and `MomentObjectContractTests` seed and valence. */
class MomentObjectSnapshotTest {
    // supabase-kt's default decoder configuration.
    private val json = Json { ignoreUnknownKeys = true }

    private fun pathRow(skin: String): List<PathMoment> = json.decodeFromString(PebbleSkinFixtures.pathRow(skin))

    private fun detailRow(skin: String): MomentDetail = json.decodeFromString(PebbleSkinFixtures.detailRow(skin))

    @Test
    fun `a Path row and its detail give the same snapshot`() {
        val fromPath = MomentObjectSnapshot.from(pathRow("\"classic\"")[0], null)
        val fromDetail = MomentObjectSnapshot.from(detailRow("\"classic\""), null)
        assertEquals(fromPath, fromDetail)
        assertEquals("Coffee with Ana before the train.", fromPath.excerpt)
        assertEquals(listOf("Ana"), fromPath.souls.map { it.name })
    }

    @Test
    fun `a Path soul's glyph id never makes the snapshot differ`() {
        // The Path soul carries a glyph id; the detail's soul has none.
        assertEquals(
            MomentObjectSnapshot.from(pathRow("null")[0], null),
            MomentObjectSnapshot.from(detailRow("null"), null),
        )
    }

    @Test
    fun `a second emotion reaches the snapshot from a row and from a detail`() {
        val second = EmotionRef(id = "332cabe9-c76d-d737-bba6-f2d7024de808", slug = "disgusted", name = "Disgust")
        val row = pathRow("null").single()
        val detail = detailRow("null")
        val withSecond = row.copy(pebble = row.pebble?.copy(secondaryEmotion = second))
        val detailWithSecond = detail.copy(pebble = detail.pebble?.copy(secondaryEmotion = second))

        val fromPath = MomentObjectSnapshot.from(withSecond, null)

        assertEquals(second, fromPath.secondaryEmotion)
        assertEquals(fromPath, MomentObjectSnapshot.from(detailWithSecond, null))
        assertNull(MomentObjectSnapshot.from(row, null).secondaryEmotion)
    }

    private val detailStamp = "\"happened_at\":\"2026-10-12T08:30:00+00:00\""

    private fun detailAt(stamp: String): MomentDetail =
        json.decodeFromString(PebbleSkinFixtures.detailRow("null").replace(detailStamp, "\"happened_at\":\"$stamp\""))

    private fun pathAt(stamp: String): PathMoment =
        json
            .decodeFromString<List<PathMoment>>(PebbleSkinFixtures.pathRow("null").replace(detailStamp, "\"happened_at\":\"$stamp\""))
            .single()

    @Test
    fun snapshotIgnoresTimestampOffset() {
        val path = MomentObjectSnapshot.from(pathRow("null")[0], null)
        val stamps =
            listOf(
                "2026-10-12T10:30:00.000+02:00",
                "2026-10-12T08:30:00.123456+00:00",
                "2026-10-12T10:30:00.999999+02:00",
                "2026-10-12T08:30:00Z",
            )
        for (stamp in stamps) {
            assertEquals(stamp, path, MomentObjectSnapshot.from(detailAt(stamp), null))
        }
        // Microseconds on one side, another offset on the other (R-C7).
        val micro = MomentObjectSnapshot.from(pathAt("2026-12-14T18:30:00.123456+00:00"), null)
        val plusTwo = MomentObjectSnapshot.from(pathAt("2026-12-14T20:30:00+02:00"), null)
        assertEquals(micro, plusTwo)
    }

    @Test
    fun `a moment with no pebble`() {
        val moment =
            PathMoment(
                id = "1c8d4a6f-3e52-4b9f-a07c-2d3e4f5a6b7c",
                name = null,
                happenedAt = OffsetDateTime.parse("2026-10-11T19:04:51+00:00"),
                createdAt = OffsetDateTime.parse("2026-10-11T19:05:02.004+00:00"),
                firstSnapPath = "owner/moment/photo.jpg",
                pebble = null,
            )
        val snap = MomentObjectSnapshot.from(moment, 1.5f)
        assertEquals(2, snap.intensity)
        assertEquals(0, snap.positiveness)
        assertFalse(snap.hasPebble)
        assertEquals(Valence.NEUTRAL_MEDIUM, snap.valence)
        assertNull(snap.emotion)
        assertNull(snap.glyph)
        assertTrue(snap.souls.isEmpty())
        assertTrue(snap.hasPhoto)
        assertEquals(1.5f, snap.photoRatio)
    }

    @Test
    fun `the stone seed is the Spine stone's`() {
        val row = pathRow("null")[0]
        val pebbleSnap = MomentObjectSnapshot.from(row, null)
        assertEquals(UuidHash.fnv1a(row.pebble!!.id), pebbleSnap.stoneSeed)

        val bare = ObjectSnapshots.moment(photo = true, words = false, voice = false, pebble = false)
        assertEquals(UuidHash.fnv1a(bare.id), MomentObjectSnapshot.from(bare, null).stoneSeed)

        assertEquals(pebbleSnap.stoneSeed, MomentObjectSnapshot.from(detailRow("null"), null).stoneSeed)
    }

    @Test
    fun `the valence is the pebble's`() {
        for ((intensity, positiveness) in listOf(1 to -1, 2 to 0, 3 to 1, 1 to 1, 3 to -1)) {
            val snap = snapshot(photo = false, words = false, voice = false, intensity = intensity, positiveness = positiveness)
            assertEquals(Valence.fromOrDefault(positiveness, intensity), snap.valence)
        }
    }

    @Test
    fun `withRatio changes only the ratio`() {
        val snap = snapshot(photo = true, words = true, voice = false, ratio = null)
        val probed = snap.withRatio(0.75f)
        assertEquals(0.75f, probed.photoRatio)
        assertEquals(snap.copy(photoRatio = 0.75f), probed)
    }

    @Test
    fun `soul ids are lowercased in server order`() {
        val snap = MomentObjectSnapshot.from(pathRow("null")[0], null)
        assertEquals(listOf("91034f33-4240-4842-8236-4d797c46ac30"), snap.soulIds)
        val upper = snap.copy(souls = listOf(ObjectSoul("AB-CD", "A"), ObjectSoul("EF-01", "B")))
        assertEquals(listOf("ab-cd", "ef-01"), upper.soulIds)
    }

    @Test
    fun `bare snapshots agree`() {
        for ((rowJson, detailJson) in listOf(PHOTO_ONLY_ROW to PHOTO_ONLY_DETAIL, WORDS_ONLY_ROW to WORDS_ONLY_DETAIL)) {
            val row = json.decodeFromString<List<PathMoment>>(rowJson).single()
            val detail = json.decodeFromString<MomentDetail>(detailJson)
            assertNull(row.pebble)
            assertNull(detail.pebble)
            val fromRow = MomentObjectSnapshot.from(row, null)
            val fromDetail = MomentObjectSnapshot.from(detail, null)
            assertEquals(fromRow, fromDetail)
            assertFalse(fromRow.hasPebble)
        }
    }

    @Test
    fun `needs are met by photo words and voice`() {
        val req = PhotoNeed.REQUIRED
        val none = PhotoNeed.FORBIDDEN
        val any = PhotoNeed.EITHER
        val no = false
        val yes = true
        // (photoNeed, words, voice, snapPhoto, snapWords, snapVoice, met)

        data class Row(
            val photo: PhotoNeed,
            val words: Boolean,
            val voice: Boolean,
            val snapPhoto: Boolean,
            val snapWords: Boolean,
            val snapVoice: Boolean,
            val met: Boolean,
        )
        val rows =
            listOf(
                Row(req, no, no, yes, no, no, yes),
                Row(req, no, no, no, no, no, no),
                Row(none, no, no, yes, no, no, no),
                Row(none, no, no, no, no, no, yes),
                Row(any, no, no, yes, no, no, yes),
                Row(any, no, no, no, no, no, yes),
                Row(any, yes, no, no, yes, no, yes),
                Row(any, yes, no, no, no, no, no),
                Row(any, no, yes, no, no, yes, yes),
                Row(any, no, yes, no, no, no, no),
                Row(none, yes, no, no, yes, yes, yes),
                Row(none, yes, no, yes, yes, no, no),
                Row(req, yes, yes, yes, yes, yes, yes),
                Row(req, yes, yes, yes, no, yes, no),
            )
        for (r in rows) {
            val needs = MomentObjectNeeds(photo = r.photo, words = r.words, voice = r.voice)
            val snap = snapshot(photo = r.snapPhoto, words = r.snapWords, voice = r.snapVoice)
            assertEquals("$r", r.met, needs.metBy(snap))
        }
    }

    private companion object {
        // Payloads verbatim from iOS `MomentFixtures` and `MomentObjectsTests`: one-line bodies, kept byte for byte.
        @Suppress("ktlint:standard:max-line-length")
        const val PHOTO_ONLY_ROW =
            """[{"id": "1c8d4a6f-3e52-4b9f-a07c-2d3e4f5a6b7c", "name": null, "happened_at": "2026-10-11T19:04:51+00:00", "created_at": "2026-10-11T19:05:02.004+00:00", "first_snap_path": "5f0e1d2c-3b4a-4958-8776-655443322110/b2c3d4e5-f6a7-4890-9bcd-ef0123456789", "pebble": null}]"""

        @Suppress("ktlint:standard:max-line-length")
        const val PHOTO_ONLY_DETAIL =
            """{"id": "1c8d4a6f-3e52-4b9f-a07c-2d3e4f5a6b7c", "user_id": "5f0e1d2c-3b4a-4958-8776-655443322110", "name": null, "description": null, "happened_at": "2026-10-11T19:04:51+00:00", "hidden_at": null, "created_at": "2026-10-11T19:05:02.004+00:00", "updated_at": "2026-10-11T19:05:02.004+00:00", "snaps": [{"id": "b2c3d4e5-f6a7-4890-9bcd-ef0123456789", "storage_path": "5f0e1d2c-3b4a-4958-8776-655443322110/b2c3d4e5-f6a7-4890-9bcd-ef0123456789", "sort_order": 0}], "pebble": null}"""

        @Suppress("ktlint:standard:max-line-length")
        const val WORDS_ONLY_ROW =
            """[{"id": "2d9e5b70-4f63-4ca0-b18d-3e4f5a6b7c8d", "name": "Quiet evening", "happened_at": "2026-09-30T21:15:07+00:00", "created_at": "2026-09-30T21:15:07.123456+00:00", "first_snap_path": null, "pebble": null, "has_voice": false, "excerpt": "Rain on the window."}]"""

        @Suppress("ktlint:standard:max-line-length")
        const val WORDS_ONLY_DETAIL =
            """{"id": "2d9e5b70-4f63-4ca0-b18d-3e4f5a6b7c8d", "user_id": "5f0e1d2c-3b4a-4958-8776-655443322110", "name": "Quiet evening", "description": "Rain on the window.", "happened_at": "2026-09-30T21:15:07+00:00", "hidden_at": null, "created_at": "2026-09-30T21:15:07.123456+00:00", "updated_at": "2026-09-30T21:15:07.123456+00:00", "snaps": [], "pebble": null}"""
    }
}
