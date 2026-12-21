package app.pbbls.android.features.path.spine

import android.app.Application
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.R
import app.pbbls.android.SpineFixtureWeek
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.data.PathLayout
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.CardFace
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.WeekRollEntry
import app.pbbls.android.features.path.spine.logic.OpenLayout
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.OffsetDateTime

private const val PAGE_DP = 393f
private const val SUNDAY_NAME = "Grandma’s call went quiet"
private const val FLAG_MARCH = "Flag march with Nadia"
private const val SETTLE_TIMEOUT_MS = 5_000L

/**
 * The open Path as the week draws it (iOS `SpineOpenFeedReferences`, `SpineObjectRow`, `DayLine`): no rail, every object
 * centred in the page, one heading per day with its long date and *still* as its state, the mouth from the margin, a
 * contents press that scrolls and nudges and never opens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w393dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OpenSpineWeekTest {
    @get:Rule
    val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val opened = mutableListOf<Pair<String?, CardFace>>()
    private var layout by mutableStateOf(PathLayout.OPEN)
    private lateinit var listState: LazyListState

    private fun show(
        entry: WeekRollEntry = SpineFixtureWeek.entry,
        today: java.time.LocalDate = SpineFixtureWeek.today,
        direction: LayoutDirection = LayoutDirection.Ltr,
    ) {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                PebblesTheme {
                    Surface(color = PebblesTheme.spine.colors.ground) {
                        Box(Modifier.size(PAGE_DP.dp, 800.dp)) {
                            listState = rememberLazyListState()
                            SpineWeek(
                                hapticsOn = { true },
                                entry = entry,
                                today = today,
                                soulsById = SpineFixtureWeek.soulsById,
                                paletteFor = SpineFixtureWeek.palettes,
                                aspect = null,
                                onOpen = { moment, face -> opened += moment.name to face },
                                onRequestDelete = {},
                                wrap = SpineFixtureWeek.wrap(live = false),
                                lookups = SpineFixtureWeek.lookups,
                                nextWeek = WeekNeighbour(SpineFixtureWeek.nextNumber) {},
                                onCreatePebble = {},
                                listState = listState,
                                zone = SpineFixtureWeek.zone,
                                ratioOverride = SpineFixtureWeek.ratios::get,
                                layout = layout,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun scrollTo(matcher: SemanticsMatcher) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
    }

    private val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    private fun slotOf(name: String): SemanticsMatcher =
        hasContentDescription(name, substring = true) and hasClickAction() and hasAnyAncestor(hasTestTag(JourneyTags.PATH_PEBBLE_ROW))

    @Test
    fun `the open week has no rail`() {
        show()
        compose.onNodeWithTag(JourneyTags.PATH_WEEK_LIST).assertExists()
        scrollTo(slotOf(FLAG_MARCH))
        compose.onNode(slotOf(FLAG_MARCH)).assertExists()
        // The rail's stone is the rail's alone: its hit box is a child of every row, and the open row has none.
        compose.onAllNodes(hasTestTag(JourneyTags.PATH_PEBBLE_STONE)).assertCountEquals(0)
    }

    @Test
    fun `the rail keeps its stones`() {
        layout = PathLayout.RAIL
        show()
        scrollTo(slotOf(FLAG_MARCH))
        assertTrue(compose.onAllNodes(hasTestTag(JourneyTags.PATH_PEBBLE_STONE)).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun `each day line is a heading with its long date`() {
        show()
        // A day with moments is a heading and carries no state.
        compose
            .onNode(hasContentDescription("Monday, October 5"))
            .assert(isHeading)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        // The fixture's Friday is still: its state, and no written word.
        scrollTo(hasContentDescription("Friday, October 9"))
        compose
            .onNode(hasContentDescription("Friday, October 9"))
            .assert(isHeading)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "still"))
        compose.onAllNodesWithText("still", ignoreCase = true).assertCountEquals(0)
    }

    @Test
    fun `objects are centred`() {
        show()
        scrollTo(slotOf(FLAG_MARCH))
        val bounds = compose.onNode(slotOf(FLAG_MARCH)).getUnclippedBoundsInRoot()
        val width = bounds.width.value
        assertTrue("an object is narrower than the page ($width)", width < PAGE_DP - 2 * OpenLayout.MARGIN + 0.5f)
        assertEquals(OpenLayout.objectX(PAGE_DP, width), bounds.left.value, 0.5f)
    }

    @Test
    fun `a tap on a slot opens its recto with the moment, which is what the Path seeds the page from`() {
        show()
        scrollTo(slotOf(FLAG_MARCH))
        compose.onNode(slotOf(FLAG_MARCH)).performClick()
        compose.waitForIdle()
        assertEquals(listOf<Pair<String?, CardFace>>(FLAG_MARCH to CardFace.RECTO), opened)
    }

    @Test
    fun `a contents press scrolls and nudges, never opens`() {
        show()
        context.contentResolver.let { Settings.Global.putFloat(it, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }
        val tile = context.getString(R.string.path_wrap_tile_contents) + ":"
        compose.onNode(hasContentDescription(tile, substring = true) and hasClickAction()).performClick()
        compose.waitForIdle()
        // The Sunday moment is below the viewport: only the sheet's row names it.
        compose.onNode(hasContentDescription(SUNDAY_NAME, substring = true) and hasClickAction()).performClick()
        compose.mainClock.advanceTimeBy(3_000)
        settle()
        val row = compose.onNode(slotOf(SUNDAY_NAME))
        row.assertIsDisplayed()
        // Scrolled to the middle of the viewport, as far as the week's end allows.
        val bounds = row.getUnclippedBoundsInRoot()
        val centre = (bounds.top.value + bounds.bottom.value) / 2
        assertTrue("the row is nearer the middle than the top ($centre)", centre > 200f)
        assertTrue("nothing opened: $opened", opened.isEmpty())
    }

    @Test
    fun `the open week follows RTL`() {
        // A stored classic with no photo is the text line: it leads at the margin, which is the right one in RTL.
        val moments: List<PathMoment> =
            listOf(entryMoment("entry-1", "Rent is due", "2026-10-05T09:00:00+02:00"))
        show(entry = WeekRollEntry(SpineFixtureWeek.weekStart, moments), direction = LayoutDirection.Rtl)
        val slot = compose.onNode(slotOf("Rent is due")).getUnclippedBoundsInRoot()
        assertEquals(PAGE_DP - OpenLayout.MARGIN, slot.right.value, 0.5f)
        // The name starts at the right margin, not the left one.
        val name = compose.onNode(hasText("Rent is due"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(PAGE_DP - OpenLayout.MARGIN, name.right.value, 0.5f)
    }

    @Test
    fun `an entry leads at the margin in LTR`() {
        val moments = listOf(entryMoment("entry-1", "Rent is due", "2026-10-05T09:00:00+02:00"))
        show(entry = WeekRollEntry(SpineFixtureWeek.weekStart, moments))
        val name = compose.onNode(hasText("Rent is due"), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(OpenLayout.MARGIN, name.left.value, 0.5f)
    }

    @Test
    fun `the mouth leads at the margin, with no line`() {
        // A later today: the week is over, so its mouth says it ends here.
        show(today = SpineFixtureWeek.today.plusWeeks(2))
        scrollTo(hasText("begins", substring = true))
        val text = compose.onNode(hasText("begins", substring = true)).getUnclippedBoundsInRoot()
        assertEquals(OpenLayout.MARGIN, text.left.value, 0.5f)
    }

    @Test
    fun `the mouth follows RTL from the right margin`() {
        show(today = SpineFixtureWeek.today.plusWeeks(2), direction = LayoutDirection.Rtl)
        scrollTo(hasText("begins", substring = true))
        val text = compose.onNode(hasText("begins", substring = true)).getUnclippedBoundsInRoot()
        assertEquals(PAGE_DP - OpenLayout.MARGIN, text.right.value, 0.5f)
    }

    @Test
    fun `a switch of layout draws the other at once and goes back to the top of the same week`() {
        show()
        scrollTo(slotOf(SUNDAY_NAME))
        assertNotEquals(0, listState.firstVisibleItemIndex)
        layout = PathLayout.RAIL
        compose.waitForIdle()
        assertEquals(0, listState.firstVisibleItemIndex)
        assertEquals(0, listState.firstVisibleItemScrollOffset)
        // The rail's stones are there: the Path did change, with no restart.
        compose.onNodeWithTag(JourneyTags.PATH_WEEK_LIST).assertExists()
        scrollTo(slotOf(FLAG_MARCH))
        assertTrue(compose.onAllNodes(hasTestTag(JourneyTags.PATH_PEBBLE_STONE)).fetchSemanticsNodes().isNotEmpty())
    }

    // ---- the row's nudge ----------------------------------------------------------------------------------

    private val pressRequests = StonePressRequests()
    private val rowOpened = mutableListOf<String>()

    private fun showRow(moment: PathMoment = UiFixtures.pathMoment(id = "nudge-1", name = "Coffee")) {
        compose.setContent {
            PebblesTheme {
                Surface(color = PebblesTheme.spine.colors.ground) {
                    Box(Modifier.size(PAGE_DP.dp, 600.dp)) {
                        SpineObjectRow(
                            moment = moment,
                            lastOfDay = true,
                            lastDay = true,
                            palette = null,
                            soulsById = emptyMap(),
                            personsOrder = emptyList(),
                            aspect = null,
                            width = PAGE_DP.dp,
                            zone = SpineFixtureWeek.zone,
                            pressRequests = pressRequests,
                            hapticsOn = { false },
                            onOpen = { rowOpened += it.id },
                            onRequestDelete = {},
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `a press request is claimed by its row, nudges the object, and opens nothing`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        showRow()
        val row = compose.onNodeWithTag(JourneyTags.PATH_PEBBLE_ROW)
        val rest = settledCapture(row)
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { pressRequests.request("nudge-1") }
        settle()
        compose.mainClock.advanceTimeBy(16)
        assertNull("the row claimed the request", pressRequests.pending)
        // The dip is at its low 156 ms in (0.3 of 520), when the object is a little smaller.
        compose.mainClock.advanceTimeBy(160)
        val dipped = row.captureToImage()
        assertTrue("the object shrank under the nudge", changedPixels(rest, dipped) >= 20)
        compose.mainClock.advanceTimeBy(700)
        assertEquals("the object is back at rest", 0, changedPixels(rest, row.captureToImage()))
        assertTrue(rowOpened.isEmpty())
    }

    @Test
    fun `a request for another moment is left alone, and reduced motion claims it without a nudge`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        showRow()
        val row = compose.onNodeWithTag(JourneyTags.PATH_PEBBLE_ROW)
        val rest = settledCapture(row)
        compose.runOnIdle { pressRequests.request("someone-else") }
        settle()
        compose.waitForIdle()
        assertEquals("someone-else", pressRequests.pending?.momentId)
        compose.runOnIdle { pressRequests.request("nudge-1") }
        settle()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(16)
        assertNull(pressRequests.pending)
        compose.mainClock.advanceTimeBy(160)
        assertEquals("no nudge under reduced motion", 0, changedPixels(rest, row.captureToImage()))
        assertFalse(rowOpened.isNotEmpty())
    }

    // ---- helpers ------------------------------------------------------------------------------------------

    private fun entryMoment(
        id: String,
        name: String,
        at: String,
    ): PathMoment {
        val base = UiFixtures.pathMoment(id = id, name = name, happenedAt = OffsetDateTime.parse(at))
        return base.copy(pebble = base.pebble?.copy(skin = "classic"))
    }

    private fun settle() {
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** The node once it stops changing: grain tiles are made off the main thread. */
    private fun settledCapture(node: SemanticsNodeInteraction): ImageBitmap {
        val deadline = System.currentTimeMillis() + SETTLE_TIMEOUT_MS
        settle()
        var last = node.captureToImage()
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(50)
            settle()
            val next = node.captureToImage()
            if (changedPixels(last, next) == 0) return next
            last = next
        }
        throw AssertionError("the object kept changing for $SETTLE_TIMEOUT_MS ms")
    }

    private fun changedPixels(
        a: ImageBitmap,
        b: ImageBitmap,
    ): Int {
        assertEquals(a.width, b.width)
        assertEquals(a.height, b.height)
        val pa = a.toPixelMap()
        val pb = b.toPixelMap()
        var changed = 0
        for (y in 0 until a.height) for (x in 0 until a.width) if (pa[x, y] != pb[x, y]) changed++
        return changed
    }
}
