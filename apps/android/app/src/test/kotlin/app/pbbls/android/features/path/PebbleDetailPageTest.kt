package app.pbbls.android.features.path

import android.app.Application
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.MomentDetail
import app.pbbls.android.core.model.MomentSharing
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PebbleCollection
import app.pbbls.android.core.model.VoiceNote
import app.pbbls.android.core.ui.LocalSharedTransitionScope
import app.pbbls.android.features.path.card.MarkPrintState
import app.pbbls.android.features.path.card.PEBBLE_CARD_TAG
import app.pbbls.android.features.path.card.block.PEBBLE_BLOCK_TAG
import app.pbbls.android.features.path.card.logic.CardHeaderDate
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
import java.time.ZoneId
import java.util.Locale

/**
 * The pebble's page under its object (iOS `HeldCardPageBlocks`): the words, the voice and the collections, then the
 * pebble block. On a page of its own they are there from the first frame; under a flight they come in as it lands.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK], qualifiers = "fr-rFR-w412dp-h2000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(InternalComposeTracingApi::class)
class PebbleDetailPageTest {
    @get:Rule
    val compose = createComposeRule()

    private var state by mutableStateOf<PebbleDetailUiState>(PebbleDetailUiState.Loading)
    private var print by mutableStateOf<MarkPrintState?>(null)
    private var open by mutableStateOf(false)
    private var seedless = false
    private var flightMs = 350

    private var taps = 0

    /** The back stack entry the page is held under: a new one is a fresh open, the same one a return. */
    private var entry by mutableStateOf("first")

    /** Every machine composed, by the recording it was composed with first. */
    private val machines = mutableListOf<String>()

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
            sharing = MomentSharing.ONLY_ME,
        )

    private lateinit var inputMode: InputModeManager

    @Composable
    private fun Page(seed: PathMoment? = null) {
        inputMode = LocalInputModeManager.current
        // The screen's part: a print not pinned for the test is played.
        LaunchedEffect(print) { print?.play(reduceMotion = false) }
        PebbleDetailContent(
            uiState = state,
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
            print = print,
            flightMomentId = seed?.id,
            seed = seed,
            voice = { note ->
                remember { machines.add(note.id) }
                Text("machine", Modifier.clickable { taps++ })
            },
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

    /** The pebble's box: under a print the bare page's empty one is there too, first. */
    private fun blockTop(): Dp =
        compose
            .onAllNodesWithTag(PEBBLE_BLOCK_TAG, useUnmergedTree = true)
            .onLast()
            .getUnclippedBoundsInRoot()
            .top

    private fun topOf(matcher: SemanticsMatcher): Dp = compose.onAllNodes(matcher)[0].getUnclippedBoundsInRoot().top

    @Test
    fun `under the card - the words once, the collections, then the block`() {
        show(detail())

        assertOrder()
    }

    @Test
    fun `the page reads in order, from the header to the block`() {
        val detail =
            detail().copy(voice = VoiceNote("voice-1", "user/voice-1.m4a", 42_000))
        show(detail)
        val date = CardHeaderDate.header(detail.happenedAt, ZoneId.systemDefault(), Locale.getDefault())

        val tops =
            listOf(
                hasText(date),
                hasTestTag(PEBBLE_CARD_TAG),
                hasText(WORDS) and !hasAnyAncestor(hasTestTag(PEBBLE_CARD_TAG)),
                sharing,
                hasText("machine"),
                hasContentDescription("Collections :", substring = true),
                hasTestTag(PEBBLE_BLOCK_TAG),
            ).map { topOf(it) }
        assertEquals(tops.sorted(), tops)
        assertEquals(tops.size, tops.toSet().size)
        assertEquals(5, cellCount())
    }

    @Test
    fun `the header holds the date, and the card has no dateline`() = headerHoldsTheDate("tag")

    @Test
    fun `nor has the classic card`() = headerHoldsTheDate("classic")

    private fun headerHoldsTheDate(skin: String) {
        val detail = detail(skin = skin)
        show(detail)
        val date = CardHeaderDate.header(detail.happenedAt, ZoneId.systemDefault(), Locale.getDefault())

        compose.onAllNodes(hasText(date), useUnmergedTree = true).assertCountEquals(1)
        // The leaf's dateline: the full date, then " · " and the time.
        compose.onAllNodes(hasText("octobre 2026 ·", substring = true), useUnmergedTree = true).assertCountEquals(0)
        compose
            .onAllNodes(hasContentDescription("octobre 2026 ·", substring = true), useUnmergedTree = true)
            .assertCountEquals(0)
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
    fun `with no words and no collections the rows are 20 dp under the card, and the block stays as a print lands`() {
        val bare = detail(words = null, collections = emptyList())
        show(bare)
        val atRest = blockTop()
        // The sharing row is the one row left.
        val row = compose.onNode(sharing).getUnclippedBoundsInRoot()
        assertEquals(20f, (row.top - cardBottom()).value, 0.5f)
        assertEquals(20f, (atRest - row.bottom).value, 0.5f)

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

    @Test
    fun `while the blocks are unseen a touch does nothing`() {
        state = PebbleDetailUiState.Content(detail().copy(voice = VoiceNote("voice-1", "user/voice-1.m4a", 42_000)))
        compose.setContent { Flight(UiFixtures.pathMoment()) }
        change { open = true }
        compose.waitForIdle()
        val key =
            compose
                .onNodeWithText("machine")
                .fetchSemanticsNode()
                .boundsInRoot.center
        change { open = false }
        compose.waitForIdle()
        change { entry = "second" }

        compose.mainClock.autoAdvance = false
        change { open = true }
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().performTouchInput { click(key) }
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(0, taps)

        // And the same touch reaches the machine once the blocks are there.
        compose.onRoot().performTouchInput { click(key) }
        compose.mainClock.advanceTimeBy(100)
        assertEquals(1, taps)
    }

    @Test
    fun `the page at rest offers no turn and names no other face`() {
        show(detail())

        listOf("Retourner", "Ton galet").forEach { word ->
            compose.onAllNodesWithText(word, substring = true, ignoreCase = true, useUnmergedTree = true).assertCountEquals(0)
            compose
                .onAllNodes(hasContentDescription(word, substring = true, ignoreCase = true), useUnmergedTree = true)
                .assertCountEquals(0)
        }
    }

    @Test
    fun `a horizontal swipe on a drawn object turns nothing`() = swipeTurnsNothing("tag")

    @Test
    fun `a horizontal swipe on the classic card turns nothing`() = swipeTurnsNothing("classic")

    private fun swipeTurnsNothing(skin: String) {
        show(detail(skin = skin))
        compose.waitForIdle()
        val heading = isHeading() and hasContentDescription("Morning walk", substring = true)
        val node = if (skin == "classic") hasTestTag(PEBBLE_CARD_TAG) else heading
        val before = compose.onNode(node).getUnclippedBoundsInRoot()
        val block = blockTop()
        val cells = cellCount()
        val said = headings()

        compose.onNode(node).performTouchInput {
            swipe(Offset(width * 0.9f, center.y), Offset(width * 0.1f, center.y), durationMillis = 600)
        }
        compose.waitForIdle()

        assertEquals(before, compose.onNode(node).getUnclippedBoundsInRoot())
        assertEquals(block, blockTop())
        assertEquals(cells, cellCount())
        assertEquals(said, headings())
    }

    /** What the page's headings say: another face would say something else. */
    private fun headings(): List<String> =
        compose.onAllNodes(isHeading()).fetchSemanticsNodes().map { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription).toString() +
                node.config.getOrNull(SemanticsProperties.Text).toString()
        }

    private val sharing get() = hasContentDescription("Qui peut le voir :", substring = true)

    /** The card is as tall as what it shows, so a seeded one is already the loaded one: collections and domains are the page's. */
    @Test
    fun `the classic card keeps its height as the load lands`() {
        val seed = UiFixtures.pathMoment(pebble = UiFixtures.pathPebble().copy(skin = "classic"))
        compose.setContent { PebblesTestHarness { PebblesTheme { Page(seed) } } }
        compose.waitForIdle()
        val seeded = cardBottom()

        change { state = PebbleDetailUiState.Content(detail(skin = "classic")) }
        compose.waitForIdle()

        assertEquals(seeded.value, cardBottom().value, 0.5f)
    }

    /** A pebble with no voice has nothing else to stop on inside the page: the block's stone is how a keyboard reads it. */
    @Test
    @Config(qualifiers = "fr-rFR-w390dp-h700dp-xhdpi")
    fun `Tab enters the page and brings the block into view`() {
        show(detail())
        useKeys()
        val screen = compose.onRoot().getUnclippedBoundsInRoot().bottom
        assertTrue("the block starts under the screen", blockTop() > screen)

        tabIntoTheBlock()

        val stone = compose.onNode(focusedInBlock)
        stone.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        assertTrue("the focused cell is in view", stone.getUnclippedBoundsInRoot().bottom <= screen)
        // One stop per cell, as before.
        assertEquals(5, cellCount())
    }

    @Test
    @Config(qualifiers = "fr-rFR-w390dp-h700dp-xhdpi")
    fun `the focused stone is outlined, and only while it is focused`() {
        show(detail())
        useKeys()
        tabIntoTheBlock()
        val id = compose.onNode(focusedInBlock).fetchSemanticsNode().id
        val stone = compose.onNode(SemanticsMatcher("the stone's cell") { it.id == id })

        // Just outside the cell's left side, where the outline runs: read where the cell stands, as the page may scroll.
        fun ring(): List<Color> {
            val bounds = stone.fetchSemanticsNode().boundsInRoot
            val map = compose.onRoot().captureToImage().toPixelMap()
            val reach = with(compose.density) { 6.dp.toPx() }
            return ((bounds.left - reach).toInt() until bounds.left.toInt()).map { x -> map[x, bounds.center.y.toInt()] }
        }

        val focused = ring()
        compose.onRoot().performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }
        compose.waitForIdle()
        compose.onNode(focusedInBlock).assertDoesNotExist()

        assertTrue("no focus look: $focused", focused != ring())
    }

    private val focusedInBlock get() = isFocused() and hasAnyAncestor(hasTestTag(PEBBLE_BLOCK_TAG))

    private fun useKeys() {
        compose.runOnIdle { inputMode.requestInputMode(InputMode.Keyboard) }
        compose.waitForIdle()
    }

    private fun tabIntoTheBlock() {
        repeat(6) {
            if (compose.onAllNodes(focusedInBlock).fetchSemanticsNodes().isNotEmpty()) return
            compose.onRoot().performKeyInput { pressKey(Key.Tab) }
            compose.waitForIdle()
        }
        compose.onNode(focusedInBlock).assertExists()
    }

    /** A bare row in the Path, a pebble in the load: no rows stood under the seed, so no growth is left attached to them. */
    @Test
    fun `a bare seed that loads as a pebble ends the growth too`() {
        val seed = UiFixtures.pathMoment(pebble = null)
        compose.setContent { PebblesTestHarness { PebblesTheme { Page(seed) } } }
        change { state = PebbleDetailUiState.Content(detail()) }
        compose.waitForIdle()

        compose.mainClock.autoAdvance = false
        assertMovesAtOnce()
    }

    @Test
    fun `under reduced motion a flight hides nothing`() {
        motion(0f)

        assertThereAtOnce()
    }

    @Test
    fun `an open with no seed hides nothing`() {
        seedless = true

        assertThereAtOnce()
    }

    private fun assertThereAtOnce() {
        state = PebbleDetailUiState.Content(detail())
        compose.setContent { Flight(UiFixtures.pathMoment().takeUnless { seedless }) }
        compose.mainClock.autoAdvance = false

        change { open = true }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }

        assertEquals(5, cellCount())
    }

    @Test
    fun `a page come back to has its blocks on the first frame`() {
        state = PebbleDetailUiState.Content(detail())
        compose.setContent { Flight(UiFixtures.pathMoment()) }
        change { open = true }
        compose.waitForIdle()
        change { open = false }
        compose.waitForIdle()

        compose.mainClock.autoAdvance = false
        change { open = true }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }

        assertEquals(5, cellCount())
    }

    @Test
    fun `the blocks fade in, part way there before they are whole`() {
        // A short flight, so only the blocks' own fade is left to see.
        flightMs = 50
        state = PebbleDetailUiState.Content(detail())
        compose.setContent { Flight(UiFixtures.pathMoment()) }
        compose.mainClock.autoAdvance = false
        change { open = true }

        compose.mainClock.advanceTimeBy(150)
        val block = compose.onNodeWithTag(PEBBLE_BLOCK_TAG, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val unseen = pixels(block)
        compose.mainClock.advanceTimeBy(130)
        val between = pixels(block)
        compose.mainClock.advanceTimeBy(1_000)
        val whole = pixels(block)

        assertTrue("nothing fades", between != whole)
        assertTrue("nothing shows yet", between != unseen)
    }

    private fun pixels(area: Rect): List<Color> {
        val map = compose.onRoot().captureToImage().toPixelMap()
        return (area.left.toInt() until area.right.toInt() step 8).flatMap { x ->
            (area.top.toInt() until minOf(area.bottom.toInt(), map.height) step 8).map { y -> map[x, y] }
        }
    }

    @Test
    fun `after the load an edit moves the block at once`() {
        growth()

        assertMovesAtOnce()
    }

    @Test
    fun `a load that leaves the rows as they were ends the growth too`() {
        val seed = UiFixtures.pathMoment()
        compose.setContent { PebblesTestHarness { PebblesTheme { Page(seed) } } }
        change { state = PebbleDetailUiState.Content(detail(words = null, collections = emptyList())) }
        compose.waitForIdle()

        compose.mainClock.autoAdvance = false
        assertMovesAtOnce()
    }

    private fun assertMovesAtOnce() {
        val before = blockTop()
        change { state = PebbleDetailUiState.Content(detail(words = List(12) { WORDS }.joinToString(" "))) }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        val soon = blockTop()
        compose.mainClock.advanceTimeBy(1_000)

        assertTrue("the edit moved nothing", soon != before)
        assertEquals(blockTop().value, soon.value, 0.5f)
    }

    @Test
    fun `a note arriving keeps the voice's machine, and a new recording gets its own`() {
        val heard = detail(words = null).copy(voice = VoiceNote("v1", "u/v1.m4a", 1_000))
        show(heard)
        compose.waitForIdle()

        change { state = PebbleDetailUiState.Content(heard.copy(description = WORDS)) }
        compose.waitForIdle()
        assertEquals(listOf("v1"), machines)

        change { state = PebbleDetailUiState.Content(heard.copy(voice = VoiceNote("v2", "u/v2.m4a", 1_000))) }
        compose.waitForIdle()
        assertEquals(listOf("v1", "v2"), machines)
    }

    @Test
    fun `a print does not recompose a classic card each frame`() {
        val classic = detail(skin = "classic")
        show(classic)
        compose.mainClock.autoAdvance = false
        val running = MarkPrintState()
        change {
            print = running
            state = PebbleDetailUiState.Content(classic, completing = true)
        }
        // Into the mark's landing (0.3 to 0.8 of the print), where a marked object is redrawn each frame.
        compose.mainClock.advanceTimeBy(500)
        val composed = mutableListOf<String>()
        Composer.setTracer(
            object : CompositionTracer {
                override fun traceEventStart(
                    key: Int,
                    dirty1: Int,
                    dirty2: Int,
                    info: String,
                ) {
                    composed += info
                }

                override fun traceEventEnd() = Unit

                override fun isTraceInProgress(): Boolean = true
            },
        )
        try {
            // The print's progress is all that changes between these frames.
            val from = running.progress
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            assertTrue("the print is not running", running.progress > from && !running.done)
        } finally {
            Composer.setTracer(null)
        }

        assertEquals(emptyList<String>(), composed.filter { ".PebbleCard (" in it })
    }

    @Composable
    private fun Flight(seed: PathMoment?) {
        PebblesTestHarness {
            PebblesTheme {
                val entries = rememberSaveableStateHolder()
                SharedTransitionLayout {
                    AnimatedContent(
                        targetState = open,
                        transitionSpec = { fadeIn(tween(flightMs)) togetherWith fadeOut(tween(flightMs)) },
                        label = "flight",
                    ) { isOpen ->
                        CompositionLocalProvider(
                            LocalSharedTransitionScope provides this@SharedTransitionLayout,
                            LocalNavAnimatedContentScope provides this,
                        ) {
                            // Held as Nav3 holds an entry, so the page can be come back to.
                            if (isOpen) entries.SaveableStateProvider(entry) { Page(seed) } else Box(Modifier.fillMaxSize())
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
