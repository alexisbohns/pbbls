package app.pbbls.android.features.path

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.core.common.UiEffects
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.CompleteSnapshotStoring
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.delete
import app.pbbls.android.core.data.voice.VoiceMachineFactory
import app.pbbls.android.core.data.voice.VoicePlayer
import app.pbbls.android.core.data.voice.VoicePlayerState
import app.pbbls.android.core.model.MomentDeleteChoice
import app.pbbls.android.core.model.MomentDetail
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val TAG = "pebble-detail"

sealed interface PebbleDetailUiState {
    data object Loading : PebbleDetailUiState

    data object Error : PebbleDetailUiState

    /**
     * @property completing a refresh found a pebble on this moment while it was bare: the
     *   card prints into the bare page's place (pebble card spec §Completion) until the
     *   screen reports it shown ([PebbleDetailViewModel.onCompletionShown]). State, not an
     *   effect, so the frame that brings the pebble is the frame that starts the print: no
     *   frame of the resting card comes before it, whatever order the collectors run in.
     */
    data class Content(
        val detail: MomentDetail,
        val completing: Boolean = false,
        /**
         * A bare moment has Complete answers kept on this device (✕ from the flow keeps them): the page says
         * "You started this" and offers Continue (record-flow D14). Read at each load and resume, never per frame.
         */
        val hasDraft: Boolean = false,
    ) : PebbleDetailUiState
}

sealed interface PebbleDetailEffect {
    /** The moment is gone (`delete_moment`): the page closes. */
    data object MomentDeleted : PebbleDetailEffect
}

/**
 * State holder for the moment read page (#849, #852, #1048). The key carries
 * a moment id; the moment may have no pebble yet.
 *
 * What it fixes is rotation: the load lived in a `LaunchedEffect` over
 * `remember(pebbleId)`, so turning the phone re-fetched the moment and flashed
 * the spinner back over a page the user was reading.
 *
 * Edit moment and Edit pebble are separate entries (#852, R5), with no
 * callback back into this instance, so an edit made there has to be picked up
 * by [onResumed] — same
 * mechanism as `SoulDetailViewModel.onResumed`.
 *
 * Delete lives in the ⋮ menu (R7) and asks what to delete (R8): deleting the
 * moment closes the page ([PebbleDetailEffect.MomentDeleted]); deleting only
 * its pebble reloads it as a bare moment.
 *
 * Complete is an entry of its own too, so the same resume refresh is what
 * notices a bare moment that came back with a pebble: it publishes the pebble
 * already [PebbleDetailUiState.Content.completing] (pebble card spec §Completion),
 * and the flag holds through later refreshes until [onCompletionShown]. After
 * process death the ViewModel is fresh, with no bare moment before the pebble,
 * so a completion then shows the resting card without the print: an accepted
 * fallback.
 *
 * The moment's voice (M71, #1729) is heard through one [player], which only plays: nothing is signed or
 * fetched before the first [playVoice]. Every way out of the page silences it ([stopVoice]); so does a
 * refresh that brings another voice or none, or another moment ([start]); the page's screen decides the
 * rest (leaving, the app stopping). It is released with the ViewModel.
 */
