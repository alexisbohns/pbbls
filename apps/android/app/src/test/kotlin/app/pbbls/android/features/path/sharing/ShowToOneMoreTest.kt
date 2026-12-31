package app.pbbls.android.features.path.sharing

import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.features.path.PathChanges
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeMomentServer.Fault
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.connection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cases of `ShowToOneMoreTests.swift`: "Show this moment to Tom too?", from the question to who sees the moment (F15). */
@OptIn(ExperimentalCoroutinesApi::class)
class ShowToOneMoreTest {
    private val tom = connection("c-tom", "Tom")
    private val ines = connection("c-ines", "Inès Moreau")
    private val lea = connection("c-lea", "Léa")
    private val tomOwed = AddedPerson("s-tom", "c-tom", "Tom")
    private val photo = MomentSnap("snap-1", "user-1/snap-1")

    private fun people(
        vararg ids: String,
        photo: Boolean = false,
    ) = MomentSharing.of(MomentAudience.PEOPLE, ids.toSet(), photosShared = photo)

    private inner class Rig(
        sharing: MomentSharing = MomentSharing.ONLY_ME,
        snaps: List<MomentSnap> = emptyList(),
    ) {
        val server = FakeMomentServer()
        val connections =
            FakeConnectionsService(listOf(tom, ines, lea)).apply {
                links = listOf(SoulLink("s-tom", "Tommy", "c-tom"), SoulLink("s-ines", "Inès", "c-ines"))
            }
        val pendings = PendingShares()
        val audiences = AudienceKnowledge()
        val id =
            server.add(
                UiFixtures
                    .momentDetail(
                        name = "Swim",
                        snaps = snaps,
                        pebble = null,
                        souls = listOf(SoulRef("s-tom", "Tommy"), SoulRef("s-ines", "Inès")),
                    ).withSharing(sharing),
            )
        val model =
            ShowToOneMoreFactory(
                connections,
                server,
                server,
                audiences,
                pendings,
                PathChanges(),
            ).create().apply { start(this@Rig.id) }
        val state get() = model.state.value
        val stored get() = server.moments.first { it.id == id }
        var page: MomentDetail = stored

        /** The page's own read, and what it draws from it. */
        suspend fun read(isAsked: Boolean = false) {
            page = audiences.read(id, isAsked) { server.loadMoment(id) }
            audiences.of(id)?.let(model::settle)
        }

        fun shown() = page.withSharing(audiences.of(id))

        fun question() = state.question(shown())

        suspend fun show(): ShowOutcome {
            assertTrue(model.begin(question()!!, shown()))
            return model.send()
        }

        suspend fun retry(): ShowOutcome {
            assertTrue(model.beginRetry(state.owed!!))
            return model.send()
        }

        fun elsewhere(sharing: MomentSharing) = server.change(id) { it.withSharing(sharing) }
    }

    /** A page just told that these people were noted. */
    private suspend fun asked(
        vararg souls: String = arrayOf("s-tom"),
        sharing: MomentSharing = MomentSharing.ONLY_ME,
        snaps: List<MomentSnap> = emptyList(),
    ) = Rig(sharing, snaps).apply {
        read()
        model.offer(souls.toList())
    }

    @Test
    fun `two people added are asked one at a time, in order, and No is for this time only`() =
        runTest {
            val rig = asked("s-ines", "s-tom")
            val first = rig.question()!!
            assertEquals(ines, first.connection)
            repeat(2) { rig.model.decline(first) }
            assertEquals(tom, rig.question()?.connection)
            assertEquals(ShowOutcome.Shown, rig.show())
            assertNull(rig.question())
            assertEquals(listOf(people("c-tom")), rig.server.audiences)
            rig.model.offer(listOf("s-ines"))
            assertEquals("noted again", ines, rig.question()?.connection)
        }

    private suspend fun TestScope.crossing(
        rig: Rig,
        meanwhile: suspend () -> Unit,
    ): ShowOutcome {
        val gate = CompletableDeferred<Unit>()
        rig.server.audienceGate = gate
        val outcome = async { rig.show() }
        advanceUntilIdle()
        assertTrue(rig.state.isRunning)
        meanwhile()
        gate.complete(Unit)
        rig.server.audienceGate = null
        return outcome.await()
    }

