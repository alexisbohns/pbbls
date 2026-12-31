package app.pbbls.android.features.path

import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.R
import app.pbbls.android.core.common.UiEffects
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.KarmaNotificationService
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.ProfileServicing
import app.pbbls.android.core.data.SnapUploadCoordinator
import app.pbbls.android.core.data.SnapWriteRepositing
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.isRefusal
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.toDataError
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.PebbleDraft
import app.pbbls.android.core.model.PebbleSnapPayload
import app.pbbls.android.core.ui.momentKeepErrorRes
import app.pbbls.android.features.path.crop.CropPickGate
import app.pbbls.android.features.path.crop.CropSession
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import app.pbbls.android.features.path.sharing.PhotoAnswer
import app.pbbls.android.features.path.sharing.readUsualPhotoAnswer
import app.pbbls.android.features.path.sharing.remember
import app.pbbls.android.features.path.voice.VoiceFormController
import app.pbbls.android.features.path.voice.VoiceFormControllerFactory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.temporal.ChronoUnit
import javax.inject.Inject

private const val TAG = "edit-moment"

sealed interface EditMomentUiState {
    data object Loading : EditMomentUiState

    data object Error : EditMomentUiState

    data class Content(
        /** Only when, name and description are read here; the pebble half is Edit pebble's. */
        val draft: PebbleDraft,
        val snap: FormSnap? = null,
        val voice: FormVoice? = null,
        /** False on a device without a microphone. */
        val offersVoice: Boolean = false,
        val isSaving: Boolean = false,
        @StringRes val saveErrorRes: Int? = null,
        /** How many saves failed: one that fails like the last is said again. */
        val saveFailures: Int = 0,
        /** The photo open in the crop editor (#1659), drawn over the form; null when the editor is closed. */
        val cropping: CropSession? = null,
        /** Who else sees this moment, for the photo's question to name; null when nobody does, or nobody can say. */
        val audience: MomentSharing? = null,
        /** The caller's connections, for their names. */
        val connections: List<Connection> = emptyList(),
        /** "Share the photo too", asked for a new photo on such a moment: a changed photo is private until they say. */
        val photoAnswer: PhotoAnswer = PhotoAnswer(),
        /** The moment is saved and its new photo could not be shared: Try again or Not now. */
        val photoShareFailed: Boolean = false,
        /** The moment is saved and is seen by more people than the question named: it is asked again, for [audience]. */
        val asksPhotoAgain: Boolean = false,
        /** A save got no answer: the moment may hold what it sent, whatever the later ones were told. */
        val isUnsure: Boolean = false,
        /** Leaving would lose a change, or was not told whether one is saved. */
        val asksToLeave: Boolean = false,
    ) : EditMomentUiState {
        val asksPhoto: Boolean get() = audience != null && snap is FormSnap.Pending

        /** A name, a photo or a voice (D3); the screen shows `edit_moment_needs_content` while false (R6). */
        val hasContent: Boolean by lazy { draft.name.isNotBlank() || snap != null || voice != null }
        val canSave: Boolean by lazy { !isSaving && hasContent && (!asksPhoto || photoAnswer.value != null) }
    }
}

private fun EditMomentUiState.Content.refused(
    @StringRes messageRes: Int,
) = copy(saveErrorRes = messageRes, saveFailures = saveFailures + 1)

/** A minute is all its picker shows, and spaces at the ends are not kept anyway. */
private fun PebbleDraft.differsFrom(moment: MomentDetail): Boolean {
    val saved = PebbleDraft.from(moment)

    fun PebbleDraft.minute() = happenedAt.toInstant().truncatedTo(ChronoUnit.MINUTES)
    return name.trim() != saved.name.trim() || description.trim() != saved.description.trim() || minute() != saved.minute()
}

sealed interface EditMomentEffect {
    data object Saved : EditMomentEffect

    data object Dismissed : EditMomentEffect
}

