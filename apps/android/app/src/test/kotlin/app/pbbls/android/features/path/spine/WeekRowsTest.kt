package app.pbbls.android.features.path.spine

import app.pbbls.android.SpineFixtureObjects
import app.pbbls.android.SpineFixtureWeek
import app.pbbls.android.features.path.spine.logic.SpineWeek
import app.pbbls.android.features.path.spine.logic.SpineWeekBuilder
import org.junit.Assert.assertEquals
import org.junit.Test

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
}
