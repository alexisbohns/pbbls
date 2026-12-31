package app.pbbls.android.features.path.sharing

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.ProfileServicing
import app.pbbls.android.core.data.isConnectionGone
import app.pbbls.android.core.data.isRefusal
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentSharing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val TAG = "sharing-choice"

/** What became of one share. */
enum class ShareOutcome {
    /** The moment is seen by who the button named; at Me, nothing had to be sent. */
    Shared,

    /** The server said no: the moment is seen by who saw it before, and Retry may follow. */
    Refused,

    /** The answer was lost: it may be shared or not, and nothing may be said of it until it has been read. */
    Unchecked,

    /** Someone picked is no longer a connection and has left the pick. Nothing was shared: the button asks again. */
    PersonGone,
}

/** The server's answer to whom to suggest; null [ids] when it could not say. */
@Immutable
data class SuggestionAnswer(
    val ids: List<String>?,
)

/** The choice as it stands on screen. */
@Immutable
data class SharingChoiceState(
    val hasPhoto: Boolean = false,
    /** The moment has a name or words: something to show without its photo. */
    val hasText: Boolean = false,
    /** Never shown to anyone: it only changes what is said when there is nothing to show. */
    val hasVoice: Boolean = false,
    /** Null while they are not known, which is not "no connection". */
    val connections: List<Connection>? = null,
    val people: PeoplePhase = PeoplePhase.LOADING,
    /** Null until the first answer: drawing a guess before it would swap the faces under a finger. */
    val suggested: SuggestionAnswer? = null,
    val pick: Pick = Pick.ME,
    val photo: PhotoAnswer = PhotoAnswer(),
    /** Who sees the moment on the server, as far as this phone was told: not to be printed while [isUnchecked]. */
    val saved: MomentSharing = MomentSharing.ONLY_ME,
    /** The button was pressed: nothing changes until its outcome. */
    val isHeld: Boolean = false,
    /** A share's answer was lost and the moment has not been read since. */
    val isUnchecked: Boolean = false,
    /**
     * A share was refused and the page's line cannot say who it was for: someone picked has no known name, or someone is
     * gone and the list could not be read again. Nothing is tried again before [SharingChoice.readPeople].
     */
    val mustReadPeople: Boolean = false,
) {
    /** The server said there is none: Other then opens the invite screen. */
    val hasNoConnection: Boolean get() = connections?.isEmpty() == true

    val suggestions: List<String> by lazy {
        suggested?.let { orderSuggestions(it.ids, connections.orEmpty()) }.orEmpty()
    }

    val faces: List<Face> by lazy { facesFor(pick, connections?.map { it.connectionId }, suggestions) }

    /** The photo question applies: the moment has one, and someone else can see it. */
    val asksPhoto: Boolean get() = hasPhoto && !pick.isMe

    /** Only the photo answer is missing, and the person can give it now: the button leads to the question. */
    val waitsForPhotoAnswer: Boolean get() = asksPhoto && !photo.isLoading && photo.value == null

    /** Shared, but with nothing in it for anyone else to see. Not said while the photo question is still open. */
    val showsNothing: Boolean get() = !pick.isMe && !hasText && (!asksPhoto || photo.value == false)

    /** The choice is complete, for the button to be pressed. */
    val isReady: Boolean get() = (!asksPhoto || photo.value != null) && !showsNothing

    val sharing: MomentSharing
        get() = MomentSharing.of(pick.level, pick.people.toSet(), photosShared = asksPhoto && photo.value == true)

    val changed: Boolean get() = sharing != saved

    /** Everyone picked one by one is a connection with a name. */
    internal val namesEveryone: Boolean
        get() =
            pick.people.all { id ->
                connections.orEmpty().any { it.connectionId == id && !it.peer.displayName.isNullOrBlank() }
            }
}

/** Makes the choice of one page. */
class SharingChoiceFactory
    @Inject
    constructor(
        private val connections: ConnectionsServicing,
        private val profiles: ProfileServicing,
        private val writes: MomentWriteServicing,
        private val audiences: AudienceKnowledge,
    ) {
        /** [scope] is the ViewModel's. */
        fun create(scope: CoroutineScope) = SharingChoice(connections, profiles, writes, audiences, scope)
    }

/**
 * Who sees one moment, while the person is choosing at the button that keeps or shows it (F7 to F13). The moment page
 * and the kept page each own one; the sheet has its own state ([SharingViewModel]).
 *
 * It starts at Me with no photo answer, always. A share is never restored, so nothing here may go to disk or to the
 * saved state: a page that comes back makes a new one. A share that did not go through is handed to the kept page in
 * memory alone ([resume]).
 *
 * The page calls [load] once it is up, [contentChanged] whenever its moment changes, [hold] at the press, then [share]
 * once the moment is kept, or [release] when it could not be. After [ShareOutcome.Unchecked] it reads the moment and
 * gives [momentRead] what it found.
 *
 * Main thread only.
 */
