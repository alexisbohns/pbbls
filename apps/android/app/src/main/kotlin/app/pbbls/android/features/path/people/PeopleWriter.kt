package app.pbbls.android.features.path.people

import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.DataError
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.storedNothing
import app.pbbls.android.core.data.toDataError
import app.pbbls.android.core.model.mergePeople
import kotlinx.coroutines.sync.withLock

private const val TAG = "people-writer"

sealed interface PeopleAnswer {
    data object Written : PeopleAnswer

    /**
     * [isLost]: no answer, so the write may have landed, or may yet. [souls]: who the account has on a fresh list, when the
     * server refused the whole set over someone who is gone; null otherwise, and then nobody may be dropped.
     */
    data class Failed(
        val error: DataError,
        val isLost: Boolean,
        val souls: Set<String>? = null,
    ) : PeopleAnswer
}

/** What became of the people a draft held. */
sealed interface DraftPeopleAnswer {
    /** The draft has nobody left. [people]: the moment's now; null when it could not be read and nobody was to be added. */
    data class Added(
        val people: List<String>?,
    ) : DraftPeopleAnswer

    /** Not written: [pending] stay in the draft for the next try. [error] is null when the moment's people could not be read. */
    data class Kept(
        val pending: List<String>,
        val error: DataError?,
    ) : DraftPeopleAnswer
}

/**
 * The flow's one `set_moment_souls`. It replaces the whole set, so it is always built on a read made just before, inside
 * [PeopleWrites.lockOf]: [write] and [addHeld] are called there, by whoever read. [add] takes the lock itself.
 */
class PeopleWriter(
    private val writes: MomentWriteServicing,
    private val refs: ReferenceDataServicing,
    private val peopleWrites: PeopleWrites,
) {
    /**
     * Makes the moment, which holds [now], hold [people]; [touched] is whoever that adds or takes off here. Sent even when
     * the two match while an earlier write has no answer, since that one may still land.
     */
    suspend fun write(
        momentId: String,
        now: List<String>,
        people: List<String>,
        touched: Set<String>,
    ): PeopleAnswer {
        if (peopleWrites.unsure(momentId).isNotEmpty() || people.toSet() != now.toSet()) {
            runCatchingCancellable { writes.setMomentSouls(momentId, people) }.onFailure { return failed(momentId, touched, it) }
        }
        peopleWrites.answered(momentId)
        return PeopleAnswer.Written
    }

    private suspend fun failed(
        momentId: String,
        touched: Set<String>,
        failure: Throwable,
    ): PeopleAnswer.Failed {
        logFailure(TAG, "set_moment_souls failed", failure)
        val error = failure.toDataError()
        val isLost = !error.storedNothing()
        if (isLost) {
            peopleWrites.lost(momentId, touched)
            peopleWrites.pageIsStale(momentId)
        }
        val isSomeoneGone = error == DataError.Conflict("soul_not_owned") && refs.refreshSouls()
        return PeopleAnswer.Failed(
            error,
            isLost,
            refs.souls
                .map { it.id }
                .toSet()
                .takeIf { isSomeoneGone },
        )
    }

    /** The people an older draft holds join the moment's, never replacing them. [now] is null when the read failed. */
    suspend fun addHeld(
        momentId: String,
        pending: List<String>,
        now: List<String>?,
    ): DraftPeopleAnswer {
        if (pending.isEmpty()) return DraftPeopleAnswer.Added(now)
        if (now == null) return DraftPeopleAnswer.Kept(pending, error = null)
        val people = mergePeople(now, pending)
        return when (val answer = write(momentId, now, people, touched = pending.toSet())) {
            PeopleAnswer.Written -> DraftPeopleAnswer.Added(people)
            is PeopleAnswer.Failed ->
                DraftPeopleAnswer.Kept(pending.filter { answer.souls == null || it in answer.souls }, answer.error)
        }
    }

    /**
     * [addHeld], once any write running for the moment is over: that one may have dealt with them, so [pending] is asked
     * after the wait, and the moment is read only if someone is left to add. [settle] hears the answer before the next write
     * may start: the draft it is to take them out of is what that one sends.
     */
    suspend fun add(
        momentId: String,
        pending: () -> List<String>,
        readPeople: suspend () -> List<String>?,
        settle: (DraftPeopleAnswer) -> Unit = {},
    ): DraftPeopleAnswer =
        peopleWrites.lockOf(momentId).withLock {
            val held = pending()
            addHeld(momentId, held, if (held.isEmpty()) null else readPeople()).also(settle)
        }
}
