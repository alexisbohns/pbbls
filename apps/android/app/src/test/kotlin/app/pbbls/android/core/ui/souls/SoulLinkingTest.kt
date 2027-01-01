package app.pbbls.android.core.ui.souls

import app.pbbls.android.R
import app.pbbls.android.core.model.Glyph
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.core.model.SoulWithGlyph
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeConnectionsService.LinkFault
import app.pbbls.android.testing.FakeLinkDeclines
import app.pbbls.android.testing.connection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cases of `SoulLinkingTests.swift`: "Is Inès also your connection?" while noting who was there (F16). */
@OptIn(ExperimentalCoroutinesApi::class)
class SoulLinkingTest {
    private val ines = connection("c-ines", "Inès Moreau")
    private val tom = connection("c-tom", "Tom")
    private val declines = FakeLinkDeclines()

    private fun server(vararg people: SoulLink = arrayOf(SoulLink("s-ines", "Inès"), SoulLink("s-tom", "Tom"))) =
        FakeConnectionsService(listOf(ines, tom)).apply { links = people.toList() }

    private fun TestScope.linking(
        server: FakeConnectionsService,
        before: List<String> = emptyList(),
        account: String = "user-1",
    ): SoulLinking =
        SoulLinking(before, account, server, declines, this).also {
            it.load()
            advanceUntilIdle()
        }

    private fun soul(
        id: String,
        name: String,
    ) = SoulWithGlyph(id = id, name = name, glyphId = "g", glyph = Glyph(id = "g", strokes = emptyList(), viewBox = "0 0 100 100"))

    private fun FakeConnectionsService.connectionOf(soulId: String) = links.first { it.id == soulId }.connectionId

    private fun SoulLinking.ask(vararg staged: String) = question(staged.toList())

    @Test
    fun `Yes links once however many taps, then offers Undo`() =
        runTest {
            val server = server()
            val model = linking(server)
            val question = model.ask("s-ines")!!
            assertEquals("Inès", question.name)
            assertEquals(ines, question.connection)
            assertFalse(model.isLinked("s-ines"))
            repeat(3) { model.link(question) }
            advanceUntilIdle()
            model.link(question)
            advanceUntilIdle()
            assertEquals(listOf("s-ines" to "c-ines"), server.linkWrites)
            assertTrue(model.isLinked("s-ines"))
            assertEquals(question, model.made)
            assertNull(model.ask("s-ines"))
        }

    @Test
    fun `Undo takes back this link alone, and does not ask again`() =
        runTest {
            val server = server()
            val model = linking(server)
            model.link(model.ask("s-ines")!!)
            advanceUntilIdle()
            model.made?.let(model::undo)
            model.made?.let(model::undo)
            advanceUntilIdle()
            assertEquals(listOf("s-ines" to "c-ines", "s-ines" to null), server.linkWrites)
            assertNull(model.made)
            assertFalse(model.isLinked("s-ines"))
            assertNull(model.ask("s-ines"))
        }

    @Test
    fun `Undo leaves a link changed elsewhere since`() =
        runTest {
            val server = server()
            val model = linking(server)
            model.link(model.ask("s-ines")!!)
            advanceUntilIdle()
            server.links = server.links.map { if (it.id == "s-ines") it.copy(connectionId = "c-tom") else it }
            model.made?.let(model::undo)
            advanceUntilIdle()
            assertEquals("nothing more is written", 1, server.linkWrites.size)
            assertEquals("c-tom", server.connectionOf("s-ines"))
            assertNull(model.made)
        }

    @Test
    fun `two links are undone one after the other, the latest first`() =
        runTest {
            val server = server()
            val model = linking(server)
            model.link(model.ask("s-ines")!!)
            advanceUntilIdle()
            model.link(model.ask("s-ines", "s-tom")!!)
            advanceUntilIdle()
            assertEquals("s-tom", model.made?.soulId)
            model.made?.let(model::undo)
            advanceUntilIdle()
            assertNull(server.connectionOf("s-tom"))
            assertEquals("c-ines", server.connectionOf("s-ines"))
            assertEquals("s-ines", model.made?.soulId)
        }

    @Test
    fun `an Undo that fails says so and can be tried again, and one that landed unanswered is done`() =
        runTest {
            val server = server()
            val model = linking(server)
            model.link(model.ask("s-ines")!!)
            advanceUntilIdle()
            server.linkFaults += LinkFault.NEVER_ARRIVED
            model.made?.let(model::undo)
            advanceUntilIdle()
            assertEquals(R.string.soul_link_undo_error, model.failure?.messageRes)
            assertEquals("its person may be unpicked since", model.failure, model.shownFailure(emptyList()))
            assertNotNull(model.made)
            assertTrue(model.isLinked("s-ines"))
            server.linkFaults += LinkFault.LOST_ANSWER
            model.made?.let(model::undo)
            advanceUntilIdle()
            assertNull(model.made)
            assertNull(model.failure)
            assertFalse(model.isLinked("s-ines"))
        }

