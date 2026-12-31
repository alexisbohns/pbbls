package app.pbbls.android.testing

import android.content.Context
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R

private fun str(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

/** An answer of the first two questions, not the same words in the sentence. */
fun ComposeTestRule.figure(label: Int): SemanticsNodeInteraction = onNode(hasText(str(label)) and isSelectable())

/** An emotion or a domain to tap, not the same words in the sentence. */
fun ComposeTestRule.cell(name: String): SemanticsNodeInteraction = onNode(hasText(name) and isToggleable())

/** The first three questions, from the first: my week, positive, [emotion]. */
fun ComposeTestRule.answerUpToTheDomain(emotion: String) {
    figure(R.string.sentence_duration_week).performClick()
    waitForIdle()
    figure(R.string.sentence_polarity_positive).performClick()
    waitForIdle()
    cell(emotion).performClick()
    onNodeWithText(str(R.string.sentence_validate)).performClick()
    waitForIdle()
}
