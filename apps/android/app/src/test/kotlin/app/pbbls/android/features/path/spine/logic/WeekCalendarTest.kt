package app.pbbls.android.features.path.spine.logic

import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PathPebble
import app.pbbls.android.core.model.WeekRollEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/**
 * Port of iOS `WeekCalendarTests` (#1796, Decisions 6, 7, 9): seven cells, Monday first; a day's top stone is its most
 * intense pebble, a bare moment never beats a pebble, the badge shows from 2 and caps at "9+", days the builder skips are
 * future. The week is Monday 2 to Sunday 8 November 2026, in Paris; Thursday is the 5th.
 */
class WeekCalendarTest {
    private val paris: ZoneId = ZoneId.of("Europe/Paris")
    private val weekStart: LocalDate = LocalDate.of(2026, 11, 2)
    private val farToday: LocalDate = LocalDate.of(2026, 12, 31)

    /** A moment on [day] (0 = Monday) at [hour] Paris time; bare when [intensity] is null. */
    private fun moment(
        day: Int,
        hour: Int,
        intensity: Int?,
        id: String = UUID.randomUUID().toString(),
    ): PathMoment {
        val at = OffsetDateTime.of(2026, 11, 2 + day, hour, 0, 0, 0, ZoneOffset.ofHours(1))
        return PathMoment(
            id = id,
            happenedAt = at,
            createdAt = at,
            pebble = intensity?.let { PathPebble(id = id, intensity = it, positiveness = 1) },
        )
    }

    private fun cells(
        moments: List<PathMoment>,
        today: LocalDate = farToday,
        readingDay: Int? = null,
    ): List<WeekCalendarCell> {
        val week = SpineWeekBuilder.build(WeekRollEntry(weekStart, moments), paris, today)
        return WeekCalendar.cells(week, readingDay)
    }

    private fun top(cell: WeekCalendarCell): Pair<PathMoment, Int>? = (cell.state as? CalendarState.Marked)?.let { it.top to it.count }

    @Test
    fun `seven cells, each day's count or still`() {
        val moments =
            listOf(
                moment(1, 9, 2),
                moment(1, 10, null),
                moment(4, 9, 1),
            )
        val week = SpineWeekBuilder.build(WeekRollEntry(weekStart, moments), paris, farToday)
        val cells = WeekCalendar.cells(week, null)
        assertEquals((0..6).toList(), cells.map { it.index })
        for (day in week.days) {
            val cell = cells[day.index]
            assertEquals(day.date, cell.date)
            if (day.still) {
                assertEquals(CalendarState.Still, cell.state)
            } else {
                assertEquals(day.moments.size, top(cell)?.second)
                assertEquals(day.moments.count { it.pebble != null }, cell.pebbles)
            }
        }
        assertEquals(CalendarState.Still, cells[0].state)
        assertEquals(2, top(cells[1])?.second)
        assertEquals(1, cells[1].pebbles)
    }

    @Test
    fun `the most intense pebble is the day's top stone`() {
        val three = moment(3, 10, 3)
        val cells = cells(listOf(moment(3, 8, 1), three, moment(3, 12, 2)))
        assertEquals(three.id, top(cells[3])?.first?.id)
        assertEquals(3, top(cells[3])?.second)
    }

    @Test
    fun `a tie keeps reading order, the earlier wins`() {
        val early = moment(3, 8, 3)
        val cells = cells(listOf(moment(3, 14, 3), early))
        assertEquals(early.id, top(cells[3])?.first?.id)
    }

    @Test
    fun `a bare moment never beats a pebble`() {
        val pebble = moment(3, 10, 1)
        val cells = cells(listOf(moment(3, 8, null), pebble))
        assertEquals(pebble.id, top(cells[3])?.first?.id)
        assertEquals(2, top(cells[3])?.second)
        assertEquals(1, cells[3].pebbles)
    }

    @Test
    fun `a day of bare moments shows its first`() {
        val first = moment(4, 8, null)
        val cells = cells(listOf(first, moment(4, 9, null)))
        assertEquals(CalendarState.Marked(first, 2), cells[4].state)
        assertEquals(0, cells[4].pebbles)
    }

    @Test
    fun `the badge, none for one, the count to nine, then 9+`() {
        val eight = cells((0 until 8).map { moment(3, 8 + it, 2) })
        assertEquals(8, top(eight[3])?.second)
        assertEquals("8", eight[3].badge)
        val twelve = cells((0 until 12).map { moment(3, 8 + it, 2) })
        assertEquals("9+", twelve[3].badge)
        val nine = cells((0 until 9).map { moment(3, 8 + it, 2) })
        assertEquals("9", nine[3].badge)
        val one = cells(listOf(moment(3, 8, 2)))
        assertNull(one[3].badge)
        assertNull(eight[0].badge)
        // Ten is already past the cap.
        val ten = cells((0 until 10).map { moment(3, 8 + it, 2) })
        assertEquals("9+", ten[3].badge)
    }

    @Test
    fun `days after today are future and go nowhere, an empty today is still`() {
        val cells = cells(listOf(moment(0, 9, 2)), today = LocalDate.of(2026, 11, 4))
        for (index in 3..6) {
            assertEquals(CalendarState.Future, cells[index].state)
            assertNull(cells[index].target)
            assertEquals(weekStart.plusDays(index.toLong()), cells[index].date)
        }
        assertEquals(CalendarState.Still, cells[2].state)
        assertEquals(2, cells[2].target)
        assertEquals(0, cells[0].target)
    }

    @Test
    fun `with no reading day, the first day reads`() {
        val moments = listOf(moment(2, 9, 2))
        assertEquals(listOf(0), cells(moments).filter { it.isReading }.map { it.index })
        assertEquals(listOf(2), cells(moments, readingDay = 2).filter { it.isReading }.map { it.index })
    }

    @Test
    fun `with today before the week and one moment on day 2, that day is the default reading day`() {
        // A future-dated moment is drawn though its day is after today; it is the only drawn day, so it reads.
        val cells = cells(listOf(moment(2, 9, 2)), today = LocalDate.of(2026, 11, 1))
        assertEquals(listOf(2), cells.filter { it.isReading }.map { it.index })
        assertEquals(listOf(0, 1, 3, 4, 5, 6), cells.filter { it.state == CalendarState.Future }.map { it.index })
    }

    @Test
    fun `a bare moment completed, the cell rebuilds with its pebble`() {
        val id = UUID.randomUUID().toString()
        val before = cells(listOf(moment(1, 9, null, id)))
        assertEquals(0, before[1].pebbles)
        val after = cells(listOf(moment(1, 9, 2, id)))
        assertEquals(1, after[1].pebbles)
        assertTrue(top(after[1])?.first?.pebble != null)
        assertEquals(id, top(after[1])?.first?.id)
        assertNotEquals(before[1], after[1])
    }
}
