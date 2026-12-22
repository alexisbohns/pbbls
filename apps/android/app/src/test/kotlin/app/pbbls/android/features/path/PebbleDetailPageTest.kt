package app.pbbls.android.features.path

import android.app.Application
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.ui.LocalSharedTransitionScope
import app.pbbls.android.features.path.card.MarkPrintState
import app.pbbls.android.features.path.card.PEBBLE_CARD_TAG
import app.pbbls.android.features.path.card.block.PEBBLE_BLOCK_TAG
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
 * The pebble's page under its object (iOS `HeldCardPageBlocks`): the words, the voice and the collections, then the
 * pebble block. On a page of its own they are there from the first frame; under a flight they come in as it lands.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "fr-rFR-w412dp-h2000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PebbleDetailPageTest {
    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf<PebbleDetailUiState>(PebbleDetailUiState.Loading)
    private var print by mutableStateOf<MarkPrintState?>(null)
    private var open by mutableStateOf(false)

    @Before
    fun fullMotion() = motion(1f)

    private fun motion(scale: Float) {
        val context = ApplicationProvider.getApplicationContext<Application>()
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
    }

    private fun detail(
        skin: String = "tag",
        words: String? = WORDS,
        collections: List<PebbleCollection> = TWO,
    ): MomentDetail =
        UiFixtures.momentDetail(
            description = words,
            pebble = UiFixtures.momentPebble(collections = collections).copy(skin = skin),
        )

    @Composable
    private fun Page(seed: PathMoment? = null) {
        PebbleDetailContent(
            uiState = state,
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
            print = print,
            flightMomentId = seed?.id,
            seed = seed,
        )
    }

    private fun show(
        detail: MomentDetail,
        seed: PathMoment? = null,
    ) {
        state = PebbleDetailUiState.Content(detail)
        compose.setContent { PebblesTestHarness { PebblesTheme { Page(seed) } } }
    }

    private fun change(block: () -> Unit) =
        compose.runOnUiThread {
            block()
            Snapshot.sendApplyNotifications()
        }

    private val cells =
        hasAnyAncestor(hasTestTag(PEBBLE_BLOCK_TAG)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)

    private fun cellCount(): Int = compose.onAllNodes(cells).fetchSemanticsNodes().size

    private fun cardBottom(): Dp = compose.onNodeWithTag(PEBBLE_CARD_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot().bottom

    private fun blockTop(): Dp = compose.onNodeWithTag(PEBBLE_BLOCK_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot().top

    private fun topOf(matcher: SemanticsMatcher): Dp = compose.onAllNodes(matcher)[0].getUnclippedBoundsInRoot().top

    @Test
    fun `under the card - the words once, the collections, then the block`() {
        show(detail())

        assertOrder()
    }

    @Test
    fun `the classic card carries no words either`() {
        show(detail(skin = "classic"))

        compose.onAllNodesWithText(WORDS, useUnmergedTree = true).assertCountEquals(1)
        assertOrder()
    }

    private fun assertOrder() {
        // Once on the page: a drawn object may print them on itself, inside the card.
        compose.onAllNodes(hasText(WORDS) and !hasAnyAncestor(hasTestTag(PEBBLE_CARD_TAG)), useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithTag(PEBBLE_BLOCK_TAG).assertExists()
        assertEquals(5, cellCount())
        val words = topOf(hasText(WORDS) and !hasAnyAncestor(hasTestTag(PEBBLE_CARD_TAG)))
        val collections = topOf(hasContentDescription("Collections :", substring = true))
        assertTrue("the words are under the card", words > cardBottom())
        assertTrue("the collections are under the words", collections > words)
        assertTrue("the block is under the collections", blockTop() > collections)
        compose.onAllNodes(cells).fetchSemanticsNodes().forEach { cell ->
            assertTrue("a cell above the block's top", with(compose.density) { cell.positionInRoot.y.toDp() } >= blockTop())
        }
    }

    @Test
    fun `with no words and no collections the block is 20 dp under the card, at rest and as a print lands`() {
        val bare = detail(words = null, collections = emptyList())
        show(bare)
        val atRest = blockTop()
        assertEquals(20f, (atRest - cardBottom()).value, 0.5f)

        change {
            print = MarkPrintState(frozenAt = 0.9999f)
            state = PebbleDetailUiState.Content(bare, completing = true)
        }
        compose.waitForIdle()
        assertEquals("the block moves at the print's last frame", atRest.value, blockTop().value, 0.5f)

        change { print = MarkPrintState(frozenAt = 1f) }
        compose.waitForIdle()
        assertEquals(atRest.value, blockTop().value, 0.5f)
    }

    @Test
    fun `the seeded loading page draws the block and says nothing of it`() {
        val seed = UiFixtures.pathMoment()
        compose.setContent { PebblesTestHarness { PebblesTheme { Page(seed) } } }

        compose.onNodeWithTag(PEBBLE_BLOCK_TAG, useUnmergedTree = true).assertExists()
        assertEquals(0, cellCount())
        compose.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertCountEquals(1)
    }

    @Test
    fun `when the load lands the page grows over a quarter second`() {
        val (before, during, after) = growth()

        assertTrue("grown at once: $before $during $after", during > before && during < after)
    }

    @Test
    fun `under reduced motion the page grows at once`() {
        motion(0f)

        val (before, during, after) = growth()

        assertTrue(after > before)
        assertEquals(after.value, during.value, 0.5f)
    }

    /** The block's top on the seeded page, two frames after the load lands, and at rest. */
    private fun growth(): Triple<Dp, Dp, Dp> {
        val seed = UiFixtures.pathMoment()
        compose.setContent { PebblesTestHarness { PebblesTheme { Page(seed) } } }
        val before = blockTop()
        compose.mainClock.autoAdvance = false
        change { state = PebbleDetailUiState.Content(detail()) }
        repeat(8) { compose.mainClock.advanceTimeByFrame() }
        val during = blockTop()
        compose.mainClock.advanceTimeBy(1_000)
        return Triple(before, during, blockTop())
    }

    @Test
    fun `on a page that nothing flies into, the blocks are there on the first frame`() {
        compose.mainClock.autoAdvance = false
        show(detail(), seed = UiFixtures.pathMoment())

        assertEquals(5, cellCount())
    }

    @Test
    fun `under a flight the blocks come in as the object lands`() {
        val seed = UiFixtures.pathMoment()
        state = PebbleDetailUiState.Content(detail())
        compose.setContent { Flight(seed) }
        compose.mainClock.autoAdvance = false

        change { open = true }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag(PEBBLE_BLOCK_TAG, useUnmergedTree = true).assertExists()
        assertEquals("read while not yet seen", 0, cellCount())
        val row = hasText(WORDS) and !hasAnyAncestor(hasTestTag(PEBBLE_CARD_TAG))
        compose.onAllNodes(row).assertCountEquals(0)

        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(5, cellCount())
        compose.onAllNodes(row).assertCountEquals(1)
    }

    @Composable
    private fun Flight(seed: PathMoment) {
        PebblesTestHarness {
            PebblesTheme {
                SharedTransitionLayout {
                    AnimatedContent(
                        targetState = open,
                        transitionSpec = { fadeIn(tween(350)) togetherWith fadeOut(tween(200)) },
                        label = "flight",
                    ) { isOpen ->
                        CompositionLocalProvider(
                            LocalSharedTransitionScope provides this@SharedTransitionLayout,
                            LocalNavAnimatedContentScope provides this,
                        ) {
                            if (isOpen) Page(seed) else Box(Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val WORDS = "Le refrain, enfin."
        val TWO =
            listOf(
                PebbleCollection(id = "c1", name = "Concerts"),
                PebbleCollection(id = "c2", name = "Été"),
            )
    }
}
