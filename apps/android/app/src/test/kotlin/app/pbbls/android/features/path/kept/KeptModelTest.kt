package app.pbbls.android.features.path.kept

import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.testing.UiFixtures.momentDetail
import app.pbbls.android.testing.UiFixtures.momentPebble
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.OffsetDateTime
import kotlin.coroutines.cancellation.CancellationException

/** The cases of `apps/web/lib/record/{kept,save-queue}.test.ts`. */
@OptIn(ExperimentalCoroutinesApi::class)
class KeptModelTest {
    private val noon = OffsetDateTime.parse("2026-12-24T12:00:00Z")
    private val photo = MomentSnap("snap-1", "user-1/snap-1")
    private val voice = VoiceNote("voice-1", "user-1/voice-1.m4a", 5_000)
    private val held =
        momentDetail(id = "ABC-1", name = "Le canal", description = "Il faisait froid", snaps = listOf(photo), pebble = null)
            .copy(happenedAt = noon)
    private val typed = KeptFields.of(held)

    // ---- Doors ----

    @Test
    fun `the doors come in order, each hidden once answered`() {
        val bare = momentDetail(pebble = null, souls = emptyList())
        assertEquals(listOf(KeptDoor.PEOPLE, KeptDoor.PEBBLE, KeptDoor.VOICE), keptDoors(bare, canRecord = true))
        assertEquals(
            listOf(KeptDoor.PEBBLE, KeptDoor.VOICE),
            keptDoors(bare.copy(souls = listOf(SoulRef("s-1", "Léa"))), canRecord = true),
        )
        assertEquals(listOf(KeptDoor.PEOPLE, KeptDoor.VOICE), keptDoors(bare.copy(pebble = momentPebble()), canRecord = true))
        assertEquals(listOf(KeptDoor.PEOPLE, KeptDoor.PEBBLE), keptDoors(bare.copy(voice = voice), canRecord = true))
        assertEquals("no microphone", listOf(KeptDoor.PEOPLE, KeptDoor.PEBBLE), keptDoors(bare, canRecord = false))
    }

    // ---- What a save sends ----

    /** What saving [typed] over [held] sends; null when nothing leaves. */
    private fun sentBy(
        held: MomentDetail,
        typed: KeptFields,
    ): MomentSavePayload? {
        var sent: MomentSavePayload? = null
        val hasMedia = held.snaps.isNotEmpty() || held.voice != null
        runBlocking { KeptFieldsSaver(held.id, KeptFields.of(held), { hasMedia }) { sent = it }.save(typed) }
        return sent
    }

    @Test
    fun `nothing changed sends nothing, blanks and fractions of a second aside`() {
        assertNull(sentBy(held, typed))
        assertNull(sentBy(held, typed.copy(name = " Le canal ", happenedAt = noon.plusNanos(400_000_000))))
        assertNull(sentBy(held.copy(name = null, description = null), typed.copy(name = " ", description = "")))
    }

    @Test
    fun `only what changed is sent, without the photos nor the voice`() {
        assertEquals(MomentSavePayload(id = "abc-1", name = "La Seine"), sentBy(held, typed.copy(name = " La Seine ")))
        assertEquals(MomentSavePayload(id = "abc-1", description = ""), sentBy(held, typed.copy(description = "")))
        val later = OffsetDateTime.parse("2026-12-24T08:00:00.900Z")
        val payload = sentBy(held, typed.copy(happenedAt = later))!!
        assertEquals(OffsetDateTime.parse("2026-12-24T08:00:00Z"), payload.happenedAt)
        assertNull(payload.name)
        assertNull(payload.description)
    }

    @Test
    fun `the same second in another zone is the same date`() {
        assertNull(sentBy(held, typed.copy(happenedAt = OffsetDateTime.parse("2026-12-24T13:00:00+01:00"))))
    }

    @Test
    fun `the name of a photo or a voice may go, that of a moment with nothing else may not`() {
        val cleared = typed.copy(name = "")
        assertEquals("", sentBy(held, cleared)?.name)
        assertEquals("", sentBy(held.copy(snaps = emptyList(), voice = voice), cleared)?.name)
        assertThrows(EmptyMomentException::class.java) { sentBy(held.copy(snaps = emptyList()), cleared) }
    }

    // ---- One page's saves ----

    private class Page(
        var hasMedia: Boolean = true,
        held: KeptFields,
    ) {
        val sent = mutableListOf<MomentSavePayload>()
        var fails: Exception? = null
        val saver =
            KeptFieldsSaver("m", held, { hasMedia }) { payload ->
                sent += payload
                fails?.let { throw it }
            }
    }

    @Test
    fun `a save is compared with the last one, not with the moment first read`() =
        runTest {
            val page = Page(held = KeptFields("", "", noon))
            page.saver.save(KeptFields("Le canal", "", noon))
            page.saver.save(KeptFields("Le canal", "", noon))
            page.saver.save(KeptFields("Le canal", "Froid", noon))
            page.saver.save(KeptFields("", "", noon))
            assertEquals(
                listOf(
                    MomentSavePayload(id = "m", name = "Le canal"),
                    MomentSavePayload(id = "m", description = "Froid"),
                    MomentSavePayload(id = "m", name = "", description = ""),
                ),
                page.sent,
            )
        }

