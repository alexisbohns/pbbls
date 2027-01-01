package app.pbbls.android.features.path.sharing

import android.util.Log
import androidx.compose.runtime.Immutable
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.DataError
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.isConnectionGone
import app.pbbls.android.core.data.isRefusal
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.toDataError
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.SoulLink
import app.pbbls.android.features.path.PathChange
import app.pbbls.android.features.path.PathChanges
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

private const val TAG = "show-to-one-more"

sealed interface ShowOutcome {
    /** Nobody new sees the moment: the state says why, when there is something to say. */
    data object Nothing : ShowOutcome

    data object Shown : ShowOutcome

    /** The answer was lost: they may see it. */
    data object Unchecked : ShowOutcome

    /** The moment was deleted meanwhile. */
    data object Gone : ShowOutcome

    /** The sharing sheet opens on the moment just read, with them [picked]. */
    data class Sheet(
        val detail: MomentDetail,
        val picked: Connection,
    ) : ShowOutcome
}

@Immutable
data class ShowToState(
    /** From the tap to the answer: nothing else may be sent, and the page cannot be left. */
    val isRunning: Boolean = false,
    /** The question whose Show is being sent: it stays on the page, with its spinner. */
    val sending: ShowProposal? = null,
    /** Whom a share did not reach, or perhaps not. */
    val owed: AddedPerson? = null,
    /** The answer of the share to [owed] was lost: only a read settles it. */
    val isOwedUnsure: Boolean = false,
    /** They are no longer a connection. */
    val isSomeoneGone: Boolean = false,
    /** The person whose Show sent nothing, for the connections could not be read. */
    val problemOf: String? = null,
    /** How many did not go through: one that fails like the last is said again. */
    val failures: Int = 0,
    /** People noted here and not answered for yet, in the order of adding. */
    private val added: List<String> = emptyList(),
    private val links: List<SoulLink> = emptyList(),
    private val connections: List<Connection> = emptyList(),
) {
    /** The first one to ask about on [moment], whose audience is what may be said of it; none while a share is owed. */
    fun question(moment: MomentDetail): ShowProposal? =
        sending ?: if (owed != null) null else showProposals(added, links, connections, moment).firstOrNull()

    fun hasProblem(proposal: ShowProposal): Boolean = problemOf == proposal.soulId

    internal fun offering(souls: List<String>) = copy(added = added - souls.toSet() + souls, isSomeoneGone = isSomeoneGone && isRunning)

    internal fun knowing(
        links: List<SoulLink>,
        connections: List<Connection>,
    ) = copy(links = links, connections = connections)

    internal fun without(souls: Set<String>) = copy(added = added - souls)

    internal fun keeping(people: Set<String>) = copy(added = added.filter { it in people })
}

/** Makes the one of each page that asks. */
class ShowToOneMoreFactory
    @Inject
    constructor(
        private val connections: ConnectionsServicing,
        private val moments: MomentReadServicing,
        private val writes: MomentWriteServicing,
        private val audiences: AudienceKnowledge,
        private val pendings: PendingShares,
        private val pathChanges: PathChanges,
    ) {
        fun create() = ShowToOneMore(connections, moments, writes, audiences, pendings, pathChanges)
    }

/**
 * "Show this moment to Tom too?" (F15), for the kept page and the opened one: whom to ask about, one at a time, and what a
 * tap on Show sends.
 *
 * The question is for this time only. A share it left undone is in [PendingShares], as every other one, and names the one
 * person left out. Show and its Retry read the moment and the connections just before they write, and add that person to
 * whoever sees it by then: an older set is never sent again.
 *
 * The page runs [show] and [retry] to their end, whatever becomes of it. Main thread only.
 */
