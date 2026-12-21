package app.pbbls.android.features.path.objects.forms

import android.app.Application
import app.pbbls.android.core.model.Valence
import app.pbbls.android.features.path.card.logic.RingFits
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * The postmark strikes its date in the reader's date locale, lays its ring out once per name and language, rings an
 * emotionless pebble with separators only, and keeps its centre stamp clear of the band.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class PebblePostmarkTest {
    private val paris = ZoneId.of("Europe/Paris")

    /** Saturday 11 July 2026, 22:40 in Paris. */
    private val struck: Instant = OffsetDateTime.parse("2026-07-11T22:40:00+02:00").toInstant()

    /** A stand-in for the device's measure: a character is as wide as its size says, a separator narrower. */
    private val measure: (String, Float) -> Float = { text, size -> text.sumOf { (if (it == ' ') 0.4 else 0.62) * size }.toFloat() }
    private val circumference = PostmarkLayout.RING_CIRCUMFERENCE

    @Test
    fun `an american reader reads month first, on a twelve-hour clock`() {
        val stamp = PebblePostmarkText.stamp(struck, paris, Locale.US)
        assertEquals("07/11/26", stamp.first)
        assertTrue(stamp.second.startsWith("10:40"))
        assertTrue(stamp.second.contains("PM"))
    }

    @Test
    fun `a french reader reads day first, on a twenty-four-hour clock`() {
        val stamp = PebblePostmarkText.stamp(struck, paris, Locale.FRANCE)
        assertEquals("11/07/26", stamp.first)
        assertEquals("22:40", stamp.second)
    }

    @Test
    fun `the ring is laid out once per name and language`() {
        val en = Locale.ENGLISH
        val first = PebblePostmarkText.ring("Joyful", circumference, en, 0, measure)
        val count = PebblePostmarkText.ringMemoCount
        var calls = 0
        val second =
            PebblePostmarkText.ring("Joyful", circumference, en, 0) { t, sz ->
                calls++
                measure(t, sz)
            }
        assertEquals(count, PebblePostmarkText.ringMemoCount)
        assertEquals(0, calls)
        assertTrue(first === second)
        assertTrue(count in 1..32)
    }

    @Test
    fun `a heavier system weight lays the same name out again`() {
        val regular = PebblePostmarkText.ring("Joyful", circumference, Locale.ENGLISH, 0, measure)
        val bold = PebblePostmarkText.ring("Joyful", circumference, Locale.ENGLISH, 300, measure)
        assertTrue(regular !== bold)
        assertTrue(bold === PebblePostmarkText.ring("Joyful", circumference, Locale.ENGLISH, 300, measure))
    }

    @Test
    fun `another language lays the same name out again`() {
        val french = PebblePostmarkText.ring("Sérénité", circumference, Locale.FRENCH, 0, measure)
        val english = PebblePostmarkText.ring("Sérénité", circumference, Locale.ENGLISH, 0, measure)
        assertTrue(french !== english)
        assertTrue(french.fit.text.startsWith("SÉRÉNITÉ"))
    }

    @Test
    fun `the memo never holds more than thirty-two rings`() {
        repeat(80) { PebblePostmarkText.ring("Emotion $it", circumference, Locale.ENGLISH, 0, measure) }
        assertTrue(PebblePostmarkText.ringMemoCount in 1..32)
    }

    @Test
    fun `an emotionless pebble is ringed with separators only`() {
        val ring = PebblePostmarkText.ring("", circumference, Locale.ENGLISH, 0, measure)
        assertTrue(ring.fit.text.none { it.isLetter() })
        assertTrue(ring.chars.none { it.char.isLetter() })
        assertTrue(ring.chars.isNotEmpty())
    }

    @Test
    fun `a name rings the whole circle and starts upright at the top`() {
        val ring = PebblePostmarkText.ring("Joyful", circumference, Locale.ENGLISH, 0, measure)
        assertTrue(ring.fit.repetitions >= 1)
        val letters = ring.chars.filter { it.char.isLetter() }
        assertEquals("JOYFUL".repeat(ring.fit.repetitions), letters.joinToString("") { it.char.toString() })
        // The first repetition's name is centred on the top: its middle letters straddle 0°.
        val first = letters.take(6)
        assertTrue(first.first().degrees < 0f && first.last().degrees > 0f)
        assertEquals(0f, first.sumOf { it.degrees.toDouble() }.toFloat() / 6f, 1f)
        // And the ring is closed: the characters, with the tracking, span the circumference.
        val last = ring.chars.last()
        assertTrue(last.degrees < 360f)
        assertTrue(ring.fit.trackingPx >= 0f)
        assertTrue(ring.fit.sizeSp in RingFits.SIZES_SP)
    }

    @Test
    fun `the centre stamp clears the band for every valence`() {
        Valence.entries.forEach { valence ->
            val (width, height) = PostmarkLayout.stampFrame(valence)
            val bottom = PostmarkLayout.STAMP_MIDDLE * PostmarkLayout.UNIT + height / 2f
            assertTrue("$valence reaches the band", bottom <= PostmarkLayout.BAND_TOP * PostmarkLayout.UNIT)
            assertTrue("$valence is wider than the share", width <= PostmarkLayout.STAMP_WIDTH * PostmarkLayout.UNIT + 0.001f)
            // And sits inside the inner ring on its widest line.
            assertTrue(PostmarkLayout.chord(PostmarkLayout.STAMP_MIDDLE * PostmarkLayout.UNIT + height / 2f) >= width)
        }
    }
}
