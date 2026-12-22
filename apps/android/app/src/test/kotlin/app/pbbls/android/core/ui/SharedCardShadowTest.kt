package app.pbbls.android.core.ui

import android.app.Application
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The flight's bounds hold the room a card paints past its frame (its shadow), and the layout never sees it: a card with the
 * shared bounds is the size and at the place it would be without them, with loose or tight constraints.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w400dp-h800dp-mdpi")
class SharedCardShadowTest {
    @get:Rule
    val compose = createComposeRule()

    private fun inFlightScope(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            SharedTransitionLayout {
                AnimatedContent(targetState = true, label = "flight") { shown ->
                    if (shown) {
                        CompositionLocalProvider(
                            LocalSharedTransitionScope provides this@SharedTransitionLayout,
                            LocalNavAnimatedContentScope provides this,
                            content = content,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `a card with shared bounds is its own size and the next one follows it`() {
        inFlightScope {
            Column {
                Box(sharedCardBounds("m", 200.dp).size(200.dp, 100.dp).testTag("card"))
                Box(Modifier.size(50.dp).testTag("next"))
            }
        }
        compose.waitForIdle()

        val card = compose.onNodeWithTag("card").getUnclippedBoundsInRoot()
        val next = compose.onNodeWithTag("next").getUnclippedBoundsInRoot()
        assertEquals(200f, (card.right - card.left).value, 0.5f)
        assertEquals(100f, (card.bottom - card.top).value, 0.5f)
        assertEquals("the card is where it would be", 0f, card.left.value, 0.5f)
        assertEquals("the next one follows its foot, not the room", card.bottom.value, next.top.value, 0.5f)
    }

    @Test
    fun `tight constraints reach the card unchanged`() {
        inFlightScope {
            Box(Modifier.size(120.dp)) {
                Box(sharedCardBounds("m", 120.dp).fillMaxSize().testTag("card"))
            }
        }
        compose.waitForIdle()

        val card = compose.onNodeWithTag("card").getUnclippedBoundsInRoot()
        assertEquals(120f, (card.right - card.left).value, 0.5f)
        assertEquals(120f, (card.bottom - card.top).value, 0.5f)
    }
}
