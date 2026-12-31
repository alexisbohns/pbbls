package app.pbbls.android.testing

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule

/** All that is said by itself on the page as it is, live region by live region. */
fun ComposeTestRule.liveTexts(): List<String> =
    onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        .fetchSemanticsNodes()
        .mapNotNull { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")
                ?: node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
        }

/** [liveTexts], once a failure that just came has had the time to be said. */
fun ComposeTestRule.announced(): List<String> {
    waitForIdle()
    mainClock.advanceTimeBy(300)
    waitForIdle()
    return liveTexts()
}

/** Long enough for what was said to be over: only something new is announced from here. */
fun ComposeTestRule.afterAnnouncement() {
    mainClock.advanceTimeBy(6_000)
    waitForIdle()
}
