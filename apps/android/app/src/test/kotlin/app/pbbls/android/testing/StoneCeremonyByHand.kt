package app.pbbls.android.testing

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick

/** Longer than a ceremony waits for its stone. */
private const val STONE_WAIT_MS = 3_200L

/**
 * To the end of the stone's ceremony, whose page takes no touch before: the stone may never come in a test, so its limit
 * goes by, then [next], Continue's label, sends it to its day.
 */
fun ComposeTestRule.passTheCeremony(next: String) {
    waitForIdle()
    mainClock.advanceTimeBy(STONE_WAIT_MS)
    waitForIdle()
    onNodeWithText(next).performClick()
    waitForIdle()
}
