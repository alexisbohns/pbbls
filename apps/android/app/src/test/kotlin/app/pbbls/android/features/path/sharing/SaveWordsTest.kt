package app.pbbls.android.features.path.sharing

import android.app.Application
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.model.MomentAudience
import app.pbbls.android.core.model.MomentAudience.CONNECTIONS
import app.pbbls.android.core.model.MomentAudience.PEOPLE
import app.pbbls.android.core.model.MomentAudience.PUBLIC
import app.pbbls.android.core.model.MomentAudience.SECRET
import app.pbbls.android.testing.connection
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** Every case of `apps/web/lib/sharing/save-words.test.ts`, and the words themselves over the real `strings.xml`. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SaveWordsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun resources(locale: Locale) =
        context
            .createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) })
            .resources

    private val en = resources(Locale.ENGLISH)
    private val fr = resources(Locale.FRENCH)

    private fun people(vararg ids: String) = Pick(PEOPLE, ids.toList())

    @Test
    fun `each level is named`() {
        assertEquals(SaveWords.Connections, saveWords(Pick(CONNECTIONS, emptyList()), emptyList()))
        assertEquals(SaveWords.Public, saveWords(Pick(PUBLIC, emptyList()), emptyList()))
    }

    @Test
    fun `it says Me for a moment nobody else sees`() {
        assertEquals(SaveWords.Me, saveWords(Pick(SECRET, emptyList()), emptyList()))
        assertEquals(SaveWords.Me, saveWords(people(), emptyList()))
    }

    @Test
    fun `one or two people are named, and counted from three`() {
        assertEquals(SaveWords.One("Léa"), saveWords(people("a"), listOf("Léa")))
        assertEquals(SaveWords.Two("Léa", "Tom"), saveWords(people("a", "b"), listOf("Léa", "Tom")))
        assertEquals(SaveWords.Many(3), saveWords(people("a", "b", "c"), listOf("Léa", "Tom", "Inès")))
    }

    @Test
    fun `people whose names are not all known are counted`() {
        assertEquals(SaveWords.Many(1), saveWords(people("a"), emptyList()))
        assertEquals(SaveWords.Many(2), saveWords(people("a", "b"), listOf("Léa")))
    }

    @Test
    fun `the button says what Keep or Show would do`() {
        assertEquals(ButtonWords(SaveVerb.KEEP, idle = false), buttonWords(SaveVerb.KEEP, SaveWords.Me, changed = false))
        assertEquals(ButtonWords(SaveVerb.SHOW, idle = false), buttonWords(SaveVerb.SHOW, SaveWords.One("Léa"), changed = true))
    }

    @Test
    fun `a kept moment left at Me has nothing to do`() {
        assertEquals(ButtonWords(SaveVerb.SHOW, idle = true), buttonWords(SaveVerb.SHOW, SaveWords.Me, changed = false))
    }

    @Test
    fun `a shared moment taken back to Me is kept for you`() {
        assertEquals(ButtonWords(SaveVerb.KEEP, idle = false), buttonWords(SaveVerb.SHOW, SaveWords.Me, changed = true))
    }

    private val everyWords =
        listOf(
            SaveWords.Me,
            SaveWords.One("Léa"),
            SaveWords.Two("Léa", "Tom"),
            SaveWords.Many(1),
            SaveWords.Many(8),
            SaveWords.Connections,
            SaveWords.Public,
        )

    @Test
    fun `Keep reads as on the web`() {
        assertEquals(
            listOf(
                "Keep for me",
                "Keep and show to Léa",
                "Keep and show to Léa and Tom",
                "Keep and show to 1 person",
                "Keep and show to 8 people",
                "Keep and show to my connections",
                "Keep and make public",
            ),
            everyWords.map { it.text(en, SaveVerb.KEEP) },
        )
        assertEquals(
            listOf(
                "Garder pour moi",
                "Garder et montrer à Léa",
                "Garder et montrer à Léa et Tom",
                "Garder et montrer à 1 personne",
                "Garder et montrer à 8 personnes",
                "Garder et montrer à mes connexions",
                "Garder et rendre public",
            ),
            everyWords.map { it.text(fr, SaveVerb.KEEP) },
        )
    }

    @Test
    fun `Show reads as on the web`() {
        assertEquals(
            listOf(
                "Show to…",
                "Show to Léa",
                "Show to Léa and Tom",
                "Show to 1 person",
                "Show to 8 people",
                "Show to my connections",
                "Make public",
            ),
            everyWords.map { it.text(en, SaveVerb.SHOW) },
        )
        assertEquals(
            listOf(
                "Montrer à…",
                "Montrer à Léa",
                "Montrer à Léa et Tom",
                "Montrer à 1 personne",
                "Montrer à 8 personnes",
                "Montrer à mes connexions",
                "Rendre public",
            ),
            everyWords.map { it.text(fr, SaveVerb.SHOW) },
        )
    }

    @Test
    fun `each face has its name under it`() {
        val connections = listOf(connection("lea", "Léa"), connection("tom", null))
        val faces =
            listOf(SECRET, CONNECTIONS, PUBLIC).map { level: MomentAudience -> Face.Level(level, on = false) } +
                listOf(Face.Person("lea", on = true), Face.Person("tom", on = false), Face.Stack(listOf("lea", "tom"), 2), Face.Other)
        assertEquals(
            listOf("Me", "Connections", "Public", "Léa", "Someone", "Léa, Someone +2", "Other"),
            faces.map { it.label(en, connections) },
        )
        assertEquals(
            listOf("Moi", "Connexions", "Public", "Léa", "Quelqu'un", "Léa, Quelqu'un +2", "Autre"),
            faces.map { it.label(fr, connections) },
        )
        // Someone picked while the names are unread has a place, never a guess.
        assertEquals("Someone", Face.Person("lea", on = true).label(en, emptyList()))
    }
}
