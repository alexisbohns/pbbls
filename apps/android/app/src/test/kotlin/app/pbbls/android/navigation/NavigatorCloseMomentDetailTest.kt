package app.pbbls.android.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import org.junit.Assert.assertEquals
import org.junit.Test

/** [Navigator.closeMomentDetail] closes the open detail of a moment by its id. */
class NavigatorCloseMomentDetailTest {
    private fun navigatorOn(vararg path: PebblesKey): Pair<Navigator, NavigationState> {
        val backStacks =
            PebblesKey.tabs.associateWith { tab ->
                NavBackStack<NavKey>(*(if (tab == PebblesKey.Path) path.toList() else listOf(tab)).toTypedArray())
            }
        val state =
            NavigationState(
                startRoute = PebblesKey.Path,
                topLevelRoute = mutableStateOf(PebblesKey.Path),
                backStacks = backStacks,
            )
        return Navigator(state) to state
    }

    @Test
    fun `closes the open detail of that moment`() {
        val (navigator, state) = navigatorOn(PebblesKey.Path, PebblesKey.PebbleDetail("m1"))

        navigator.closeMomentDetail("m1")

        assertEquals(listOf<NavKey>(PebblesKey.Path), state.backStacks[PebblesKey.Path]!!.toList())
    }

    @Test
    fun `leaves another moment's detail open`() {
        val (navigator, state) = navigatorOn(PebblesKey.Path, PebblesKey.PebbleDetail("m2"))

        navigator.closeMomentDetail("m1")

        assertEquals(PebblesKey.PebbleDetail("m2"), state.backStacks[PebblesKey.Path]!!.last())
    }

    @Test
    fun `leaves a form on top of the detail`() {
        val (navigator, state) = navigatorOn(PebblesKey.Path, PebblesKey.PebbleDetail("m1"), PebblesKey.EditPebble("m1"))

        navigator.closeMomentDetail("m1")

        assertEquals(
            listOf(PebblesKey.Path, PebblesKey.PebbleDetail("m1"), PebblesKey.EditPebble("m1")),
            state.backStacks[PebblesKey.Path]!!.toList(),
        )
    }

    @Test
    fun `leaves a stack holding only the tab root`() {
        val (navigator, state) = navigatorOn(PebblesKey.Path)

        navigator.closeMomentDetail("m1")

        assertEquals(listOf<NavKey>(PebblesKey.Path), state.backStacks[PebblesKey.Path]!!.toList())
    }

    @Test
    fun `closes the detail in its own tab when another tab is showing`() {
        val (navigator, state) = navigatorOn(PebblesKey.Path, PebblesKey.PebbleDetail("m1"))
        navigator.navigate(PebblesKey.Home)

        navigator.closeMomentDetail("m1")

        assertEquals(listOf<NavKey>(PebblesKey.Path), state.backStacks[PebblesKey.Path]!!.toList())
        assertEquals(listOf<NavKey>(PebblesKey.Home), state.backStacks[PebblesKey.Home]!!.toList())
        assertEquals(PebblesKey.Home, state.topLevelRoute)
    }

    @Test
    fun `closes the detail of that moment in every tab that has it open`() {
        val (navigator, state) = navigatorOn(PebblesKey.Path, PebblesKey.PebbleDetail("m1"))
        navigator.navigate(PebblesKey.People)
        navigator.navigate(PebblesKey.PebbleDetail("m1"))

        navigator.closeMomentDetail("m1")

        assertEquals(listOf<NavKey>(PebblesKey.Path), state.backStacks[PebblesKey.Path]!!.toList())
        assertEquals(listOf<NavKey>(PebblesKey.People), state.backStacks[PebblesKey.People]!!.toList())
    }
}