    @Test
    fun `a link that fails is said, and the question stays to try again`() =
        runTest {
            val server = server()
            val model = linking(server)
            val question = model.ask("s-ines")!!
            server.linkFaults += listOf(LinkFault.NEVER_ARRIVED, LinkFault.NEVER_ARRIVED)
            model.link(question)
            advanceUntilIdle()
            assertEquals(SoulLinking.Failure("s-ines", R.string.soul_link_error, 1), model.failure)
            assertEquals(question, model.ask("s-ines"))
            assertNull(model.made)
            assertFalse(model.isSaving)
            assertNotNull(model.shownFailure(listOf("s-ines")))
            assertNull("once unpicked", model.shownFailure(listOf("s-tom")))
            model.link(question)
            advanceUntilIdle()
            assertEquals("said again", 2, model.failure?.times)
            model.link(question)
            advanceUntilIdle()
            assertNull(model.failure)
            assertTrue(model.isLinked("s-ines"))
        }

    @Test
    fun `linked elsewhere meanwhile, it is said, the lists are read again and the question goes`() =
        runTest {
            val server = server()
            val model = linking(server)
            val question = model.ask("s-ines")!!
            server.links += SoulLink("s-nes", "Nès", "c-ines")
            model.link(question)
            advanceUntilIdle()
            assertEquals(R.string.soul_link_error_taken, model.failure?.messageRes)
            assertNull(model.ask("s-ines"))
        }

    @Test
    fun `a link whose answer was lost is read again, and made it can be undone`() =
        runTest {
            val server = server()
            val model = linking(server)
            val question = model.ask("s-ines")!!
            server.linkFaults += LinkFault.LOST_ANSWER
            model.link(question)
            advanceUntilIdle()
            assertEquals(question, model.made)
            assertNull(model.failure)
            assertTrue(model.isLinked("s-ines"))
        }

    @Test
    fun `No is remembered for this account and pair, and by no other account`() =
        runTest {
            val server = server()
            val model = linking(server)
            val question = model.ask("s-tom", "s-ines")!!
            model.decline(question)
            model.decline(question)
            assertEquals("s-tom", model.ask("s-tom", "s-ines")?.soulId)
            assertNull("the next time the chooser opens", linking(server).ask("s-ines"))
            assertNotNull(linking(server, account = "user-2").ask("s-ines"))
            assertTrue(server.linkWrites.isEmpty())
        }

    @Test
    fun `nothing is asked of who was there before, while the lists are unknown, or once unpicked`() =
        runTest {
            val server = server()
            assertNull(linking(server, before = listOf("s-ines")).ask("s-ines"))
            assertNull(linking(server).ask())
            server.readsFail = true
            val offline = linking(server)
            assertNull(offline.ask("s-ines"))
            assertNull(offline.match("Inès"))
        }

    @Test
    fun `a read crossed by a link never puts the old links back`() =
        runTest {
            val server = server()
            val model = linking(server)
            val question = model.ask("s-ines")!!
            val gate = CompletableDeferred<Unit>()
            server.linksReadGate = gate
            model.load()
            advanceUntilIdle()
            server.linksReadGate = null
            model.link(question)
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(model.isLinked("s-ines"))
            assertNull(model.ask("s-ines"))
        }

    // ---- No answer, and no way to check ----

    /** Yes was tapped: its answer was lost, and nothing can be read since. */
    private fun TestScope.unsure(
        server: FakeConnectionsService,
        hasLanded: Boolean,
    ): SoulLinking {
        val model = linking(server)
        server.linkFaults += if (hasLanded) LinkFault.LOST_ANSWER else LinkFault.NEVER_ARRIVED
        server.readsFail = true
        model.link(model.ask("s-ines")!!)
        advanceUntilIdle()
        return model
    }

    @Test
    fun `it is not said as a refusal, and a No that cannot be checked is not kept`() =
        runTest {
            val server = server()
            val model = unsure(server, hasLanded = true)
            assertEquals(SoulLinking.Failure("s-ines", R.string.connections_error_generic, 1), model.failure)
            val question = model.ask("s-ines")!!
            model.decline(question)
            advanceUntilIdle()
            assertEquals("said again", 2, model.failure?.times)
            assertEquals(question, model.ask("s-ines"))
            assertFalse(model.isSaving)
            assertTrue(declines.declined.isEmpty())
            assertEquals(1, server.linkWrites.size)
        }

