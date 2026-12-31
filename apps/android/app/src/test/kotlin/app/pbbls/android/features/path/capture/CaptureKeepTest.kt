package app.pbbls.android.features.path.capture

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import app.pbbls.android.R
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.features.path.sharing.Pick
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeMomentServer.Fault
import app.pbbls.android.testing.InMemoryPrefs
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.connection
import app.pbbls.android.testing.postgrestException
import app.pbbls.android.testing.recordEffects
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.OffsetDateTime

/** Keep, then show: the moment page's one button over [CaptureFlowViewModel] (F8, F12). Robolectric for the picked `Uri`. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CaptureKeepTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val lea = connection("c-1", "Léa")
    private val tom = connection("c-2", "Tom")
    private val withLea = MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1"))
    private val personGone = postgrestException("connection_not_found", sqlState = "P0002")

    /** The moment page with Léa and Tom to pick, a name typed. */
    private fun TestScope.page(
        handle: SavedStateHandle = SavedStateHandle(),
        prefs: InMemoryPrefs = InMemoryPrefs(),
        server: FakeMomentServer? = null,
        name: String = "Swim",
        arm: Harness.() -> Unit = {},
    ): Harness {
        val h = Harness(handle, server, prefs)
        h.connections.connections = listOf(lea, tom)
        h.arm()
        h.viewModel.start(chainsComplete = false, startsAtMomentPage = true)
        h.viewModel.machine().setName(name)
        advanceUntilIdle()
        settle()
        return h
    }

    private fun Harness.ends(
        scope: TestScope,
        act: () -> Unit,
    ): List<CaptureFlowEffect> {
        val effects = scope.recordEffects(viewModel.effects)
        act()
        scope.advanceUntilIdle()
        effects.stop()
        return effects.values.filterNot { it is CaptureFlowEffect.Haptic }
    }

    @Test
    fun keepAndShowSendsSaveThenAudienceOnce() =
        runTest {
            val h = page()
            h.viewModel.choice.tapPerson("c-1")
            val ends = h.ends(this) { h.viewModel.save(thenComplete = false) }
            assertEquals(1, h.writes.saved.size)
            assertEquals(listOf("moment-new" to withLea), h.writes.audiences)
            assertEquals(listOf<CaptureFlowEffect>(CaptureFlowEffect.QuickSaved("moment-new")), ends)
        }

    @Test
    fun `for me, no audience is sent`() =
        runTest {
            val h = page()
            assertEquals(1, h.ends(this) { h.viewModel.save(thenComplete = false) }.size)
            assertEquals(1, h.writes.saved.size)
            assertEquals(0, h.writes.audienceCalls)
        }

    @Test
    fun `on Home's chain the moment is shared first, then handed to Complete`() =
        runTest {
            val h = page()
            // Its one button names who is picked and goes on to Complete.
            h.viewModel.start(chainsComplete = true)
            h.viewModel.choice.tapPerson("c-1")
            val ends = h.ends(this) { h.viewModel.save(thenComplete = true) }
            assertEquals(listOf("moment-new" to withLea), h.writes.audiences)
            assertEquals(listOf<CaptureFlowEffect>(CaptureFlowEffect.SavedThenComplete("moment-new")), ends)
        }

    @Test
    fun twoTapsStillSendOneOfEach() =
        runTest {
            val h = page()
            h.viewModel.choice.tapPerson("c-1")
            val gate = CompletableDeferred<Unit>()
            h.writes.audienceGate = gate
            h.viewModel.save(thenComplete = false)
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            // The moment is kept, its audience is on its way: a tap now is still the same press.
            h.viewModel.save(thenComplete = false)
            h.viewModel.onCloseRequested()
            h.viewModel.onSystemBack()
            advanceUntilIdle()
            assertFalse(h.ui.isCloseConfirmPresented)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, h.writes.saved.size)
            assertEquals(1, h.writes.audienceCalls)
        }

    // ---- What holds the button ----

    @Test
    fun oneLetterIsEnough() =
        runTest {
            val h = page(name = "")
            assertFalse(h.ui.canSaveNow)
            h.viewModel.machine().setName("a")
            advanceUntilIdle()
            assertTrue(h.ui.canSaveNow)
        }

    @Test
    fun theButtonWaitsForThePhotoAnswerTheFirstTime() =
        runTest {
            val h = page()
            pickPhoto(h.viewModel)
            advanceUntilIdle()
            settle()
            assertTrue("no question at Me", h.ui.canSaveNow)
            h.viewModel.choice.tapPerson("c-1")
            advanceUntilIdle()
            assertTrue(h.ui.choice.waitsForPhotoAnswer)
            assertFalse(h.ui.canSaveNow)
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertTrue(h.writes.saved.isEmpty())
            // Nor does the close dialog offer a way round the question.
            h.viewModel.onCloseRequested()
            assertFalse(h.ui.closeOffersSave)
            h.viewModel.onKeepGoing()

            h.viewModel.choice.answerPhoto(true)
            advanceUntilIdle()
            assertTrue(h.ui.canSaveNow)
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(
                listOf("moment-new" to MomentSharing.of(MomentAudience.PEOPLE, setOf("c-1"), photosShared = true)),
                h.writes.audiences,
            )
            assertEquals(listOf(true), h.profiles.setUsualPhotoAnswerCalls)
        }

    @Test
    fun nothingToShowBlocksTheButton() =
        runTest {
            val h = page(name = "")
            recordAndKeep(h)
            advanceUntilIdle()
            assertTrue("a voice can be kept", h.ui.canSaveNow)
            h.viewModel.choice.tapPerson("c-1")
            advanceUntilIdle()
            assertTrue(h.ui.choice.showsNothing)
            assertFalse(h.ui.canSaveNow)
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertTrue(h.writes.saved.isEmpty())
        }

    /** The usual answer is yes; the person said no for this moment, and the moment keeps that whatever its photo becomes. */
    @Test
    fun aNoForThePhotoStaysWhenThePhotoChanges() =
        runTest {
            val changes =
                mapOf<String, suspend (Harness) -> Unit>(
                    "replaced" to { pickPhoto(it.viewModel) },
                    "cropped" to {
                        it.viewModel.onCropRequested()
                        it.viewModel.onCropDone()
                    },
                    "removed, then another" to {
                        it.viewModel.onRemovePhoto()
                        advanceUntilIdle()
                        settle()
                        pickPhoto(it.viewModel)
                    },
                )
            for ((change, act) in changes) {
                val h = page { profiles.usualPhotoAnswer = true }
                pickPhoto(h.viewModel)
                advanceUntilIdle()
                settle()
                val first = (h.ui.snap as FormSnap.Pending).snap.id
                h.viewModel.choice.tapPerson("c-1")
                assertEquals(change, true, h.viewModel.choice.state.value.photo.value)
                h.viewModel.choice.answerPhoto(false)
                act(h)
                advanceUntilIdle()
                settle()
                assertTrue(change, (h.ui.snap as FormSnap.Pending).snap.id != first)
                assertEquals(change, false, h.ui.choice.photo.value)
                h.viewModel.save(thenComplete = false)
                advanceUntilIdle()
                assertEquals(change, listOf("moment-new" to withLea), h.writes.audiences)
            }
        }

    // ---- What a share that failed leaves ----

    @Test
    fun aShotOrAVoiceJoinsAPageMeantForSomeone() =
        runTest {
            val h = page(name = "")
            assertTrue(h.viewModel.isPageUntouched)
            h.viewModel.choice.tapPerson("c-1")
            assertFalse("the page is for Léa now", h.viewModel.isPageUntouched)

            assertNotNull(h.viewModel.onCameraRequested())
            shoot(h.viewModel)
            settle()
            recordAndKeep(h)
            settle()
            assertNotNull(h.ui.snap)
            assertNotNull(h.ui.voice)
            assertTrue("nothing is kept for the person alone", h.writes.saved.isEmpty())
            assertEquals(listOf("c-1"), h.pick.people)
        }

    @Test
    fun aLostSaveIsNotAnUntouchedPage() =
        runTest {
            val server = FakeMomentServer()
            val h = page(server = server)
            server.faults += Fault.LostAnswer
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            h.viewModel.machine().setName("")
            settle()
            assertFalse(h.viewModel.isPageUntouched)
        }

    @Test
    fun aRefusedShareKeepsTheMomentAndSaysSo() =
        runTest {
            val h = page()
            h.viewModel.choice.tapPerson("c-1")
            h.writes.failOnAudience = postgrestException("audience_not_allowed")
            assertTrue(h.ends(this) { h.viewModel.save(thenComplete = false) }.isEmpty())
            assertEquals(Unshared(isUnchecked = false), h.ui.unshared)
            assertEquals("never widened, never dropped", listOf("c-1"), h.pick.people)
            // Retry shows it, and saves nothing again.
            val ends = h.ends(this) { h.viewModel.onRetryShare() }
            assertEquals(1, h.writes.saved.size)
            assertEquals(listOf("moment-new" to withLea), h.writes.audiences)
            assertNull(h.ui.unshared)
            assertEquals(listOf<CaptureFlowEffect>(CaptureFlowEffect.QuickSaved("moment-new")), ends)
        }

    @Test
    fun `a refused share left alone goes where the save would have gone`() =
        runTest {
            for (thenComplete in listOf(false, true)) {
                val h = page()
                // Someone is picked: only Home's chain, whose button names them, goes on to Complete.
                h.viewModel.start(chainsComplete = thenComplete, startsAtMomentPage = true)
                h.viewModel.choice.tapPerson("c-1")
                h.writes.failOnAudience = postgrestException("audience_not_allowed")
                h.viewModel.save(thenComplete)
                advanceUntilIdle()
                val end = h.ends(this) { h.viewModel.onLeaveUnshared() }.single()
                val expected =
                    if (thenComplete) CaptureFlowEffect.SavedThenComplete("moment-new") else CaptureFlowEffect.QuickSaved("moment-new")
                assertEquals(expected, end)
                assertEquals(1, h.writes.audienceCalls)
            }
        }

    @Test
    fun aLostShareNeverSaysOnlyYou() =
        runTest {
            val h = page()
            h.viewModel.choice.tapPerson("c-1")
            h.writes.failOnAudience = IOException("offline")
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(Unshared(isUnchecked = true), h.ui.unshared)
            // No Retry: it may be there already.
            h.viewModel.onRetryShare()
            advanceUntilIdle()
            assertEquals(1, h.writes.audienceCalls)
            assertEquals(1, h.ends(this) { h.viewModel.onLeaveUnshared() }.size)
        }

    @Test
    fun aConnectionRemovedMeanwhileLeavesTheRowAndTheButtonAsksAgain() =
        runTest {
            val h = page()
            h.viewModel.choice.tapPerson("c-1")
            h.viewModel.choice.tapPerson("c-2")
            h.connections.connections = listOf(tom)
            h.writes.failOnAudience = personGone
            assertTrue(h.ends(this) { h.viewModel.save(thenComplete = false) }.isEmpty())
            assertNull(h.ui.unshared)
            assertEquals(listOf("c-2"), h.pick.people)
            assertEquals(R.string.sharing_someone_gone, h.ui.flow.errorRes)
            assertTrue("the button asks again", h.ui.canSaveNow)
            assertTrue("what was sent cannot be edited any more", h.ui.flow.isFrozen)

            val ends = h.ends(this) { h.viewModel.save(thenComplete = false) }
            assertEquals("the moment is not saved again", 1, h.writes.saved.size)
            assertEquals(listOf("moment-new" to MomentSharing.of(MomentAudience.PEOPLE, setOf("c-2"))), h.writes.audiences)
            assertEquals(listOf<CaptureFlowEffect>(CaptureFlowEffect.QuickSaved("moment-new")), ends)
        }

    @Test
    fun `with nobody left it is kept for you, and the next press ends there`() =
        runTest {
            val h = page()
            h.viewModel.choice.tapPerson("c-1")
            h.connections.connections = listOf(tom)
            h.writes.failOnAudience = personGone
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(Pick.ME, h.pick)
            assertEquals(R.string.sharing_stays_with_you, h.ui.flow.errorRes)
            assertEquals(1, h.ends(this) { h.viewModel.save(thenComplete = false) }.size)
            assertEquals(1, h.writes.saved.size)
            assertEquals(1, h.writes.audienceCalls)
        }

    @Test
    fun `leaving a kept moment asks nothing and discards nothing`() =
        runTest {
            for (leave in listOf<(CaptureFlowViewModel) -> Unit>({ it.onCloseRequested() }, { it.onSystemBack() })) {
                val h = page()
                pickPhoto(h.viewModel)
                advanceUntilIdle()
                settle()
                h.viewModel.choice.tapPerson("c-1")
                h.viewModel.choice.answerPhoto(true)
                h.connections.connections = listOf(tom)
                h.writes.failOnAudience = personGone
                h.viewModel.start(chainsComplete = true, startsAtMomentPage = true)
                h.viewModel.save(thenComplete = true)
                advanceUntilIdle()
                val ends = h.ends(this) { leave(h.viewModel) }
                assertFalse(h.ui.isCloseConfirmPresented)
                assertEquals(listOf<CaptureFlowEffect>(CaptureFlowEffect.QuickSaved("moment-new")), ends)
                assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
            }
        }

    // ---- A kill (A) ----

    @Test
    fun aRestoredPageIsAtMeWithNoPhotoAnswer() =
        runTest {
            val handle = SavedStateHandle()
            val h = page(handle)
            // An id no random one can hold.
            h.connections.connections = listOf(connection("lea-id", "Léa"), tom)
            h.viewModel.choice.load()
            pickPhoto(h.viewModel)
            advanceUntilIdle()
            settle()
            h.viewModel.choice.tapPerson("lea-id")
            h.viewModel.choice.answerPhoto(true)
            advanceUntilIdle()
            val copy = bundleOf(handle)
            assertFalse("no name, no id", copy.keys().any { key -> copy.get<Any>(key).toString().contains("lea-id") })

            val again = Harness(copy)
            again.connections.connections = listOf(lea, tom)
            again.viewModel.uiState.value
            advanceUntilIdle()
            settle()
            assertEquals("Swim", again.ui.flow.draft.name)
            assertTrue(again.ui.flow.hasSnap)
            assertEquals(Pick.ME, again.pick)
            assertNull(again.ui.choice.photo.value)
        }

    /** The system copied the page before the answer; the save landed, and the process died while the audience was on its way. */
    @Test
    fun aKeptMomentNeverComesBackAsADraft() =
        runTest {
            val server = FakeMomentServer()
            val prefs = InMemoryPrefs()
            val handle = SavedStateHandle()
            val h = page(handle, prefs, server)
            pickPhoto(h.viewModel)
            advanceUntilIdle()
            settle()
            val answer = CompletableDeferred<Unit>()
            server.gate = answer
            h.viewModel.save(thenComplete = false)
            runCurrent()
            val copy = bundleOf(handle)
            assertEquals("Swim", copy.get<String>("capture-name"))
            answer.complete(Unit)
            advanceUntilIdle()

            val again = Harness(copy, server, prefs)
            val ends = again.ends(this) { settle() }
            assertEquals(listOf<CaptureFlowEffect>(CaptureFlowEffect.Dismiss), ends)
            assertTrue(again.ui.isAlreadyKept)
            assertEquals("", again.ui.flow.draft.name)
            assertNull(again.ui.snap)
            again.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(1, server.moments.size)
            assertTrue(again.snapRepo.deletedSnapIds.isEmpty())
        }

    @Test
    fun `the draft and the note are settled before the audience leaves`() =
        runTest {
            val prefs = InMemoryPrefs()
            val handle = SavedStateHandle()
            val h = page(handle, prefs)
            h.viewModel.choice.tapPerson("c-1")
            h.writes.audienceGate = CompletableDeferred()
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals("the audience is on its way", 1, h.writes.audienceCalls)
            val copy = bundleOf(handle)
            assertNull(copy.get<String>("capture-name"))
            val again = Harness(copy, prefs = prefs)
            assertTrue(again.ui.isAlreadyKept)
            // Nothing of the moment is on the disk.
            assertFalse(prefs.all.values.any { it.toString().contains("Swim") || it.toString().contains("c-1") })
        }

    @Test
    fun `a save refused or unanswered leaves its form a draft`() =
        runTest {
            for (failure in listOf(postgrestException("moment_empty"), IOException("offline"))) {
                val prefs = InMemoryPrefs()
                val handle = SavedStateHandle()
                val h = page(handle, prefs)
                h.writes.failNext = failure
                h.viewModel.save(thenComplete = false)
                advanceUntilIdle()
                assertFalse("the choice opens again", h.ui.choice.isHeld)
                val again = Harness(bundleOf(handle), prefs = prefs)
                assertFalse(again.ui.isAlreadyKept)
                assertEquals("Swim", again.ui.flow.draft.name)
            }
        }

    @Test
    fun `a lost save is tried again, and shown once it is kept`() =
        runTest {
            val server = FakeMomentServer()
            val h = page(server = server)
            server.faults += Fault.LostAnswer
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(R.string.moment_error_unchecked, h.ui.flow.errorRes)
            assertEquals(1, h.ends(this) { h.viewModel.save(thenComplete = false) }.size)
            assertEquals(1, server.moments.size)
        }

    // ---- The people ----

    @Test
    fun `back from the invite screen, a first connection is found`() =
        runTest {
            val h = page { connections.connections = emptyList() }
            assertTrue(h.ui.choice.hasNoConnection)
            h.connections.connections = listOf(lea)
            h.viewModel.onResumed()
            advanceUntilIdle()
            assertFalse(h.ui.choice.hasNoConnection)
        }

    @Test
    fun `a screen gone during the audience still shows the moment and frees the voice`() =
        runTest {
            val h = page()
            recordAndKeep(h)
            advanceUntilIdle()
            h.viewModel.choice.tapPerson("c-1")
            val gate = CompletableDeferred<Unit>()
            h.writes.audienceGate = gate
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            clear(h.viewModel)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("moment-new" to withLea), h.writes.audiences)
            assertTrue(
                h.voices.repo.deletedPaths
                    .isEmpty(),
            )
        }

    @Test
    fun `Save and make it a pebble names nobody, so it is there only at Me and shows nobody the moment`() =
        runTest {
            val h = page()
            assertTrue(h.ui.offersPebble)
            for (choose in listOf<(CaptureFlowViewModel) -> Unit>(
                { it.choice.tapPerson("c-1") },
                { it.choice.choose(MomentAudience.CONNECTIONS) },
                { it.choice.choose(MomentAudience.PUBLIC) },
            )) {
                choose(h.viewModel)
                // A tap that lands before the button is gone from the screen.
                h.viewModel.save(thenComplete = true)
                advanceUntilIdle()
                assertFalse(h.ui.offersPebble)
                assertTrue(h.writes.saved.isEmpty())
                assertEquals(0, h.writes.audienceCalls)
            }
            h.viewModel.choice.choose(MomentAudience.SECRET)
            advanceUntilIdle()
            assertTrue(h.ui.offersPebble)
            val ends = h.ends(this) { h.viewModel.save(thenComplete = true) }
            assertEquals(listOf<CaptureFlowEffect>(CaptureFlowEffect.SavedThenComplete("moment-new")), ends)
            assertEquals(0, h.writes.audienceCalls)
        }

    // ---- Retry: only for who the line names ----

    private suspend fun TestScope.refusedAsGone(people: List<String>): Harness {
        val h = page()
        people.forEach(h.viewModel.choice::tapPerson)
        h.writes.failOnAudience = personGone
        h.connections.failNext = IOException("offline")
        h.viewModel.save(thenComplete = false)
        advanceUntilIdle()
        assertEquals(Unshared(isUnchecked = false), h.ui.unshared)
        assertEquals(people, h.pick.people)
        assertEquals(1, h.writes.audienceCalls)
        return h
    }

    @Test
    fun `someone gone and no list to tell who, Retry reads the list and sends nothing until it is read`() =
        runTest {
            val h = refusedAsGone(listOf("c-1", "c-2"))
            h.connections.failNext = IOException("offline")
            repeat(2) {
                assertTrue(h.ends(this) { h.viewModel.onRetryShare() }.isEmpty())
                assertEquals(1, h.writes.audienceCalls)
                if (it == 0) assertEquals("not read: nothing changed", Unshared(isUnchecked = false), h.ui.unshared)
                h.connections.connections = listOf(lea)
            }
            // Read now: Tom has left, and the line names Léa.
            assertEquals(listOf("c-1"), h.pick.people)
            assertEquals(Unshared(isUnchecked = false), h.ui.unshared)

            assertEquals(1, h.ends(this) { h.viewModel.onRetryShare() }.size)
            assertEquals(listOf("moment-new" to withLea), h.writes.audiences)
        }

    @Test
    fun `nobody left once the list is read, nothing is sent and the moment stays for me`() =
        runTest {
            val h = refusedAsGone(listOf("c-1", "c-2"))
            h.connections.connections = emptyList()
            assertTrue(h.ends(this) { h.viewModel.onRetryShare() }.isEmpty())
            assertEquals(Pick.ME, h.pick)
            assertNull(h.ui.unshared)
            assertEquals(R.string.sharing_stays_with_you, h.ui.flow.errorRes)
            assertEquals(1, h.writes.audienceCalls)
        }

    @Test
    fun `someone without a name is read again before Retry shows them the moment`() =
        runTest {
            val h = page()
            h.connections.connections = listOf(connection("c-1", null), tom)
            h.viewModel.choice.load()
            advanceUntilIdle()
            h.viewModel.choice.tapPerson("c-1")
            h.writes.failOnAudience = postgrestException("audience_not_allowed")
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            h.connections.connections = listOf(lea, tom)
            assertTrue(h.ends(this) { h.viewModel.onRetryShare() }.isEmpty())
            assertTrue(h.writes.audiences.isEmpty())
            assertEquals(1, h.ends(this) { h.viewModel.onRetryShare() }.size)
            assertEquals(listOf("moment-new" to withLea), h.writes.audiences)
        }

    @Test
    fun `two taps on Retry while the list is read are one read`() =
        runTest {
            val h = refusedAsGone(listOf("c-1", "c-2"))
            val before = h.connections.listCount
            h.viewModel.onRetryShare()
            h.viewModel.onRetryShare()
            advanceUntilIdle()
            assertEquals(before + 1, h.connections.listCount)
            assertEquals(1, h.writes.audienceCalls)
            // Everyone is still there: they are named, and the next tap is for them.
            assertEquals(listOf("c-1", "c-2"), h.pick.people)
            assertEquals(1, h.ends(this) { h.viewModel.onRetryShare() }.size)
            assertEquals(1, h.writes.audiences.size)
        }

    // ---- The close dialog: never a way round the bar's button ----

    @Test
    fun `the close dialog keeps only what the button could keep, as things stand while it is open`() =
        runTest {
            val h = page(name = "")
            recordAndKeep(h)
            settle()
            h.viewModel.choice.tapPerson("c-1")
            advanceUntilIdle()
            h.viewModel.onCloseRequested()
            assertTrue(h.ui.isCloseConfirmPresented)
            assertFalse("Léa would see nothing", h.ui.closeOffersSave)
            h.viewModel.onSaveFromClose()
            advanceUntilIdle()
            assertTrue(h.writes.saved.isEmpty())

            // The only person picked is gone while the dialog is up: it is for me again, and can be kept.
            h.viewModel.onCloseRequested()
            h.connections.connections = listOf(tom)
            h.viewModel.choice.load()
            advanceUntilIdle()
            assertEquals(Pick.ME, h.pick)
            assertTrue(h.ui.closeOffersSave)
        }

    // ---- Noted as kept after the page was made again ----

    /** The activity went during a save and the process did not: a new page over the old one's draft, then the answer. */
    private fun TestScope.madeAgainDuringTheSave(
        server: FakeMomentServer,
        onNewPage: (Harness) -> Unit = {},
    ): Harness {
        val prefs = InMemoryPrefs()
        val handle = SavedStateHandle()
        val h = page(handle, prefs, server)
        pickPhoto(h.viewModel)
        advanceUntilIdle()
        settle()
        val answer = CompletableDeferred<Unit>()
        server.gate = answer
        h.viewModel.save(thenComplete = false)
        runCurrent()
        val again = Harness(bundleOf(handle), server, prefs)
        again.connections.connections = listOf(lea, tom)
        again.viewModel.start(chainsComplete = false, startsAtMomentPage = true)
        again.viewModel.onResumed()
        settle()
        assertEquals("a draft, for now", "Swim", again.ui.flow.draft.name)
        onNewPage(again)
        settle()
        answer.complete(Unit)
        advanceUntilIdle()
        return again
    }

    @Test
    fun aFormNotedMeanwhileIsFinishedAtThePressOrTheResume() =
        runTest {
            val ways =
                mapOf<String, (CaptureFlowViewModel) -> Unit>(
                    "the press" to { it.save(thenComplete = false) },
                    "the resume" to { it.onResumed() },
                )
            for ((way, act) in ways) {
                val server = FakeMomentServer()
                val again = madeAgainDuringTheSave(server)
                val ends = again.ends(this) { act(again.viewModel) }
                settle()
                assertEquals(way, listOf<CaptureFlowEffect>(CaptureFlowEffect.Dismiss), ends)
                assertTrue(way, again.ui.isAlreadyKept)
                assertEquals("$way: nothing is sent again", 1, server.saves.size)
                assertTrue("$way: the photo is the moment's", again.snapRepo.deletedSnapIds.isEmpty())
            }
        }

    @Test
    fun `what was written or chosen on the page made again is not lost with the old draft`() =
        runTest {
            val server = FakeMomentServer()
            val again = madeAgainDuringTheSave(server) { it.viewModel.machine().setDescription("Cold water") }
            again.viewModel.onResumed()
            settle()
            assertFalse(again.ui.isAlreadyKept)
            again.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals("Cold water", server.moments.single().description)

            val chosen = madeAgainDuringTheSave(FakeMomentServer()) { it.viewModel.choice.tapPerson("c-1") }
            chosen.viewModel.onResumed()
            settle()
            assertFalse(chosen.ui.isAlreadyKept)
            assertEquals(listOf("c-1"), chosen.pick.people)
        }

    @Test
    fun `a resume while the kept moment waits for its people changes nothing`() =
        runTest {
            val h = page()
            h.viewModel.choice.tapPerson("c-1")
            h.writes.failOnAudience = postgrestException("audience_not_allowed")
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertTrue(h.ends(this) { h.viewModel.onResumed() }.isEmpty())
            assertEquals(Unshared(isUnchecked = false), h.ui.unshared)
        }

    @Test
    fun `a restored page kept with nobody left to show it to still goes where a save goes`() =
        runTest {
            val handle = SavedStateHandle()
            page(handle)
            settle()
            val again = Harness(bundleOf(handle))
            again.connections.connections = listOf(lea)
            again.viewModel.start(chainsComplete = false, startsAtMomentPage = true)
            settle()
            again.viewModel.choice.tapPerson("c-1")
            again.connections.connections = listOf(tom)
            again.writes.failOnAudience = personGone
            again.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(Pick.ME, again.pick)
            assertEquals("Swim", again.ui.flow.draft.name)
            // Its own save noted the form: that is not a page made again.
            assertTrue(again.ends(this) { again.viewModel.onResumed() }.isEmpty())
            val ends = again.ends(this) { again.viewModel.save(thenComplete = false) }
            assertEquals(listOf<CaptureFlowEffect>(CaptureFlowEffect.QuickSaved("moment-new")), ends)
        }

    // ---- The photo ----

    @Test
    fun `signed out, the cross and Retry on the photo say so`() =
        runTest {
            for (act in listOf<(CaptureFlowViewModel) -> Unit>({ it.onRemovePhoto() }, { it.onRetryPhoto() })) {
                val h = page()
                pickPhoto(h.viewModel)
                advanceUntilIdle()
                settle()
                h.supabase.session = null
                act(h.viewModel)
                settle()
                assertEquals(R.string.record_signed_out_error, h.ui.photoErrorRes)
                assertNotNull(h.ui.snap)
            }
        }

    @Test
    fun `a photo that cannot be made ready leaves the date alone, one that can gives its own`() =
        runTest {
            val taken = OffsetDateTime.parse("2026-10-11T18:05:27+02:00")
            val h = page()
            val before = h.ui.flow.draft.happenedAt
            h.media.captureDateResult = taken
            h.media.processGates += CompletableDeferred<Unit>().apply { completeExceptionally(IOException("no renditions")) }
            pickPhoto(h.viewModel)
            advanceUntilIdle()
            settle()
            assertEquals(R.string.photo_unreadable, h.ui.photoErrorRes)
            assertEquals(before, h.ui.flow.draft.happenedAt)
            assertEquals(WhenSource.NOW, h.ui.flow.whenSource)

            pickPhoto(h.viewModel)
            advanceUntilIdle()
            settle()
            assertEquals(taken, h.ui.flow.draft.happenedAt)
            assertEquals(WhenSource.PHOTO, h.ui.flow.whenSource)
        }

    @Test
    fun aPhotoOnItsWayIsNotAnUntouchedPage() =
        runTest {
            val h = page(name = "")
            val read = CompletableDeferred<Unit>()
            val made = CompletableDeferred<Unit>()
            h.media.loadGates += read
            h.media.processGates += made
            pickPhoto(h.viewModel)
            settle()
            assertFalse("being read", h.viewModel.isPageUntouched)
            read.complete(Unit)
            settle()
            assertFalse("being made ready", h.viewModel.isPageUntouched)
            assertNull(h.ui.snap)
            made.completeExceptionally(IOException("no renditions"))
            advanceUntilIdle()
            settle()
            assertTrue("it never came", h.viewModel.isPageUntouched)
        }
}
