package app.pbbls.android.features.path.card

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.features.path.card.logic.MarkPrintMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The print's two slots and what runs in them (iOS `MarkPrint`), apart from the page that plays it. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkPrintTest {
    @get:Rule
    val compose = createComposeRule()

    @Composable
    private fun Block(
        height: Dp,
        modifier: Modifier = Modifier,
    ) = Box(modifier.width(100.dp).height(height))

    private fun slotHeight(ramp: Float): Dp {
        compose.setContent {
            PrintSlot({ ramp }, Modifier.testTag(SLOT)) {
                Block(100.dp)
                Block(300.dp)
            }
        }
        val bounds = compose.onNodeWithTag(SLOT).getUnclippedBoundsInRoot()
        return bounds.bottom - bounds.top
    }

    @Test
    fun `a slot at 0 is as tall as its first child`() = assertEquals(100f, slotHeight(0f).value, .5f)

    @Test
    fun `a slot half way is half way between`() = assertEquals(200f, slotHeight(.5f).value, .5f)

    @Test
    fun `a slot at 1 is as tall as its last child`() = assertEquals(300f, slotHeight(1f).value, .5f)

    @Test
    fun `mid-print nothing is read or pressed, and the sealed object gets the mark's landing`() {
        val landings = mutableListOf<Float>()
        var pressed = false
        compose.setContent {
            MarkPrint(
                state = MarkPrintState(MarkPrintMotion.PRESS_AT),
                unsealed = { Block(100.dp) },
                sealed = { landing ->
                    landings += landing
                    Block(100.dp)
                },
                bareBlocks = { androidx.compose.material3.Text("Make it", Modifier.clickable { pressed = true }) },
                pebbleBlocks = { androidx.compose.material3.Text("Voice") },
            )
        }

        compose.onNodeWithText("Make it").assertDoesNotExist()
        compose.onNodeWithText("Voice").assertDoesNotExist()
        compose.onNodeWithText("Make it", useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertFalse("a touch reached the page mid-print", pressed)
        assertEquals(MarkPrintMotion.mark(MarkPrintMotion.PRESS_AT), landings.last(), 0f)
    }

    @Test
    fun `at rest the page is read and pressed, its mark laid`() {
        val landings = mutableListOf<Float>()
        compose.setContent {
            MarkPrint(
                state = null,
                unsealed = null,
                sealed = { landing ->
                    landings += landing
                    Block(100.dp, Modifier.fillMaxWidth())
                },
                bareBlocks = null,
                pebbleBlocks = { androidx.compose.material3.Text("Voice") },
            )
        }

        compose.onNodeWithText("Voice").assertExists()
        assertEquals(1f, landings.last(), 0f)
    }

    @Test
    fun `the print runs the objects over swap and the blocks by their own windows`() {
        val at = PrintRamps.at(.15f, crossfade = false, wordsOnCard = false)

        assertEquals(.5f, at.objects, TOLERANCE)
        assertEquals(0f, at.blocks, TOLERANCE)
        assertEquals(1f, at.bareAlpha, TOLERANCE)
        assertEquals(0f, at.pebbleAlpha, TOLERANCE)

        val late = PrintRamps.at(.7f, crossfade = false, wordsOnCard = false)
        assertEquals(1f, late.objects, TOLERANCE)
        assertEquals(.25f, late.blocks, TOLERANCE)
        assertEquals(.5f, late.bareAlpha, TOLERANCE)
        assertEquals("never both at once", 0f, late.pebbleAlpha, TOLERANCE)
    }

    /** iOS: the objects and both slots run on t alone, only the blocks by halves, so an object is always shown. */
    @Test
    fun `a crossfade runs the objects on the whole timeline and the blocks by halves`() {
        val at = PrintRamps.at(.25f, crossfade = true, wordsOnCard = false)

        assertEquals(.25f, at.objects, TOLERANCE)
        assertEquals(.25f, at.blocks, TOLERANCE)
        assertEquals(.5f, at.bareAlpha, TOLERANCE)
        assertEquals(0f, at.pebbleAlpha, TOLERANCE)
        assertEquals(.5f, PrintRamps.at(.75f, crossfade = true, wordsOnCard = false).pebbleAlpha, TOLERANCE)
    }

    /** A classic card carries the words inside its shell: the bare ones leave as it comes, so they never show twice. */
    @Test
    fun `where the card carries the words, the bare ones leave as it arrives`() {
        assertEquals(.5f, PrintRamps.at(.15f, crossfade = false, wordsOnCard = true).bareAlpha, TOLERANCE)
        assertEquals(.75f, PrintRamps.at(.25f, crossfade = true, wordsOnCard = true).bareAlpha, TOLERANCE)
    }

    private companion object {
        const val SLOT = "slot"
        const val TOLERANCE = .0001f
    }
}
