package app.pbbls.android.features.path

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModelStore
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PebbleSnapPayload
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent
import app.pbbls.android.testing.FakeComposerMedia
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeProfileService
import app.pbbls.android.testing.FakeSnapWriteRepository
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceForms
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.UiFixtures
import app.pbbls.android.testing.connection
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.recordEffects
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * Edit moment's photo swap (R6). Under Robolectric only because a pick takes a
 * `Uri`, which cannot be built on the plain JVM (#857); the ViewModel itself is
 * driven exactly as in [EditMomentViewModelTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class EditMomentPhotoSwapTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Harness(
        val read: FakeMomentReadService = FakeMomentReadService(),
        val writes: FakeMomentWriteService = FakeMomentWriteService(),
        val supabase: FakeSupabaseService = FakeSupabaseService(session = testSession("user-1")),
        val snapRepo: FakeSnapWriteRepository = FakeSnapWriteRepository(),
        val media: FakeComposerMedia = FakeComposerMedia(),
        val profiles: FakeProfileService = FakeProfileService(),
    ) {
        val voices = FakeVoiceForms()
        val viewModel =
            EditMomentViewModel(
                moments = read,
                writes = writes,
                supabase = supabase,
                snapFiles = snapRepo,
                media = media,
                profiles = profiles,
                haptics = HapticsPreference(inMemorySettings()),
                karma = KarmaNotificationService(CoroutineScope(Job())),
                voices = voices.controllers,
                audiences = AudienceKnowledge(),
                connectionsService = FakeConnectionsService(listOf(connection("lea", "Léa"), connection("tom", "Tom"))),
            )
    }

    /** Loads a moment holding photo A, detaches it, picks photo B and lets B upload; returns B's snap id. */
    private fun TestScope.swapToNewPhoto(
        h: Harness,
        sharing: MomentSharing? = null,
    ): String {
        h.read.moments =
            mapOf("moment-1" to UiFixtures.momentDetail(snaps = listOf(MomentSnap("snap-a", "user-1/snap-a", 0)), sharing = sharing))
        h.media.processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2))
        h.viewModel.start("moment-1")
        advanceUntilIdle()
        h.viewModel.onRemoveExistingSnap()
        h.viewModel.onPhotoPicked(Uri.parse("content://media/picked/1"))
        advanceUntilIdle()
        // Done in the crop editor (#1659).
        h.viewModel.onCropDone()
        advanceUntilIdle()
        Snapshot.sendApplyNotifications()
        advanceUntilIdle()
        return h.snapRepo.uploaded.single()
    }

    @Test
    fun `replacing the saved photo sends the new one and deletes the old files only after the save`() =
        runTest {
            val h = Harness()
            val snapB = swapToNewPhoto(h)
            val gate = CompletableDeferred<Unit>()
            h.writes.gate = gate

            h.viewModel.save()
            runCurrent()
            assertTrue(h.snapRepo.deletedPrefixes.isEmpty())

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(
                listOf(PebbleSnapPayload(snapB, "user-1/$snapB", 0)),
                h.writes.saved
                    .single()
                    .snaps,
            )
            assertEquals(listOf("user-1/snap-a"), h.snapRepo.deletedPrefixes)
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
        }

    @Test
    fun `removing the new photo during a save keeps the files the save points to`() =
        runTest {
            val h = Harness()
            val snapB = swapToNewPhoto(h)
            val gate = CompletableDeferred<Unit>()
            h.writes.gate = gate

            h.viewModel.save()
            runCurrent()
            h.viewModel.onRemovePhoto()
            runCurrent()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(
                listOf(PebbleSnapPayload(snapB, "user-1/$snapB", 0)),
                h.writes.saved
                    .single()
                    .snaps,
            )
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
            assertEquals(listOf("user-1/snap-a"), h.snapRepo.deletedPrefixes)
        }

    private val withFriends = MomentSharing.of(MomentAudience.CONNECTIONS, photosShared = true)

    /** The same swap on a moment [sharing] its photo; returns the content that asks about the new one. */
    private fun TestScope.swapShared(
        h: Harness,
        sharing: MomentSharing = withFriends,
    ): EditMomentUiState.Content {
        swapToNewPhoto(h, sharing)
        return h.viewModel.uiState.value as EditMomentUiState.Content
    }

    @Test
    fun `a new photo on a shared moment is asked about, nothing preselected the first time`() =
        runTest {
            val h = Harness()
            val state = swapShared(h)
            assertTrue(state.asksPhoto)
            assertTrue(state.photoAnswer.mustPick)
            assertFalse(state.canSave)

            h.viewModel.onPhotoAnswer(true)
            h.viewModel.save()
            advanceUntilIdle()

            assertEquals(listOf("moment-1" to withFriends), h.writes.audiences)
            assertEquals(listOf(true), h.profiles.setUsualPhotoAnswerCalls)
        }

    @Test
    fun `the usual answer is preselected, and a no writes no audience`() =
        runTest {
            val h = Harness()
            h.profiles.usualPhotoAnswer = false
            assertTrue(swapShared(h).canSave)

            h.viewModel.save()
            advanceUntilIdle()

            assertEquals(1, h.writes.saved.size)
            assertTrue(h.writes.audiences.isEmpty())
            assertTrue(h.profiles.setUsualPhotoAnswerCalls.isEmpty())
        }

    @Test
    fun `a share withdrawn elsewhere meanwhile stays withdrawn`() =
        runTest {
            val h = Harness()
            h.profiles.usualPhotoAnswer = true
            swapShared(h)
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(sharing = MomentSharing.ONLY_ME))

            h.viewModel.save()
            advanceUntilIdle()

            assertEquals(1, h.writes.saved.size)
            assertTrue(h.writes.audiences.isEmpty())
        }

    @Test
    fun `a photo that could not be shared says so, and Try again shares it without saving twice`() =
        runTest {
            val h = Harness()
            h.profiles.usualPhotoAnswer = true
            h.writes.failOnAudience = java.io.IOException("offline")
            swapShared(h)
            val effects = recordEffects(h.viewModel.effects)

            h.viewModel.save()
            advanceUntilIdle()
            assertTrue((h.viewModel.uiState.value as EditMomentUiState.Content).photoShareFailed)
            assertFalse(EditMomentEffect.Saved in effects.values)

            h.viewModel.retryPhotoShare()
            advanceUntilIdle()
            effects.stop()
            assertTrue(EditMomentEffect.Saved in effects.values)
            assertEquals(1, h.writes.saved.size)
            assertEquals(1, h.writes.audiences.size)
        }

    // ---- Only those the question named ----

    private fun people(
        vararg ids: String,
        photosShared: Boolean = false,
    ) = MomentSharing.of(MomentAudience.PEOPLE, ids.toSet(), photosShared)

    private val Harness.content get() = viewModel.uiState.value as EditMomentUiState.Content

    /** The question named [named] and was answered Yes; by the save the moment is seen by [now]. */
    private fun TestScope.savedWhenSeenBy(
        named: MomentSharing,
        now: MomentSharing,
    ): Harness {
        val h = Harness()
        h.profiles.usualPhotoAnswer = true
        assertEquals("the question names them", named, swapShared(h, named).audience)
        h.seenBy(now)
        h.viewModel.save()
        advanceUntilIdle()
        assertEquals(1, h.writes.saved.size)
        return h
    }

    private fun Harness.seenBy(sharing: MomentSharing) {
        read.moments = mapOf("moment-1" to UiFixtures.momentDetail(sharing = sharing))
    }

    @Test
    fun `the photo goes to those who still see the moment, when nobody was added`() =
        runTest {
            val h = savedWhenSeenBy(named = people("lea", "tom"), now = people("tom"))
            assertEquals(listOf("moment-1" to people("tom", photosShared = true)), h.writes.audiences)
            assertFalse(h.content.asksPhotoAgain)
        }

    @Test
    fun `anyone more, or a wider level, and the photo stays private until the question is answered for them`() =
        runTest {
            val cases =
                listOf(
                    people("lea") to people("lea", "tom"),
                    // As many people, and not the same.
                    people("lea") to people("tom"),
                    people("lea") to MomentSharing.of(MomentAudience.CONNECTIONS),
                    MomentSharing.of(MomentAudience.CONNECTIONS) to MomentSharing.of(MomentAudience.PUBLIC),
                )
            for ((named, now) in cases) {
                val h = savedWhenSeenBy(named, now)
                val effects = recordEffects(h.viewModel.effects)
                assertTrue("$now", h.writes.audiences.isEmpty())
                assertTrue("$now", h.content.asksPhotoAgain)
                assertEquals("the question names them", now, h.content.audience)
                assertTrue("the form is held", h.content.isSaving)
                h.viewModel.answerPhotoAgain(true)
                advanceUntilIdle()
                effects.stop()
                assertEquals(
                    now.connectionIds,
                    h.writes.audiences
                        .single()
                        .second.connectionIds,
                )
                assertTrue(
                    h.writes.audiences
                        .single()
                        .second.photosShared,
                )
                assertEquals(listOf<EditMomentEffect>(EditMomentEffect.Saved), effects.values)
            }
        }

    @Test
    fun `No to the question asked again leaves, with the photo private`() =
        runTest {
            val h = savedWhenSeenBy(named = people("lea"), now = people("lea", "tom"))
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.answerPhotoAgain(false)
            advanceUntilIdle()
            effects.stop()
            assertEquals(listOf<EditMomentEffect>(EditMomentEffect.Saved), effects.values)
            assertTrue(h.writes.audiences.isEmpty())
            assertTrue(h.profiles.setUsualPhotoAnswerCalls.isEmpty())
        }

    @Test
    fun `when nobody can say who sees the moment nothing is shared, and Try again obeys the same rule`() =
        runTest {
            val h = Harness()
            h.profiles.usualPhotoAnswer = true
            swapShared(h, people("lea"))
            h.read.failMoment = IOException("offline")
            h.viewModel.save()
            advanceUntilIdle()
            assertTrue(h.writes.audiences.isEmpty())
            assertTrue(h.content.photoShareFailed)

            h.read.failMoment = null
            h.seenBy(people("lea", "tom"))
            h.viewModel.retryPhotoShare()
            advanceUntilIdle()
            assertTrue(h.writes.audiences.isEmpty())
            assertFalse(h.content.photoShareFailed)
            assertTrue(h.content.asksPhotoAgain)
            // And again, if it grew meanwhile.
            h.seenBy(MomentSharing.of(MomentAudience.PUBLIC))
            h.viewModel.answerPhotoAgain(true)
            advanceUntilIdle()
            assertTrue(h.writes.audiences.isEmpty())
            assertEquals(MomentAudience.PUBLIC, h.content.audience?.level)
        }

    @Test
    fun `Not now always leaves`() =
        runTest {
            val h = Harness()
            h.profiles.usualPhotoAnswer = true
            swapShared(h, people("lea"))
            h.read.failMoment = IOException("offline")
            h.viewModel.save()
            advanceUntilIdle()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.skipPhotoShare()
            advanceUntilIdle()
            effects.stop()
            assertEquals(listOf<EditMomentEffect>(EditMomentEffect.Saved), effects.values)
        }

    @Test
    fun `a moment only its owner sees asks nothing`() =
        runTest {
            val state = swapShared(Harness(), MomentSharing.ONLY_ME)
            assertFalse(state.asksPhoto)
            assertTrue(state.canSave)
        }

    // ---- The screen torn down while its save runs (F5) ----

    /** Whatever the save's answer, the photo and the take it names are the moment's, or may be. */
    @Test
    fun aFileNamedByASaveInFlightIsNotDiscarded() =
        runTest {
            for (failure in listOf(null, IOException("the answer was lost"))) {
                val h = Harness()
                swapToNewPhoto(h)
                h.viewModel.voiceForm.openRecorder()
                h.viewModel.voiceForm.recorderMachine
                    .send(VoiceMachineIntent.RECORD)
                advanceTimeBy(5_000)
                h.viewModel.voiceForm.recorderMachine
                    .send(VoiceMachineIntent.STOP)
                runCurrent()
                h.viewModel.voiceForm.keep()
                runCurrent()
                val gate = CompletableDeferred<Unit>()
                h.writes.gate = gate
                h.writes.failNext = failure
                h.viewModel.save()
                runCurrent()

                h.viewModel.dismiss()
                ViewModelStore().run {
                    put("edit", h.viewModel)
                    clear()
                }
                advanceUntilIdle()
                assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
                assertTrue(
                    h.voices.repo.deletedPaths
                        .isEmpty(),
                )

                gate.complete(Unit)
                advanceUntilIdle()
                assertTrue("$failure", h.snapRepo.deletedSnapIds.isEmpty())
                assertTrue(
                    "$failure",
                    h.voices.repo.deletedPaths
                        .isEmpty(),
                )
            }
        }

    @Test
    fun `leaving after a lost answer keeps the new photo the moment uses, and does not wait to know`() =
        runTest {
            val h = Harness()
            val snapB = swapToNewPhoto(h)
            h.writes.failNext = IOException("the answer was lost")
            h.viewModel.save()
            advanceUntilIdle()
            val answer = CompletableDeferred<Unit>()
            h.snapRepo.momentOf = { id ->
                answer.await()
                "moment-1".takeIf { id == snapB }
            }
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.dismiss()
            runCurrent()
            assertEquals(listOf<EditMomentEffect>(EditMomentEffect.Dismissed), effects.values)
            answer.complete(Unit)
            advanceUntilIdle()
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
            effects.stop()
        }
}