    @Test
    fun `someone added while a share is under way waits their turn, and the sent question stays with its spinner`() =
        runTest {
            val rig = asked()
            val outcome =
                crossing(rig) {
                    rig.model.offer(listOf("s-ines"))
                    assertEquals(tom, rig.question()?.connection)
                }
            assertEquals(ShowOutcome.Shown, outcome)
            assertEquals(ines, rig.question()?.connection)
            rig.show()
            assertEquals(people("c-tom", "c-ines"), rig.stored.sharing)
        }

    @Test
    fun `two quick taps send one share, and the second never answers the next question`() =
        runTest {
            val rig = asked("s-tom", "s-ines")
            val tapped = rig.question()!!
            crossing(rig) {
                assertFalse(rig.model.begin(tapped, rig.shown()))
                rig.model.decline(tapped)
            }
            assertFalse(rig.model.begin(tapped, rig.shown()))
            assertEquals(1, rig.server.audiences.size)
            assertEquals(ines, rig.question()?.connection)
        }

    @Test
    fun `at some people they join them, and the photo's answer stands`() =
        runTest {
            for (isPhotoShown in listOf(true, false)) {
                val rig = asked(sharing = people("c-lea", photo = isPhotoShown), snaps = listOf(photo))
                assertEquals(ShowOutcome.Shown, rig.show())
                assertEquals(people("c-lea", "c-tom", photo = isPhotoShown), rig.stored.sharing)
                assertEquals(rig.stored.sharing, rig.audiences.of(rig.id))
            }
        }

    @Test
    fun `at Me with a photo the sheet opens with them picked, nothing is sent and the question does not return`() =
        runTest {
            val rig = asked(snaps = listOf(photo))
            val outcome = rig.show() as ShowOutcome.Sheet
            assertEquals("c-tom", outcome.picked)
            assertEquals(1, outcome.detail.snaps.size)
            assertTrue(rig.server.audiences.isEmpty())
            assertNull(rig.question())
        }

    @Test
    fun `wider elsewhere, or seen already, nothing is sent and the question goes without a word`() =
        runTest {
            for (now in listOf(
                MomentSharing.of(MomentAudience.PUBLIC),
                MomentSharing.of(MomentAudience.CONNECTIONS),
                people("c-tom"),
            )) {
                val rig = asked(sharing = people("c-lea"))
                rig.elsewhere(now)
                assertEquals(ShowOutcome.Nothing, rig.show())
                assertTrue(rig.server.audiences.isEmpty())
                assertEquals(now, rig.audiences.of(rig.id))
                assertNull(rig.question())
                assertEquals(0, rig.state.failures)
            }
        }

    @Test
    fun `never asked at Connections or Public`() =
        runTest {
            for (level in listOf(MomentAudience.CONNECTIONS, MomentAudience.PUBLIC)) {
                assertNull(asked(sharing = MomentSharing.of(level)).question())
            }
        }

    @Test
    fun `back at Me elsewhere, they alone are sent, not those the page still shows`() =
        runTest {
            val rig = asked(sharing = people("c-lea"))
            rig.elsewhere(MomentSharing.ONLY_ME)
            assertEquals(ShowOutcome.Shown, rig.show())
            assertEquals(listOf(people("c-tom")), rig.server.audiences)
        }

    @Test
    fun `a photo added since, the sheet asks about it at Me, and at some people it stays private`() =
        runTest {
            val atMe = asked()
            atMe.server.change(atMe.id) { it.copy(snaps = listOf(photo)) }
            assertTrue(atMe.show() is ShowOutcome.Sheet)
            assertTrue(atMe.server.audiences.isEmpty())

            val shared = asked(sharing = people("c-lea", photo = true), snaps = listOf(photo))
            // The server takes the photos back when one is added.
            shared.elsewhere(people("c-lea"))
            assertEquals(ShowOutcome.Shown, shared.show())
            assertEquals(people("c-lea", "c-tom"), shared.stored.sharing)
        }

