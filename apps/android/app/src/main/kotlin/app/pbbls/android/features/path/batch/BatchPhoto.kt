package app.pbbls.android.features.path.batch

import android.net.Uri
import android.util.Log
import app.pbbls.android.core.data.KeepOnce
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.PebbleSnapRepository
import app.pbbls.android.core.data.SnapWriteRepositing
import app.pbbls.android.core.data.isRefusal
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.PebbleSnapPayload
import app.pbbls.android.features.path.ReadPhoto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.OffsetDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val TAG = "batch-photo"

/** Everything a batch asks of outside. */
class BatchServer(
    /** Who is signed in, asked at each attempt. */
    val account: () -> String?,
    val photos: SnapWriteRepositing,
    val writes: MomentWriteServicing,
    val reads: MomentReadServicing,
    val load: suspend (Uri) -> ReadPhoto,
)

/** Nothing was sent: the photo gave no bytes. */
class UnreadablePhoto : Exception("the photo could not be read")

/** Nothing was sent: nobody is signed in, or not the account this photo is for. */
class AnotherAccount : Exception("not the account this photo is for")

/**
 * One photo of a batch on its way to its own moment (F5, F6; iOS `BatchPhoto`): it is read, it uploads, then one
 * `save_moment` with its date and nothing else. A photo that fails keeps what it has, and the next attempt sends only what
 * is missing. Main thread only.
 *
 * [scope] outlives the page: what the photo started must finish.
 */
class BatchPhoto(
    /** The photo's id and that of every attempt to keep it. */
    val id: String,
    private val uri: Uri,
    private val server: BatchServer,
    private val scope: CoroutineScope,
) {
    /** The two JPEGs that are sent, and when it was taken. Nothing full size is held. */
    var picture: ReadPhoto? = null
        private set

    /** The account it was first sent for. Another one never gets it. */
    private var owner: String? = null

    /** A save was not answered: a moment may use the files, now or in a while. */
    var mayBeUsed = false
        private set
    private var isUploaded = false

    /** An upload left: Storage may hold a file. */
    private var mayHaveFiles = false
    private var isGoing = false
    private var isLeft = false
    private var reading: Deferred<ReadPhoto?>? = null

    /** This photo's alone: reused for another, it would write over a lost moment. */
    private val once = KeepOnce(OwnedWrites(server.writes), server.reads)

    /** `save_moment` for the owner only: looking for a lost save takes time, and the account may have changed since. */
    private inner class OwnedWrites(
        private val writes: MomentWriteServicing,
    ) : MomentWriteServicing by writes {
        override suspend fun saveMoment(payload: MomentSavePayload): String {
            checkOwner()
            return writes.saveMoment(payload)
        }
    }

    private fun checkOwner() {
        if (!isOwners) throw AnotherAccount()
    }

    private val isOwners get() = owner != null && server.account() == owner

    // ---- Reading ----

    /**
     * Dates and shrinks it, once; null when it cannot be read. A photo still in the cloud can take long: past [limit] the
     * caller goes on without it, and the next read waits for the same one, so that it is never decoded twice at once.
     */
    suspend fun read(limit: Duration = KEEP_READ_LIMIT): ReadPhoto? {
        picture?.let { return it }
        val running = reading?.takeIf { it.isActive } ?: scope.async { load() }.also { reading = it }
        return withTimeoutOrNull(limit) { running.await() }
    }

    private suspend fun load(): ReadPhoto? =
        try {
            server.load(uri).also { picture = it }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "the read of a photo of a batch was given up", e)
            null
        } catch (e: Exception) {
            // Among them the `Uri` whose permission is gone.
            Log.e(TAG, "a photo of a batch could not be read", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "a photo of a batch is too large to read", e)
            null
        }

    // ---- Keeping ----

    /**
     * The id of its moment. An answer that never came is asked for once more before it counts as failed: a phone that was
     * locked meanwhile has lost its connections, not the network.
     */
    suspend fun keep(at: OffsetDateTime): String {
        isGoing = true
        try {
            val picture = read() ?: throw UnreadablePhoto()
            return try {
                send(picture, at)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (isLeft || !e.isUnanswered()) throw e
                logFailure(TAG, "a photo of a batch got no answer, asking again", e, Log.INFO)
                send(picture, at)
            }
        } finally {
            isGoing = false
            if (isLeft) letGo()
        }
    }

    private suspend fun send(
        picture: ReadPhoto,
        at: OffsetDateTime,
    ): String {
        if (owner == null) owner = server.account()
        checkOwner()
        val userId = checkNotNull(owner)
        if (!isUploaded) {
            mayHaveFiles = true
            server.photos.uploadProcessed(picture.processed, snapId = id, userId = userId)
            isUploaded = true
            // An upload takes time.
            checkOwner()
        }
        try {
            val snap = PebbleSnapPayload(id, PebbleSnapRepository.storagePrefix(userId = userId, snapId = id), 0)
            // Its photo and its date: no name, nobody, and at Me as every new moment is.
            val momentId = once.save(MomentSavePayload.capture(name = "", description = "", happenedAt = at, snap = snap))
            // They are the moment's now.
            mayHaveFiles = false
            return momentId.lowercase()
        } catch (e: Exception) {
            if (e.isUnanswered()) mayBeUsed = true
            throw e
        }
    }

    /** `save_moment` with a text, onto the moment this photo became. */
    suspend fun saveText(payload: MomentSavePayload) {
        checkOwner()
        server.writes.saveMoment(payload)
    }

    // ---- Leaving ----

    /** No retry can come any more: what was uploaded for nothing goes, now or once the attempt under way has failed. */
    fun leave() {
        isLeft = true
        if (isGoing) return
        reading?.cancel()
        letGo()
    }

    /** Files a moment may use stay, for the orphan sweep to judge. Another account cannot tell: it sees none of these moments. */
    private fun letGo() {
        val userId = owner
        if (!mayHaveFiles || mayBeUsed || userId == null || !isOwners) return
        mayHaveFiles = false
        scope.launch { server.photos.discardUnused(snapId = id, userId = userId) }
    }

    companion object {
        /** On the board, not the full time: what is not here yet is read again when it is kept. */
        val BOARD_READ_LIMIT = 20.seconds
        val KEEP_READ_LIMIT = 60.seconds
    }
}

private fun Throwable.isUnanswered() = this !is UnreadablePhoto && this !is AnotherAccount && !isRefusal()
