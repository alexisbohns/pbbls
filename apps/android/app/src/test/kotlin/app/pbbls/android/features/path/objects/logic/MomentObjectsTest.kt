package app.pbbls.android.features.path.objects.logic

import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PebbleSkinFixtures
import app.pbbls.android.features.path.objects.logic.MomentObjectStubs.PHOTO_STUB
import app.pbbls.android.features.path.objects.logic.MomentObjectStubs.WORDS_STUB
import app.pbbls.android.features.path.objects.logic.MomentObjectStubs.registry
import app.pbbls.android.features.path.objects.logic.ObjectSnapshots.moment
import app.pbbls.android.features.path.objects.logic.ObjectSnapshots.snapshot
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ports of iOS `MomentObjectsTests` (registry, resolve, drawsObject, grains, allowed). */
class MomentObjectsTest {
    private val json = Json { ignoreUnknownKeys = true }

    private val nothing get() = snapshot(photo = false, words = false, voice = false)
    private val photo get() = snapshot(photo = true, words = false, voice = false)
    private val words get() = snapshot(photo = false, words = true, voice = false)
    private val voice get() = snapshot(photo = false, words = false, voice = true)

    @Test
    fun `no slug draws the proposal`() {
        assertEquals(MomentObjects.INSTANT, MomentObjects.resolve(null, photo))
    }

    @Test
    fun `an unknown slug draws the proposal`() {
        assertEquals(MomentObjects.TAG, MomentObjects.resolve("polaroid-from-the-future", nothing))
        assertEquals(MomentObjects.TELEGRAM, MomentObjects.resolve("postcard", words))
    }

    @Test
    fun `classic resolves to classic`() {
        val resolved =
            MomentObjects.resolve(
                "classic",
                { error("a stored classic must not build a snapshot") },
            )
        assertEquals(MomentObjects.CLASSIC, resolved)
        assertEquals(MomentObjects.CLASSIC, MomentObjects.resolve("classic", snapshot(photo = false, words = true, voice = true)))
    }

    @Test
    fun `unmet photo draws the proposal, met draws itself`() {
        assertEquals(MomentObjects.TAG, MomentObjects.resolve("test-photo", nothing, among = registry))
        assertEquals(PHOTO_STUB, MomentObjects.resolve("test-photo", photo, among = registry))
    }

    @Test
    fun `a model that needs words draws the proposal without an excerpt`() {
        assertEquals(MomentObjects.TAG, MomentObjects.resolve("test-words", nothing, among = registry))
        assertEquals(WORDS_STUB, MomentObjects.resolve("test-words", words, among = registry))
    }

    @Test
    fun `a known model whose needs are unmet draws the proposal for the content`() {
        assertEquals(MomentObjects.TELEGRAM, MomentObjects.resolve("instant", words))
        assertEquals(MomentObjects.INSTANT, MomentObjects.resolve("telegram", photo))
        assertEquals(MomentObjects.TAG, MomentObjects.resolve("cassette", nothing))
        assertEquals(MomentObjects.CASSETTE, MomentObjects.resolve("old-print", voice))
    }

    @Test
    fun `a known model whose needs are met draws itself`() {
        assertEquals(MomentObjects.TAG, MomentObjects.resolve("tag", photo))
        assertEquals(MomentObjects.CASSETTE, MomentObjects.resolve("cassette", voice))
    }

    @Test
    fun `no slug and an unknown slug draw the proposal, only classic draws classic`() {
        val cases =
            listOf(
                photo to MomentObjects.INSTANT,
                words to MomentObjects.TELEGRAM,
                voice to MomentObjects.CASSETTE,
                nothing to MomentObjects.TAG,
            )
        for ((snap, proposal) in cases) {
            assertEquals(proposal, MomentObjects.resolve(null, snap))
            assertEquals(proposal, MomentObjects.resolve("future-model", snap))
            assertEquals(MomentObjects.CLASSIC, MomentObjects.resolve("classic", snap))
        }
    }

