package app.pbbls.android.features.path.sharing

import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.ProfileServicing
import app.pbbls.android.core.model.MomentAudience.CONNECTIONS
import app.pbbls.android.core.model.MomentAudience.PEOPLE
import app.pbbls.android.core.model.MomentAudience.PUBLIC
import app.pbbls.android.core.model.MomentAudience.SECRET
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeProfileService
import app.pbbls.android.testing.connection
import app.pbbls.android.testing.postgrestException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** Contract 6, 7, 8 and Review Focus 4: what a share may send, what it may say, and what it never brings back. */
@OptIn(ExperimentalCoroutinesApi::class)
class SharingChoiceTest {
    private val lea = connection("lea", "Léa")
    private val tom = connection("tom", "Tom")
    private val ines = connection("ines", "Inès")

    private val connections = FakeConnectionsService(connections = listOf(lea, tom, ines))
    private val profiles = FakeProfileService()
    private val writes = FakeMomentWriteService()

    private fun TestScope.choice(
        scope: CoroutineScope = backgroundScope,
        service: ConnectionsServicing = connections,
    ) = SharingChoiceFactory(service, profiles, writes, AudienceKnowledge()).create(scope)

    /** Loaded, with something to show. */
    private fun TestScope.loaded(
        hasPhoto: Boolean = false,
        service: ConnectionsServicing = connections,
    ): SharingChoice =
        choice(service = service).also {
            it.load()
            it.contentChanged(name = "Swim", words = null, hasPhoto = hasPhoto, hasVoice = false)
            settle()
        }

    /** `advanceUntilIdle` leaves out what runs in [TestScope.backgroundScope]. */
    private fun TestScope.settle() {
        testScheduler.runCurrent()
        advanceUntilIdle()
    }

    private val SharingChoice.now get() = state.value
    private val personGone get() = postgrestException("connection_not_found", sqlState = "P0002")

    private fun people(vararg ids: String) = Pick(PEOPLE, ids.toList())

    // ---- 1. Me at the start ----

    @Test
    fun `it starts at Me with no photo answer, and another one remembers nothing of it`() =
        runTest {
            val first = loaded(hasPhoto = true)
            assertEquals(Pick.ME, first.now.pick)
            first.tapPerson("lea")
            first.answerPhoto(true)
            assertEquals(people("lea"), first.now.pick)

            val restored = loaded(hasPhoto = true)
            assertEquals(Pick.ME, restored.now.pick)
            assertNull(restored.now.photo.value)
            assertTrue("no answer is kept before a share", profiles.setUsualPhotoAnswerCalls.isEmpty())
        }

    @Test
    fun `at Me nothing is sent`() =
        runTest {
            val choice = loaded(hasPhoto = true)
            assertTrue(choice.now.isReady)
            assertEquals(ShareOutcome.Shared, choice.share("m-1"))
            assertTrue(writes.audiences.isEmpty())
        }

    @Test
    fun `a level replaces everyone, and a person replaces a level`() =
        runTest {
            val choice = loaded()
            choice.tapPerson("lea")
            choice.tapPerson("tom")
            assertEquals(people("lea", "tom"), choice.now.pick)
            choice.choose(CONNECTIONS)
            assertEquals(Pick(CONNECTIONS, emptyList()), choice.now.pick)
            choice.tapPerson("tom")
            assertEquals(people("tom"), choice.now.pick)
            choice.choose(SECRET)
            assertEquals(Pick.ME, choice.now.pick)
        }

    // ---- 2. The photo answer ----

