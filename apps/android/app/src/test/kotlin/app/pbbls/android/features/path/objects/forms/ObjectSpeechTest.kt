package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** A moment object's one TalkBack label: iOS `ObjectSpeechTests`, string for string. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en", sdk = [PIXEL_TEST_SDK])
class ObjectSpeechTest {
    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    private fun snapshot(
        name: String?,
        souls: Int = 2,
        excerpt: String? = null,
        emotion: Boolean = true,
        slug: String = "test-joy",
        soulNames: List<String> = ObjectSpeechFixtures.names,
    ) = ObjectSpeechFixtures.snapshot(name, souls, excerpt, emotion, slug, soulNames)

    private fun label(
        snapshot: MomentObjectSnapshot,
        carries: Boolean = false,
        soulNames: Map<String, String> = emptyMap(),
        soulOrder: List<String> = emptyList(),
    ) = ObjectSpeech.label(
        modelName = "Instant print",
        snapshot = snapshot,
        soulNames = soulNames,
        soulOrder = soulOrder,
        resources = resources,
        locale = Locale.ENGLISH,
        carries = carries,
        namedInFull = 3,
        dateLocale = Locale.UK,
        zone = ObjectSpeechFixtures.paris,
    )

    // Android's ICU for en-GB reads the same as iOS: "Sunday, 12 July 2026, 22:40".
    private val date = "Sunday, 12 July 2026, 22:40"

    @Test
    fun `the label reads model, title, date and time, people, emotion`() {
        assertEquals("Instant print. Le toit. $date. With Ana, Elio. Joy.", label(snapshot("Le toit")))
    }

    @Test
    fun `an untitled moment stands under its emotion, read once`() {
        assertEquals("Instant print. Joy. $date. With Ana, Elio.", label(snapshot(null)))
        assertEquals("Instant print. Untitled. $date. With Ana, Elio.", label(snapshot("", emotion = false)))
    }

    @Test
    fun `eight souls fold as the object prints them`() {
        assertEquals("Instant print. Le toit. $date. With Ana, Elio & six others. Joy.", label(snapshot("Le toit", souls = 8)))
    }

    @Test
    fun `a solitary pebble names nobody`() {
        val label = label(snapshot("Le toit", souls = 0))
        assertEquals("Instant print. Le toit. $date. Joy.", label)
        assertFalse(label.contains("With"))
    }

    @Test
    fun `the excerpt is read only when the model prints it`() {
        val snapshot = snapshot("Le toit!", excerpt = "The rails hummed all the way…")
        assertEquals("Instant print. Le toit! $date. With Ana, Elio. Joy.", label(snapshot, carries = false))
        assertEquals(
            "Instant print. Le toit! $date. With Ana, Elio. Joy. The rails hummed all the way…",
            label(snapshot, carries = true),
        )
    }

    @Test
    fun `the page's name wins over the snapshot's, as on the card`() {
        val snapshot = snapshot("Le toit")
        val ana = snapshot.soulIds.first()
        assertEquals("Instant print. Le toit. $date. With Anaïs, Elio. Joy.", label(snapshot, soulNames = mapOf(ana to "Anaïs")))
    }

    @Test
    fun `the persons order reorders the names`() {
        val snapshot = snapshot("Le toit")
        assertEquals("Instant print. Le toit. $date. With Elio, Ana. Joy.", label(snapshot, soulOrder = snapshot.soulIds.reversed()))
    }

    @Test
    fun `a soul with no name is left out, as the picture leaves it out`() {
        val snapshot = snapshot("Le toit", souls = 3, soulNames = listOf("Ana", " ", "Nour"))
        assertEquals("Instant print. Le toit. $date. With Ana, Nour. Joy.", label(snapshot))
    }

    @Test
    fun `a title ending in a colon closes with a period`() {
        assertEquals("Instant print. Le toit. $date. Joy.", label(snapshot("Le toit:", souls = 0)))
        assertTrue(label(snapshot("Le toit,", souls = 0)).startsWith("Instant print. Le toit. Sunday"))
    }

    @Test
    fun `a whitespace-only title is no title`() {
        assertEquals("Instant print. Joy. $date. With Ana, Elio.", label(snapshot("  \n ")))
        assertEquals("Instant print. Le toit. $date. Joy.", label(snapshot(" Le toit  ", souls = 0)))
    }

    @Test
    fun `a closing colon drops the space before it`() {
        assertEquals("Le toit.", ObjectSpeech.closed("Le toit :"))
        assertEquals("Le toit.", ObjectSpeech.closed("Le toit ;"))
        assertEquals("Le toit.", ObjectSpeech.closed("Le toit"))
        assertEquals("Le toit!", ObjectSpeech.closed("Le toit!"))
        assertEquals("Le toit…", ObjectSpeech.closed("Le toit…"))
        assertEquals("Le toit?", ObjectSpeech.closed("Le toit?"))
        assertEquals("", ObjectSpeech.closed(""))
    }

    @Test
    fun `the label is memoised by what it reads, and bounded`() {
        val snapshot = snapshot("Le toit")
        val first = label(snapshot)
        assertTrue(ObjectSpeech.memoCount >= 1)
        assertEquals(first, label(snapshot))
        // A renamed soul is a different sentence, not a stale one.
        val ana = snapshot.soulIds.first()
        assertNotEquals(first, label(snapshot, soulNames = mapOf(ana to "Anaïs")))
        assertEquals(first, label(snapshot, carries = true))
        for (index in 0 until ObjectSpeech.MEMO_LIMIT + 2) label(snapshot("Moment $index"))
        assertTrue(ObjectSpeech.memoCount <= ObjectSpeech.MEMO_LIMIT)
    }

    @Test
    fun `the emotion reads its catalog name`() {
        assertTrue(label(snapshot("Le toit", souls = 0, slug = "calm")).endsWith(" Calm."))
    }
}
