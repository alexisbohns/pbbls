package app.pbbls.android.features.home.camera

import android.util.Log
import androidx.annotation.StringRes
import app.pbbls.android.R
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.CameraPhotos
import app.pbbls.android.core.data.KeepOnce
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.data.SnapUploadCoordinator
import app.pbbls.android.core.data.UnansweredSave
import app.pbbls.android.core.data.isRefusal
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.model.AttachedSnap
import app.pbbls.android.core.model.FormSnap
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.PebbleSnapPayload
import app.pbbls.android.core.model.WholeSecondTimestampSerializer
import app.pbbls.android.core.ui.momentKeepErrorRes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

private const val TAG = "home-camera"

private class AnotherAccount : Exception("not the account this photo is for")

/**
 * What Home shows of the camera moment: the camera piece is off (0.6, D6) and "Saving your photo…"
 * reads while [isSaving]; [isUnavailable] is the "No camera yet" alert; [errorRes] a failure line, with Retry and
 * Discard when the photo is still held ([canRetry]), else a close.
 */
data class CameraMomentUiState(
    val isSaving: Boolean = false,
    val isUnavailable: Boolean = false,
    @StringRes val errorRes: Int? = null,
    val canRetry: Boolean = false,
)

/**
 * Home's camera moment (#1383 D7; iOS `CameraMomentCoordinator`): the system camera takes one photo,
 * it uploads through a fresh [SnapUploadCoordinator] (Capture's pipeline), then one `save_moment`
 * records a nameless moment at the shutter time, floored to whole seconds, for the person alone. Nothing is saved when
 * the upload fails ("The photo didn't upload. Nothing was saved."). [onKept] opens the moment's page, whose Done fires
 * the achievement check.
 *
 * After a failed upload or save the processed photo is held in memory, with its id and its [KeepOnce]: [retry] sends it
 * again and makes one moment, whatever became of the first try; [discard] lets it go, and its files too unless a
 * moment uses them (F5). A new shot replaces the held one the same way, once it is taken.
 *
 * What a process that dies leaves goes through [onSent]: a photo in Storage and not known to be a moment comes back with
 * the same line, Retry and Discard, and the retry finds by its id the moment a lost save made. A photo still uploading is
 * only in memory, and goes with the process. A new shot is another moment, whatever became of the one before.
 *
 * The order of events:
 * 1. [start] checks for a camera, makes the shot's file and returns its path for the launcher, or
 *    null: no camera (the alert), a save still running or a shot already out (double capture).
 * 2. [onResult] takes the camera's answer. A cancel deletes the file; a photo saves in [scope]
 *    under `NonCancellable`, since the upload and the write must finish once they have left.
 * 3. The shot's file is deleted in every branch: cancel, no session, a failed read, a failed upload,
 *    a failed save and a saved moment alike.
 *
 * The pending shot outlives a process death through [onPendingShot] (the owner's `SavedStateHandle`),
 * because the camera app is in front, and Android may reclaim this process, exactly while one is out.
 * [onResumed] drops a shot whose answer never came (results land before the resume), so the camera
 * is never locked out.
 */
