package app.pbbls.android.features.path

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.features.path.card.MODEL_SWAP_MS
import app.pbbls.android.features.path.card.PEBBLE_CARD_TAG
import app.pbbls.android.features.path.objects.MomentObject
import app.pbbls.android.features.path.objects.MomentObjectContext
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjectSpec
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The held card changing model on its page (a card changed elsewhere, or picked here): any pair fades, classic included; the
 * height eases over the same time so the words below never jump; the shadow stays through the fade.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "en-rUS-w900dp-h1000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CardModelChangeTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun fullMotion() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    /** A model of a given aspect that casts a black shadow past its frame. */
    private class Shape(
        override val spec: MomentObjectSpec,
        private val tag: String,
        private val aspect: Float,
    ) : MomentObject {
        override fun aspect(snapshot: MomentObjectSnapshot): Float = aspect

        @Composable
        override fun Draw(
            snapshot: MomentObjectSnapshot,
            width: Dp,
            context: MomentObjectContext,
            modifier: Modifier,
        ) {
            Box(
                modifier
                    .size(width, width / aspect)
                    .drawBehind { drawRect(Color.Black, Offset(0f, size.height), Size(size.width, 12.dp.toPx())) }
                    .testTag(tag),
            )
        }
    }

    private val words = "Coffee with Ana before the train."
    private val loaded = UiFixtures.momentDetail(description = words, voice = VoiceNote("voice-1", "user/voice-1.m4a", 42_000))
    private var skin by mutableStateOf("tag")

    private fun page(drawing: (MomentObjectSpec) -> MomentObject?) {
        compose.setContent {
            PebblesTestHarness {
                PebblesTheme {
                    Box(Modifier.size(390.dp, 900.dp)) {
                        PebbleDetailContent(
                            uiState = PebbleDetailUiState.Content(loaded.copy(pebble = loaded.pebble?.copy(skin = skin))),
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
                            voice = { Box(Modifier.size(50.dp).testTag("below")) },
                            drawing = drawing,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun changeTo(slug: String) {
        compose.runOnUiThread {
            skin = slug
            Snapshot.sendApplyNotifications()
        }
    }

    private val tall = Shape(MomentObjects.TAG, "tag", 0.6f)
    private val wide = Shape(MomentObjects.TELEGRAM, "telegram", 2.2f)

    @Test
    fun `a bare model fades into the classic card, both there part way`() {
        page { spec -> if (spec == MomentObjects.CLASSIC) MomentObjectDrawings.of(spec) else tall }
        compose.mainClock.autoAdvance = false

        changeTo("classic")
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(MODEL_SWAP_MS / 2L)

        // Part way: the tag's object and the classic card are both on the page, the classic one the card's tagged shell.
        compose.onNodeWithTag("tag", useUnmergedTree = true).assertExists()
        compose.onAllNodes(hasTestTag(PEBBLE_CARD_TAG), useUnmergedTree = true).assertCountEquals(2)

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("tag", useUnmergedTree = true).assertDoesNotExist()
        compose.onAllNodes(hasTestTag(PEBBLE_CARD_TAG), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `the classic card fades into a bare model, both there part way`() {
        skin = "classic"
        page { spec -> if (spec == MomentObjects.CLASSIC) MomentObjectDrawings.of(spec) else wide }
        compose.mainClock.autoAdvance = false

        changeTo("telegram")
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(MODEL_SWAP_MS / 2L)

        compose.onNodeWithTag("telegram", useUnmergedTree = true).assertExists()
        compose.onAllNodes(hasTestTag(PEBBLE_CARD_TAG), useUnmergedTree = true).assertCountEquals(2)

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onAllNodes(hasTestTag(PEBBLE_CARD_TAG), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `what lies below the card eases from one place to the other over the fade, never jumps`() {
        page { spec -> if (spec == MomentObjects.TELEGRAM) wide else tall }
        val before =
            compose
                .onNodeWithTag("below", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
                .top.value
        compose.mainClock.autoAdvance = false

        changeTo("telegram")
        val seen = mutableListOf<Float>()
        compose.mainClock.advanceTimeByFrame()
        repeat((MODEL_SWAP_MS / 16) + 4) {
            compose.mainClock.advanceTimeBy(16)
            seen +=
                compose
                    .onNodeWithTag("below", useUnmergedTree = true)
                    .getUnclippedBoundsInRoot()
                    .top.value
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val after =
            compose
                .onNodeWithTag("below", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
                .top.value

        assertTrue("the telegram is shorter than the tag: $before -> $after", after < before - 100f)
        // Monotonic, in steps well below the whole way (no single jump of the 100+ dp between the two).
        val steps = (listOf(before) + seen + after).zipWithNext { a, b -> a - b }
        assertTrue("never goes back: $steps", steps.all { it >= -0.5f })
        assertTrue("no jump of more than a third of the way: ${steps.max()} of ${before - after}", steps.max() < (before - after) / 3f)
        val mid = seen[seen.size / 2]
        assertTrue("it is on its way half way through: $mid between $after and $before", mid < before - 10f && mid > after + 10f)
    }

    @Test
    fun `the shadow stays under the card while it fades`() {
        page { spec -> if (spec == MomentObjects.TELEGRAM) wide else tall }
        compose.mainClock.autoAdvance = false

        changeTo("telegram")
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(MODEL_SWAP_MS / 2L)
        val image = compose.onRoot().captureToImage().toPixelMap()
        val frame = compose.onNodeWithTag("telegram", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val density = compose.density.density
        // The shadow is a 12 dp band right under the incoming telegram's frame: darker than anything else around it.
        val y = ((frame.bottom.value + 4f) * density).toInt()
        val x = (((frame.left + frame.right).value / 2f) * density).toInt()
        val pixel = image[x, y]
        assertTrue("a shadow pixel under the fading card, got $pixel", pixel.red < 0.9f)
        compose.mainClock.autoAdvance = true
        assertEquals(1, 1)
    }
}