    @Test
    fun `a No for the photo stays when the photo changes`() =
        runTest {
            profiles.usualPhotoAnswer = true
            val choice = loaded(hasPhoto = true)
            choice.choose(CONNECTIONS)
            assertEquals("the usual answer", true, choice.now.photo.value)
            choice.answerPhoto(false)

            choice.contentChanged("Swim", null, hasPhoto = false, hasVoice = false)
            settle()
            choice.contentChanged("Swim", null, hasPhoto = true, hasVoice = false)
            settle()

            assertEquals(false, choice.now.photo.value)
            assertEquals(ShareOutcome.Shared, choice.share("m-1"))
            assertEquals(listOf("m-1" to MomentSharing.of(CONNECTIONS, photosShared = false)), writes.audiences)
            assertTrue("one moment's No is not the usual answer", profiles.setUsualPhotoAnswerCalls.isEmpty())
        }

    @Test
    fun `a No given while the usual answer loads is not undone by it`() =
        runTest {
            profiles.usualPhotoAnswer = true
            val choice = choice()
            choice.contentChanged("Swim", null, hasPhoto = true, hasVoice = false)
            choice.choose(PUBLIC)
            choice.answerPhoto(false)
            settle()
            assertEquals(false, choice.now.photo.value)
        }

    @Test
    fun `the first time the button waits for the answer, which is kept once shared`() =
        runTest {
            val choice = loaded(hasPhoto = true)
            assertFalse("Me asks nothing", choice.now.asksPhoto)
            choice.choose(PUBLIC)
            assertTrue(choice.now.asksPhoto)
            assertTrue(choice.now.waitsForPhotoAnswer)
            assertFalse(choice.now.isReady)

            choice.answerPhoto(true)
            assertFalse(choice.now.waitsForPhotoAnswer)
            assertTrue(choice.now.isReady)
            choice.share("m-1")
            settle()
            assertEquals(listOf("m-1" to MomentSharing.of(PUBLIC, photosShared = true)), writes.audiences)
            assertEquals(listOf(true), profiles.setUsualPhotoAnswerCalls)
        }

    @Test
    fun `while the usual answer loads there is no question, and the button waits`() =
        runTest {
            val choice = choice()
            choice.contentChanged("Swim", null, hasPhoto = true, hasVoice = false)
            choice.choose(PUBLIC)
            assertFalse(choice.now.waitsForPhotoAnswer)
            assertFalse(choice.now.isReady)
        }

    @Test
    fun `a slow write of the usual answer does not hold the outcome`() =
        runTest {
            val held = CompletableDeferred<Unit>()
            val slow =
                object : ProfileServicing by profiles {
                    override suspend fun setUsualPhotoAnswer(share: Boolean) {
                        held.await()
                        profiles.setUsualPhotoAnswer(share)
                    }
                }
            val choice = SharingChoiceFactory(connections, slow, writes, AudienceKnowledge()).create(backgroundScope)
            choice.contentChanged("Swim", null, hasPhoto = true, hasVoice = false)
            settle()
            choice.choose(PUBLIC)
            choice.answerPhoto(true)
            assertEquals(ShareOutcome.Shared, choice.share("m-1"))
            held.complete(Unit)
            settle()
            assertEquals(listOf(true), profiles.setUsualPhotoAnswerCalls)
        }

    /** A share another page left, taken up here. */
    private fun TestScope.resumed(
        pressed: SharingChoiceState,
        hasPhoto: Boolean = true,
    ) = choice().also {
        it.resume(pressed)
        it.contentChanged("Swim", null, hasPhoto = hasPhoto, hasVoice = false)
        settle()
    }

    @Test
    fun `a choice taken up keeps the photo's answer it was pressed with`() =
        runTest {
            for (pressed in listOf(true, false)) {
                profiles.usualPhotoAnswer = pressed
                val first = loaded(hasPhoto = true)
                first.tapPerson("lea")
                profiles.usualPhotoAnswer = !pressed
                assertEquals("another answer since", pressed, resumed(first.now).now.photo.value)
                profiles.usualPhotoAnswerFailure = IOException("offline")
                val offline = resumed(first.now)
                assertEquals("an answer that cannot be read", pressed, offline.now.photo.value)
                assertTrue(offline.now.isReady)
                profiles.usualPhotoAnswerFailure = null
            }
        }

