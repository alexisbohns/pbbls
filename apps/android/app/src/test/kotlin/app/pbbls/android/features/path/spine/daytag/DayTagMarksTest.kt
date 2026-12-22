package app.pbbls.android.features.path.spine.daytag

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/**
 * A day's marks (iOS `DayTagTests`). The golden values are a line-by-line port of `DayTagMarks.swift`: the same day
 * draws the same tag on both phones.
 */
class DayTagMarksTest {
    private val monday = LocalDate.of(2026, 12, 14)
    private val tuesday = LocalDate.of(2026, 12, 15)

    private fun assertFloats(
        expected: List<Double>,
        actual: List<Float>,
    ) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (e, a) -> assertEquals(e, a.toDouble(), 1e-6) }
    }

    private fun assertCuts(
        expected: TapeCuts,
        actual: TapeCuts,
    ) = assertFloats(
        listOf(expected.leadingTop, expected.leadingBottom, expected.trailingTop, expected.trailingBottom).map { it.toDouble() },
        listOf(actual.leadingTop, actual.leadingBottom, actual.trailingTop, actual.trailingBottom),
    )

    @Test
    fun `the seed comes from the day's unpadded key and its reverse`() {
        assertEquals(0xBE2119B9000A5CB9uL, DayTagMarks.of(monday).seed)
        assertEquals(0xBD21182688A5E6A4uL, DayTagMarks.of(tuesday).seed)
    }

    @Test
    fun `a one-digit month or day is not padded`() {
        // From a run of the Swift.
        assertEquals(0x0C3BFD14B3A47AB6uL, DayTagMarks.of(LocalDate.of(2027, 1, 1)).seed)
        assertEquals(0x9F94B7EC92931756uL, DayTagMarks.of(LocalDate.of(2027, 3, 7)).seed)
        assertEquals(0x64828F80A9FCD158uL, DayTagMarks.of(LocalDate.of(2028, 2, 29)).seed)
    }

    @Test
    fun `a day draws iOS's marks`() {
        val marks = DayTagMarks.of(monday)
        assertEquals(-0.7465210644282441, marks.tilt(1.6), 1e-12)
        assertFloats(listOf(-0.2008864, 0.6607957, -0.0389494), marks.drifts(3, 0.7f, 1uL))
        val inks = marks.inks(3, 0.72)
        listOf(0.9952410230959144, 0.980300915829039, 0.8559398737676861).zip(inks).forEach { (e, a) -> assertEquals(e, a, 1e-12) }
        assertEquals(3, inks.size)
        assertCuts(TapeCuts(0f, 1.6584753f, 0f, 2.1275345f), marks.cuts(3f))
        assertFloats(
            listOf(2.0052633, 2.7940831, 1.8937862, 2.2196708, 2.2052472, 2.5497528, 1.1828516),
            marks.tear(6, 4f, 1uL),
        )
    }

    @Test
    fun `the next day draws its own`() {
        val marks = DayTagMarks.of(tuesday)
        assertEquals(0.8621761274026314, marks.tilt(1.6), 1e-12)
        assertCuts(TapeCuts(0.7813150f, 0f, 0f, 0.3894641f), marks.cuts(3f))
    }

    @Test
    fun `a day always draws the same marks, whatever the hour`() {
        val paris = ZoneId.of("Europe/Paris")
        val morning = DayTagMarks.of(ZonedDateTime.of(2026, 12, 14, 7, 0, 0, 0, paris).toLocalDate())
        val night = DayTagMarks.of(ZonedDateTime.of(2026, 12, 14, 23, 59, 0, 0, paris).toLocalDate())
        assertEquals(DayTagMarks.of(monday), DayTagMarks.of(monday))
        assertEquals(morning, night)
        assertEquals(morning.tilt(1.6), night.tilt(1.6), 0.0)
        assertEquals(morning.tear(6, 4f, 1uL), night.tear(6, 4f, 1uL))
    }

    @Test
    fun `two days draw different marks`() {
        assertNotEquals(DayTagMarks.of(monday), DayTagMarks.of(tuesday))
        assertNotEquals(DayTagMarks.of(monday).tilt(1.6), DayTagMarks.of(tuesday).tilt(1.6))
    }

    @Test
    fun `the marks stay in their bounds over 60 days`() {
        for (day in 0L until 60L) {
            val date = LocalDate.of(2026, 1, 1).plusDays(day)
            val marks = DayTagMarks.of(date)
            val tilt = abs(marks.tilt(2.0))
            assertTrue("$date tilt $tilt", tilt in 0.4..2.0)
            assertTrue("$date drifts", marks.drifts(12, 0.7f, 1uL).all { abs(it) <= 0.7f })
            val inks = marks.inks(12, 0.72)
            assertTrue("$date inks", inks.size == 12 && inks.all { it in 0.72..1.0 })
            val tear = marks.tear(6, 4f, 1uL)
            assertTrue("$date tear", tear.size == 7 && tear.all { it in 0f..4f })
            val cuts = marks.cuts(3f)
            // The scissors start each cut at one corner of its end.
            assertEquals("$date", 0f, minOf(cuts.leadingTop, cuts.leadingBottom), 0f)
            assertEquals("$date", 0f, minOf(cuts.trailingTop, cuts.trailingBottom), 0f)
            assertTrue("$date", maxOf(cuts.leadingTop, cuts.leadingBottom, cuts.trailingTop, cuts.trailingBottom) <= 3f)
        }
    }

    @Test
    fun `the marks' lists are as long as asked, never negative`() {
        val marks = DayTagMarks(42uL)
        assertTrue(marks.drifts(0, 1f, 0uL).isEmpty())
        assertTrue(marks.drifts(-1, 1f, 0uL).isEmpty())
        assertTrue(marks.inks(-1, 0.5).isEmpty())
        assertEquals(2, marks.tear(0, 2f, 0uL).size)
    }

    @Test
    fun `straight tape has no cut`() {
        assertEquals(TapeCuts(0f, 0f, 0f, 0f), TapeCuts.STRAIGHT)
    }
}
