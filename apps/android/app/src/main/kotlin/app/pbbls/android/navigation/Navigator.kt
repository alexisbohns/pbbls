package app.pbbls.android.navigation

import androidx.compose.runtime.Stable
import app.pbbls.android.core.model.ReportTarget
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.UUID

/**
 * The only writer of [NavigationState] (#852).
 *
 * Part 1 backed this with one flat stack; the call sites written then are
 * unchanged, which is what the seam was for.
 */
@Stable
class Navigator(
    val state: NavigationState,
) {
    private val _reselectEvents = MutableSharedFlow<PebblesKey>(extraBufferCapacity = 1)

    /** Emitted when a tab is reselected, for screens that also reset scroll. */
    val reselectEvents = _reselectEvents.asSharedFlow()

    /**
     * A [TopLevelKey] switches tab; anything else pushes onto the current tab's
     * own stack (D6).
     */
    fun navigate(key: PebblesKey) {
        if (key is TopLevelKey) {
            state.topLevelRoute = key
        } else {
            state.currentStack.add(key)
        }
    }

    /**
     * [navigate], unless [key] is already the entry on top: for a call that stays pressable while its screen is still
     * sliding in, where a second press would open it twice.
     */
    fun navigateOnce(key: PebblesKey) {
        if (state.currentStack.lastOrNull() != key) navigate(key)
    }

    /**
     * Opens a detail, replacing the one on top if it is the same kind (#940).
     *
     * Beside a list pane the list stays tappable, and pushing each pick would
     * make back walk through every soul looked at. On a phone the detail covers
     * its list, so only the push branch is reachable there. A tab root is
     * never replaced, whatever its type.
     *
     * The open moment pressed again is the key already on top, so its entry is
     * left as it is.
     */
    fun navigateToDetail(key: PebblesKey) {
        val stack = state.currentStack
        val last = stack.last()
        if (stack.size > 1 && last::class == key::class) {
            stack[stack.lastIndex] = key
        } else {
            navigate(key)
        }
    }

    /**
     * Pops [key] if it is the detail on top of the current tab (#940).
     *
     * Beside a list pane the list's long-press delete can remove the very item
     * whose detail is open, which would leave it showing a deleted soul or
     * collection. On a phone that cannot happen: the detail covers its list.
     * Anything else on top (another detail, a form, the tab root) is left
     * alone.
     */
    fun closeDetail(key: PebblesKey) {
        val stack = state.currentStack
        if (stack.size > 1 && stack.last() == key) {
            stack.removeAt(stack.lastIndex)
        }
    }

    /**
     * Closes a finished report (#839), and the invite it was opened from.
     *
     * Idempotent: Done pressed twice, or Done and the back handler together, fire
     * this again while the entry is still composing its exit. A second call finds
     * the report no longer on top and does nothing, so it can never pop the
     * entries beneath. A report about an inviter closes the accept sheet too: the
     * invite was not accepted, and Done should land where the link was opened.
     */
    fun closeReport(key: PebblesKey.Report) {
        val stack = state.currentStack
        if (stack.size <= 1 || stack.last() != key) return
        stack.removeAt(stack.lastIndex)
        val below = stack.lastOrNull()
        val target = key.target
        if (target is ReportTarget.Invite && below is PebblesKey.AcceptInvite && below.token == target.token && stack.size > 1) {
            stack.removeAt(stack.lastIndex)
        }
    }

    /** A batch of its own at each pick; one at a time. */
    fun openBatch(keepsPage: Boolean) {
        if (state.currentStack.lastOrNull() !is PebblesKey.Batch) {
            navigate(PebblesKey.Batch(keepsPage, id = UUID.randomUUID().toString()))
        }
    }

    /**
     * Closes a finished batch, and the start page it was opened from unless that one still holds a moment. Idempotent,
     * as [closeReport]; true when it closed something.
     */
    fun closeBatch(key: PebblesKey.Batch): Boolean {
        val stack = state.currentStack
        if (stack.size <= 1 || stack.last() != key) return false
        stack.removeAt(stack.lastIndex)
        if (!key.keepsPage && stack.size > 1 && (stack.last() is PebblesKey.Capture || stack.last() is PebblesKey.QuickMoment)) {
            stack.removeAt(stack.lastIndex)
        }
        return true
    }

    /**
     * Closes the open detail of [momentId] in every tab where it is the one on top, shown or not: a tab pressed while
     * the delete is on its way would otherwise leave the page of a deleted moment open in the tab just left.
     */
    fun closeMomentDetail(momentId: String) {
        state.backStacks.values.forEach { stack ->
            val last = stack.lastOrNull()
            if (stack.size > 1 && last is PebblesKey.PebbleDetail && last.momentId == momentId) {
                stack.removeAt(stack.lastIndex)
            }
        }
    }

    /**
     * Unwind the current tab, then fall back to the start route, then let the
     * system exit (D4). Popping the start route's last entry is deliberately a
     * no-op: an empty stack has nothing to render.
     */
    fun goBack() {
        val stack = state.currentStack
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
        } else if (state.topLevelRoute != state.startRoute) {
            state.topLevelRoute = state.startRoute
        }
    }

    /**
     * Switches to [tab] popped to its root, for a tab left an intent (#1383 D10, iOS `nav.go(_, intent:)`):
     * the root is the only screen that takes it, so whatever the user left open there is closed. No
     * reselect event: nothing scrolls.
     */
    fun openAtRoot(tab: PebblesKey) {
        val stack = state.backStacks[tab] ?: return
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        state.topLevelRoute = tab
    }

    /**
     * Lands on [momentId]'s page on the Path: pops the Complete flow it is called from and the page of the moment just
     * kept beneath it, switches to the Path popped to its root, and opens the moment there (#1744). The page opens at rest, with
     * the pebble already drawn; only a page that was already open on the bare moment prints it, on its resume reload.
     * The Path's own focus is the moment's week.
     */
    fun landOnMoment(momentId: String) {
        closeWithKept(momentId)
        openAtRoot(PebblesKey.Path)
        navigateToDetail(PebblesKey.PebbleDetail(momentId, isLanding = true))
    }

    /**
     * Pops the Complete flow of [momentId], and the page of the moment just kept it was opened from: that one is over
     * once its pebble is made.
     */
    fun closeWithKept(momentId: String) {
        goBack()
        val stack = state.currentStack
        val below = stack.lastOrNull()
        if (stack.size > 1 && below is PebblesKey.Kept && below.momentId == momentId) stack.removeAt(stack.lastIndex)
    }

    /** Reselecting a tab pops it to its root and signals anyone resetting scroll. */
    fun onReselect(key: PebblesKey) {
        val stack = state.backStacks[key] ?: return
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        state.topLevelRoute = key
        _reselectEvents.tryEmit(key)
    }

    /**
     * What the app is currently rooted at — the bottom of the **start tab's**
     * stack.
     *
     * The start tab is the right one to read because [replaceAll] is what seeds
     * a root, and it always seeds into the start tab. The other four tabs are
     * rooted at their own tab key by construction and say nothing about whether
     * the user is signed in.
     */
    val rootKey: PebblesKey?
        get() = state.backStacks[state.startRoute]?.firstOrNull() as? PebblesKey

    /**
     * Whether [key] sits anywhere on any tab's stack. The onboarding gate (#1510) asks before it
     * pushes: its effect re-runs when the profile's flag lands, and on a restore the stack may
     * already hold the entry.
     */
    fun isOnStack(key: PebblesKey): Boolean = state.backStacks.values.any { stack -> stack.any { it == key } }

    /**
     * Resets every tab to its root, returns to the start tab, and seeds [key]
     * there. Part 5 drives the auth switch with this: sign-out must not leave a
     * signed-in user's stack sitting under the Welcome screen.
     */
    fun replaceAll(key: PebblesKey) {
        state.backStacks.forEach { (tab, stack) ->
            while (stack.size > 1) stack.removeAt(stack.lastIndex)
            if (stack.isNotEmpty()) stack[0] = tab
        }
        state.topLevelRoute = state.startRoute
        val start = state.backStacks.getValue(state.startRoute)
        start[0] = key
    }

    /**
     * Re-root at [key], but **only if it is not already rooted there**.
     *
     * This is what the auth gate must call rather than [replaceAll] directly,
     * and the distinction is not cosmetic. The gate runs on every resolution of
     * the session, including a **cold restore** — and by then the saveable
     * per-tab stacks have already restored themselves. An unconditional
     * `replaceAll(Home)` at that moment throws away the very thing process-death
     * restoration exists to preserve: a user killed on `People › SoulDetail`
     * comes back to Home, silently, with every test still green.
     *
     * Rooting is the right signal because it distinguishes the two cases exactly:
     * a genuine sign-in has the start tab rooted at `Welcome` (so it re-roots),
     * while a cold restore of an authed session is already rooted at `Home` (so
     * it is left alone — every tab's stack, and the selected tab, intact).
     */
    fun rootAt(key: PebblesKey) {
        if (rootKey == key) return
        replaceAll(key)
    }
}