    @Test
    fun `a choice pressed with no photo does not send one that came since`() =
        runTest {
            profiles.usualPhotoAnswer = true
            val first = loaded(hasPhoto = false)
            first.tapPerson("lea")
            val again = resumed(first.now)
            assertEquals(false, again.now.photo.value)
            assertTrue(again.now.isReady)
            again.share("m-1")
            settle()
            assertTrue("nobody answered a question", profiles.setUsualPhotoAnswerCalls.isEmpty())
        }

    @Test
    fun `the first answer ever given is still kept once a choice taken up is shared`() =
        runTest {
            val first = loaded(hasPhoto = true)
            first.tapPerson("lea")
            first.answerPhoto(true)
            resumed(first.now).share("m-1")
            settle()
            assertEquals(listOf(true), profiles.setUsualPhotoAnswerCalls)
        }

    /** The page saves its last text between the press and the share, and a read may land meanwhile. */
    @Test
    fun `a photo that came after the press is not shown, whatever the usual answer is`() =
        runTest {
            profiles.usualPhotoAnswer = true
            val choice = loaded(hasPhoto = false)
            choice.tapPerson("lea")
            assertTrue(choice.hold())
            choice.contentChanged("Swim", null, hasPhoto = true, hasVoice = false)
            settle()

            assertEquals(ShareOutcome.Shared, choice.share("m-1"))
            settle()

            val named = MomentSharing.of(PEOPLE, setOf("lea"), photosShared = false)
            assertEquals(listOf("m-1" to named), writes.audiences)
            assertEquals("the server holds what was sent", named, choice.now.saved)
            assertTrue("nobody answered a question", profiles.setUsualPhotoAnswerCalls.isEmpty())
        }

    @Test
    fun `a share refused is tried again without the photo that came after its press`() =
        runTest {
            profiles.usualPhotoAnswer = true
            for (failure in listOf(postgrestException("audience_not_allowed"), IOException("offline"))) {
                writes.audiences.clear()
                val choice = loaded(hasPhoto = false)
                choice.tapPerson("lea")
                choice.hold()
                choice.contentChanged("Swim", null, hasPhoto = true, hasVoice = false)
                settle()
                writes.failOnAudience = failure
                choice.share("m-1")
                choice.momentRead(MomentSharing.ONLY_ME)
                assertEquals("$failure", ShareOutcome.Shared, choice.share("m-1"))
                settle()
                assertEquals(
                    "$failure",
                    listOf("m-1" to MomentSharing.of(PEOPLE, setOf("lea"), photosShared = false)),
                    writes.audiences,
                )
            }
        }

    // ---- What there is to show ----

    @Test
    fun `nothing to show blocks the button, and one letter is enough`() =
        runTest {
            val choice = loaded()
            choice.contentChanged("  ", " ", hasPhoto = false, hasVoice = true)
            assertFalse("Me shows no one anything", choice.now.showsNothing)
            assertTrue(choice.now.isReady)
            choice.tapPerson("lea")
            assertTrue(choice.now.showsNothing)
            assertFalse(choice.now.isReady)
            choice.contentChanged("a", null, hasPhoto = false, hasVoice = true)
            assertFalse(choice.now.showsNothing)
            assertTrue(choice.now.isReady)
            choice.contentChanged(null, "a", hasPhoto = false, hasVoice = true)
            assertTrue(choice.now.isReady)
        }

    @Test
    fun `a photo kept private is nothing to show, once that is answered`() =
        runTest {
            val choice = loaded()
            choice.contentChanged(null, null, hasPhoto = true, hasVoice = false)
            settle()
            choice.choose(CONNECTIONS)
            assertFalse("the question is still open", choice.now.showsNothing)
            choice.answerPhoto(false)
            assertTrue(choice.now.showsNothing)
            choice.answerPhoto(true)
            assertFalse(choice.now.showsNothing)
        }