    @Test
    fun `the connection is gone, before the share or during it, and it is said with nothing to retry`() =
        runTest {
            val before = asked(sharing = people("c-lea"))
            before.connections.connections = listOf(lea)
            assertEquals(ShowOutcome.Nothing, before.show())
            assertTrue(before.server.audiences.isEmpty())

            val during = asked(sharing = people("c-lea"))
            during.server.audienceFaults += Fault.Refused("connection_not_found")
            crossing(during) { during.connections.connections = listOf(lea) }

            for (rig in listOf(before, during)) {
                assertTrue(rig.state.isSomeoneGone)
                assertEquals(1, rig.state.failures)
                assertNull(rig.state.owed)
                assertNull(rig.question())
                assertEquals(people("c-lea"), rig.audiences.of(rig.id))
            }
        }

    @Test
    fun `taken off the moment, elsewhere or here, the question goes and nothing is sent`() =
        runTest {
            val rig = asked("s-tom", "s-ines")
            rig.server.change(rig.id) { it.withPeople(listOf(SoulRef("s-ines", "Inès"))) }
            assertEquals(ShowOutcome.Nothing, rig.show())
            assertTrue(rig.server.audiences.isEmpty())
            assertFalse(rig.state.isSomeoneGone)
            assertEquals(ines, rig.question()?.connection)
            rig.model.peopleSaved(emptyList())
            assertNull(rig.question())
        }

    @Test
    fun `connections that cannot be read send nothing, say so and keep the question`() =
        runTest {
            val rig = asked()
            rig.connections.readsFail = true
            repeat(2) { assertEquals(ShowOutcome.Nothing, rig.show()) }
            assertTrue(rig.server.audiences.isEmpty())
            assertEquals("s-tom", rig.state.problemOf)
            assertEquals("said each time", 2, rig.state.failures)
            assertEquals(tom, rig.question()?.connection)
            rig.connections.readsFail = false
            assertEquals(ShowOutcome.Shown, rig.show())
            assertNull(rig.state.problemOf)
        }

    @Test
    fun `a moment that cannot be read sends nothing, and the question comes back with it`() =
        runTest {
            val rig = asked()
            rig.server.readsFail = true
            assertEquals(ShowOutcome.Nothing, rig.show())
            assertTrue(rig.server.audiences.isEmpty())
            assertTrue("the page says that nobody can be named", rig.audiences.isUnsure(rig.id))
            assertNull(rig.question())
            rig.server.readsFail = false
            rig.read(isAsked = true)
            assertEquals(tom, rig.question()?.connection)
            assertNull(rig.state.problemOf)
        }

    @Test
    fun `the lists cannot be read as someone is noted, and nothing is asked, then or later`() =
        runTest {
            val rig = Rig()
            rig.read()
            rig.connections.readsFail = true
            rig.model.offer(listOf("s-tom"))
            rig.connections.readsFail = false
            assertNull(rig.question())
            rig.model.offer(listOf("s-ines"))
            assertEquals(ines, rig.question()?.connection)
            rig.model.decline(rig.question()!!)
            assertNull(rig.question())
        }

    @Test
    fun `the moment is gone, before the share and during it`() =
        runTest {
            val before = asked()
            val tapped = before.question()!!
            before.server.moments.clear()
            assertTrue(before.model.begin(tapped, before.shown()))
            assertEquals(ShowOutcome.Gone, before.model.send())
            val during = asked()
            assertEquals(ShowOutcome.Gone, crossing(during) { during.server.moments.clear() })
        }

    // ---- A share that did not go through ----

    private suspend fun refused(
        vararg souls: String = arrayOf("s-tom"),
        sharing: MomentSharing = people("c-lea"),
    ) = asked(*souls, sharing = sharing).apply {
        server.audienceFaults += Fault.Refused("rate_limited")
        assertEquals(ShowOutcome.Nothing, show())
    }

    @Test
    fun `refused, they are named, the audience stands, the next question waits, and Retry reads again`() =
        runTest {
            val rig = refused("s-tom", "s-ines")
            assertEquals(AddedPerson("s-tom", "c-tom", "Tom"), rig.state.owed)
            assertEquals(people("c-lea"), rig.audiences.of(rig.id))
            assertNull(rig.question())
            rig.read()
            assertNotNull("a read of the page's own changes nothing", rig.state.owed)
            rig.elsewhere(people("c-ines"))
            assertEquals(ShowOutcome.Shown, rig.retry())
            assertEquals("not Léa, who left since", people("c-ines", "c-tom"), rig.stored.sharing)
            assertNull(rig.state.owed)
            assertNull(rig.pendings.get(rig.id))
        }

