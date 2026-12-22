package app.pbbls.android.features.path.spine.logic

import app.pbbls.android.core.model.PathMoment
import java.time.LocalDate

/** What a day of the week calendar holds (iOS `WeekCalendarCell.State`). */
internal sealed interface CalendarState {
    /** A day after today that the week skips: drawn as an outline, not a button. */
    data object Future : CalendarState

    /** A past or current day with no moment. */
    data object Still : CalendarState

    /** A day with moments: its top stone and how many moments it holds. */
    data class Marked(
        val top: PathMoment,
        val count: Int,
    ) : CalendarState
}

/** One day of the week calendar (#1796 D6): the band of seven stones under the week's line on the open Path. [index] is 0 = Monday. */
internal data class WeekCalendarCell(
    val index: Int,
    val date: LocalDate,
    val state: CalendarState,
    /** Completed moments only. */
    val pebbles: Int,
    val isReading: Boolean,
) {
    /** The day a tap scrolls to (the row is `WeekItems.indexOfDay(target)`), or null for a future day. */
    val target: Int? get() = if (state is CalendarState.Future) null else index

    /** The count badge: none under 2, the count to 9, then "9+". */
    val badge: String?
        get() {
            val count = (state as? CalendarState.Marked)?.count ?: return null
            return when {
                count < 2 -> null
                count > MAX_BADGE -> "$MAX_BADGE+"
                else -> count.toString()
            }
        }

    private companion object {
        const val MAX_BADGE = 9
    }
}

/**
 * The week calendar's cells, pure (iOS `WeekCalendar`, #1796 D6, D7). A day's top stone is its most intense pebble, ties
 * kept in reading order; a bare moment never beats a pebble, and a day of bare moments shows its first.
 */
internal object WeekCalendar {
    private const val DAYS_IN_WEEK = 7

    /** Seven cells from [week]'s start; a day the week does not draw is [CalendarState.Future]. The reading day is [readingDay], else the first drawn day's. */
    fun cells(
        week: SpineWeek,
        readingDay: Int?,
    ): List<WeekCalendarCell> {
        val reading = readingDay ?: week.days.firstOrNull()?.index
        val byIndex = week.days.associateBy { it.index }
        return List(DAYS_IN_WEEK) { index ->
            val day = byIndex[index]
            if (day == null) {
                WeekCalendarCell(index, week.weekStart.plusDays(index.toLong()), CalendarState.Future, 0, index == reading)
            } else {
                val top = top(day.moments)
                WeekCalendarCell(
                    index = index,
                    date = day.date,
                    state = if (top == null) CalendarState.Still else CalendarState.Marked(top, day.moments.size),
                    pebbles = day.moments.count { it.pebble != null },
                    isReading = index == reading,
                )
            }
        }
    }

    /** The first pebble of highest intensity, else the first moment. */
    private fun top(moments: List<PathMoment>): PathMoment? {
        var best: PathMoment? = null
        for (moment in moments) {
            val intensity = moment.pebble?.intensity ?: continue
            val current = best?.pebble?.intensity
            if (current != null && current >= intensity) continue
            best = moment
        }
        return best ?: moments.firstOrNull()
    }
}
