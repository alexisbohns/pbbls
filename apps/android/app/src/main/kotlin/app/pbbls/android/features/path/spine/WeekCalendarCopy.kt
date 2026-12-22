package app.pbbls.android.features.path.spine

import android.content.res.Resources
import app.pbbls.android.R
import app.pbbls.android.core.common.NumberWords
import app.pbbls.android.features.path.spine.logic.CalendarState
import app.pbbls.android.features.path.spine.logic.DayDates
import app.pbbls.android.features.path.spine.logic.WeekCalendarCell
import java.util.Locale

/** The words TalkBack reads for a week calendar cell (iOS `SpineCopy.calendarDay`). */
internal object WeekCalendarCopy {
    /**
     * "Thursday 5, two pebbles, amused" (the day first on Android's English: "5 Thursday, …"). The count is left out at 0,
     * the [emotion] when null or blank; a still day says so; a future day is its date.
     */
    fun day(
        cell: WeekCalendarCell,
        emotion: String?,
        resources: Resources,
        locale: Locale,
    ): String {
        val clauses = mutableListOf(DayDates.weekdayDay(cell.date, locale))
        when (cell.state) {
            CalendarState.Future -> Unit
            CalendarState.Still -> clauses += resources.getString(R.string.path_spine_still)
            is CalendarState.Marked -> {
                if (cell.pebbles > 0) {
                    clauses +=
                        resources.getQuantityString(
                            R.plurals.path_spine_summary_pebbles,
                            cell.pebbles,
                            NumberWords.cardinal(cell.pebbles, locale),
                        )
                }
                if (!emotion.isNullOrEmpty()) clauses += emotion
            }
        }
        return clauses.drop(1).fold(clauses.first()) { joined, clause -> resources.getString(R.string.path_calendar_join, joined, clause) }
    }
}
