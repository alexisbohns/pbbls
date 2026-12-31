package app.pbbls.android.features.path

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModelStore
import app.pbbls.android.R
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaEarnedContent
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentPebble
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.MomentSnap
import app.pbbls.android.core.model.PebbleDraft
import app.pbbls.android.core.model.PebbleSnapPayload
import app.pbbls.android.core.model.Valence
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.model.VoiceSavePayload
import app.pbbls.android.core.model.crop.CropRatio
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
import app.pbbls.android.testing.postgrestException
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

/** Edit moment (R5, R6): one `save_moment`, the photo removal riding it, and nothing else. Robolectric: a pick takes a `Uri`. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class EditMomentViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class Harness(
        val read: FakeMomentReadService = FakeMomentReadService(),
        val writes: FakeMomentWriteService = FakeMomentWriteService(),
        val supabase: FakeSupabaseService = FakeSupabaseService(session = testSession("user-1")),
        val snapRepo: FakeSnapWriteRepository = FakeSnapWriteRepository(),
        val media: FakeComposerMedia = FakeComposerMedia(),
        val profiles: FakeProfileService = FakeProfileService(),
        val haptics: HapticsPreference = HapticsPreference(inMemorySettings()),
        scope: CoroutineScope = CoroutineScope(Job()),
    ) {
        val voices = FakeVoiceForms()
        val karma = KarmaNotificationService(scope)
        val viewModel =
            EditMomentViewModel(
                moments = read,
                writes = writes,
                supabase = supabase,
                snapFiles = snapRepo,
                media = media,
                profiles = profiles,
                haptics = haptics,
                karma = karma,
                voices = voices.controllers,
                audiences = AudienceKnowledge(),
                connectionsService = FakeConnectionsService(listOf(connection("lea", "Léa"), connection("tom", "Tom"))),
            )
        val voiceForm get() = viewModel.voiceForm
        val content get() = viewModel.uiState.value as EditMomentUiState.Content
    }

    private val savedVoice = VoiceNote("old", "user-1/old/voice.m4a", 12_000)

    /** Loads a moment whose only content is [savedVoice]. */
    private fun TestScope.loadVoice(h: Harness) {
        h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(name = null, pebble = null, voice = savedVoice))
        h.viewModel.start("moment-1")
        runCurrent()
        assertEquals(FormVoice.Existing(savedVoice), h.content.voice)
    }

    private fun TestScope.recordAndKeep(h: Harness): AttachedVoice {
        h.voiceForm.openRecorder()
        h.voiceForm.recorderMachine.send(VoiceMachineIntent.RECORD)
        advanceTimeBy(5_000)
        h.voiceForm.recorderMachine.send(VoiceMachineIntent.STOP)
        runCurrent()
        h.voiceForm.keep()
        runCurrent()
        return (h.content.voice as FormVoice.Pending).voice
    }

    private fun remove(h: Harness) {
        h.voiceForm.openListening()
        h.voiceForm.askToRemove()
        h.voiceForm.confirmQuestion()
    }

    /** What the system calls when the screen is gone for good. */
    private fun clear(viewModel: EditMomentViewModel) {
        val store = ViewModelStore()
        store.put("edit", viewModel)
        store.clear()
    }

    /** Words added to a completed pebble whose total goes from [before] to [after]. */
    private fun TestScope.tellLater(
        before: Int?,
        after: Int?,
        pebble: MomentPebble? = UiFixtures.momentPebble(),
    ): Harness {
        val h = Harness(scope = backgroundScope)
        h.writes.karmaTotalBefore = before
        h.writes.karmaTotalAfter = after
        h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(pebble = pebble))
        h.viewModel.start("moment-1")
        runCurrent()
        h.viewModel.onDraftChange(h.content.draft.copy(description = "Told at last"))
        h.viewModel.save()
        runCurrent()
        assertEquals(1, h.writes.saved.size)
        return h
    }

    @Test
    fun `a pebble told later says what it earned`() =
        runTest {
            val h = tellLater(before = 4, after = 5)
            assertEquals(listOf("pebble-1", "pebble-1"), h.writes.karmaTotalReads)
            assertEquals(KarmaEarnedContent(1, KarmaReason.PEBBLE_ENRICHED), h.karma.activeCapsule)
        }

    @Test
    fun `an edit that earns nothing, or whose karma read failed, says nothing`() =
        runTest {
            assertNull(tellLater(before = 5, after = 5).karma.activeCapsule)
            assertNull(tellLater(before = null, after = 5).karma.activeCapsule)
            assertNull(tellLater(before = 4, after = null).karma.activeCapsule)
        }

    @Test
    fun `a high-distress pebble stays quiet, and a bare moment reads no karma`() =
        runTest {
            val quiet = tellLater(before = 4, after = 5, pebble = UiFixtures.momentPebble(valence = Valence.LOWLIGHT_LARGE))
            assertNull(quiet.karma.activeCapsule)
            assertTrue(quiet.writes.karmaTotalReads.isEmpty())
            assertTrue(tellLater(before = 4, after = 5, pebble = null).writes.karmaTotalReads.isEmpty())
        }

    @Test
    fun `saving writes the moment only, with every moment key`() =
        runTest {
            val h = Harness()
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(description = "Old"))
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val state = h.viewModel.uiState.value as EditMomentUiState.Content
            h.viewModel.onDraftChange(state.draft.copy(description = ""))
            h.viewModel.save()
            advanceUntilIdle()
            assertEquals(
                MomentSavePayload(
                    id = "moment-1",
                    name = "Morning walk",
                    description = "",
                    happenedAt = OffsetDateTime.parse("2026-10-12T06:40:00Z"),
                    snaps = emptyList(),
                ),
                h.writes.saved.single(),
            )
            assertTrue(h.writes.completed.isEmpty())
            assertTrue(h.writes.karmaReads.isEmpty())
        }

    @Test
    fun `a saved photo is echoed back`() =
        runTest {
            val h = Harness()
            h.read.moments =
                mapOf("moment-1" to UiFixtures.momentDetail(snaps = listOf(MomentSnap("snap-1", "user-1/snap-1", 0))))
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            h.viewModel.save()
            advanceUntilIdle()

            assertEquals(
                listOf(PebbleSnapPayload("snap-1", "user-1/snap-1", 0)),
                h.writes.saved
                    .single()
                    .snaps,
            )
            assertTrue(h.snapRepo.deletedPrefixes.isEmpty())
        }

    @Test
    fun `a successful save reports it`() =
        runTest {
            val h = Harness()
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            h.viewModel.save()
            advanceUntilIdle()

            assertTrue(effects.values.contains(EditMomentEffect.Saved))
            effects.stop()
        }

    @Test
    fun `a blank name without a photo cannot be saved`() =
        runTest {
            val h = Harness()
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(pebble = null))
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val state = h.viewModel.uiState.value as EditMomentUiState.Content
            h.viewModel.onDraftChange(state.draft.copy(name = "  "))
            assertFalse((h.viewModel.uiState.value as EditMomentUiState.Content).canSave)
            h.viewModel.save()
            advanceUntilIdle()
            assertTrue(h.writes.saved.isEmpty())
        }

    @Test
    fun `the name is clamped to forty characters`() =
        runTest {
            val h = Harness()
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val state = h.viewModel.uiState.value as EditMomentUiState.Content
            h.viewModel.onDraftChange(state.draft.copy(name = "x".repeat(60)))

            assertEquals(40, (h.viewModel.uiState.value as EditMomentUiState.Content).draft.name.length)
        }

    /** A legacy name past the clamp survives an edit that leaves the name alone. */
    @Test
    fun `a long saved name is kept when only another field changes`() =
        runTest {
            val h = Harness()
            val legacy = "y".repeat(60)
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(name = legacy))
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val state = h.viewModel.uiState.value as EditMomentUiState.Content
            h.viewModel.onDraftChange(state.draft.copy(description = "Added later"))
            h.viewModel.save()
            advanceUntilIdle()

            assertEquals(
                legacy,
                h.writes.saved
                    .single()
                    .name,
            )
        }

    @Test
    fun `removing the saved photo sends an empty snap set and deletes the files only after the save`() =
        runTest {
            val h = Harness()
            h.read.moments =
                mapOf("moment-1" to UiFixtures.momentDetail(snaps = listOf(MomentSnap("snap-1", "user-1/snap-1", 0))))
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            h.viewModel.onRemoveExistingSnap()
            assertTrue(h.snapRepo.deletedPrefixes.isEmpty())
            h.viewModel.save()
            advanceUntilIdle()
            assertEquals(
                emptyList<PebbleSnapPayload>(),
                h.writes.saved
                    .single()
                    .snaps,
            )
            assertEquals(listOf("user-1/snap-1"), h.snapRepo.deletedPrefixes)
        }

    /** The form holds still while it saves: the in-flight payload and the files it points to stay as sent. */
    @Test
    fun `removing the saved photo during a save changes neither the payload nor its files`() =
        runTest {
            val h = Harness()
            h.read.moments =
                mapOf("moment-1" to UiFixtures.momentDetail(snaps = listOf(MomentSnap("snap-1", "user-1/snap-1", 0))))
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val gate = CompletableDeferred<Unit>()
            h.writes.gate = gate
            h.viewModel.save()
            runCurrent()

            h.viewModel.onRemoveExistingSnap()
            gate.complete(Unit)
            advanceUntilIdle()
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()

            assertEquals(
                listOf(PebbleSnapPayload("snap-1", "user-1/snap-1", 0)),
                h.writes.saved
                    .single()
                    .snaps,
            )
            assertTrue(h.snapRepo.deletedPrefixes.isEmpty())
        }

    @Test
    fun `a voice-only moment has content and can be saved without a voice key`() =
        runTest {
            val h = Harness()
            val voice = VoiceNote("voice-1", "user-1/voice-1/voice.m4a", 12_000)
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(name = null, pebble = null, voice = voice))
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val state = h.viewModel.uiState.value as EditMomentUiState.Content
            assertEquals(FormVoice.Existing(voice), state.voice)
            assertTrue(state.hasContent)
            assertTrue(state.canSave)

            h.viewModel.save()
            advanceUntilIdle()
            val sent = h.writes.saved.single()
            assertNull(sent.voice)
            assertNull(sent.removeVoice)
        }

    @Test
    fun `a moment with nothing at all still cannot be saved`() =
        runTest {
            val h = Harness()
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(name = null, pebble = null))
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val state = h.viewModel.uiState.value as EditMomentUiState.Content
            assertFalse(state.hasContent)
            assertFalse(state.canSave)
        }

    @Test
    fun `edits made during a save are ignored`() =
        runTest {
            val h = Harness()
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            h.writes.gate = CompletableDeferred()
            h.viewModel.save()
            runCurrent()

            val state = h.viewModel.uiState.value as EditMomentUiState.Content
            h.viewModel.onDraftChange(state.draft.copy(name = "Changed mid-save"))

            assertEquals("Morning walk", (h.viewModel.uiState.value as EditMomentUiState.Content).draft.name)
        }

    @Test
    fun `a moment_empty refusal shows its copy and keeps the files`() =
        runTest {
            val h = Harness()
            h.read.moments =
                mapOf("moment-1" to UiFixtures.momentDetail(name = "x", snaps = listOf(MomentSnap("snap-1", "user-1/snap-1", 0))))
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            h.viewModel.onRemoveExistingSnap()
            h.writes.failNext = postgrestException("moment_empty")
            h.viewModel.save()
            advanceUntilIdle()
            val state = h.viewModel.uiState.value as EditMomentUiState.Content
            assertEquals(R.string.moment_error_empty, state.saveErrorRes)
            assertFalse(state.isSaving)
            assertTrue(h.snapRepo.deletedPrefixes.isEmpty())
        }

    /** A rotation re-runs the screen's `LaunchedEffect`; it must not discard edits. */
    @Test
    fun `reopening the same moment does not reload over edits in progress`() =
        runTest {
            val h = Harness()
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val edited = (h.viewModel.uiState.value as EditMomentUiState.Content).draft.copy(name = "Edited")
            h.viewModel.onDraftChange(edited)

            h.viewModel.start("moment-1")
            advanceUntilIdle()

            assertEquals(listOf("moment-1"), h.read.loadedMomentIds)
            assertEquals("Edited", (h.viewModel.uiState.value as EditMomentUiState.Content).draft.name)
        }

    @Test
    fun `a failed load is the error state and retry recovers`() =
        runTest {
            val h = Harness()
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            h.read.failNext = IOException("offline")
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            assertEquals(EditMomentUiState.Error, h.viewModel.uiState.value)

            h.viewModel.retry()
            advanceUntilIdle()
            assertTrue(h.viewModel.uiState.value is EditMomentUiState.Content)
        }

    @Test
    fun `dismissing reports it and writes nothing`() =
        runTest {
            val h = Harness()
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            val effects = recordEffects(h.viewModel.effects)
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            h.viewModel.dismiss()
            advanceUntilIdle()

            assertTrue(effects.values.contains(EditMomentEffect.Dismissed))
            assertTrue(h.writes.saved.isEmpty())
            effects.stop()
        }

    @Test
    fun `the form's pickers read Pebbles' haptics switch at each ask`() {
        val h = Harness()
        assertTrue(h.viewModel.hapticsOn)
        // Switched off in Settings while the edit is open: the next buzz asks and hears off.
        h.haptics.setOn(false)
        assertFalse(h.viewModel.hapticsOn)
    }

    @Test
    fun `a pick still being read blocks the save and never deletes the attached photo`() =
        runTest {
            val h = Harness()
            h.media.processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2))
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            val uri = Uri.parse("content://media/picked/1")
            h.viewModel.onPhotoPicked(uri)
            advanceUntilIdle()
            h.viewModel.onCropDone()
            advanceUntilIdle()
            val a = h.snapRepo.uploaded.single()
            // Change photo: pick B, whose read is held, then Save.
            val gate = CompletableDeferred<Unit>()
            h.media.loadGate = gate
            h.viewModel.onPhotoPicked(uri)
            runCurrent()
            h.viewModel.save()
            runCurrent()
            assertEquals(R.string.pebble_save_error_photo_uploading, (h.viewModel.uiState.value as EditMomentUiState.Content).saveErrorRes)
            assertTrue(h.writes.saved.isEmpty())
            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue("A's files were deleted while B was only being read", h.snapRepo.deletedSnapIds.isEmpty())
            assertEquals(listOf(a), h.snapRepo.uploaded)
        }

    @Test
    fun `a pick opens the crop editor, and Cancel attaches nothing`() =
        runTest {
            val h = Harness()
            h.media.processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2))
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            h.viewModel.onPhotoPicked(Uri.parse("content://media/picked/1"))
            advanceUntilIdle()
            val content = h.viewModel.uiState.value as EditMomentUiState.Content
            assertTrue("the editor opened", content.cropping != null)
            assertTrue("nothing uploads before Done", h.snapRepo.uploaded.isEmpty())
            h.viewModel.onCropCancelled()
            advanceUntilIdle()
            assertNull((h.viewModel.uiState.value as EditMomentUiState.Content).cropping)
            assertTrue(h.snapRepo.uploaded.isEmpty())
            // Nothing is coming any more: the save goes out.
            h.viewModel.onDraftChange(content.draft.copy(name = "Renamed"))
            h.viewModel.save()
            advanceUntilIdle()
            assertEquals(1, h.writes.saved.size)
        }

    @Test
    fun `back closes the editor first, and a read landing after a dismissal opens nothing`() =
        runTest {
            val h = Harness()
            h.media.processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2))
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            h.viewModel.onPhotoPicked(Uri.parse("content://media/picked/1"))
            advanceUntilIdle()
            h.viewModel.onSystemBack()
            assertNull((h.viewModel.uiState.value as EditMomentUiState.Content).cropping)
            val gate = CompletableDeferred<Unit>()
            h.media.loadGate = gate
            h.viewModel.onPhotoPicked(Uri.parse("content://media/picked/2"))
            runCurrent()
            h.viewModel.dismiss()
            gate.complete(Unit)
            advanceUntilIdle()
            assertNull((h.viewModel.uiState.value as EditMomentUiState.Content).cropping)
            assertTrue(h.snapRepo.uploaded.isEmpty())
        }

    @Test
    fun `Done uploads what the window shows`() =
        runTest {
            val h = Harness()
            h.media.processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2))
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail())
            h.viewModel.start("moment-1")
            advanceUntilIdle()
            h.viewModel.onPhotoPicked(Uri.parse("content://media/picked/1"))
            advanceUntilIdle()
            val session = (h.viewModel.uiState.value as EditMomentUiState.Content).cropping!!
            session.state.select(CropRatio.SQUARE)
            session.state.setAngle(12.0)
            h.viewModel.onCropDone()
            advanceUntilIdle()
            val rendered = h.media.renderedGeometries.single()
            assertEquals(CropRatio.SQUARE, rendered.ratio)
            assertEquals(12.0, rendered.angle, 0.0)
            assertEquals(1, h.snapRepo.uploaded.size)
        }

    // ---- The voice (#1729) ----

    @Test
    fun `a replaced voice is sent by the save, and the old file goes only after it`() =
        runTest {
            val h = Harness()
            loadVoice(h)
            val voice = recordAndKeep(h)
            assertTrue(
                "replacing deletes nothing yet",
                h.voices.repo.deletedPaths
                    .isEmpty(),
            )
            val gate = CompletableDeferred<Unit>()
            h.writes.gate = gate
            h.viewModel.save()
            runCurrent()
            assertTrue(
                h.voices.repo.deletedPaths
                    .isEmpty(),
            )

            gate.complete(Unit)
            advanceUntilIdle()
            val sent = h.writes.saved.single()
            assertEquals(VoiceSavePayload(voice.id, voice.storagePath, voice.durationMs), sent.voice)
            assertNull(sent.removeVoice)
            assertEquals(listOf(savedVoice.storagePath), h.voices.repo.deletedPaths)
            assertTrue(h.voices.filesOnDisk.isEmpty())
        }

    @Test
    fun `a replaced voice whose save fails deletes nothing, and leaving then drops only the new one`() =
        runTest {
            val h = Harness()
            loadVoice(h)
            val voice = recordAndKeep(h)
            h.writes.failNext = IOException("offline")
            h.viewModel.save()
            advanceUntilIdle()
            assertTrue(
                h.voices.repo.deletedPaths
                    .isEmpty(),
            )
            assertEquals(FormVoice.Pending(voice), h.content.voice)

            h.viewModel.dismiss()
            advanceUntilIdle()
            assertEquals(listOf(voice.storagePath), h.voices.repo.deletedPaths)
        }

    @Test
    fun `a removed voice is removed by the save, and its file goes after it`() =
        runTest {
            val h = Harness()
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(voice = savedVoice))
            h.viewModel.start("moment-1")
            runCurrent()
            remove(h)
            runCurrent()
            assertNull(h.content.voice)
            assertTrue(
                h.voices.repo.deletedPaths
                    .isEmpty(),
            )

            h.viewModel.save()
            advanceUntilIdle()
            val sent = h.writes.saved.single()
            assertEquals(true, sent.removeVoice)
            assertNull(sent.voice)
            assertEquals(listOf(savedVoice.storagePath), h.voices.repo.deletedPaths)
        }

    @Test
    fun `removing the only content of a moment holds the save back`() =
        runTest {
            val h = Harness()
            loadVoice(h)
            assertTrue(h.content.canSave)
            remove(h)
            runCurrent()
            assertFalse(h.content.canSave)
        }

    @Test
    fun `a voice that failed to upload blocks the save until a retry`() =
        runTest {
            val h = Harness()
            loadVoice(h)
            h.voices.repo.uploadResults += listOf(IOException("offline"), IOException("offline"))
            recordAndKeep(h)
            h.viewModel.save()
            assertEquals(R.string.voice_save_error_uploading, h.content.saveErrorRes)
            advanceUntilIdle()
            h.viewModel.save()
            assertEquals(R.string.voice_save_error_failed, h.content.saveErrorRes)
            assertTrue(h.writes.saved.isEmpty())

            h.voiceForm.retryUpload()
            advanceUntilIdle()
            h.viewModel.save()
            advanceUntilIdle()
            assertEquals(1, h.writes.saved.size)
        }

    @Test
    fun `a screen that goes mid-save finishes the save and its cleanup`() =
        runTest {
            val h = Harness()
            loadVoice(h)
            val voice = recordAndKeep(h)
            h.viewModel.save()
            clear(h.viewModel)
            advanceUntilIdle()
            assertEquals(
                voice.id,
                h.writes.saved
                    .single()
                    .voice
                    ?.id,
            )
            assertEquals(listOf(savedVoice.storagePath), h.voices.repo.deletedPaths)
            assertTrue(h.voices.filesOnDisk.isEmpty())
        }

    @Test
    fun `a screen that goes without a save drops the take and keeps the saved voice`() =
        runTest {
            val h = Harness()
            loadVoice(h)
            val voice = recordAndKeep(h)
            clear(h.viewModel)
            runCurrent()
            assertEquals(listOf(voice.storagePath), h.voices.repo.deletedPaths)
            assertTrue(h.voices.filesOnDisk.isEmpty())
        }

    @Test
    fun `nothing saves while a voice sheet is open`() =
        runTest {
            val h = Harness()
            loadVoice(h)
            h.voiceForm.openListening()
            h.viewModel.save()
            advanceUntilIdle()
            assertTrue(h.writes.saved.isEmpty())
            assertFalse(h.content.isSaving)

            h.voiceForm.closeListening()
            h.viewModel.save()
            advanceUntilIdle()
            assertEquals(1, h.writes.saved.size)
        }

    @Test
    fun `nothing is recorded before the moment has loaded`() =
        runTest {
            val h = Harness()
            h.voiceForm.openRecorder()
            assertNull(h.voiceForm.state.value.sheet)
        }

    // ---- An edit with no answer, and leaving ----

    private fun TestScope.open(
        h: Harness,
        detail: MomentDetail = UiFixtures.momentDetail(name = "Canal"),
    ) {
        h.read.moments = mapOf("moment-1" to detail)
        h.viewModel.start("moment-1")
        runCurrent()
    }

    @Test
    fun `an edit that got no answer is said as one, and a refusal in its own words`() =
        runTest {
            val h = Harness()
            open(h)
            h.viewModel.onDraftChange(h.content.draft.copy(name = "Basin"))
            h.writes.failNext = IOException("the answer was lost")
            h.viewModel.save()
            advanceUntilIdle()
            assertEquals(R.string.moment_error_unchecked, h.content.saveErrorRes)
            assertTrue(h.content.isUnsure)

            h.writes.failNext = postgrestException("moment_empty")
            h.viewModel.save()
            advanceUntilIdle()
            assertEquals(R.string.moment_error_empty, h.content.saveErrorRes)
            assertTrue("the first may have landed all the same", h.content.isUnsure)
        }

    @Test
    fun `a refused edit is not in doubt`() =
        runTest {
            val h = Harness()
            open(h)
            h.viewModel.onDraftChange(h.content.draft.copy(name = "Basin"))
            h.writes.failNext = postgrestException("boom")
            h.viewModel.save()
            advanceUntilIdle()
            assertEquals(R.string.moment_save_error_generic, h.content.saveErrorRes)
            assertFalse(h.content.isUnsure)
        }

    /** Whether leaving by [way] asks; when it does, the form is still there. */
    private fun TestScope.asks(
        h: Harness,
        way: () -> Unit,
    ): Boolean {
        val effects = recordEffects(h.viewModel.effects)
        way()
        runCurrent()
        effects.stop()
        val asks = h.content.asksToLeave
        assertEquals(if (asks) emptyList() else listOf<EditMomentEffect>(EditMomentEffect.Dismissed), effects.values)
        return asks
    }

    @Test
    fun `nothing changed asks nothing, spaces at the ends and an opened date picker included`() =
        runTest {
            val changes =
                listOf<(PebbleDraft) -> PebbleDraft>(
                    { it },
                    { it.copy(name = " Canal ", description = " ") },
                    // What its picker gives back for the same minute.
                    { it.copy(happenedAt = it.happenedAt.truncatedTo(ChronoUnit.MINUTES)) },
                )
            for (change in changes) {
                for (isBack in listOf(true, false)) {
                    val h = Harness()
                    open(h, UiFixtures.momentDetail(name = "Canal").copy(happenedAt = OffsetDateTime.parse("2026-12-30T14:32:07Z")))
                    h.viewModel.onDraftChange(change(h.content.draft))
                    assertFalse(asks(h) { if (isBack) h.viewModel.onSystemBack() else h.viewModel.cancel() })
                }
            }
        }

    @Test
    fun `a change asks first, on Cancel and on back, and staying keeps it`() =
        runTest {
            val changes =
                listOf<(PebbleDraft) -> PebbleDraft>(
                    { it.copy(name = "Basin") },
                    { it.copy(description = "At dusk") },
                    { it.copy(happenedAt = it.happenedAt.minusDays(1)) },
                )
            for (change in changes) {
                for (isBack in listOf(true, false)) {
                    val h = Harness()
                    open(h)
                    h.viewModel.onDraftChange(change(h.content.draft))
                    val typed = h.content.draft
                    assertTrue(asks(h) { if (isBack) h.viewModel.onSystemBack() else h.viewModel.cancel() })
                    h.viewModel.keepEditing()
                    assertFalse(h.content.asksToLeave)
                    assertEquals(typed, h.content.draft)

                    val effects = recordEffects(h.viewModel.effects)
                    h.viewModel.cancel()
                    h.viewModel.dismiss()
                    runCurrent()
                    effects.stop()
                    assertEquals(listOf<EditMomentEffect>(EditMomentEffect.Dismissed), effects.values)
                    assertTrue(h.writes.saved.isEmpty())
                }
            }
        }

    @Test
    fun `a photo picked, being read, cropped or sent, or taken off, is a change`() =
        runTest {
            val uri = Uri.parse("content://media/picked/1")
            val photo = UiFixtures.momentDetail(snaps = listOf(MomentSnap("snap-a", "user-1/snap-a", 0)))

            fun harness() = Harness().apply { media.processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2)) }

            val reading = harness()
            open(reading)
            reading.media.loadGate = CompletableDeferred()
            reading.viewModel.onPhotoPicked(uri)
            runCurrent()
            assertTrue("being read", asks(reading) { reading.viewModel.cancel() })

            val cropping = harness()
            open(cropping)
            cropping.viewModel.onPhotoPicked(uri)
            runCurrent()
            assertTrue("in the editor", asks(cropping) { cropping.viewModel.cancel() })
            cropping.viewModel.keepEditing()
            // Back is the editor's own Cancel first; then nothing is changed any more.
            cropping.viewModel.onSystemBack()
            assertFalse(cropping.content.asksToLeave)
            assertFalse("the crop was cancelled", asks(cropping) { cropping.viewModel.onSystemBack() })

            val sending = harness()
            open(sending)
            sending.snapRepo.uploadGate = CompletableDeferred()
            sending.viewModel.onPhotoPicked(uri)
            runCurrent()
            sending.viewModel.onCropDone()
            runCurrent()
            assertTrue("being sent", asks(sending) { sending.viewModel.cancel() })
            sending.viewModel.dismiss()
            sending.snapRepo.uploadGate?.complete(Unit)

            val removed = harness()
            open(removed, photo)
            removed.viewModel.onRemoveExistingSnap()
            runCurrent()
            assertTrue("taken off", asks(removed) { removed.viewModel.cancel() })

            val untouched = harness()
            open(untouched, photo)
            assertFalse("the saved one", asks(untouched) { untouched.viewModel.cancel() })
        }

    @Test
    fun `a photo that failed is sent again only by the account that took it`() =
        runTest {
            val h = Harness(scope = backgroundScope)
            h.media.processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2))
            h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(pebble = null))
            h.viewModel.start("moment-1")
            runCurrent()
            h.snapRepo.failUploads = IOException("offline")
            h.viewModel.onPhotoPicked(Uri.parse("content://media/picked/1"))
            runCurrent()
            h.viewModel.onCropDone()
            advanceUntilIdle()
            h.snapRepo.failUploads = null
            val sent = h.snapRepo.uploaded.size
            assertTrue(sent > 0)
            h.supabase.session = testSession("user-2")
            h.viewModel.onRetryPhoto()
            advanceUntilIdle()
            assertEquals(sent, h.snapRepo.uploaded.size)
            assertEquals(R.string.record_signed_out_error, h.content.saveErrorRes)
            h.supabase.session = testSession("user-1")
            h.viewModel.onRetryPhoto()
            advanceUntilIdle()
            assertEquals(sent + 1, h.snapRepo.uploaded.size)
        }

    /** False as soon as the wait is over, whatever ended it. */
    @Test
    fun `a wait that was said goes away with it`() =
        runTest {
            val uri = Uri.parse("content://media/picked/1")

            fun waiting() =
                Harness(scope = backgroundScope).apply {
                    media.processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2))
                    read.moments = mapOf("moment-1" to UiFixtures.momentDetail(pebble = null))
                    viewModel.start("moment-1")
                    runCurrent()
                    viewModel.onPhotoPicked(uri)
                    runCurrent()
                }

            fun saidThenGone(
                h: Harness,
                messageRes: Int,
                end: () -> Unit,
            ) {
                Snapshot.sendApplyNotifications()
                runCurrent()
                h.viewModel.save()
                assertEquals(messageRes, h.content.saveErrorRes)
                end()
                advanceUntilIdle()
                Snapshot.sendApplyNotifications()
                advanceUntilIdle()
                assertNull(h.content.saveErrorRes)
            }

            val cropping = waiting()
            saidThenGone(cropping, R.string.pebble_save_error_photo_uploading) { cropping.viewModel.onCropCancelled() }

            val sending = waiting()
            sending.snapRepo.uploadGate = CompletableDeferred()
            sending.viewModel.onCropDone()
            runCurrent()
            saidThenGone(sending, R.string.pebble_save_error_photo_uploading) { sending.snapRepo.uploadGate?.complete(Unit) }

            val failed = waiting()
            failed.snapRepo.failUploads = IOException("offline")
            failed.viewModel.onCropDone()
            advanceUntilIdle()
            saidThenGone(failed, R.string.pebble_save_error_photo_failed) { failed.viewModel.onRemovePhoto() }

            val recorded = Harness(scope = backgroundScope)
            loadVoice(recorded)
            // It tries again by itself a while later.
            recorded.voices.repo.uploadResults += IOException("offline")
            recordAndKeep(recorded)
            saidThenGone(recorded, R.string.voice_save_error_uploading) {}
        }

    @Test
    fun `a voice being recorded, kept or taken off is a change`() =
        runTest {
            val recording = Harness()
            open(recording)
            recording.voiceForm.openRecorder()
            assertFalse("the recorder is only open", asks(recording) { recording.viewModel.cancel() })
            val again = Harness()
            open(again)
            again.voiceForm.openRecorder()
            again.voiceForm.recorderMachine.send(VoiceMachineIntent.RECORD)
            advanceTimeBy(2_000)
            assertTrue("being recorded", asks(again) { again.viewModel.cancel() })
            again.voiceForm.recorderMachine.send(VoiceMachineIntent.STOP)
            runCurrent()
            again.viewModel.keepEditing()
            assertTrue("waiting to be kept", asks(again) { again.viewModel.cancel() })
            again.viewModel.dismiss()
            runCurrent()

            val kept = Harness()
            loadVoice(kept)
            recordAndKeep(kept)
            assertTrue("another voice", asks(kept) { kept.viewModel.cancel() })

            val removed = Harness()
            open(removed, UiFixtures.momentDetail(voice = savedVoice))
            remove(removed)
            runCurrent()
            assertTrue("taken off", asks(removed) { removed.viewModel.cancel() })
        }

    @Test
    fun `after a save with no answer leaving asks, even with everything put back`() =
        runTest {
            val h = Harness()
            open(h)
            val before = h.content.draft
            h.viewModel.onDraftChange(before.copy(name = "Basin"))
            h.writes.failNext = IOException("the answer was lost")
            h.viewModel.save()
            advanceUntilIdle()
            h.viewModel.onDraftChange(before)
            assertTrue(asks(h) { h.viewModel.onSystemBack() })
        }

    @Test
    fun `nothing asks while the save runs, nor before the moment is read`() =
        runTest {
            val h = Harness()
            open(h)
            h.viewModel.onDraftChange(h.content.draft.copy(name = "Basin"))
            val gate = CompletableDeferred<Unit>()
            h.writes.gate = gate
            h.viewModel.save()
            runCurrent()
            h.viewModel.cancel()
            assertFalse(h.content.asksToLeave)
            gate.complete(Unit)

            val unread = Harness()
            unread.read.failNext = IOException("offline")
            unread.viewModel.start("moment-1")
            runCurrent()
            val effects = recordEffects(unread.viewModel.effects)
            unread.viewModel.onSystemBack()
            runCurrent()
            effects.stop()
            assertEquals(listOf<EditMomentEffect>(EditMomentEffect.Dismissed), effects.values)
        }

    /** Only the account that took it can send it: said when Retry is refused, and gone with what it was about. */
    @Test
    fun `a refused Retry is said until the photo goes or is sent`() =
        runTest {
            val ends =
                mapOf<String, (Harness) -> Unit>(
                    "it is taken off" to { it.viewModel.onRemovePhoto() },
                    "it is sent" to { it.viewModel.onRetryPhoto() },
                )
            for ((name, end) in ends) {
                val h = Harness(scope = backgroundScope)
                h.media.processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2))
                h.read.moments = mapOf("moment-1" to UiFixtures.momentDetail(pebble = null))
                h.viewModel.start("moment-1")
                runCurrent()
                h.snapRepo.failUploads = IOException("offline")
                h.viewModel.onPhotoPicked(Uri.parse("content://media/picked/1"))
                runCurrent()
                h.viewModel.onCropDone()
                advanceUntilIdle()
                Snapshot.sendApplyNotifications()
                advanceUntilIdle()
                h.snapRepo.failUploads = null
                h.supabase.session = testSession("user-2")
                h.viewModel.onRetryPhoto()
                advanceUntilIdle()
                assertEquals(name, R.string.record_signed_out_error, h.content.saveErrorRes)
                h.supabase.session = testSession("user-1")
                Snapshot.sendApplyNotifications()
                advanceUntilIdle()
                assertEquals(name, R.string.record_signed_out_error, h.content.saveErrorRes)
                end(h)
                advanceUntilIdle()
                Snapshot.sendApplyNotifications()
                advanceUntilIdle()
                assertNull(name, h.content.saveErrorRes)
            }
        }

    @Test
    fun `another account's Retry in the voice's sheet is said by the page, until the voice goes`() =
        runTest {
            val h = Harness(scope = backgroundScope)
            loadVoice(h)
            h.voices.repo.uploadResults += List(2) { IOException("offline") }
            recordAndKeep(h)
            advanceUntilIdle()
            h.supabase.session = testSession("user-2")
            h.voiceForm.openListening()
            h.voiceForm.retryFromSheet()
            advanceUntilIdle()
            assertFalse(h.voiceForm.isSheetOpen)
            assertEquals(R.string.record_signed_out_error, h.content.saveErrorRes)
            remove(h)
            advanceUntilIdle()
            assertNull(h.content.saveErrorRes)
        }

    /** The count is what makes the second one heard. */
    @Test
    fun `a save that fails twice is counted twice`() =
        runTest {
            val h = Harness(scope = backgroundScope)
            loadVoice(h)
            repeat(2) { place ->
                h.writes.failNext = postgrestException("moment_empty")
                h.viewModel.save()
                advanceUntilIdle()
                assertEquals(place + 1, h.content.saveFailures)
            }
        }
}
