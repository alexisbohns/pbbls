package app.pbbls.android.features.path.capture

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.PebbleSnapPayload
import app.pbbls.android.core.model.VoiceSavePayload
import app.pbbls.android.core.model.crop.CropRatio
import app.pbbls.android.features.path.PathFocusRequests
import app.pbbls.android.features.path.voice.VoiceQuestion
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent
import app.pbbls.android.testing.FakeAchievementsService
import app.pbbls.android.testing.FakeCameraPhotos
import app.pbbls.android.testing.FakeComposerMedia
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeMomentServer.Fault
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeSnapWriteRepository
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceForms
import app.pbbls.android.testing.MainDispatcherRule
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.postgrestException
import app.pbbls.android.testing.recordEffects
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.OffsetDateTime

/**
 * Capture's orchestration (A-2, A-3, R2, R14). Under Robolectric because a
 * photo pick takes a `Uri`, which cannot be built on the plain JVM (#857).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CaptureFlowViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Harness(
        handle: SavedStateHandle = SavedStateHandle(),
        /** A server that keeps what it is sent and can lose an answer; without one, [writes] takes the saves. */
        server: FakeMomentServer? = null,
    ) {
        val writes = FakeMomentWriteService()
        val snapRepo = FakeSnapWriteRepository().apply { if (server != null) momentOf = server::momentIdOfSnap }
        val media = FakeComposerMedia().apply { processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2)) }
        val focusRequests = PathFocusRequests()
        val photos = FakeCameraPhotos()
        val achievements = FakeAchievementsService()
        val voices = FakeVoiceForms().apply { if (server != null) repo.momentOf = server::momentIdOfVoice }
        val viewModel =
            CaptureFlowViewModel(
                savedState = handle,
                writes = server ?: writes,
                reads = server ?: FakeMomentReadService(),
                supabase = FakeSupabaseService(session = testSession("user-1")),
                media = media,
                focusRequests = focusRequests,
                snapRepo = snapRepo,
                haptics = HapticsPreference(inMemorySettings()),
                photos = photos,
                achievements = achievements,
                voices = voices.controllers,
            )
        val voiceForm get() = viewModel.voiceForm
        val pendingVoice get() = (viewModel.uiState.value.voice as FormVoice.Pending).voice
    }

    /** Opens the recorder, records five seconds and keeps them. */
    private fun TestScope.recordAndKeep(h: Harness) {
        recordTake(h)
        h.voiceForm.keep()
        runCurrent()
    }

    private fun TestScope.recordTake(h: Harness) {
        h.voices.machines.capture.recordedMs = 5_000
        h.voiceForm.openRecorder()
        h.voiceForm.recorderMachine.send(VoiceMachineIntent.RECORD)
        advanceTimeBy(5_000)
        h.voiceForm.recorderMachine.send(VoiceMachineIntent.STOP)
        runCurrent()
    }

    /** What the system calls when the screen is gone for good. */
    private fun clear(viewModel: CaptureFlowViewModel) {
        val store = ViewModelStore()
        store.put("capture", viewModel)
        store.clear()
    }

    private val pick: Uri = Uri.parse("content://media/picked/1")

    /** A library pick through the crop editor (#1659): read, then Done on the framing it opened with. */
    private fun TestScope.pickAndCrop(viewModel: CaptureFlowViewModel) {
        viewModel.onPhotoPicked(pick)
        runCurrent()
        viewModel.onCropDone()
    }

    /** A shot through the crop editor: read, then Done. */
    private fun TestScope.shootAndCrop(viewModel: CaptureFlowViewModel) {
        viewModel.onCameraResult(taken = true)
        runCurrent()
        viewModel.onCropDone()
    }

    /** The coordinator's photo state reaches the flow through `snapshotFlow`, which waits for an apply. */
    private fun TestScope.settle() {
        runCurrent()
        Snapshot.sendApplyNotifications()
        runCurrent()
    }

    @Test
    fun `saving sends a whole-second save_moment and dismisses`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.machine().setHappenedAt(OffsetDateTime.parse("2026-10-12T08:40:00.5+02:00"))
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Swim at dawn")
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(
                MomentSavePayload(name = "Swim at dawn", happenedAt = OffsetDateTime.parse("2026-10-12T08:40:00.5+02:00")),
                h.writes.saved.single(),
            )
            assertEquals(listOf(CaptureFlowEffect.Saved), effects.values.filterNot { it is CaptureFlowEffect.Haptic })
            effects.stop()
        }

    @Test
    fun `a plain save checks achievements once, a chained save leaves it to Complete, a failed one checks nothing`() =
        runTest {
            val plain = Harness()
            plain.viewModel.machine().goTo(CaptureStep.MOMENT)
            plain.viewModel.machine().setName("Walk")
            plain.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(1, plain.achievements.fireCheckCount)

            val chained = Harness()
            chained.viewModel.machine().goTo(CaptureStep.MOMENT)
            chained.viewModel.machine().setName("Walk")
            chained.viewModel.save(thenComplete = true)
            advanceUntilIdle()
            assertEquals(0, chained.achievements.fireCheckCount)

            val failing = Harness()
            failing.writes.failNext = java.io.IOException("offline")
            failing.viewModel.machine().goTo(CaptureStep.MOMENT)
            failing.viewModel.machine().setName("Walk")
            failing.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(0, failing.achievements.fireCheckCount)
        }

    @Test
    fun `make it a pebble now saves, then hands over the new moment id`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.writes.nextMomentId = "m-9"
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Walk")
            h.viewModel.save(thenComplete = true)
            advanceUntilIdle()
            assertEquals(listOf(CaptureFlowEffect.SavedThenComplete("m-9")), effects.values.filterNot { it is CaptureFlowEffect.Haptic })
            effects.stop()
        }

    @Test
    fun `a plain save by default does not chain into complete`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start(chainsComplete = false)
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Walk")
            h.viewModel.save(thenComplete = h.viewModel.uiState.value.chainsComplete)
            advanceUntilIdle()
            assertEquals(listOf(CaptureFlowEffect.Saved), effects.values.filterNot { it is CaptureFlowEffect.Haptic })
            effects.stop()
        }

    @Test
    fun `opened as Home's new pebble, the primary save chains into complete`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.writes.nextMomentId = "m-7"
            h.viewModel.start(chainsComplete = true)
            assertTrue(h.viewModel.uiState.value.chainsComplete)
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Walk")
            h.viewModel.save(thenComplete = h.viewModel.uiState.value.chainsComplete)
            advanceUntilIdle()
            assertEquals(listOf(CaptureFlowEffect.SavedThenComplete("m-7")), effects.values.filterNot { it is CaptureFlowEffect.Haptic })
            effects.stop()
        }

    @Test
    fun `opened as Home's new pebble, the close dialog's save is still a plain save`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start(chainsComplete = true)
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Walk")
            h.viewModel.onCloseRequested()
            h.viewModel.onSaveFromClose()
            advanceUntilIdle()
            assertEquals(listOf(CaptureFlowEffect.Saved), effects.values.filterNot { it is CaptureFlowEffect.Haptic })
            effects.stop()
        }

    @Test
    fun `a saved capture asks the path to focus its week`() =
        runTest {
            val h = Harness()
            h.writes.nextMomentId = "M-9"
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Walk")
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals("m-9", h.focusRequests.consume())
        }

    @Test
    fun `a failed save asks the path for nothing`() =
        runTest {
            val h = Harness()
            h.writes.failNext = postgrestException("moment_empty")
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Walk")
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertNull(h.focusRequests.consume())
            assertEquals(R.string.moment_error_empty, h.viewModel.uiState.value.flow.errorRes)
            assertEquals(CaptureStep.MOMENT, h.viewModel.uiState.value.flow.step)
        }

    @Test
    fun `a photo's capture date seeds when and says so`() =
        runTest {
            val h = Harness()
            h.media.captureDateResult = OffsetDateTime.parse("2026-10-11T18:05:27Z")
            pickAndCrop(h.viewModel)
            settle()
            val state = h.viewModel.uiState.value
            assertEquals(OffsetDateTime.parse("2026-10-11T18:05:27Z"), state.flow.draft.happenedAt)
            assertEquals(WhenSource.PHOTO, state.flow.whenSource)
            assertTrue(state.flow.hasSnap)
        }

    @Test
    fun `a photo-only moment sends its uploaded snap and no name`() =
        runTest {
            val h = Harness()
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            val saved = h.writes.saved.single()
            assertNull(saved.name)
            val snapId = h.snapRepo.uploaded.single()
            assertEquals(listOf(PebbleSnapPayload(snapId, "user-1/$snapId", 0)), saved.snaps)
            // The files now belong to the moment.
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
        }

    @Test
    fun `a failed save keeps the uploaded files for the retry`() =
        runTest {
            val h = Harness()
            pickAndCrop(h.viewModel)
            settle()
            h.writes.failNext = postgrestException("media_quota_exceeded")
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(R.string.moment_error_media_quota, h.viewModel.uiState.value.flow.errorRes)
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
        }

    @Test
    fun `discarding asks first when there is input, and deletes the uploaded files`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.onCloseRequested()
            assertTrue(h.viewModel.uiState.value.isCloseConfirmPresented)
            // A photo alone is savable, so the dialog offers Save moment too (R2).
            assertTrue(h.viewModel.uiState.value.closeOffersSave)
            h.viewModel.onDiscard()
            advanceUntilIdle()
            assertEquals(1, h.snapRepo.deletedSnapIds.size)
            assertTrue(CaptureFlowEffect.Dismiss in effects.values)
            assertTrue(h.writes.saved.isEmpty())
            effects.stop()
        }

    @Test
    fun `keep going closes the dialog and stays`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.machine().setName("Walk")
            h.viewModel.onCloseRequested()
            h.viewModel.onKeepGoing()
            advanceUntilIdle()
            assertFalse(h.viewModel.uiState.value.isCloseConfirmPresented)
            assertTrue(effects.values.none { it is CaptureFlowEffect.Dismiss })
            effects.stop()
        }

    @Test
    fun `saving from the close dialog saves the moment`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Walk")
            h.viewModel.onCloseRequested()
            assertTrue(h.viewModel.uiState.value.closeOffersSave)
            h.viewModel.onSaveFromClose()
            advanceUntilIdle()
            assertEquals(
                "Walk",
                h.writes.saved
                    .single()
                    .name,
            )
            assertTrue(CaptureFlowEffect.Saved in effects.values)
            effects.stop()
        }

    @Test
    fun `an upload in flight keeps Save moment out of the close dialog`() =
        runTest {
            val h = Harness()
            h.snapRepo.uploadGate = CompletableDeferred()
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.onCloseRequested()
            assertTrue(h.viewModel.uiState.value.isCloseConfirmPresented)
            assertFalse(h.viewModel.uiState.value.closeOffersSave)
        }

    @Test
    fun `closing an empty capture does not ask`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.onCloseRequested()
            advanceUntilIdle()
            assertFalse(h.viewModel.uiState.value.isCloseConfirmPresented)
            assertTrue(CaptureFlowEffect.Dismiss in effects.values)
            effects.stop()
        }

    @Test
    fun `back walks the steps and closes from the photo`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.onSystemBack()
            assertEquals(CaptureStep.PHOTO, h.viewModel.machine().step)
            h.viewModel.onSystemBack()
            advanceUntilIdle()
            assertTrue(CaptureFlowEffect.Dismiss in effects.values)
            effects.stop()
        }

    @Test
    fun `an upload in flight blocks the save with its copy`() =
        runTest {
            val h = Harness()
            h.snapRepo.uploadGate = CompletableDeferred()
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Walk")
            h.viewModel.save(thenComplete = false)
            runCurrent()
            assertEquals(R.string.pebble_save_error_photo_uploading, h.viewModel.uiState.value.flow.errorRes)
            assertTrue(h.writes.saved.isEmpty())
        }

    @Test
    fun `a photo-only capture can be saved only once its photo is up`() =
        runTest {
            val h = Harness()
            val gate = CompletableDeferred<Unit>()
            h.snapRepo.uploadGate = gate
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            settle()
            assertFalse(h.viewModel.uiState.value.canSaveNow)
            gate.complete(Unit)
            settle()
            assertTrue(h.viewModel.uiState.value.canSaveNow)
        }

    @Test
    fun `a photo that failed to upload does not make a nameless capture savable`() =
        runTest {
            val h = Harness()
            h.snapRepo.failNext = IllegalStateException("upload refused")
            pickAndCrop(h.viewModel)
            settle()
            // The coordinator retries once after a pause; that one fails too.
            h.snapRepo.failNext = IllegalStateException("upload refused again")
            advanceUntilIdle()
            settle()
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            settle()
            assertEquals(R.string.pebble_save_error_photo_failed, h.viewModel.uiState.value.snapBlockedMessageRes)
            assertFalse(h.viewModel.uiState.value.canSaveNow)
        }

    @Test
    fun `a save from the close dialog that fails lands on the page to be seen`() =
        runTest {
            val h = Harness()
            h.writes.failNext = postgrestException("moment_empty")
            h.viewModel.machine().setName("Walk")
            h.viewModel.onCloseRequested()
            h.viewModel.onSaveFromClose()
            advanceUntilIdle()
            val flow = h.viewModel.uiState.value.flow
            assertEquals(CaptureStep.MOMENT, flow.step)
            assertEquals(R.string.moment_error_empty, flow.errorRes)
        }

    @Test
    fun `a save refused before the write still lands on the page`() =
        runTest {
            val h = Harness()
            h.snapRepo.uploadGate = CompletableDeferred()
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.machine().goTo(CaptureStep.PHOTO)
            h.viewModel.save(thenComplete = false)
            runCurrent()
            val flow = h.viewModel.uiState.value.flow
            assertEquals(CaptureStep.MOMENT, flow.step)
            assertEquals(R.string.pebble_save_error_photo_uploading, flow.errorRes)
        }

    @Test
    fun `a saved capture takes no second save, close, back or photo`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Walk")
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertFalse(h.viewModel.uiState.value.canSaveNow)

            h.viewModel.save(thenComplete = false)
            h.viewModel.save(thenComplete = true)
            h.viewModel.onCloseRequested()
            h.viewModel.onSystemBack()
            h.viewModel.machine().back()
            pickAndCrop(h.viewModel)
            advanceUntilIdle()
            settle()

            assertEquals(1, h.writes.saved.size)
            assertEquals(listOf(CaptureFlowEffect.Saved), effects.values.filterNot { it is CaptureFlowEffect.Haptic })
            assertFalse(h.viewModel.uiState.value.isCloseConfirmPresented)
            assertEquals(CaptureStep.MOMENT, h.viewModel.uiState.value.flow.step)
            assertTrue(h.snapRepo.uploaded.isEmpty())
            effects.stop()
        }

    @Test
    fun `discarding during an upload cancels it, so nothing lands after the cleanup`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            val gate = CompletableDeferred<Unit>()
            h.snapRepo.uploadGate = gate
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.onCloseRequested()
            h.viewModel.onDiscard()
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()
            settle()
            assertTrue(h.snapRepo.uploaded.isEmpty())
            assertEquals(1, h.snapRepo.deletedSnapIds.size)
            assertNull(h.viewModel.uiState.value.snap)
            assertTrue(CaptureFlowEffect.Dismiss in effects.values)
            effects.stop()
        }

    @Test
    fun `a pick still being read is something to keep, and discarding drops it`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            val read = CompletableDeferred<Unit>()
            h.media.processGate = read
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.onCloseRequested()
            assertTrue(h.viewModel.uiState.value.isCloseConfirmPresented)
            assertFalse(h.viewModel.uiState.value.closeOffersSave)
            h.viewModel.onDiscard()
            advanceUntilIdle()
            read.complete(Unit)
            advanceUntilIdle()
            settle()
            assertTrue(h.snapRepo.uploaded.isEmpty())
            assertNull(h.viewModel.uiState.value.snap)
            assertTrue(CaptureFlowEffect.Dismiss in effects.values)
            effects.stop()
        }

    @Test
    fun `a pick still being read blocks the save like an upload`() =
        runTest {
            val h = Harness()
            h.media.processGate = CompletableDeferred()
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Walk")
            pickAndCrop(h.viewModel)
            settle()
            assertEquals(R.string.pebble_save_error_photo_uploading, h.viewModel.uiState.value.snapBlockedMessageRes)
            assertFalse(h.viewModel.uiState.value.canSaveNow)
            h.viewModel.save(thenComplete = false)
            runCurrent()
            assertTrue(h.writes.saved.isEmpty())
        }

    @Test
    fun `name, words, date, its source and step survive process death`() =
        runTest {
            val handle = SavedStateHandle()
            val first = Harness(handle)
            first.viewModel.machine().setName("Walk")
            first.viewModel.machine().setDescription("Along the canal.")
            first.viewModel.machine().setHappenedAt(OffsetDateTime.parse("2026-10-12T06:40:00Z"))
            first.viewModel.machine().goTo(CaptureStep.MOMENT)
            advanceUntilIdle()
            val second = Harness(handle)
            val state = second.viewModel.uiState.value.flow
            assertEquals("Walk", state.draft.name)
            assertEquals("Along the canal.", state.draft.description)
            assertEquals(OffsetDateTime.parse("2026-10-12T06:40:00Z").toInstant(), state.draft.happenedAt.toInstant())
            assertEquals(WhenSource.EDITED, state.whenSource)
            assertEquals(CaptureStep.MOMENT, state.step)
        }

    @Test
    fun `a step saved by an older build resolves to the photo`() =
        runTest {
            val handle = SavedStateHandle(mapOf("capture-step" to "WHEN"))
            assertEquals(
                CaptureStep.PHOTO,
                Harness(handle)
                    .viewModel.uiState.value.flow.step,
            )
        }

    @Test
    fun `an uploaded photo survives process death as a pending upload, on the page, with no network`() =
        runTest {
            val handle = SavedStateHandle()
            val first = Harness(handle)
            pickAndCrop(first.viewModel)
            settle()
            val snapId = first.snapRepo.uploaded.single()
            assertEquals(snapId, handle.get<String>("capture-snap-id"))

            val second = Harness(handle)
            // Straight away: no collector has run, nothing was awaited.
            val ui = second.viewModel.uiState.value
            assertEquals(CaptureStep.MOMENT, ui.flow.step)
            assertTrue(ui.flow.hasSnap)
            val restored = (ui.snap as FormSnap.Pending).snap
            assertEquals(snapId, restored.id)
            assertEquals(AttachedSnap.UploadState.UPLOADED, restored.state)
            assertTrue(ui.canSaveNow)
        }

    @Test
    fun `a photo still uploading is not kept across a kill`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            h.snapRepo.uploadGate = CompletableDeferred()
            pickAndCrop(h.viewModel)
            settle()
            assertNull(handle.get<String>("capture-snap-id"))
        }

    @Test
    fun `discarding a restored photo deletes its files, and nothing is written back`() =
        runTest {
            val handle = SavedStateHandle(mapOf("capture-snap-id" to "snap-restored", "capture-words" to "Hello"))
            val h = Harness(handle)
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.onCloseRequested()
            h.viewModel.onDiscard()
            advanceUntilIdle()
            settle()
            assertEquals(listOf("snap-restored"), h.snapRepo.deletedSnapIds)
            assertTrue(CaptureFlowEffect.Dismiss in effects.values)
            // A write after the discard must not bring the draft back.
            h.viewModel.machine().setDescription("late")
            h.viewModel.machine().setName("late")
            advanceUntilIdle()
            settle()
            assertNull(handle.get<String>("capture-snap-id"))
            assertNull(handle.get<String>("capture-words"))
            assertNull(handle.get<String>("capture-name"))
            effects.stop()
        }

    @Test
    fun `a saved moment leaves no draft behind`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            h.viewModel.machine().setName("Walk")
            h.viewModel.machine().setDescription("Words")
            advanceUntilIdle()
            assertEquals("Words", handle.get<String>("capture-words"))
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertNull(handle.get<String>("capture-words"))
            assertNull(handle.get<String>("capture-name"))
        }

    @Test
    fun `the words are sent with the save, trimmed`() =
        runTest {
            val h = Harness()
            h.viewModel.machine().setName("Walk")
            h.viewModel.machine().setDescription("  Along the canal.  ")
            h.viewModel.save(thenComplete = true)
            advanceUntilIdle()
            assertEquals(
                "Along the canal.",
                h.writes.saved
                    .single()
                    .description,
            )
        }

    @Test
    fun `a words-only draft cannot save, and closing it asks without offering Save`() =
        runTest {
            val h = Harness()
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setDescription("We sat by the canal.")
            settle()
            assertFalse(h.viewModel.uiState.value.canSaveNow)
            h.viewModel.save(thenComplete = false)
            runCurrent()
            assertTrue(h.writes.saved.isEmpty())
            h.viewModel.onCloseRequested()
            assertTrue(h.viewModel.uiState.value.isCloseConfirmPresented)
            assertFalse(h.viewModel.uiState.value.closeOffersSave)
        }

    @Test
    fun `a quick moment's save hands its id over to open it`() =
        runTest {
            val h = Harness()
            h.writes.nextMomentId = "m-quick"
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start(chainsComplete = false, startsAtMomentPage = true)
            h.viewModel.machine().setName("Swim at dawn")
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            val saved = effects.values.filterIsInstance<CaptureFlowEffect.QuickSaved>().single()
            assertEquals("m-quick", saved.momentId)
            effects.stop()
        }

    @Test
    fun `a quick moment opens on the page with no way back to the photo`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start(chainsComplete = false, startsAtMomentPage = true, promptReason = "remember")
            assertEquals(CaptureStep.MOMENT, h.viewModel.uiState.value.flow.step)
            assertEquals("remember", h.viewModel.uiState.value.promptReason)
            h.viewModel.onSystemBack()
            advanceUntilIdle()
            // Back is close: nothing was typed, so it leaves at once.
            assertTrue(CaptureFlowEffect.Dismiss in effects.values)
            assertEquals(CaptureStep.MOMENT, h.viewModel.machine().step)
            effects.stop()
        }

    @Test
    fun `a quick moment sent back to the photo stays there after process death`() =
        runTest {
            val handle = SavedStateHandle()
            val first = Harness(handle)
            first.viewModel.start(chainsComplete = false, startsAtMomentPage = true)
            first.viewModel.machine().back()
            advanceUntilIdle()
            assertEquals(CaptureStep.PHOTO, first.viewModel.uiState.value.flow.step)

            val second = Harness(handle)
            second.viewModel.start(chainsComplete = false, startsAtMomentPage = true)
            assertEquals(CaptureStep.PHOTO, second.viewModel.uiState.value.flow.step)
            assertEquals(CaptureStep.PHOTO, second.viewModel.machine().step)
        }

    @Test
    fun `a fresh quick moment goes to the page, once`() =
        runTest {
            val h = Harness()
            h.viewModel.start(chainsComplete = false, startsAtMomentPage = true)
            assertEquals(CaptureStep.MOMENT, h.viewModel.uiState.value.flow.step)
            h.viewModel.machine().back()
            // A second start (the key's remember recomputed) must not drag it forward again.
            h.viewModel.start(chainsComplete = false, startsAtMomentPage = true)
            assertEquals(CaptureStep.PHOTO, h.viewModel.machine().step)
        }

    @Test
    fun `the name and the words never end on half an emoji`() =
        runTest {
            val h = Harness()
            // A pair is two chars: 39 letters then the pair straddles the limit of 40.
            h.viewModel.machine().setName("a".repeat(39) + "\uD83D\uDE00")
            assertEquals(
                "a".repeat(39),
                h.viewModel
                    .machine()
                    .draft.name,
            )
            h.viewModel.machine().setDescription("b".repeat(279) + "\uD83D\uDE00")
            assertEquals(
                "b".repeat(279),
                h.viewModel
                    .machine()
                    .draft.description,
            )
            h.viewModel.machine().setName("a".repeat(38) + "\uD83D\uDE00")
            assertEquals(
                40,
                h.viewModel
                    .machine()
                    .draft.name.length,
            )
        }

    @Test
    fun `saving from a restored photo sends the original upload's storage path`() =
        runTest {
            val handle = SavedStateHandle()
            val first = Harness(handle)
            pickAndCrop(first.viewModel)
            settle()
            val snapId = first.snapRepo.uploaded.single()

            val second = Harness(handle)
            second.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            val sent =
                second.writes.saved
                    .single()
                    .snaps
            assertEquals(listOf(PebbleSnapPayload(snapId, "user-1/$snapId", 0)), sent)
        }

    @Test
    fun `a failed save then a discard deletes the files and leaves no draft`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.machine().setName("Walk")
            h.writes.failNext = postgrestException("moment_empty")
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
            h.viewModel.onCloseRequested()
            h.viewModel.onDiscard()
            advanceUntilIdle()
            settle()
            assertEquals(1, h.snapRepo.deletedSnapIds.size)
            assertNull(handle.get<String>("capture-snap-id"))
            assertNull(handle.get<String>("capture-name"))
        }

    @Test
    fun `once saved, the screen keeps the photo it showed`() =
        runTest {
            val h = Harness()
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            settle()
            assertTrue(h.viewModel.uiState.value.snap is FormSnap.Pending)
        }

    // ---- the photo step (#1515 D3): advance on a new snap id, and the camera ----

    @Test
    fun `a new pick advances to the page after the beat`() =
        runTest {
            val h = Harness()
            pickAndCrop(h.viewModel)
            settle()
            assertEquals(CaptureStep.PHOTO, h.viewModel.machine().step)
            advanceTimeBy(399)
            runCurrent()
            assertEquals(CaptureStep.PHOTO, h.viewModel.machine().step)
            advanceTimeBy(2)
            runCurrent()
            assertEquals(CaptureStep.MOMENT, h.viewModel.machine().step)
        }

    @Test
    fun `an upload finishing during the beat is not a second advance`() =
        runTest {
            val h = Harness()
            val gate = CompletableDeferred<Unit>()
            h.snapRepo.uploadGate = gate
            pickAndCrop(h.viewModel)
            settle()
            gate.complete(Unit)
            settle()
            advanceTimeBy(500)
            runCurrent()
            assertEquals(CaptureStep.MOMENT, h.viewModel.machine().step)
        }

    @Test
    fun `a restored photo never advances`() =
        runTest {
            val handle = SavedStateHandle(mapOf("capture-snap-id" to "snap-restored", "capture-step" to "PHOTO"))
            val h = Harness(handle)
            h.viewModel.machine().goTo(CaptureStep.PHOTO)
            settle()
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(CaptureStep.PHOTO, h.viewModel.machine().step)
        }

    @Test
    fun `back on the photo step an upload state change stays put, and a new pick advances`() =
        runTest {
            val h = Harness()
            h.snapRepo.failNext = RuntimeException("offline")
            pickAndCrop(h.viewModel)
            settle()
            advanceUntilIdle()
            settle()
            // The first pick advanced (its upload then failed); Change photo comes back.
            assertEquals(CaptureStep.MOMENT, h.viewModel.machine().step)
            h.viewModel.machine().back()
            settle()
            h.viewModel.onRetryPhoto()
            advanceUntilIdle()
            settle()
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals("FAILED to UPLOADED is the same snap", CaptureStep.PHOTO, h.viewModel.machine().step)
            val first = (h.viewModel.uiState.value.snap as FormSnap.Pending).snap.id
            pickAndCrop(h.viewModel)
            advanceUntilIdle()
            settle()
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(CaptureStep.MOMENT, h.viewModel.machine().step)
            // The replaced photo's files go, because attach only overwrites.
            assertEquals(listOf(first), h.snapRepo.deletedSnapIds)
        }

    @Test
    fun `leaving the step during the beat cancels the advance`() =
        runTest {
            val h = Harness()
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.machine().advance() // Just write, within the beat
            settle()
            h.viewModel.machine().back()
            settle()
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(CaptureStep.PHOTO, h.viewModel.machine().step)
        }

    @Test
    fun `a frozen flow does not advance`() =
        runTest {
            val h = Harness()
            h.viewModel.machine().goTo(CaptureStep.PHOTO)
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.machine().beginSave()
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(CaptureStep.PHOTO, h.viewModel.machine().step)
        }

    @Test
    fun `discarding during the beat stays discarded`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            val effects = recordEffects(h.viewModel.effects)
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.onCloseRequested()
            h.viewModel.onDiscard()
            advanceTimeBy(1_000)
            runCurrent()
            settle()
            assertEquals(CaptureStep.PHOTO, h.viewModel.machine().step)
            assertNull(handle.get<String>("capture-step"))
            assertEquals(1, h.snapRepo.deletedSnapIds.size)
            assertTrue(CaptureFlowEffect.Dismiss in effects.values)
            effects.stop()
        }

    @Test
    fun `the camera hands out one shot, saved for a process death`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            assertTrue(h.viewModel.uiState.value.cameraAvailable)
            assertEquals("content://app.pbbls.android.camera/camera/shot-1.jpg", h.viewModel.onCameraRequested().toString())
            assertEquals("/cache/camera/shot-1.jpg", handle.get<String>("capture-shot"))
            // A second tap while the camera is out launches nothing.
            assertNull(h.viewModel.onCameraRequested())
            assertEquals(1, h.photos.made)
        }

    @Test
    fun `no camera app, no shot`() =
        runTest {
            val h = Harness()
            h.photos.available = false
            assertNull(h.viewModel.onCameraRequested())
            assertEquals(0, h.photos.made)
        }

    @Test
    fun `a shot taken is the date, an upload and an advance, and the file is deleted`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            h.viewModel.onCameraRequested()
            shootAndCrop(h.viewModel)
            advanceUntilIdle()
            settle()
            // The page takes over after the beat.
            advanceUntilIdle()
            val state = h.viewModel.uiState.value
            assertTrue(state.flow.hasSnap)
            assertEquals(WhenSource.PHOTO, state.flow.whenSource)
            assertEquals(1, h.snapRepo.uploaded.size)
            assertEquals(listOf("/cache/camera/shot-1.jpg"), h.photos.deleted)
            assertNull(handle.get<String>("capture-shot"))
            assertEquals(CaptureStep.MOMENT, h.viewModel.machine().step)
        }

    @Test
    fun `a shot cancelled is deleted and the step stays`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            h.viewModel.onCameraRequested()
            h.viewModel.onCameraResult(taken = false)
            advanceUntilIdle()
            settle()
            assertEquals(listOf("/cache/camera/shot-1.jpg"), h.photos.deleted)
            assertNull(handle.get<String>("capture-shot"))
            assertFalse(h.viewModel.uiState.value.flow.hasSnap)
            assertEquals(CaptureStep.PHOTO, h.viewModel.machine().step)
        }

    @Test
    fun `a shot that cannot be read is deleted and nothing is attached`() =
        runTest {
            val h = Harness()
            h.photos.processed = null
            h.viewModel.onCameraRequested()
            shootAndCrop(h.viewModel)
            advanceUntilIdle()
            settle()
            assertEquals(listOf("/cache/camera/shot-1.jpg"), h.photos.deleted)
            assertFalse(h.viewModel.uiState.value.flow.hasSnap)
            assertFalse(h.viewModel.uiState.value.snapBlockedMessageRes != null)
        }

    @Test
    fun `the camera's answer reaches a new view model after a process death`() =
        runTest {
            val handle = SavedStateHandle()
            Harness(handle).viewModel.onCameraRequested()
            // The process dies with the camera in front; the registry hands the answer to the new one.
            val second = Harness(handle)
            shootAndCrop(second.viewModel)
            advanceUntilIdle()
            settle()
            assertTrue(second.viewModel.uiState.value.flow.hasSnap)
            assertEquals(1, second.snapRepo.uploaded.size)
            assertNull(handle.get<String>("capture-shot"))
        }

    @Test
    fun `a camera result with no pending shot is ignored, and a shot never answered is dropped on resume`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            shootAndCrop(h.viewModel)
            advanceUntilIdle()
            assertFalse(h.viewModel.uiState.value.flow.hasSnap)
            assertTrue(h.photos.deleted.isEmpty())
            h.viewModel.onCameraRequested()
            h.viewModel.onResumed()
            assertEquals(listOf("/cache/camera/shot-1.jpg"), h.photos.deleted)
            assertNull(handle.get<String>("capture-shot"))
            // Not locked out: the camera can be asked for again.
            assertTrue(h.viewModel.onCameraRequested() != null)
        }

    @Test
    fun `a launch that finds no camera app drops the shot`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            h.viewModel.onCameraRequested()
            h.viewModel.onCameraLaunchFailed()
            assertEquals(listOf("/cache/camera/shot-1.jpg"), h.photos.deleted)
            assertNull(handle.get<String>("capture-shot"))
        }

    @Test
    fun `discarding while a shot is still being read deletes it and attaches nothing`() =
        runTest {
            val h = Harness()
            val gate = CompletableDeferred<Unit>()
            h.photos.processGate = gate
            h.viewModel.onCameraRequested()
            shootAndCrop(h.viewModel)
            settle()
            h.viewModel.onCloseRequested()
            h.viewModel.onDiscard()
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()
            settle()
            assertEquals(listOf("/cache/camera/shot-1.jpg"), h.photos.deleted)
            assertTrue(h.snapRepo.uploaded.isEmpty())
            assertFalse(h.viewModel.uiState.value.flow.hasSnap)
        }

    @Test
    fun `a frozen flow takes no shot and deletes one that comes back`() =
        runTest {
            val h = Harness()
            h.viewModel.onCameraRequested()
            h.viewModel.machine().beginSave()
            shootAndCrop(h.viewModel)
            advanceUntilIdle()
            assertEquals(listOf("/cache/camera/shot-1.jpg"), h.photos.deleted)
            assertNull(h.viewModel.onCameraRequested())
        }

    @Test
    fun `a pick over a photo still uploading replaces it and deletes its files`() =
        runTest {
            val h = Harness()
            val gate = CompletableDeferred<Unit>()
            h.snapRepo.uploadGate = gate
            pickAndCrop(h.viewModel)
            settle()
            val first = (h.viewModel.uiState.value.snap as FormSnap.Pending).snap.id
            h.snapRepo.uploadGate = null
            pickAndCrop(h.viewModel)
            advanceUntilIdle()
            settle()
            val now = (h.viewModel.uiState.value.snap as FormSnap.Pending).snap
            assertTrue(now.id != first)
            assertEquals(AttachedSnap.UploadState.UPLOADED, now.state)
            assertTrue(first in h.snapRepo.deletedSnapIds)
            assertFalse(h.viewModel.uiState.value.isPicking)
            assertNull(h.viewModel.uiState.value.snapBlockedMessageRes)
        }

    @Test
    fun `a new pick that cannot be read leaves the old photo as it was, uploading`() =
        runTest {
            val h = Harness()
            val gate = CompletableDeferred<Unit>()
            h.snapRepo.uploadGate = gate
            pickAndCrop(h.viewModel)
            settle()
            val first = (h.viewModel.uiState.value.snap as FormSnap.Pending).snap.id
            // The next pick is a corrupt image.
            h.media.processed = null
            pickAndCrop(h.viewModel)
            advanceUntilIdle()
            settle()
            assertEquals(first, (h.viewModel.uiState.value.snap as FormSnap.Pending).snap.id)
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
            // The old pick is still in flight, so the tile stays busy; the failed one added nothing.
            assertTrue(h.viewModel.uiState.value.isPicking)
            // Its upload was never cancelled: it lands, and Save is free.
            gate.complete(Unit)
            advanceUntilIdle()
            settle()
            assertFalse(h.viewModel.uiState.value.isPicking)
            assertEquals(AttachedSnap.UploadState.UPLOADED, (h.viewModel.uiState.value.snap as FormSnap.Pending).snap.state)
            assertNull(h.viewModel.uiState.value.snapBlockedMessageRes)
        }

    @Test
    fun `the picking state shows while a pick is read, and the shutter date is whole seconds`() =
        runTest {
            val h = Harness()
            val read = CompletableDeferred<Unit>()
            h.media.processGate = read
            pickAndCrop(h.viewModel)
            settle()
            assertTrue(h.viewModel.uiState.value.isPicking)
            read.complete(Unit)
            advanceUntilIdle()
            settle()
            assertFalse(h.viewModel.uiState.value.isPicking)
            h.viewModel.onCameraRequested()
            shootAndCrop(h.viewModel)
            advanceUntilIdle()
            assertEquals(0, h.viewModel.uiState.value.flow.draft.happenedAt.nano)
        }

    @Test
    fun `picks read out of order end on the last one tapped, deleting nothing of it`() =
        runTest {
            val h = Harness()
            val a = CompletableDeferred<Unit>()
            val b = CompletableDeferred<Unit>()
            val c = CompletableDeferred<Unit>()
            h.media.processGates.addAll(listOf(a, b, c))
            pickAndCrop(h.viewModel)
            pickAndCrop(h.viewModel)
            pickAndCrop(h.viewModel)
            settle()
            c.complete(Unit)
            advanceUntilIdle()
            settle()
            val landed = (h.viewModel.uiState.value.snap as FormSnap.Pending).snap.id
            a.complete(Unit)
            b.complete(Unit)
            advanceUntilIdle()
            settle()
            assertEquals(landed, (h.viewModel.uiState.value.snap as FormSnap.Pending).snap.id)
            assertEquals(listOf(landed), h.snapRepo.uploaded)
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
            assertFalse(h.viewModel.uiState.value.isPicking)
        }

    @Test
    fun `a discard with several reads in flight leaves nothing attached`() =
        runTest {
            val h = Harness()
            val gates = List(3) { CompletableDeferred<Unit>() }
            h.media.processGates.addAll(gates)
            repeat(3) { pickAndCrop(h.viewModel) }
            settle()
            h.viewModel.onCloseRequested()
            h.viewModel.onDiscard()
            advanceUntilIdle()
            gates.forEach { it.complete(Unit) }
            advanceUntilIdle()
            settle()
            assertTrue(h.snapRepo.uploaded.isEmpty())
            assertNull(h.viewModel.uiState.value.snap)
        }

    /** The photo's id is the same for every attempt, a restored one included; only the answer ends the draft. */
    @Test
    fun `the photo's reference stays in saved state through a save, and goes once it is kept`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            pickAndCrop(h.viewModel)
            settle()
            val id = handle.get<String>("capture-snap-id")
            assertTrue(id != null)
            val gate = CompletableDeferred<Unit>()
            h.writes.gate = gate
            h.writes.failNext = postgrestException("media_quota_exceeded")
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.save(thenComplete = false)
            runCurrent()
            assertEquals(id, handle.get<String>("capture-snap-id"))
            gate.complete(Unit)
            advanceUntilIdle()
            settle()
            assertEquals(id, handle.get<String>("capture-snap-id"))
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            settle()
            assertNull(handle.get<String>("capture-snap-id"))
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
        }

    // The crop editor (#1659)

    @Test
    fun `a pick opens the editor, nothing uploads before Done, and Cancel attaches nothing`() =
        runTest {
            val h = Harness()
            h.viewModel.onPhotoPicked(pick)
            runCurrent()
            assertTrue("the editor opened", h.viewModel.uiState.value.cropping != null)
            assertTrue(h.snapRepo.uploaded.isEmpty())
            // In the editor the photo is still coming: saving waits, and closing asks.
            assertEquals(R.string.pebble_save_error_photo_uploading, h.viewModel.uiState.value.snapBlockedMessageRes)
            h.viewModel.onCropCancelled()
            advanceUntilIdle()
            settle()
            val state = h.viewModel.uiState.value
            assertNull(state.cropping)
            assertNull(state.snapBlockedMessageRes)
            assertFalse(state.isPicking)
            assertFalse(state.flow.hasSnap)
            assertEquals(CaptureStep.PHOTO, h.viewModel.machine().step)
            assertTrue(h.snapRepo.uploaded.isEmpty())
            // The same photo can be picked again.
            h.viewModel.onPhotoPicked(pick)
            runCurrent()
            assertTrue(h.viewModel.uiState.value.cropping != null)
        }

    @Test
    fun `back in the editor is its Cancel, and the flow stays where it was`() =
        runTest {
            val h = Harness()
            h.viewModel.onPhotoPicked(pick)
            runCurrent()
            h.viewModel.onSystemBack()
            advanceUntilIdle()
            assertNull(h.viewModel.uiState.value.cropping)
            assertFalse(h.viewModel.uiState.value.isCloseConfirmPresented)
        }

    @Test
    fun `Done crops what the window shows and seeds the date from the original`() =
        runTest {
            val h = Harness()
            h.media.captureDateResult = OffsetDateTime.parse("2026-10-11T18:05:27+02:00")
            h.viewModel.onPhotoPicked(pick)
            runCurrent()
            val session = h.viewModel.uiState.value.cropping!!
            session.state.select(CropRatio.FOUR_FIVE)
            session.state.turnQuarter()
            h.viewModel.onCropDone()
            advanceUntilIdle()
            settle()
            val rendered = h.media.renderedGeometries.single()
            assertEquals(CropRatio.FIVE_FOUR, rendered.ratio)
            assertEquals(1, rendered.quarterTurns)
            assertEquals(1, h.snapRepo.uploaded.size)
            assertEquals(WhenSource.PHOTO, h.viewModel.uiState.value.flow.whenSource)
        }

    @Test
    fun `while a pick is read the save waits and closing asks`() =
        runTest {
            val h = Harness()
            h.media.loadGate = CompletableDeferred()
            h.viewModel.onPhotoPicked(pick)
            runCurrent()
            val state = h.viewModel.uiState.value
            assertTrue(state.isPicking)
            assertEquals(R.string.pebble_save_error_photo_uploading, state.snapBlockedMessageRes)
            h.viewModel.onCloseRequested()
            assertTrue(h.viewModel.uiState.value.isCloseConfirmPresented)
        }

    @Test
    fun `only the latest pick opens the editor, even when an earlier one is read last`() =
        runTest {
            val h = Harness()
            val first = CompletableDeferred<Unit>()
            val second = CompletableDeferred<Unit>()
            h.media.loadGates += first
            h.media.loadGates += second
            h.viewModel.onPhotoPicked(pick)
            runCurrent()
            h.viewModel.onPhotoPicked(pick)
            runCurrent()
            second.complete(Unit)
            runCurrent()
            val opened = h.viewModel.uiState.value.cropping
            assertTrue(opened != null)
            first.complete(Unit)
            advanceUntilIdle()
            assertTrue("a superseded read replaced the editor", h.viewModel.uiState.value.cropping === opened)
        }

    @Test
    fun `a read that lands under the close dialog waits for it - Keep going opens the editor`() =
        runTest {
            val h = Harness()
            val gate = CompletableDeferred<Unit>()
            h.media.loadGate = gate
            h.viewModel.onPhotoPicked(pick)
            runCurrent()
            h.viewModel.onCloseRequested()
            gate.complete(Unit)
            advanceUntilIdle()
            assertNull("the editor opened over the dialog", h.viewModel.uiState.value.cropping)
            h.viewModel.onKeepGoing()
            assertTrue(h.viewModel.uiState.value.cropping != null)
        }

    @Test
    fun `a read that lands after Discard opens nothing and uploads nothing`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            val gate = CompletableDeferred<Unit>()
            h.media.loadGate = gate
            h.viewModel.onPhotoPicked(pick)
            runCurrent()
            h.viewModel.onCloseRequested()
            h.viewModel.onDiscard()
            gate.complete(Unit)
            advanceUntilIdle()
            assertNull(h.viewModel.uiState.value.cropping)
            assertTrue(h.snapRepo.uploaded.isEmpty())
            assertTrue(effects.values.contains(CaptureFlowEffect.Dismiss))
            effects.stop()
        }

    @Test
    fun `a photo that cannot be read releases the gate`() =
        runTest {
            val h = Harness()
            h.media.failNextRead = IllegalStateException("not an image")
            h.viewModel.onPhotoPicked(pick)
            advanceUntilIdle()
            val state = h.viewModel.uiState.value
            assertNull(state.cropping)
            assertFalse(state.isPicking)
            assertNull(state.snapBlockedMessageRes)
        }

    @Test
    fun `a shot opens the editor, its file goes once read, and Cancel keeps the date`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            h.viewModel.onCameraRequested()
            h.viewModel.onCameraResult(taken = true)
            runCurrent()
            assertTrue(h.viewModel.uiState.value.cropping != null)
            assertEquals(listOf("/cache/camera/shot-1.jpg"), h.photos.deleted)
            h.viewModel.onCropCancelled()
            advanceUntilIdle()
            settle()
            assertFalse(h.viewModel.uiState.value.flow.hasSnap)
            assertTrue(h.snapRepo.uploaded.isEmpty())
            assertEquals(WhenSource.NOW, h.viewModel.uiState.value.flow.whenSource)
        }

    // ---- A voice (#1729) ----

    @Test
    fun `a voice alone makes a moment, which says its voice and no name`() =
        runTest {
            val h = Harness()
            assertFalse(h.viewModel.uiState.value.canSaveNow)
            recordAndKeep(h)
            assertTrue(h.viewModel.uiState.value.canSaveNow)
            val voice = h.pendingVoice
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            val saved = h.writes.saved.single()
            assertEquals(VoiceSavePayload(voice.id, voice.storagePath, 5_000), saved.voice)
            assertNull(saved.name)
            assertNull(saved.removeVoice)
            assertTrue(
                "the file is the moment's now",
                h.voices.repo.deletedPaths
                    .isEmpty(),
            )
            assertTrue("its recording is gone", h.voices.filesOnDisk.isEmpty())
        }

    @Test
    fun `keeping a take goes to the moment page and uploads it`() =
        runTest {
            val h = Harness()
            h.voices.repo.uploadResults += listOf(IOException("offline"), IOException("offline"))
            recordAndKeep(h)
            assertEquals(CaptureStep.MOMENT, h.viewModel.uiState.value.flow.step)
            assertEquals(AttachedVoice.UploadState.UPLOADING, h.pendingVoice.state)
            assertFalse(h.viewModel.uiState.value.canSaveNow)
            advanceTimeBy(2_001)
            assertEquals(AttachedVoice.UploadState.FAILED, h.pendingVoice.state)

            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertTrue(h.writes.saved.isEmpty())
            assertEquals(R.string.voice_save_error_failed, h.viewModel.uiState.value.flow.errorRes)

            h.voiceForm.retryUpload()
            advanceUntilIdle()
            assertTrue(h.viewModel.uiState.value.canSaveNow)
        }

    @Test
    fun `a save while the voice uploads waits and says so`() =
        runTest {
            val h = Harness()
            h.voices.repo.onUpload = { CompletableDeferred<Unit>().await() }
            recordAndKeep(h)
            h.viewModel.save(thenComplete = false)
            runCurrent()
            assertTrue(h.writes.saved.isEmpty())
            assertEquals(R.string.voice_save_error_uploading, h.viewModel.uiState.value.flow.errorRes)
            h.viewModel.onCloseRequested()
            assertFalse(h.viewModel.uiState.value.closeOffersSave)
        }

    @Test
    fun `an uploaded voice survives the process, plays from Storage and is sent by the save`() =
        runTest {
            val handle = SavedStateHandle()
            val before = Harness(handle)
            recordAndKeep(before)
            val voice = before.pendingVoice

            val after = Harness(handle)
            runCurrent()
            assertEquals(CaptureStep.MOMENT, after.viewModel.uiState.value.flow.step)
            assertEquals(voice.copy(localFile = null), after.pendingVoice)
            assertTrue(after.viewModel.uiState.value.canSaveNow)
            after.voiceForm.openListening()
            after.voiceForm.listeningMachine.send(VoiceMachineIntent.PLAY)
            runCurrent()
            assertEquals(listOf(voice.storagePath), after.voices.repo.signedUrlRequests)
            after.voiceForm.closeListening()

            after.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(
                voice.id,
                after.writes.saved
                    .single()
                    .voice
                    ?.id,
            )
            assertTrue("the draft is finished", handle.keys().none { it.startsWith("capture-voice") })
        }

    @Test
    fun `a voice still uploading is not kept across a kill, nor is a removed one`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            h.voices.repo.onUpload = { CompletableDeferred<Unit>().await() }
            recordAndKeep(h)
            assertNull(
                Harness(handle)
                    .viewModel.uiState.value.voice,
            )

            val other = SavedStateHandle()
            val uploaded = Harness(other)
            recordAndKeep(uploaded)
            uploaded.voiceForm.openListening()
            uploaded.voiceForm.askToRemove()
            uploaded.voiceForm.confirmQuestion()
            runCurrent()
            assertNull(other.get<String>("capture-voice-id"))
        }

    @Test
    fun `the voice's reference stays in saved state through a save, and a refused save keeps it`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            recordAndKeep(h)
            val voice = h.pendingVoice
            val gate = CompletableDeferred<Unit>()
            h.writes.gate = gate
            h.writes.failNext = postgrestException("media_quota_exceeded")
            h.viewModel.save(thenComplete = false)
            runCurrent()
            assertEquals(voice.id, handle.get<String>("capture-voice-id"))

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(voice.id, handle.get<String>("capture-voice-id"))
            assertEquals(voice, h.pendingVoice)
            assertTrue(
                h.voices.repo.deletedPaths
                    .isEmpty(),
            )
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(
                voice.id,
                h.writes.saved
                    .last()
                    .voice
                    ?.id,
            )
        }

    @Test
    fun `discarding a voice asks first, then deletes it everywhere`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle)
            recordAndKeep(h)
            val voice = h.pendingVoice
            h.viewModel.onCloseRequested()
            assertTrue(h.viewModel.uiState.value.isCloseConfirmPresented)
            h.viewModel.onDiscard()
            advanceUntilIdle()
            assertEquals(listOf(voice.storagePath), h.voices.repo.deletedPaths)
            assertTrue(h.voices.filesOnDisk.isEmpty())
            assertTrue(handle.keys().none { it.startsWith("capture-voice") })
        }

    @Test
    fun `a double tap on keep attaches one voice`() =
        runTest {
            val h = Harness()
            recordTake(h)
            h.voiceForm.keep()
            h.voiceForm.keep()
            runCurrent()
            assertEquals(1, h.voices.repo.uploads.size)
        }

    @Test
    fun `nothing about the voice changes while the moment saves`() =
        runTest {
            val h = Harness()
            recordAndKeep(h)
            val voice = h.pendingVoice
            val gate = CompletableDeferred<Unit>()
            h.writes.gate = gate
            h.viewModel.save(thenComplete = false)
            runCurrent()
            h.voiceForm.openListening()
            h.voiceForm.openRecorder()
            runCurrent()
            assertEquals(voice, h.pendingVoice)
            assertNull(h.voiceForm.state.value.sheet)
            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(
                h.voices.repo.deletedPaths
                    .isEmpty(),
            )
        }

    @Test
    fun `nothing saves while a voice sheet is open`() =
        runTest {
            val h = Harness()
            h.viewModel.machine().setName("Walk")
            recordTake(h)
            h.viewModel.save(thenComplete = false)
            runCurrent()
            assertFalse(
                h.viewModel.uiState.value.flow.isSaving,
            )
            h.voiceForm.keep()
            runCurrent()
            h.voiceForm.openListening()
            h.viewModel.save(thenComplete = false)
            runCurrent()
            assertTrue(h.writes.saved.isEmpty())

            h.voiceForm.closeListening()
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(1, h.writes.saved.size)
        }

    /** The write, and what follows it for the photo and the voice, outlive the screen. */
    @Test
    fun `a screen that goes as the save starts still saves, and leaves no recording and no lock`() =
        runTest {
            val h = Harness()
            pickAndCrop(h.viewModel)
            settle()
            recordAndKeep(h)
            val voice = h.pendingVoice
            h.viewModel.save(thenComplete = false)
            clear(h.viewModel)
            advanceUntilIdle()
            assertEquals(
                voice.id,
                h.writes.saved
                    .single()
                    .voice
                    ?.id,
            )
            assertTrue(h.voices.filesOnDisk.isEmpty())
            assertTrue(
                h.voices.repo.deletedPaths
                    .isEmpty(),
            )
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
        }

    @Test
    fun `a save refused once the screen is gone deletes the voice, one without an answer does not`() =
        runTest {
            for ((failure, deletes) in listOf(postgrestException("media_quota_exceeded") to true, IOException("offline") to false)) {
                val h = Harness()
                recordAndKeep(h)
                val voice = h.pendingVoice
                h.writes.failNext = failure
                h.viewModel.save(thenComplete = false)
                clear(h.viewModel)
                advanceUntilIdle()
                assertEquals("$failure", if (deletes) listOf(voice.storagePath) else emptyList<String>(), h.voices.repo.deletedPaths)
                assertTrue(h.voices.filesOnDisk.isEmpty())
            }
        }

    @Test
    fun `a screen that goes during a take deletes it, and one that goes with a voice keeps it for the draft`() =
        runTest {
            val h = Harness()
            recordTake(h)
            clear(h.viewModel)
            runCurrent()
            assertTrue(h.voices.filesOnDisk.isEmpty())

            val kept = Harness()
            recordAndKeep(kept)
            clear(kept.viewModel)
            runCurrent()
            assertTrue(
                kept.voices.repo.deletedPaths
                    .isEmpty(),
            )
        }

    @Test
    fun `a quick moment and a phone without a microphone offer no voice`() =
        runTest {
            val full = Harness()
            full.viewModel.start(chainsComplete = false)
            assertTrue(full.viewModel.uiState.value.offersVoice)
            val quick = Harness()
            quick.viewModel.start(chainsComplete = false, startsAtMomentPage = true)
            assertFalse(quick.viewModel.uiState.value.offersVoice)
            val deaf = Harness()
            deaf.voices.microphone.exists = false
            deaf.viewModel.start(chainsComplete = false)
            assertFalse(deaf.viewModel.uiState.value.offersVoice)
        }

    @Test
    fun `an unkept take asks before it goes, and leaves the moment as it was`() =
        runTest {
            val h = Harness()
            recordTake(h)
            h.voiceForm.cancelRecorder()
            assertEquals(VoiceQuestion.DISCARD_TAKE, h.voiceForm.state.value.question)
            h.voiceForm.confirmQuestion()
            runCurrent()
            assertNull(h.viewModel.uiState.value.voice)
            assertEquals(CaptureStep.PHOTO, h.viewModel.uiState.value.flow.step)
            assertFalse(h.viewModel.uiState.value.flow.hasInput)
        }

    // ---- An answer that never came (F5) ----

    private val server = FakeMomentServer()

    /** A photo, a voice and a name, saved; the server has the moment and its answer is lost. */
    private fun TestScope.loseTheAnswer(h: Harness) {
        pickAndCrop(h.viewModel)
        settle()
        recordAndKeep(h)
        h.viewModel.machine().setName("Swim")
        server.faults += Fault.LostAnswer
        h.viewModel.save(thenComplete = false)
        advanceUntilIdle()
        settle()
        assertEquals(1, server.moments.size)
        assertEquals(R.string.moment_error_unchecked, h.viewModel.uiState.value.flow.errorRes)
    }

    @Test
    fun `saving again after a lost answer makes one moment, with the words of now`() =
        runTest {
            val h = Harness(server = server)
            loseTheAnswer(h)
            h.viewModel.machine().setName("Swim at dawn")
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals("Swim at dawn", server.moments.single().name)
            assertTrue(h.viewModel.uiState.value.flow.isSaved)
        }

    @Test
    fun discardAfterALostAnswerKeepsTheFiles() =
        runTest {
            val h = Harness(server = server)
            loseTheAnswer(h)
            h.viewModel.onCloseRequested()
            h.viewModel.onDiscard()
            advanceUntilIdle()
            settle()
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
            assertTrue(
                h.voices.repo.deletedPaths
                    .isEmpty(),
            )
        }

    @Test
    fun `a photo or a voice removed after a lost answer keeps its files`() =
        runTest {
            val h = Harness(server = server)
            loseTheAnswer(h)
            h.viewModel.onRemovePhoto()
            h.voiceForm.openListening()
            h.voiceForm.askToRemove()
            h.voiceForm.confirmQuestion()
            advanceUntilIdle()
            settle()
            assertNull(h.viewModel.uiState.value.snap)
            assertTrue(h.snapRepo.deletedSnapIds.isEmpty())
            assertTrue(
                h.voices.repo.deletedPaths
                    .isEmpty(),
            )
        }

    @Test
    fun theUnansweredSaveSurvivesProcessDeath() =
        runTest {
            // A name alone, which no id leads to: only what is kept in saved state can find it.
            val handle = SavedStateHandle()
            val h = Harness(handle, server)
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Swim")
            server.faults += Fault.LostAnswer
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertTrue(handle.contains("capture-unanswered"))

            // What the system keeps is the state's own bundle, not the live object.
            val again = Harness(bundleOf(handle), server)
            again.viewModel.machine().setName("Swim at dawn")
            again.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals("Swim at dawn", server.moments.single().name)
        }

    @Test
    fun `the unanswered save of a moment without media stays in saved state while the retry runs`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle, server)
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Swim")
            server.faults += Fault.LostAnswer
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()

            val gate = CompletableDeferred<Unit>()
            server.gate = gate
            h.viewModel.save(thenComplete = false)
            runCurrent()
            assertTrue(handle.contains("capture-unanswered"))
            gate.complete(Unit)
            advanceUntilIdle()
            assertFalse(handle.contains("capture-unanswered"))
        }

    @Test
    fun `the unanswered save stays in saved state while a retry runs, and leaves with the draft`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle, server)
            loseTheAnswer(h)
            val gate = CompletableDeferred<Unit>()
            server.gate = gate
            server.faults += Fault.NeverArrived
            h.viewModel.save(thenComplete = false)
            runCurrent()
            assertTrue(handle.contains("capture-unanswered"))
            assertTrue(handle.get<String>("capture-snap-id") != null)
            gate.complete(Unit)
            advanceUntilIdle()
            settle()
            assertTrue(handle.contains("capture-unanswered"))

            h.viewModel.onDiscard()
            advanceUntilIdle()
            assertFalse(handle.contains("capture-unanswered"))
        }

    /** What the system holds once the app has stopped: a copy, which no later answer changes. */
    private fun bundleOf(handle: SavedStateHandle) = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })

    /** Keep is pressed and the app stops before the answer; the save lands, and the process is killed. */
    private fun TestScope.killedMidSave(
        handle: SavedStateHandle,
        h: Harness,
        fault: Fault? = null,
    ): Harness {
        val gate = CompletableDeferred<Unit>()
        server.gate = gate
        server.faults += fault
        h.viewModel.save(thenComplete = false)
        runCurrent()
        val stopped = bundleOf(handle)
        gate.complete(Unit)
        server.gate = null
        advanceUntilIdle()
        settle()
        return Harness(stopped, server).also { settle() }
    }

    @Test
    fun `a draft restored from the middle of its first save finds its moment, with a photo or a voice`() =
        runTest {
            for (withPhoto in listOf(true, false)) {
                server.moments.clear()
                val handle = SavedStateHandle()
                val h = Harness(handle, server)
                if (withPhoto) pickAndCrop(h.viewModel) else recordAndKeep(h)
                settle()
                h.viewModel.machine().setName("Swim")
                val again = killedMidSave(handle, h)
                val sent = server.moments.single()

                again.viewModel.machine().setName("Swim at dawn")
                again.viewModel.save(thenComplete = false)
                advanceUntilIdle()
                val kept = server.moments.single()
                assertEquals("Swim at dawn", kept.name)
                assertEquals(sent.snaps, kept.snaps)
                assertEquals(sent.voice, kept.voice)
                assertTrue(kept.snaps.isNotEmpty() || kept.voice != null)
            }
        }

    /** Killed before the answer, answered in the background and then killed, or never landed: one moment each time. */
    @Test
    fun `a name alone restored from the middle of its save ends on one moment`() =
        runTest {
            for (fault in listOf(Fault.LostAnswer, null, Fault.NeverArrived)) {
                server.moments.clear()
                val handle = SavedStateHandle()
                val h = Harness(handle, server)
                h.viewModel.machine().goTo(CaptureStep.MOMENT)
                h.viewModel.machine().setName("Swim")
                val again = killedMidSave(handle, h, fault)
                again.viewModel.machine().goTo(CaptureStep.MOMENT)
                again.viewModel.save(thenComplete = false)
                advanceUntilIdle()
                assertEquals("$fault", "Swim", server.moments.single().name)
            }
        }

    @Test
    fun `a photo replaced after the restore still ends on the one moment`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle, server)
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.machine().setName("Swim")
            val again = killedMidSave(handle, h)
            val first =
                server.moments
                    .single()
                    .snaps
                    .single()
                    .id

            pickAndCrop(again.viewModel)
            settle()
            again.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            val now =
                server.moments
                    .single()
                    .snaps
                    .single()
                    .id
            assertTrue(now != first)
            assertEquals(now, again.snapRepo.uploaded.single())
            assertTrue("the moment used it when it was replaced", again.snapRepo.deletedSnapIds.isEmpty())
        }

    @Test
    fun `a first save that never arrived keeps its photo across the restore`() =
        runTest {
            val handle = SavedStateHandle()
            val h = Harness(handle, server)
            pickAndCrop(h.viewModel)
            settle()
            h.viewModel.machine().setName("Swim")
            val again = killedMidSave(handle, h, Fault.NeverArrived)
            assertTrue(server.moments.isEmpty())
            again.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(
                h.snapRepo.uploaded,
                server.moments
                    .single()
                    .snaps
                    .map { it.id },
            )
        }

    @Test
    fun `a retry killed mid-way ends on the one moment, photo and voice changed or not`() =
        runTest {
            for (changed in listOf(false, true)) {
                server.moments.clear()
                val handle = SavedStateHandle()
                val h = Harness(handle, server)
                loseTheAnswer(h)
                if (changed) {
                    h.viewModel.onRemovePhoto()
                    h.voiceForm.openListening()
                    h.voiceForm.askToRemove()
                    h.voiceForm.confirmQuestion()
                    settle()
                }
                h.viewModel.machine().setName("Swim at noon")
                val again = killedMidSave(handle, h)

                again.viewModel.machine().setName("Swim at dawn")
                again.viewModel.save(thenComplete = false)
                advanceUntilIdle()
                val kept = server.moments.single()
                assertEquals("Swim at dawn", kept.name)
                assertEquals("$changed", changed, kept.snaps.isEmpty())
                assertEquals("$changed", changed, kept.voice == null)
            }
        }

    /** The second tap never leaves the form: [app.pbbls.android.core.data.KeepOnce] would share its answer, and it would land twice here. */
    @Test
    fun twoTapsSendOneSave() =
        runTest {
            val h = Harness(server = server)
            val effects = recordEffects(h.viewModel.effects)
            val gate = CompletableDeferred<Unit>()
            server.gate = gate
            h.viewModel.machine().goTo(CaptureStep.MOMENT)
            h.viewModel.machine().setName("Swim")
            h.viewModel.save(thenComplete = false)
            runCurrent()
            h.viewModel.save(thenComplete = false)
            runCurrent()
            gate.complete(Unit)
            advanceUntilIdle()
            h.viewModel.save(thenComplete = false)
            advanceUntilIdle()
            assertEquals(1, server.saves.size)
            assertEquals(1, effects.values.count { it == CaptureFlowEffect.Saved })
            assertEquals(1, h.achievements.fireCheckCount)
            effects.stop()
        }

    /** Whether the photo is used is read over the network, which may be why someone gives up: it must not hold the screen. */
    @Test
    fun `a discard closes the screen without waiting for the look-up`() =
        runTest {
            val h = Harness()
            val effects = recordEffects(h.viewModel.effects)
            pickAndCrop(h.viewModel)
            settle()
            val answer = CompletableDeferred<String?>()
            h.snapRepo.momentOf = { answer.await() }
            h.viewModel.onDiscard()
            runCurrent()
            assertTrue(CaptureFlowEffect.Dismiss in effects.values)
            // The screen goes, and the files still follow.
            clear(h.viewModel)
            answer.complete(null)
            advanceUntilIdle()
            assertEquals(1, h.snapRepo.deletedSnapIds.size)
            effects.stop()
        }
}
