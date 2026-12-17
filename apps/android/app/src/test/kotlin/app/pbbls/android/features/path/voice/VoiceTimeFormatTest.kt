package app.pbbls.android.features.path.voice

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** How a voice's time is written and spoken (ports iOS `VoiceTimeFormatTests`). The words are the platform's own. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class VoiceTimeFormatTest {
    @Test
    fun `the clock writes whole seconds, rounded down`() {
        val expected =
            mapOf(
                0 to "0:00",
                999 to "0:00",
                1_000 to "0:01",
                42_000 to "0:42",
                59_999 to "0:59",
                60_000 to "1:00",
                65_000 to "1:05",
                -5 to "0:00",
            )
        expected.forEach { (ms, text) -> assertEquals("$ms ms", text, VoiceTimeFormat.clock(ms)) }
    }

    @Test
    fun `the spoken time follows the language's plurals`() {
        fun spoken(
            ms: Int,
            locale: Locale,
        ) = VoiceTimeFormat.spoken(ms, locale).replace(Regex("[\\u00A0\\u202F]"), " ")

        assertEquals("42 seconds", spoken(42_000, Locale.US))
        assertEquals("1 second", spoken(1_000, Locale.US))
        assertEquals("1 minute", spoken(60_000, Locale.US))
        assertEquals("0 seconds", spoken(0, Locale.US))
        assertEquals("1 minute, 5 seconds", spoken(65_000, Locale.US))
        assertEquals("42 secondes", spoken(42_000, Locale.FRANCE))
    }
}