    @Test
    fun `a moment with no pebble draws its proposal`() {
        val cases =
            listOf(
                Triple(snapshot(photo = false, words = true, voice = false, pebble = false), MomentObjects.TELEGRAM, "words"),
                Triple(snapshot(photo = true, words = false, voice = false, pebble = false, ratio = 1.5f), MomentObjects.INSTANT, "photo"),
                Triple(snapshot(photo = false, words = false, voice = true, pebble = false), MomentObjects.CASSETTE, "voice"),
                Triple(snapshot(photo = false, words = false, voice = false, pebble = false), MomentObjects.TAG, "nothing"),
            )
        for ((snap, expected, label) in cases) {
            assertEquals(label, expected, MomentObjects.resolve(null, snap))
        }
        val bare =
            listOf(
                moment(photo = false, words = true, voice = false, pebble = false),
                moment(photo = true, words = false, voice = false, pebble = false),
                moment(photo = false, words = false, voice = true, pebble = false),
                moment(photo = false, words = false, voice = false, pebble = false),
            )
        for (m in bare) assertTrue(MomentObjects.drawsObject(m))
    }

    @Test
    fun bareMomentsResolveAlike() {
        val pairs =
            listOf(
                Triple(PHOTO_ONLY_ROW, PHOTO_ONLY_DETAIL, MomentObjects.INSTANT),
                Triple(WORDS_ONLY_ROW, WORDS_ONLY_DETAIL, MomentObjects.TELEGRAM),
            )
        for ((rowJson, detailJson, expected) in pairs) {
            val row = json.decodeFromString<List<PathMoment>>(rowJson).single()
            val detail = json.decodeFromString<MomentDetail>(detailJson)
            val fromRow = MomentObjects.resolve(null, MomentObjectSnapshot.from(row, null))
            val fromDetail = MomentObjects.resolve(null, MomentObjectSnapshot.from(detail, null))
            assertEquals(fromRow, fromDetail)
            assertEquals(expected, fromRow)
        }
    }

    @Test
    fun `bare moments make their proposals' grains`() {
        val moments =
            listOf(
                moment(photo = true, words = false, voice = false, pebble = false),
                moment(photo = false, words = true, voice = false, pebble = false),
            )
        assertEquals(setOf(ObjectGrain.PAPER, ObjectGrain.FIBRE), MomentObjects.grains(moments))
    }

    @Test
    fun `a pebble draws an object unless it stored classic and has no photo`() {
        assertTrue(MomentObjects.drawsObject(moment(photo = false, words = false, voice = false)))
        assertTrue(MomentObjects.drawsObject(moment(photo = false, words = true, voice = false, skin = "instant")))
        assertTrue(MomentObjects.drawsObject(moment(photo = true, words = false, voice = false, skin = "classic")))
        assertFalse(MomentObjects.drawsObject(moment(photo = false, words = true, voice = true, skin = "classic")))
    }

    @Test
    fun `drawsObject over stubs`() {
        fun draws(
            photo: Boolean,
            skin: String?,
        ) = MomentObjects.drawsObject(moment(photo = photo, words = false, voice = false, skin = skin), registry)
        assertTrue(draws(photo = false, skin = "test-bare"))
        assertFalse(draws(photo = false, skin = "classic"))
        assertTrue(draws(photo = false, skin = null))
        assertTrue(draws(photo = false, skin = "future-model"))
        assertTrue(draws(photo = true, skin = null))
        assertTrue(draws(photo = true, skin = "test-bare"))
    }

