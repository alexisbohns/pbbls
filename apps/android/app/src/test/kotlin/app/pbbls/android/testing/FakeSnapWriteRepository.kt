package app.pbbls.android.testing

import app.pbbls.android.core.data.Discarded
import app.pbbls.android.core.data.ProcessedImage
import app.pbbls.android.core.data.SnapWriteRepositing
import app.pbbls.android.core.data.discardUnused
import kotlinx.coroutines.CompletableDeferred

/**
 * In-memory [SnapWriteRepositing] (#849).
 *
 * Attaching needs a `Uri`, which cannot be built off device, so most flow
 * tests never reach an upload. This exists so the coordinator can be
 * constructed, and so a test that did reach an upload would see it rather than
 * a null.
 */
class FakeSnapWriteRepository : SnapWriteRepositing {
    val uploaded = mutableListOf<String>()
    val deletedSnapIds = mutableListOf<String>()
    val deletedPrefixes = mutableListOf<String>()

    private val armed = ArmedFailure()

    /** Thrown by the next [uploadProcessed], then cleared. */
    var failNext: Exception?
        get() = armed.next
        set(value) {
            armed.next = value
        }

    /** Fails every upload while set, the coordinator's automatic retry included. */
    var failUploads: Exception? = null

    /** Holds an upload in flight until completed, for "still uploading" cases. */
    var uploadGate: CompletableDeferred<Unit>? = null

    /** One gate per upload, taken in order ahead of [uploadGate]: the first of several can land while the others wait. */
    val uploadGates = ArrayDeque<CompletableDeferred<Unit>>()

    override suspend fun uploadProcessed(
        processed: ProcessedImage,
        snapId: String,
        userId: String,
    ) {
        (uploadGates.removeFirstOrNull() ?: uploadGate)?.await()
        uploaded += snapId
        failUploads?.let { throw it }
        armed.fire()
    }

    /** The moment a snap id is on, as the read answers it; throws to fail that read. */
    var momentOf: suspend (snapId: String) -> String? = { null }

    /** The production rule over [momentOf]: [deletedSnapIds] holds only what it let go. */
    override suspend fun discardUnused(
        snapId: String,
        userId: String,
    ): Discarded = discardUnused(owner = { momentOf(snapId) }, deleteFiles = { deletedSnapIds += snapId })

    override suspend fun deleteFiles(storagePrefix: String) {
        deletedPrefixes += storagePrefix
    }
}
