package app.pbbls.android.core.data.voice

import android.util.Log
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.model.AttachedVoice
import app.pbbls.android.core.model.FormVoice
import app.pbbls.android.core.model.RecordedVoice
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.model.VoiceSavePayload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "voice-coordinator"

/**
 * Single source of truth for the voice attached to an in-progress moment form: [formVoice] and every transition
 * (record, upload, retry, replace, remove, cancel). Ports iOS `VoiceUploadCoordinator`, with
 * `SnapUploadCoordinator`'s commit lock on top, so a save sends exactly what it read.
 *
 * Storage deletes happen in exactly two situations: a pending take the user discarded or replaced, and, after the
 * save that dropped their row, the files of saved voices the form detached. A saved voice's file is never deleted
 * before that save, because until then the moment still references it. So a replaced voice whose save then fails is
 * still in Storage and still referenced.
 *
 * A save can go through and its answer be lost: the form still holds the take as pending, and the moment has it. So a
 * pending take's file only ever goes through [VoiceRepositing.discardUnused], which asks first; the bucket refuses the
 * delete too while a voice note names the file (migration 20261208022744).
 *
 * Both scopes must dispatch on the main thread: state and the bookkeeping lists are plain fields. [scope] runs the
 * uploads and goes with the form; [cleanupScope] (the application scope) runs every deletion that must survive it,
 * which is why none of them is lost when the screen goes while a take is uploading.
 *
 * The local recording is kept for the whole life of a pending voice so it can play without a download. It is
 * deleted when the voice is removed, replaced or cancelled, and by [completeCommit] once the save succeeded.
 *
 * After a save succeeds the form calls [completeCommit]; after one fails, [abortCommit].
 */
