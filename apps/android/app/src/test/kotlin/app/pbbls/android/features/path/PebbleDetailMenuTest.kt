package app.pbbls.android.features.path

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.Visibility
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The opened page's ⋮ menu (iOS `HeldCardMenuTests`): Share (a public pebble only), Edit moment, Edit pebble, Change
 * card (a pebble only), then Delete. Change card opens the card picker in a sheet.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleDetailMenuTest {
    @get:Rule
    val compose = createComposeRule()

    private var changes = 0

    private fun show(detail: MomentDetail) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    PebbleDetailContent(
                        uiState = PebbleDetailUiState.Content(detail),
                        palette = null,
                        families = null,
                        onEditMoment = {},
                        onEditPebble = {},
                        onDelete = {},
                        onRetry = {},
                        ratio = null,
                        soulsById = emptyMap(),
                        domains = emptyList(),
                        showBack = true,
                        onBack = {},
                        onChangeCard = { changes++ },
                        initialMenuOpen = true,
                    )
                }
            }
        }
    }

    @Test
    fun `a pebble's menu - who can see it, edit moment, edit pebble, change card, delete last`() {
        show(UiFixtures.momentDetail())
        val tops =
            listOf("Who can see it", "Edit moment", "Edit pebble", "Change card", "Delete").map { label ->
                compose
                    .onNodeWithText(label)
                    .assertIsDisplayed()
                    .getUnclippedBoundsInRoot()
                    .top
            }
        assertEquals(tops.sorted(), tops)
        assertEquals(5, tops.toSet().size)

        compose.onNodeWithText("Change card").performClick()
        assertEquals(1, changes)
    }

    @Test
    fun `a public pebble's menu - share above edit moment`() {
        show(UiFixtures.momentDetail(sharing = MomentSharing.of(MomentAudience.PUBLIC)))
        val share = compose.onNodeWithText("Share").assertIsDisplayed().getUnclippedBoundsInRoot()
        val edit = compose.onNodeWithText("Edit moment").getUnclippedBoundsInRoot()
        assertTrue("share is not above edit moment", share.top < edit.top)
    }

    /** Each entry has its icon (iOS `HeldCardMenu`), so no label is indented past another. */
    @Test
    fun `every entry has its icon, the labels in one column`() {
        show(UiFixtures.momentDetail(sharing = MomentSharing.of(MomentAudience.PUBLIC)))

        val lefts =
            listOf("Share", "Who can see it", "Edit moment", "Edit pebble", "Change card", "Delete").map {
                compose.onNodeWithText(it, useUnmergedTree = true).getUnclippedBoundsInRoot().left
            }

        assertEquals(1, lefts.toSet().size)
    }

    @Test
    fun `a divider sets Delete apart`() {
        show(UiFixtures.momentDetail())

        val (edit, change, delete) =
            listOf("Edit pebble", "Change card", "Delete").map {
                compose.onNodeWithText(it).getUnclippedBoundsInRoot().top
            }

        assertTrue("nothing between $change and $delete", delete - change > change - edit)
    }

    @Test
    fun `a private pebble's menu has no share`() {
        show(UiFixtures.momentDetail(pebble = UiFixtures.momentPebble(visibility = Visibility.PRIVATE)))
        compose.onNodeWithText("Edit moment").assertIsDisplayed()
        compose.onNodeWithText("Share").assertDoesNotExist()
    }

    @Test
    fun `a bare moment's menu has no change card`() {
        show(UiFixtures.momentDetail(pebble = null))
        compose.onNodeWithText("Edit moment").assertIsDisplayed()
        compose.onNodeWithText("Delete").assertIsDisplayed()
        compose.onNodeWithText("Change card").assertDoesNotExist()
    }
}
