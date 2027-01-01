package app.pbbls.android.core.ui.souls

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import app.pbbls.android.R
import app.pbbls.android.core.data.Connection
import app.pbbls.android.core.data.ReferenceDataServicing
import app.pbbls.android.core.model.SoulWithGlyph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "SoulCreate"

/**
 * The chooser's Add row and FAB, for a host that owns no ViewModel (the picker sheet, the inline
 * souls step): [state] gets the new soul selected on success ([SoulChooserState.didCreate], which
 * closes the search), and on a failed insert keeps the query and sets its line
 * ([SoulChooserState.createErrorRes], S4).
 *
 * One create at a time: a second tap while one runs does nothing, so a double tap cannot make two
 * souls of one name. The write and its achievement check run to the end even if the host leaves the
 * composition (tap Add, then back; Done waits for it, [SoulChooserState.isCreating]): the server has the soul by then, and the cache and the check
 * must see it. [onCreated] is told only while the host is there. With [linking], the row may also say which connection they
 * are, or are not.
 */
@Composable
fun rememberSoulCreate(
    state: SoulChooserState,
    refs: ReferenceDataServicing,
    onAchievementCheck: () -> Unit,
    onCreated: (SoulWithGlyph) -> Unit = {},
    linking: SoulLinking? = null,
): SoulCreate {
    val scope = rememberCoroutineScope()
    val check by rememberUpdatedState(onAchievementCheck)
    val told by rememberUpdatedState(onCreated)
    return remember(state, refs, scope, linking) { SoulCreate(state, refs, scope, linking, { check() }, { told(it) }) }
}

/** What the row tapped says of the connection by the same name (F16). */
sealed interface SoulCreation {
    /** Nothing: "Add Inès". */
    data object ByName : SoulCreation

    /** "Add Inès and link". */
    data class Linked(
        val connection: Connection,
    ) : SoulCreation

    /** "Add Inès without linking". */
    data class Apart(
        val connection: Connection,
    ) : SoulCreation
}

/** One create at a time. */
@Stable
class SoulCreate internal constructor(
    private val state: SoulChooserState,
    private val refs: ReferenceDataServicing,
    private val scope: CoroutineScope,
    private val linking: SoulLinking?,
    private val onAchievementCheck: () -> Unit,
    private val tell: (SoulWithGlyph) -> Unit,
) : (String, SoulCreation) -> Unit {
    operator fun invoke(name: String) = invoke(name, SoulCreation.ByName)

    override fun invoke(
        name: String,
        how: SoulCreation,
    ) {
        // Main thread only: set by the tap, cleared by the coroutine back on the same dispatcher.
        if (state.isCreating || state.isLocked) return
        state.isCreating = true
        // ATOMIC: a host that leaves before the coroutine is dispatched must not skip the write.
        scope.launch(start = CoroutineStart.ATOMIC) {
            try {
                withContext(NonCancellable) {
                    when {
                        linking == null -> insert(name)
                        how is SoulCreation.Linked -> linking.addAndLink(how.connection) { insert(name) }
                        how is SoulCreation.Apart -> linking.addApart(how.connection) { insert(name) }
                        else -> linking.add { insert(name) }
                    }
                }
            } finally {
                state.isCreating = false
            }
        }
    }

    private suspend fun insert(name: String): SoulWithGlyph? {
        val created = refs.createSoul(name)?.also { onAchievementCheck() }
        // The host left meanwhile: there is no choice left to put them in.
        if (!scope.isActive) return created
        if (created != null) {
            state.didCreate(created)
            tell(created)
        } else {
            Log.e(TAG, "createSoul returned null")
            state.didFailToCreate(name, R.string.soul_save_error)
        }
        return created
    }
}