    // ---- 3. Refusal or lost answer ----

    @Test
    fun `a refused share keeps the choice, and Retry sends it again`() =
        runTest {
            val choice = loaded()
            choice.tapPerson("lea")
            writes.failOnAudience = postgrestException("boom")
            assertEquals(ShareOutcome.Refused, choice.share("m-1"))
            assertFalse(choice.now.isUnchecked)
            assertEquals(people("lea"), choice.now.pick)
            assertEquals(ShareOutcome.Shared, choice.share("m-1"))
            assertEquals(1, writes.audiences.size)
        }

    @Test
    fun `after a lost answer nothing is sent or changed until the moment has been read`() =
        runTest {
            val choice = loaded()
            choice.tapPerson("lea")
            writes.failOnAudience = IOException("timed out")
            assertEquals(ShareOutcome.Unchecked, choice.share("m-1"))
            assertTrue(choice.now.isUnchecked)

            assertEquals(ShareOutcome.Unchecked, choice.share("m-1"))
            assertFalse(choice.hold())
            choice.choose(PUBLIC)
            choice.momentRead(null)
            assertTrue("a read that cannot tell settles nothing", choice.now.isUnchecked)
            assertEquals(people("lea"), choice.now.pick)
            assertTrue(writes.audiences.isEmpty())

            choice.momentRead(MomentSharing.ONLY_ME)
            assertFalse(choice.now.isUnchecked)
            assertTrue(choice.now.changed)
            assertEquals(ShareOutcome.Shared, choice.share("m-1"))
            assertEquals(1, writes.audiences.size)
        }

    @Test
    fun `a lost share found to have landed is not sent again`() =
        runTest {
            val choice = loaded()
            choice.tapPerson("lea")
            writes.failOnAudience = IOException("timed out")
            choice.share("m-1")
            choice.momentRead(MomentSharing.of(PEOPLE, setOf("lea")))
            assertFalse(choice.now.changed)
            assertEquals(ShareOutcome.Shared, choice.share("m-1"))
            assertTrue(writes.audiences.isEmpty())
        }

    @Test
    fun `a gateway's bare error and a dropped request are lost answers`() =
        runTest {
            listOf(postgrestException("bad gateway", sqlState = null), CancellationException("closed")).forEach { failure ->
                val choice = loaded()
                choice.choose(PUBLIC)
                writes.failOnAudience = failure
                assertEquals(ShareOutcome.Unchecked, choice.share("m-1"))
                assertFalse(choice.now.isHeld)
            }
        }

    @Test
    fun `a moment read while its share runs settles nothing`() =
        runTest {
            val choice = loaded()
            choice.choose(PUBLIC)
            val gate = CompletableDeferred<Unit>().also { writes.gate = it }
            val sent = async { choice.share("m-1") }
            settle()
            choice.momentRead(MomentSharing.of(CONNECTIONS))
            assertEquals(MomentSharing.ONLY_ME, choice.now.saved)
            gate.complete(Unit)
            sent.await()
            assertEquals(MomentSharing.of(PUBLIC), choice.now.saved)
        }

    // ---- 4. Someone gone meanwhile ----

    @Test
    fun `someone gone leaves the pick, nobody is added, and the next press shares with who is left`() =
        runTest {
            val choice = loaded()
            choice.tapPerson("lea")
            choice.tapPerson("tom")
            connections.connections = listOf(lea, ines)
            writes.failOnAudience = personGone
            assertEquals(ShareOutcome.PersonGone, choice.share("m-1"))
            assertEquals(people("lea"), choice.now.pick)
            assertTrue("the moment stays as it was", writes.audiences.isEmpty())

            choice.share("m-1")
            assertEquals(listOf("m-1" to MomentSharing.of(PEOPLE, setOf("lea"))), writes.audiences)
        }

