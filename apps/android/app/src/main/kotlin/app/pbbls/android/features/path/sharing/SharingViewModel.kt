package app.pbbls.android.features.path.sharing

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.R
import app.pbbls.android.core.common.UiEffects
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.ProfileServicing
import app.pbbls.android.core.data.isConnectionGone
import app.pbbls.android.core.data.isRefusal
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.toDataError
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.ui.momentWriteKnownErrorRes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val TAG = "sharing"

sealed interface SharingEffect {
    /** `set_moment_audience` landed. */
    data class Saved(
        val momentId: String,
        val sharing: MomentSharing,
    ) : SharingEffect

    /** A save's answer was lost: who sees [momentId] is not known until it is read again. */
    data class Unchecked(
        val momentId: String,
    ) : SharingEffect

    /** The moment could not be read, so there is no sheet to show. */
    data object Unavailable : SharingEffect
}

/**
 * Who sees a moment, for the screen that shows its row (#1852): the opened moment and the end of the Complete flow
 * each get one, scoped to their entry. It holds the sheet while it is up ([sheet]) and the names the row prints
 * ([connections]).
 */
@HiltViewModel
class SharingViewModel
    @Inject
    constructor(
        private val connectionsService: ConnectionsServicing,
        private val profiles: ProfileServicing,
        private val reads: MomentReadServicing,
        private val writes: MomentWriteServicing,
        private val audiences: AudienceKnowledge,
    ) : ViewModel() {
        private val _sheet = MutableStateFlow<SharingState?>(null)

        /** The open sheet; null when there is none. */
        val sheet: StateFlow<SharingState?> = _sheet.asStateFlow()

        private val _connections = MutableStateFlow<List<Connection>>(emptyList())

        /** The caller's connections as last read, for the names on the row. */
        val connections: StateFlow<List<Connection>> = _connections.asStateFlow()

        private val effectsOut = UiEffects<SharingEffect>(viewModelScope)
        val effects: Flow<SharingEffect> = effectsOut.flow

        private var opening: Job? = null
        private var naming: Job? = null

        /** The lists of people asked for, and the latest shown: an older one that answers late never brings someone back. */
        private var listsAsked = 0
        private var listShown = 0

        /** The row is about to print [sharing]: named people need their names. A failed read leaves "Some people". */
        fun nameRow(sharing: MomentSharing?) {
            val ids = sharing?.connectionIds.orEmpty()
            if (naming?.isActive == true || _connections.value.map { it.connectionId }.containsAll(ids)) return
            naming =
                viewModelScope.launch {
                    val turn = ++listsAsked
                    runCatchingCancellable { connectionsService.list() }
                        .onSuccess { if (isLatest(turn)) _connections.value = it }
                        .onFailure { logFailure(TAG, "names for the sharing row failed", it, Log.WARN) }
                }
        }

        /** Opens on [detail]; one that does not say who sees it is read again first. */
        fun open(
            detail: MomentDetail,
            root: SharingPage,
            /** Someone to find picked there. */
            picked: Connection? = null,
        ) {
            if (_sheet.value != null) return
            // Never from Only you by default: who sees the moment is read first.
            val saved = detail.sharing ?: return open(detail.id, root, picked)
            _sheet.value = SharingState.of(detail, saved, root, picked)
            if (detail.snaps.isNotEmpty()) {
                viewModelScope.launch {
                    val usual = profiles.readUsualPhotoAnswer()
                    edit(detail.id) { it.copy(photo = it.photo.copy(usual = usual)) }
                }
            }
            viewModelScope.launch { loadPeople(detail.id) }
        }

        /** Reads the moment first, for a screen that does not hold it as it stands: the sheet starts from who sees it now. */
        fun open(
            momentId: String,
            root: SharingPage,
            picked: Connection? = null,
        ) {
            if (opening?.isActive == true) return
            opening =
                viewModelScope.launch {
                    runCatchingCancellable {
                        val detail = audiences.read(momentId, isAsked = true) { reads.loadMoment(momentId) }
                        // A share crossed this read and has no answer, or this build does not know the level: nobody can
                        // say what the sheet should start from.
                        detail.withSharing(checkNotNull(audiences.of(momentId)) { "who sees the moment is not known" })
                    }.onSuccess { open(it, root, picked) }
                        .onFailure {
                            logFailure(TAG, "moment read for the sharing sheet failed", it)
                            effectsOut.emit(SharingEffect.Unavailable)
                        }
                }
        }

        fun show(page: SharingPage) = change { it.copy(page = page) }

        fun choose(level: MomentAudience) =
            change {
                it.copy(level = level, page = if (level == MomentAudience.PEOPLE) SharingPage.PEOPLE else it.page, errorRes = null)
            }

        fun toggle(connectionId: String) =
            change {
                val ids = it.selectedIds
                it.copy(selectedIds = if (connectionId in ids) ids - connectionId else ids + connectionId, errorRes = null)
            }

        fun answerPhoto(share: Boolean) = change { it.copy(photo = it.photo.copy(picked = share)) }

        fun retryPeople() {
            val id = _sheet.value?.momentId ?: return
            edit(id) { it.copy(people = PeoplePhase.LOADING) }
            viewModelScope.launch { loadPeople(id) }
        }

        /** Back: the page before, else out of the sheet. */
        fun back() {
            val previous = _sheet.value?.previousPage
            if (previous != null) show(previous) else close()
        }

        /** Ignored while a save runs: what it did must be said. */
        fun close() {
            if (_sheet.value?.isSaving == false) _sheet.value = null
        }

        fun save() {
            val state = _sheet.value ?: return
            if (!state.canSave) return
            val choice = state.choice
            _sheet.value = state.copy(isSaving = true, errorRes = null)
            viewModelScope.launch {
                withContext(NonCancellable) {
                    runCatchingCancellable {
                        audiences.send(state.momentId, choice) { writes.setAudience(state.momentId, choice) }
                    }.onSuccess {
                        if (state.asksPhoto) profiles.remember(state.photo)
                        _sheet.value = null
                        effectsOut.emit(SharingEffect.Saved(state.momentId, choice))
                    }.onFailure { onSaveFailed(state, it) }
                }
            }
        }

        /** Someone gone leaves the list and the choice: the server says it of someone, and the people read again tell who. */
        private suspend fun onSaveFailed(
            state: SharingState,
            failure: Throwable,
        ) {
            logFailure(TAG, "set_moment_audience failed", failure)
            val someoneIsGone = failure.isConnectionGone()
            if (someoneIsGone) {
                // The only one picked is the one gone, whatever the read below answers.
                state.selectedIds.singleOrNull()?.let { gone -> edit(state.momentId) { it.without(gone) } }
                loadPeople(state.momentId)
            }
            val isLost = !failure.isRefusal()
            edit(state.momentId) {
                val isUnchecked = it.isUnchecked || isLost
                it.copy(
                    isSaving = false,
                    isUnchecked = isUnchecked,
                    failures = it.failures + 1,
                    errorRes =
                        when {
                            someoneIsGone -> R.string.sharing_error_person_gone
                            // Without an answer the change may have landed: "nothing changed" is only for a refusal.
                            else ->
                                momentWriteKnownErrorRes(failure.toDataError())
                                    ?: if (isUnchecked) R.string.sharing_unchecked else R.string.sharing_error
                        },
                )
            }
            if (isLost) effectsOut.emit(SharingEffect.Unchecked(state.momentId))
        }

        private fun isLatest(turn: Int): Boolean = (turn >= listShown).also { if (it) listShown = turn }

        private suspend fun loadPeople(momentId: String) {
            val turn = ++listsAsked
            runCatchingCancellable { connectionsService.list() }
                .onSuccess { people ->
                    if (!isLatest(turn)) return
                    _connections.value = people
                    val known = people.mapTo(mutableSetOf()) { it.connectionId }
                    // Someone removed since: the server would refuse the whole choice.
                    edit(momentId) {
                        it.copy(connections = people, people = PeoplePhase.LOADED, selectedIds = it.selectedIds intersect known)
                    }
                }.onFailure { failure ->
                    logFailure(TAG, "connections for sharing failed", failure)
                    // A list already read stands.
                    edit(
                        momentId,
                    ) { if (it.connections.isEmpty()) it.copy(people = PeoplePhase.FAILED) else it.copy(people = PeoplePhase.LOADED) }
                }
        }

        private fun SharingState.without(connectionId: String): SharingState {
            // A list on its way is older than what the server just said.
            listShown = listsAsked + 1
            val left = connections.filter { it.connectionId != connectionId }
            _connections.value = left
            return copy(connections = left, selectedIds = selectedIds - connectionId)
        }

        /** What a tap changes: nothing while the save is on its way. */
        private fun change(transform: (SharingState) -> SharingState) =
            _sheet.update { state -> state?.let { if (it.isSaving) it else transform(it) } }

        /** What a read or a write brings back, if its sheet is still up. */
        private fun edit(
            momentId: String,
            transform: (SharingState) -> SharingState,
        ) = _sheet.update { state -> state?.let { if (it.momentId == momentId) transform(it) else it } }
    }
