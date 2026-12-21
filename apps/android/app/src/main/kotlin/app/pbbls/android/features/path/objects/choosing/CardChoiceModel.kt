package app.pbbls.android.features.path.objects.choosing

import android.util.Log
import androidx.compose.runtime.Immutable
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.model.PebbleCompletePayload
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

private const val TAG = "card-choice"

enum class CardChoicePhase { CHOOSING, SAVING, FAILED, DONE }

/**
 * What the picker draws. [drawn] is what the moment draws as stored: the slug the
 * picker opened on, then the last saved one. Keeping it saves nothing.
 */
@Immutable
data class CardChoiceState(
    val momentId: String,
    val snapshot: MomentObjectSnapshot,
    /** Slugs of the models the snapshot meets, in registry order, `classic` last. */
    val options: List<String>,
    val selection: String,
    val drawn: String,
    val phase: CardChoicePhase,
) {
    val needsSave: Boolean get() = selection != drawn
}

/**
 * The card picker's state, shared by the Complete flow's card phase and the opened
 * page's "Change card" (port of iOS `CardChoiceModel`). The row offers
 * [MomentObjects.allowed], so a model the moment does not meet is never selectable;
 * a change is one `complete_pebble` call carrying only `moment_id` and `skin`.
 * The choice never enters the Complete autosave.
 *
 * Main-thread only. The host ViewModel owns it, launches [confirm] in its own scope
 * and leaves when [state] reaches [CardChoicePhase.DONE]; it reads the phase, not
 * [confirm]'s result.
 */
class CardChoiceModel(
    momentId: String,
    snapshot: MomentObjectSnapshot,
    drawn: String,
    private val save: suspend (PebbleCompletePayload) -> Unit,
) {
    private val mutable =
        MutableStateFlow(
            CardChoiceState(
                momentId = momentId,
                snapshot = snapshot,
                options = slugs(snapshot),
                selection = drawn,
                drawn = drawn,
                phase = CardChoicePhase.CHOOSING,
            ),
        )
    val state: StateFlow<CardChoiceState> = mutable.asStateFlow()

    /** Ignored for a model the moment does not meet, while a save runs, and once the choice is done. */
    fun select(slug: String) {
        mutable.update { current ->
            if (current.phase == CardChoicePhase.SAVING || current.phase == CardChoicePhase.DONE || slug !in current.options) {
                current
            } else {
                current.copy(
                    selection = slug,
                    phase = if (current.phase == CardChoicePhase.FAILED) CardChoicePhase.CHOOSING else current.phase,
                )
            }
        }
    }

    /** TalkBack's adjustable row: moves the selection within the row, stopping at its ends. */
    fun step(offset: Int) {
        val current = mutable.value
        if (current.options.isEmpty()) return
        val from = current.options.indexOf(current.selection).coerceAtLeast(0)
        select(current.options[(from + offset).coerceIn(0, current.options.lastIndex)])
    }

    /**
     * New content (words saved from the ceremony, a photo's ratio): the row follows it, and the selection stays
     * when the moment still meets it. Otherwise it returns to what the Path now draws for the stored model,
     * `resolve(drawn)`; `drawn` follows, so keeping it saves nothing.
     */
    fun replaceSnapshot(snapshot: MomentObjectSnapshot) {
        mutable.update { current ->
            val options = slugs(snapshot)
            if (current.selection in options) {
                current.copy(snapshot = snapshot, options = options)
            } else {
                val drawn = MomentObjects.resolve(current.drawn, snapshot).slug
                current.copy(snapshot = snapshot, options = options, drawn = drawn, selection = drawn)
            }
        }
    }

    /**
     * Saves a changed choice; true when the host may leave, once. False is not an error signal: it is also what a
     * confirm returns while a save is in flight (no second call) and once the choice is done (the host already left).
     */
    suspend fun confirm(): Boolean {
        val before = mutable.value
        if (before.phase == CardChoicePhase.SAVING || before.phase == CardChoicePhase.DONE) return false
        if (!before.needsSave) {
            mutable.update { it.copy(phase = CardChoicePhase.DONE) }
            return true
        }
        val slug = before.selection
        mutable.update { it.copy(phase = CardChoicePhase.SAVING) }
        val saved =
            try {
                runCatchingCancellable { save(PebbleCompletePayload.skinOnly(before.momentId, slug)) }
            } catch (cancelled: CancellationException) {
                // A host torn down mid-save must not leave the phase at SAVING for good: the host ignores leaving
                // while SAVING. The write may or may not have landed, so the choice stays and can be confirmed again.
                mutable.update { it.copy(phase = CardChoicePhase.FAILED) }
                throw cancelled
            }
        return saved
            .fold(
                onSuccess = {
                    mutable.update { it.copy(drawn = slug, phase = CardChoicePhase.DONE) }
                    true
                },
                onFailure = { error ->
                    Log.e(TAG, "card choice save failed", error)
                    mutable.update { it.copy(phase = CardChoicePhase.FAILED) }
                    false
                },
            )
    }

    private companion object {
        fun slugs(snapshot: MomentObjectSnapshot): List<String> = MomentObjects.allowed(snapshot).map { it.slug }
    }
}
