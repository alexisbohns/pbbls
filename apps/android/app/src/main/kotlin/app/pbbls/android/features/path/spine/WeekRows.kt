package app.pbbls.android.features.path.spine

import app.pbbls.android.core.data.PathLayout
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.spine.logic.SpineDay
import app.pbbls.android.features.path.spine.logic.SpineWeek

/** One row of the week's list; [key] is the lazy key, and [contentType] what a recycled slot is reused by (the class; for a moment, its object). */
internal sealed interface WeekRow {
    val key: Any

    /** What the lazy list reuses a slot by: the class, and for a moment the object it draws (see [WeekRow.Pebble.kind]). */
    val contentType: Any get() = this::class

    data object Line : WeekRow {
        override val key = "line"
    }

    /** The week calendar, between the line and the tiles: the open layout only, and never in an empty week. */
    data object Calendar : WeekRow {
        override val key = "calendar"
    }

    data object Tiles : WeekRow {
        override val key = "tiles"
    }

    /** A day's seam; [ground] is its place among the rows on the ground. */
    data class Seam(
        val day: SpineDay,
        val first: Boolean,
        val last: Boolean,
        val ground: Int,
    ) : WeekRow {
        override val key = "day-${day.index}"
    }

    /**
     * A moment; [place] is 0 for its day's first. [kind] is the model it draws (its slug), or [TEXT_LINE] for a stored `classic`
     * with no photo: a recycled slot never carries a cassette's composition into a tag's row.
     */
    data class Pebble(
        val moment: PathMoment,
        val place: Int,
        val lastOfDay: Boolean,
        val lastDay: Boolean,
        val ground: Int,
        val kind: String,
    ) : WeekRow {
        override val key = moment.id
        override val contentType: Any get() = kind
    }

    data class Mouth(
        val ground: Int,
    ) : WeekRow {
        override val key = "mouth"
    }
}

/** The content type of a moment drawn as its text line, in place of a model's slug. */
internal const val TEXT_LINE = "text-line"

/** The model a moment's row draws, by slug, or [TEXT_LINE]: resolved once per week with its rows. */
private fun kindOf(moment: PathMoment): String =
    if (MomentObjects.drawsObject(moment)) {
        MomentObjects.resolve(moment.pebble?.skin, MomentObjectSnapshot.from(moment, null)).slug
    } else {
        TEXT_LINE
    }

/** The rows of the list in order, computed once per week: the one place the order lives. */
internal class WeekItems(
    week: SpineWeek,
    hasTiles: Boolean,
    empty: Boolean,
    layout: PathLayout = PathLayout.RAIL,
) {
    val rows: List<WeekRow>

    /** The day a row belongs to — a seam and its moments — for the reading day. */
    val dayOfKey: Map<Any, Int>

    init {
        val rows = ArrayList<WeekRow>()
        val dayOfKey = HashMap<Any, Int>()
        rows += WeekRow.Line
        // Without the rail the week calendar follows the line; an empty week has nothing to point at.
        if (layout == PathLayout.OPEN && !empty) rows += WeekRow.Calendar
        if (hasTiles) rows += WeekRow.Tiles
        // An empty week is its line alone, with its way to a first pebble.
        if (!empty) {
            var ground = 0
            week.days.forEachIndexed { position, day ->
                val seam = WeekRow.Seam(day, first = position == 0, last = position == week.days.lastIndex, ground = ground++)
                rows += seam
                dayOfKey[seam.key] = day.index
                day.moments.forEachIndexed { place, moment ->
                    rows +=
                        WeekRow.Pebble(
                            moment = moment,
                            place = place,
                            lastOfDay = place == day.moments.lastIndex,
                            lastDay = position == week.days.lastIndex,
                            ground = ground++,
                            kind = kindOf(moment),
                        )
                    dayOfKey[moment.id] = day.index
                }
            }
            rows += WeekRow.Mouth(ground)
        }
        this.rows = rows
        this.dayOfKey = dayOfKey
    }

    /** The moment's row index in the list, or −1. */
    fun indexOf(momentId: String): Int = rows.indexOfFirst { it is WeekRow.Pebble && it.moment.id == momentId }

    /** The row index of a day's seam, or −1 when the week does not draw that day. */
    fun indexOfDay(dayIndex: Int): Int = rows.indexOfFirst { it is WeekRow.Seam && it.day.index == dayIndex }
}
