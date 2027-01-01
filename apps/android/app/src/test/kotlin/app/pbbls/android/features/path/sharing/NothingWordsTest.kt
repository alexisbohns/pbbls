package app.pbbls.android.features.path.sharing

import android.app.Application
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.core.model.MomentAudience.CONNECTIONS
import app.pbbls.android.core.model.MomentAudience.PEOPLE
import app.pbbls.android.core.model.MomentAudience.PUBLIC
import app.pbbls.android.testing.connection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** Every case of `apps/web/lib/sharing/nothing-words.test.ts`, and the words themselves over the real `strings.xml`. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class NothingWordsTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun resources(locale: Locale) =
        context
            .createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) })
            .resources

    private val connections = listOf(connection("a", "Léa"), connection("b", "Tom"))
    private val lea = Pick(PEOPLE, listOf("a"))

    /** A voice alone, for Léa. */
    private val voice = SharingChoiceState(hasVoice = true, connections = connections, pick = lea)

    private fun SharingChoiceState.nothing() = nothingWords(this, saveWords(pick, faceNames(pick.people, connections.orEmpty(), "Someone")))

    private fun SharingChoiceState.seenBy(nameOnly: Boolean) =
        voiceSeenBy(this, saveWords(pick, faceNames(pick.people, connections.orEmpty(), "Someone")), nameOnly)

    private fun photo(answer: Boolean?) = PhotoAnswer(usual = PhotoAnswer.Usual.Known(null), picked = answer)

    @Test
    fun `a voice alone names the one person who will not hear it`() {
        assertEquals(NothingWords.UnheardOne("Léa"), voice.nothing())
    }

    @Test
    fun `two people or more, connections and a link read as nobody`() {
        assertEquals(NothingWords.Unheard, voice.copy(pick = Pick(PEOPLE, listOf("a", "b"))).nothing())
        assertEquals(NothingWords.Unheard, voice.copy(pick = Pick(CONNECTIONS, emptyList())).nothing())
        assertEquals(NothingWords.Unheard, voice.copy(pick = Pick(PUBLIC, emptyList())).nothing())
    }

    @Test
    fun `a photo kept private leaves the voice unheard, and an open question says nothing yet`() {
        assertEquals(NothingWords.UnheardOne("Léa"), voice.copy(hasPhoto = true, photo = photo(false)).nothing())
        assertNull(voice.copy(hasPhoto = true, photo = photo(null)).nothing())
    }

    @Test
    fun `without a voice the moment itself is empty`() {
        assertEquals(NothingWords.Empty, voice.copy(hasVoice = false).nothing())
        assertEquals(NothingWords.EmptyPhoto, voice.copy(hasVoice = false, hasPhoto = true, photo = photo(false)).nothing())
    }

    @Test
    fun `with a name or words, or at Me, there is nothing to say`() {
        assertNull(voice.copy(hasText = true).nothing())
        assertNull(voice.copy(pick = Pick.ME).nothing())
    }

    @Test
    fun `a voice with a name alone says what one person will see`() {
        val named = voice.copy(hasText = true)
        assertEquals("Léa", named.seenBy(nameOnly = true))
        assertNull(named.seenBy(nameOnly = false))
        assertNull(named.copy(hasPhoto = true).seenBy(nameOnly = true))
        assertNull(named.copy(hasVoice = false).seenBy(nameOnly = true))
        assertNull(named.copy(pick = Pick(PUBLIC, emptyList())).seenBy(nameOnly = true))
    }

    @Test
    fun `the reasons read as on the web`() {
        val every = listOf(NothingWords.UnheardOne("Léa"), NothingWords.Unheard)
        assertEquals(
            listOf(
                "Léa won't hear your voice. Without a name or words, there would be nothing to see.",
                "Nobody will hear your voice. Without a name or words, there would be nothing to see.",
            ),
            every.map { it.text(resources(Locale.ENGLISH)) },
        )
        assertEquals(
            listOf(
                "Léa n'entendra pas ta voix. Sans nom ni mots, il n'y aurait rien à voir.",
                "Personne n'entendra ta voix. Sans nom ni mots, il n'y aurait rien à voir.",
            ),
            every.map { it.text(resources(Locale.FRENCH)) },
        )
    }

    @Test
    fun `a moment kept and not shown yet says to whom`() {
        val every =
            listOf(
                SaveWords.One("Léa"),
                SaveWords.Two("Léa", "Tom"),
                SaveWords.Many(1),
                SaveWords.Many(8),
                SaveWords.Connections,
                SaveWords.Public,
                SaveWords.Me,
            )
        assertEquals(
            listOf(
                "Kept for you. Léa can't see it yet",
                "Kept for you. Léa and Tom can't see it yet",
                "Kept for you. 1 person can't see it yet",
                "Kept for you. 8 people can't see it yet",
                "Kept for you. Your connections can't see it yet",
                "Kept for you. It isn't public yet",
                "Your moment is kept, for you only. Nobody you picked is still connected with you.",
            ),
            every.map { it.notYetText(resources(Locale.ENGLISH)) },
        )
        assertEquals(
            listOf(
                "Gardé pour toi. Léa ne le voit pas encore",
                "Gardé pour toi. Léa et Tom ne le voient pas encore",
                "Gardé pour toi. 1 personne ne le voit pas encore",
                "Gardé pour toi. 8 personnes ne le voient pas encore",
                "Gardé pour toi. Tes connexions ne le voient pas encore",
                "Gardé pour toi. Il n'est pas encore public",
                "Ton moment est gardé, pour toi seulement. Aucune personne choisie n'est plus en connexion avec toi.",
            ),
            every.map { it.notYetText(resources(Locale.FRENCH)) },
        )
    }
}