/** Edit moment (R5): when, name, description, photo and voice, written with `save_moment` and nothing else. */
@HiltViewModel
class EditMomentViewModel
    @Inject
    constructor(
        private val moments: MomentReadServicing,
        private val writes: MomentWriteServicing,
        private val supabase: SupabaseServicing,
        private val snapFiles: SnapWriteRepositing,
        private val media: ComposerMedia,
        private val profiles: ProfileServicing,
        private val haptics: HapticsPreference,
        private val karma: KarmaNotificationService,
        voices: VoiceFormControllerFactory,
        private val audiences: AudienceKnowledge,
        private val connectionsService: ConnectionsServicing,
    ) : ViewModel() {
        private val effectsOut = UiEffects<EditMomentEffect>(viewModelScope)
        val effects: Flow<EditMomentEffect> = effectsOut.flow

        /** Pebbles' haptics switch (#1242 D23), for the form's pickers: asked at each buzz, so Settings applies at once. */
        val hapticsOn: Boolean get() = haptics.isOn

        private val snaps = SnapUploadCoordinator(repo = snapFiles)
        private val _uiState = MutableStateFlow<EditMomentUiState>(EditMomentUiState.Loading)
        val uiState: StateFlow<EditMomentUiState> = _uiState.asStateFlow()

        private var loadedMomentId: String? = null

        /** What the edit started from. */
        private var loaded: MomentDetail? = null
        private var detachedSnap: FormSnap.Existing? = null

        /** The error on the page is a Retry's, not a save's. */
        private var isRetryRefused = false

        /**
         * The pebble whose karma a save may announce: words or a voice added later earn 1 (#1944). Null without a
         * pebble, and on a high-distress one: the server still pays it, the app stays quiet.
         */
        private var karmaPebbleId: String? = null

        /**
         * Which pick the form is waiting on, from its tap until Done has handed it to the coordinator (#1659):
         * Save waits meanwhile, a later pick supersedes an earlier one, and a read that lands after Cancel or a
         * dismissal opens nothing.
         */
        private val cropGate = CropPickGate()

        /** The latest pick's read, held so a dismissal can stop it. */
        private var loadJob: Job? = null

        private val userId: String?
            get() = supabase.session?.user?.id

        private val content: EditMomentUiState.Content?
            get() = _uiState.value as? EditMomentUiState.Content

        /** The moment's voice: the saved one, or the take that replaces it at the save. */
        val voiceForm: VoiceFormController =
            voices.create(
                scope = viewModelScope,
                userId = { userId },
                isFrozen = { content?.isSaving != false },
                onRetryRefused = ::refuseRetry,
            )

        init {
            viewModelScope.launch {
                voiceForm.voice.collect { voice ->
                    updateContent { it.copy(voice = voice) }
                    endRefusedRetry()
                    endWaits()
                }
            }
            viewModelScope.launch {
                snapshotFlow { snaps.formSnap }.collect { snap ->
                    updateContent { it.copy(snap = snap) }
                    endRefusedRetry()
                    endWaits()
                    readUsualAnswer()
                }
            }
        }

        /** What a save would wait for: a photo or a voice on its way, or one that failed. */
        @get:StringRes
        private val waitingFor: Int?
            get() =
                when {
                    snaps.isUploading || cropGate.isActive -> R.string.pebble_save_error_photo_uploading
                    snaps.hasFailed -> R.string.pebble_save_error_photo_failed
                    else -> voiceForm.block?.messageRes
                }

        /** What a save was told to wait for goes with the wait; a save's own answer stays. */
        private fun endWaits() {
            val stillWaits = waitingFor
            updateContent { if (it.saveErrorRes in SAVE_WAITS && it.saveErrorRes != stillWaits) it.copy(saveErrorRes = null) else it }
        }

        /** Guarded: a rotation re-runs the screen's `LaunchedEffect` and must not discard edits. */
        fun start(momentId: String) {
            if (loadedMomentId == momentId) return
            loadedMomentId = momentId
            snaps.reset()
            load(momentId)
        }

        fun retry() = loadedMomentId?.let { load(it) }

        private fun load(momentId: String) {
            _uiState.value = EditMomentUiState.Loading
            viewModelScope.launch {
                runCatchingCancellable { audiences.read(momentId, isAsked = false) { moments.loadMoment(momentId) } }
                    .fold(
                        onSuccess = { detail ->
                            // At most one photo (M42 D1).
                            val existing = detail.sortedSnaps.firstOrNull()?.let { FormSnap.Existing(it.id, it.storagePath) }
                            loaded = detail
                            snaps.seedExisting(existing)
                            voiceForm.seedExisting(detail.voice)
                            karmaPebbleId = detail.pebble?.takeUnless { it.valence.quietSuccess }?.id
                            _uiState.value =
                                EditMomentUiState.Content(
                                    draft = PebbleDraft.from(detail),
                                    snap = existing,
                                    voice = voiceForm.voice.value,
                                    offersVoice = voiceForm.canRecord,
                                    audience = audiences.of(momentId)?.takeIf { it.isShared },
                                )
                        },
                        onFailure = {
                            logFailure(TAG, "edit moment load failed", it)
                            _uiState.value = EditMomentUiState.Error
                        },
                    )
            }
        }

        private var usualRead: Job? = null

        /** Once, the first time the question shows. */
        private fun readUsualAnswer() {
            if (content?.asksPhoto != true || usualRead != null) return
            usualRead =
                viewModelScope.launch {
                    launch { readNames() }
                    val usual = profiles.readUsualPhotoAnswer()
                    updateContent { it.copy(photoAnswer = it.photoAnswer.copy(usual = usual)) }
                }
        }

        /** Without them the people are counted. */
        private suspend fun readNames() {
            runCatchingCancellable { connectionsService.list() }
                .onSuccess { people -> updateContent { it.copy(connections = people) } }
                .onFailure { logFailure(TAG, "names for the photo's question failed", it, Log.WARN) }
        }

        fun onPhotoAnswer(share: Boolean) {
            if (isSaving) return
            updateContent { it.copy(photoAnswer = it.photoAnswer.copy(picked = share)) }
        }

        /**
         * True while a save is in flight. The form holds still until it lands: the
         * payload is already sent, and a photo change now would delete files the
         * server row may point to.
         */
        private val isSaving: Boolean
            get() = content?.isSaving == true

        /** The name is clamped only when it is the field being edited: a longer legacy name survives a date change. */
        fun onDraftChange(draft: PebbleDraft) {
            if (isSaving) return
            updateContent {
                val name = if (draft.name == it.draft.name) draft.name else draft.name.take(NAME_LIMIT)
                it.copy(draft = draft.copy(name = name), saveErrorRes = null)
            }
        }

        /** A pick: read for the crop editor, which opens once the bytes are in (#1659). */
        fun onPhotoPicked(uri: Uri) {
            if (isSaving || userId == null) return
            val token = cropGate.begin()
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    val source =
                        runCatchingCancellable { media.cropSource(uri) }
                            .onFailure { Log.e(TAG, "photo could not be read for the crop editor", it) }
                            .getOrNull()
                    if (!cropGate.finishLoading(token, opened = source != null)) {
                        Log.i(TAG, "crop load dropped: superseded or closed while loading")
                        return@launch
                    }
                    if (source != null) updateContent { it.copy(cropping = CropSession(source, token)) }
                    endWaits()
                }
        }

        /** Cancel in the editor, or back: nothing is attached. */
        fun onCropCancelled() {
            val session = content?.cropping ?: return
            cropGate.release(session.token)
            updateContent { it.copy(cropping = null) }
            endWaits()
        }

        /**
         * Done in the editor: what the window shows is rendered, processed and attached. The token is held until
         * the coordinator has it, so Save keeps waiting through that gap.
         */
        fun onCropDone() {
            val session = content?.cropping ?: return
            updateContent { it.copy(cropping = null) }
            val id = userId
            if (isSaving || id == null) {
                cropGate.release(session.token)
                return
            }
            val geometry = session.state.geometry.normalized()
            // At Done, so a slower earlier photo never lands over a later one.
            val generation = snaps.nextPickGeneration()
            viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                try {
                    runCatchingCancellable { snaps.attach(media.processCropped(session.source, geometry), id, generation) }
                        .onFailure { Log.e(TAG, "cropped photo processing failed", it) }
                } finally {
                    cropGate.release(session.token)
                    endWaits()
                }
            }
        }

        fun onRetryPhoto() {
            val id = userId
            viewModelScope.launch {
                if (id == null || !snaps.retryCurrent(id)) refuseRetry()
            }
        }

        /** Only the account that took the photo or the voice sends it. */
        private fun refuseRetry() {
            isRetryRefused = true
            updateContent { it.refused(R.string.record_signed_out_error) }
        }

        /** The photo or the voice went, or is on its way at last: the line leaves with it, and a save's own answer stays. */
        private fun endRefusedRetry() {
            if (!isRetryRefused) return
            isRetryRefused = false
            updateContent { if (it.saveErrorRes == R.string.record_signed_out_error) it.copy(saveErrorRes = null) else it }
        }

        fun onRemovePhoto() {
            if (isSaving) return
            val id = userId ?: return
            viewModelScope.launch { snaps.removePending(id) }
        }

        /** Detaches only; the save removes the row and then the files (R6). */
        fun onRemoveExistingSnap() {
            if (isSaving) return
            detachedSnap = snaps.detachExisting() ?: detachedSnap
            updateContent { it.copy(snap = snaps.formSnap) }
        }

        /** Back: the editor's Cancel while it is open, else the form's. */
        fun onSystemBack() {
            if (content?.cropping != null) onCropCancelled() else cancel()
        }

        /** Leaves, or asks first when a change would be lost or a save got no answer. */
        fun cancel() {
            val state = content
            when {
                state == null -> dismiss()
                state.isSaving -> Unit
                state.isUnsure || isChanged(state) -> updateContent { it.copy(asksToLeave = true) }
                else -> dismiss()
            }
        }

        /** A photo or a voice still on its way in counts: it would be lost too. */
        private fun isChanged(state: EditMomentUiState.Content): Boolean {
            val loaded = loaded ?: return false
            return state.draft.differsFrom(loaded) ||
                cropGate.isActive ||
                (snaps.formSnap as? FormSnap.Existing)?.id != loaded.sortedSnaps.firstOrNull()?.id ||
                snaps.formSnap is FormSnap.Pending ||
                voiceForm.isTaking ||
                voiceForm.voice.value != loaded.voice?.let(FormVoice::Existing)
        }

        fun keepEditing() = updateContent { it.copy(asksToLeave = false) }

        fun dismiss() {
            if (content?.isSaving == true) return
            // A photo still loading or open in the editor opens nothing once the form is gone.
            cropGate.clear()
            loadJob?.cancel()
            updateContent { it.copy(cropping = null, asksToLeave = false) }
            voiceForm.cancel()
            val id = userId
            viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                // The screen closes at once: the cleanup reads whether the moment uses the photo, and outlives it.
                effectsOut.emit(EditMomentEffect.Dismissed)
                withContext(NonCancellable) { id?.let { snaps.cancelAndCleanup(it) } }
            }
        }

        fun save() {
            val state = content ?: return
            if (!state.canSave || voiceForm.isSheetOpen) return
            waitingFor?.let { messageRes ->
                updateContent { it.refused(messageRes) }
                return
            }
            val momentId = loadedMomentId ?: return
            val id = userId
            // The whole set: existing echoed, a fresh upload as its pair, [] when removed.
            val snapPayload =
                when (val formSnap = snaps.formSnap) {
                    is FormSnap.Existing -> listOf(PebbleSnapPayload(formSnap.id, formSnap.storagePath, 0))
                    is FormSnap.Pending ->
                        snaps.pendingSnapForPayload()?.let { snap ->
                            id?.let { listOf(PebbleSnapPayload(snap.id, snap.storagePrefix(it), 0)) }
                        } ?: emptyList()
                    null -> emptyList()
                }
            // Captured with the payload: only the files this save drops are deleted after it.
            val dropped = detachedSnap
            // Neither key for an untouched voice: the server leaves it alone.
            val voice = voiceForm.payload
            val removesVoice = voiceForm.removesExisting
            updateContent { it.copy(isSaving = true, saveErrorRes = null) }
            // From here a pick still being read lands nowhere, and the attached photo is the one this save sends.
            snaps.beginCommit()
            voiceForm.beginCommit()
            // ATOMIC: a screen gone before this starts must not leave the photo and the voice locked in a save.
            viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                // Popping the entry must not abort a write the server may have accepted (#852).
                withContext(NonCancellable) {
                    val karmaBefore = karmaPebbleId?.let { writes.karmaTotal(it) }
                    runCatchingCancellable {
                        writes.saveMoment(
                            MomentSavePayload.edit(
                                momentId,
                                state.draft.name,
                                state.draft.description,
                                state.draft.happenedAt,
                                snapPayload,
                                voice,
                                removesVoice,
                            ),
                        )
                    }.fold(
                        onSuccess = {
                            snaps.markCommitted()
                            if (detachedSnap == dropped) detachedSnap = null
                            if (state.asksPhoto) {
                                sharePhotoThenClose(momentId, state.photoAnswer, isAsked = false)
                            } else {
                                effectsOut.emit(EditMomentEffect.Saved)
                            }
                            announceKarma(karmaBefore)
                            // Best-effort, after the pop: the row is gone, the orphan sweep is the backstop.
                            dropped?.let { snapFiles.deleteFiles(storagePrefix = it.storagePath) }
                            voiceForm.completeCommit()
                        },
                        onFailure = { failure ->
                            val error = failure.toDataError()
                            logFailure(TAG, "save_moment failed", failure)
                            // Uploaded files stay for the retry; dismiss is the cleanup (A-3).
                            snaps.abortCommit()
                            voiceForm.abortCommit(error)
                            updateContent {
                                it.copy(
                                    isSaving = false,
                                    saveErrorRes = momentKeepErrorRes(failure),
                                    saveFailures = it.saveFailures + 1,
                                    isUnsure = it.isUnsure || !failure.isRefusal(),
                                )
                            }
                        },
                    )
                }
            }
        }

        /** A gain only, as Edit pebble does; after the pop, so its read never holds the form open. */
        private suspend fun announceKarma(before: Int?) {
            val pebbleId = karmaPebbleId ?: return
            val after = writes.karmaTotal(pebbleId)
            if (before != null && after != null && after > before) {
                karma.notifyEarned(after - before, KarmaReason.PEBBLE_ENRICHED)
            }
        }

        /**
         * After a save that changed the photo of a shared moment. The server made the photo private; a yes opens it again,
         * for those the question named and nobody else: who sees the moment is read afresh, so whoever was taken off
         * elsewhere meanwhile stays off, and with anyone more the question is asked again. When nobody can say, nothing is
         * shared.
         *
         * @param isAsked the person pressed for this one, see [AudienceKnowledge.read].
         */
        private suspend fun sharePhotoThenClose(
            momentId: String,
            answer: PhotoAnswer,
            isAsked: Boolean,
        ) {
            if (answer.value == true) {
                val named = content?.audience ?: return
                val shared =
                    runCatchingCancellable {
                        audiences.read(momentId, isAsked) { moments.loadMoment(momentId) }
                        val now = checkNotNull(audiences.of(momentId)) { "who sees the moment is not known" }
                        if (!now.reachesNoMoreThan(named)) {
                            updateContent { it.copy(audience = now, asksPhotoAgain = true) }
                            if (!content.names(now)) readNames()
                            return
                        }
                        if (now.isShared) {
                            val withPhoto = MomentSharing.of(now.level, now.connectionIds, photosShared = true)
                            audiences.send(momentId, withPhoto) { writes.setAudience(momentId, withPhoto) }
                        }
                    }
                shared.onFailure {
                    logFailure(TAG, "sharing the new photo failed", it)
                    updateContent { state -> state.copy(photoShareFailed = true) }
                    return
                }
            }
            profiles.remember(answer)
            effectsOut.emit(EditMomentEffect.Saved)
        }

        private fun EditMomentUiState.Content?.names(sharing: MomentSharing): Boolean =
            this != null && connections.map { it.connectionId }.containsAll(sharing.connectionIds)

        /** The form stays held: its save has landed, only the photo's sharing is tried again. */
        fun retryPhotoShare() {
            if (content?.photoShareFailed == true) sharePhotoAgain()
        }

        /** The question asked again: Yes shows the photo to those it names now, No leaves it private. */
        fun answerPhotoAgain(share: Boolean) {
            if (content?.asksPhotoAgain != true) return
            if (share) sharePhotoAgain() else leaveWithPhotoPrivate()
        }

        private fun sharePhotoAgain() {
            val state = content ?: return
            val momentId = loadedMomentId ?: return
            updateContent { it.copy(photoShareFailed = false, asksPhotoAgain = false) }
            viewModelScope.launch { withContext(NonCancellable) { sharePhotoThenClose(momentId, state.photoAnswer, isAsked = true) } }
        }

        fun skipPhotoShare() {
            if (content?.photoShareFailed == true) leaveWithPhotoPrivate()
        }

        private fun leaveWithPhotoPrivate() {
            updateContent { it.copy(photoShareFailed = false, asksPhotoAgain = false) }
            effectsOut.emit(EditMomentEffect.Saved)
        }

        /** No draft is kept here, so a take not saved goes with the screen, however it goes. */
        override fun onCleared() {
            voiceForm.cancel()
            voiceForm.release()
        }

        private inline fun updateContent(crossinline block: (EditMomentUiState.Content) -> EditMomentUiState.Content) =
            _uiState.update { if (it is EditMomentUiState.Content) block(it) else it }

        private companion object {
            /** The same front-end clamp as Capture (M58 D3). */
            const val NAME_LIMIT = 40
        }
    }