class VoiceUploadCoordinator(
    private val repo: VoiceRepositing,
    private val scope: CoroutineScope,
    private val cleanupScope: CoroutineScope,
    private val retryDelayMillis: Long = 2_000L,
) {
    private val state = MutableStateFlow<FormVoice?>(null)

    val formVoice: StateFlow<FormVoice?> = state.asStateFlow()

    /** Where the form stands: open to changes, or inside a save that has read it. */
    private enum class Lifecycle { OPEN, COMMITTING }

    private var lifecycle = Lifecycle.OPEN

    /** The account the pending voice was attached for: its file is in that folder, and nobody else sends it. */
    private var owner: String? = null

    /** The uploaded voice a save sent: no cleanup ever deletes it. Null when the save began with none uploaded. */
    private var committedVoiceId: String? = null

    /** Storage paths of saved voices the form removed or replaced; their file goes in [completeCommit]. */
    private val detachedPaths = mutableListOf<String>()

    /** Recordings of voices the save turned into saved ones, kept for playback until [completeCommit] discards them. */
    private val retainedLocalFiles = mutableListOf<File>()

    private val isCommitLocked: Boolean get() = lifecycle == Lifecycle.COMMITTING

    // ---- Derived state ----

    /** True while the pending voice is uploading. */
    val isUploading: Boolean get() = pendingState() == AttachedVoice.UploadState.UPLOADING

    /** True when the pending voice's last upload attempt failed. */
    val hasFailed: Boolean get() = pendingState() == AttachedVoice.UploadState.FAILED

    /**
     * The voice `save_moment` should set: only a pending voice whose upload finished. Null while uploading, when
     * failed, and for a saved one, which the server already holds and must not be sent again.
     */
    val payloadVoice: VoiceSavePayload?
        get() {
            val voice = (state.value as? FormVoice.Pending)?.voice ?: return null
            if (voice.state != AttachedVoice.UploadState.UPLOADED) return null
            return VoiceSavePayload(id = voice.id, storagePath = voice.storagePath, durationMs = voice.durationMs)
        }

    /** True when a saved voice was detached and nothing replaced it: the save carries `remove_voice`. */
    val removesExisting: Boolean get() = detachedPaths.isNotEmpty() && state.value == null

    /** The recording the player can use without a download: the pending voice's, or the one a saved voice came from. */
    val localPlaybackFile: File?
        get() =
            when (val held = state.value) {
                is FormVoice.Pending -> held.voice.localFile
                is FormVoice.Existing -> retainedLocalFiles.lastOrNull()
                null -> null
            }

    // ---- Seeding ----

    /**
     * Edit moment learns its saved voice once the detail has loaded. Call it once, after that load and before any
     * [attach]: it replaces whatever the form holds, without deleting anything.
     */
    fun seedExisting(voice: VoiceNote?) {
        state.value = voice?.let { FormVoice.Existing(it) }
    }

    /**
     * A draft restored after a process kill held an uploaded voice: seed it as a pending, already uploaded one with
     * no local recording, so leaving without saving still deletes its stored file ([cancelAndCleanup]) and a new take
     * replaces it. A no-op when the form already holds a voice.
     */
    fun restoreUploaded(
        id: String,
        storagePath: String,
        durationMs: Int,
    ) {
        if (state.value != null) return
        state.value = FormVoice.Pending(AttachedVoice(id, storagePath, null, durationMs, AttachedVoice.UploadState.UPLOADED))
    }

    // ---- User-driven transitions ----

    /**
     * A finished take: it replaces whatever voice the form holds and starts uploading under a fresh id. A saved
     * voice it replaces is queued for [completeCommit]; a pending one it replaces loses its files now. Refused while
     * a save is reading the form; the refused take stays the caller's.
     */
    fun attach(
        recorded: RecordedVoice,
        userId: String,
    ) {
        if (isCommitLocked) {
            Log.i(TAG, "recording ignored: the form is saving")
            return
        }
        discardRetainedLocalFiles()
        when (val held = state.value) {
            is FormVoice.Existing -> detachedPaths += held.voice.storagePath
            is FormVoice.Pending -> {
                Log.i(TAG, "replacing pending voice ${held.voice.id}")
                discardPending(held.voice)
            }
            null -> Unit
        }
        val id = UUID.randomUUID().toString().lowercase()
        val voice =
            AttachedVoice(
                id = id,
                storagePath = VoiceFiles.storagePath(userId, id),
                localFile = recorded.file,
                durationMs = recorded.durationMs,
                state = AttachedVoice.UploadState.UPLOADING,
            )
        state.value = FormVoice.Pending(voice)
        owner = userId
        startUpload(voice, userId)
    }

    /**
     * Re-run the upload after the user tapped retry. Only valid for a pending voice that failed and still has its
     * recording; a no-op otherwise. False when the voice is another account's: it stays failed.
     */
    fun retry(userId: String): Boolean {
        val voice = (state.value as? FormVoice.Pending)?.voice ?: return true
        if (voice.state != AttachedVoice.UploadState.FAILED || voice.localFile == null) return true
        if (owner != userId) return false
        applyState(voice.id, AttachedVoice.UploadState.UPLOADING)
        startUpload(voice, userId)
        return true
    }

    /**
     * Remove the voice from the form. A pending one loses its Storage file and its recording at once, whatever its
     * upload state. A saved one is only detached: the next save carries `remove_voice` and its file goes in
     * [completeCommit]. Refused while a save is reading the form.
     */
    fun remove() {
        if (isCommitLocked) {
            Log.i(TAG, "remove ignored: the form is saving")
            return
        }
        when (val held = state.value) {
            is FormVoice.Pending -> {
                state.value = null
                deleteLocalFile(held.voice.localFile)
                deleteStored(held.voice.id, held.voice.storagePath)
            }
            is FormVoice.Existing -> {
                detachedPaths += held.voice.storagePath
                state.value = null
            }
            null -> Unit
        }
    }

    // ---- The save ----

    /**
     * Called right before the save's write. Until [completeCommit] or [abortCommit] the voice can be neither
     * attached, removed nor cancelled away, so the save sends exactly what it read.
     */
    fun beginCommit() {
        if (lifecycle != Lifecycle.OPEN) return
        lifecycle = Lifecycle.COMMITTING
        committedVoiceId = payloadVoice?.id
    }

    /** The save failed: the form is open again and keeps what it held, so nothing is deleted and a retry can follow. */
    fun abortCommit() {
        if (lifecycle != Lifecycle.COMMITTING) return
        lifecycle = Lifecycle.OPEN
        committedVoiceId = null
    }

    /**
     * The save succeeded. In this order: the files of the saved voices the form detached go (best-effort, after the
     * row that pointed at them is gone), the uploaded pending voice becomes the saved one it now is (so no later
     * cancel, remove or replace deletes a file the moment references), and the recordings are discarded. Runs to the
     * end even if its caller is cancelled. The form is open again afterwards.
     */
    suspend fun completeCommit() {
        withContext(NonCancellable) {
            purgeDetached()
            markSaved()
            discardLocalFiles()
            committedVoiceId = null
            lifecycle = Lifecycle.OPEN
        }
    }

    /**
     * The form was cancelled. A pending voice loses its Storage file and its recording; a saved one is never
     * touched, and the voices the form had detached stay where they are. Refused while a save is reading the form.
     */
    fun cancelAndCleanup() {
        if (isCommitLocked) {
            Log.i(TAG, "cancel ignored: the form is saving")
            return
        }
        detachedPaths.clear()
        discardRetainedLocalFiles()
        val held = state.value
        state.value = null
        if (held is FormVoice.Pending) {
            deleteLocalFile(held.voice.localFile)
            deleteStored(held.voice.id, held.voice.storagePath)
        }
    }

    /**
     * The recordings on this phone go; what is stored stays, and so does the voice the form holds. The save ends with
     * it, and so does a form whose screen is gone, since only the form could play them.
     */
    fun discardLocalFiles() {
        discardRetainedLocalFiles()
        val voice = (state.value as? FormVoice.Pending)?.voice ?: return
        if (voice.localFile == null) return
        deleteLocalFile(voice.localFile)
        state.value = FormVoice.Pending(voice.copy(localFile = null))
    }

    // ---- Private ----

    private suspend fun purgeDetached() {
        val paths = detachedPaths.toList()
        detachedPaths.clear()
        paths.forEach { path ->
            runCatchingCancellable { repo.delete(path) }.onFailure { logFailure(TAG, "voice delete failed", it, Log.WARN) }
        }
    }

    /** The pending, uploaded voice is now the moment's saved one; its recording stays for [discardLocalFiles]. */
    private fun markSaved() {
        val voice = (state.value as? FormVoice.Pending)?.voice ?: return
        // Only the voice the save sent: one that landed after the commit began is still the form's own.
        if (voice.id != committedVoiceId || voice.state != AttachedVoice.UploadState.UPLOADED) return
        voice.localFile?.let { retainedLocalFiles += it }
        state.value = FormVoice.Existing(VoiceNote(voice.id, voice.storagePath, voice.durationMs))
    }

    private fun startUpload(
        voice: AttachedVoice,
        userId: String,
    ) {
        val file = voice.localFile ?: return
        scope.launch { upload(file, voice.id, voice.storagePath, userId) }
    }

    /**
     * Upload, then clean up after the form if it moved on meanwhile: a voice removed, replaced or cancelled while
     * uploading is no longer held, so its file goes too, even when the attempts reported failure (a lost response can
     * hide an object that landed; a delete issued earlier may have found nothing yet). This runs when the scope is
     * cancelled as well, and the delete is on [cleanupScope], so it is not lost with the screen. A voice a save sent
     * is never deleted.
     */
    private suspend fun upload(
        file: File,
        voiceId: String,
        storagePath: String,
        userId: String,
    ) {
        try {
            performUpload(file, voiceId, userId)
        } finally {
            if (!holds(voiceId) && voiceId != committedVoiceId) {
                Log.i(TAG, "late upload: deleting orphaned $voiceId")
                deleteStored(voiceId, storagePath)
            }
        }
    }

    /** One automatic retry after [retryDelayMillis], then FAILED. The retry is skipped when the voice was dropped meanwhile. */
    private suspend fun performUpload(
        file: File,
        voiceId: String,
        userId: String,
    ) {
        if (attempt(file, voiceId, userId, "first attempt")) {
            applyState(voiceId, AttachedVoice.UploadState.UPLOADED)
            return
        }
        delay(retryDelayMillis)
        if (pendingId() != voiceId) {
            Log.i(TAG, "voice upload not retried: $voiceId was dropped")
            return
        }
        applyState(
            voiceId,
            if (attempt(file, voiceId, userId, "retry")) AttachedVoice.UploadState.UPLOADED else AttachedVoice.UploadState.FAILED,
        )
    }

    /**
     * One upload. "The object is already there" counts as success: the path is a fresh id only this attachment
     * writes and Storage writes objects atomically, so an earlier attempt landed and only its response was lost.
     */
    private suspend fun attempt(
        file: File,
        voiceId: String,
        userId: String,
        label: String,
    ): Boolean =
        try {
            repo.upload(file, voiceId, userId)
            true
        } catch (e: VoiceUploadError.AlreadyExists) {
            Log.i(TAG, "voice upload ($label): already stored, counted as uploaded")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFailure(TAG, "voice upload failed ($label)", e, Log.WARN)
            false
        }

    /** Moves the pending voice to [newState] only while it is still the voice that upload belongs to. */
    private fun applyState(
        voiceId: String,
        newState: AttachedVoice.UploadState,
    ) {
        state.update { held ->
            if (held is FormVoice.Pending && held.voice.id == voiceId) FormVoice.Pending(held.voice.copy(state = newState)) else held
        }
    }

    private fun pendingState(): AttachedVoice.UploadState? = (state.value as? FormVoice.Pending)?.voice?.state

    private fun pendingId(): String? = (state.value as? FormVoice.Pending)?.voice?.id

    /** Whether the form holds [voiceId], as a pending voice or as the saved one a commit made of it. */
    private fun holds(voiceId: String): Boolean =
        when (val held = state.value) {
            is FormVoice.Pending -> held.voice.id == voiceId
            is FormVoice.Existing -> held.voice.id == voiceId
            null -> false
        }

    /**
     * A pending voice that is replaced: its recording goes now, its Storage file as soon as it has one (an upload
     * still in flight deletes its own file when it ends).
     */
    private fun discardPending(voice: AttachedVoice) {
        deleteLocalFile(voice.localFile)
        if (voice.state != AttachedVoice.UploadState.UPLOADING) deleteStored(voice.id, voice.storagePath)
    }

    /**
     * Lets a pending take's file go, unless a moment uses it, whatever happens to the screen: it is launched on
     * [cleanupScope], and never throws.
     */
    private fun deleteStored(
        voiceId: String,
        storagePath: String,
    ) {
        cleanupScope.launch { repo.discardUnused(voiceId, storagePath) }
    }

    private fun discardRetainedLocalFiles() {
        retainedLocalFiles.forEach { deleteLocalFile(it) }
        retainedLocalFiles.clear()
    }

    private fun deleteLocalFile(file: File?) {
        if (file == null || !file.exists()) return
        if (!file.delete()) Log.w(TAG, "could not delete ${file.name}")
    }
}
