package app.pbbls.android.features.path.spine.logic

import android.app.Application
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.Locale

/** The Path's day words (iOS `SpineDates.weekdayDay` and `longDay`), from the same ICU skeletons. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class DayDatesTest {
    private val en = Locale.forLanguageTag("en")
    private val fr = Locale.forLanguageTag("fr")

    @Test
    fun `a calendar cell's name`() {
        assertEquals("jeudi 5", DayDates.weekdayDay(LocalDate.of(2026, 11, 5), fr))
        // iOS: "Thursday 5". ICU's English data orders it day first, and the skeleton is not bent to imitate Apple.
        assertEquals("5 Thursday", DayDates.weekdayDay(LocalDate.of(2026, 11, 5), en))
    }

    @Test
    fun `a day's heading`() {
        assertEquals("Monday, October 5", DayDates.longDay(LocalDate.of(2026, 10, 5), en))
        assertEquals("lundi 5 octobre", DayDates.longDay(LocalDate.of(2026, 10, 5), fr))
    }

    @Test
    fun `a day of another year`() {
        assertEquals("Monday, October 5, 2026", DayDates.longDayAndYear(LocalDate.of(2026, 10, 5), en))
        assertEquals("lundi 5 octobre 2026", DayDates.longDayAndYear(LocalDate.of(2026, 10, 5), fr))
    }
}
