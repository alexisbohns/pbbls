package app.pbbls.android.features.path

import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.core.common.UiEffects
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.CompleteSnapshotStoring
import app.pbbls.android.core.data.HapticsPreference
import app.pbbls.android.core.data.MomentReadServicing
import app.pbbls.android.core.data.MomentWriteServicing
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.SupabaseServicing
import app.pbbls.android.core.data.delete
import app.pbbls.android.core.data.forgetAnswers
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.voice.VoiceMachineFactory
import app.pbbls.android.core.data.voice.VoicePlayer
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.MomentDeleteChoice
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.SoulRef
import app.pbbls.android.di.DefaultDispatcher
import app.pbbls.android.features.path.card.block.WaxSealImages
import app.pbbls.android.features.path.card.block.logic.PebbleBlockContent
import app.pbbls.android.features.path.objects.choosing.CardChoiceModel
import app.pbbls.android.features.path.objects.choosing.CardChoicePhase
import app.pbbls.android.features.path.objects.choosing.CardChoiceState
import app.pbbls.android.features.path.objects.choosing.settleRatio
import app.pbbls.android.features.path.objects.forms.ObjectGrainTiles
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import app.pbbls.android.features.path.people.PeopleWrites
import app.pbbls.android.features.path.sharing.AudienceKnowledge
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

private const val TAG = "pebble-detail"

/** How long a page waits for its grain tiles, seals and stone, as the Path does for its first weeks' tiles. */
internal const val PAGE_WARM_WAIT_MS = 300L

sealed interface PebbleDetailUiState {
    data object Loading : PebbleDetailUiState

    data object Error : PebbleDetailUiState

