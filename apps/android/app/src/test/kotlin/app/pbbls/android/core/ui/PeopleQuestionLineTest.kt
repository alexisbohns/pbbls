package app.pbbls.android.core.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PageWindow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class PeopleQuestionLineTest {
    @get:Rule
    val compose = createComposeRule()

    private var isBehind by mutableStateOf(true)
    private var answers = 0

    private fun tapAfter(ms: Long) {
        compose.mainClock.advanceTimeBy(ms)
        compose.onNodeWithText("Show").performClick()
        compose.waitForIdle()
    }

    /** A sheet slides away over it: what is tapped as it goes was meant for the sheet. */
    @Test
    fun `its half second starts when it can be pressed, and starts again after another window`() {
        compose.setContent {
            PageWindow(isFocused = !isBehind) {
                PeopleQuestionLine(question = "Too?", yes = "Show", onYes = { answers += 1 }, onNo = {}) {}
            }
        }
        tapAfter(QUESTION_SETTLES_MS * 2)
        assertEquals("behind a sheet", 0, answers)
        isBehind = false
        compose.waitForIdle()
        tapAfter(QUESTION_SETTLES_MS / 2)
        assertEquals("too soon", 0, answers)
        tapAfter(QUESTION_SETTLES_MS)
        assertEquals(1, answers)
        isBehind = true
        compose.waitForIdle()
        isBehind = false
        compose.waitForIdle()
        tapAfter(QUESTION_SETTLES_MS / 2)
        assertEquals("too soon again", 1, answers)
    }
}
