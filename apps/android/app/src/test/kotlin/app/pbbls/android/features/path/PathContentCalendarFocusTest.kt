package app.pbbls.android.features.path

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import app.pbbls.android.SpineFixtureWeek
import app.pbbls.android.core.common.JourneyTags
import app.pbbls.android.core.data.PathLayout
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.wrap.StripItem
import app.pbbls.android.features.path.strip.PathPage
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PebblesTestHarness
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/**
 * A tap on the week calendar, followed at once by a swipe to another week: the day line it was going to must not take
 * the focus from a page that is leaving, which would pull the pager back to it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en-w412dp-h915dp-port-420dpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PathContentCalendarFocusTest {
    @get:Rule
    val compose = createComposeRule()

    private val thisWeek = SpineFixtureWeek.weekStart
    private val lastWeek = thisWeek.minusWeeks(1)
    private var focus by mutableStateOf<PathPage>(PathPage.Week(thisWeek))

    private fun week(start: LocalDate) =
        StripItem.Week(
            weekStart = start,
            isoWeek = WeekRollBuilder.isoWeekNumber(start),
            isoYear = start.year,
            moments = 1,
            focusable = true,
            live = start == thisWeek,
            days = emptyList(),
        )

    @Test
    fun `a week change right after a tap on a day lands on the other week and stays there`() {
        compose.setContent {
            PebblesTheme {
                PebblesTestHarness {
                    PathContent(
                        hapticsOn = { true },
                        entries = listOf(SpineFixtureWeek.entry),
                        stripItems = listOf(week(lastWeek), week(thisWeek)),
                        focus = focus,
                        weekWraps = emptyMap(),
                        lookups = SpineFixtureWeek.lookups,
                        today = SpineFixtureWeek.today,
                        soulsById = SpineFixtureWeek.soulsById,
                        onFocusChange = { focus = it },
                        paletteFor = SpineFixtureWeek.palettes,
                        modifier = Modifier.fillMaxSize(),
                        tapHaptics = {},
                        layout = PathLayout.OPEN,
                    )
                }
            }
        }
        compose.waitForIdle()
        val pagerWidth =
            compose
                .onNodeWithTag(JourneyTags.PATH_WEEK_PAGER)
                .fetchSemanticsNode()
                .size.width
                .toFloat()
        // The moment the week changes is swept across the list's scroll: only some frames leave the focus due mid move.
        val pulledBack = mutableListOf<Int>()
        for (frames in 1..40) {
            focus = PathPage.Week(thisWeek)
            compose.waitForIdle()
            compose.onNodeWithTag(JourneyTags.PATH_WEEK_LIST).performScrollToIndex(0)
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            compose
                .onNode(hasContentDescription("The week's days"))
                .onChildren()[5]
                .performSemanticsAction(SemanticsActions.OnClick) { it() }
            repeat(frames) { compose.mainClock.advanceTimeByFrame() }
            // The pager moves to the week before as a swipe would, over several frames, while the list is still scrolling.
            // (A synthetic touch would be caught by the scrolling list, so the pager is driven by its own scroll action.)
            compose.onNodeWithTag(JourneyTags.PATH_WEEK_PAGER).performSemanticsAction(SemanticsActions.ScrollBy) {
                it(-pagerWidth, 0f)
            }
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            if (focus != PathPage.Week(lastWeek)) pulledBack += frames
        }
        assertEquals("pulled back when the week changed after these frames", emptyList<Int>(), pulledBack)
    }
}
