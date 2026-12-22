package app.pbbls.android.features.path.complete

import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.complete.CompleteSkin.Existing
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.testing.UiFixtures
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ports of iOS `CompleteSkinTests`, and the cases Android adds for its own read. */
class CompleteSkinTest {
    @Test
    fun `no pebble on the moment - the first call sends the proposal`() {
        assertEquals("tag", CompleteSkin.firstCall("tag", Existing.None))
    }

    @Test
    fun `a pebble with no skin - the first call sends the proposal`() {
        assertEquals("tag", CompleteSkin.firstCall("tag", Existing.Pebble(null)))
        assertEquals("tag", CompleteSkin.kept("tag", Existing.Pebble(null)))
    }

    @Test
    fun `a pebble that already has a skin - the first call omits it`() {
        assertNull(CompleteSkin.firstCall("tag", Existing.Pebble("instant")))
        assertEquals("instant", CompleteSkin.kept("tag", Existing.Pebble("instant")))
    }

    @Test
    fun `a failed pre-write read - the first call sends the proposal`() {
        assertEquals("tag", CompleteSkin.firstCall("tag", Existing.Unknown))
        assertEquals("tag", CompleteSkin.kept("tag", Existing.Unknown))
    }

    @Test
    fun `the content a detail gives - the first snap and the voice`() {
        val detail = Json { ignoreUnknownKeys = true }.decodeFromString(MomentDetail.serializer(), TWO_SNAPS_AND_VOICE)
        val snapshot = MomentObjectSnapshot.from(detail, null)
        assertEquals("6f7265ea-320e-4231-b94c-1f3f37bdf18c/11111111-1111-4111-8111-111111111111", snapshot.photoPath)
        assertTrue(snapshot.hasVoice)
        assertEquals("On the train home.", snapshot.excerpt)
        assertEquals("old-print", CompleteSkin.proposal(detail, setOf("family")))
        assertEquals(Existing.None, CompleteSkin.existing(detail))
    }

    @Test
    fun `the flow's content feeds the proposal - photo and words, voice and no photo`() {
        val voice = VoiceNote(id = "v-1", storagePath = "user-1/v-1/voice.m4a", durationMs = 42_000)
        val voiced = UiFixtures.momentDetail(pebble = null, description = "  ", voice = voice)
        assertEquals("cassette", CompleteSkin.proposal(voiced, emptySet()))

        val photo =
            UiFixtures.momentDetail(
                pebble = null,
                description = "Rain.",
                snaps = listOf(MomentSnap(id = "s-1", storagePath = "user-1/s-1", sortOrder = 0)),
            )
        assertEquals("old-print", CompleteSkin.proposal(photo, setOf("family")))
        assertEquals("tag", CompleteSkin.proposal(photo, setOf("travel")))
        assertEquals("instant", CompleteSkin.proposal(photo, emptySet()))
    }

    @Test
    fun `a blank note is no words`() {
        val blank = UiFixtures.momentDetail(pebble = null, description = "  ")
        assertNull(MomentObjectSnapshot.from(blank, null).excerpt)
        assertEquals("tag", CompleteSkin.proposal(blank, emptySet()))
    }

    @Test
    fun `a photo's proposal is withheld while a picked domain is unknown`() {
        val photo =
            UiFixtures.momentDetail(pebble = null, snaps = listOf(MomentSnap(id = "s-1", storagePath = "user-1/s-1", sortOrder = 0)))
        val domains = listOf(Domain("d-1", "family", "Family", "Family"))
        assertEquals("old-print", CompleteSkin.proposalFor(photo, listOf("d-1"), domains))
        assertNull(CompleteSkin.proposalFor(photo, listOf("d-1"), emptyList()))
        assertNull(CompleteSkin.proposalFor(photo, listOf("d-1", "d-9"), domains))
        val bare = UiFixtures.momentDetail(pebble = null)
        assertEquals("tag", CompleteSkin.proposalFor(bare, listOf("d-9"), domains))
    }

    @Test
    fun `existing reads the stored skin, and a failed read is unknown`() {
        assertEquals(Existing.Unknown, CompleteSkin.existing(null))
        assertEquals(Existing.None, CompleteSkin.existing(UiFixtures.momentDetail(pebble = null)))
        assertEquals(Existing.Pebble("tag"), CompleteSkin.existing(storedWithSkin("tag")))
        assertEquals(Existing.Pebble(null), CompleteSkin.existing(storedWithSkin(null)))
    }

    private fun storedWithSkin(skin: String?) = UiFixtures.momentDetail(pebble = UiFixtures.momentPebble().copy(skin = skin))

    @Test
    fun `domain slugs skip ids that are not in the list`() {
        val domains = listOf(Domain("d-1", "family", "Family", "Family"), Domain("d-2", "travel", "Travel", "Travel"))
        assertEquals(setOf("travel"), CompleteSkin.domainSlugs(listOf("d-2", "d-9"), domains))
        assertEquals(emptySet<String>(), CompleteSkin.domainSlugs(listOf("d-9"), emptyList()))
    }

    private companion object {
        /** iOS `CompleteSkinTests.twoSnapsAndVoice`, verbatim. */
        const val TWO_SNAPS_AND_VOICE =
            """{"id":"da733068-331e-4152-b382-551fe60f1328","user_id":"6f7265ea-320e-4231-b94c-1f3f37bdf18c","name":"Voice note on the train","description":"On the train home.","happened_at":"2026-12-08T08:15:00+00:00","hidden_at":null,"created_at":"2026-12-08T00:36:37.075622+00:00","updated_at":"2026-12-08T00:36:37.075622+00:00","snaps":[{"id": "11111111-1111-4111-8111-111111111111", "sort_order": 0, "storage_path": "6f7265ea-320e-4231-b94c-1f3f37bdf18c/11111111-1111-4111-8111-111111111111"},{"id": "22222222-2222-4222-8222-222222222222", "sort_order": 1, "storage_path": "6f7265ea-320e-4231-b94c-1f3f37bdf18c/22222222-2222-4222-8222-222222222222"}],"pebble":null,"voice":{"id": "02886352-41ed-44fd-85d9-4211eefaffa3", "duration_ms": 42000, "storage_path": "6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a"}}"""
    }
}