    /**
     * @property completing a refresh found a pebble on this moment while it was bare: the
     *   mark prints onto the bare object in place (`MarkPrint`) until the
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
        /** Nobody can say who sees the moment, and a read could: the page says so and offers it ([PebbleDetailViewModel.checkAudience]). */
        val isAudienceUnsure: Boolean = false,
        val isCheckingAudience: Boolean = false,
        /** How many checks left it so: each is said. */
        val failedChecks: Int = 0,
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
         * The photo-ratio probe the held card reads (#1135), the same
         * process-wide cache the Spine fills, so a card opened from the Spine
         * finds its ratio already known.
         */
        val snapAspect: SnapAspectCache,
        machines: VoiceMachineFactory,
        private val haptics: HapticsPreference,
        /** What this page changed, for the Path beside it or under it to show at once. */
        private val pathChanges: PathChanges,
        /** The moment the Path pressed to open this page, drawn while the page loads ([PathSeeds]). */
        private val seeds: PathSeeds,
        /** The domains the block's seals are pressed with. */
        private val reference: ReferenceDataServicing,
        /** The grain tiles and wax seals the page draws are made here, off the main thread. */
        @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
        /** The people's writes under way, whichever screen made them. */
        private val peopleWrites: PeopleWrites = PeopleWrites(),
        /** Who sees the moment, for every label of the page: never the loaded moment's own columns. */
        private val audiences: AudienceKnowledge = AudienceKnowledge(),
    ) : ViewModel() {
        /** The page's one player: the voice is only ever listened to here. */
        val player: VoicePlayer = machines.player(viewModelScope)

        /** Pebbles' haptics switch (#1242 D23), asked at each press so Settings applies at once. */
        val hapticsOn: Boolean get() = haptics.isOn

        /** Moves when what can be said of who sees a moment does; [audienceOf] reads it. */
        val audiencesNamed: StateFlow<*> = audiences.named

        /** Who sees [id], for the page while it loads; null when nobody can say, and the page then says nothing. */
        fun audienceOf(id: String): MomentSharing? = audiences.of(id)

        private val _uiState = MutableStateFlow<PebbleDetailUiState>(PebbleDetailUiState.Loading)
        val uiState: StateFlow<PebbleDetailUiState> = _uiState.asStateFlow()

        private val _effects = UiEffects<PebbleDetailEffect>(viewModelScope)
        val effects: Flow<PebbleDetailEffect> = _effects.flow

        private val _pendingDelete = MutableStateFlow(false)
        val pendingDelete: StateFlow<Boolean> = _pendingDelete.asStateFlow()

        private val _didDeleteFail = MutableStateFlow(false)
        val didDeleteFail: StateFlow<Boolean> = _didDeleteFail.asStateFlow()

        private val _isDeleting = MutableStateFlow(false)

        /** A delete is on its way to the server: the page's menu rests. */
        val isDeleting: StateFlow<Boolean> = _isDeleting.asStateFlow()

        private val _cardChoice = MutableStateFlow<CardChoiceState?>(null)

        /** "Change card"'s picker while its sheet is up; null otherwise. */
        val cardChoice: StateFlow<CardChoiceState?> = _cardChoice.asStateFlow()

        private var card: CardChoiceModel? = null
        private var cardCollector: Job? = null

        /** A lost card save that no read has settled yet: a picker opened meanwhile does not know what is stored. */
        private var skinUnknown = false

        private var momentId: String? = null

        private var seed: PathMoment? = null
        private var seededId: String? = null

        /**
         * What the Path handed over for [id], taken from [PathSeeds] once and kept here, so the page's first frame (before
         * [start] has run) and every recomposition and recreation after it find the same moment; null for any other way in.
         */
        fun seedFor(id: String): PathMoment? {
            if (seededId != id) {
                seededId = id
                seed = seeds.take(id)
                // From now a press of this moment leaves no seed behind: its page is open.
                seeds.opened(id)
            }
            return seed
        }

        private var detail: MomentDetail? = null
        private var hasDraft = false
        private var hasFailed = false
        private var isLoaded = false
        private var loadJob: Job? = null
        private var checkJob: Job? = null
        private var failedChecks = 0
        private var resumeCount = 0

        /** A completion the screen has not shown yet; cleared by [onCompletionShown]. */
        private var completing = false

        /** The side the block asks its seals at, in px; 0 until the screen says, and no seal is made before. */
        private var sealSidePx = 0

        fun sizeSeals(sidePx: Int) {
            sealSidePx = sidePx
        }

        private var prepareStone: suspend (MomentDetail) -> Unit = {}

        /** How the screen has the block's stone drawn ahead, on the main thread: only it knows the page's width, theme and emotions. */
        fun dressStone(prepare: suspend (MomentDetail) -> Unit) {
            prepareStone = prepare
        }

        init {
            // Domains that arrive after the moment press its seals again (a seal is kept by its glyph too). The page does
            // not wait for this: it may draw, or wait on, the same seals on the main thread. Rare.
            viewModelScope.launch {
                snapshotFlow { reference.domains }.collect { domains ->
                    val moment = detail ?: return@collect
                    withContext(defaultDispatcher) { pressSeals(moment, domains, sealSidePx) }
                }
            }
            // Only the audience of what is drawn: a loaded moment still warming up is not published early.
            viewModelScope.launch {
                merge(audiences.named, audiences.unsure).collect {
                    _uiState.update {
                        if (it is PebbleDetailUiState.Content) {
                            it.copy(detail = it.detail.asKnown(), isAudienceUnsure = audiences.isUnsure(it.detail.id))
                        } else {
                            it
                        }
                    }
                }
            }
        }

        /** Load [id], unless it is the one already loaded. [isAsked]: the person opened it, the app did not land there. */
        fun start(
            id: String,
            isAsked: Boolean = true,
        ) {
            if (momentId == id) return
            momentId = id
            completing = false
            skinUnknown = false
            closeCard()
            player.clear()
            // A pebble's block draws fibre whatever the moment says, so its tile does not wait for the load.
            viewModelScope.launch(defaultDispatcher) { ObjectGrainTiles.prewarm(setOf(ObjectGrain.FIBRE)) }
            load(isAsked)
        }

        /**
         * The play key with nothing loaded: signs, downloads and plays the stored voice now. A voice
         * that did not load is tried again by [VoicePlayer.play], not here.
         */
        fun playVoice() {
            val voice = detail?.voice ?: return
            player.loadAndPlay(voice)
        }

        /** Every way out of the page, whatever the player is doing; a load in flight is cancelled. */
        fun stopVoice() = player.stop()

        fun retry() = load(isAsked = true)

        /** "Check again": reads the moment, for who sees it. */
        fun checkAudience() {
            if (checkJob?.isActive == true) return
            reload(isAsked = true)
            checkJob = loadJob
            loadJob?.invokeOnCompletion { given ->
                // Given up for another read, it says nothing.
                if (given == null && momentId?.let(audiences::isUnsure) == true) failedChecks += 1
                publish()
            }
            publish()
        }

        /** The mark has printed onto its object (or the page landed there): the page is at rest. */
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
                // Complete closed on a write of the people that had no answer.
                val id = momentId
                if (id != null && peopleWrites.takeStalePage(id)) {
                    onPeopleUnknown(id)
                    return
                }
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

        /** @param isAsked by the person, not by the page itself: see [AudienceKnowledge.read]. */
        private fun load(isAsked: Boolean = false) {
            val id = momentId ?: return
            loadJob?.cancel()
            _uiState.value = PebbleDetailUiState.Loading
            isLoaded = false
            loadJob = viewModelScope.launch { fetch(id, isAsked) }
        }

        /** Refresh after a resume, keeping the content that is already on screen. */
        private fun reload(isAsked: Boolean = false) {
            val id = momentId ?: return
            loadJob?.cancel()
            loadJob = viewModelScope.launch { fetch(id, isAsked) }
        }

        /** Until the load under way has answered, or the one that replaced it (a resume during the wait). */
        private suspend fun awaitLoad() {
            do {
                val job = loadJob
                job?.join()
            } while (job !== loadJob)
        }

        private suspend fun fetch(
            id: String,
            isAsked: Boolean,
        ) {
            peopleWrites.awaitIdle(id)
            runCatchingCancellable { audiences.read(id, isAsked) { moments.loadMoment(id) } }
                .fold(
                    onSuccess = {
                        // Only a refresh of the same moment can complete it: a
                        // first load has nothing before it, and `start` with
                        // another id is a different moment.
                        val wasBare = detail?.let { before -> before.id == it.id && before.pebble == null } == true
                        // Another voice, or none, is not the one that was playing: it starts clean.
                        if (detail?.voice?.id != it.voice?.id) player.clear()
                        detail = it
                        skinUnknown = false
                        settleCard(it)
                        if (it.pebble != null) {
                            supabase.session
                                ?.user
                                ?.id
                                ?.let { owner -> snapshots.forgetAnswers(it.id, owner) }
                        }
                        hasDraft = draftFor(it)
                        hasFailed = false
                        isLoaded = true
                        if (wasBare && it.pebble != null) completing = true
                        if (it.pebble == null) completing = false
                        warmPage(it)
                    },
                    onFailure = {
                        logFailure(TAG, "moment load failed", it)
                        // A failed post-resume refresh keeps the detail that is
                        // already up, rather than replacing it with the error state.
                        if (!isLoaded) hasFailed = true
                    },
                )
            publish()
        }

        /**
         * Makes what [moment]'s page draws before it draws it: its object's grain tiles and, for a pebble, the block's
         * pulp, wax seals and stone. A page opened before the Path has loaded would otherwise make the tiles and seals on
         * the main thread, and show the stone as a flat shape. A slow warm-up is not waited for past the cap.
         */
        private suspend fun warmPage(moment: MomentDetail) {
            val domains = reference.domains
            val sidePx = sealSidePx
            val stone = prepareStone
            val warmUp =
                viewModelScope.launch(defaultDispatcher) {
                    val model = MomentObjects.resolve(moment.pebble?.skin, { MomentObjectSnapshot.from(moment, null) })
                    ObjectGrainTiles.prewarm(if (moment.pebble == null) model.grains else model.grains + ObjectGrain.FIBRE)
                    pressSeals(moment, domains, sidePx)
                }
            // Asked for on the main thread, and drawn on its own: the two warm up side by side.
            val stoneWarmUp = viewModelScope.launch { stone(moment) }
            withTimeoutOrNull(PAGE_WARM_WAIT_MS) { joinAll(warmUp, stoneWarmUp) }
        }

        /** The block's own asks ([WaxSealImages] keeps them), so that it finds them made. */
        private fun pressSeals(
            moment: MomentDetail,
            domains: List<Domain>,
            sidePx: Int,
        ) {
            val pebble = moment.pebble ?: return
            if (sidePx <= 0) return
            pebble.domains.take(PebbleBlockContent.MAX_DOMAINS).forEach { domain ->
                val pressed = domains.firstOrNull { it.id == domain.id }
                WaxSealImages.image(domain.id, pressed?.strokes, pressed?.viewBox, sidePx)
            }
        }

        private fun MomentDetail.asKnown(): MomentDetail = withSharing(audiences.of(id))

        private fun publish() {
            val current = detail
            _uiState.value =
                when {
                    hasFailed -> PebbleDetailUiState.Error
                    !isLoaded || current == null -> PebbleDetailUiState.Loading
                    else ->
                        PebbleDetailUiState.Content(
                            detail = current.asKnown(),
                            completing = completing,
                            hasDraft = hasDraft,
                            isAudienceUnsure = audiences.isUnsure(current.id),
                            isCheckingAudience = checkJob?.isActive == true,
                            failedChecks = failedChecks,
                        )
                }
        }

        override fun onCleared() {
            seededId?.let(seeds::closed)
            player.release()
        }

        // MARK: - Change card (moment objects Decisions 6 and 12)

        /**
         * Opens the picker on the model the page draws now: a stored model the moment no longer meets, or none,
         * opens on its proposal, and keeping it saves nothing. A bare moment has no pebble to store a skin on.
         * [ratio] is the photo's ratio when the page already knows it; otherwise it settles after the sheet is up,
         * without moving the selection.
         */
        fun openCardChoice(ratio: Float?) {
            val current = detail ?: return
            val pebble = current.pebble ?: return
            if (card != null) return
            player.stop()
            val prefix = current.sortedSnaps.firstOrNull()?.storagePath
            val known = ratio ?: prefix?.let(snapAspect::cached)
            val model =
                CardChoiceModel(
                    momentId = current.id,
                    snapshot = MomentObjectSnapshot.from(current, known),
                    stored = pebble.skin,
                    storedUnknown = skinUnknown,
                    save = { writes.completePebble(it) },
                )
            card = model
            _cardChoice.value = model.state.value
            cardCollector = viewModelScope.launch { model.state.collect { if (card === model) _cardChoice.value = it } }
            if (prefix != null && known == null) viewModelScope.launch { model.settleRatio(snapAspect) }
        }

        /**
         * An open picker follows a re-read, as the Complete flow's does: what the server holds moves a selection the
         * person has not touched, and the photo's shape and the words follow the content. A pebble that is gone
         * leaves nothing to choose for, so the picker closes, unless its save is in flight (that one finishes first).
         */
        private fun settleCard(current: MomentDetail) {
            val model = card ?: return
            val pebble = current.pebble
            if (pebble == null) {
                if (model.state.value.phase != CardChoicePhase.SAVING) closeCard()
                return
            }
            val prefix = current.sortedSnaps.firstOrNull()?.storagePath
            val ratio = prefix?.let(snapAspect::cached)
            model.replaceSnapshot(MomentObjectSnapshot.from(current, ratio), pebble.skin)
            if (prefix != null && ratio == null) viewModelScope.launch { model.settleRatio(snapAspect) }
        }

        fun selectCard(slug: String) {
            card?.select(slug)
        }

        fun stepCard(offset: Int) {
            card?.step(offset)
        }

        /**
         * "Looks good": a changed choice is one `complete_pebble` call carrying only `moment_id` and `skin`, then the
         * page reloads in place (no landing, no print). Uncancellable once sent. [CardChoiceModel.needsSave] is read
         * before the call: it is also true after a lost save with the drawn model reselected, which writes too.
         */
        fun confirmCard() {
            val model = card ?: return
            viewModelScope.launch {
                withContext(NonCancellable) {
                    val wrote = model.state.value.needsSave
                    if (model.confirm()) {
                        if (card === model) {
                            closeCard()
                            if (wrote) {
                                // The page holds what was saved until a read says otherwise: a reload that fails must not
                                // bring the old card back on screen, or into the next picker.
                                skinUnknown = false
                                detail = detail?.let { it.copy(pebble = it.pebble?.copy(skin = model.state.value.stored)) }
                                publish()
                            }
                        }
                        if (wrote) {
                            // The Path beside or under this page shows the saved model at once, not at its next resume.
                            pathChanges.send(PathChange.Skin(model.state.value.momentId, model.state.value.stored))
                            reload()
                        }
                    }
                }
            }
        }

        /**
         * The sheet was dismissed. Ignored while a save runs, so the reload always follows it. After a lost save
         * (the answer may be a write that landed) the page reloads rather than keep the old skin.
         */
        fun closeCardChoice() {
            val model = card ?: return
            val state = model.state.value
            if (state.phase == CardChoicePhase.SAVING) return
            closeCard()
            if (state.storedUnknown) {
                // The picker forgets what it knew when it closes; only a successful reload corrects the page.
                skinUnknown = true
                reload()
            }
        }

        private fun closeCard() {
            cardCollector?.cancel()
            cardCollector = null
            card = null
            _cardChoice.value = null
        }

        /** The sharing sheet saved: the row says it already ([audiences]), and the page re-reads. */
        fun onAudienceSaved() {
            val id = momentId ?: return
            pathChanges.send(PathChange.Audience(id))
            reload()
        }

        /** Showing the moment to one more person was answered, and the Path told: the page reads it again. */
        fun onOneMoreAnswered() {
            if (momentId != null) reload()
        }

        /** The sharing sheet's save had no answer: the page loads afresh rather than say who sees the moment. */
        fun onAudienceUnknown() {
            val id = momentId ?: return
            detail = null
            pathChanges.send(PathChange.Audience(id))
            load()
        }

        /** The people "Who was there?" saved or read again: the row and the card say them at once, then the page re-reads. */
        fun onPeople(
            momentId: String,
            people: List<SoulRef>,
        ) {
            val current = detail?.takeIf { it.id == momentId } ?: return
            detail = current.withPeople(people)
            publish()
            pathChanges.send(PathChange.People(current.id))
            reload()
        }

        /** A write of the people had no answer, nor had the read after it: the page loads afresh rather than show an old list. */
        fun onPeopleUnknown(momentId: String) {
            if (detail?.id != momentId) return
            detail = null
            pathChanges.send(PathChange.People(momentId))
            load()
        }

        /** A write found the moment deleted, on another device: the page closes as if it had been deleted here. */
        fun onMomentGone(momentId: String) {
            if (detail?.id != momentId) return
            pathChanges.send(PathChange.MomentDeleted(momentId))
            _effects.emit(PebbleDetailEffect.MomentDeleted)
        }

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
            _isDeleting.value = true
            viewModelScope.launch {
                withContext(NonCancellable) {
                    runCatchingCancellable { writes.delete(target.id, target.pebble?.id, choice) }
                        .fold(
                            onSuccess = {
                                when (choice) {
                                    MomentDeleteChoice.MOMENT -> {
                                        // The Path drops the row before the page closes onto it.
                                        pathChanges.send(PathChange.MomentDeleted(target.id))
                                        _effects.emit(PebbleDetailEffect.MomentDeleted)
                                    }
                                    MomentDeleteChoice.PEBBLE_ONLY -> {
                                        pathChanges.send(PathChange.PebbleDeleted(target.id))
                                        reload()
                                        // Until it lands, the page still shows the pebble that is gone.
                                        awaitLoad()
                                        _isDeleting.value = false
                                    }
                                }
                            },
                            onFailure = {
                                logFailure(TAG, "delete ($choice) failed", it)
                                _isDeleting.value = false
                                _didDeleteFail.value = true
                            },
                        )
                }
            }
        }
    }
