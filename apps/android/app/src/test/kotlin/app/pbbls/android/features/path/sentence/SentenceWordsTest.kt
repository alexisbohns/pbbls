package app.pbbls.android.features.path.sentence

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.model.Domain
import app.pbbls.android.core.model.EmotionPalette
import app.pbbls.android.core.model.EmotionWithPalette
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** The answers' words, joined as each language joins a list (F27). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SentenceWordsTest {
    private fun words(language: String): SentenceWords {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val locale = Locale.forLanguageTag(language)
        val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return SentenceWords(context.createConfigurationContext(config).resources, locale)
    }

    private val palette = EmotionPalette.fromHex("#7B5E99FF", "#AE91CCFF", "#F2EFF5FF", "#7B5E991A", "#19131FFF", "#56426BFF")!!

    private fun emotion(
        slug: String,
        name: String,
    ) = EmotionWithPalette("e-$slug", slug, name, "🙂", "cat", "fear", "Fear", palette)

    @Test
    fun `each emotion keeps its own part, and the words between them are nobody's`() {
        val sad = emotion("sad", "Sad")
        val vertigo = emotion("vertigo", "Vertigo")
        val french = words("fr").emotionsForm(listOf(sad, vertigo))
        assertEquals(listOf(sad, null, vertigo), french.map { it.second })
        assertEquals(" et ", french[1].first)
        assertEquals("one this build does not know has its name", "Vertigo", french[2].first)
        assertEquals(" and ", words("en").emotionsForm(listOf(sad, vertigo))[1].first)
        assertEquals(listOf(vertigo), words("en").emotionsForm(listOf(vertigo)).map { it.second })
        assertEquals(emptyList<Any>(), words("en").emotionsForm(emptyList()))
    }

    @Test
    fun `the domains are one phrase`() {
        val rows = listOf("work", "family", "pets").map { Domain("d-$it", it, it.replaceFirstChar(Char::uppercase), "") }
        assertEquals("mon travail, ma famille et Pets", words("fr").domainsForm(rows))
    }
}
