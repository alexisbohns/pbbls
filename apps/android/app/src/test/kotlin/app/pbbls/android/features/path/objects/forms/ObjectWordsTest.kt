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
}
