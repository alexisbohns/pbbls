package app.pbbls.android.features.path.sentence

import app.pbbls.android.core.data.TapHaptic
import app.pbbls.android.core.model.SentenceDraft
import app.pbbls.android.core.model.SentenceQuestion
import app.pbbls.android.core.model.firstQuestion
import app.pbbls.android.core.model.mergePeople
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

enum class SentencePhase {
    /** Being answered. */
    OPEN,

    /** The last button's write runs: every tap waits for its answer. */
    SENDING,

    /** The pebble exists: nothing walks back to offer a second write. */
    DONE,
}

data class SentenceState(
    val draft: SentenceDraft = SentenceDraft(),
    val question: SentenceQuestion = SentenceQuestion.DURATION,
    /** The full list of [question] is up. */
    val isListOpen: Boolean = false,
    val phase: SentencePhase = SentencePhase.OPEN,
)

/**
 * The sentence's state machine (F17 to F21), the web's `sentenceReducer`: four questions, one at a time, and the full list
 * the last two can open. One tap is one answer: whatever comes within [SETTLE] of a change of screen is the same tap, and
 * does nothing. What does nothing is silent; everything else buzzes, except what no one tapped. Main thread only.
 */
class SentenceModel(
    private val haptic: (TapHaptic) -> Unit,
    initial: SentenceState = SentenceState(),
    private val time: TimeSource = TimeSource.Monotonic,
) {
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<SentenceState> = _state.asStateFlow()

    private var screenSince = time.markNow()

    private val current: SentenceState get() = _state.value

    /** A tap means something: the sentence is open and its screen has settled. */
    private val isListening: Boolean get() = current.phase == SentencePhase.OPEN && screenSince.elapsedNow() >= SETTLE

    fun pickDuration(intensity: Int) {
        if (!isListening || current.question != SentenceQuestion.DURATION) return
        forward(current.draft.copy(intensity = intensity), TapHaptic.SELECTION)
    }

    fun pickPolarity(positiveness: Int) {
        if (!isListening || current.question != SentenceQuestion.POLARITY) return
        forward(current.draft.copy(positiveness = positiveness), TapHaptic.SELECTION)
    }

    /** The first is the main one; clearing it leaves the second in its place. At two, a third does nothing (F18). */
    fun toggleEmotion(id: String) {
        if (!isListening || current.question != SentenceQuestion.EMOTION) return
        val ids = toggled(current.draft.emotionIds, id, SentenceDraft.MAX_EMOTIONS) ?: return
        show(current.copy(draft = current.draft.copy(emotionIds = ids)), TapHaptic.SELECTION)
    }

    /** At three, a fourth does nothing (F19). */
    fun toggleDomain(id: String) {
        if (!isListening || current.question != SentenceQuestion.DOMAIN) return
        val ids = toggled(current.draft.domainIds, id, SentenceDraft.MAX_DOMAINS) ?: return
        show(current.copy(draft = current.draft.copy(domainIds = ids)), TapHaptic.SELECTION)
    }

    /** The swipe up: takes the answer shown on the first two questions, opens the list on the others. */
    fun accept() {
        if (!isListening || current.isListOpen) return
        val draft = current.draft
        when (current.question) {
            SentenceQuestion.DURATION -> forward(draft.copy(intensity = draft.intensity ?: 1), TapHaptic.ADVANCE)
            SentenceQuestion.POLARITY -> forward(draft.copy(positiveness = draft.positiveness ?: 0), TapHaptic.ADVANCE)
            SentenceQuestion.EMOTION, SentenceQuestion.DOMAIN -> openList()
        }
    }

    fun openList() {
        if (!isListening || current.isListOpen) return
        if (current.question != SentenceQuestion.EMOTION && current.question != SentenceQuestion.DOMAIN) return
        show(current.copy(isListOpen = true), TapHaptic.ADVANCE)
    }

    /** At once, settled or not: closing answers nothing. */
    fun closeList() {
        if (current.phase != SentencePhase.OPEN || !current.isListOpen) return
        show(current.copy(isListOpen = false), TapHaptic.ADVANCE)
    }

    /** The emotions lead to the domains; the domain list only returns to the sentence. */
    fun validate() {
        if (!isListening) return
        when (current.question) {
            SentenceQuestion.EMOTION -> if (current.draft.emotionIds.isNotEmpty()) forward(current.draft, TapHaptic.ADVANCE)
            SentenceQuestion.DOMAIN -> closeList()
            SentenceQuestion.DURATION, SentenceQuestion.POLARITY -> Unit
        }
    }

    /** Closes the list, else goes one question back, erasing nothing. False on the [first] question: leaving is the caller's. */
    fun back(first: SentenceQuestion = SentenceQuestion.DURATION): Boolean {
        if (current.phase != SentencePhase.OPEN) return true
        if (current.isListOpen) {
            closeList()
            return true
        }
        if (!isListening) return true
        if (current.question == first) return false
        val previous = SentenceQuestion.entries.getOrNull(current.question.ordinal - 1) ?: return false
        show(current.copy(question = previous), TapHaptic.ADVANCE)
        return true
    }

    /**
     * Opens the sentence at [question], over a page of its own: a new screen, even at the question it was left on. False when
     * it did not, so that the page does not show another question.
     */
    fun openAt(question: SentenceQuestion): Boolean {
        if (!isListening) return false
        show(current.copy(question = question, isListOpen = false), TapHaptic.ADVANCE)
        screenSince = time.markNow()
        return true
    }

    /**
     * Silent: some domains were retired since the draft was kept. Nothing could untick them, and the server would refuse them
     * for ever. An older draft may hold more than fit, so [kept] is not only [restored] with fewer: it stands as it is while
     * the domains are still the restored ones.
     */
    fun takeOffRetired(
        restored: List<String>,
        kept: List<String>,
    ) {
        val now = current.draft.domainIds
        val next = if (now == restored) kept else now - (restored.toSet() - kept.toSet())
        if (current.phase == SentencePhase.DONE || next == now) return
        show(current.copy(draft = current.draft.copy(domainIds = next)))
    }

    /**
     * The device's draft, silently: restoring is not something the person did. Answers given before it came back win over
     * it whole, but its people still come, since they are only ever added.
     */
    fun restore(draft: SentenceDraft) {
        if (current.phase == SentencePhase.DONE) return
        val people = mergePeople(current.draft.pendingSoulIds, draft.pendingSoulIds)
        val isUntouched = current.copy(draft = current.draft.copy(pendingSoulIds = emptyList())) == SentenceState()
        if (isUntouched) {
            show(SentenceState(draft.copy(pendingSoulIds = people), firstQuestion(draft)))
        } else {
            settlePendingPeople(people)
        }
    }

    /** Who is still to be added to the moment: nobody once they are written, fewer once the server says someone is gone. */
    fun settlePendingPeople(ids: List<String>) {
        if (current.phase == SentencePhase.DONE || ids == current.draft.pendingSoulIds) return
        show(current.copy(draft = current.draft.copy(pendingSoulIds = ids)))
    }

    /**
     * Silent, and at any time: the sentence never asks for a collection. The end screen chose one, or the server refused the
     * draft's, which is then gone.
     */
    fun settleCollection(id: String?) = show(current.copy(draft = current.draft.copy(collectionId = id)))

    /** The last button. True once, when the sentence is complete: the caller then writes, and answers with one of the three below. */
    fun beginSending(): Boolean {
        if (!isListening || !current.draft.isComplete) return false
        show(current.copy(phase = SentencePhase.SENDING))
        return true
    }

    /** Nothing was sent in the end, and nothing is wrong: the button is live again, silently. */
    fun cancelSending() = stopSending(null)

    /** The sentence stays, whole, for another try. */
    fun sendingFailed() = stopSending(TapHaptic.WARNING)

    /** Silent: the stone's ceremony has its own haptics. */
    fun done() {
        if (current.phase == SentencePhase.DONE) return
        show(current.copy(phase = SentencePhase.DONE, isListOpen = false))
    }

    private fun stopSending(buzz: TapHaptic?) {
        if (current.phase == SentencePhase.SENDING) show(current.copy(phase = SentencePhase.OPEN), buzz)
    }

    private fun forward(
        draft: SentenceDraft,
        buzz: TapHaptic,
    ) {
        val next = SentenceQuestion.entries.getOrNull(current.question.ordinal + 1) ?: current.question
        show(current.copy(draft = draft, question = next, isListOpen = false), buzz)
    }

    /** The ids after a tap: a picked one leaves, another joins the end. Null when they are full. */
    private fun toggled(
        ids: List<String>,
        id: String,
        max: Int,
    ): List<String>? =
        when {
            id in ids -> ids - id
            ids.size < max -> ids + id
            else -> null
        }

    private fun show(
        next: SentenceState,
        buzz: TapHaptic? = null,
    ) {
        if (next.question != current.question || next.isListOpen != current.isListOpen) screenSince = time.markNow()
        buzz?.let(haptic)
        _state.value = next
    }

    companion object {
        val SETTLE = 300.milliseconds
    }
}
