package app.pbbls.android.core.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.Valence
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A moment in a list: its stone at 56 dp, whole with its shadow, and the words TalkBack reads. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-rUS-w400dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleRowTest {
    @get:Rule
    val compose = createComposeRule()

    private val stones = FakeStonePictures()
    private var moment by mutableStateOf(momentOf(Valence.HIGHLIGHT_MEDIUM))
    private var taps = 0

    private fun momentOf(valence: Valence): PathMoment = UiFixtures.pathMoment(pebble = UiFixtures.pathPebble(valence = valence))

    private fun show() {
        compose.setContent {
            PebblesTheme {
                PebblesTestHarness(stones = stones) {
                    Box(Modifier.background(Color.White).testTag(PAGE).padding(MARGIN.dp)) {
                        PebbleRow(
                            moment = moment,
                            families = listOf("joy", "fear"),
                            onTap = { taps++ },
                            onDelete = {},
                            hapticsOn = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `every stone is asked for at 56 dp, of both its families`() {
        show()
        Valence.entries.forEach {
            moment = momentOf(it)
            compose.waitForIdle()
            assertEquals(
                "$it",
                56,
                stones.asked
                    .last()
                    .inputs.displayed,
            )
        }
        assertEquals(setOf(listOf("joy", "fear")), stones.asked.map { it.inputs.families }.toSet())
    }

    /** The picture is 84 dp wide for a stone of 56, in a row that leaves it 8 dp above and below. */
    @Test
    fun `the row does not cut the stone's shadow`() {
        val image = ImageBitmap(168, 168)
        Canvas(image).drawRect(0f, 0f, 168f, 168f, Paint().apply { color = Color.Blue })
        stones.picture = StonePicture.Ready(image, exact = true)
        show()

        val page = compose.onNodeWithTag(PAGE).captureToImage().toPixelMap()

        val middle = (MARGIN + 4 + 28) * 2
        val rowBottom = page.height - MARGIN * 2
        assertEquals(Color.Blue, page[middle, rowBottom + 6])
        assertEquals(Color.Blue, page[middle, MARGIN * 2 - 6])
        assertEquals(Color.Blue, page[(MARGIN - 3) * 2, page.height / 2])
        assertEquals(Color.White, page[middle, rowBottom + 16])
    }

    @Test
    fun `it says its name and date, and nothing of its stone, with or without a pebble`() {
        show()
        for (at in listOf(moment, moment.copy(pebble = null))) {
            moment = at
            compose.waitForIdle()
            val row = compose.onNodeWithText("Morning walk").fetchSemanticsNode().config
            assertEquals(listOf("Morning walk", "Oct 12, 2026"), row[SemanticsProperties.Text].map { it.text })
            assertNotNull(row.getOrNull(SemanticsActions.OnClick))
            assertNotNull(row.getOrNull(SemanticsActions.OnLongClick))
            val described = SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)
            assertEquals(0, compose.onAllNodes(described).fetchSemanticsNodes().size)
        }
    }

    @Test
    fun `a tap opens it, a long press its menu`() {
        show()
        compose.onNodeWithText("Morning walk").performClick()
        assertEquals(1, taps)

        compose.onNodeWithText("Morning walk").performTouchInput { longClick() }
        compose.onNodeWithText("Delete").assertExists()
        assertEquals(1, taps)
    }

    private companion object {
        const val PAGE = "page"
        const val MARGIN = 20
    }
}
