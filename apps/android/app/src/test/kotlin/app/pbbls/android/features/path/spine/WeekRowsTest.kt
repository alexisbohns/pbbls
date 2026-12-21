package app.pbbls.android.features.path.spine

import app.pbbls.android.SpineFixtureObjects
import app.pbbls.android.SpineFixtureWeek
import app.pbbls.android.core.data.PathLayout
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.WeekRollEntry
import app.pbbls.android.features.path.spine.logic.OpenLayout
import app.pbbls.android.features.path.spine.logic.SpineWeek
import app.pbbls.android.features.path.spine.logic.SpineWeekBuilder
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

/** The rows of a week, in order, and what each is keyed and reused by. */
class WeekRowsTest {
    private val week: SpineWeek = SpineWeekBuilder.build(SpineFixtureObjects.entry, SpineFixtureWeek.zone, SpineFixtureWeek.today)

    private fun id(n: Int) = "spine-fixture-%02d".format(n)

    /** The rail's keys, captured before the open layout existed. */
    private val railKeys =
        listOf(
            "line",
            "tiles",
            "day-0",
            id(1),
            id(2),
            "day-1",
            id(3),
            id(4),
            "day-2",
            id(5),
            id(6),
            id(14),
            "day-3",
            id(12),
            id(7),
            "day-4",
            "day-5",
            id(8),
            id(9),
            id(13),
            "day-6",
            id(15),
            id(10),
            id(11),
            "mouth",
        )

    @Test
    fun `the rail's rows are unchanged`() {
        assertEquals(railKeys, WeekItems(week, hasTiles = true, empty = false).rows.map { it.key })
    }

    /** The rail's content types, captured before the open layout existed: every row but a moment is its class. */
    @Test
    fun `the rail's content types are unchanged and the open layout reuses them`() {
        val rail = WeekItems(week, hasTiles = true, empty = false).rows
        assertEquals(WeekRow.Line::class, rail.first().contentType)
        assertEquals(WeekRow.Tiles::class, rail[1].contentType)
        assertEquals(WeekRow.Seam::class, rail[2].contentType)
        assertEquals(WeekRow.Mouth::class, rail.last().contentType)
        // A moment's is the model it draws, or the text line.
        assertEquals(
            rail.filterIsInstance<WeekRow.Pebble>().map { it.kind },
            rail.filterIsInstance<WeekRow.Pebble>().map { it.contentType },
        )
        val open = open().rows
        assertEquals(WeekRow.Calendar::class, open[1].contentType)
        assertEquals(rail.map { it.contentType }, open.filter { it !is WeekRow.Calendar }.map { it.contentType })
    }

    private fun open(
        week: SpineWeek = this.week,
        hasTiles: Boolean = true,
        empty: Boolean = false,
    ) = WeekItems(week, hasTiles = hasTiles, empty = empty, layout = PathLayout.OPEN)

    @Test
    fun `the rail carries no calendar`() {
        assertFalse(WeekItems(week, hasTiles = true, empty = false, layout = PathLayout.RAIL).rows.any { it is WeekRow.Calendar })
        assertEquals(railKeys, WeekItems(week, hasTiles = true, empty = false, layout = PathLayout.RAIL).rows.map { it.key })
    }

    @Test
    fun `the open week - line, calendar, tiles, then days`() {
        val keys = open().rows.map { it.key }
        assertEquals(listOf<Any>("line", "calendar", "tiles", "day-0", id(1), id(2), "day-1"), keys.take(7))
        assertEquals("mouth", keys.last())
        // The rail's rows and keys, plus the calendar and nothing else.
        assertEquals(railKeys.take(1) + "calendar" + railKeys.drop(1), keys)
        assertEquals(railKeys.take(1) + "calendar" + railKeys.drop(2), open(hasTiles = false).rows.map { it.key })
    }

    @Test
    fun `an empty open week is only its line`() {
        val empty =
            SpineWeekBuilder.build(
                WeekRollEntry(SpineFixtureWeek.weekStart, emptyList()),
                SpineFixtureWeek.zone,
                SpineFixtureWeek.today,
            )
        assertEquals(listOf<Any>("line"), open(empty, hasTiles = false, empty = true).rows.map { it.key })
    }

