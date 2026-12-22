package app.pbbls.android.features.path.objects.telegram

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.core.data.LocalSnapURLCache
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.features.path.objects.OBJECT_HOST_TAG
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * In flight the telegram is drawn at the Path's width and at the opened page's, scaled onto each other and cross-faded:
 * anything that is not at the same share of the width in both doubles its words. A phone's density (420 dpi), so units are
 * not whole pixels.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w411dp-h1200dp-420dpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TelegramStripPlacesTest {
    @get:Rule
    val compose = createComposeRule()

    /** The box of a strip, or of something printed, on the form, in pixels. */
    private data class Box0(
        val top: Float,
        val height: Float,
        val form: Float,
    )

    @Test
    fun `the printed form and every strip are at the same share of the width on the Path and on the opened page`() =
        // Four strips of the longest message.
        assertKeepsItsPlaces(ObjectFixtures.longest(photo = null))

    @Test
    fun `a telegram to nobody keeps its places too, its dash in the people's place`() =
        assertKeepsItsPlaces(ObjectFixtures.longest(photo = null).copy(souls = emptyList()))

    private fun assertKeepsItsPlaces(snapshot: MomentObjectSnapshot) {
        var width by mutableStateOf(PATH.first())
        var fontScale by mutableFloatStateOf(1f)
        compose.setContent {
            PebblesTestHarness {
                val base = LocalDensity.current
                CompositionLocalProvider(LocalSnapURLCache provides null, LocalDensity provides Density(base.density, fontScale)) {
                    PebblesTheme {
                        Box(Modifier.testTag(OBJECT_HOST_TAG)) {
                            TelegramObject.Draw(snapshot, width, ObjectFixtures.context(snapshot), Modifier)
                        }
                    }
                }
            }
        }

        fun boxes(at: Dp): Pair<List<Box0>, List<Box0>> {
            width = at
            compose.waitForIdle()
            val host = compose.onNodeWithTag(OBJECT_HOST_TAG).fetchSemanticsNode()

            fun tagged(tag: String) =
                compose
                    .onAllNodesWithTag(tag, useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .map { Box0(it.positionInRoot.y - host.positionInRoot.y, it.size.height.toFloat(), host.size.width.toFloat()) }
            return tagged(TelegramObject.PRINTED_TAG) to tagged(TelegramObject.STRIP_TAG)
        }

        val off = mutableListOf<String>()
        for (scale in listOf(1f, 1.5f)) {
            fontScale = scale
            val opened = OPENED.associateWith { boxes(it) }
            for (path in PATH) {
                val small = boxes(path)
                for ((page, large) in opened) {
                    // The header and its rule, two dividers, three labels and values, the grid's rule, "To", the people, their rule.
                    // With nobody to name, a dash stands where the people do.
                    assertEquals("the printed form at $path", PRINTED, small.first.size)
                    assertEquals("the printed form at $page", PRINTED, large.first.size)
                    assertEquals("four strips at $path", 4, small.second.size)
                    assertEquals("four strips at $page", 4, large.second.size)
                    val named =
                        small.first.zip(large.first).mapIndexed { i, pair -> "printed ${i + 1}" to pair } +
                            small.second.zip(large.second).mapIndexed { i, pair -> "strip ${i + 1}" to pair }
                    for ((what, pair) in named) {
                        val (a, b) = pair
                        val top = a.top / a.form * b.form - b.top
                        val height = a.height / a.form * b.form - b.height
                        // One rounding at each width: half a pixel on the page, and half a Path pixel scaled up to it (and a hair for the
                        // forms' own widths, rounded too).
                        val rounding = 0.55f + 0.5f * b.form / a.form
                        if (abs(top) > rounding) off += "fs=$scale $path>$page $what top %+.2f".format(top)
                        if (abs(height) > rounding) off += "fs=$scale $path>$page $what height %+.2f".format(height)
                    }
                }
            }
        }
        assertTrue("further apart, scaled, than rounding once allows:\n${off.joinToString("\n")}", off.isEmpty())
    }

    private companion object {
        const val PRINTED = 14

        /** The Path's widths on a 411 dp phone, one per intensity, and the opened page's on 390, 393 and 411 dp phones. */
        val PATH: List<Dp> = listOf(277.2.dp, 303.6.dp, 330.dp)
        val OPENED: List<Dp> = listOf(358.dp, 361.dp, 379.dp)
    }
}
