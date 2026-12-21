package app.pbbls.android.features.path.spine

import android.app.Application
import android.content.res.Configuration
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.model.PathMoment
import app.pbbls.android.core.model.PathPebble
import app.pbbls.android.core.model.WeekRollEntry
import app.pbbls.android.features.path.spine.logic.SpineWeekBuilder
import app.pbbls.android.features.path.spine.logic.WeekCalendar
import app.pbbls.android.features.path.spine.logic.WeekCalendarCell
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

/** Port of iOS `WeekCalendarTests.voiceOverLabels`: each cell names itself for TalkBack, in English and French. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class WeekCalendarCopyTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val en = Locale.forLanguageTag("en")
    private val fr = Locale.forLanguageTag("fr")

    private fun resources(locale: Locale): Resources =
        context
            .createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) })
            .resources

    private fun moment(
        day: Int,
        hour: Int,
        intensity: Int?,
    ): PathMoment {
        val at = OffsetDateTime.of(2026, 11, 2 + day, hour, 0, 0, 0, ZoneOffset.ofHours(1))
        val id = "m-$day-$hour"
        return PathMoment(
            id = id,
            happenedAt = at,
            createdAt = at,
            pebble = intensity?.let { PathPebble(id = id, intensity = it, positiveness = 1) },
        )
    }

    private val cells: List<WeekCalendarCell> =
        WeekCalendar.cells(
            SpineWeekBuilder.build(
                WeekRollEntry(LocalDate.of(2026, 11, 2), listOf(moment(3, 9, 2), moment(3, 11, 1), moment(4, 9, null))),
                ZoneId.of("Europe/Paris"),
                LocalDate.of(2026, 11, 6),
            ),
            null,
        )

    private fun label(
        index: Int,
        emotion: String?,
        locale: Locale,
    ) = WeekCalendarCopy.day(cells[index], emotion, resources(locale), locale)

    @Test
    fun `a day with pebbles and an emotion`() {
        // iOS: "Thursday 5, two pebbles, amused". ICU's English data orders the day first.
        assertEquals("5 Thursday, two pebbles, amused", label(3, "amused", en))
        assertEquals("jeudi 5, deux galets, amusé", label(3, "amusé", fr))
    }

    @Test
    fun `a still day says so`() {
        // iOS: "Tuesday 3, still"
        assertEquals("3 Tuesday, still", label(1, null, en))
        assertEquals("mardi 3, calme", label(1, null, fr))
    }

    @Test
    fun `a future day is its date, and a blank emotion is left out`() {
        // iOS: "Saturday 7"
        assertEquals("7 Saturday", label(5, null, en))
        // iOS: "Friday 6"
        assertEquals("6 Friday", label(4, null, en))
        assertEquals("6 Friday", label(4, "", en))
    }
}
