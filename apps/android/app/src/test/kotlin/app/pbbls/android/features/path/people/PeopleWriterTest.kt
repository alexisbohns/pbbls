package app.pbbls.android.features.path.people

import app.pbbls.android.core.data.DataError
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeReferenceDataService
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.postgrestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** What an older draft's people become, with the cases of the web's `pending-people.test.ts` over a moment that has its own. */
@OptIn(ExperimentalCoroutinesApi::class)
class PeopleWriterTest {
    private val writes = FakeMomentWriteService()
    private val refs = FakeReferenceDataService(hasLoaded = true)
    private val peopleWrites = PeopleWrites()
    private val writer = PeopleWriter(writes, refs, peopleWrites)

    /** The moment's people on the server; null when it cannot be read. */
    private var moment: List<String>? = listOf("s-lea")
    private var reads = 0
    private var settledUnderLock = false
    private var pending = listOf("s-tom")

    init {
        writes.onPeople = { moment = it }
    }

    /** One try, and what a flow does with its answer. */
    private suspend fun add(): DraftPeopleAnswer =
        writer
            .add(
                "m-1",
                pending = { pending },
                readPeople = {
                    reads += 1
                    moment
                },
                settle = { settledUnderLock = peopleWrites.lockOf("m-1").isLocked },
            ).also { pending = (it as? DraftPeopleAnswer.Kept)?.pending ?: emptyList() }

    private val sent get() = writes.people.map { it.second }

    @Test
    fun `they join the moment's people, sent whole, and leave the draft`() =
        runTest {
            assertEquals(DraftPeopleAnswer.Added(listOf("s-lea", "s-tom")), add())
            assertEquals(listOf("m-1" to listOf("s-lea", "s-tom")), writes.people)
            assertEquals(emptyList<String>(), pending)
        }

    @Test
    fun `the draft is settled before another write of the moment's people may start`() =
        runTest {
            add()
            assertTrue(settledUnderLock)
        }

    @Test
    fun `with nobody to add nothing is read nor written`() =
        runTest {
            pending = emptyList()
            assertEquals(DraftPeopleAnswer.Added(null), add())
            assertEquals(0, reads)
            assertTrue(sent.isEmpty())
            assertEquals(DraftPeopleAnswer.Added(listOf("s-lea")), writer.addHeld("m-1", emptyList(), listOf("s-lea")))
            assertEquals(DraftPeopleAnswer.Added(null), writer.addHeld("m-1", emptyList(), null))
        }

    @Test
    fun `someone the moment already has is not written again, and leaves the draft`() =
        runTest {
            moment = listOf("s-tom", "s-lea")
            assertEquals(DraftPeopleAnswer.Added(listOf("s-tom", "s-lea")), add())
            assertTrue(sent.isEmpty())
        }

    @Test
    fun `nothing is written when the moment's people cannot be read, and they stay in the draft`() =
        runTest {
            moment = null
            assertEquals(DraftPeopleAnswer.Kept(listOf("s-tom"), null), add())
            assertTrue(sent.isEmpty())
            assertEquals(listOf("s-tom"), pending)
        }

    @Test
    fun `someone noted on another device between two tries stays`() =
        runTest {
            writes.failOnPeople = postgrestException("nope", sqlState = "22023", status = HttpStatusCode.BadRequest)
            assertTrue(add() is DraftPeopleAnswer.Kept)
            moment = listOf("s-lea", "s-ana")
            add()
            assertEquals(listOf(listOf("s-lea", "s-ana", "s-tom")), sent)
        }

    @Test
    fun `a lost answer keeps them, is remembered for every screen, and is sent again though the moment shows them`() =
        runTest {
            writes.losePeopleAnswer = true
            val answer = add() as DraftPeopleAnswer.Kept
            assertEquals(listOf("s-tom"), answer.pending)
            assertEquals(setOf("s-tom"), peopleWrites.unsure("m-1"))
            assertEquals(listOf("s-lea", "s-tom"), moment)

            assertEquals(DraftPeopleAnswer.Added(listOf("s-lea", "s-tom")), add())
            assertEquals(List(2) { listOf("s-lea", "s-tom") }, sent)
            assertTrue(peopleWrites.unsure("m-1").isEmpty())
            assertFalse("the page has its list again", peopleWrites.takeStalePage("m-1"))
        }

    @Test
    fun `a write another screen lost is not settled by a draft with nobody to add`() =
        runTest {
            peopleWrites.lost("m-1", setOf("s-ana"))
            pending = emptyList()
            add()
            assertTrue(sent.isEmpty())
            assertEquals(setOf("s-ana"), peopleWrites.unsure("m-1"))
        }

    @Test
    fun `someone gone leaves the draft only off a fresh list`() =
        runTest {
            pending = listOf("s-gone", "s-tom")
            refs.souls = emptyList()

            fun refuse() {
                writes.failOnPeople = postgrestException("soul_not_owned", sqlState = "42501", status = HttpStatusCode.Forbidden)
            }
            refuse()
            refs.refreshFails = true
            assertEquals(DraftPeopleAnswer.Kept(listOf("s-gone", "s-tom"), DataError.Conflict("soul_not_owned")), add())
            refuse()
            refs.refreshFails = false
            refs.soulsOnRefresh = listOf(UiFixtures.soul(id = "s-tom"))
            assertEquals(DraftPeopleAnswer.Kept(listOf("s-tom"), DataError.Conflict("soul_not_owned")), add())
            assertTrue("a refusal is an answer", peopleWrites.unsure("m-1").isEmpty())
            add()
            assertEquals(listOf(listOf("s-lea", "s-tom")), sent)
        }

    @Test
    fun `a second try waits for the write in flight, and has nothing left to send`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            writes.gate = gate
            backgroundScope.launch { add() }
            runCurrent()
            val second = async { add() }
            runCurrent()
            assertFalse(second.isCompleted)
            gate.complete(Unit)
            assertEquals(DraftPeopleAnswer.Added(null), second.await())
            assertEquals(1, sent.size)
            assertEquals(1, reads)
        }

    @Test
    fun `a second try writes when the one in flight failed, never at the same time`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            writes.gate = gate
            writes.failOnPeople = IOException("offline")
            val tries = List(3) { async { add() } }
            runCurrent()
            assertEquals("the others wait before they read", 1, reads)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf(true, false, false), tries.map { it.await() is DraftPeopleAnswer.Kept })
            assertEquals(listOf(listOf("s-lea", "s-tom")), sent)
        }

    @Test
    fun `every failed try can be made again`() =
        runTest {
            repeat(3) {
                writes.failOnPeople = IOException("offline")
                assertEquals(DraftPeopleAnswer.Kept(listOf("s-tom"), DataError.Network), add())
            }
            assertEquals(DraftPeopleAnswer.Added(listOf("s-lea", "s-tom")), add())
        }
}