@HiltViewModel
class PebbleDetailViewModel
    @Inject
    constructor(
        private val moments: MomentReadServicing,
        private val writes: MomentWriteServicing,
        private val snapshots: CompleteSnapshotStoring,
        private val supabase: SupabaseServicing,
        /**
         * The photo-ratio probe the card's recto reads (#1135), the same
         * process-wide cache the Spine fills, so a card opened from the Spine
         * finds its ratio already known.
         */
        val snapAspect: SnapAspectCache,
        machines: VoiceMachineFactory,
        private val haptics: HapticsPreference,
    ) : ViewModel() {
        /** The page's one player: the voice is only ever listened to here. */
        val player: VoicePlayer = machines.player(viewModelScope)

        /** Pebbles' haptics switch (#1242 D23), asked at each press so Settings applies at once. */
        val hapticsOn: Boolean get() = haptics.isOn

        private val _uiState = MutableStateFlow<PebbleDetailUiState>(PebbleDetailUiState.Loading)
        val uiState: StateFlow<PebbleDetailUiState> = _uiState.asStateFlow()

        private val _effects = UiEffects<PebbleDetailEffect>(viewModelScope)
        val effects: Flow<PebbleDetailEffect> = _effects.flow

        private val _pendingDelete = MutableStateFlow(false)
        val pendingDelete: StateFlow<Boolean> = _pendingDelete.asStateFlow()

        private val _didDeleteFail = MutableStateFlow(false)
        val didDeleteFail: StateFlow<Boolean> = _didDeleteFail.asStateFlow()

        private var momentId: String? = null
        private var detail: MomentDetail? = null
        private var hasDraft = false
        private var hasFailed = false
        private var isLoaded = false
        private var loadJob: Job? = null
        private var resumeCount = 0

        /** A completion the screen has not shown yet; cleared by [onCompletionShown]. */
        private var completing = false

        /** Load [id], unless it is the one already loaded. */
        fun start(id: String) {
            if (momentId == id) return
            momentId = id
            completing = false
            player.clear()
            load()
        }

        /**
         * The play key with nothing loaded: signs, downloads and plays the stored voice now. A voice
         * that did not load is tried again by [VoicePlayer.play], not here.
         */
        fun playVoice() {
            val voice = detail?.voice ?: return
            player.load(voice)
            // A load that failed on the spot is one press, not two: play would try it again.
            if (player.state.value != VoicePlayerState.Unavailable) player.play()
        }

        /** Every way out of the page, whatever the player is doing; a load in flight is cancelled. */
        fun stopVoice() = player.stop()

        fun retry() = load()

        /** The card has printed into its place (or landed there): the page is at rest. */
        fun onCompletionShown() {
            if (!completing) return
            completing = false
            publish()
        }

        /**
         * The entry came back to the foreground, e.g. from an edit entry popping
         * back onto this one. The first resume is skipped because [start] has
         * already loaded.
         */
        fun onResumed() {
            resumeCount += 1
            if (resumeCount > 1) {
                // A local read, before the network one: a ✕ from Complete is on screen at once, and offline too.
                detail?.let {
                    hasDraft = draftFor(it)
                    publish()
                }
                reload()
            }
        }

        /** A snapshot with nothing in it loads as null, by design: only answers worth keeping count. */
        private fun draftFor(moment: MomentDetail): Boolean =
            moment.pebble == null &&
                supabase.session
                    ?.user
                    ?.id
                    ?.let { owner -> snapshots.load(moment.id, owner) } != null

        private fun load() {
            val id = momentId ?: return
            loadJob?.cancel()
            _uiState.value = PebbleDetailUiState.Loading
            isLoaded = false
            loadJob = viewModelScope.launch { fetch(id) }
        }

        /** Refresh after a resume, keeping the content that is already on screen. */
        private fun reload() {
            val id = momentId ?: return
            loadJob?.cancel()
            loadJob = viewModelScope.launch { fetch(id) }
        }

        private suspend fun fetch(id: String) {
            runCatchingCancellable { moments.loadMoment(id) }
                .fold(
                    onSuccess = {
                        // Only a refresh of the same moment can complete it: a
                        // first load has nothing before it, and `start` with
                        // another id is a different moment.
                        val wasBare = detail?.let { before -> before.id == it.id && before.pebble == null } == true
                        // Another voice, or none, is not the one that was playing: it starts clean.
                        if (detail?.voice?.id != it.voice?.id) player.clear()
                        detail = it
                        // A snapshot with nothing in it loads as null, by design: only answers worth keeping count.
                        hasDraft = it.pebble == null &&
                            supabase.session
                                ?.user
                                ?.id
                                ?.let { owner -> snapshots.load(it.id, owner) } != null
                        hasFailed = false
                        isLoaded = true
                        if (wasBare && it.pebble != null) completing = true
                        if (it.pebble == null) completing = false
                    },
                    onFailure = {
                        Log.e(TAG, "moment load failed", it)
                        // A failed post-resume refresh keeps the detail that is
                        // already up, rather than replacing it with the error state.
                        if (!isLoaded) hasFailed = true
                    },
                )
            publish()
        }

        private fun publish() {
            val current = detail
            _uiState.value =
                when {
                    hasFailed -> PebbleDetailUiState.Error
                    !isLoaded || current == null -> PebbleDetailUiState.Loading
                    else -> PebbleDetailUiState.Content(current, completing = completing, hasDraft = hasDraft)
                }
        }

        override fun onCleared() = player.release()

        // MARK: - Delete

        fun requestDelete() {
            if (detail == null) return
            player.stop()
            _pendingDelete.value = true
        }

        fun cancelDelete() {
            _pendingDelete.value = false
        }

        fun dismissDeleteError() {
            _didDeleteFail.value = false
        }

        /**
         * The R8 choice. Uncancellable once sent: closing the page mid-request
         * must not skip the reload, or leave a write the server accepted unseen.
         */
        fun confirmDelete(choice: MomentDeleteChoice) {
            val target = detail ?: return
            _pendingDelete.value = false
            viewModelScope.launch {
                withContext(NonCancellable) {
                    runCatchingCancellable { writes.delete(target.id, target.pebble?.id, choice) }
                        .fold(
                            onSuccess = {
                                when (choice) {
                                    MomentDeleteChoice.MOMENT -> _effects.emit(PebbleDetailEffect.MomentDeleted)
                                    MomentDeleteChoice.PEBBLE_ONLY -> reload()
                                }
                            },
                            onFailure = {
                                Log.e(TAG, "delete ($choice) failed", it)
                                _didDeleteFail.value = true
                            },
                        )
                }
            }
        }
    }
