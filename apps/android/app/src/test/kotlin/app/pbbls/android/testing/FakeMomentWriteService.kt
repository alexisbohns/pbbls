package app.pbbls.android.testing

import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.model.KarmaReason
import app.pbbls.android.core.model.MomentSavePayload
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.PebbleCompletePayload
import kotlinx.coroutines.CompletableDeferred

class FakeMomentWriteService : MomentWriteServicing {
    val saved = mutableListOf<MomentSavePayload>()
    val completed = mutableListOf<PebbleCompletePayload>()
    val deletedPebbles = mutableListOf<String>()
    val deletedMoments = mutableListOf<String>()
    val karmaReads = mutableListOf<Pair<String, KarmaReason>>()
    var nextMomentId = "moment-new"
    var nextPebbleId = "pebble-new"
    var karma: Int? = 4
    val karmaTotalReads = mutableListOf<String>()

    /** The pebble's karma total before any `completePebble` or `saveMoment` landed; null is a failed read. */
    var karmaTotalBefore: Int? = 0

    /** The pebble's karma total once a `completePebble` or a `saveMoment` landed; null is a failed read. */
    var karmaTotalAfter: Int? = 0

    /** Holds a write in flight until completed, for back-while-saving tests. */
    var gate: CompletableDeferred<Unit>? = null
    private val armed = ArmedFailure()

    var failNext: Exception?
        get() = armed.next
        set(value) {
            armed.next = value
        }

    override suspend fun saveMoment(payload: MomentSavePayload): String {
        gate?.await()
        armed.fire()
        saved += payload
        return payload.id ?: nextMomentId
    }

    /** Thrown by the next `completePebble` only: the edit form's "moment saved, pebble refused" case. */
    var failOnComplete: Exception? = null

    override suspend fun completePebble(payload: PebbleCompletePayload): String {
        gate?.await()
        armed.fire()
        failOnComplete?.let {
            failOnComplete = null
            throw it
        }
        completed += payload
        return nextPebbleId
    }

    /** Every audience written, oldest first. */
    val audiences = mutableListOf<Pair<String, MomentSharing>>()

    /** Thrown by the next `setAudience` only: "the moment is saved, its photo is not shared". */
    var failOnAudience: Exception? = null

    override suspend fun setAudience(
        momentId: String,
        sharing: MomentSharing,
    ) {
        gate?.await()
        failOnAudience?.let {
            failOnAudience = null
            throw it
        }
        audiences += momentId to sharing
    }

    override suspend fun deletePebble(pebbleId: String) {
        armed.fire()
        deletedPebbles += pebbleId
    }

    override suspend fun deleteMoment(momentId: String) {
        armed.fire()
        deletedMoments += momentId
    }

    override suspend fun karmaTotal(pebbleId: String): Int? {
        karmaTotalReads += pebbleId
        return if (completed.isEmpty() && saved.isEmpty()) karmaTotalBefore else karmaTotalAfter
    }

    override suspend fun karmaDelta(
        pebbleId: String,
        reason: KarmaReason,
    ): Int? {
        karmaReads += pebbleId to reason
        return karma
    }
}
