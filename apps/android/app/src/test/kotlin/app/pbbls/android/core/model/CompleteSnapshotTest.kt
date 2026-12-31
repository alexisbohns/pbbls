package app.pbbls.android.core.model

import app.pbbls.android.core.data.CompleteSnapshotStore
import app.pbbls.android.core.data.OwnedCompleteSnapshot
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompleteSnapshotTest {
    private val answers =
        PebbleAnswers(
            valence = Valence.LOWLIGHT_SMALL,
            emotionId = "e-1",
            domainIds = listOf("d-1", "d-2"),
            soulIds = listOf("s-1", "s-gone"),
            collectionId = "c-gone",
        )

    @Test
    fun `answers round-trip through the snapshot`() {
        assertEquals(answers, CompleteSnapshot.from(answers).toAnswers(knownDomainIds = null))
    }

    @Test
    fun `a snapshot stored with the old single domain_id restores it`() {
        val old = """{"emotion_id":"e-1","domain_id":"d1","soul_ids":["s-1"]}"""
        val snapshot = Json.decodeFromString(CompleteSnapshot.serializer(), old)
        assertFalse(snapshot.isEmpty)
        assertEquals(listOf("d1"), snapshot.toAnswers(knownDomainIds = null).domainIds)
        val rewritten = CompleteSnapshot.from(snapshot.toAnswers(knownDomainIds = null))
        assertFalse(Json.encodeToString(CompleteSnapshot.serializer(), rewritten).contains("\"domain_id\""))
    }

    @Test
    fun `a domain that is gone is dropped on restore, and unknown reference data keeps every id`() {
        val known = setOf("d-2")
        assertEquals(listOf("d-2"), CompleteSnapshot.from(answers).toAnswers(known).domainIds)
        assertEquals(listOf("d-1", "d-2"), CompleteSnapshot.from(answers).toAnswers(knownDomainIds = null).domainIds)
    }

    @Test
    fun `a restored draft that loses its only domain is not complete`() {
        val only = PebbleAnswers(valence = Valence.LOWLIGHT_SMALL, emotionId = "e-1", domainIds = listOf("d-gone"))
        val known = setOf("d-1")
        val restored = CompleteSnapshot.from(only).toAnswers(known)
        assertEquals(emptyList<String>(), restored.domainIds)
        assertFalse(restored.isComplete)
        val model =
            app.pbbls.android.features.path.complete
                .CompleteFlowModel(haptic = {})
        model.resume(restored)
        assertEquals(app.pbbls.android.features.path.complete.CompleteStep.LIFE, model.step)
        assertFalse(model.state.value.isAnswered)
    }

    @Test
    fun `a valence alone is input, since nothing seeds it any more`() {
        assertFalse(CompleteSnapshot.from(PebbleAnswers(valence = Valence.NEUTRAL_MEDIUM)).isEmpty)
        assertFalse(CompleteSnapshot.from(PebbleAnswers(valence = Valence.LOWLIGHT_SMALL)).isEmpty)
    }

    @Test
    fun `the default grade alone is not input`() {
        assertTrue(CompleteSnapshot.from(PebbleAnswers()).isEmpty)
    }

    @Test
    fun `a snapshot with a valence restores it and one without restores none`() {
        val with = CompleteSnapshot.from(PebbleAnswers(valence = Valence.HIGHLIGHT_LARGE, emotionId = "e-1"))
        assertEquals(Valence.HIGHLIGHT_LARGE, with.toAnswers(knownDomainIds = null).valence)
        val without = CompleteSnapshot.from(PebbleAnswers(emotionId = "e-1"))
        assertNull(without.toAnswers(knownDomainIds = null).valence)
        assertEquals("e-1", without.toAnswers(knownDomainIds = null).emotionId)
    }

    @Test
    fun `a valence alone survives the store's round trip`() {
        val owned = OwnedCompleteSnapshot("user-1", CompleteSnapshot.from(PebbleAnswers(valence = Valence.HIGHLIGHT_MEDIUM)))
        val decoded =
            Json.decodeFromString(
                OwnedCompleteSnapshot.serializer(),
                Json.encodeToString(OwnedCompleteSnapshot.serializer(), owned),
            )
        assertEquals(Valence.HIGHLIGHT_MEDIUM, decoded.restorableFor("user-1")?.toAnswers(knownDomainIds = null)?.valence)
    }

    @Test
    fun `a snapshot is only restorable for the user who wrote it`() {
        val owned = OwnedCompleteSnapshot(ownerId = "user-1", snapshot = CompleteSnapshot.from(answers))
        assertEquals(owned.snapshot, owned.restorableFor("user-1"))
        assertNull(owned.restorableFor("user-2"))
    }

    /** The web's keys, so one description serves the three clients. */
    @Test
    fun `the stored shape is stable, with nothing but what was picked`() {
        val full = SentenceDraft(1, -1, listOf("E-1", "e-2"), listOf("d-1", "d-2"), "c-1", listOf("s-1", "s-2"))
        assertEquals(
            Json.parseToJsonElement(
                """
                {"ownerId":"user-1","snapshot":{"intensity":1,"positiveness":-1,"emotion_ids":["e-1","e-2"],
                 "domain_ids":["d-1","d-2"],"soul_ids":["s-1","s-2"],"collection_ids":["c-1"]}}
                """.trimIndent(),
            ),
            Json.parseToJsonElement(stored(CompleteSnapshot.from(full))),
        )
        assertEquals(
            """{"ownerId":"user-1","snapshot":{"positiveness":0}}""",
            stored(CompleteSnapshot.from(SentenceDraft(positiveness = 0))),
        )
    }

    private fun stored(snapshot: CompleteSnapshot) =
        Json.encodeToString(OwnedCompleteSnapshot.serializer(), OwnedCompleteSnapshot("user-1", snapshot))

    /** As the store reads it. */
    private fun read(body: String): CompleteSnapshot =
        Json { ignoreUnknownKeys = true }
            .decodeFromString(OwnedCompleteSnapshot.serializer(), """{"ownerId":"user-1","snapshot":$body}""")
            .snapshot

    private fun sentence(body: String) = read(body).toSentence(knownDomainIds = null)

    private val emotion = "332cabe9-c76d-d737-bba6-f2d7024de808"
    private val domain = "5b0c3d3e-1111-4c6a-9a3a-0d6c2f1e2a10"
    private val soul = "a1b2c3d4-0000-4000-8000-000000000001"
    private val collection = "c0c0c0c0-0000-4000-8000-000000000002"
    private val webHead = """"owner_id":"907e7d76-00d3-4e53-82a3-4849bf0a9614","moment_id":"492238c2-e6c2-4cea-943b-26ea8e16b961""""

    private val everything = SentenceDraft(3, -1, listOf(emotion), listOf(domain), collection, listOf(soul))

    @Test
    fun `the web's bodies read as the web reads them, today's and an older build's`() {
        assertEquals(
            everything,
            sentence(
                """{$webHead,"intensity":3,"positiveness":-1,"emotion_ids":["$emotion"],"domain_ids":["$domain"],""" +
                    """"soul_ids":["$soul"],"collection_ids":["$collection"]}""",
            ),
        )
        assertEquals(
            SentenceDraft(2, 0, listOf(emotion), listOf(domain)),
            sentence(
                """{$webHead,"intensity":2,"positiveness":0,"emotion_id":"$emotion","domain_ids":["$domain"],""" +
                    """"collection_ids":[],"visibility":"secret"}""",
            ),
        )
        assertEquals(
            everything,
            sentence(
                """{$webHead,"intensity":3,"positiveness":-1,"emotion_id":"$emotion","domain_ids":["$domain"],""" +
                    """"soul_ids":["$soul"],"collection_ids":["$collection"]}""",
            ),
        )
    }

    @Test
    fun `explicit nulls are absent answers, whichever key holds them`() {
        val nulls =
            """{$webHead,"intensity":null,"positiveness":null,"emotion_ids":null,"emotion_id":null,"domain_ids":null,""" +
                """"domain_id":null,"soul_ids":null,"collection_ids":null,"collection_id":null}"""
        assertTrue(read(nulls).isEmpty)
        assertEquals(
            SentenceDraft(positiveness = 1, emotionIds = listOf(emotion), collectionId = collection),
            sentence(
                """{"intensity":null,"positiveness":1,"emotion_ids":null,"emotion_id":"$emotion","domain_ids":null,""" +
                    """"soul_ids":null,"collection_ids":null,"collection_id":"$collection"}""",
            ),
        )
    }

    /** What the build before the sentence wrote, byte for byte. */
    @Test
    fun `today's Android draft loses nothing, and is written back with the web's keys`() {
        val today =
            """{"intensity":3,"positiveness":-1,"emotion_id":"$emotion","domain_ids":["$domain"],""" +
                """"soul_ids":["$soul"],"collection_id":"$collection"}"""
        assertEquals(everything, sentence(today))
        val rewritten = stored(read(today))
        assertTrue(
            rewritten,
            rewritten.contains(""""emotion_ids":["$emotion"]""") && rewritten.contains(""""collection_ids":["$collection"]"""),
        )
        assertFalse(rewritten, rewritten.contains("\"emotion_id\"") || rewritten.contains("\"collection_id\""))
    }

    @Test
    fun `an older Android draft with one domain keeps it`() {
        assertEquals(listOf("d1"), sentence("""{"emotion_id":"e-1","domain_id":"d1","soul_ids":["s-1"]}""").domainIds)
    }

    @Test
    fun `an unusable answer is dropped rather than the whole draft`() {
        assertEquals(
            SentenceDraft(emotionIds = listOf(emotion)),
            sentence(
                """{"intensity":7,"positiveness":"1","emotion_id":"$emotion","domain_ids":"d","soul_ids":[1,null,{}],"collection_ids":{}}""",
            ),
        )
    }

    @Test
    fun `an untouched sentence is no draft, and each answer alone is one`() {
        assertTrue(CompleteSnapshot.from(SentenceDraft()).isEmpty)
        val alone =
            listOf(
                SentenceDraft(intensity = 1),
                SentenceDraft(positiveness = -1),
                SentenceDraft(positiveness = 0),
                SentenceDraft(emotionIds = listOf("f", "e")),
                SentenceDraft(domainIds = listOf("d")),
                SentenceDraft(collectionId = "c"),
                SentenceDraft(pendingSoulIds = listOf("s")),
            )
        for (draft in alone) {
            val snapshot = CompleteSnapshot.from(draft)
            assertFalse("$draft", snapshot.isEmpty)
            val back = Json.decodeFromString(OwnedCompleteSnapshot.serializer(), stored(snapshot)).restorableFor("user-1")
            assertEquals(draft, back?.toSentence(knownDomainIds = null))
        }
    }

    @Test
    fun `two emotions at most, each once, three domains, one collection`() {
        val draft =
            sentence(
                """{"emotion_ids":["a","a","b","c"],"domain_ids":["d1","d2","d3","d4"],"collection_ids":["c1","c2"]}""",
            )
        assertEquals(SentenceDraft(emotionIds = listOf("a", "b"), domainIds = listOf("d1", "d2", "d3"), collectionId = "c1"), draft)
    }

    /** A list may be old, or not there yet: only the server's refusal proves something gone. */
    @Test
    fun `a collection, a person or an emotion this phone does not know is kept`() {
        val draft = SentenceDraft(1, 0, listOf("e-new"), listOf("d-1"), "c-other-device", listOf("s-new"))
        assertEquals(draft, CompleteSnapshot.from(draft).toSentence(knownDomainIds = setOf("d-1")))
        assertEquals("c-other-device", CompleteSnapshot.from(draft).toAnswers(knownDomainIds = setOf("d-1")).collectionId)
    }

    @Test
    fun `a retired domain leaves before the draft is cut to three`() {
        val draft = SentenceDraft(domainIds = listOf("d-gone", "d1", "d2", "d3"))
        assertEquals(listOf("d1", "d2", "d3"), CompleteSnapshot.from(draft).toSentence(setOf("d1", "d2", "d3")).domainIds)
        assertEquals("no list says nothing", listOf("d-gone", "d1", "d2"), CompleteSnapshot.from(draft).toSentence(emptySet()).domainIds)
    }

    @Test
    fun `people dealt with leave the draft, the others and the answers stay`() {
        val snapshot = CompleteSnapshot.from(everything.copy(pendingSoulIds = listOf(soul, "s-tom")))
        assertEquals(listOf("s-tom"), snapshot.withoutPeople(listOf(soul.uppercase())).soulIds)
        assertEquals(snapshot, snapshot.withoutPeople(listOf("s-other")))
        assertEquals(everything.copy(pendingSoulIds = emptyList()), snapshot.withoutPeople(listOf(soul, "s-tom")).toSentence(null))
        assertTrue(CompleteSnapshot(soulIds = listOf(soul)).withoutPeople(listOf(soul)).isEmpty)
    }

    @Test
    fun `keys are per moment and lowercase`() {
        assertEquals(
            "completeSnapshot.7d1f6a2e-0c4b-4e8a-9b51-2f3c4d5e6f70",
            CompleteSnapshotStore.key("7D1F6A2E-0C4B-4E8A-9B51-2F3C4D5E6F70"),
        )
    }
}
