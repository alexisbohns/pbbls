package app.pbbls.android.navigation

import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * One moment is one detail entry, keyed by its id alone: the saved state and the ViewModel of the
 * page follow this string, so it must not move with the key's shape.
 */
class PebbleDetailContentKeyTest {
    private val provider =
        run {
            val state =
                NavigationState(
                    startRoute = PebblesKey.Path,
                    topLevelRoute = mutableStateOf(PebblesKey.Path),
                    backStacks = PebblesKey.tabs.associateWith { NavBackStack<NavKey>(it) },
                )
            val navigator = Navigator(state)
            entryProvider<NavKey> {
                pebblesEntries(navigator, onSignOut = {}, welcomeContentRevealed = { true }, onOnboardingFinished = {})
            }
        }

    @Test
    fun `the content key is the moment's id`() {
        assertEquals("PebbleDetail:m1", provider(PebblesKey.PebbleDetail("m1")).contentKey)
    }

    @Test
    fun `another moment is another entry`() {
        assertNotEquals(
            provider(PebblesKey.PebbleDetail("m1")).contentKey,
            provider(PebblesKey.PebbleDetail("m2")).contentKey,
        )
    }
}
