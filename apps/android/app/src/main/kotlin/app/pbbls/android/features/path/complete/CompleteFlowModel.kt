package app.pbbls.android.features.path.complete

import androidx.annotation.StringRes
import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.model.PebbleAnswers
import app.pbbls.android.core.model.Valence
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The Complete flow's state machine. Every public mutator buzzes except the
 * silent restore, [goTo] and [succeed]. The valence step arrives empty (D7): nothing seeds an answer. [haptic] has no default, so no caller can
 * forget it (M58 D4).
 */
class CompleteFlowModel(
    private val haptic: (TapHaptic) -> Unit,
    initial: CompleteFlowState = CompleteFlowState(),
) {
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<CompleteFlowState> = _state.asStateFlow()

    val answers: PebbleAnswers get() = _state.value.answers
    val step: CompleteStep get() = _state.value.step
    val isCompleting: Boolean get() = _state.value.isCompleting
    val completed: CompleteResult? get() = _state.value.completed

    fun advance() {
        if (step == CompleteStep.SUCCESS) return
        if (!_state.value.isAnswered) {
            haptic(TapHaptic.WARNING)
            return
        }
        // Never into SUCCESS: only a completion goes there.
        val next = step.next?.takeIf { it != CompleteStep.SUCCESS } ?: return
        haptic(TapHaptic.ADVANCE)
        _state.update { it.copy(step = next) }
    }

    fun back() {
        if (step == CompleteStep.SUCCESS) return
        val previous = step.previous ?: return
        haptic(TapHaptic.ADVANCE)
        _state.update { it.copy(step = previous) }
    }

    /** Silent jump, for restore and tests. Never wired to a control. */
    fun goTo(target: CompleteStep) = _state.update { it.copy(step = target) }

    fun selectValence(valence: Valence) = select { it.copy(valence = valence) }

    fun selectEmotion(emotionId: String) = commitAndAdvance { it.copy(emotionId = emotionId) }

    /**
     * Domains toggle in tap order, [PebbleAnswers.DOMAIN_CAP] at most (D10): a tap past the cap is refused
     * with a warning and changes nothing.
     */
    fun toggleDomain(id: String) {
        val current = answers.domainIds
        when {
            id in current -> select { it.copy(domainIds = current - id) }
            current.size < PebbleAnswers.DOMAIN_CAP -> select { it.copy(domainIds = current + id) }
            else -> haptic(TapHaptic.WARNING)
        }
    }

    /** Nobody joins or leaves while the set is being written: the card would show who was not saved. */
    fun toggleSoul(id: String) {
        if (isCompleting) return
        select { a -> a.copy(soulIds = if (id in a.soulIds) a.soulIds - id else a.soulIds + id) }
    }

    /** The chooser owns the order and plays its own tap haptics; the answers mirror it, silently. */
    fun setSouls(ids: List<String>) {
        if (!isCompleting) settleSouls(ids)
    }

    /** The people as the moment has them or as they are being written: the one change a completion under way allows. */
    fun settleSouls(ids: List<String>) {
        if (ids == answers.soulIds) return
        _state.update { it.copy(answers = it.answers.copy(soulIds = ids)) }
    }

    /** Silent: restoring is not something the user did. */
    fun resume(restored: PebbleAnswers) =
        _state.update { current ->
            val hydrated = current.copy(answers = restored)
            hydrated.copy(step = hydrated.firstGap())
        }

    /**
     * Silent: the finished pebble's edit from the end screen, applied once the server took it (the
     * answers become what the pebble now is). The buzz is the caller's, because it follows the write.
     */
    fun applyEdit(mutate: (PebbleAnswers) -> PebbleAnswers) = _state.update { it.copy(answers = mutate(it.answers)) }

    fun beginComplete() = _state.update { it.copy(isCompleting = true, errorRes = null) }

    /** A completion that never went out (the moment turned out to be finished already): the button is live again, silently. */
    fun cancelComplete() = _state.update { it.copy(isCompleting = false) }

    /**
     * The success step's main action opens "Sa carte": once, forward only, from the end screen of a finished
     * pebble. Anything else is a no-op without a buzz.
     */
    fun showCard() {
        val current = _state.value
        if (current.step != CompleteStep.SUCCESS || current.completed == null || current.successPhase != SuccessPhase.RICHER) return
        haptic(TapHaptic.ADVANCE)
        _state.update { it.copy(successPhase = SuccessPhase.CARD) }
    }

    /** Silent: the stone's ceremony has its own haptics, whatever the moment (#1692). */
    fun succeed(result: CompleteResult) = _state.update { it.copy(isCompleting = false, completed = result, step = CompleteStep.SUCCESS) }

    fun fail(
        @StringRes messageRes: Int,
    ) {
        haptic(TapHaptic.WARNING)
        _state.update { it.copy(isCompleting = false, errorRes = messageRes) }
    }

    private fun select(mutate: (PebbleAnswers) -> PebbleAnswers) {
        haptic(TapHaptic.SELECTION)
        _state.update { it.copy(answers = mutate(it.answers)) }
    }

    /** One emission for the commit and the advance, and one buzz for one tap. */
    private fun commitAndAdvance(mutate: (PebbleAnswers) -> PebbleAnswers) {
        haptic(TapHaptic.SELECTION)
        _state.update { state ->
            val next = state.step.next?.takeIf { it != CompleteStep.SUCCESS }
            state.copy(answers = mutate(state.answers), step = next ?: state.step)
        }
    }
}
