package app.pbbls.android.features.path.sharing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pbbls.android.core.common.UiEffects
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.SoulRef
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface ShowToEffect {
    /** The moment is to be read again: they see it now, or it is not as the page shows it. */
    data object Changed : ShowToEffect

    /** The answer was lost: only a check says who sees the moment. */
    data object Unchecked : ShowToEffect

    data class Gone(
        val momentId: String,
    ) : ShowToEffect

    data class ChangeSharing(
        val detail: MomentDetail,
        val picked: String,
    ) : ShowToEffect

    /** Back was pressed while the share was on its way, and it left nothing to read. */
    data object Leave : ShowToEffect
}

/** "Show this moment to Tom too?" (F15) for the opened moment. The kept page holds its own [ShowToOneMore]. */
@HiltViewModel
class ShowToViewModel
    @Inject
    constructor(
        showing: ShowToOneMoreFactory,
        private val audiences: AudienceKnowledge,
    ) : ViewModel() {
        private val oneMore = showing.create()
        val state: StateFlow<ShowToState> = oneMore.state

        private val effectsOut = UiEffects<ShowToEffect>(viewModelScope)
        val effects: Flow<ShowToEffect> = effectsOut.flow

        private var momentId = ""
        private var isLeaving = false

        init {
            viewModelScope.launch { audiences.named.collect { settle() } }
        }

        /** Idempotent. */
        fun start(id: String) {
            if (momentId == id) return
            momentId = id
            oneMore.start(id)
            settle()
        }

        private fun settle() {
            audiences.of(momentId)?.let(oneMore::settle)
        }

        fun onPeople(people: List<SoulRef>) = oneMore.peopleSaved(people.map { it.id })

        fun onAdded(people: List<String>) {
            viewModelScope.launch { oneMore.offer(people) }
        }

        /** [moment] as the page draws it, with the question. */
        fun show(
            proposal: ShowProposal,
            moment: MomentDetail,
        ) {
            if (oneMore.begin(proposal, moment)) send()
        }

        fun retry(person: AddedPerson) {
            if (oneMore.beginRetry(person)) send()
        }

        fun decline(proposal: ShowProposal) = oneMore.decline(proposal)

        /** The page waits for the share, then goes; what did not go through keeps it, to be read. */
        fun leaveOnceSent() {
            if (state.value.isRunning) isLeaving = true
        }

        private fun send() {
            val id = momentId
            val failuresBefore = state.value.failures
            isLeaving = false
            viewModelScope.launch(start = CoroutineStart.ATOMIC) {
                withContext(NonCancellable) {
                    val outcome = oneMore.send()
                    settle()
                    when (outcome) {
                        ShowOutcome.Gone -> effectsOut.emit(ShowToEffect.Gone(id))
                        ShowOutcome.Unchecked -> effectsOut.emit(ShowToEffect.Unchecked)
                        is ShowOutcome.Sheet -> effectsOut.emit(ShowToEffect.ChangeSharing(outcome.detail, outcome.picked))
                        // Not read again over a read that has just failed: the page says so.
                        ShowOutcome.Nothing -> if (!audiences.isUnsure(id)) effectsOut.emit(ShowToEffect.Changed)
                        ShowOutcome.Shown -> effectsOut.emit(ShowToEffect.Changed)
                    }
                    val isRead = state.value.failures == failuresBefore && outcome !is ShowOutcome.Sheet && outcome != ShowOutcome.Gone
                    if (isLeaving && isRead) effectsOut.emit(ShowToEffect.Leave)
                    isLeaving = false
                }
            }
        }
    }
