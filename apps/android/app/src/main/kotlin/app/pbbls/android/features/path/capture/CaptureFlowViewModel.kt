package app.pbbls.android.features.path.capture

import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.R
import app.pbbls.android.core.common.UiEffects
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.AchievementsServicing
import app.pbbls.android.core.data.CameraPhotos
import app.pbbls.android.core.data.CropSource
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KeepOnce
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.data.SnapUploadCoordinator
import app.pbbls.android.core.data.SnapWriteRepositing
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.data.UnansweredSave
import app.pbbls.android.core.data.toDataError
import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.AttachedSnap.UploadState.UPLOADED
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.PebbleSnapPayload
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.ui.momentKeepErrorRes
import app.pbbls.android.features.path.ComposerMedia
import app.pbbls.android.features.path.PathFocusRequests
import app.pbbls.android.features.path.crop.CropPickGate
import app.pbbls.android.features.path.crop.CropPresentation
import app.pbbls.android.features.path.crop.CropSession
import app.pbbls.android.features.path.voice.VoiceFormController
import app.pbbls.android.features.path.voice.VoiceFormControllerFactory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject

private const val TAG = "capture-flow"
private const val KEY_STEP = "capture-step"
private const val KEY_NAME = "capture-name"
private const val KEY_WORDS = "capture-words"
private const val KEY_WHEN = "capture-when-epoch"
private const val KEY_WHEN_EDITED = "capture-when-edited"
private const val KEY_WHEN_SEEDED = "capture-when-seeded"
private const val KEY_SNAP_ID = "capture-snap-id"
private const val KEY_VOICE_ID = "capture-voice-id"
private const val KEY_VOICE_PATH = "capture-voice-path"
private const val KEY_VOICE_MS = "capture-voice-ms"

/** The save that got no answer, as JSON: without it a restored draft would make a second moment (F5). */
private const val KEY_UNANSWERED = "capture-unanswered"

/** The camera's file while the camera app is in front: the process may die there, so it is saved state. */
private const val KEY_SHOT = "capture-shot"

/** How long a pick stays visible on the photo screen before the page takes over (D3). */
private const val PHOTO_ADVANCE_BEAT_MS = 400L

sealed interface CaptureFlowEffect {
    data class Haptic(
        val flavor: TapHaptic,
    ) : CaptureFlowEffect

    data object Saved : CaptureFlowEffect

    /** A quick moment's save (#1717): the host opens [momentId] on the Path. */
    data class QuickSaved(
        val momentId: String,
    ) : CaptureFlowEffect

    data class SavedThenComplete(
        val momentId: String,
    ) : CaptureFlowEffect

    data object Dismiss : CaptureFlowEffect
}

data class CaptureFlowUiState(
    val flow: CaptureFlowState = CaptureFlowState(),
    val snap: FormSnap? = null,
    /** Non-null while the attached photo blocks saving: still uploading, or failed. */
    @StringRes val snapBlockedMessageRes: Int? = null,
    val voice: FormVoice? = null,
    /** As [snapBlockedMessageRes], for the voice. */
    @StringRes val voiceBlockedMessageRes: Int? = null,
    /** False on a phone without a microphone, and for a quick moment, which takes no voice (iOS). */
    val offersVoice: Boolean = false,
    val isCloseConfirmPresented: Boolean = false,
    /** The close dialog offers Save moment only when the moment is savable now (R2). */
    val closeOffersSave: Boolean = false,
    /**
     * Home's New pebble (#1383 D7): the page's one save is "Save & make it a pebble", which
     * chains into Complete, and "Just save" is not offered (iOS `chainsComplete`).
     */
    val chainsComplete: Boolean = false,
    /** Quick moment (D13): opened on the page, with no way back to the photo screen. */
    val startsAtMomentPage: Boolean = false,
    /** The onboarding hand-off's reason slug (#1510 D9); Part 8 reads it for the name field's prompt. */
    val promptReason: String? = null,
    /** A pick is being read or handed over, over a photo or not: the library tile shows its busy state. */
    val isPicking: Boolean = false,
    /** Whether a camera app answers; false hides the camera button (D3). Read once, at construction. */
    val cameraAvailable: Boolean = false,
    /** The photo open in the crop editor (#1659), drawn over the flow; null when the editor is closed. */
    val cropping: CropSession? = null,
) {
    /**
     * Both saves on the moment page: a trimmed name, an uploaded photo or an
     * uploaded voice, and nothing blocking. One still uploading, or failed, does not count.
     */
    val canSaveNow: Boolean get() = flow.canSave && snapBlockedMessageRes == null && voiceBlockedMessageRes == null
}

