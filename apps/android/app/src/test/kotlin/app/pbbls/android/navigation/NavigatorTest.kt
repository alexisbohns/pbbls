package app.pbbls.android.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The navigation rules from the spec (D4), stated as tests.
 *
 * These run on the JVM against a hand-built NavigationState rather than through
 * Compose, because the rules are pure list arithmetic and the Compose layer adds
 * nothing but a harness.
 */
class NavigatorTest {
    private lateinit var state: NavigationState
    private lateinit var navigator: Navigator

    @Before
    fun setUp() {
        state =
            NavigationState(
                startRoute = PebblesKey.Home,
                topLevelRoute = mutableStateOf(PebblesKey.Home),
                backStacks = PebblesKey.tabs.associateWith { NavBackStack<NavKey>(it) },
            )
        navigator = Navigator(state)
    }

    @Test
    fun `navigating to a tab switches rather than pushing`() {
        navigator.navigate(PebblesKey.People)

        assertEquals(PebblesKey.People, state.topLevelRoute)
        assertEquals(listOf<NavKey>(PebblesKey.People), state.backStacks[PebblesKey.People]!!.toList())
    }

    @Test
    fun `navigating to a non-tab pushes onto the current tab`() {
        navigator.navigate(PebblesKey.People)
        navigator.navigate(PebblesKey.SoulDetail("s1"))

        assertEquals(
            listOf<NavKey>(PebblesKey.People, PebblesKey.SoulDetail("s1")),
            state.backStacks[PebblesKey.People]!!.toList(),
        )
        // Path's stack is untouched.
        assertEquals(listOf<NavKey>(PebblesKey.Path), state.backStacks[PebblesKey.Path]!!.toList())
    }

    @Test
    fun `back unwinds the current tab before leaving it`() {
        navigator.navigate(PebblesKey.People)
        navigator.navigate(PebblesKey.SoulDetail("s1"))
        navigator.navigate(PebblesKey.SoulForm("s1"))

        navigator.goBack()
        assertEquals(PebblesKey.SoulDetail("s1"), state.topKey)

        navigator.goBack()
        assertEquals(PebblesKey.People, state.topKey)
    }

    @Test
    fun `back at a tab root falls back to the start route`() {
        navigator.navigate(PebblesKey.People)

        navigator.goBack()

        assertEquals(PebblesKey.Home, state.topLevelRoute)
        // People's stack is RETAINED, just no longer in the back path.
        assertEquals(listOf<NavKey>(PebblesKey.People), state.backStacks[PebblesKey.People]!!.toList())
    }

    @Test
    fun `back at the start root is a no-op so the system can exit`() {
        navigator.goBack()

        assertEquals(PebblesKey.Home, state.topLevelRoute)
        assertEquals(listOf<NavKey>(PebblesKey.Home), state.backStacks[PebblesKey.Home]!!.toList())
    }

    @Test
    fun `at most start plus current are in the back path`() {
        navigator.navigate(PebblesKey.You)
        navigator.navigate(PebblesKey.People)

        // You is skipped: the back path is bounded (D4).
        assertEquals(listOf(PebblesKey.Home, PebblesKey.People), state.topLevelRoutesInUse())
    }

    @Test
    fun `a visited tab retains its stack even when out of the back path`() {
        navigator.navigate(PebblesKey.You)
        navigator.navigate(PebblesKey.Glyphs())
        navigator.navigate(PebblesKey.People)

        assertEquals(
            listOf<NavKey>(PebblesKey.You, PebblesKey.Glyphs()),
            state.backStacks[PebblesKey.You]!!.toList(),
        )
    }

    @Test
    fun `reselecting the current tab pops it to its root`() {
        navigator.navigate(PebblesKey.People)
        navigator.navigate(PebblesKey.SoulDetail("s1"))
        navigator.navigate(PebblesKey.SoulForm("s1"))

        navigator.onReselect(PebblesKey.People)

        assertEquals(listOf<NavKey>(PebblesKey.People), state.backStacks[PebblesKey.People]!!.toList())
        assertEquals(PebblesKey.People, state.topLevelRoute)
    }

    @Test
    fun `opening a tab at its root closes what was left open there`() {
        navigator.navigate(PebblesKey.People)
        navigator.navigate(PebblesKey.SoulDetail("s1"))
        navigator.navigate(PebblesKey.Home)

        navigator.openAtRoot(PebblesKey.People)

        assertEquals(listOf<NavKey>(PebblesKey.People), state.backStacks[PebblesKey.People]!!.toList())
        assertEquals(PebblesKey.People, state.topLevelRoute)
    }