@Stable
class SharingChoice internal constructor(
    private val connectionsService: ConnectionsServicing,
    private val profiles: ProfileServicing,
    private val writes: MomentWriteServicing,
    private val audiences: AudienceKnowledge,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow(SharingChoiceState())
    val state: StateFlow<SharingChoiceState> = mutableState.asStateFlow()

    /** Who the button named when it was pressed. */
    private var asked: Pick? = null
    private var sharing: Deferred<ShareOutcome>? = null
    private var suggesting: Job? = null
    private var askingUsual: Job? = null

    /** Lists of connections are numbered as they leave, so an older one landing late is left aside. */
    private var listsAsked = 0
    private var listShown = 0

    // ---- What the page brings ----

    /**
     * Reads the connections and who to suggest. Again after a failure, when a connection may have been made, or when
     * who was there changed. [momentId] is null while the moment is not kept.
     */
    fun load(momentId: String? = null) {
        mutableState.update { if (it.connections == null) it.copy(people = PeoplePhase.LOADING) else it }
        scope.launch { readConnections() }
        suggesting?.cancel()
        suggesting = scope.launch { readSuggestions(momentId) }
    }

    /** What the moment holds now. The photo answer is about the moment, so it stays whatever happens to its photo. */
    fun contentChanged(
        name: String?,
        words: String?,
        hasPhoto: Boolean,
        hasVoice: Boolean,
    ) {
        mutableState.update {
            it.copy(hasPhoto = hasPhoto, hasText = !name.isNullOrBlank() || !words.isNullOrBlank(), hasVoice = hasVoice)
        }
        // Known already: the choice was taken up, and keeps the answer it was pressed with.
        if (hasPhoto && askingUsual == null && state.value.photo.usual !is PhotoAnswer.Usual.Known) {
            askingUsual =
                scope.launch {
                    val usual = profiles.readUsualPhotoAnswer()
                    mutableState.update { it.copy(photo = it.photo.copy(usual = usual)) }
                }
        }
    }

    /**
     * The moment as the server has it: this alone ends [SharingChoiceState.isUnchecked]. The read must have left after
     * the lost answer. Null, a level this app does not know, settles nothing.
     */
    fun momentRead(sharing: MomentSharing?) {
        if (sharing == null || state.value.isHeld) return
        mutableState.update { it.copy(saved = sharing, isUnchecked = false) }
    }

    /**
     * Takes up a share that did not go through where another page left it: who it was for, the photo's answer, the names
     * known then, and whether its answer was lost. Pressed without a photo, it stays without one that came since. Only
     * the memory of this process may bring one.
     */
    fun resume(pending: SharingChoiceState) {
        if (state.value.isHeld) return
        mutableState.value =
            pending.copy(isHeld = false, photo = if (pending.hasPhoto) pending.photo else PhotoAnswer(current = false))
    }

    /** Shows the moment to [added] too, beside [seenBy], who see it now with the photo or without: that stays theirs. */
    fun resumeAdding(
        added: String,
        seenBy: MomentSharing,
    ) {
        if (state.value.isHeld) return
        mutableState.update {
            it.copy(
                pick = Pick(MomentAudience.PEOPLE, (seenBy.connectionIds + added).toList()),
                photo = if (seenBy.isShared) it.photo.copy(current = seenBy.photosShared, picked = null) else it.photo,
                saved = seenBy,
                isUnchecked = false,
            )
        }
    }

    // ---- What the person taps ----

    fun tapPerson(id: String) = change { it.copy(pick = it.pick.afterPersonTap(id)) }

    /** Me, Connections or Public: each replaces everyone picked. */
    fun choose(level: MomentAudience) = change { it.copy(pick = Pick(level, emptyList())) }

    fun answerPhoto(share: Boolean) = change { it.copy(photo = it.photo.copy(picked = share)) }

    /** Nothing changes between the press and its outcome, nor while no one can say who sees the moment. */
    private fun change(transform: (SharingChoiceState) -> SharingChoiceState) =
        mutableState.update { if (it.isHeld || it.isUnchecked) it else transform(it) }

    // ---- The button ----

    /**
     * The press: from here to the end of [share], no tap changes who the button named. False when a press is already
     * on its way or the moment has to be read first; the page then does nothing.
     */
    fun hold(): Boolean {
        val now = state.value
        if (now.isHeld || now.isUnchecked) return false
        asked = now.pick
        mutableState.update { it.copy(isHeld = true) }
        return true
    }

    /** The moment could not be kept, so there is nothing to share. */
    fun release() {
        if (sharing?.isActive == true) return
        asked = null
        mutableState.update { it.copy(isHeld = false) }
    }

    /**
     * Shows the kept moment to who was picked. A second call while one runs waits for the same outcome. It finishes even
     * if the page closes.
     */
    suspend fun share(momentId: String): ShareOutcome {
        sharing?.takeIf { it.isActive }?.let { return it.await() }
        if (state.value.isUnchecked) return ShareOutcome.Unchecked
        hold()
        val running =
            scope.async(start = CoroutineStart.UNDISPATCHED) {
                withContext(NonCancellable) { send(momentId) }
            }
        sharing = running
        return running.await()
    }

    private suspend fun send(momentId: String): ShareOutcome {
        val outcome = write(momentId, state.value)
        asked = null
        mutableState.update {
            it.copy(
                isHeld = false,
                isUnchecked = outcome == ShareOutcome.Unchecked,
                mustReadPeople = outcome == ShareOutcome.Refused && (it.mustReadPeople || !it.namesEveryone),
            )
        }
        return outcome
    }

    private suspend fun write(
        momentId: String,
        now: SharingChoiceState,
    ): ShareOutcome {
        // Someone left the pick after the press: the button had named them too.
        if (now.pick != asked) return ShareOutcome.PersonGone
        if (!now.changed) return ShareOutcome.Shared
        try {
            audiences.send(momentId, now.sharing) { writes.setAudience(momentId, now.sharing) }
        } catch (failure: Exception) {
            // A cancellation too: nothing cancels this block, so it is the request that was dropped, answer unknown.
            Log.e(TAG, "set_moment_audience failed", failure)
            return outcomeOf(failure)
        }
        mutableState.update { it.copy(saved = now.sharing) }
        // On its own: the page does not wait for it to say the moment is shared.
        if (now.asksPhoto) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                withContext(NonCancellable) { profiles.remember(now.photo) }
            }
        }
        return ShareOutcome.Shared
    }

    /** The server does not say who is gone, only that someone is: the list read again tells, or nobody else is dropped. */
    private suspend fun outcomeOf(failure: Exception): ShareOutcome {
        if (!failure.isRefusal()) return ShareOutcome.Unchecked
        if (failure.isConnectionGone()) {
            // The only one picked is the one gone, whatever the read below answers.
            asked?.people?.singleOrNull()?.let(::drop)
            mutableState.update { it.copy(mustReadPeople = true) }
            readConnections()
        }
        return if (state.value.pick != asked) ShareOutcome.PersonGone else ShareOutcome.Refused
    }

    private fun drop(gone: String) {
        // A list on its way is older than what the server just said.
        listShown = listsAsked + 1
        mutableState.update { now ->
            val left = now.connections?.filter { it.connectionId != gone }
            now.copy(connections = left, pick = if (left == null) Pick.ME else now.pick.among(left))
        }
    }

    // ---- Reads ----

    /** Before a refused share is tried again: whoever is gone leaves the pick, and the page's line names who is left. */
    suspend fun readPeople() = readConnections()

    private suspend fun readConnections() {
        val turn = ++listsAsked
        runCatchingCancellable { connectionsService.list() }
            .onSuccess { read ->
                if (turn < listShown) return
                listShown = turn
                mutableState.update {
                    it.copy(connections = read, people = PeoplePhase.LOADED, pick = it.pick.among(read), mustReadPeople = false)
                }
            }.onFailure { failure ->
                Log.e(TAG, "connections for sharing failed", failure)
                // A list already read stands.
                mutableState.update { if (it.connections == null) it.copy(people = PeoplePhase.FAILED) else it }
            }
    }

    private suspend fun readSuggestions(momentId: String?) {
        val answer =
            runCatchingCancellable { connectionsService.sharingSuggestions(momentId) }
                .onFailure { Log.w(TAG, "suggestions failed", it) }
                .getOrNull()
        mutableState.update {
            val shown = it.suggested
            when {
                shown == null -> it.copy(suggested = SuggestionAnswer(answer))
                answer == null -> it
                else ->
                    it.copy(
                        suggested =
                            SuggestionAnswer(serverAnswerAgain(shown.ids, answer, it.connections.orEmpty(), it.pick.people)),
                    )
            }
        }
    }
}

/** Someone removed since leaves the pick; the last one gone leaves Me. The level never widens. */
private fun Pick.among(connections: List<Connection>): Pick {
    if (level != MomentAudience.PEOPLE) return this
    val left = connectionIds.filter { id -> connections.any { it.connectionId == id } }
    return if (left.isEmpty()) Pick.ME else copy(connectionIds = left)
}