/**
 * Capture: a photo or a voice and a moment page, saved with `save_moment` (A-2). The page is an unsaved preview
 * (D2): nothing is written until a save button. What `SavedStateHandle` holds (step, name, words, the
 * date and where it came from, an uploaded photo's id, an uploaded voice) is Android's draft store: it covers process
 * death, where iOS needs its own autosaver (A-5).
 */
@HiltViewModel
class CaptureFlowViewModel
    @Inject
    constructor(
        private val savedState: SavedStateHandle,
        writes: MomentWriteServicing,
        reads: MomentReadServicing,
        private val supabase: SupabaseServicing,
        private val media: ComposerMedia,
        private val focusRequests: PathFocusRequests,
        snapRepo: SnapWriteRepositing,
        private val haptics: HapticsPreference,
        private val photos: CameraPhotos,
        private val achievements: AchievementsServicing,
        voices: VoiceFormControllerFactory,
    ) : ViewModel() {
        private val effectsOut = UiEffects<CaptureFlowEffect>(viewModelScope)
        val effects: Flow<CaptureFlowEffect> = effectsOut.flow

        /** Pebbles' haptics switch (#1242 D23): the screen asks it at each buzz, so Settings applies at once. */
        val hapticsOn: Boolean get() = haptics.isOn

        /**
         * Whether a step was saved before this ViewModel existed. Read here, before the collector in `init`
         * starts: that collector writes the step at once, and would make every start look restored.
         */
        private val hasRestoredStep: Boolean = savedState.contains(KEY_STEP)

        /** The key's step is applied once, and never over a restored one. */
        private var hasAppliedKeyStep = false

        /** An uploaded photo's id from before the process died: its files are in Storage, its bytes are gone. */
        private val restoredSnap: FormSnap? =
            savedState.get<String>(KEY_SNAP_ID)?.let {
                FormSnap.Pending(AttachedSnap(id = it, localThumb = ByteArray(0), state = AttachedSnap.UploadState.UPLOADED))
            }

        /** An uploaded voice from before the process died: it is in Storage, its recording is gone. */
        private val restoredVoice: VoiceNote? =
            savedState.get<String>(KEY_VOICE_ID)?.let { id ->
                val path = savedState.get<String>(KEY_VOICE_PATH) ?: return@let null
                VoiceNote(id, path, savedState.get<Int>(KEY_VOICE_MS) ?: return@let null)
            }

        private val model =
            CaptureFlowModel(
                haptic = { effectsOut.emit(CaptureFlowEffect.Haptic(it)) },
                initial =
                    CaptureFlowState(
                        draft =
                            CaptureDraft(
                                name = savedState.get<String>(KEY_NAME).orEmpty(),
                                description = savedState.get<String>(KEY_WORDS).orEmpty(),
                                happenedAt =
                                    savedState.get<Long>(KEY_WHEN)?.let {
                                        OffsetDateTime.ofInstant(Instant.ofEpochSecond(it), ZoneId.systemDefault())
                                    } ?: OffsetDateTime.now(),
                            ),
                        // A saved step from an older build resolves to the photo; a restored photo or voice means the page.
                        step =
                            if (restoredSnap != null || restoredVoice != null) {
                                CaptureStep.MOMENT
                            } else {
                                savedState.get<String>(KEY_STEP)?.let { saved -> CaptureStep.entries.firstOrNull { it.name == saved } }
                                    ?: CaptureStep.PHOTO
                            },
                        hasSnap = restoredSnap != null,
                        hasVoice = restoredVoice != null,
                        hasEditedDate = savedState.get<Boolean>(KEY_WHEN_EDITED) ?: false,
                        seededFromPhoto = savedState.get<Boolean>(KEY_WHEN_SEEDED) ?: false,
                    ),
            )

        /** From a save's start to its answer: the draft's photo reference is out of saved state meanwhile. */
        private var isCommitting = false

        /** What the last save without an answer sent, as [keep] remembers it. */
        private var unanswered: UnansweredSave? =
            savedState.get<String>(KEY_UNANSWERED)?.let { saved ->
                runCatchingCancellable { Json.decodeFromString<UnansweredSave>(saved) }
                    .onFailure { Log.e(TAG, "the unanswered save could not be restored", it) }
                    .getOrNull()
            }

        /** This flow's one moment, saved once whatever the network does. */
        private val keep =
            KeepOnce(writes, reads, unanswered) {
                unanswered = it
                if (!isCommitting) keepUnanswered()
            }

        /** Form-scoped (M42 D6), held by the ViewModel so a rotation mid-upload keeps the upload. */
        private val snaps = SnapUploadCoordinator(repo = snapRepo, initialSnap = restoredSnap)

        /** The moment's voice, from the record key to the save. A kept take goes to the page, as on iOS. */
        val voiceForm: VoiceFormController =
            voices.create(
                scope = viewModelScope,
                userId = { userId },
                isFrozen = { model.isFrozen },
                onKept = { model.goTo(CaptureStep.MOMENT) },
            )

        /**
         * Whether the draft is written to [savedState]. Off from a discard or a save on: a write after
         * either must never bring a finished draft back (the entry pops, and this is the second guard).
         */
        private var persistsDraft = true

        private val _uiState =
            MutableStateFlow(
                CaptureFlowUiState(
                    flow = model.state.value,
                    snap = restoredSnap,
                    offersVoice = voiceForm.canRecord,
                    cameraAvailable = photos.isAvailable(),
                ),
            )
        val uiState: StateFlow<CaptureFlowUiState> = _uiState.asStateFlow()

        private val userId: String?
            get() = supabase.session?.user?.id

        /** The pick or retry in flight, held so a discard can stop it before cleaning up. */
        private var photoJob: Job? = null

        /** The beat between a new pick and the page; held so leaving the step, or a discard, cancels it. */
        private var advanceJob: Job? = null

        /**
         * A cropped photo from Done until its upload settles. Before the coordinator has a snap for it,
         * this and [cropGate] are the only sign of it: it counts as something to keep (R2) and blocks the
         * save like an upload (iOS).
         */
        private var pickCount = 0
            set(value) {
                field = value
                publishPick()
            }

        /**
         * Which pick or shot the flow is waiting on, from its tap until Done has handed it over (#1659): a
         * later pick supersedes an earlier one, and a load that lands after Cancel or Discard opens nothing.
         */
        private val cropGate = CropPickGate()

        /** A loaded photo waiting for the close dialog to go before its editor opens. */
        private var pendingCrop: CropSession? = null

        /** The latest pick's or shot's read, held so a discard can stop it. */
        private var loadJob: Job? = null

        /** The library tile's busy state: a photo being read, or cropped and handed over. */
        private val isPicking: Boolean get() = pickCount > 0 || cropGate.isLoading

        private fun publishPick() {
            _uiState.update { it.copy(isPicking = isPicking, snapBlockedMessageRes = blockedBySnap()) }
        }

        init {
            viewModelScope.launch {
                model.state.collect { flow ->
                    // Leaving the photo step by any road (Just write, back, a discard) cancels a pending advance.
                    if (flow.step != CaptureStep.PHOTO || flow.isFrozen) advanceJob?.cancel()
                    if (persistsDraft) {
                        savedState[KEY_STEP] = flow.step.name
                        savedState[KEY_NAME] = flow.draft.name
                        savedState[KEY_WORDS] = flow.draft.description
                        savedState[KEY_WHEN] = flow.draft.happenedAt.toEpochSecond()
                        savedState[KEY_WHEN_EDITED] = flow.hasEditedDate
                        savedState[KEY_WHEN_SEEDED] = flow.seededFromPhoto
                    }
                    _uiState.update { it.copy(flow = flow) }
                }
            }
            // Seeded before the first collection: a restored photo is not a new pick, and never advances.
            var lastSnapId: String? = (restoredSnap as? FormSnap.Pending)?.snap?.id
            viewModelScope.launch {
                snapshotFlow { snaps.formSnap }.collect { snap ->
                    // Once saved, `snaps.reset()` empties the coordinator; the screen keeps showing what it
                    // showed through the exit animation instead of flipping to "Add a photo".
                    if (model.state.value.isSaved) return@collect
                    model.hasSnap = snap != null
                    // Advance on a new snap id only: an upload state change (FAILED to UPLOADED after a retry) keeps
                    // the same id, and must not bounce someone who came back through Change photo.
                    val id = (snap as? FormSnap.Pending)?.snap?.id
                    if (id != null && id != lastSnapId && model.step == CaptureStep.PHOTO) scheduleAdvance()
                    lastSnapId = id
                    // Only a photo already in Storage is worth keeping across a kill (iOS `savedSnap`):
                    // a pick still uploading is picked again after a restore.
                    if (persistsDraft &&
                        !isCommitting
                    ) {
                        savedState[KEY_SNAP_ID] = ((snap as? FormSnap.Pending)?.snap?.takeIf { it.state == UPLOADED })?.id
                    }
                    _uiState.update { it.copy(snap = snap, snapBlockedMessageRes = blockedBySnap()) }
                }
            }
            restoredVoice?.let(voiceForm::restoreUploaded)
            viewModelScope.launch {
                voiceForm.voice.collect { voice ->
                    // As for the photo: the screen keeps what it showed through the exit animation.
                    if (model.state.value.isSaved) return@collect
                    model.hasVoice = voice != null
                    if (persistsDraft && !isCommitting) keepVoice(voice)
                    _uiState.update { it.copy(voice = voice, voiceBlockedMessageRes = voiceForm.block?.messageRes) }
                }
            }
        }

        private fun keepUnanswered() {
            val save = unanswered
            if (persistsDraft && save != null) {
                savedState[KEY_UNANSWERED] = Json.encodeToString(save)
            } else {
                savedState.remove<String>(KEY_UNANSWERED)
            }
        }

        /** Like the photo, only a voice already in Storage outlives the process: an upload it cuts is recorded again. */
        private fun keepVoice(voice: FormVoice?) {
            val uploaded = (voice as? FormVoice.Pending)?.voice?.takeIf { it.state == AttachedVoice.UploadState.UPLOADED }
            savedState[KEY_VOICE_ID] = uploaded?.id
            savedState[KEY_VOICE_PATH] = uploaded?.storagePath
            savedState[KEY_VOICE_MS] = uploaded?.durationMs
        }

        /** Every tap goes through the machine (M58 D4). */
        fun machine(): CaptureFlowModel = model

        /**
         * The key's arguments, from the screen before its first frame. Idempotent. A quick moment
         * (D13) lands on the page, unless a step was restored: then it stays where it was.
         */
        fun start(
            chainsComplete: Boolean,
            startsAtMomentPage: Boolean = false,
            promptReason: String? = null,
        ) {
            if (startsAtMomentPage && !hasRestoredStep && !hasAppliedKeyStep) model.goTo(CaptureStep.MOMENT)
            hasAppliedKeyStep = true
            // The flow too, now: its collector runs a beat later, and the first frame must already be the page.
            _uiState.update {
                it.copy(
                    flow = model.state.value,
                    chainsComplete = chainsComplete,
                    startsAtMomentPage = startsAtMomentPage,
                    promptReason = promptReason,
                    offersVoice = voiceForm.canRecord && !startsAtMomentPage,
                )
            }
        }

        /** A library pick: read for the crop editor, which opens once the bytes are in (#1659). */
        fun onPhotoPicked(uri: Uri) {
            if (model.isFrozen) return
            // The EXIF date is read before the decode, which writes no metadata (M58 D7).
            beginCrop { media.cropSource(uri) }
        }

        /**
         * The camera button: the shot's content URI to launch the camera with, or null (frozen, no camera app, a
         * shot already out, or no room for a file). The path is saved state, because the camera is another process
         * and this one may die while it is in front.
         */
        fun onCameraRequested(): Uri? {
            if (model.isFrozen || !photos.isAvailable() || savedState.contains(KEY_SHOT)) return null
            val shot =
                runCatchingCancellable { photos.newShot() }.getOrElse {
                    Log.e(TAG, "no file for a camera shot", it)
                    return null
                }
            val uri =
                runCatchingCancellable { photos.uriFor(shot) }.getOrElse {
                    Log.e(TAG, "no uri for a camera shot", it)
                    photos.delete(shot)
                    return null
                }
            savedState[KEY_SHOT] = shot
            return uri
        }

        /** The system had no camera app after all (`ActivityNotFoundException`): the file is dropped, nothing breaks. */
        fun onCameraLaunchFailed() {
            Log.w(TAG, "the camera could not be launched")
            dropShot()
        }

        /**
         * The camera's answer, possibly to a new ViewModel after a process death: the shot comes from saved state.
         * The shutter is when (until the user says otherwise), and the file is deleted in every branch.
         */
        fun onCameraResult(taken: Boolean) {
            val shot = savedState.get<String>(KEY_SHOT) ?: return
            savedState.remove<String>(KEY_SHOT)
            if (!taken || model.isFrozen) {
                photos.delete(shot)
                return
            }
            // The shutter is when, not the camera's EXIF.
            val shutter = OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS)
            beginCrop(cleanup = { photos.delete(shot) }) { photos.cropSource(shot).copy(captureDate = shutter) }
        }

        /** Back in front with a shot that never got its answer: it is dropped, so the camera is never locked out. */
        fun onResumed() {
            if (savedState.contains(KEY_SHOT)) Log.w(TAG, "a camera shot came back without a result; dropped")
            dropShot()
        }

        private fun dropShot() {
            savedState.get<String>(KEY_SHOT)?.let(photos::delete)
            savedState.remove<String>(KEY_SHOT)
        }

        /**
         * A pick or a shot (#1659, iOS `beginCrop`): counts as coming from now, reads its bytes with [load],
         * and opens the editor only if nothing superseded or closed it meanwhile, and only once nothing else
         * is on screen. A photo that does not decode releases the gate, so the same one can be picked again.
         * [cleanup] always runs once the bytes are read: the camera's file is no longer needed then.
         */
        private fun beginCrop(
            cleanup: () -> Unit = {},
            load: suspend () -> CropSource,
        ) {
            val token = cropGate.begin()
            publishPick()
            // A later pick supersedes this one's read: its result would be dropped anyway.
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                    try {
                        val source =
                            runCatchingCancellable { load() }
                                .onFailure { Log.e(TAG, "photo could not be read for the crop editor", it) }
                                .getOrNull()
                        val current = cropGate.finishLoading(token, opened = source != null)
                        publishPick()
                        if (!current) {
                            Log.i(TAG, "crop load dropped: superseded or closed while loading")
                        } else if (source != null) {
                            pendingCrop = CropSession(source, token)
                            promotePendingCrop()
                        }
                    } finally {
                        cleanup()
                    }
                }
        }

        /** Opens the editor for the waiting photo once the close dialog is gone; called when its read lands and when the dialog goes. */
        private fun promotePendingCrop() {
            val state = _uiState.value
            val canPresent = !state.isCloseConfirmPresented && state.cropping == null
            when (cropGate.presentation(pendingCrop?.token, canPresent)) {
                CropPresentation.NONE, CropPresentation.WAIT -> Unit
                CropPresentation.DROP -> {
                    Log.i(TAG, "pending crop dropped: superseded or closed before it could open")
                    pendingCrop = null
                }
                CropPresentation.PRESENT -> {
                    _uiState.update { it.copy(cropping = pendingCrop) }
                    pendingCrop = null
                }
            }
        }

        /** Cancel in the editor, or back: nothing is attached, and the picker is there to try again. */
        fun onCropCancelled() {
            val session = _uiState.value.cropping ?: return
            cropGate.release(session.token)
            _uiState.update { it.copy(cropping = null) }
            publishPick()
        }

        /**
         * Done in the editor: what the window shows is rendered, processed and attached. The session's token
         * is held until the coordinator has it, so the photo keeps counting as coming through that gap.
         */
        fun onCropDone() {
            val session = _uiState.value.cropping ?: return
            _uiState.update { it.copy(cropping = null) }
            if (model.isFrozen) {
                cropGate.release(session.token)
                publishPick()
                return
            }
            val geometry = session.state.geometry.normalized()
            attachPhoto(cleanup = {
                cropGate.release(session.token)
                publishPick()
            }) {
                model.applyCaptureDate(session.source.captureDate)
                media.processCropped(session.source, geometry)
            }
        }

        /**
         * One cropped photo: [prepare] renders and processes it, and only once it has bytes does it cancel the pick
         * before it and [SnapUploadCoordinator.attach] it, which deletes the photo it replaces. A photo that cannot be
         * processed therefore leaves the photo that was there exactly as it was, uploading or not. [cleanup] always
         * runs: ATOMIC, so a job cancelled before it starts still reaches its `finally` and releases its gate token.
         */
        private fun attachPhoto(
            cleanup: () -> Unit = {},
            prepare: suspend () -> ProcessedImage,
        ) {
            val id =
                userId ?: run {
                    Log.e(TAG, "photo pick dropped: no current user")
                    cleanup()
                    return
                }
            val previous = photoJob
            // At the tap: a pick that is read more slowly than a later one never lands over it.
            val generation = snaps.nextPickGeneration()
            pickCount += 1
            photoJob =
                viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                    try {
                        runCatchingCancellable {
                            val processed = prepare()
                            previous?.cancelAndJoin()
                            snaps.attach(processed, id, generation)
                        }.onFailure { Log.e(TAG, "photo pick processing failed", it) }
                    } finally {
                        pickCount -= 1
                        cleanup()
                    }
                }
        }

        private fun scheduleAdvance() {
            advanceJob?.cancel()
            advanceJob =
                viewModelScope.launch {
                    delay(PHOTO_ADVANCE_BEAT_MS)
                    // The machine guards frozen itself; the step check is for a user who already left.
                    if (model.step == CaptureStep.PHOTO) model.advance()
                }
        }

        fun onRetryPhoto() {
            if (model.isFrozen) return
            val id = userId ?: return
            photoJob = viewModelScope.launch { snaps.retryCurrent(id) }
        }

        fun onRemovePhoto() {
            if (model.isFrozen) return
            val id = userId ?: return
            viewModelScope.launch { snaps.removePending(id) }
        }

        fun save(thenComplete: Boolean) {
            if (model.isFrozen || voiceForm.isSheetOpen) return
            val id = userId
            if (id == null) {
                Log.e(TAG, "save: no current user")
                model.fail(R.string.record_signed_out_error)
                return
            }
            (blockedBySnap() ?: voiceForm.block?.messageRes)?.let {
                model.fail(it)
                return
            }
            if (!model.state.value.canSave) return
            val draft = model.draft
            val snap = snaps.pendingSnapForPayload()?.let { PebbleSnapPayload(it.id, it.storagePrefix(id), 0) }
            val voice = voiceForm.payload
            model.beginSave(thenComplete)
            // Before the write: a kill after the server accepted it must not restore the saved moment's photo or voice
            // as a pending upload. The unanswered save goes with them: a draft restored without its photo would find the
            // moment by it, and take the photo off. With neither to lose, it stays and still finds the moment.
            snaps.beginCommit()
            voiceForm.beginCommit()
            isCommitting = true
            val keptSnapId = savedState.get<String>(KEY_SNAP_ID)
            savedState.remove<String>(KEY_SNAP_ID)
            keepVoice(null)
            if (snap != null || voice != null) savedState.remove<String>(KEY_UNANSWERED)
            // ATOMIC: a screen gone before this starts must not leave the photo and the voice locked in a save.
            viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                // Popping the entry must not abort a write the server may have accepted (#852).
                withContext(NonCancellable) {
                    runCatchingCancellable {
                        keep.save(MomentSavePayload.capture(draft.name, draft.description, draft.happenedAt, snap, voice))
                    }.fold(
                        onSuccess = { momentId ->
                            // The moment exists: the draft is finished, whatever happens to this entry next.
                            clearDraft()
                            model.saved()
                            // The files now belong to the moment: forget them without deleting.
                            snaps.markCommitted()
                            snaps.reset()
                            // Path shows the moment's week when it is next on screen (R14).
                            focusRequests.request(momentId)
                            // A first moment ticks the checklist (the old quick sheet did). Not on the chained
                            // path: Complete fires it, and a celebration over the valence step would be wrong.
                            if (!thenComplete) achievements.fireCheck()
                            effectsOut.emit(
                                when {
                                    thenComplete -> CaptureFlowEffect.SavedThenComplete(momentId)
                                    _uiState.value.startsAtMomentPage -> CaptureFlowEffect.QuickSaved(momentId)
                                    else -> CaptureFlowEffect.Saved
                                },
                            )
                            // Last: it only drops the take's recording from this phone, which the screen need not wait
                            // for. Nothing in Storage goes, since Capture never replaces a saved voice.
                            voiceForm.completeCommit()
                        },
                        onFailure = {
                            val error = it.toDataError()
                            Log.e(TAG, "save_moment failed", it)
                            // Files stay for the retry; discarding is the cleanup (A-3). The form is open again.
                            snaps.abortCommit()
                            isCommitting = false
                            if (persistsDraft && keptSnapId != null) savedState[KEY_SNAP_ID] = keptSnapId
                            if (persistsDraft) keepVoice(voiceForm.voice.value)
                            keepUnanswered()
                            voiceForm.abortCommit(error)
                            model.fail(momentKeepErrorRes(it))
                        },
                    )
                }
            }
        }

        @StringRes
        private fun blockedBySnap(): Int? =
            when {
                isPicking || cropGate.isActive || snaps.isUploading -> R.string.pebble_save_error_photo_uploading
                snaps.hasFailed -> R.string.pebble_save_error_photo_failed
                else -> null
            }

        /**
         * Asks only when there is something to lose (R2): "Keep this moment?"
         * with Save moment (when savable and the photo is not blocking),
         * Discard and Keep going.
         */
        fun onCloseRequested() {
            if (model.isFrozen) return
            val state = model.state.value
            if (state.hasInput || isPicking || cropGate.isActive) {
                val offersSave = state.canSave && blockedBySnap() == null && voiceForm.block == null
                _uiState.update { it.copy(isCloseConfirmPresented = true, closeOffersSave = offersSave) }
            } else {
                discardAndClose()
            }
        }

        fun onKeepGoing() {
            _uiState.update { it.copy(isCloseConfirmPresented = false) }
            // A photo that loaded while the dialog was up opens now.
            promotePendingCrop()
        }

        fun onSaveFromClose() {
            _uiState.update { it.copy(isCloseConfirmPresented = false) }
            save(thenComplete = false)
        }

        fun onDiscard() {
            _uiState.update { it.copy(isCloseConfirmPresented = false) }
            discardAndClose()
        }

        private fun discardAndClose() {
            // Before anything suspends: no collector may write the draft back after this point.
            advanceJob?.cancel()
            dropShot()
            clearDraft()
            // A photo still loading, waiting or open in the editor opens nothing once the flow is gone.
            cropGate.clear()
            pendingCrop = null
            loadJob?.cancel()
            _uiState.update { it.copy(cropping = null) }
            publishPick()
            voiceForm.cancel()
            val id = userId
            viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                // The screen closes at once: the cleanup reads whether a moment uses the photo, and outlives it.
                effectsOut.emit(CaptureFlowEffect.Dismiss)
                withContext(NonCancellable) {
                    // An upload finishing after the cleanup would leave its files behind.
                    photoJob?.cancelAndJoin()
                    id?.let { snaps.cancelAndCleanup(it) }
                }
            }
        }

        /** Stops persisting and forgets what was kept, so a finished or discarded draft cannot come back. */
        private fun clearDraft() {
            persistsDraft = false
            listOf(
                KEY_STEP,
                KEY_NAME,
                KEY_WORDS,
                KEY_WHEN,
                KEY_WHEN_EDITED,
                KEY_WHEN_SEEDED,
                KEY_SNAP_ID,
                KEY_VOICE_ID,
                KEY_VOICE_PATH,
                KEY_VOICE_MS,
                KEY_UNANSWERED,
            ).forEach { savedState.remove<Any>(it) }
        }

        /** Back walks the steps; on the first one reachable it is ✕ (R2). */
        fun onSystemBack() {
            when {
                _uiState.value.cropping != null -> onCropCancelled()
                model.isFrozen -> Unit
                model.step.previous != null && !_uiState.value.startsAtMomentPage -> model.back()
                else -> onCloseRequested()
            }
        }

        /** Not a discard: the system may have taken the screen and kept its saved state, and the voice with it. */
        override fun onCleared() {
            voiceForm.release()
        }
    }
