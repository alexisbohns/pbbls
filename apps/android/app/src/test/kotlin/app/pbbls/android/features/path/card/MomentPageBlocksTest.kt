package app.pbbls.android.features.path.card

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The sharing row (iOS `MomentPageBlocks.sharing`): a pebble's page says who can see it, the grade on screen and what it
 * means for TalkBack only. A bare moment has no sharing yet.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w390dp-h800dp-xhdpi")
class MomentPageBlocksTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun show(
        detail: MomentDetail,
        isPebble: Boolean,
    ) {
        compose.setContent {
            PebblesTestHarness { PebblesTheme { MomentPageBlocks(detail, voice = null, isPebble = isPebble) } }
        }
    }

    private fun assertRow(
        visibility: Visibility,
        label: Int,
        explanation: Int,
    ) {
        show(UiFixtures.momentDetail(pebble = UiFixtures.momentPebble(visibility = visibility)), isPebble = true)

        val grade = context.getString(label)
        val sentence = context.getString(explanation)
        val spoken = context.getString(R.string.visibility_badge_a11y, grade) + ". " + sentence
        compose.onNodeWithContentDescription(spoken).assertIsDisplayed()
        // Heard, never printed.
        compose.onAllNodes(hasText(sentence, substring = true), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `a secret pebble says so, with its own sentence`() =
        assertRow(Visibility.SECRET, R.string.visibility_secret, R.string.record_privacy_secret_explanation)

    @Test
    fun `a private pebble says so, with its own sentence`() =
        assertRow(Visibility.PRIVATE, R.string.visibility_private, R.string.record_privacy_private_explanation)

    @Test
    fun `a public pebble says so, with its own sentence`() =
        assertRow(Visibility.PUBLIC, R.string.visibility_public, R.string.record_privacy_public_explanation)

    @Test
    fun `a bare moment prints no sharing row`() {
        show(UiFixtures.momentDetail(description = "x", pebble = null), isPebble = false)

        val prefix = context.getString(R.string.visibility_badge_a11y, "")
        compose.onAllNodes(hasContentDescription(prefix, substring = true)).assertCountEquals(0)
    }
}
