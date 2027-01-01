package app.pbbls.android.core.model

import app.pbbls.android.core.data.momentAudienceParams
import app.pbbls.android.core.data.momentSoulsParams
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.OffsetDateTime

class MomentPayloadEncodingTest {
    private val snap =
        PebbleSnapPayload(
            id = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d",
            storagePath = "3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d",
            sortOrder = 0,
        )
    private val at = OffsetDateTime.parse("2026-10-12T08:40:00.987+02:00")

    private fun encoded(payload: MomentSavePayload) = MomentWireJson.encodeToJsonElement(MomentSavePayload.serializer(), payload)

    @Test
    fun `capture sends name, whole-second date and the one snap`() {
        val expected =
            """
            {"name":"Swim at dawn","happened_at":"2026-10-12T06:40:00Z",
             "snaps":[{"id":"9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d","storage_path":"3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d","sort_order":0}]}
            """.trimIndent()
        assertEquals(Json.parseToJsonElement(expected), encoded(MomentSavePayload.capture("  Swim at dawn ", "", at, snap)))
    }

    @Test
    fun `a photo-only capture leaves the name out entirely`() {
        val expected =
            """{"happened_at":"2026-10-12T06:40:00Z","snaps":[{"id":"9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d","storage_path":"3f0a9c1e-5b7d-4e21-8c44-0a1b2c3d4e5f/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d","sort_order":0}]}"""
        assertEquals(Json.parseToJsonElement(expected), encoded(MomentSavePayload.capture("   ", "  ", at, snap)))
    }

    @Test
    fun `a name-only capture leaves snaps out`() {
        assertEquals(
            Json.parseToJsonElement("""{"name":"Walk","happened_at":"2026-10-12T06:40:00Z"}"""),
            encoded(MomentSavePayload.capture("Walk", "", at, null)),
        )
    }

    @Test
    fun `capture sends the words trimmed, between the name and the date`() {
        val expected =
            """{"name":"Coffee with Léa","description":"We sat by the canal.\nUntil the light went.","happened_at":"2026-10-12T06:40:00Z"}"""
        assertEquals(
            Json.parseToJsonElement(expected),
            encoded(MomentSavePayload.capture("Coffee with Léa", "  We sat by the canal.\nUntil the light went.\n ", at, null)),
        )
    }

    @Test
    fun `a blank description is left out, even beside a photo`() {
        val json = encoded(MomentSavePayload.capture("Walk", " \n ", at, snap)).toString()
        assertEquals(false, json.contains("description"))
    }

    @Test
    fun `an edit sends every moment key, empty strings to clear, and the whole snap set`() {
        val expected =
            """{"id":"m-1","name":"","description":"","happened_at":"2026-10-12T06:40:00Z","snaps":[]}"""
        assertEquals(
            Json.parseToJsonElement(expected),
            encoded(MomentSavePayload.edit(id = "m-1", name = " ", description = "\n", happenedAt = at, snaps = emptyList())),
        )
    }

    private val voice =
        VoiceSavePayload(
            id = "02886352-41ed-44fd-85d9-4211eefaffa3",
            storagePath = "6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a",
            durationMs = 42_000,
        )

    @Test
    fun `an untouched voice sends neither key`() {
        val edit = encoded(MomentSavePayload.edit(id = "m-1", name = "x", description = "", happenedAt = at, snaps = emptyList()))
        val capture = encoded(MomentSavePayload.capture("Walk", "", at, null))
        for (json in listOf(edit.toString(), capture.toString())) {
            assertEquals(false, json.contains("voice"))
        }
    }

    @Test
    fun `a new voice sends the three snake_case keys and no removal`() {
        val expected =
            """{"id":"m-1","name":"","description":"","happened_at":"2026-10-12T06:40:00Z","snaps":[],
             "voice":{"id":"02886352-41ed-44fd-85d9-4211eefaffa3","storage_path":"6f7265ea-320e-4231-b94c-1f3f37bdf18c/02886352-41ed-44fd-85d9-4211eefaffa3/voice.m4a","duration_ms":42000}}"""
        val payload =
            MomentSavePayload.edit(
                id = "m-1",
                name = " ",
                description = "\n",
                happenedAt = at,
                snaps = emptyList(),
                voice = voice,
            )
        assertEquals(Json.parseToJsonElement(expected), encoded(payload))
        assertEquals(false, encoded(payload).toString().contains("remove_voice"))

        val capture = encoded(MomentSavePayload.capture("Walk", "", at, null, voice = voice)).toString()
        assertEquals(true, capture.contains(""""duration_ms":42000"""))
    }

