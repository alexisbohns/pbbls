package app.pbbls.android.features.profile

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.R
import app.pbbls.android.core.common.UiEffects
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ConnectionsServicing
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.SoulLinkRefusal
import app.pbbls.android.core.data.connectionOf
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.matching
import app.pbbls.android.core.data.otherOn
import app.pbbls.android.core.data.soulLinkErrorMessage
import app.pbbls.android.core.model.SoulLink
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val TAG = "soul-connection"

/** Which connection a person is (F16), for the row on their page and the sheet it opens. */
@Immutable
data class SoulConnectionState(
    val soulId: String = "",
    val connections: List<Connection> = emptyList(),
    val links: List<SoulLink> = emptyList(),
    /** False until both lists are read, or when a first read failed. */
    val isLoaded: Boolean = false,
    /** The sheet is open. */
    val isPicking: Boolean = false,
    /** The row picked in the sheet, not saved yet. */
    val pickedId: String? = null,
    val isSaving: Boolean = false,
    @StringRes val linkErrorRes: Int? = null,
    @StringRes val unlinkErrorRes: Int? = null,
    /** How many writes failed: one that fails like the last is said again. */
    val failures: Int = 0,
) {
    val linked: Connection? get() = links.connectionOf(soulId, connections)

    /** Without a connection, or until they are read, there is nothing to ask. */
    val showsRow: Boolean get() = isLoaded && connections.isNotEmpty()

    val canLink: Boolean get() = !isSaving && pickedId != null && pickedId != linked?.connectionId

    /** The other person this connection already is, who keeps it. */
    fun taken(connectionId: String): SoulLink? = links.otherOn(connectionId, soulId)
}

/** The link was written, or undone. */
data object SoulConnectionChanged

/** Nothing is written before Link, and nothing is shared from here. Scoped to the person's page (iOS `SoulConnectionModel`). */
@HiltViewModel
class SoulConnectionViewModel
    @Inject
    constructor(
        private val service: ConnectionsServicing,
        private val haptics: HapticsPreference,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(SoulConnectionState())
        val uiState: StateFlow<SoulConnectionState> = _uiState.asStateFlow()

        private val effectsOut = UiEffects<SoulConnectionChanged>(viewModelScope)
        val effects: Flow<SoulConnectionChanged> = effectsOut.flow

        /** Pebbles' haptics switch (#1242 D23). */
        val hapticsOn: Boolean get() = haptics.isOn

        private val state get() = _uiState.value

        /** Counts the writes, so a read started before one never puts its old links back. */
        private var writes = 0
        private var loadJob: Job? = null
        private var resumeCount = 0
        private var isInviting = false

        fun start(soulId: String) {
            if (state.soulId == soulId) return
            _uiState.value = SoulConnectionState(soulId)
            load()
        }

        /** Someone may have accepted an invite, or a link been changed elsewhere. The first resume follows [start]'s load. */
        fun onResumed() {
            resumeCount += 1
            if (resumeCount == 1) return
            load()
            if (isInviting) {
                isInviting = false
                _uiState.update { it.copy(isPicking = true) }
            }
        }

        /** Each opening starts on the current link, else on the connection with the same name. */
        fun openSheet(name: String) {
            if (state.isSaving) return
            _uiState.update {
                it.copy(
                    isPicking = true,
                    pickedId = (it.linked ?: it.links.matching(name, it.connections))?.connectionId,
                    linkErrorRes = null,
                    unlinkErrorRes = null,
                )
            }
        }

        fun closeSheet() {
            if (!state.isSaving) _uiState.update { it.copy(isPicking = false) }
        }

        /** The sheet comes back with its pick once the invite is left. */
        fun leaveToInvite() {
            if (state.isSaving) return
            isInviting = true
            closeSheet()
        }

        fun pick(connectionId: String) {
            if (state.isSaving || state.taken(connectionId) != null) return
            _uiState.update { it.copy(pickedId = connectionId, linkErrorRes = null) }
        }

        /** A refusal keeps the sheet open and says why. */
        fun link() {
            val picked = state.pickedId?.takeIf { state.canLink } ?: return
            write(picked) { failure ->
                logFailure(TAG, "link_soul failed", failure)
                _uiState.update {
                    it.copy(linkErrorRes = soulLinkErrorMessage(failure, R.string.soul_link_error), failures = it.failures + 1)
                }
                // The list shown was out of date: someone left, or was linked elsewhere.
                if (SoulLinkRefusal.of(failure) != null) load()
            }
        }

        /** Undo, on the line that names [connection]: the link to anyone else is not its own to undo. */
        fun unlink(connection: Connection) {
            if (state.isSaving || state.linked?.connectionId != connection.connectionId) return
            write(null) { failure ->
                logFailure(TAG, "link_soul failed to undo", failure)
                _uiState.update {
                    it.copy(unlinkErrorRes = soulLinkErrorMessage(failure, R.string.soul_link_undo_error), failures = it.failures + 1)
                }
            }
        }

        private fun write(
            connectionId: String?,
            onFailure: (Throwable) -> Unit,
        ) {
            _uiState.update { it.copy(isSaving = true, linkErrorRes = null, unlinkErrorRes = null) }
            viewModelScope.launch {
                withContext(NonCancellable) {
                    runCatchingCancellable { service.linkSoul(state.soulId, connectionId) }
                        .onSuccess {
                            writes += 1
                            _uiState.update { now ->
                                now.copy(
                                    links = now.links.map { if (it.id == now.soulId) it.copy(connectionId = connectionId) else it },
                                    isPicking = false,
                                )
                            }
                            effectsOut.emit(SoulConnectionChanged)
                        }.onFailure(onFailure)
                    _uiState.update { it.copy(isSaving = false) }
                }
            }
        }

        /** A failed read keeps what was already on screen. */
        private fun load() {
            loadJob?.cancel()
            val writesBefore = writes
            loadJob =
                viewModelScope.launch {
                    runCatchingCancellable {
                        coroutineScope {
                            val connections = async { service.list() }
                            val links = async { service.soulLinks() }
                            connections.await() to links.await()
                        }
                    }.onSuccess { (connections, links) ->
                        _uiState.update {
                            val fresh =
                                it.copy(
                                    connections = connections,
                                    links = if (writes == writesBefore) links else it.links,
                                    isLoaded = true,
                                )
                            val stands =
                                fresh.connections.any { c ->
                                    c.connectionId == fresh.pickedId &&
                                        fresh.taken(c.connectionId) == null
                                }
                            if (stands) fresh else fresh.copy(pickedId = null)
                        }
                    }.onFailure { logFailure(TAG, "reading a person's link failed", it) }
                }
        }
    }
