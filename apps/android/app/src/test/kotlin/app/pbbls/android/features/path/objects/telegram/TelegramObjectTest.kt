package app.pbbls.android.features.path.objects.telegram

import android.app.Application
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.ObjectFixtures.Photo
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.logic.MomentObjectNeeds
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import app.pbbls.android.features.path.objects.logic.PhotoNeed
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.Locale

/** Port of iOS `TelegramStripsTests` (the model's half): a telegram is words and no photo, or no telegram; its form never grows. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class TelegramObjectTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun resources(locale: Locale) =
        context
            .createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) })
            .resources

    @Test
    fun `needs words and no photo`() {
        assertEquals("telegram", TelegramObject.spec.slug)
        assertEquals(MomentObjectNeeds(PhotoNeed.FORBIDDEN, words = true, voice = false), TelegramObject.spec.needs)
        assertTrue(TelegramObject.spec.needs.metBy(ObjectFixtures.noPhotoWords()))
        assertFalse(TelegramObject.spec.needs.metBy(ObjectFixtures.noPhotoVoice()))
        assertFalse(TelegramObject.spec.needs.metBy(ObjectFixtures.longest))
        assertFalse(TelegramObject.spec.needs.metBy(ObjectFixtures.longest(photo = null).copy(excerpt = null)))
        assertFalse(TelegramObject.spec.needs.metBy(ObjectFixtures.photo(Photo.SQUARE)))
        assertSame(MomentObjects.TELEGRAM, MomentObjects.resolve("telegram", ObjectFixtures.noPhotoWords()))
    }

    @Test
    fun `draws the fibre's grain, and only that`() {
        assertEquals(setOf(ObjectGrain.FIBRE), TelegramObject.spec.grains)
    }

    @Test
    fun `the form does not grow with the message`() {
        assertEquals(1.36f, TelegramObject.aspect(ObjectFixtures.noPhotoWords()), 0f)
        assertEquals(1.36f, TelegramObject.aspect(ObjectFixtures.longest(photo = null)), 0f)
        assertEquals(1.36f, TelegramObject.FORM_ASPECT, 0f)
        assertEquals(3, TelegramObject.NAMED_IN_FULL)
    }

    @Test
    fun `the form's printed words are in the catalog, en and fr`() {
        val en = TelegramObject.printedWords(resources(Locale.US), Locale.US)
        assertEquals(TelegramWords("TELEGRAM", "WORDS", "FILED ON", "AT", "TO"), en)
        val fr = TelegramObject.printedWords(resources(Locale.FRANCE), Locale.FRANCE)
        assertEquals(TelegramWords("TÉLÉGRAMME", "MOTS", "DÉPOSÉ LE", "À", "DESTINATAIRE"), fr)
        assertEquals("Télégramme", resources(Locale.FRANCE).getString(TelegramObject.spec.displayName))
        assertEquals("Telegram", resources(Locale.US).getString(TelegramObject.spec.displayName))
    }

    @Test
    fun `the grid's date and time are the date locale's`() {
        val at = OffsetDateTime.parse("2026-07-11T22:40:00+02:00").toInstant()
        val paris = ZoneId.of("Europe/Paris")
        assertEquals("11/07/2026" to "22:40", TelegramObject.filed(at, paris, Locale.FRANCE))
        assertEquals("07/11/2026" to "10:40\u202FPM", TelegramObject.filed(at, paris, Locale.US))
        assertEquals("07/11/2026" to "10:40\u202FPM", TelegramObject.filed(at, paris, Locale.ENGLISH))
    }

    @Test
    fun `registered`() {
        assertSame(TelegramObject, MomentObjectDrawings.of(MomentObjects.TELEGRAM))
    }

    @Test
    fun `the strips of the longest message keep inside their tape, at a real measure`() {
        val message = TelegramStrips.message(null, ObjectFixtures.longest(photo = null).excerpt, Locale.US)
        // A fixed measure of 2.2 units a character, at one pixel a unit: the room is the strip's width less its tape.
        val lines = TelegramLayout.strips(message, 1f) { it.length * 2.2f }
        assertEquals(4, lines.size)
        val rooms = TelegramLayout.stripRoom()
        for ((line, room) in lines.zip(rooms)) assertTrue("$line is wider than $room", line.length * 2.2f <= room)
    }

    @Test
    fun `the strips are narrower on lines three and four, which leave the postmark its corner`() {
        assertEquals(listOf(80.4f, 80.4f, 54.4f, 54.4f), TelegramLayout.stripRoom().map { Math.round(it * 10f) / 10f })
    }

    @Test
    fun `a message is cut once, and remembered by everything the measure reads`() {
        TelegramLayout.forgetStrips()
        var measured = 0
        val measure: (String) -> Float = {
            measured += 1
            it.length * 2.2f
        }
        val message = "THREE TWELVE AND STILL AWAKE STOP I COUNTED MY BREATHS"
        val first = TelegramLayout.strips(message, 3f, "a", measure)
        val calls = measured
        assertTrue("the first cut measures", calls > 0)
        assertEquals(first, TelegramLayout.strips(message, 3f, "a", measure))
        assertEquals("a second cut of the same message measures nothing", calls, measured)
        // Another size, another reading, another message: each is its own entry.
        TelegramLayout.strips(message, 4f, "a", measure)
        TelegramLayout.strips(message, 3f, "b", measure)
        TelegramLayout.strips("OTHER", 3f, "a", measure)
        assertEquals(4, TelegramLayout.memoCount)
        assertTrue(measured > calls)
    }

    @Test
    fun `the memo is cleared whole at 64 entries`() {
        TelegramLayout.forgetStrips()
        repeat(64) { TelegramLayout.strips("MESSAGE $it", 3f) { 1f } }
        assertEquals(64, TelegramLayout.memoCount)
        TelegramLayout.strips("ONE MORE", 3f) { 1f }
        assertEquals(1, TelegramLayout.memoCount)
    }

    @Test
    fun `the shadows' room covers what the board casts`() {
        val room =
            app.pbbls.android.features.path.objects.forms.ObjectShadowLayer
                .room(TelegramLayout.SHADOWS, 3f)
        assertTrue(room.bottom > 0f && room.leading > 0f && room.trailing > 0f)
    }
}
