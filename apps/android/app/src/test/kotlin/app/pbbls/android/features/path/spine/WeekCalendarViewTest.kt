package app.pbbls.android.features.path.spine

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.SpineFixtureWeek
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.data.PathLayout
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.WeekRollEntry
import app.pbbls.android.features.path.spine.logic.SpineWeekBuilder
import app.pbbls.android.features.path.spine.logic.WeekCalendar
import app.pbbls.android.features.path.spine.logic.WeekCalendarCell
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.UiFixtures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

private const val PAGE_DP = 393f
private const val PX_PER_DP = 2f // xhdpi
private const val BAND_A11Y = "The week's days"
private const val CELL_HINT = "go to this day"

/**
 * The week calendar on the open Path (iOS `WeekCalendarView`, #1796 D5–D10): seven cells under the week's line, each a
 * button to its day unless the day is future; a tap scrolls the day's line to the top of the list and moves focus to it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w393dp-h800dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WeekCalendarViewTest {
    @get:Rule
    val compose = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var listState: LazyListState
    private lateinit var hostScope: CoroutineScope
    private lateinit var focusManager: FocusManager

    @Before
    fun animationsOn() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    // ---- the open week, as the Path draws it --------------------------------------------------------------

    private fun showWeek(
        entry: WeekRollEntry = SpineFixtureWeek.entry,
        today: LocalDate = SpineFixtureWeek.today,
        layout: PathLayout = PathLayout.OPEN,
        fontScale: (() -> Float)? = null,
        direction: LayoutDirection = LayoutDirection.Ltr,
        hostHeightDp: Float = 800f,
        withTiles: Boolean = true,
        paletteFor: (PathMoment) -> EmotionPalette? = SpineFixtureWeek.palettes,
        entryNow: () -> WeekRollEntry = { entry },
        settledNow: () -> (() -> Boolean) = { { true } },
    ) {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(base.density, fontScale?.invoke() ?: base.fontScale),
                LocalLayoutDirection provides direction,
            ) {
                PebblesTheme {
                    Surface(color = PebblesTheme.spine.colors.ground) {
                        Box(Modifier.size(PAGE_DP.dp, hostHeightDp.dp)) {
                            listState = rememberLazyListState()
                            hostScope = rememberCoroutineScope()
                            focusManager = LocalFocusManager.current
                            SpineWeek(
                                hapticsOn = { true },
                                entry = entryNow(),
                                settled = settledNow(),
                                today = today,
                                soulsById = SpineFixtureWeek.soulsById,
                                paletteFor = paletteFor,
                                aspect = null,
                                onOpen = { _, _ -> },
                                onRequestDelete = {},
                                wrap = if (withTiles) SpineFixtureWeek.wrap(live = false) else null,
                                lookups = SpineFixtureWeek.lookups,
                                nextWeek = null,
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

    private val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    private fun band() = compose.onNode(hasContentDescription(BAND_A11Y))

    private fun cell(index: Int) = band().onChildren()[index]

    private fun heading(longDate: String) = compose.onNode(hasContentDescription(longDate) and isHeading)

    private fun listTop() =
        compose
            .onNodeWithTag(JourneyTags.PATH_WEEK_LIST)
            .getUnclippedBoundsInRoot()
            .top.value

    private fun fixtureWeekUpTo(day: LocalDate): WeekRollEntry =
        WeekRollEntry(
            SpineFixtureWeek.weekStart,
            SpineFixtureWeek.entry.moments.filter {
                !it.happenedAt
                    .atZoneSameInstant(SpineFixtureWeek.zone)
                    .toLocalDate()
                    .isAfter(day)
            },
        )

    @Test
    fun `seven cells, the band named, each past day a button that says where it goes`() {
        showWeek()
        band().assertExists()
        band().onChildren().assertCountEquals(7)
        val config = cell(3).fetchSemanticsNode().config
        assertEquals(Role.Button, config.getOrNull(SemanticsProperties.Role))
        assertEquals(CELL_HINT, config[SemanticsActions.OnClick].label)
        // ICU's English data orders the day first: "8 Thursday" (iOS: "Thursday 8").
        assertTrue(config[SemanticsProperties.ContentDescription].single().startsWith("8 Thursday, "))
    }

    @Test
    fun `a day's words name its pebbles and its top emotion`() {
        showWeek()
        val words = cell(0).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        assertTrue("the day, its pebbles, then its emotion: $words", Regex("^5 Monday, \\w+ pebbles?, [a-zé]+$").matches(words))
    }

    @Test
    fun `an empty week has no calendar`() {
        showWeek(entry = WeekRollEntry(SpineFixtureWeek.weekStart, emptyList()), today = SpineFixtureWeek.today)
        band().assertDoesNotExist()
    }

    @Test
    fun `the rail has no calendar`() {
        showWeek(layout = PathLayout.RAIL)
        band().assertDoesNotExist()
    }

    // ---- Review Focus 5: tapping a day -------------------------------------------------------------------

    @Test
    fun `a tap scrolls the day's line to the top and focuses it`() {
        showWeek()
        assertEquals(0, listState.firstVisibleItemIndex)
        cell(3).performClick()
        compose.waitForIdle()
        heading("Thursday, October 8").assertIsFocused()
        assertEquals(listTop(), heading("Thursday, October 8").getUnclippedBoundsInRoot().top.value, 1f)
    }

    @Test
    fun `the week's first day lands its label at the top like the others, not the feed's 12 dp lower`() {
        showWeek()
        cell(0).performClick()
        compose.waitForIdle()
        heading("Monday, October 5").assertIsFocused()
        assertEquals(listTop(), heading("Monday, October 5").getUnclippedBoundsInRoot().top.value, 1f)
    }

    @Test
    fun `a day tapped after another keeps landing at the top`() {
        showWeek()
        cell(3).performClick()
        compose.waitForIdle()
        // The calendar scrolled away with the list: bring it back, and go to the first day.
        compose.onNodeWithTag(JourneyTags.PATH_WEEK_LIST).performScrollToIndex(0)
        compose.waitForIdle()
        cell(0).performClick()
        compose.waitForIdle()
        heading("Monday, October 5").assertIsFocused()
        assertEquals(listTop(), heading("Monday, October 5").getUnclippedBoundsInRoot().top.value, 1f)
    }

    /** A tap that costs the clock nothing: `performClick` advances time itself, which would carry the scroll under way off. */
    private fun SemanticsNodeInteraction.tap() = performSemanticsAction(SemanticsActions.OnClick) { it() }

    @Test
    fun `under reduced motion a tap jumps to the day, there in one frame`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        showWeek()
        compose.mainClock.autoAdvance = false
        cell(5).tap()
        compose.mainClock.advanceTimeByFrame()
        assertEquals(listTop(), heading("Saturday, October 10").getUnclippedBoundsInRoot().top.value, 1f)
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        heading("Saturday, October 10").assertIsFocused()
    }

    @Test
    fun `a second tap during the scroll wins, for the scroll and for the focus`() {
        showWeek()
        compose.mainClock.autoAdvance = false
        cell(5).tap()
        // The scroll to Saturday is under way (a few frames in), the band not yet gone.
        compose.mainClock.advanceTimeBy(24)
        assertNotEquals("the first scroll has started", 0, listState.firstVisibleItemIndex + listState.firstVisibleItemScrollOffset)
        cell(1).tap()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        heading("Tuesday, October 6").assertIsFocused()
        assertEquals(listTop(), heading("Tuesday, October 6").getUnclippedBoundsInRoot().top.value, 1f)
        heading("Saturday, October 10").assertDoesNotExist()
    }

    @Test
    fun `a tap after the first scroll has settled takes the focus before the first line ever has it`() {
        // A short week on a page nearly as tall as it: the scroll stops at the list's end, so the band stays on screen.
        showWeek(entry = WeekRollEntry(SpineFixtureWeek.weekStart, (0..2).map(::entryOn)), withTiles = false)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        cell(5).tap()
        var frames = 0
        var moved = false
        while (frames++ < 200) {
            compose.mainClock.advanceTimeByFrame()
            if (listState.isScrollInProgress) {
                moved = true
            } else if (moved) {
                break
            }
        }
        assertTrue("the first scroll settled", moved && !listState.isScrollInProgress)
        assertTrue("its focus has not landed yet", !focused("Saturday, October 10"))
        cell(1).tap()
        repeat(100) {
            compose.mainClock.advanceTimeByFrame()
            assertTrue("the first line took the focus", !focused("Saturday, October 10"))
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        heading("Tuesday, October 6").assertIsFocused()
    }

    private fun focused(longDate: String): Boolean =
        compose
            .onAllNodes(hasContentDescription(longDate) and isHeading)
            .fetchSemanticsNodes()
            .any { it.config.getOrNull(SemanticsProperties.Focused) == true }

    // ---- the keyboard's path ----------------------------------------------------------------------------

    private fun focusedHeadings(): Int =
        compose
            .onAllNodes(isHeading and SemanticsMatcher.expectValue(SemanticsProperties.Focused, true))
            .fetchSemanticsNodes()
            .size

    private fun move(direction: FocusDirection) {
        compose.runOnIdle { focusManager.moveFocus(direction) }
        compose.waitForIdle()
    }

    @Test
    fun `no day line is a stop for the keyboard`() {
        showWeek()
        repeat(40) {
            move(FocusDirection.Next)
            assertEquals("a day line took the focus at step $it", 0, focusedHeadings())
        }
    }

    @Test
    fun `a line a tap focused is no stop once the keyboard has left it`() {
        showWeek()
        cell(3).performClick()
        compose.waitForIdle()
        heading("Thursday, October 8").assertIsFocused()
        move(FocusDirection.Next)
        assertEquals("the keyboard moved on", 0, focusedHeadings())
        repeat(5) {
            move(FocusDirection.Previous)
            assertEquals("back onto a day line at step $it", 0, focusedHeadings())
        }
    }

    @Test
    fun `a future day is not a button`() {
        // Today is the week's Tuesday: Wednesday to Sunday are future, and the week draws only its first two days.
        val tuesday = LocalDate.of(2026, 10, 6)
        showWeek(entry = fixtureWeekUpTo(tuesday), today = tuesday)
        val future = cell(5)
        assertNull(future.fetchSemanticsNode().config.getOrNull(SemanticsActions.OnClick))
        assertTrue(
            future
                .fetchSemanticsNode()
                .config[SemanticsProperties.ContentDescription]
                .single()
                .startsWith("10 Saturday"),
        )
        val before = listState.firstVisibleItemIndex
        future.performTouchInput { click(center) }
        compose.waitForIdle()
        assertEquals(before, listState.firstVisibleItemIndex)
        assertEquals(0, listState.firstVisibleItemScrollOffset)
        // A day it does draw still goes.
        assertTrue(cell(1).fetchSemanticsNode().config.contains(SemanticsActions.OnClick))
    }

    // ---- the focus, while the week changes ----------------------------------------------------------------

    @Test
    fun `a focused day line keeps the focus when the week's rows change`() {
        var entry by mutableStateOf(WeekRollEntry(SpineFixtureWeek.weekStart, (0..3).map(::entryOn)))
        showWeek(withTiles = false, entryNow = { entry })
        cell(3).performClick()
        compose.waitForIdle()
        heading("Thursday, October 8").assertIsFocused()
        // A moment elsewhere in the week goes: the rows are rebuilt around the same Thursday line.
        entry = WeekRollEntry(SpineFixtureWeek.weekStart, (1..3).map(::entryOn))
        compose.waitForIdle()
        heading("Thursday, October 8").assertIsFocused()
    }

    @Test
    fun `the settled asked as the scroll ends is the newest one, not the one at the tap`() {
        var oldAsked = 0
        var newAsked = 0
        var settled by mutableStateOf<() -> Boolean>({
            oldAsked++
            true
        })
        showWeek(settledNow = { settled })
        compose.mainClock.autoAdvance = false
        cell(3).tap()
        compose.mainClock.advanceTimeByFrame()
        assertEquals("the focus is not due yet", 0, oldAsked)
        // As when the strip gains an earlier page during the scroll: the host hands over a new question.
        settled = {
            newAsked++
            false
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertEquals("the question of the tap was asked", 0, oldAsked)
        assertEquals(1, newAsked)
        assertTrue("the line took the focus", !focused("Thursday, October 8"))
    }

    // ---- the reading day, in the draw -------------------------------------------------------------------

    /** A stored `classic` with no photo: the Path's text line, a short row, so a few days fit under the reading line. */
    private fun entryOn(day: Int): PathMoment {
        val at = OffsetDateTime.parse("2026-10-${(5 + day).toString().padStart(2, '0')}T09:00:00+02:00")
        val base = UiFixtures.pathMoment(id = "entry-$day", name = "Entry $day", happenedAt = at)
        return base.copy(pebble = base.pebble?.copy(skin = "classic"))
    }

    @Test
    fun `scrolling the week past three days recomposes no on-screen row`() {
        val calls = mutableMapOf<String, Int>()
        showWeek(
            entry = WeekRollEntry(SpineFixtureWeek.weekStart, (0..5).map(::entryOn)),
            withTiles = false,
            paletteFor = {
                calls.merge(it.id, 1, Int::plus)
                SpineFixtureWeek.palettes(it)
            },
        )
        compose.waitForIdle()
        val start = calls.toMap()
        // Those whose rows are on screen: the band calls for every one of its seven, but a row only once it is scrolled to.
        val onScreen = (0..5).filter { rowShown("Entry $it") }.map { "entry-$it" }
        assertTrue("the first rows composed: $onScreen", onScreen.size >= 2)
        // Day by day, 20 dp at a time, until the reading line (35 % down the 800 dp page) has gone past Thursday's line.
        var steps = 0
        while (steps++ < 60 && !readingPast("Thursday, October 8")) {
            hostScope.launch { listState.scrollBy(20f * 2f) }
            compose.waitForIdle()
        }
        assertTrue("the week scrolled past three days", readingPast("Thursday, October 8"))
        for (id in onScreen) {
            assertEquals("nothing recomposed $id while the reading day moved on", start.getValue(id), calls[id] ?: 0)
        }
    }

    private fun rowShown(name: String): Boolean =
        compose
            .onAllNodes(hasContentDescription(name, substring = true) and hasAnyAncestor(hasTestTag(JourneyTags.PATH_PEBBLE_ROW)))
            .fetchSemanticsNodes()
            .isNotEmpty()

    private fun readingPast(longDate: String): Boolean {
        val lines = compose.onAllNodes(hasContentDescription(longDate) and isHeading)
        if (lines.fetchSemanticsNodes().isEmpty()) return false
        return lines[0].getUnclippedBoundsInRoot().top.value <= 0.35f * 800f
    }

    // ---- Review Focus 3: the largest font ----------------------------------------------------------------

    @Test
    fun `the calendar holds at the largest font`() {
        showWeek(fontScale = { fontScale })
        fontScale = 1.3f
        compose.waitForIdle()
        val at13 = band().getUnclippedBoundsInRoot().height.value
        fontScale = 2f
        compose.waitForIdle()
        assertEquals(at13, band().getUnclippedBoundsInRoot().height.value, 0.5f)
        // Below the cap it does grow: the cap is what holds it.
        fontScale = 1f
        compose.waitForIdle()
        assertNotEquals(at13, band().getUnclippedBoundsInRoot().height.value, 0.5f)
    }

    private var fontScale by mutableFloatStateOf(1f)

    // ---- the band on its own ---------------------------------------------------------------------------

    private val zone: ZoneId = ZoneId.of("Europe/Paris")
    private val weekStart: LocalDate = LocalDate.of(2026, 11, 2)

    private fun moment(
        day: Int,
        hour: Int,
        intensity: Int = 2,
    ): PathMoment {
        val at = OffsetDateTime.of(2026, 11, 2 + day, hour, 0, 0, 0, java.time.ZoneOffset.ofHours(1))
        val base = UiFixtures.pathMoment(id = "m-$day-$hour", name = "m", happenedAt = at)
        return base.copy(pebble = base.pebble?.copy(intensity = intensity, emotion = UiFixtures.joy))
    }

    private fun cells(
        moments: List<PathMoment>,
        today: LocalDate = LocalDate.of(2026, 12, 31),
    ): List<WeekCalendarCell> = WeekCalendar.cells(SpineWeekBuilder.build(WeekRollEntry(weekStart, moments), zone, today), null)

    private var paletteCalls = 0
    private var bandCompositions = 0
    private var nameCalls = 0
    private var readingDay by mutableStateOf<Int?>(0)
    private val goes = mutableListOf<Int>()

    private fun showBand(
        cells: List<WeekCalendarCell>,
        widthDp: Float = PAGE_DP,
        fontScale: (() -> Float)? = null,
        direction: LayoutDirection = LayoutDirection.Ltr,
        emotionName: (PathMoment) -> String? = { "Amused" },
    ) {
        compose.setContent {
            val base = LocalDensity.current
            val scale = fontScale?.invoke() ?: base.fontScale
            CompositionLocalProvider(
                LocalDensity provides Density(base.density, scale),
                LocalLayoutDirection provides direction,
            ) {
                PebblesTheme {
                    Surface(color = PebblesTheme.spine.colors.ground) {
                        Box(Modifier.size(widthDp.dp, 300.dp)) {
                            WeekCalendarView(
                                cells = cells,
                                paletteFor = {
                                    paletteCalls++
                                    SpineFixtureWeek.palettes(it)
                                },
                                emotionName = {
                                    nameCalls++
                                    emotionName(it)
                                },
                                readingDay = { readingDay },
                                onGo = { goes += it },
                                // A modifier factory runs each time the band's own composable recomposes: the probe.
                                modifier =
                                    Modifier.composed {
                                        remember { 0 }
                                        bandCompositions++
                                        Modifier
                                    },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun textLayout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose
            .onNode(hasText(text), useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(results)
        return results.single()
    }

    @Test
    fun `a past cell goes to its day and a future one goes nowhere`() {
        showBand(cells(listOf(moment(0, 9)), today = LocalDate.of(2026, 11, 4)))
        compose.onNode(hasContentDescription(BAND_A11Y)).onChildren()[2].performClick()
        compose.onNode(hasContentDescription(BAND_A11Y)).onChildren()[5].performTouchInput { click(center) }
        compose.waitForIdle()
        assertEquals(listOf(2), goes)
    }

    @Test
    fun `the emotion in the words is lowercased with the locale, whatever the reference name`() {
        showBand(cells(listOf(moment(1, 9), moment(1, 10))))
        val words =
            compose
                .onNode(hasContentDescription(BAND_A11Y))
                .onChildren()[1]
                .fetchSemanticsNode()
                .config[SemanticsProperties.ContentDescription]
                .single()
        assertEquals("3 Tuesday, two pebbles, amused", words)
    }

    @Test
    fun `a nine plus badge and two digit numbers are not cut at 320 dp and the largest scales`() {
        // The week of 26 October: six two digit numbers, the badge on the 29th.
        val monday = LocalDate.of(2026, 10, 26)
        val crowded =
            (0 until 12).map {
                val at = OffsetDateTime.parse("2026-10-29T${(8 + it).toString().padStart(2, '0')}:00:00+01:00")
                UiFixtures.pathMoment(id = "c-$it", name = "c", happenedAt = at)
            }
        val cells = WeekCalendar.cells(SpineWeekBuilder.build(WeekRollEntry(monday, crowded), zone, LocalDate.of(2026, 12, 31)), null)
        showBand(cells, widthDp = 320f, fontScale = { fontScale })
        for (scale in listOf(1.3f, 2f)) {
            fontScale = scale
            compose.waitForIdle()
            for (day in 26..31) {
                val needed = textLayout("$day").multiParagraph.intrinsics.maxIntrinsicWidth
                val room = cellBounds(day - 26).width.value * PX_PER_DP
                assertTrue("$day needs $needed px in a cell of $room px at $scale", needed <= room)
            }
            val badge = compose.onNode(hasText("9+"), useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("the badge leaves the screen at $scale: $badge", badge.left.value >= 0f && badge.right.value <= 320f)
            // Every cell is a touch target, 48 dp high at least.
            val high = cellBounds(0).height.value
            assertTrue("a cell is $high dp high", high >= 48f)
        }
    }

    private fun cellBounds(index: Int) =
        compose
            .onNode(hasContentDescription(BAND_A11Y))
            .onChildren()[index]
            .getUnclippedBoundsInRoot()

    @Test
    fun `reading day moves the dot and recomposes nothing`() {
        showBand(cells(listOf(moment(0, 9), moment(1, 9), moment(2, 9), moment(3, 9))))
        compose.waitForIdle()
        val palettes = paletteCalls
        val names = nameCalls
        val compositions = bandCompositions
        assertTrue(palettes > 0 && names > 0 && compositions > 0)
        val dots = (0..3).map { dotInk(it) }
        assertTrue("day 0 reads, the others do not: $dots", dots[0] && dots.drop(1).none { it })
        for (day in 1..3) {
            readingDay = day
            compose.waitForIdle()
            assertEquals("only day $day has the dot", (0..3).map { it == day }, (0..3).map { dotInk(it) })
        }
        assertEquals("the band never recomposed", compositions, bandCompositions)
        assertEquals("the stones were never recomposed", palettes, paletteCalls)
        assertEquals("the words were never rebuilt", names, nameCalls)
    }

    /** Whether the cell's reading dot is inked: its pixel at the foot of the cell, centred, against the band beside it. */
    private fun dotInk(index: Int): Boolean {
        val bandBounds = compose.onNode(hasContentDescription(BAND_A11Y)).getUnclippedBoundsInRoot()
        val cell = cellBounds(index)
        val pixels = compose.onNode(hasContentDescription(BAND_A11Y)).captureToImage().toPixelMap()
        val density = PX_PER_DP
        val x = ((cell.left.value + cell.right.value) / 2 - bandBounds.left.value) * density
        val y = (cell.bottom.value - bandBounds.top.value - 2.5f) * density
        return pixels[x.toInt(), y.toInt()] != pixels[(x - 12 * density).toInt(), y.toInt()]
    }

    @Test
    fun `the band follows the layout direction`() {
        showBand(cells(listOf(moment(0, 9))), direction = LayoutDirection.Rtl)
        assertTrue(cellBounds(0).left > cellBounds(6).left)
        assertNotEquals(cellBounds(0).left, cellBounds(1).left)
    }
}
