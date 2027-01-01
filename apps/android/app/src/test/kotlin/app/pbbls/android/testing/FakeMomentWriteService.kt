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

    /** The next `completePebble` lands, and its answer never comes back. */
    var loseCompleteAnswer = false

    /** Runs as a `completePebble` reaches the server, before it lands or is refused: a test moves its read fake along. */
    var onComplete: (PebbleCompletePayload) -> Unit = {}

    override suspend fun completePebble(payload: PebbleCompletePayload): String {
        gate?.await()
        onComplete(payload)
        armed.fire()
        failOnComplete?.let {
            failOnComplete = null
            throw it
        }
        completed += payload
        order += "pebble"
        if (loseCompleteAnswer) {
            loseCompleteAnswer = false
            throw java.io.IOException("the answer was lost")
        }
        return nextPebbleId
    }

    /** Every audience written, oldest first. */
    val audiences = mutableListOf<Pair<String, MomentSharing>>()

    /** Thrown by the next `setAudience` only: "the moment is saved, its photo is not shared". */
    var failOnAudience: Exception? = null

    /** Holds every audience in flight until completed, the save's answer being there. */
    var audienceGate: CompletableDeferred<Unit>? = null

    /** Every audience asked for, landed or not. */
    var audienceCalls = 0
        private set

    override suspend fun setAudience(
        momentId: String,
        sharing: MomentSharing,
    ) {
        audienceCalls += 1
        gate?.await()
        audienceGate?.await()
        failOnAudience?.let {
            failOnAudience = null
            throw it
        }
        audiences += momentId to sharing
    }

    /** Every set of people written, oldest first. */
    val people = mutableListOf<Pair<String, List<String>>>()

    /** Thrown by the next `setMomentSouls` only. */
    var failOnPeople: Exception? = null

    /** The next `setMomentSouls` lands, and its answer never comes back. */
    var losePeopleAnswer = false

    /** Runs as a set lands: a test moves its read fake along, as the server's row moves. */
    var onPeople: (List<String>) -> Unit = {}

    /** What was written and in which order: "people" and "pebble". */
    val order = mutableListOf<String>()

    override suspend fun setMomentSouls(
        momentId: String,
        soulIds: List<String>,
    ) {
        gate?.await()
        failOnPeople?.let {
            failOnPeople = null
            throw it
        }
        people += momentId to soulIds
        order += "people"
        onPeople(soulIds)
        if (losePeopleAnswer) {
            losePeopleAnswer = false
            throw java.io.IOException("the answer was lost")
        }
    }

    override suspend fun deletePebble(pebbleId: String) {
        armed.fire()
        deletedPebbles += pebbleId
    }

    override suspend fun deleteMoment(momentId: String) {
        armed.fire()
        deletedMoments += momentId
    }

    /** Runs as a karma total is read. */
    var onKarmaTotal: () -> Unit = {}

    override suspend fun karmaTotal(pebbleId: String): Int? {
        karmaTotalReads += pebbleId
        onKarmaTotal()
        return if (completed.isEmpty() && saved.isEmpty() && people.isEmpty()) karmaTotalBefore else karmaTotalAfter
    }

    override suspend fun karmaDelta(
        pebbleId: String,
        reason: KarmaReason,
    ): Int? {
        karmaReads += pebbleId to reason
        return karma
    }
}