    @Test
    fun `after a lost answer the text is sent again, even set back to what it was`() =
        runTest {
            val page = Page(held = typed)
            page.fails = IOException("offline")
            assertThrows(IOException::class.java) { runBlocking { page.saver.save(typed.copy(name = "La Seine")) } }
            assertEquals("nobody knows what is there", "Le canal", page.saver.changes(typed)?.name)
            page.fails = null
            page.saver.save(typed)
            assertEquals(MomentSavePayload(id = "m", name = "Le canal"), page.sent.last())
            assertNull(page.saver.changes(typed))
        }

    @Test
    fun `a text that would empty the moment is refused here, never dropped in silence`() =
        runTest {
            val page = Page(hasMedia = true, held = KeptFields("", "", noon))
            page.saver.save(KeptFields("", "Des mots", noon))
            page.hasMedia = false
            assertThrows(EmptyMomentException::class.java) {
                runBlocking { page.saver.save(KeptFields("", "D'autres mots", noon)) }
            }
            assertEquals(1, page.sent.size)
            page.hasMedia = true
            page.saver.save(KeptFields("", "D'autres mots", noon))
            assertEquals(2, page.sent.size)
        }

    @Test
    fun `what another device wrote replaces a field left alone here, and never one typed here`() {
        val page = Page(held = typed)
        val fresh = KeptFields("Le quai", "Réécrit ailleurs", noon.plusHours(1))
        val merged = page.saver.merge(typed.copy(name = "La Seine"), fresh)
        assertEquals(KeptFields("La Seine", "Réécrit ailleurs", noon.plusHours(1)), merged)
        assertEquals(MomentSavePayload(id = "m", name = "La Seine"), page.saver.changes(merged))
    }

    @Test
    fun `a read during a save keeps what it brought from another device`() =
        runTest {
            lateinit var saver: KeptFieldsSaver
            val typedHere = typed.copy(name = "La Seine")
            var merged = typedHere
            saver =
                KeptFieldsSaver("m", typed, { true }) {
                    merged = saver.merge(typedHere, typed.copy(description = "Réécrit ailleurs"))
                }
            saver.save(typedHere)
            assertEquals("Réécrit ailleurs", merged.description)
            assertNull("nothing goes back over it", saver.changes(merged))
        }

    // ---- The queue ----

    @Test
    fun `a flush waits for the last text typed`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val sent = mutableListOf<String>()
            val queue =
                SaveQueue<String>(this) {
                    sent += it
                    gate.await()
                }
            queue.edit("a")
            val first = async { queue.flush() }
            advanceUntilIdle()
            queue.edit("ab")
            queue.edit("abc")
            val second = async { queue.flush() }
            advanceUntilIdle()
            assertFalse(second.isCompleted)
            gate.complete(Unit)
            assertTrue(first.await() && second.await())
            assertEquals("an older text never follows a newer one", listOf("a", "abc"), sent)
        }

    @Test
    fun `a failed save keeps the text for the next flush`() =
        runTest {
            var fails = true
            val sent = mutableListOf<String>()
            val queue =
                SaveQueue<String>(this) {
                    sent += it
                    if (fails) throw IOException("offline")
                }
            queue.edit("a")
            assertFalse(queue.flush())
            fails = false
            assertTrue(queue.flush())
            assertEquals(listOf("a", "a"), sent)
        }

    @Test
    fun `a save whose request was dropped keeps the text, and the next one goes`() =
        runTest {
            var drops = true
            val sent = mutableListOf<String>()
            val queue =
                SaveQueue<String>(this) {
                    sent += it
                    if (drops) throw CancellationException("dropped")
                }
            queue.edit("a")
            assertTrue(runCatching { queue.flush() }.isFailure)
            drops = false
            assertTrue(queue.flush())
            assertEquals(listOf("a", "a"), sent)
        }

    @Test
    fun `a text typed while an older one fails takes its place`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val sent = mutableListOf<String>()
            val queue =
                SaveQueue<String>(this) {
                    sent += it
                    if (it == "a") {
                        gate.await()
                        throw IOException("offline")
                    }
                }
            queue.edit("a")
            val flushed = async { queue.flush() }
            advanceUntilIdle()
            queue.edit("ab")
            gate.complete(Unit)
            assertTrue(flushed.await())
            assertEquals(listOf("a", "ab"), sent)
            assertTrue(queue.flush())
            assertEquals("the older one is gone", 2, sent.size)
        }

    @Test
    fun `nothing typed sends nothing, and a save starts before the call returns`() =
        runTest {
            val sent = mutableListOf<String>()
            val queue = SaveQueue<String>(this) { sent += it }
            assertTrue(queue.flush())
            assertTrue(sent.isEmpty())
            queue.edit("a")
            queue.start()
            assertEquals("the app may be stopping", listOf("a"), sent)
            queue.edit("b")
            assertTrue(queue.flush())
            assertEquals(listOf("a", "b"), sent)
        }
}
