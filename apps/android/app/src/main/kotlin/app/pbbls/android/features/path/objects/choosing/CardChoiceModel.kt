package app.pbbls.android.features.path.objects.choosing

import androidx.compose.runtime.Immutable
import app.pbbls.android.core.common.runCatchingCancellable
import app.pbbls.android.core.data.SnapAspectCache
import app.pbbls.android.core.data.logFailure
import app.pbbls.android.core.data.storedNothing
import app.pbbls.android.core.data.toDataError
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
 * What the picker draws. [drawn] is what the moment draws for what is [stored]:
 * `resolve(stored, snapshot)`, so it follows the content. Keeping it saves nothing,
 * unless a save was lost and [storedUnknown] says the server may hold something else.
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
    /** The skin the pebble holds, as the host last read it or this picker last saved it; null when it holds none. */
    val stored: String? = null,
    /** The person has picked something: the selection no longer follows [drawn]. */
    val touched: Boolean = false,
    /** A save was lost or cancelled, so [stored] may be stale: the next confirm writes whatever is selected. */
    val storedUnknown: Boolean = false,
) {
    val needsSave: Boolean get() = selection != drawn || storedUnknown
}

/**
 * The card picker's state, shared by the Complete flow's card phase and the opened
 * page's "Change card" (port of iOS `CardChoiceModel`). The row offers
 * [MomentObjects.allowed], so a model the moment does not meet is never selectable;
 * a change is one `complete_pebble` call carrying only `moment_id` and `skin`.
 * The choice never enters the Complete autosave.
 *
 * The model keeps what is *stored* (a slug or none), not only what is drawn: the content can change what a
 * stored model draws (words arrive, a photo goes), and a selection the person has not touched follows it.
 * [refused] says whether a failed save was a refusal (nothing changed); after any other failure or a
 * cancellation what is stored is unknown, and the next confirm writes.
 *
 * Main-thread only. The host ViewModel owns it and launches [confirm] in its own scope; it leaves when [confirm]
 * returns true, which happens once. A host that opens the picker knowing a save was lost passes `storedUnknown`.
 */
class CardChoiceModel(
    momentId: String,
    snapshot: MomentObjectSnapshot,
    stored: String?,
    storedUnknown: Boolean = false,
    private val refused: (Throwable) -> Boolean = { it.toDataError().storedNothing() },
    private val save: suspend (PebbleCompletePayload) -> Unit,
) {
    private val mutable =
        MutableStateFlow(
            MomentObjects.resolve(stored, snapshot).slug.let { drawn ->
                CardChoiceState(
                    momentId = momentId,
                    snapshot = snapshot,
                    options = slugs(snapshot),
                    selection = drawn,
                    drawn = drawn,
                    phase = CardChoicePhase.CHOOSING,
                    stored = stored,
                    storedUnknown = storedUnknown,
                )
            },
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
                    touched = current.touched || slug != current.selection,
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
     * New content (words saved from the ceremony, a photo's ratio) with what is stored unchanged: see the overload.
     */
    fun replaceSnapshot(snapshot: MomentObjectSnapshot) = replace(snapshot) { it }

    /**
     * New content and what a re-read says is stored (`null`: the pebble holds no skin). The row follows the content;
     * `drawn` is recomputed as `resolve(stored)`. A selection the person has not touched follows `drawn`; a touched
     * one stays while the content still meets it, and otherwise returns to `drawn`.
     */
    fun replaceSnapshot(
        snapshot: MomentObjectSnapshot,
        stored: String?,
    ) = replace(snapshot) { stored }

    private fun replace(
        snapshot: MomentObjectSnapshot,
        stored: (String?) -> String?,
    ) {
        mutable.update { current ->
            val nextStored = stored(current.stored)
            val options = slugs(snapshot)
            val drawn = MomentObjects.resolve(nextStored, snapshot).slug
            val selection = if (current.touched && current.selection in options) current.selection else drawn
            current.copy(snapshot = snapshot, options = options, stored = nextStored, drawn = drawn, selection = selection)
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
                mutable.update { it.copy(phase = CardChoicePhase.FAILED, storedUnknown = true) }
                throw cancelled
            }
        return saved
            .fold(
                onSuccess = {
                    mutable.update { it.copy(stored = slug, drawn = slug, storedUnknown = false, phase = CardChoicePhase.DONE) }
                    true
                },
                onFailure = { error ->
                    logFailure(TAG, "card choice save failed", error)
                    // A refusal changed nothing; anything else may be a lost answer to a write that landed.
                    mutable.update { it.copy(phase = CardChoicePhase.FAILED, storedUnknown = it.storedUnknown || !refused(error)) }
                    false
                },
            )
    }

    private companion object {
        fun slugs(snapshot: MomentObjectSnapshot): List<String> = MomentObjects.allowed(snapshot).map { it.slug }
    }
}

/**
 * A photo's shape settles after the card is up, without moving the selection: probes only a photo whose ratio is
 * not known, and applies it only while the model still draws that photo (Edit moment may have replaced it meanwhile).
 */
internal suspend fun CardChoiceModel.settleRatio(aspects: SnapAspectCache) {
    val snapshot = state.value.snapshot
    val path = snapshot.photoPath ?: return
    if (snapshot.photoRatio != null) return
    val ratio = aspects.ratio(path) ?: return
    val now = state.value.snapshot
    if (now.photoPath == path) replaceSnapshot(now.withRatio(ratio))
}