class ShowToOneMore internal constructor(
    private val connectionsService: ConnectionsServicing,
    private val moments: MomentReadServicing,
    private val writes: MomentWriteServicing,
    private val audiences: AudienceKnowledge,
    private val pendings: PendingShares,
    private val pathChanges: PathChanges,
) {
    private val mutableState = MutableStateFlow(ShowToState())
    val state: StateFlow<ShowToState> = mutableState.asStateFlow()

    private var momentId = ""
    private var era = pendings.era

    /** Another moment starts from nothing but what is owed to it. */
    fun start(id: String) {
        momentId = id
        era = pendings.era
        val pending = pendings.get(id)
        mutableState.value = ShowToState(owed = pending?.adds, isOwedUnsure = pending?.choice?.isUnchecked == true)
    }

    // ---- Who was noted ----

    /** A Done of "Who was there?" noted [souls]. Without the lists nothing is asked. */
    suspend fun offer(souls: List<String>) {
        if (souls.isEmpty()) return
        val id = momentId
        mutableState.update { it.offering(souls) }
        runCatchingCancellable {
            coroutineScope {
                val links = async { connectionsService.soulLinks() }
                val connections = async { connectionsService.list() }
                links.await() to connections.await()
            }
        }.onSuccess { (links, connections) ->
            if (id == momentId) mutableState.update { it.knowing(links, connections) }
        }.onFailure { failure ->
            logFailure(TAG, "whom to show a moment to is not known", failure, Log.WARN)
            // Asked much later, by another Done, it would come from nowhere.
            if (id == momentId) mutableState.update { it.without(souls.toSet()) }
        }
    }

    /** Whom the moment holds, as just written: whoever was taken off is not asked about. */
    fun peopleSaved(people: List<String>) {
        val owed = state.value.owed
        mutableState.update { it.keeping(people.toSet()) }
        // A share without an answer may have landed: only a read ends that one.
        if (owed != null && owed.soulId !in people && !state.value.isRunning && !state.value.isOwedUnsure) forget()
    }

    /** Who sees the moment was read, or saved from elsewhere. */
    fun settle(known: MomentSharing) {
        val now = state.value
        if (now.isRunning || now.owed == null) return
        if (PendingShare(adds = now.owed).isOwed(known)) hold(momentId, now.owed, isUnsure = false) else forget()
    }

    /** What is owed is given up: another choice was made of who sees the moment. */
    fun forget() {
        if (state.value.owed == null) return
        pendings.clear(momentId)
        mutableState.update { it.copy(owed = null, isOwedUnsure = false) }
    }

    // ---- Answers ----

    fun decline(proposal: ShowProposal) {
        if (state.value.isRunning) return
        mutableState.update { it.without(setOf(proposal.soulId)).copy(isSomeoneGone = false, problemOf = null) }
    }

    /** The question has its answer: its spinner turns from the tap, whatever the page has to do before [show]. */
    fun begin(
        proposal: ShowProposal,
        moment: MomentDetail,
    ): Boolean {
        if (state.value.isRunning || state.value.question(moment) != proposal) return false
        mutableState.update { it.copy(isRunning = true, sending = proposal, isSomeoneGone = false, problemOf = null) }
        return true
    }

    /** As [begin], for [person], whom a share was refused and whom the line names. Lost, only a check may settle it. */
    fun beginRetry(person: AddedPerson): Boolean {
        val now = state.value
        if (now.isRunning || now.owed != person || now.isOwedUnsure) return false
        mutableState.update { it.copy(isRunning = true, isSomeoneGone = false, problemOf = null) }
        return true
    }

    /** What had to come first did not: nothing is sent, and the question stays. */
    fun release() = mutableState.update { it.copy(isRunning = false, sending = null) }

    /** Sends what [begin] or [beginRetry] took up. */
    suspend fun send(): ShowOutcome {
        val now = state.value
        // Taken once: whatever the page opens meanwhile, this is about one moment.
        val id = momentId
        val person =
            now.sending?.let { AddedPerson(it.soulId, it.connection.connectionId, it.connection.peer.displayName) }
                ?: now.owed
        try {
            return if (now.isRunning && person != null) add(id, person) else ShowOutcome.Nothing
        } finally {
            release()
        }
    }

    private suspend fun add(
        id: String,
        person: AddedPerson,
    ): ShowOutcome {
        val (moment, connections) =
            runCatchingCancellable { readNow(id) }.getOrElse { failure ->
                logFailure(TAG, "the reads before a share failed", failure)
                return if (failure is NoSuchElementException) ShowOutcome.Gone else problem(id, person)
            }
        // Taken off elsewhere: nobody is left to ask for.
        if (moment.people.none { it.id == person.soulId }) return leave(id, person)
        return when (val answer = acceptShow(moment, person.connectionId, connections)) {
            null -> problem(id, person)
            ShowAnswer.Seen -> leave(id, person)
            ShowAnswer.NotConnected -> leave(id, person, isGone = true)
            is ShowAnswer.Sheet -> {
                leave(id, person)
                ShowOutcome.Sheet(moment, answer.connection)
            }
            is ShowAnswer.Share -> share(id, answer.sharing, person)
        }
    }

    private suspend fun readNow(id: String): Pair<MomentDetail, List<Connection>> =
        coroutineScope {
            // On its own: a moment that is gone must be told from a list that did not come.
            val list = async { runCatchingCancellable { connectionsService.list() } }
            val moment = audiences.read(id, isAsked = true) { moments.loadMoment(id) }
            moment to list.await().getOrThrow()
        }

    private suspend fun share(
        id: String,
        sharing: MomentSharing,
        person: AddedPerson,
    ): ShowOutcome {
        try {
            audiences.send(id, sharing) { writes.setAudience(id, sharing) }
        } catch (failure: Exception) {
            // A cancellation too: nothing cancels this, so it is the request that was dropped, answer unknown.
            logFailure(TAG, "set_moment_audience failed", failure)
            return when {
                !failure.isRefusal() -> {
                    owe(id, person, isUnsure = true)
                    tellPath(id)
                    ShowOutcome.Unchecked
                }
                failure.isConnectionGone() && isGone(person) -> leave(id, person, isGone = true)
                !failure.isConnectionGone() && failure.toDataError() == DataError.NotFound -> ShowOutcome.Gone
                else -> {
                    owe(id, person, isUnsure = false)
                    ShowOutcome.Nothing
                }
            }
        }
        leave(id, person)
        // The moment is shared: whatever was still to be is over.
        pendings.clear(id)
        tellPath(id)
        return ShowOutcome.Shown
    }

    /** From here and not from the page, which may be gone: another moment pressed in the list beside it takes its place. */
    private fun tellPath(id: String) = pathChanges.send(PathChange.Audience(id))

    /** The server says that someone is gone, not who. */
    private suspend fun isGone(person: AddedPerson): Boolean =
        runCatchingCancellable { connectionsService.list() }.getOrNull()?.none { it.connectionId == person.connectionId } == true

    private fun owe(
        id: String,
        person: AddedPerson,
        isUnsure: Boolean,
    ) {
        hold(id, person, isUnsure)
        mutableState.update { it.without(setOf(person.soulId)).copy(failures = it.failures + 1) }
    }

    private fun hold(
        id: String,
        person: AddedPerson,
        isUnsure: Boolean,
    ) {
        pendings.set(id, PendingShare(SharingChoiceState(isUnchecked = isUnsure), person), era)
        mutableState.update { it.copy(owed = person, isOwedUnsure = isUnsure) }
    }

    /** The question stays, or what is owed does. A moment that could not be read is said by the page: nobody knows who sees it. */
    private fun problem(
        id: String,
        person: AddedPerson,
    ): ShowOutcome {
        val isSaid = audiences.isUnsure(id)
        mutableState.update { it.copy(problemOf = person.soulId.takeIf { _ -> it.owed == null && !isSaid }, failures = it.failures + 1) }
        return ShowOutcome.Nothing
    }

    /** Nothing more to send for them. */
    private fun leave(
        id: String,
        person: AddedPerson,
        isGone: Boolean = false,
    ): ShowOutcome {
        // Another share that did not go through is not theirs to end.
        if (state.value.owed != null) pendings.clear(id)
        mutableState.update {
            it.without(setOf(person.soulId)).copy(
                owed = null,
                isOwedUnsure = false,
                isSomeoneGone = isGone,
                failures = if (isGone) it.failures + 1 else it.failures,
            )
        }
        return ShowOutcome.Nothing
    }
}
