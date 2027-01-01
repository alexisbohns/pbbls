package app.pbbls.android.core.model

import app.pbbls.android.core.model.MomentProductionPayloadTest.Companion.VIEW_SECOND
import app.pbbls.android.core.model.MomentProductionPayloadTest.Companion.V_MOMENTS_FULL_COMPLETED
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An edit never erases what the person did not touch. The pebble is production's own row, with what the web and the older
 * builds store and this phone could not make: a second emotion, four domains, two collections.
 */
class PebbleEditTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun read(vararg changes: Pair<String, String>): PebbleEdit {
        val body =
            changes.fold(V_MOMENTS_FULL_COMPLETED) { body, (from, to) ->
                assertEquals(from, 1, body.split(from).size - 1)
                body.replace(from, to)
            }
        return PebbleEdit.from(requireNotNull(json.decodeFromString<List<MomentDetail>>(body).single().pebble))
    }

    private val rich =
        read(
            "\"positiveness\": 0}" to "\"positiveness\": 0, $VIEW_SECOND}",
            "\"domains\": [" to
                "\"domains\": [" + DOMAINS.joinToString("") { """{"id": "$it", "name": "D", "slug": "d", "label": "L"}, """ },
            "\"glyph_id\": null}]" to "\"glyph_id\": null}, {\"id\": \"$OTHER_COLLECTION\", \"name\": \"Maya\", \"glyph_id\": null}]",
        )

    private fun PebbleEdit.with(change: SentenceDraft.() -> SentenceDraft) = copy(sentence = sentence.change())

    private fun wire(
        edited: PebbleEdit,
        vararg possible: PebbleEdit = arrayOf(rich),
    ) = MomentWireJson.encodeToString(PebbleCompletePayload.serializer(), PebbleCompletePayload.edit(MOMENT, edited, possible.toList()))

    @Test
    fun `the whole pebble is read, both emotions, the main one first`() {
        assertEquals(SentenceDraft(2, 0, listOf(AWE, DISGUST), DOMAINS + COMMUNITY), rich.sentence)
        assertEquals(listOf(COLLECTION, OTHER_COLLECTION), rich.collectionIds)
    }

    @Test
    fun `a pebble with one emotion reads as such`() {
        val plain = read()
        assertEquals(listOf(AWE), plain.sentence.emotionIds)
        assertEquals(listOf(COLLECTION), plain.collectionIds)
    }

    /** What was not touched here may have changed on another device since. */
    @Test
    fun `an answer that changed is sent alone`() {
        assertEquals("""{"moment_id":"$MOMENT","intensity":3}""", wire(rich.with { copy(intensity = 3) }))
        assertEquals("""{"moment_id":"$MOMENT","positiveness":-1}""", wire(rich.with { copy(positiveness = -1) }))
    }

    /** The emotions go whole: `emotion_id` alone would leave the server to guess what became of the second. */
    @Test
    fun `a second emotion taken off is left out of the whole answer`() {
        assertEquals(
            """{"moment_id":"$MOMENT","emotion_ids":["$DISGUST"]}""",
            wire(rich.with { copy(emotionIds = listOf(DISGUST)) }),
        )
    }

    @Test
    fun `domains that changed are sent whole, the untouched ones among them`() {
        val body = wire(rich.with { copy(domainIds = domainIds - DOMAINS[1]) })
        assertEquals("""{"moment_id":"$MOMENT","domain_ids":["${DOMAINS[0]}","${DOMAINS[2]}","$COMMUNITY"]}""", body)
    }

    @Test
    fun `a collection picked replaces them, and none sends an explicit empty list`() {
        val picked = PebbleCompletePayload.edit(MOMENT, rich.copy(collectionIds = listOf("C-9")), listOf(rich))
        assertEquals(listOf("c-9"), picked.collectionIds)
        assertNull(picked.domainIds)
        assertEquals(
            """{"moment_id":"$MOMENT","collection_ids":[]}""",
            wire(rich.copy(collectionIds = emptyList())),
        )
    }

    @Test
    fun `the order of the emotions is a change, that of the domains and collections is not`() {
        assertTrue(rich.differsFrom(rich.with { copy(emotionIds = emotionIds.reversed()) }))
        assertFalse(
            rich.differsFrom(rich.with { copy(domainIds = domainIds.reversed()) }.copy(collectionIds = rich.collectionIds.reversed())),
        )
        assertTrue(rich.differsFrom(rich.with { copy(positiveness = 1) }))
        assertTrue(rich.differsFrom(rich.copy(collectionIds = emptyList())))
    }

    /** The write may have landed without its answer: putting the old domains back must say so, or the new ones stay. */
    @Test
    fun `after a lost answer, what it may have written is sent again, back to the first answers too`() {
        val lost = rich.with { copy(domainIds = listOf(COMMUNITY)) }.copy(collectionIds = emptyList())
        val back = PebbleCompletePayload.edit(MOMENT, rich, listOf(rich, lost))
        assertEquals(rich.sentence.domainIds, back.domainIds)
        assertEquals(rich.collectionIds, back.collectionIds)
        assertNull("never sent, so never in doubt", back.intensity ?: back.positiveness ?: back.emotionIds)

        val feeling = rich.with { copy(intensity = 1, positiveness = 1, emotionIds = listOf(DISGUST)) }
        val putBack = PebbleCompletePayload.edit(MOMENT, rich, listOf(rich, feeling))
        assertEquals(Triple(2, 0, listOf(AWE, DISGUST)), Triple(putBack.intensity, putBack.positiveness, putBack.emotionIds))
    }

    /** After a lost answer: a pebble that says what was sent was saved. What was not sent is not looked at. */
    @Test
    fun `a pebble holds what was sent when each key sent is what it says`() {
        val pebble = requireNotNull(json.decodeFromString<List<MomentDetail>>(V_MOMENTS_FULL_COMPLETED).single().pebble)
        val nothing = PebbleCompletePayload(MOMENT)
        assertTrue(nothing.isHeldBy(pebble))
        assertTrue(
            nothing
                .copy(
                    intensity = 2,
                    positiveness = 0,
                    emotionIds = listOf(AWE),
                    domainIds = listOf(COMMUNITY),
                    collectionIds = listOf(COLLECTION),
                ).isHeldBy(pebble),
        )
        listOf(
            nothing.copy(intensity = 3),
            nothing.copy(positiveness = 1),
            nothing.copy(emotionIds = listOf(AWE, DISGUST)),
            nothing.copy(domainIds = DOMAINS),
            nothing.copy(collectionIds = emptyList()),
        ).forEach { assertFalse("$it", it.isHeldBy(pebble)) }
    }

    @Test
    fun `an incomplete edit is never a payload`() {
        assertThrows(IllegalArgumentException::class.java) { wire(rich.with { copy(emotionIds = emptyList()) }) }
        assertThrows(IllegalArgumentException::class.java) { wire(rich.with { copy(domainIds = emptyList()) }) }
    }

    private companion object {
        const val MOMENT = "a951736e-9a07-4605-bf13-e779d6f0d43a"
        const val AWE = "50a68890-f6bb-e67a-6655-e84ff0b71f49"
        const val DISGUST = "332cabe9-c76d-d737-bba6-f2d7024de808"
        const val COMMUNITY = "55a005c8-e2af-4f40-ad19-bd6914bee484"
        const val COLLECTION = "da4ecafe-8b23-4135-91ea-2d900883c8f8"
        const val OTHER_COLLECTION = "0d7e0f1c-52a4-4c56-9d1f-7b1c7f0a4f11"
        val DOMAINS =
            listOf(
                "1b1f3c52-7d0e-4c8a-8a55-000000000001",
                "1b1f3c52-7d0e-4c8a-8a55-000000000002",
                "1b1f3c52-7d0e-4c8a-8a55-000000000003",
            )
    }
}