    @Test
    fun `a week with no stored model makes its proposals' grains`() {
        val week =
            listOf(
                moment(photo = true, words = false, voice = false),
                moment(photo = false, words = true, voice = false),
                moment(photo = false, words = false, voice = true),
            )
        assertEquals(setOf(ObjectGrain.PAPER, ObjectGrain.FIBRE, ObjectGrain.PLASTIC), MomentObjects.grains(week))

        assertTrue(MomentObjects.grains(listOf(moment(photo = false, words = false, voice = false, skin = "classic"))).isEmpty())

        val stubs =
            listOf(
                moment(photo = true, words = false, voice = false, skin = "classic"),
                moment(photo = true, words = false, voice = false, skin = "test-photo"),
            )
        assertEquals(setOf(ObjectGrain.KRAFT), MomentObjects.grains(stubs, registry))

        val mixed =
            listOf(
                moment(photo = true, words = false, voice = false, skin = null),
                moment(photo = true, words = false, voice = false, skin = "classic"),
                moment(photo = true, words = false, voice = false, skin = "tag"),
            )
        assertEquals(setOf(ObjectGrain.KRAFT, ObjectGrain.FIBRE, ObjectGrain.PAPER), MomentObjects.grains(mixed))
    }

    @Test
    fun allowed() {
        assertEquals(listOf("instant", "old-print", "tag", "classic"), MomentObjects.allowed(photo).map { it.slug })
        assertEquals(listOf("tag", "telegram", "classic"), MomentObjects.allowed(words).map { it.slug })
        assertEquals(listOf("tag", "cassette", "classic"), MomentObjects.allowed(voice).map { it.slug })
    }

    @Test
    fun registered() {
        assertEquals(MomentObjects.TELEGRAM, MomentObjects.registered("telegram"))
        assertEquals(MomentObjects.CLASSIC, MomentObjects.registered("classic"))
        assertNull(MomentObjects.registered("future-model"))
    }

    @Test
    fun `the proposal weighs domains only with a photo`() {
        val photoWords = snapshot(photo = true, words = true, voice = false)
        assertEquals(MomentObjects.OLD_PRINT, MomentObjects.proposal(photoWords, setOf("family")))
        assertEquals(MomentObjects.TAG, MomentObjects.proposal(photoWords, setOf("travel")))
        assertEquals(MomentObjects.INSTANT, MomentObjects.proposal(photoWords, emptySet()))
        assertEquals(MomentObjects.TELEGRAM, MomentObjects.proposal(words, setOf("family")))
    }

    @Test
    fun `every registered slug is unique and every display name is set`() {
        val slugs = MomentObjects.all.map { it.slug }
        assertEquals(slugs.size, slugs.toSet().size)
        for (spec in MomentObjects.all) assertNotEquals(spec.slug, 0, spec.displayName)
    }

    @Test
    fun `only classic wears the card shell`() {
        assertEquals(listOf(MomentObjects.CLASSIC), MomentObjects.all.filter { it.wearsCardShell })
    }

    @Test
    fun `the registry is iOS's, in iOS's order`() {
        assertEquals(
            listOf("classic", "instant", "old-print", "tag", "telegram", "cassette"),
            MomentObjects.all.map { it.slug },
        )
    }

    // The gap Task 2 left: a detail WITH a voice reads the same hasVoice as the Path row with has_voice true.
    @Test
    fun `a detail with a voice and a Path row with a voice agree`() {
        val row =
            json
                .decodeFromString<List<PathMoment>>(PebbleSkinFixtures.pathRow("null").replace("\"has_voice\":false", "\"has_voice\":true"))
                .single()
        val voiced =
            "\"voice\":{\"id\":\"02886352-41ed-44fd-85d9-4211eefaffa3\"," +
                "\"storage_path\":\"907e7d76-00d3-4e53-82a3-4849bf0a9614/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a\"," +
                "\"duration_ms\":4200}"
        val detailJson = PebbleSkinFixtures.detailRow("null")
        assertTrue(detailJson.contains("\"voice\":null"))
        val detail = json.decodeFromString<MomentDetail>(detailJson.replace("\"voice\":null", voiced))
        val fromRow = MomentObjectSnapshot.from(row, null)
        val fromDetail = MomentObjectSnapshot.from(detail, null)
        assertTrue(fromRow.hasVoice)
        assertTrue(fromDetail.hasVoice)
        assertEquals(fromRow, fromDetail)
    }

    private companion object {
        // Payloads verbatim from iOS `MomentFixtures` and `MomentObjectsTests`, as MomentObjectSnapshotTest holds them.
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