    @Test
    fun `replaceAll clears every stack and seeds the target`() {
        navigator.navigate(PebblesKey.People)
        navigator.navigate(PebblesKey.SoulDetail("s1"))
        navigator.navigate(PebblesKey.You)
        navigator.navigate(PebblesKey.Glyphs())

        navigator.replaceAll(PebblesKey.Welcome)

        assertEquals(PebblesKey.Home, state.topLevelRoute)
        assertEquals(listOf<NavKey>(PebblesKey.Welcome), state.backStacks[PebblesKey.Home]!!.toList())
        assertEquals(listOf<NavKey>(PebblesKey.Path), state.backStacks[PebblesKey.Path]!!.toList())
        assertEquals(listOf<NavKey>(PebblesKey.People), state.backStacks[PebblesKey.People]!!.toList())
        assertEquals(listOf<NavKey>(PebblesKey.You), state.backStacks[PebblesKey.You]!!.toList())
        assertEquals(listOf<NavKey>(PebblesKey.Collections), state.backStacks[PebblesKey.Collections]!!.toList())
    }

    @Test
    fun `a modal pushed on a tab keeps the bar invariant intact`() {
        navigator.navigate(PebblesKey.People)
        navigator.navigate(PebblesKey.SoulForm(null))

        // D6: the top key is modal, so the bar is hidden, so the user cannot
        // switch tabs from here — which is what guarantees no OTHER tab's stack
        // can ever have a modal on top of it.
        assertTrue(state.topKey !is BarKey)
        PebblesKey.tabs.filter { it != PebblesKey.People }.forEach {
            assertTrue(state.backStacks[it]!!.last() is BarKey)
        }
    }

    @Test
    fun `opening a detail over a detail of the same kind replaces it`() {
        navigator.navigate(PebblesKey.People)
        navigator.navigateToDetail(PebblesKey.SoulDetail("s1"))
        navigator.navigateToDetail(PebblesKey.SoulDetail("s2"))

        assertEquals(
            listOf<NavKey>(PebblesKey.People, PebblesKey.SoulDetail("s2")),
            state.backStacks[PebblesKey.People]!!.toList(),
        )
    }

    @Test
    fun `opening a detail over a different key pushes`() {
        navigator.navigate(PebblesKey.People)
        navigator.navigateToDetail(PebblesKey.SoulDetail("s1"))

        assertEquals(
            listOf<NavKey>(PebblesKey.People, PebblesKey.SoulDetail("s1")),
            state.backStacks[PebblesKey.People]!!.toList(),
        )
    }

    @Test
    fun `opening a detail over a tab root pushes`() {
        navigator.navigateToDetail(PebblesKey.SoulDetail("s1"))

        assertEquals(
            listOf<NavKey>(PebblesKey.Home, PebblesKey.SoulDetail("s1")),
            state.backStacks[PebblesKey.Home]!!.toList(),
        )
    }

    @Test
    fun `closing the open detail pops it`() {
        navigator.navigate(PebblesKey.People)
        navigator.navigateToDetail(PebblesKey.SoulDetail("s1"))

        navigator.closeDetail(PebblesKey.SoulDetail("s1"))

        assertEquals(listOf<NavKey>(PebblesKey.People), state.backStacks[PebblesKey.People]!!.toList())
    }

    @Test
    fun `closing a detail that is not on top leaves the stack alone`() {
        navigator.navigate(PebblesKey.People)
        navigator.navigateToDetail(PebblesKey.SoulDetail("s1"))

        navigator.closeDetail(PebblesKey.SoulDetail("s2"))

        assertEquals(
            listOf<NavKey>(PebblesKey.People, PebblesKey.SoulDetail("s1")),
            state.backStacks[PebblesKey.People]!!.toList(),
        )
    }

    @Test
    fun `closing a detail at a tab root leaves the stack alone`() {
        navigator.navigate(PebblesKey.People)

        navigator.closeDetail(PebblesKey.SoulDetail("s1"))

        assertEquals(PebblesKey.People, state.topLevelRoute)
        assertEquals(listOf<NavKey>(PebblesKey.People), state.backStacks[PebblesKey.People]!!.toList())
    }

