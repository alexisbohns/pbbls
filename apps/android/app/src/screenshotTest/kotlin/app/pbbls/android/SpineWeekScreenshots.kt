package app.pbbls.android

import android.content.res.Configuration.UI_MODE_NIGHT_YES
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.pbbls.android.core.data.DayTagStyle
import app.pbbls.android.core.data.PathLayout
import app.pbbls.android.core.designsystem.PebblesTheme
import app.pbbls.android.core.model.WeekRollEntry
import app.pbbls.android.features.path.spine.SpineWeek
import app.pbbls.android.features.path.spine.WeekNeighbour
import app.pbbls.android.features.path.spine.daytag.DayTag
import app.pbbls.android.features.path.spine.logic.SpineWeekBuilder
import com.android.tools.screenshot.PreviewTest
import java.time.LocalDate

/**
 * The fixture week as `SpineWeek` lays it out (#1122 Part 5), at phone width, in three
 * windows of a tall page so no reference grows past the feed's: the verso (masthead,
 * opening, the fourteen persons behind their fold, the contents) in Paper and Night, large
 * font and French; the days from the first seam in Night (Monday's card and entry, Tuesday,
 * Wednesday with the named moment that is not a pebble yet); the last day and the mouth in
 * Night (Sunday's blank photo, Bruno's uncarved stone, the cairn). Then the empty current
 * week: the invitation in place of the feed. No network, ratios primed.
 */
private val PHONE_WIDTH = 390.dp
private val WINDOW_HEIGHT = 1800.dp
private val EMPTY_HEIGHT = 720.dp

private val emptyWeek = WeekRollEntry(weekStart = SpineFixtureWeek.weekStart, moments = emptyList())

/**
 * The list's rows before the first seam: the week line and the tiles (#1207). Coupled to `SpineWeek`'s
 * private `WeekItems` order; a row added before the days moves these windows.
 */
private const val VERSO_ROWS = 2

private val week by lazy { SpineWeekBuilder.build(SpineFixtureWeek.entry, SpineFixtureWeek.zone, SpineFixtureWeek.today) }
private val firstSeamRow: Int get() = VERSO_ROWS
private val lastSeamRow: Int get() = VERSO_ROWS + week.days.dropLast(1).sumOf { 1 + it.moments.size }

@Composable
private fun WeekPage(
    entry: WeekRollEntry,
    height: Dp,
    firstRow: Int = 0,
    layout: PathLayout = PathLayout.RAIL,
    direction: LayoutDirection = LayoutDirection.Ltr,
    today: LocalDate = SpineFixtureWeek.today,
) {
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Surface(color = PebblesTheme.spine.colors.ground) {
            Box(Modifier.width(PHONE_WIDTH).height(height)) {
                SpineWeek(
                    hapticsOn = { true },
                    entry = entry,
                    today = today,
                    soulsById = SpineFixtureWeek.soulsById,
                    paletteFor = SpineFixtureWeek.palettes,
                    aspect = null,
                    onOpen = { _, _ -> },
                    onRequestDelete = {},
                    // Settled, so every tile shows; an empty week has no wrap tiles to show.
                    wrap = if (entry.moments.isEmpty()) null else SpineFixtureWeek.wrap(live = false),
                    lookups = SpineFixtureWeek.lookups,
                    nextWeek = WeekNeighbour(SpineFixtureWeek.nextNumber) {},
                    onCreatePebble = {},
                    listState = remember(firstRow) { LazyListState(firstVisibleItemIndex = firstRow) },
                    zone = SpineFixtureWeek.zone,
                    ratioOverride = SpineFixtureWeek.ratios::get,
                    layout = layout,
                )
            }
        }
    }
}

