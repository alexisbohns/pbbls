package app.pbbls.android.features.path.capture

import android.net.Uri
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KeptForms
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.features.path.PathFocusRequests
import app.pbbls.android.features.path.batch.BatchHandOver
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.features.path.sharing.PendingShares
import app.pbbls.android.features.path.sharing.SharingChoiceFactory
import app.pbbls.android.features.path.voice.machine.VoiceMachineIntent
import app.pbbls.android.testing.FakeCameraPhotos
import app.pbbls.android.testing.FakeComposerMedia
import app.pbbls.android.testing.FakeConnectionsService
import app.pbbls.android.testing.FakeMomentReadService
import app.pbbls.android.testing.FakeMomentServer
import app.pbbls.android.testing.FakeMomentWriteService
import app.pbbls.android.testing.FakeProfileService
import app.pbbls.android.testing.FakeSnapWriteRepository
import app.pbbls.android.testing.FakeSupabaseService
import app.pbbls.android.testing.FakeVoiceForms
import app.pbbls.android.testing.InMemoryPrefs
import app.pbbls.android.testing.inMemorySettings
import app.pbbls.android.testing.testSession
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent

/** Capture's ViewModel over fakes. [prefs] is the phone's disk: two harnesses on the same one are one phone before and after a kill. */
internal class Harness(
    handle: SavedStateHandle = SavedStateHandle(),
    /** A server that keeps what it is sent and can lose an answer; without one, [writes] takes the saves. */
    server: FakeMomentServer? = null,
    prefs: InMemoryPrefs = InMemoryPrefs(),
    val photos: FakeCameraPhotos = FakeCameraPhotos(),
    val snapRepo: FakeSnapWriteRepository = FakeSnapWriteRepository(),
) {
    val writes = FakeMomentWriteService()
    val media = FakeComposerMedia().apply { processed = ProcessedImage(original = byteArrayOf(1), thumb = byteArrayOf(2)) }
    val focusRequests = PathFocusRequests()
    val pendingShares = PendingShares()
    val handOver = BatchHandOver()
    val voices = FakeVoiceForms().apply { if (server != null) repo.momentOf = server::momentIdOfVoice }
    val connections = FakeConnectionsService()
    val profiles = FakeProfileService()
    val supabase = FakeSupabaseService(session = testSession("user-1"))

    init {
        if (server != null) snapRepo.momentOf = server::momentIdOfSnap
    }

    /** Made on first use, so a test can arm the fakes it reads at once. */
    val viewModel by lazy {
        CaptureFlowViewModel(
            savedState = handle,
            writes = server ?: writes,
            reads = server ?: FakeMomentReadService(),
            supabase = supabase,
            media = media,
            focusRequests = focusRequests,
            snapRepo = snapRepo,
            haptics = HapticsPreference(inMemorySettings()),
            photos = photos,
            voices = voices.controllers,
            sharing = SharingChoiceFactory(connections, profiles, server ?: writes, AudienceKnowledge()),
            keptForms = KeptForms(prefs),
            pendingShares = pendingShares,
            batches = handOver,
        )
    }
    val voiceForm get() = viewModel.voiceForm
    val pendingVoice get() = (viewModel.uiState.value.voice as FormVoice.Pending).voice
    val ui get() = viewModel.uiState.value
    val pick get() = ui.choice.pick
}

/** Opens the recorder, records five seconds and keeps them. */
internal fun TestScope.recordAndKeep(h: Harness) {
    recordTake(h)
    h.voiceForm.keep()
    runCurrent()
}

/** A take to review. It joins the page, which has something on it by then: over an empty one it is kept at its stop. */
internal fun TestScope.recordTake(h: Harness) {
    if (h.viewModel.isPageUntouched) h.viewModel.machine().run { setHappenedAt(draft.happenedAt) }
    h.voices.machines.capture.recordedMs = 5_000
    h.voiceForm.openRecorder()
    h.voiceForm.recorderMachine.send(VoiceMachineIntent.RECORD)
    advanceTimeBy(5_000)
    h.voiceForm.recorderMachine.send(VoiceMachineIntent.STOP)
    runCurrent()
}

/** What the system calls when the screen is gone for good. */
internal fun clear(viewModel: CaptureFlowViewModel) {
    val store = ViewModelStore()
    store.put("capture", viewModel)
    store.clear()
}

internal val pick: Uri = Uri.parse("content://media/picked/1")

/** A library pick: it goes up whole, and no editor opens (F3). */
internal fun TestScope.pickPhoto(viewModel: CaptureFlowViewModel) {
    viewModel.onPhotoPicked(pick)
    runCurrent()
}

internal fun TestScope.shoot(viewModel: CaptureFlowViewModel) {
    viewModel.onCameraResult(taken = true)
    runCurrent()
}

/** The coordinator's photo state reaches the flow through `snapshotFlow`, which waits for an apply. */
internal fun TestScope.settle() {
    runCurrent()
    Snapshot.sendApplyNotifications()
    runCurrent()
}

/** What the system holds once the app has stopped: a copy, which no later answer changes. */
internal fun bundleOf(handle: SavedStateHandle) = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
