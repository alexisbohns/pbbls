package app.pbbls.android.features.home.camera

import android.util.Log
import androidx.annotation.StringRes
import app.pbbls.android.R
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.AchievementsServicing
import app.pbbls.android.core.data.CameraPhotos
import app.pbbls.android.core.data.KeepOnce
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.data.SnapUploadCoordinator
import app.pbbls.android.core.data.isRefusal
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.PebbleSnapPayload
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
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

private const val TAG = "home-camera"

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
 * records a nameless moment at the shutter time, floored to whole seconds. Nothing is saved when the
 * upload fails ("The photo didn't upload. Nothing was saved."). Success fires the achievement check and hands
 * [onLanded] the id and the shutter time, for the snackbar.
 *
 * After a failed upload or save the processed photo is held in memory, with its id and its [KeepOnce]: [retry] sends it
 * again and makes one moment, whatever became of the first try; [discard] lets it go, and its files too unless a
 * moment uses them (F5). A new shot replaces the held one the same way, once it is taken.
 *
 * **A limit kept until the moment page takes over Home's camera (#1915, Part 4):** after a save whose answer was lost, a
 * new shot is a new photo with a new [KeepOnce], so the two can end up as two moments.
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
    private val achievements: AchievementsServicing,
    private val userId: () -> String?,
    private val makeSnaps: () -> SnapUploadCoordinator,
    private val onLanded: (momentId: String, shutter: OffsetDateTime) -> Unit,
    initialPendingShot: String? = null,
    private val onPendingShot: (String?) -> Unit = {},
    private val now: () -> OffsetDateTime = OffsetDateTime::now,
) {
    private val _state = MutableStateFlow(CameraMomentUiState())
    val state: StateFlow<CameraMomentUiState> = _state.asStateFlow()

    /** One processed photo on its way to being a moment; every retry is this same photo, id and all. */
    private class Shot(
        val processed: ProcessedImage,
        val shutter: OffsetDateTime,
        val userId: String,
        val snaps: SnapUploadCoordinator,
        val keep: KeepOnce,
    )

    /** The photo whose upload or save failed, until a retry lands, a discard or a new shot. */
    private var held: Shot? = null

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
        return send(Shot(processed, shutter, user, makeSnaps(), KeepOnce(writes, reads)))
    }

    /** The upload, unless it has landed, then the write; the failure line's string resource, or null once the moment is saved. */
    private suspend fun send(shot: Shot): Int? {
        held = shot
        val snaps = shot.snaps
        when {
            snaps.formSnap == null -> snaps.attach(shot.processed, shot.userId)
            snaps.hasFailed -> snaps.retryCurrent(shot.userId)
        }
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
                achievements.fireCheck()
                onLanded(momentId, shot.shutter)
                null
            },
            onFailure = { error ->
                Log.e(TAG, "camera save_moment failed", error)
                if (error.isRefusal()) R.string.home_quick_error else momentKeepErrorRes(error)
            },
        )
    }
}
