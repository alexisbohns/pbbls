package app.pbbls.android.features.path

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The opened page's ⋮ menu (iOS `HeldCardMenuTests`): Edit moment, Edit pebble, Change card (a pebble only), then
 * Delete. Change card opens the card picker in a sheet.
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
                        onEditMoment = {},
                        onEditPebble = {},
                        onDelete = {},
                        onShare = null,
                        onRetry = {},
                        photo = null,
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
    fun `a pebble's menu - edit moment, edit pebble, change card, delete last`() {
        show(UiFixtures.momentDetail())
        val tops =
            listOf("Edit moment", "Edit pebble", "Change card", "Delete").map { label ->
                compose
                    .onNodeWithText(label)
                    .assertIsDisplayed()
                    .getUnclippedBoundsInRoot()
                    .top
            }
        assertEquals(tops.sorted(), tops)
        assertEquals(4, tops.toSet().size)

        compose.onNodeWithText("Change card").performClick()
        assertEquals(1, changes)
    }

    @Test
    fun `a bare moment's menu has no change card`() {
        show(UiFixtures.momentDetail(pebble = null))
        compose.onNodeWithText("Edit moment").assertIsDisplayed()
        compose.onNodeWithText("Delete").assertIsDisplayed()
        compose.onNodeWithText("Change card").assertDoesNotExist()
    }
}