    @Test
    fun `the open moment pressed again keeps its entry`() {
        navigator.navigate(PebblesKey.Path)
        navigator.navigateToDetail(PebblesKey.PebbleDetail("m1"))

        navigator.navigateToDetail(PebblesKey.PebbleDetail("m1"))

        assertEquals(
            listOf<NavKey>(PebblesKey.Path, PebblesKey.PebbleDetail("m1")),
            state.backStacks[PebblesKey.Path]!!.toList(),
        )
    }

    @Test
    fun `pressing another moment replaces the detail`() {
        navigator.navigate(PebblesKey.Path)
        navigator.navigateToDetail(PebblesKey.PebbleDetail("m1"))

        navigator.navigateToDetail(PebblesKey.PebbleDetail("m2"))

        assertEquals(
            listOf<NavKey>(PebblesKey.Path, PebblesKey.PebbleDetail("m2")),
            state.backStacks[PebblesKey.Path]!!.toList(),
        )
    }

    @Test
    fun `landing on a moment opens its page on the Path`() {
        navigator.navigate(PebblesKey.CompletePebble("m"))

        navigator.landOnMoment("m")

        assertEquals(PebblesKey.Path, state.topLevelRoute)
        assertEquals(
            listOf<NavKey>(PebblesKey.Path, PebblesKey.PebbleDetail("m", isLanding = true)),
            state.backStacks[PebblesKey.Path]!!.toList(),
        )
        assertEquals(listOf<NavKey>(PebblesKey.Home), state.backStacks[PebblesKey.Home]!!.toList())
    }

    @Test
    fun `landing from the Path replaces the flow with the moment's page`() {
        navigator.navigate(PebblesKey.Path)
        navigator.navigate(PebblesKey.CompletePebble("m"))

        navigator.landOnMoment("m")

        assertEquals(PebblesKey.Path, state.topLevelRoute)
        assertEquals(
            listOf<NavKey>(PebblesKey.Path, PebblesKey.PebbleDetail("m", isLanding = true)),
            state.backStacks[PebblesKey.Path]!!.toList(),
        )
    }

    @Test
    fun `landing closes the page of the moment just kept too`() {
        navigator.navigate(PebblesKey.Kept("m", CompleteOrigin.HOME_NEW_PEBBLE))
        navigator.navigate(PebblesKey.CompletePebble("m", CompleteOrigin.HOME_NEW_PEBBLE))

        navigator.landOnMoment("m")

        assertEquals(listOf<NavKey>(PebblesKey.Home), state.backStacks[PebblesKey.Home]!!.toList())
        assertEquals(
            listOf<NavKey>(PebblesKey.Path, PebblesKey.PebbleDetail("m", isLanding = true)),
            state.backStacks[PebblesKey.Path]!!.toList(),
        )
    }

    @Test
    fun `the flow of another moment leaves a kept page alone`() {
        navigator.navigate(PebblesKey.Kept("other"))
        navigator.navigate(PebblesKey.CompletePebble("m"))

        navigator.closeWithKept("m")

        assertEquals(PebblesKey.Kept("other"), state.backStacks[PebblesKey.Home]!!.last())
    }

    @Test
    fun `each batch is one of its own, and only one is open at a time`() {
        navigator.navigate(PebblesKey.Capture())
        navigator.openBatch(keepsPage = true)
        val first = navigator.state.currentStack.last()
        navigator.openBatch(keepsPage = false)
        assertEquals(first, navigator.state.currentStack.last())
        assertTrue(navigator.closeBatch(first as PebblesKey.Batch))
        navigator.openBatch(keepsPage = true)
        assertNotEquals(first, navigator.state.currentStack.last())
    }

    @Test
    fun `leaving a batch closes the start page under it, once`() {
        navigator.navigate(PebblesKey.SoulForm(null))
        navigator.navigate(PebblesKey.Capture())
        navigator.navigate(PebblesKey.Batch())

        assertTrue(navigator.closeBatch(PebblesKey.Batch()))
        assertFalse(navigator.closeBatch(PebblesKey.Batch()))

        assertEquals(listOf<NavKey>(PebblesKey.Home, PebblesKey.SoulForm(null)), state.currentStack.toList())
    }

    @Test
    fun `a start page that holds a moment is not closed with the batch over it`() {
        val batch = PebblesKey.Batch(keepsPage = true)
        navigator.navigate(PebblesKey.Capture())
        navigator.navigate(batch)

        assertTrue(navigator.closeBatch(batch))

        assertEquals(listOf<NavKey>(PebblesKey.Home, PebblesKey.Capture()), state.currentStack.toList())
    }
}