    @Test
    fun `nobody left is Me, never wider`() =
        runTest {
            val choice = loaded()
            choice.tapPerson("tom")
            connections.connections = listOf(lea, ines)
            writes.failOnAudience = personGone
            assertEquals(ShareOutcome.PersonGone, choice.share("m-1"))
            assertEquals(Pick.ME, choice.now.pick)
            choice.share("m-1")
            assertTrue(writes.audiences.isEmpty())
        }

    @Test
    fun `when who is gone cannot be read, nobody is dropped by guess`() =
        runTest {
            val choice = loaded()
            choice.tapPerson("lea")
            choice.tapPerson("tom")
            writes.failOnAudience = personGone
            connections.failNext = IOException("offline")
            assertEquals(ShareOutcome.Refused, choice.share("m-1"))
            assertEquals(people("lea", "tom"), choice.now.pick)
            assertEquals("the list already read stands", 3, choice.now.connections?.size)
        }

    @Test
    fun `the only person picked, refused as gone, leaves the row and the pick even when the list cannot be read`() =
        runTest {
            val choice = loaded()
            choice.tapPerson("lea")
            writes.failOnAudience = personGone
            connections.failNext = IOException("offline")
            assertEquals(ShareOutcome.PersonGone, choice.share("m-1"))
            assertEquals(Pick.ME, choice.now.pick)
            assertEquals(listOf(tom, ines), choice.now.connections)
            assertTrue(choice.now.faces.none { it is Face.Person && it.id == "lea" })
        }

    @Test
    fun `a moment that is gone is not taken for a person who is`() =
        runTest {
            val choice = loaded()
            choice.tapPerson("tom")
            connections.connections = listOf(lea)
            writes.failOnAudience = postgrestException("moment_not_found", sqlState = "P0002")
            assertEquals(ShareOutcome.Refused, choice.share("m-1"))
            assertEquals(1, connections.listCount)
        }

    @Test
    fun `someone found gone after the press is not shared around`() =
        runTest {
            val choice = loaded()
            choice.tapPerson("lea")
            choice.tapPerson("tom")
            assertTrue(choice.hold())
            // The moment is being kept; the list read again meanwhile has lost Tom.
            connections.connections = listOf(lea)
            choice.load()
            settle()
            assertEquals(ShareOutcome.PersonGone, choice.share("m-1"))
            assertTrue("the button named two people", writes.audiences.isEmpty())
            assertEquals(people("lea"), choice.now.pick)
            assertFalse(choice.now.isHeld)
        }

    // ---- 5. Once ----

    @Test
    fun `two quick shares send one, and both hear its outcome`() =
        runTest {
            val choice = loaded()
            choice.tapPerson("lea")
            val gate = CompletableDeferred<Unit>().also { writes.gate = it }
            val first = async { choice.share("m-1") }
            val second = async { choice.share("m-1") }
            settle()
            gate.complete(Unit)
            assertEquals(ShareOutcome.Shared, first.await())
            assertEquals(ShareOutcome.Shared, second.await())
            assertEquals(1, writes.audiences.size)
        }

    @Test
    fun `from the press on, no tap changes who the button named`() =
        runTest {
            val choice = loaded(hasPhoto = true)
            choice.tapPerson("lea")
            choice.answerPhoto(false)
            assertTrue(choice.hold())
            assertFalse("a second press", choice.hold())
            choice.tapPerson("tom")
            choice.choose(PUBLIC)
            choice.answerPhoto(true)
            choice.share("m-1")
            assertEquals(listOf("m-1" to MomentSharing.of(PEOPLE, setOf("lea"))), writes.audiences)
            assertFalse(choice.now.isHeld)
        }

    @Test
    fun `a moment that could not be kept frees the choice as it was`() =
        runTest {
            val choice = loaded()
            choice.tapPerson("lea")
            choice.hold()
            choice.release()
            assertEquals(people("lea"), choice.now.pick)
            choice.tapPerson("tom")
            assertEquals(people("lea", "tom"), choice.now.pick)
        }

