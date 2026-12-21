package app.pbbls.android.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The payloads iOS `CompletePebblePayloadEncodingTests` pins, verbatim: the wire is shared. */
class CompletePebbleSkinPayloadTest {
    private val momentId = "0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b"

    private val answers =
        PebbleAnswers(
            valence = Valence.HIGHLIGHT_MEDIUM,
            emotionId = "22222222-2222-4222-8222-222222222222",
            domainIds = listOf("33333333-3333-4333-8333-333333333333"),
        )

    private fun encoded(payload: PebbleCompletePayload): JsonObject =
        MomentWireJson.encodeToJsonElement(PebbleCompletePayload.serializer(), payload) as JsonObject

    @Test
    fun `the first call with a skin is the full completion plus the skin`() {
        val payload = PebbleCompletePayload.from(momentId, answers).copy(skin = "old-print")
        val expected =
            """
            {"moment_id":"0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b","emotion_id":"22222222-2222-4222-8222-222222222222",
             "intensity":2,"positiveness":1,"visibility":"secret",
             "domain_ids":["33333333-3333-4333-8333-333333333333"],"soul_ids":[],"collection_ids":[],"skin":"old-print"}
            """.trimIndent()
        assertEquals(Json.parseToJsonElement(expected), encoded(payload))
        assertEquals(
            setOf(
                "moment_id",
                "emotion_id",
                "intensity",
                "positiveness",
                "visibility",
                "domain_ids",
                "soul_ids",
                "collection_ids",
                "skin",
            ),
            encoded(payload).keys,
        )
    }

    @Test
    fun `the first call without a skin has no skin key`() {
        val payload = PebbleCompletePayload.from(momentId, answers)
        assertNull(payload.skin)
        assertFalse(encoded(payload).containsKey("skin"))
        assertTrue(encoded(payload).containsKey("emotion_id"))
    }

    @Test
    fun `the second call is exactly moment_id and skin`() {
        val expected = """{"moment_id":"0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b","skin":"telegram"}"""
        assertEquals(Json.parseToJsonElement(expected), encoded(PebbleCompletePayload.skinOnly(momentId, "telegram")))
    }

    @Test
    fun `moment_id alone is every other key omitted`() {
        val expected = """{"moment_id":"0b7c3f5e-2d41-4a8e-9f6b-1c2d3e4f5a6b"}"""
        assertEquals(Json.parseToJsonElement(expected), encoded(PebbleCompletePayload(momentId)))
    }
}