class CameraMoment(
    private val scope: CoroutineScope,
    private val photos: CameraPhotos,
    private val writes: MomentWriteServicing,
    private val reads: MomentReadServicing,
    private val userId: () -> String?,
    private val makeSnaps: () -> SnapUploadCoordinator,
    private val onKept: (momentId: String) -> Unit,
    /** A photo given up whose save got no answer: a moment may have landed with it. */
    private val onMaybeKept: () -> Unit,
    initialPendingShot: String? = null,
    private val onPendingShot: (String?) -> Unit = {},
    initialSent: String? = null,
    private val onSent: (String?) -> Unit = {},
    private val now: () -> OffsetDateTime = OffsetDateTime::now,
) {
    private val _state = MutableStateFlow(CameraMomentUiState())
    val state: StateFlow<CameraMomentUiState> = _state.asStateFlow()

    private val mutableFailures = MutableStateFlow(0)

    /** How many times a photo failed: one that fails like the last is said again. */
    val failures: StateFlow<Int> = mutableFailures.asStateFlow()

    /** One processed photo on its way to being a moment; every retry is this same photo, id and all. */
    private inner class Shot(
        /** Null for a photo another process sent to Storage: its bytes went with that process, and are not needed. */
        val processed: ProcessedImage?,
        val shutter: OffsetDateTime,
        val userId: String,
        val snaps: SnapUploadCoordinator,
        unanswered: UnansweredSave? = null,
    ) {
        /** What [keep] would look for before its next save. */
        var unanswered: UnansweredSave? = unanswered
            private set

        /** Whoever took it is still signed in: its files are in that account's folder, and nobody else sends them. */
        val isOwners get() = userId == this@CameraMoment.userId()

        val keep =
            KeepOnce(OwnedWrites(this), reads, unanswered) {
                this.unanswered = it
                remember()
            }
    }

    /** `save_moment` for the owner only: looking for a lost save takes time, and the account may have changed since. */
    private inner class OwnedWrites(
        private val shot: Shot,
    ) : MomentWriteServicing by writes {
        override suspend fun saveMoment(payload: MomentSavePayload): String {
            if (!shot.isOwners) throw AnotherAccount()
            return writes.saveMoment(payload)
        }
    }

    /** What outlives the process of a photo in Storage and not known to be a moment yet. */
    @Serializable
    private data class SentShot(
        val snapId: String,
        val userId: String,
        val shutter: String,
        val unanswered: UnansweredSave? = null,
    )

    /** The photo whose upload or save failed, until a retry lands, a discard or a new shot. */
    private var held: Shot? = initialSent?.let(::restored)
        set(value) {
            field = value
            remember()
        }

    init {
        held?.let { shot ->
            val said = if (shot.unanswered == null) R.string.home_quick_error else R.string.moment_error_unchecked
            _state.update { it.copy(errorRes = said, canRetry = true) }
        }
    }

    private fun restored(json: String): Shot? =
        runCatchingCancellable {
            val sent = Json.decodeFromString<SentShot>(json)
            val photo = AttachedSnap(id = sent.snapId, localThumb = ByteArray(0), state = AttachedSnap.UploadState.UPLOADED)
            val snaps = makeSnaps().apply { seedExisting(FormSnap.Pending(photo)) }
            Shot(null, WholeSecondTimestampSerializer.parse(sent.shutter), sent.userId, snaps, sent.unanswered)
        }.onFailure { logFailure(TAG, "the photo of another process could not be found again", it) }.getOrNull()

    /** To saved state as it changes, and before a save is sent: the process can go at any point of it. */
    private fun remember() {
        val shot = held
        val photo = shot?.snaps?.pendingSnapForPayload()
        onSent(
            if (shot == null || photo == null) {
                null
            } else {
                Json.encodeToString(
                    SentShot(photo.id, shot.userId, WholeSecondTimestampSerializer.encode(shot.shutter), shot.unanswered),
                )
            },
        )
    }

    private var pendingShot: String? = initialPendingShot
        set(value) {
            field = value
            onPendingShot(value)
        }

    /** The camera piece's tap: the shot's file path to launch the camera with, or null (see the class doc). */
    fun start(): String? {
        if (_state.value.isSaving || pendingShot != null) return null
        if (!photos.isAvailable()) {
            _state.update { it.copy(isUnavailable = true) }
            return null
        }
        val shot =
            runCatchingCancellable { photos.newShot() }.getOrElse { error ->
                Log.e(TAG, "no file for a camera shot", error)
                mutableFailures.update { it + 1 }
                _state.update { it.copy(errorRes = R.string.home_quick_error) }
                return null
            }
        pendingShot = shot
        // A held photo keeps its line: the camera may be cancelled.
        if (held == null) _state.update { it.copy(errorRes = null) }
        return shot
    }

    /** The system said no camera app after all (`ActivityNotFoundException`): the alert, and no file left. */
    fun onLaunchFailed() {
        pendingShot?.let(photos::delete)
        pendingShot = null
        _state.update { it.copy(isUnavailable = true) }
    }

    /** The camera's answer: [taken] false is a cancel. */
    fun onResult(taken: Boolean) {
        val shot = pendingShot ?: return
        pendingShot = null
        if (!taken) {
            photos.delete(shot)
            return
        }
        // Read when the photo comes back (iOS reads it in the picker's callback), whole seconds.
        val shutter = now().truncatedTo(ChronoUnit.SECONDS)
        discard()
        work {
            try {
                read(shot, shutter)
            } finally {
                photos.delete(shot)
            }
        }
    }

    /** The held photo again: its upload if that is what failed, then its save. Not while a new shot is out: it may replace it. */
    fun retry() {
        if (_state.value.isSaving || pendingShot != null) return
        val shot = held ?: return
        work { send(shot) }
    }

    /** The held photo is given up; what is in Storage goes only if no moment uses it. */
    fun discard() {
        if (_state.value.isSaving) return
        val shot = held ?: return
        held = null
        _state.update { it.copy(errorRes = null, canRetry = false) }
        if (shot.unanswered != null) onMaybeKept()
        scope.launch(start = CoroutineStart.ATOMIC) {
            withContext(NonCancellable) { shot.snaps.cancelAndCleanup(shot.userId) }
        }
    }

    /** Runs [task] with the saving line up; its failure line's string resource is shown, and null is a moment saved. */
    private fun work(task: suspend () -> Int?) {
        _state.update { it.copy(isSaving = true, errorRes = null, canRetry = false) }
        scope.launch {
            withContext(NonCancellable) {
                var error: Int? = null
                try {
                    error = task()
                } finally {
                    if (error != null) mutableFailures.update { it + 1 }
                    _state.update { it.copy(isSaving = false, errorRes = error, canRetry = held != null) }
                }
            }
        }
    }

    /** Home came back to the front: a shot still out never got its answer, so it is dropped. */
    fun onResumed() {
        val stale = pendingShot ?: return
        Log.w(TAG, "a camera shot came back without a result; dropped")
        photos.delete(stale)
        pendingShot = null
    }

    fun dismissUnavailable() = _state.update { it.copy(isUnavailable = false) }

    fun dismissError() = _state.update { it.copy(errorRes = null) }

    /** The camera's file as a [Shot], then [send]. */
    private suspend fun read(
        file: String,
        shutter: OffsetDateTime,
    ): Int? {
        val user =
            userId() ?: run {
                Log.e(TAG, "camera moment: no session")
                return R.string.home_quick_error
            }
        val processed =
            runCatchingCancellable { photos.process(file) }.getOrElse { error ->
                Log.e(TAG, "camera photo could not be read", error)
                return R.string.home_camera_upload_failed
            }
        return send(Shot(processed, shutter, user, makeSnaps()))
    }

    /** The upload, unless it has landed, then the write; the failure line's string resource, or null once the moment is saved. */
    private suspend fun send(shot: Shot): Int? {
        held = shot
        val snaps = shot.snaps
        if (!shot.isOwners) return refusedToAnother()
        when {
            snaps.formSnap == null && shot.processed != null -> snaps.attach(shot.processed, shot.userId)
            snaps.hasFailed -> snaps.retryCurrent(shot.userId)
        }
        // An upload takes time.
        if (!shot.isOwners) return refusedToAnother()
        val snap =
            snaps.pendingSnapForPayload() ?: run {
                Log.e(TAG, "camera upload did not finish; nothing saved")
                return R.string.home_camera_upload_failed
            }
        val payload =
            MomentSavePayload(
                happenedAt = shot.shutter,
                snaps = listOf(PebbleSnapPayload(snap.id, snap.storagePrefix(shot.userId), 0)),
            )
        return runCatchingCancellable { shot.keep.save(payload) }.fold(
            onSuccess = { momentId ->
                // The files are the moment's now: forget them without deleting.
                snaps.reset()
                if (held === shot) held = null
                onKept(momentId)
                null
            },
            onFailure = { error ->
                logFailure(TAG, "camera save_moment failed", error)
                when {
                    error is AnotherAccount -> R.string.record_signed_out_error
                    error.isRefusal() -> R.string.home_quick_error
                    else -> momentKeepErrorRes(error)
                }
            },
        )
    }

    @StringRes
    private fun refusedToAnother(): Int {
        Log.w(TAG, "the account changed since the photo was taken; nothing sent")
        return R.string.record_signed_out_error
    }
}
