package app.pbbls.android.features.path.card

import android.app.Application
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** One print under way: where it plays on a scrolling page, and on which clock. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi")
class MarkPrintStateTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var scroll: ScrollState

    @Test
    fun `play under reduce motion lands at once`() =
        runTest {
            val state = MarkPrintState()

            // No frame clock in this scope: a frame waited for would throw.
            state.play(reduceMotion = true)

            assertEquals(1f, state.progress, 0f)
            assertTrue(state.done)
            // Not a print: nothing presses.
            assertTrue(state.crossfade)
        }

    @Test
    fun `a frozen state stays where it was pinned`() =
        runTest {
            val state = MarkPrintState(.5f)

            state.play(reduceMotion = false)
            state.play(reduceMotion = true)

            assertEquals(.5f, state.progress, 0f)
            assertFalse(state.done)
        }

    @Test
    fun `an object on screen is printed on where it stands`() {
        val state = play(above = 100.dp, objectHeight = 400.dp)

        assertFalse(state.crossfade)
        assertTrue(state.done)
        assertEquals("the page did not move", 0, scroll.value)
    }

    @Test
    fun `an object below the fold is brought into view and printed on`() {
        val state = play(above = 1_500.dp, objectHeight = 400.dp)

        assertFalse(state.crossfade)
        assertTrue(state.done)
        assertObjectWithin(foot = 800.dp)
    }

    @Test
    fun `the object is brought above what covers the view's foot`() {
        val state = play(above = 1_500.dp, objectHeight = 400.dp, covered = 48.dp)

        assertFalse(state.crossfade)
        assertObjectWithin(foot = 752.dp)
    }

    @Test
    fun `an object taller than the view crossfades where it is`() {
        val state = play(above = 1_500.dp, objectHeight = 1_000.dp)

        assertTrue(state.crossfade)
        assertTrue(state.done)
        assertEquals("the page did not move", 0, scroll.value)
    }

    @Test
    fun `a page that measured no object crossfades`() {
        val state = MarkPrintState()
        compose.setContent {
            Box(Modifier.fillMaxSize().markPrintViewport(state))
            LaunchedEffect(state) { state.play(reduceMotion = false) }
        }
        compose.waitForIdle()

        assertTrue(state.crossfade)
        assertTrue(state.done)
    }

    @Test
    fun `the print runs linearly over 1200 ms`() {
        compose.mainClock.autoAdvance = false
        val state = start(above = 100.dp, objectHeight = 400.dp)

        compose.mainClock.advanceTimeBy(600)
        // A few frames go to measuring and starting the timeline.
        assertEquals(.5f, state.progress, .05f)
        compose.mainClock.advanceTimeBy(700)
        assertTrue(state.done)
    }

    @Test
    fun `the crossfade runs over 250 ms`() {
        compose.mainClock.autoAdvance = false
        val state = start(above = 0.dp, objectHeight = 1_000.dp)

        compose.mainClock.advanceTimeBy(100)
        assertTrue(state.crossfade)
        assertFalse(state.done)
        compose.mainClock.advanceTimeBy(250)
        assertTrue(state.done)
    }

    private fun play(
        above: Dp,
        objectHeight: Dp,
        covered: Dp = 0.dp,
    ): MarkPrintState {
        val state = start(above, objectHeight, covered)
        compose.waitForIdle()
        return state
    }

    /** A bare page standing in: it scrolls under a viewport short of its foot by [covered]. */
    private fun start(
        above: Dp,
        objectHeight: Dp,
        covered: Dp = 0.dp,
    ): MarkPrintState {
        val state = MarkPrintState()
        compose.setContent {
            scroll = rememberScrollState()
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Spacer(Modifier.height(above))
                    val bare = Modifier.testTag(OBJECT).markPrintObject(state)
                    Box(bare.fillMaxWidth().height(objectHeight))
                    Spacer(Modifier.height(BELOW))
                }
                Box(Modifier.fillMaxSize().padding(bottom = covered).markPrintViewport(state))
            }
            LaunchedEffect(state) { state.play(reduceMotion = false) }
        }
        return state
    }

    private fun assertObjectWithin(foot: Dp) {
        val bounds = compose.onNodeWithTag(OBJECT).getUnclippedBoundsInRoot()
        assertTrue("top ${bounds.top}", bounds.top >= 0.dp)
        assertTrue("bottom ${bounds.bottom} past $foot", bounds.bottom <= foot + 1.dp)
    }

    private companion object {
        const val OBJECT = "object"
        val BELOW = 400.dp
    }
}
