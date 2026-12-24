package app.pbbls.android.features.path.card

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.features.path.sharing.SharingLine
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The sharing row (iOS `MomentPageBlocks.sharingRow`): who can see the moment, on a pebble and a bare moment alike. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w390dp-h800dp-xhdpi")
class MomentPageBlocksTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun show(sharing: SharingLine?) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme { MomentPageBlocks(UiFixtures.momentDetail(description = "x"), voice = null, sharing = sharing) }
            }
        }
    }

    private fun spoken(label: String) = context.getString(R.string.sharing_row_a11y, label)

    @Test
    fun `the row says who can see the moment and opens the sheet`() {
        var taps = 0
        show(SharingLine("Léa and Tom", MomentAudience.PEOPLE, onTap = { taps++ }))

        compose.onNodeWithContentDescription(spoken("Léa and Tom"), useUnmergedTree = true).assertIsDisplayed()
        compose.onNode(hasClickAction()).performClick()
        assertEquals(1, taps)
    }

    @Test
    fun `it is heard that the photo stays private`() {
        show(SharingLine("My connections", MomentAudience.CONNECTIONS, photoStaysPrivate = true))

        val photo = context.getString(R.string.sharing_photo_stays_private)
        compose.onNodeWithContentDescription(spoken("My connections") + " " + photo).assertIsDisplayed()
        compose.onNode(hasClickAction()).assertDoesNotExist()
    }

    @Test
    fun `no row until the audience is known`() {
        show(sharing = null)

        compose.onAllNodes(hasContentDescription(spoken(""), substring = true)).assertCountEquals(0)
    }
}