    @Test
    fun `refused, another page of the moment still says it`() =
        runTest {
            val rig = refused()
            val other = ShowToOneMoreFactory(rig.connections, rig.server, rig.server, rig.audiences, rig.pendings, PathChanges()).create()
            other.start(rig.id)
            assertEquals(
                "Tom",
                other.state.value.owed
                    ?.name,
            )
        }

    @Test
    fun `refused, then public elsewhere, Retry sends nothing and the line goes`() =
        runTest {
            val rig = refused()
            rig.elsewhere(MomentSharing.of(MomentAudience.PUBLIC))
            assertEquals(ShowOutcome.Nothing, rig.retry())
            assertEquals(1, rig.server.audiences.size)
            assertNull(rig.state.owed)
        }

    @Test
    fun `refused, then the connection goes or they are taken off, and the line goes with them`() =
        runTest {
            val gone = refused()
            gone.connections.connections = listOf(lea)
            assertEquals(ShowOutcome.Nothing, gone.retry())
            assertNull(gone.state.owed)
            assertTrue(gone.state.isSomeoneGone)
            val off = refused()
            off.model.peopleSaved(listOf("s-ines"))
            assertFalse(off.model.beginRetry(tomOwed))
            assertNull(off.pendings.get(off.id))
            assertFalse(off.state.isSomeoneGone)
        }

    @Test
    fun `no answer and it landed, only a check settles it`() =
        runTest {
            val rig = asked(sharing = people("c-lea"))
            rig.server.audienceFaults += Fault.LostAnswer
            assertEquals(ShowOutcome.Unchecked, rig.show())
            assertTrue(rig.audiences.isUnsure(rig.id))
            assertNull(rig.question())
            assertFalse(rig.model.beginRetry(tomOwed))
            rig.read(isAsked = true)
            assertNull(rig.state.owed)
            assertEquals(people("c-lea", "c-tom"), rig.audiences.of(rig.id))
        }

    @Test
    fun `no answer and it never arrived, the check says they are left out, and Retry adds them`() =
        runTest {
            for (before in listOf(MomentSharing.ONLY_ME, people("c-lea"))) {
                val rig = asked(sharing = before)
                rig.server.audienceFaults += Fault.NeverArrived
                assertEquals(ShowOutcome.Unchecked, rig.show())
                rig.read()
                assertTrue("it may still land", rig.audiences.isUnsure(rig.id))
                rig.read(isAsked = true)
                assertEquals("Tom", rig.state.owed?.name)
                assertEquals(before, rig.audiences.of(rig.id))
                assertEquals(ShowOutcome.Shown, rig.retry())
                assertEquals(before.connectionIds + "c-tom", rig.stored.sharing?.connectionIds)
            }
        }

    @Test
    fun `no answer, and wider elsewhere since, the check ends it`() =
        runTest {
            val rig = asked()
            rig.server.audienceFaults += Fault.NeverArrived
            rig.show()
            rig.elsewhere(MomentSharing.of(MomentAudience.CONNECTIONS))
            rig.read(isAsked = true)
            assertNull(rig.state.owed)
        }

    @Test
    fun `another moment opened during the reads is not the one shown to them`() =
        runTest {
            val rig = asked()
            val other = rig.server.add(rig.stored)
            val gate = CompletableDeferred<Unit>()
            rig.server.readGate = gate
            val outcome = async { rig.show() }
            advanceUntilIdle()
            rig.model.start(other)
            gate.complete(Unit)
            assertEquals(ShowOutcome.Shown, outcome.await())
            assertEquals(people("c-tom"), rig.stored.sharing)
            assertEquals(
                MomentSharing.ONLY_ME,
                rig.server.moments
                    .first { it.id == other }
                    .sharing,
            )
        }

    @Test
    fun `a share answered after the sign-out leaves nobody's name behind`() =
        runTest {
            for (fault in listOf(Fault.Refused("rate_limited"), Fault.LostAnswer)) {
                val rig = asked()
                rig.server.audienceFaults += fault
                crossing(rig) { rig.pendings.clearAll() }
                assertNull("$fault", rig.pendings.get(rig.id))
            }
        }
}