    @Test
    fun `a No that finds the link made shows it with Undo, and is not kept`() =
        runTest {
            val server = server()
            val model = unsure(server, hasLanded = true)
            server.readsFail = false
            model.decline(model.ask("s-ines")!!)
            advanceUntilIdle()
            assertEquals("s-ines", model.made?.soulId)
            assertNull(model.failure)
            assertTrue(declines.declined.isEmpty())
            model.made?.let(model::undo)
            advanceUntilIdle()
            assertNull(server.connectionOf("s-ines"))
            assertNull(model.ask("s-ines"))
        }

    @Test
    fun `a No that finds no link is kept`() =
        runTest {
            val server = server()
            val model = unsure(server, hasLanded = false)
            server.readsFail = false
            model.decline(model.ask("s-ines")!!)
            advanceUntilIdle()
            assertNull(model.made)
            assertNull(model.failure)
            assertNull(model.ask("s-ines"))
            assertEquals(setOf(Triple("user-1", "s-ines", "c-ines")), declines.declined)
        }

    @Test
    fun `the next read that works finds the link made, and offers Undo`() =
        runTest {
            val server = server()
            val model = unsure(server, hasLanded = true)
            server.readsFail = false
            model.load()
            advanceUntilIdle()
            assertEquals("s-ines", model.made?.soulId)
            assertNull(model.failure)
            assertNull(model.ask("s-ines"))
        }

    // ---- Someone new ----

    /** What the server and the chooser do of a creation. */
    private fun FakeConnectionsService.create(person: SoulWithGlyph): SoulWithGlyph {
        links += SoulLink(person.id, person.name)
        return person
    }

    @Test
    fun `Add and link creates once, notes them before the link, and links`() =
        runTest {
            val server = server()
            server.connections += connection("c-zoe", "Zoé Blanc")
            val model = linking(server)
            val zoe = model.match("zoe")!!
            var creations = 0
            val gate = CompletableDeferred<Unit>()
            repeat(2) {
                launch {
                    model.addAndLink(zoe) {
                        creations += 1
                        gate.await()
                        assertTrue(model.isSaving && server.linkWrites.isEmpty())
                        server.create(soul("s-zoe", "Zoé"))
                    }
                }
            }
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, creations)
            assertEquals(listOf("s-zoe" to "c-zoe"), server.linkWrites)
            assertTrue(model.isLinked("s-zoe"))
            assertEquals("s-zoe", model.made?.soulId)
            assertFalse(model.isSaving)
        }

    @Test
    fun `Add and link whose link fails keeps the person, and the question asks to link again`() =
        runTest {
            val server = server(*emptyArray<SoulLink>())
            val model = linking(server)
            server.linkFaults += LinkFault.NEVER_ARRIVED
            server.linkGate = CompletableDeferred()
            launch { model.addAndLink(ines) { server.create(soul("s-new", "Inès")) } }
            advanceUntilIdle()
            assertNull("not asked about meanwhile", model.ask("s-new"))
            server.linkGate?.complete(Unit)
            advanceUntilIdle()
            assertEquals("s-new", model.failure?.soulId)
            assertNull(model.made)
            model.link(model.ask("s-new")!!)
            advanceUntilIdle()
            assertTrue(model.isLinked("s-new"))
        }

    @Test
    fun `Add and link whose creation fails links nothing`() =
        runTest {
            val server = server()
            val model = linking(server)
            model.addAndLink(ines) { null }
            assertTrue(server.linkWrites.isEmpty())
            assertFalse(model.isSaving)
            assertNull(model.failure)
        }

    @Test
    fun `someone added without linking is never asked about`() =
        runTest {
            val server = server(*emptyArray<SoulLink>())
            val model = linking(server)
            model.addApart(ines) { server.create(soul("s-new", "Inès")) }
            assertNull(model.ask("s-new"))
            assertTrue(server.linkWrites.isEmpty())
            assertEquals(setOf(Triple("user-1", "s-new", "c-ines")), declines.declined)
        }

    @Test
    fun `someone added by name alone is asked about, though the lists are older`() =
        runTest {
            val server = server(*emptyArray<SoulLink>())
            val model = linking(server)
            model.add { soul("s-new", "Inès") }
            assertEquals(ines, model.ask("s-new")?.connection)
            model.load()
            advanceUntilIdle()
            assertEquals(ines, model.ask("s-new")?.connection)
        }
}
