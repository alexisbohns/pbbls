package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** The same label in French: its own date and time, its own fold, its own emotion. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "fr", sdk = [PIXEL_TEST_SDK])
class ObjectSpeechFrenchTest {
    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    private fun label(
        souls: Int,
        slug: String = "test-joy",
    ) = ObjectSpeech.label(
        modelName = "Instant print",
        snapshot = ObjectSpeechFixtures.snapshot(name = "Le toit", souls = souls, slug = slug),
        soulNames = emptyMap(),
        soulOrder = emptyList(),
        resources = resources,
        locale = Locale.FRENCH,
        carries = false,
        namedInFull = 3,
        dateLocale = Locale.FRANCE,
        zone = ObjectSpeechFixtures.paris,
    )

    @Test
    fun `French reads its own date, time and fold`() {
        val label = label(souls = 8)
        assertTrue(label, label.contains("dimanche 12 juillet 2026 à 22:40."))
        assertTrue(label, label.contains("Avec Ana, Elio & six autres."))
    }

    @Test
    fun `the full sentence`() {
        assertEquals(
            "Instant print. Le toit. dimanche 12 juillet 2026 à 22:40. Avec Ana, Elio & six autres. Joy.",
            label(souls = 8),
        )
    }

    @Test
    fun `the emotion reads its catalog name in the label's language`() {
        assertTrue(label(souls = 0, slug = "calm").endsWith(" Calme."))
    }
}
