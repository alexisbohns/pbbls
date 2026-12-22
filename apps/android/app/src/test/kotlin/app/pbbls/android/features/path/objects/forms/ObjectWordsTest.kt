package app.pbbls.android.features.path.objects.forms

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** The title every model writes the same way (iOS `titleFallsBack`). */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "en", sdk = [PIXEL_TEST_SDK])
class ObjectWordsTest {
    private val resources = ApplicationProvider.getApplicationContext<Application>().resources

    private fun title(
        name: String?,
        emotion: Boolean = true,
    ) = ObjectWords.title(ObjectSpeechFixtures.snapshot(name = name, emotion = emotion), resources, Locale.ENGLISH)

    @Test
    fun `the name is trimmed`() {
        assertEquals("Le toit", title("  Le toit \n"))
    }

    @Test
    fun `a blank name falls back to the emotion's name`() {
        assertEquals("Joy", title("   "))
    }

    @Test
    fun `no name and no emotion is untitled, capitalised`() {
        assertEquals("Untitled", title(null, emotion = false))
    }

    @Test
    fun `a known emotion reads its catalog name`() {
        val snapshot = ObjectSpeechFixtures.snapshot(name = null, slug = "calm")
        assertEquals("Calm", ObjectWords.title(snapshot, resources, Locale.ENGLISH))
    }

    @Test
    fun `isTitled is a name that is not only whitespace`() {
        assertTrue(ObjectWords.isTitled(ObjectSpeechFixtures.snapshot("Le toit")))
        assertFalse(ObjectWords.isTitled(ObjectSpeechFixtures.snapshot(" \n")))
        assertFalse(ObjectWords.isTitled(ObjectSpeechFixtures.snapshot(null)))
        assertNull(ObjectWords.trimmedName(ObjectSpeechFixtures.snapshot("   ")))
    }

    @Test
    fun `the last two words of a title are bound when they are short together`() {
        assertEquals("Forest walk, all of\u00A0us", ObjectWords.bindingTail("Forest walk, all of us"))
        assertEquals("Said no to the extra\u00A0project", ObjectWords.bindingTail("Said no to the extra project"))
    }

    @Test
    fun `long tails, short titles and bound titles are left alone`() {
        // "extraordinary achievement": 25 characters together.
        assertEquals("We reached the extraordinary achievement", ObjectWords.bindingTail("We reached the extraordinary achievement"))
        assertEquals("Mara on", ObjectWords.bindingTail("Mara on"))
        assertEquals("Joy", ObjectWords.bindingTail("Joy"))
        assertEquals("", ObjectWords.bindingTail(""))
        assertEquals("a b\u00A0c", ObjectWords.bindingTail("a b\u00A0c"))
    }

    @Test
    fun `binding never changes the words, only a space`() {
        val title = "Dinner at the old harbour with everyone"
        assertEquals(title, ObjectWords.bindingTail(title).replace('\u00A0', ' '))
    }

    @Test
    fun `a double space does not leave the last word alone and indented`() {
        assertEquals("Forest walk, all of\u00A0us", ObjectWords.bindingTail("Forest walk, all of  us"))
        assertEquals("Forest walk, all of\u00A0us", ObjectWords.bindingTail("Forest  walk,   all of us"))
    }
}