    @Test
    fun `a removal sends remove_voice true and no voice`() {
        val expected = """{"id":"m-1","name":"x","description":"","happened_at":"2026-10-12T06:40:00Z","snaps":[],"remove_voice":true}"""
        val payload =
            MomentSavePayload.edit(
                id = "m-1",
                name = "x",
                description = "",
                happenedAt = at,
                snaps = emptyList(),
                removeVoice = true,
            )
        assertEquals(Json.parseToJsonElement(expected), encoded(payload))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a voice and a removal together are refused`() {
        MomentSavePayload.edit(
            id = "m-1",
            name = "x",
            description = "",
            happenedAt = at,
            snaps = emptyList(),
            voice = voice,
            removeVoice = true,
        )
    }

    private fun wire(p: PebbleCompletePayload) = MomentWireJson.encodeToString(PebbleCompletePayload.serializer(), p)

    private val sentence =
        SentenceDraft(3, -1, listOf("E-MAIN", "e-second"), listOf("D-2", "d-1"), collectionId = null, pendingSoulIds = listOf("s-1"))

    /** An empty list would erase the collections of a pebble made meanwhile on another device. */
    @Test
    fun `a sentence sends its emotions whole, the main one first, and no collection key when none was chosen`() {
        assertEquals(
            """{"moment_id":"m","intensity":3,"positiveness":-1,"domain_ids":["d-2","d-1"],"emotion_ids":["e-main","e-second"]}""",
            wire(PebbleCompletePayload.from("M", sentence)),
        )
    }

    @Test
    fun `a sentence with a collection sends it`() {
        assertEquals(
            """{"moment_id":"m","intensity":3,"positiveness":-1,"domain_ids":["d-2","d-1"],"collection_ids":["c-1"],"emotion_ids":["e-main"]}""",
            wire(PebbleCompletePayload.from("m", sentence.copy(emotionIds = listOf("e-main"), collectionId = "C-1"))),
        )
    }

    @Test
    fun `an incomplete sentence is never a payload`() {
        for (missing in listOf(
            sentence.copy(intensity = null),
            sentence.copy(positiveness = null),
            sentence.copy(emotionIds = emptyList()),
            sentence.copy(domainIds = emptyList()),
        )) {
            assertThrows(IllegalArgumentException::class.java) { PebbleCompletePayload.from("m", missing) }
        }
    }

    private val stored = PebbleEdit(sentence.copy(emotionIds = listOf("e-main"), pendingSoulIds = emptyList()), listOf("c-1"))

    /**
     * People belong to the moment (#1871), who sees it to `set_moment_audience`, the card to its picker: a stale pebble write
     * must never bring back someone taken off, nor share again what was withdrawn.
     */
    @Test
    fun `no pebble write carries people, who can see the moment, or a card it was not asked for`() {
        val create = wire(PebbleCompletePayload.from("m", sentence.copy(collectionId = "c-1")))
        val edit = wire(PebbleCompletePayload.edit("m", PebbleEdit(sentence, emptyList()), listOf(stored)))
        for (body in listOf(create, edit, wire(PebbleCompletePayload.skinOnly("m", "tag")))) {
            for (key in listOf("soul_ids", "new_souls", "visibility", "new_collections", "glyph")) {
                assertFalse(body, body.contains("\"$key"))
            }
        }
        for (body in listOf(create, edit)) assertFalse(body, body.contains("\"skin\""))
    }

    @Test
    fun `set_moment_souls sends the whole set, lowercased, and an empty one for nobody`() {
        assertEquals(
            Json.parseToJsonElement(
                """
                {"p_moment_id":"847f4ab7-ce89-4cce-b643-195f864743c4",
                 "p_soul_ids":["83a4489c-b437-4d2d-b7ea-20deabcc463b","a1a2085e-59bb-4920-9a97-6f5a08333ea0"]}
                """.trimIndent(),
            ),
            momentSoulsParams(
                "847F4AB7-CE89-4CCE-B643-195F864743C4",
                listOf("83A4489C-B437-4D2D-B7EA-20DEABCC463B", "a1a2085e-59bb-4920-9a97-6f5a08333ea0"),
            ),
        )
        assertEquals("""{"p_moment_id":"m","p_soul_ids":[]}""", momentSoulsParams("m", emptyList()).toString())
    }

    @Test
    fun `set_moment_audience names people at that level only, and carries the photo answer`() {
        val people = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-2", "c-1"), photosShared = true)
        assertEquals(
            Json.parseToJsonElement("""{"p_moment_id":"m","p_audience":"people","p_connection_ids":["c-1","c-2"],"p_share_photos":true}"""),
            momentAudienceParams("m", people),
        )
        assertEquals(
            Json.parseToJsonElement("""{"p_moment_id":"m","p_audience":"public","p_share_photos":true}"""),
            momentAudienceParams("m", MomentSharing.of(MomentAudience.PUBLIC, setOf("c-1"), photosShared = true)),
        )
        assertEquals(
            Json.parseToJsonElement("""{"p_moment_id":"m","p_audience":"secret","p_share_photos":false}"""),
            momentAudienceParams("m", MomentSharing.of(MomentAudience.SECRET, setOf("c-1"), photosShared = true)),
        )
    }
}
