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
import app.pbbls.android.core.data.KeptForms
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
import app.pbbls.android.features.path.crop.CropSession
import app.pbbls.android.features.path.sharing.PeoplePhase
import app.pbbls.android.features.path.sharing.Pick
import app.pbbls.android.features.path.sharing.ShareOutcome
import app.pbbls.android.features.path.sharing.SharingChoice
import app.pbbls.android.features.path.sharing.SharingChoiceFactory
import app.pbbls.android.features.path.sharing.SharingChoiceState
import app.pbbls.android.features.path.voice.VoiceFormController
import app.pbbls.android.features.path.voice.VoiceFormControllerFactory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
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
import java.util.UUID
import javax.inject.Inject

private const val TAG = "capture-flow"

/** This form's own id, the one [KeptForms] notes. It outlives the draft. */
private const val KEY_FORM = "capture-form"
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

/** The moment is kept and its share did not go through. [isUnchecked]: nobody knows, so there is nothing to retry. */
data class Unshared(
    val isUnchecked: Boolean,
    val isSending: Boolean = false,
)

data class CaptureFlowUiState(
    val flow: CaptureFlowState = CaptureFlowState(),
    val snap: FormSnap? = null,
    /** Non-null while the attached photo blocks saving: still uploading, or failed. */
    @StringRes val snapBlockedMessageRes: Int? = null,
    val voice: FormVoice? = null,
    /** As [snapBlockedMessageRes], for the voice. */
    @StringRes val voiceBlockedMessageRes: Int? = null,
    /** False on a phone without a microphone. */
    val offersVoice: Boolean = false,
    val isCloseConfirmPresented: Boolean = false,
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
    /** The photo's own bytes, to draw it large; null for one restored after a kill, whose bytes are gone. */
    val photo: ByteArray? = null,
    /** Where a photo restored after a kill is stored, to draw it from there. */
    val photoPath: String? = null,
    /** The pick is still here to be cropped: false for a photo restored after a kill. */
    val canCrop: Boolean = false,
    /** Why the last pick is not here. Apart from the save's own error, which it must not hide. */
    @StringRes val photoErrorRes: Int? = null,
    /** Who the moment is for. */
    val choice: SharingChoiceState = SharingChoiceState(),
    val unshared: Unshared? = null,
    /** Restored from before its save was answered: the moment is kept, and this screen is only on its way out. */
    val isAlreadyKept: Boolean = false,
    /** The photo open in the crop editor (#1659), drawn over the flow; null when the editor is closed. */
    val cropping: CropSession? = null,
) {
    /**
     * The button: something to keep, nothing blocking it, and a complete choice of who it is for. Once the moment is
     * kept only the choice counts.
     */
    val canSaveNow: Boolean
        get() =
            choice.isReady &&
                !choice.isHeld &&
                !choice.isUnchecked &&
                if (flow.isKept) {
                    !flow.isSaving && !flow.isSaved
                } else {
                    flow.canSave && snapBlockedMessageRes == null && voiceBlockedMessageRes == null
                }

    /** The close dialog's button is the bar's own: never offered when that one cannot be pressed (R2). */
    val closeOffersSave: Boolean get() = canSaveNow

    /**
     * "Save & make it a pebble" cannot say who will see the moment, so it only keeps for the person. On Home's chain the
     * one button names them and goes on to Complete.
     */
    val offersPebble: Boolean get() = !chainsComplete && choice.pick.isMe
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
        sharing: SharingChoiceFactory,
        private val keptForms: KeptForms,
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

        private val formId: String =
            savedState.get<String>(KEY_FORM) ?: UUID.randomUUID().toString().also { savedState[KEY_FORM] = it }

        /** The system's copy of this form is older than its save: the draft in it is a moment already kept. */
        private var isAlreadyKept: Boolean = keptForms.isKept(formId).also { if (it) forgetDraft() }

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
                        isSaved = isAlreadyKept,
                    ),
            )

        /** What an earlier process sent and never saw answered. */
        private val restoredUnanswered: UnansweredSave? =
            savedState.get<String>(KEY_UNANSWERED)?.let { saved ->
                runCatchingCancellable { Json.decodeFromString<UnansweredSave>(saved) }
                    .onFailure { Log.e(TAG, "the unanswered save could not be restored", it) }
                    .getOrNull()
            }

        /**
         * This flow's one moment, saved once whatever the network does. Its memory goes to saved state as it changes,
         * a save's start included: the system copies that state when the app stops, and an answer that comes later is
         * not in the copy.
         */
        private val keep = KeepOnce(writes, reads, restoredUnanswered, ::keepUnanswered)

        /** Who the moment is for: at Me each time this ViewModel is made, and never in saved state. */
        val choice: SharingChoice = sharing.create(viewModelScope)

        /** The moment once its save was answered, and whether that save goes on to Complete. */
        private var keptId: String? = null
        private var keptThenComplete = false

        /** What the page held when it was made, to tell whether anything was written on it since. */
        private val madeWith = model.state.value.draft

        /** The pick a sharing message was about: another one takes the message away. */
        private var messagePick: Pick? = null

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
        private var persistsDraft = !isAlreadyKept

        private val _uiState =
            MutableStateFlow(
                CaptureFlowUiState(
                    flow = model.state.value,
                    snap = restoredSnap,
                    offersVoice = voiceForm.canRecord,
                    cameraAvailable = photos.isAvailable(),
                    isAlreadyKept = isAlreadyKept,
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
         * A photo from its pixels to the end of its upload. Before the coordinator has a snap for it, this and
         * [cropGate] are the only sign of it: it counts as something to keep (R2) and blocks the save like an
         * upload (iOS).
         */
        private var pickCount = 0
            set(value) {
                field = value
                publishPick()
            }

        /**
         * Which photo the flow is waiting on, from its tap until it has been handed over (#1659): a later pick
         * supersedes an earlier one, and a load that lands after a removal or a discard attaches nothing.
         */
        private val cropGate = CropPickGate()

        /** The latest photo to come, and what it was made from, which a crop starts from again. */
        private var latestGeneration = 0
        private var madeFrom: Pair<ProcessedImage, CropSource>? = null

        /** The source of the photo on the page; null when it is not the last one made, or was restored. */
        private val cropSource: CropSource?
            get() = madeFrom?.takeIf { (processed, _) -> processed === snaps.processedForRetry }?.second

        /** The latest pick's or shot's read, held so a discard can stop it. */
        private var loadJob: Job? = null

        /** The library tile's busy state: a photo being read, or made ready for its upload. */
        private val isPicking: Boolean get() = pickCount > 0 || cropGate.isLoading

        private fun publishPick() {
            _uiState.update { it.copy(isPicking = isPicking, canCrop = cropSource != null, snapBlockedMessageRes = blockedBySnap()) }
        }

        private fun restoredPath(snap: FormSnap?): String? {
            val stored = (snap as? FormSnap.Pending)?.snap?.takeIf { snaps.processedForRetry == null } ?: return null
            return userId?.let(stored::storagePrefix)
        }

        /** See [CaptureFlowState.isUntouched]. */
        internal val isPageUntouched: Boolean
            get() =
                model.state.value.isUntouched(
                    photoIsComing = isPicking || cropGate.isActive,
                    pick = choice.state.value.pick,
                    hasUnansweredSave = savedState.contains(KEY_UNANSWERED),
                )

        /**
         * The activity can go during a save while the process stays: the page made again reads the draft before the old
         * one notes its form. Found at the next press or resume, the page leaves as one that came back finished. One
         * that was changed since stays: [keep] finds the moment and adds what is new to it.
         */
        private fun leaveIfKeptMeanwhile(): Boolean {
            if (isAlreadyKept) return true
            if (!isAsMade() || !keptForms.isKept(formId)) return false
            isAlreadyKept = true
            dropShot()
            clearDraft()
            // The files are the moment's: forget them without deleting.
            snaps.reset()
            model.alreadyKept()
            _uiState.update { it.copy(isAlreadyKept = true) }
            effectsOut.emit(CaptureFlowEffect.Dismiss)
            return true
        }

        private fun isAsMade(): Boolean {
            val state = model.state.value
            return !state.isFrozen &&
                state.draft == madeWith &&
                !isPicking &&
                !cropGate.isActive &&
                (snaps.formSnap as? FormSnap.Pending)?.snap?.id == (restoredSnap as? FormSnap.Pending)?.snap?.id &&
                voiceForm.payload?.id == restoredVoice?.id &&
                choice.state.value.pick.isMe
        }

        /** What the choice has to know of the moment. */
        private fun tellChoice(flow: CaptureFlowState) =
            choice.contentChanged(flow.draft.name, flow.draft.description, hasPhoto = flow.hasSnap, hasVoice = flow.hasVoice)

        init {
            if (isAlreadyKept) {
                dropShot()
                effectsOut.emit(CaptureFlowEffect.Dismiss)
            } else {
                choice.load()
            }
            viewModelScope.launch {
                choice.state.collect { now ->
                    if (messagePick != null && now.pick != messagePick) {
                        messagePick = null
                        model.clearError()
                    }
                    _uiState.update { it.copy(choice = now) }
                }
            }
            viewModelScope.launch {
                model.state.collect { flow ->
                    tellChoice(flow)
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
                    if (persistsDraft) keepSnap(snap)
                    _uiState.update {
                        it.copy(
                            snap = snap,
                            photo = snaps.processedForRetry?.original,
                            photoPath = restoredPath(snap),
                            canCrop = cropSource != null,
                            snapBlockedMessageRes = blockedBySnap(),
                        )
                    }
                }
            }
            restoredVoice?.let(voiceForm::restoreUploaded)
            viewModelScope.launch {
                voiceForm.voice.collect { voice ->
                    // As for the photo: the screen keeps what it showed through the exit animation.
                    if (model.state.value.isSaved) return@collect
                    model.hasVoice = voice != null
                    if (persistsDraft) keepVoice(voice)
                    _uiState.update { it.copy(voice = voice, voiceBlockedMessageRes = voiceForm.block?.messageRes) }
                }
            }
        }

        private fun keepUnanswered(save: UnansweredSave?) {
            if (persistsDraft && save != null) {
                savedState[KEY_UNANSWERED] = Json.encodeToString(save)
            } else {
                savedState.remove<String>(KEY_UNANSWERED)
            }
        }

        private fun keepSnap(snap: FormSnap?) {
            savedState[KEY_SNAP_ID] = (snap as? FormSnap.Pending)?.snap?.takeIf { it.state == UPLOADED }?.id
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
                    offersVoice = voiceForm.canRecord,
                )
            }
        }

        /** A library pick: it goes on the page and up as it is. A crop is asked for on the photo (F3). */
        fun onPhotoPicked(uri: Uri) {
            if (model.isFrozen) return
            // The EXIF date is read before the decode, which writes no metadata (M58 D7).
            bringPhoto { media.cropSource(uri) }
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
            bringPhoto(cleanup = { photos.delete(shot) }) { photos.cropSource(shot).copy(captureDate = shutter) }
        }

        /** Back in front with a shot that never got its answer: it is dropped, so the camera is never locked out. */
        fun onResumed() {
            if (savedState.contains(KEY_SHOT)) Log.w(TAG, "a camera shot came back without a result; dropped")
            dropShot()
            if (leaveIfKeptMeanwhile()) return
            // Back from the invite screen, a first connection may be there.
            val now = choice.state.value
            if (now.hasNoConnection || now.people == PeoplePhase.FAILED) choice.load()
        }

        private fun dropShot() {
            savedState.get<String>(KEY_SHOT)?.let(photos::delete)
            savedState.remove<String>(KEY_SHOT)
        }

        /**
         * A pick or a shot: counts as coming from now, reads its bytes with [load], and goes on the page only if
         * nothing superseded or removed it meanwhile. One that cannot be read leaves the photo that was there, and
         * releases the gate, so the same one can be picked again. [cleanup] always runs once the bytes are read: the
         * camera's file is no longer needed then.
         */
        private fun bringPhoto(
            cleanup: () -> Unit = {},
            load: suspend () -> CropSource,
        ) {
            if (userId == null) {
                Log.e(TAG, "photo pick dropped: no current user")
                showPhotoError(R.string.record_signed_out_error)
                cleanup()
                return
            }
            showPhotoError(null)
            val token = cropGate.begin()
            publishPick()
            // A later pick supersedes this one's read: its result would be dropped anyway.
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                    try {
                        val source =
                            runCatchingCancellable { load() }
                                .onFailure { Log.e(TAG, "photo could not be read", it) }
                                .getOrNull()
                        val current = cropGate.finishLoading(token, opened = source != null)
                        when {
                            !current -> Log.i(TAG, "photo dropped: superseded or removed while loading")
                            source == null -> showPhotoError(R.string.photo_unreadable)
                            // The date was read before the decode, which keeps no metadata (M58 D7).
                            else ->
                                attachPhoto(source, token, onReady = { model.applyCaptureDate(source.captureDate) }) {
                                    media.processWhole(source)
                                }
                        }
                        publishPick()
                    } finally {
                        cleanup()
                    }
                }
        }

        private fun showPhotoError(
            @StringRes messageRes: Int?,
        ) = _uiState.update { it.copy(photoErrorRes = messageRes) }

        /** "Crop" on the photo: the editor opens on the pick itself, so a second crop can take back what the first cut. */
        fun onCropRequested() {
            if (model.isFrozen || cropGate.isActive || _uiState.value.cropping != null) return
            val source = cropSource ?: return
            val token = cropGate.begin()
            cropGate.finishLoading(token, opened = true)
            _uiState.update { it.copy(cropping = CropSession(source, token)) }
            publishPick()
        }

        /** Cancel in the editor, or back: the photo stays as it was. */
        fun onCropCancelled() {
            val session = _uiState.value.cropping ?: return
            cropGate.release(session.token)
            _uiState.update { it.copy(cropping = null) }
            publishPick()
        }

        /**
         * Done in the editor: what the window shows becomes a photo of its own, with a new id. The session's token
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
            attachPhoto(session.source, session.token) { media.processCropped(session.source, geometry) }
        }

        /**
         * One photo made from [source]: [prepare] processes it, and only once it has bytes does it cancel the pick
         * before it and [SnapUploadCoordinator.attach] it, which deletes the photo it replaces. A photo that cannot be
         * processed therefore leaves the photo that was there exactly as it was, uploading or not. ATOMIC, so a job
         * cancelled before it starts still reaches its `finally` and releases its gate [token]. [onReady] runs as the photo
         * goes on the page: one that never does gives nothing to the moment.
         */
        private fun attachPhoto(
            source: CropSource,
            token: Long,
            onReady: () -> Unit = {},
            prepare: suspend () -> ProcessedImage,
        ) {
            val id =
                userId ?: run {
                    Log.e(TAG, "photo dropped: no current user")
                    showPhotoError(R.string.record_signed_out_error)
                    cropGate.release(token)
                    publishPick()
                    return
                }
            val previous = photoJob
            // At the tap: a pick that is read more slowly than a later one never lands over it.
            val generation = snaps.nextPickGeneration().also { latestGeneration = it }
            pickCount += 1
            photoJob =
                viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                    try {
                        runCatchingCancellable {
                            val processed = prepare()
                            previous?.cancelAndJoin()
                            if (generation == latestGeneration) {
                                madeFrom = processed to source
                                onReady()
                            }
                            snaps.attach(processed, id, generation)
                        }.onFailure {
                            Log.e(TAG, "photo processing failed", it)
                            if (generation == latestGeneration) showPhotoError(R.string.photo_unreadable)
                        }
                    } finally {
                        pickCount -= 1
                        cropGate.release(token)
                        publishPick()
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
            val id = userId ?: return showPhotoError(R.string.record_signed_out_error)
            photoJob = viewModelScope.launch { snaps.retryCurrent(id) }
        }

        /** The cross on the photo. The date it gave stays: only the credit goes. */
        fun onRemovePhoto() {
            if (model.isFrozen) return
            val id = userId ?: return showPhotoError(R.string.record_signed_out_error)
            // Whatever is still on its way for this photo goes with it: a read, a crop, an upload.
            loadJob?.cancel()
            cropGate.clear()
            latestGeneration = snaps.nextPickGeneration()
            madeFrom = null
            val running = photoJob
            _uiState.update { it.copy(cropping = null, photoErrorRes = null) }
            // Now, and not when the collector runs: the app may be stopped before it does.
            if (persistsDraft) savedState[KEY_SNAP_ID] = null
            model.applyCaptureDate(null)
            viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
                withContext(NonCancellable) { snaps.removePending(id) }
            }
            // After the removal, so the upload it stops finds its photo gone and deletes its files.
            running?.cancel()
            publishPick()
        }

        /** The one button: keep the moment, then show it to who it names. Once it is kept, only the second half is left. */
        fun save(thenComplete: Boolean) {
            if (voiceForm.isSheetOpen || leaveIfKeptMeanwhile()) return
            // The way to a pebble that names nobody shows nobody the moment, whatever the screen still draws.
            if (thenComplete && !_uiState.value.chainsComplete && !choice.state.value.pick.isMe) return
            if (model.state.value.isKept) {
                shareKept(thenComplete)
                return
            }
            if (model.isFrozen) return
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
            tellChoice(model.state.value)
            if (!choice.state.value.isReady || !choice.hold()) return
            val draft = model.draft
            val snap = snaps.pendingSnapForPayload()?.let { PebbleSnapPayload(it.id, it.storagePrefix(id), 0) }
            val voice = voiceForm.payload
            model.beginSave(thenComplete)
            snaps.beginCommit()
            voiceForm.beginCommit()
            // The photo and the voice stay in saved state until the answer, under the ids the save sends: a draft
            // restored without them would find the moment by [keep]'s memory and take them off. Written here because
            // the collectors above may still be a beat behind an upload that just landed.
            keepSnap(snaps.formSnap)
            keepVoice(voiceForm.voice.value)
            // ATOMIC: a screen gone before this starts must not leave the photo and the voice locked in a save.
            viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                // Popping the entry must not abort a write the server may have accepted (#852).
                withContext(NonCancellable) {
                    runCatchingCancellable {
                        keep.save(MomentSavePayload.capture(draft.name, draft.description, draft.happenedAt, snap, voice))
                    }.fold(
                        onSuccess = { momentId ->
                            // The moment exists. Before anything else leaves: a form that comes back from here on is
                            // a finished one, whichever copy of its state the system took.
                            keptForms.note(formId)
                            clearDraft()
                            // The files now belong to the moment.
                            snaps.markCommitted()
                            keptId = momentId
                            keptThenComplete = thenComplete
                            model.kept()
                            // Path shows the moment's week when it is next on screen (R14).
                            focusRequests.request(momentId)
                            share(momentId, thenComplete)
                        },
                        onFailure = {
                            val error = it.toDataError()
                            Log.e(TAG, "save_moment failed", it)
                            // Files stay for the retry; discarding is the cleanup (A-3). The form is open again.
                            snaps.abortCommit()
                            voiceForm.abortCommit(error)
                            choice.release()
                            model.fail(momentKeepErrorRes(it))
                        },
                    )
                }
            }
        }

        /** The press after someone picked left: the moment is not saved again. */
        private fun shareKept(thenComplete: Boolean) {
            val state = _uiState.value
            val id = keptId ?: return
            if (state.flow.isSaved || model.state.value.isSaving || state.unshared != null) return
            if (!choice.state.value.isReady || !choice.hold()) return
            keptThenComplete = thenComplete
            messagePick = null
            model.beginSave(thenComplete)
            viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                withContext(NonCancellable) { share(id, thenComplete) }
            }
        }

        /** Shows the kept moment, then leaves; a share that did not go through keeps the page and says so. */
        private suspend fun share(
            momentId: String,
            thenComplete: Boolean,
        ) {
            val outcome =
                try {
                    choice.share(momentId)
                } catch (e: CancellationException) {
                    // The screen went while the share was on its way; it was sent, and nothing is left to show it on.
                    Log.i(TAG, "the screen went before its share was answered", e)
                    voiceForm.completeCommit()
                    return
                }
            when (outcome) {
                ShareOutcome.Shared -> finish(momentId, thenComplete)
                ShareOutcome.Refused, ShareOutcome.Unchecked -> {
                    _uiState.update { it.copy(unshared = Unshared(isUnchecked = outcome == ShareOutcome.Unchecked)) }
                    model.waitForSharing(null)
                }
                ShareOutcome.PersonGone -> askAgain()
            }
        }

        /** Someone picked is gone: the page says so, and its button names who is left. */
        private fun askAgain() {
            val pick = choice.state.value.pick
            messagePick = pick
            _uiState.update { it.copy(unshared = null) }
            model.waitForSharing(if (pick.isMe) R.string.sharing_stays_with_you else R.string.sharing_someone_gone)
        }

        /**
         * Shows the moment to who the line over the button names. When that line cannot name them, this tap only reads the
         * people, and the next one shares.
         */
        fun onRetryShare() {
            val unshared = _uiState.value.unshared ?: return
            val id = keptId ?: return
            if (unshared.isUnchecked || unshared.isSending) return
            if (choice.state.value.mustReadPeople) {
                _uiState.update { it.copy(unshared = unshared.copy(isSending = true)) }
                viewModelScope.launch {
                    choice.readPeople()
                    if (choice.state.value.pick.isMe) askAgain() else _uiState.update { it.copy(unshared = unshared) }
                }
                return
            }
            if (!choice.hold()) return
            _uiState.update { it.copy(unshared = unshared.copy(isSending = true)) }
            viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                withContext(NonCancellable) { share(id, keptThenComplete) }
            }
        }

        /** The moment stays seen by who the server says, and the screen goes where the save was taking it. */
        fun onLeaveUnshared() {
            val unshared = _uiState.value.unshared ?: return
            val id = keptId ?: return
            if (!unshared.isSending) leaveKept(id, keptThenComplete)
        }

        /** UNDISPATCHED: a second tap finds the screen already leaving. */
        private fun leaveKept(
            momentId: String,
            thenComplete: Boolean,
        ) {
            viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
                withContext(NonCancellable) { finish(momentId, thenComplete) }
            }
        }

        /** Nothing left to do for the moment: the screen leaves. */
        private suspend fun finish(
            momentId: String,
            thenComplete: Boolean,
        ) {
            _uiState.update { it.copy(unshared = null) }
            model.saved()
            // The files are the moment's: forget them without deleting.
            snaps.reset()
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
         * with the bar's own button, who will see the moment included (when that one can be pressed),
         * Discard and Keep going.
         */
        fun onCloseRequested() {
            val state = model.state.value
            // A kept moment waiting only for its sharing: leaving loses nothing.
            keptId?.let { id ->
                if (!state.isSaving && !state.isSaved && _uiState.value.unshared == null) leaveKept(id, thenComplete = false)
                return
            }
            if (state.isFrozen) return
            if (state.hasInput || isPicking || cropGate.isActive) {
                tellChoice(state)
                // Now, and not when the collectors run: the dialog's button names what is picked.
                _uiState.update { it.copy(flow = state, choice = choice.state.value, isCloseConfirmPresented = true) }
            } else {
                discardAndClose()
            }
        }

        fun onKeepGoing() {
            _uiState.update { it.copy(isCloseConfirmPresented = false) }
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
            // A photo still loading or open in the editor attaches nothing once the flow is gone.
            cropGate.clear()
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
            forgetDraft()
        }

        private fun forgetDraft() =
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

        /** Back walks the steps; on the first one reachable it is ✕ (R2). */
        fun onSystemBack() {
            when {
                _uiState.value.cropping != null -> onCropCancelled()
                keptId != null -> onCloseRequested()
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