@PreviewTest
@PreviewLargeFont
@PreviewFrench
@Preview(showBackground = true)
@Composable
fun SpineWeekVersoLight() {
    PebblesTheme { WeekPage(SpineFixtureWeek.entry, WINDOW_HEIGHT) }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun SpineWeekVersoDark() {
    PebblesTheme { WeekPage(SpineFixtureWeek.entry, WINDOW_HEIGHT) }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun SpineWeekDaysDark() {
    PebblesTheme { WeekPage(SpineFixtureWeek.entry, WINDOW_HEIGHT, firstRow = firstSeamRow) }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun SpineWeekMouthDark() {
    PebblesTheme { WeekPage(SpineFixtureWeek.entry, WINDOW_HEIGHT, firstRow = lastSeamRow) }
}

@PreviewTest
@Preview(showBackground = true)
@Composable
fun SpineWeekEmptyLight() {
    PebblesTheme { WeekPage(emptyWeek, EMPTY_HEIGHT) }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun SpineWeekEmptyDark() {
    PebblesTheme { WeekPage(emptyWeek, EMPTY_HEIGHT) }
}

/*
 * The open Path (#1813, iOS `SpineOpenFeedReferences`): no rail, each day a centred line, each moment's object centred in the page.
 * From the first day's line, in Paper and Night, French, the largest font and RTL, then a day of eight moments with every model
 * on it. The verso rows before the days are the line, the calendar's row and the tiles.
 */
private const val OPEN_VERSO_ROWS = 3

private val denseEntry get() = SpineFixtureDense.entry

@PreviewTest
@PreviewLargeFont
@PreviewFrench
@Preview(showBackground = true)
@Composable
fun SpineWeekOpenLight() {
    PebblesTheme { WeekPage(SpineFixtureWeek.entry, WINDOW_HEIGHT, firstRow = OPEN_VERSO_ROWS, layout = PathLayout.OPEN) }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun SpineWeekOpenDark() {
    PebblesTheme { WeekPage(SpineFixtureWeek.entry, WINDOW_HEIGHT, firstRow = OPEN_VERSO_ROWS, layout = PathLayout.OPEN) }
}

@PreviewTest
@Preview(showBackground = true)
@Composable
fun SpineWeekOpenRtl() {
    PebblesTheme {
        WeekPage(
            SpineFixtureWeek.entry,
            WINDOW_HEIGHT,
            firstRow = OPEN_VERSO_ROWS,
            layout = PathLayout.OPEN,
            direction = LayoutDirection.Rtl,
        )
    }
}

/** The week's own verso and its mouth in RTL: the line, the tiles and the mouth all follow the direction without the rail. */
@PreviewTest
@Preview(showBackground = true)
@Composable
fun SpineWeekOpenRtlVerso() {
    PebblesTheme { WeekPage(SpineFixtureWeek.entry, WINDOW_HEIGHT, layout = PathLayout.OPEN, direction = LayoutDirection.Rtl) }
}

@PreviewTest
@Preview(showBackground = true)
@Composable
fun SpineWeekOpenDenseLight() {
    PebblesTheme { WeekPage(denseEntry, WINDOW_HEIGHT * 2, firstRow = OPEN_VERSO_ROWS, layout = PathLayout.OPEN) }
}

/*
 * The week calendar (#1813, iOS `SpineCalendarReferences`): the band of seven under the week's line, from the top of the page
 * (the line, the calendar, the tiles, the first day). Paper and Night, French, the largest font and RTL; then a week whose
 * Thursday is not here yet (three future days, dashed at 40 %), and a crowded Thursday whose badge reads "9+".
 */
private val CALENDAR_HEIGHT = 760.dp

@PreviewTest
@PreviewLargeFont
@PreviewFrench
@Preview(showBackground = true)
@Composable
fun SpineWeekCalendarLight() {
    PebblesTheme { WeekPage(SpineFixtureWeek.entry, CALENDAR_HEIGHT, layout = PathLayout.OPEN) }
}

@PreviewTest
@Preview(showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Composable
fun SpineWeekCalendarDark() {
    PebblesTheme { WeekPage(SpineFixtureWeek.entry, CALENDAR_HEIGHT, layout = PathLayout.OPEN) }
}

@PreviewTest
@Preview(showBackground = true)
@Composable
fun SpineWeekCalendarRtl() {
    PebblesTheme { WeekPage(SpineFixtureWeek.entry, CALENDAR_HEIGHT, layout = PathLayout.OPEN, direction = LayoutDirection.Rtl) }
}

/** The current week on a Wednesday: Thursday to Sunday are after today, so the week draws no line for them and the band shows them dashed. */
private val wednesday: LocalDate = SpineFixtureWeek.weekStart.plusDays(2)

private val untilWednesday =
    WeekRollEntry(
        SpineFixtureWeek.weekStart,
        SpineFixtureWeek.entry.moments.filter {
            !it.happenedAt
                .atZoneSameInstant(SpineFixtureWeek.zone)
                .toLocalDate()
                .isAfter(wednesday)
        },
    )

@PreviewTest
@Preview(showBackground = true)
@Composable
fun SpineWeekCalendarFutureDays() {
    PebblesTheme { WeekPage(untilWednesday, CALENDAR_HEIGHT, layout = PathLayout.OPEN, today = wednesday) }
}

/** Eleven moments on Thursday: past the cap of nine, so the badge reads "9+". */
private val crowdedThursday =
    WeekRollEntry(
        SpineFixtureWeek.weekStart,
        denseEntry.moments + denseEntry.moments.take(3).mapIndexed { index, moment -> moment.copy(id = "${moment.id}-more-$index") },
    )

@PreviewTest
@Preview(showBackground = true)
@Composable
fun SpineWeekCalendarNinePlus() {
    PebblesTheme { WeekPage(crowdedThursday, CALENDAR_HEIGHT, layout = PathLayout.OPEN) }
}

/*
 * The four day tags (#1813, iOS `DayTagReferences`): Monday 14 December 2026, Wednesday 16 and the longest weekday with two
 * digits, Wednesday 30, in each material, by day and by night, in English and French, and at the largest font, where a tag
 * stands straight.
 */
@Preview(name = "en", showBackground = true)
@Preview(name = "fr", showBackground = true, locale = "fr")
@Preview(name = "en fs2", showBackground = true, fontScale = 2f)
@Preview(name = "fr fs2", showBackground = true, locale = "fr", fontScale = 2f)
@Preview(name = "en night", showBackground = true, uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "fr night", showBackground = true, locale = "fr", uiMode = UI_MODE_NIGHT_YES)
@Preview(name = "en night fs2", showBackground = true, uiMode = UI_MODE_NIGHT_YES, fontScale = 2f)
@Preview(name = "fr night fs2", showBackground = true, locale = "fr", uiMode = UI_MODE_NIGHT_YES, fontScale = 2f)
private annotation class DayTagPreviews

@Composable
private fun DayTagColumn(style: DayTagStyle) {
    PebblesTheme {
        Surface {
            Column(
                Modifier.width(PHONE_WIDTH).padding(horizontal = 20.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                for (day in listOf(14, 16, 30)) DayTag(LocalDate.of(2026, 12, day), style)
            }
        }
    }
}

@PreviewTest
@DayTagPreviews
@Composable
fun DayTagEmbossed() = DayTagColumn(DayTagStyle.EMBOSSED)

@PreviewTest
@DayTagPreviews
@Composable
fun DayTagTyped() = DayTagColumn(DayTagStyle.TYPED)

@PreviewTest
@DayTagPreviews
@Composable
fun DayTagCorners() = DayTagColumn(DayTagStyle.CORNERS)

@PreviewTest
@DayTagPreviews
@Composable
fun DayTagMasking() = DayTagColumn(DayTagStyle.MASKING)