    @Test
    fun `open ids survive a completion`() {
        // The bakery bread is bare (14); it gains a pebble and keeps its id.
        val bare = SpineFixtureObjects.entry.moments.first { it.id == id(14) }
        val donor =
            SpineFixtureObjects.entry.moments
                .first { it.pebble != null }
                .pebble!!
        val completed = bare.copy(pebble = donor.copy(id = "pebble-14", skin = null))
        val after =
            SpineFixtureObjects.entry.copy(
                moments =
                    SpineFixtureObjects.entry.moments.map {
                        if (it.id ==
                            bare.id
                        ) {
                            completed
                        } else {
                            it
                        }
                    },
            )
        val completedWeek = SpineWeekBuilder.build(after, SpineFixtureWeek.zone, SpineFixtureWeek.today)
        for (layout in PathLayout.entries) {
            val before = WeekItems(week, hasTiles = true, empty = false, layout = layout).rows.map { it.key }
            assertEquals("$layout", before, WeekItems(completedWeek, hasTiles = true, empty = false, layout = layout).rows.map { it.key })
            assertTrue(before.contains(id(14)))
        }
    }

    /** Review Focus 1: eight moments in a day, models mixed, one stored classic with no photo. */
    @Test
    fun `a crowded day keeps one row per moment`() {
        val skins = listOf("classic", "tag", "telegram", null, "tag", "telegram", null, "classic")
        val moments: List<PathMoment> =
            skins.mapIndexed { n, skin ->
                val base =
                    UiFixtures.pathMoment(
                        id = "crowd-$n",
                        name = "Moment $n",
                        happenedAt = OffsetDateTime.parse("2026-10-08T0${n + 1}:00:00+02:00"),
                    )
                // The first is a stored classic with no photo (a text line); the last, a stored classic with its photo.
                val photo = if (n == 7) "fixture/snap-fountain.jpg" else null
                base.copy(firstSnapPath = photo, pebble = base.pebble?.copy(skin = skin))
            }
        val crowd =
            SpineWeekBuilder.build(
                WeekRollEntry(SpineFixtureWeek.weekStart, moments),
                SpineFixtureWeek.zone,
                SpineFixtureWeek.today,
            )
        val rows = open(crowd, hasTiles = false).rows
        val pebbles = rows.filterIsInstance<WeekRow.Pebble>()
        assertEquals(8, pebbles.size)
        assertEquals(8, pebbles.map { it.key }.toSet().size)
        assertEquals(listOf(false, false, false, false, false, false, false, true), pebbles.map { it.lastOfDay })
        assertEquals(TEXT_LINE, pebbles.first().contentType)
        // Row 7 is a stored classic with its photo: an object, not the text line; the day mixes at least three models.
        assertNotEquals(TEXT_LINE, pebbles[7].contentType)
        assertTrue("the kinds are ${pebbles.map { it.kind }}", pebbles.map { it.kind }.toSet().size >= 3)
        assertEquals(rows.size, rows.map { it.key }.toSet().size)
    }

    @Test
    fun `an empty open week with tiles is its line and its tiles`() {
        val empty =
            SpineWeekBuilder.build(
                WeekRollEntry(SpineFixtureWeek.weekStart, emptyList()),
                SpineFixtureWeek.zone,
                SpineFixtureWeek.today,
            )
        assertEquals(listOf<Any>("line", "tiles"), open(empty, hasTiles = true, empty = true).rows.map { it.key })
    }

    @Test
    fun `indexOfDay points at the day's seam`() {
        val items = open()
        for (day in week.days) {
            val seam = items.rows[items.indexOfDay(day.index)] as WeekRow.Seam
            assertEquals(day.index, seam.day.index)
        }
        assertEquals(-1, items.indexOfDay(9))
    }

    /** iOS `openPads`: the pads the open rows carry, from the measures. */
    @Test
    fun `the open pads follow the week`() {
        val rows = open().rows
        val under = rows.filterIsInstance<WeekRow.Pebble>().map { OpenLayout.objectPadBottom(it.lastOfDay, it.lastDay) }
        val expected =
            week.days.flatMapIndexed { offset, day ->
                day.moments.indices.map { index ->
                    when {
                        index < day.moments.size - 1 -> OpenLayout.OBJECT_GAP
                        offset == week.days.lastIndex -> OpenLayout.DAY_BOTTOM
                        else -> OpenLayout.DAY_TOP
                    }
                }
            }
        assertEquals(expected, under)
        assertEquals(28f, under.first(), 0f)
        assertTrue(under.contains(40f))
        assertEquals(34f, under.last(), 0f)
        for (seam in rows.filterIsInstance<WeekRow.Seam>()) {
            val pad = OpenLayout.linePadBottom(hasMoments = !seam.day.still, lastDay = seam.last)
            assertEquals("day ${seam.day.index}", if (seam.day.still) (if (seam.last) 34f else 40f) else 14f, pad, 0f)
        }
    }
}
