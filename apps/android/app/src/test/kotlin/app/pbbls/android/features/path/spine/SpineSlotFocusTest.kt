package app.pbbls.android.features.path.spine

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneId

/**
 * What a keyboard or a D-pad sees on a moment's slot (#1813): an object has no ripple, so it is outlined while focused,
 * outside its frame. The classic card keeps its ripple's own focus state, inside its shape.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SpineSlotFocusTest {
    @get:Rule
    val compose = createComposeRule()

    private val bare: PathMoment =
        UiFixtures.pathMoment(id = "bare", name = "Coffee", pebble = null).copy(excerpt = "Coffee with Ana before the train.")

    private val classic: PathMoment =
        UiFixtures.pathMoment(id = "classic", name = "Walk", firstSnapPath = "u/s").let {
            it.copy(pebble = it.pebble?.copy(skin = "classic"))
        }

    private val requester = FocusRequester()

    /** Somewhere else for the focus to go, which draws nothing. */
    private val elsewhere = FocusRequester()
    private lateinit var inputMode: InputModeManager
    private var focused = false

    private fun show(moment: PathMoment) {
        compose.setContent {
            inputMode = LocalInputModeManager.current
            PebblesTestHarness {
                PebblesTheme {
                    // Room round the slot for what is drawn outside it.
                    Box(Modifier.testTag(HOST).background(Color.White).padding(ROOM)) {
                        Box(Modifier.size(1.dp).focusRequester(elsewhere).focusable())
                        Box(Modifier.width(300.dp)) {
                            SpineSlot(
                                moment = moment,
                                palette = null,
                                families = null,
                                soulsById = emptyMap(),
                                personsOrder = emptyList(),
                                aspect = null,
                                column = 300.dp,
                                description = rememberSlotDescription(moment, ZoneId.of("UTC")),
                                hapticsOn = { false },
                                onPress = {},
                                onOpen = {},
                                onRequestDelete = {},
                                modifier =
                                    Modifier
                                        .testTag(SLOT)
                                        .focusRequester(requester)
                                        .onFocusChanged { focused = it.hasFocus },
                                ratioOverride = 1.5f,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun image(): PixelMap {
        compose.waitForIdle()
        return compose.onNodeWithTag(HOST).captureToImage().toPixelMap()
    }

    private fun focusFromKeyboard() {
        compose.runOnIdle {
            inputMode.requestInputMode(InputMode.Keyboard)
            requester.requestFocus()
        }
        compose.waitForIdle()
        assertTrue("the slot holds the focus", focused)
    }

    /** How many pixels differ, inside [frame] (the slot, in dp of the root) and outside it (xhdpi: two px each). */
    private fun PixelMap.changed(
        other: PixelMap,
        frame: DpRect,
    ): Pair<Int, Int> {
        val across = (frame.left.value * 2).toInt() until (frame.right.value * 2).toInt()
        val down = (frame.top.value * 2).toInt() until (frame.bottom.value * 2).toInt()
        var inside = 0
        var outside = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (this[x, y] == other[x, y]) continue
                if (x in across && y in down) inside++ else outside++
            }
        }
        return inside to outside
    }

    private fun frame(): DpRect = compose.onNodeWithTag(SLOT).getUnclippedBoundsInRoot()

    @Test
    fun `an object focused from a keyboard is outlined outside its frame, and only while focused`() {
        show(bare)
        val rest = image()
        val frame = frame()

        focusFromKeyboard()
        val (_, outside) = image().changed(rest, frame)
        // A line all the way round: at least its two long sides.
        assertTrue("$outside pixels changed round the object", outside > (frame.right - frame.left).value * 4)

        compose.runOnIdle { elsewhere.requestFocus() }
        compose.waitForIdle()
        assertFalse(focused)
        assertEquals(0 to 0, image().changed(rest, frame))
    }

    @Test
    fun `the classic card shows its own focus and no second outline`() {
        show(classic)
        val rest = image()
        val frame = frame()

        focusFromKeyboard()
        val (inside, outside) = image().changed(rest, frame)

        assertTrue("the card's ripple shows the focus", inside > 0)
        assertEquals("nothing is drawn round the card", 0, outside)
    }

    @Test
    fun `a tap leaves no outline on an object`() {
        show(bare)
        val rest = image()
        val frame = frame()

        compose.onNodeWithTag(SLOT).performClick()

        assertFalse("a finger takes no focus", focused)
        assertEquals(0 to 0, image().changed(rest, frame))
    }

    private companion object {
        const val HOST = "host"
        const val SLOT = "slot"
        val ROOM = 16.dp
    }
}