    @Test
    fun `a share that has left finishes when the page closes`() =
        runTest {
            val page = CoroutineScope(coroutineContext + Job())
            val choice = choice(scope = page)
            choice.contentChanged("Swim", null, hasPhoto = false, hasVoice = false)
            choice.choose(PUBLIC)
            val gate = CompletableDeferred<Unit>().also { writes.gate = it }
            page.launch { choice.share("m-1") }
            settle()
            page.cancel()
            gate.complete(Unit)
            settle()
            assertEquals(1, writes.audiences.size)
        }

    // ---- 6. Not known is not nobody ----

    @Test
    fun `connections not known yet are not no connection`() =
        runTest {
            val choice = choice()
            assertNull(choice.now.connections)
            assertFalse(choice.now.hasNoConnection)
            assertTrue(Face.Level(CONNECTIONS, on = false) in choice.now.faces)
            assertEquals(PeoplePhase.LOADING, choice.now.people)
        }

    @Test
    fun `connections that could not be read are not no connection, and can be read again`() =
        runTest {
            connections.failNext = IOException("offline")
            val choice = loaded()
            assertEquals(PeoplePhase.FAILED, choice.now.people)
            assertFalse(choice.now.hasNoConnection)
            assertTrue(Face.Level(CONNECTIONS, on = false) in choice.now.faces)

            choice.load()
            assertEquals(PeoplePhase.LOADING, choice.now.people)
            settle()
            assertEquals(PeoplePhase.LOADED, choice.now.people)
            assertEquals(3, choice.now.connections?.size)
        }

    @Test
    fun `no connection is said only when the server says it`() =
        runTest {
            connections.connections = emptyList()
            val choice = loaded()
            assertTrue(choice.now.hasNoConnection)
            assertEquals(
                listOf(Face.Level(SECRET, on = true), Face.Other, Face.Level(PUBLIC, on = false)),
                choice.now.faces,
            )
        }

    @Test
    fun `an older list landing late does not bring back someone gone`() =
        runTest {
            val slow = CompletableDeferred<List<Connection>>()
            var reads = 0
            val service =
                object : ConnectionsServicing by connections {
                    override suspend fun list() = if (reads++ == 0) slow.await() else listOf(lea)
                }
            val choice = loaded(service = service)
            choice.load()
            settle()
            slow.complete(listOf(lea, tom))
            settle()
            assertEquals(listOf(lea), choice.now.connections)
        }

    // ---- Suggestions ----

    @Test
    fun `the server's order is drawn, and nobody before it answers`() =
        runTest {
            connections.suggestions = listOf("ines", "tom", "lea")
            val choice = choice()
            choice.load()
            assertTrue(choice.now.suggestions.isEmpty())
            settle()
            assertEquals(listOf("ines", "tom", "lea"), choice.now.suggestions)
            assertEquals(listOf<String?>(null), connections.suggestionCalls)
        }

    @Test
    fun `suggestions that fail give the newest connections`() =
        runTest {
            connections.failNextSuggestions = IOException("offline")
            assertEquals(listOf("lea", "tom", "ines"), loaded().now.suggestions)
        }

    @Test
    fun `asked again, whoever is picked keeps their place, and a failure changes nothing`() =
        runTest {
            connections.suggestions = listOf("lea", "tom", "ines")
            val choice = loaded()
            choice.tapPerson("lea")
            connections.suggestions = listOf("ines", "tom", "lea")
            choice.load("m-1")
            settle()
            assertEquals(listOf("lea", "ines", "tom"), choice.now.suggestions)
            connections.failNextSuggestions = IOException("offline")
            choice.load("m-1")
            settle()
            assertEquals(listOf("lea", "ines", "tom"), choice.now.suggestions)
            assertEquals(listOf(null, "m-1", "m-1"), connections.suggestionCalls)
        }
}
