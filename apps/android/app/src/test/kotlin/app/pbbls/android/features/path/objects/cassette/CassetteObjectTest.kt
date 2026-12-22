package app.pbbls.android.features.path.objects.cassette

import android.app.Application
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.ObjectFixtures.Photo
import app.pbbls.android.features.path.objects.MomentObjectDrawings
import app.pbbls.android.features.path.objects.forms.ObjectWords
import app.pbbls.android.features.path.objects.logic.MomentObjectNeeds
import app.pbbls.android.features.path.objects.logic.MomentObjects
import app.pbbls.android.features.path.objects.logic.ObjectGrain
import app.pbbls.android.features.path.objects.logic.PhotoNeed
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Port of iOS `CassetteObjectTests` (the model's half): a compact cassette for a moment with a voice and no photo, a fixed
 * shape whatever the moment.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class CassetteObjectTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun resources(locale: Locale) =
        context
            .createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) })
            .resources

    @Test
    fun `needs a voice and no photo`() {
        assertEquals(MomentObjectNeeds(PhotoNeed.FORBIDDEN, words = false, voice = true), CassetteObject.spec.needs)
        assertEquals("cassette", CassetteObject.spec.slug)
        val needs = CassetteObject.spec.needs
        assertTrue(needs.metBy(ObjectFixtures.noPhotoVoice()))
        assertTrue(needs.metBy(ObjectFixtures.voice(1, "Call", souls = 3)))
        assertFalse(needs.metBy(ObjectFixtures.voice(2, "Call", photo = Photo.SQUARE)))
        assertFalse(needs.metBy(ObjectFixtures.noPhotoWords()))
        assertFalse(needs.metBy(ObjectFixtures.photo(Photo.LANDSCAPE)))
    }

    @Test
    fun `draws the shell's plastic and the label's paper`() {
        assertEquals(setOf(ObjectGrain.PLASTIC, ObjectGrain.PAPER), CassetteObject.spec.grains)
    }

    @Test
    fun `the emotion is not printed twice - an untitled cassette's title is already its name`() {
        val resources = resources(Locale.ENGLISH)
        val untitled = ObjectFixtures.voice(6, "  ", souls = 1)
        val emotion = checkNotNull(untitled.emotion)
        assertEquals(ObjectWords.emotionName(emotion, resources), ObjectWords.title(untitled, resources, Locale.ENGLISH))
        assertNull(CassetteObject.stampEmotion(untitled, resources))
        val titled = ObjectFixtures.voice(7, "Call", souls = 1)
        assertEquals(ObjectWords.emotionName(checkNotNull(titled.emotion), resources), CassetteObject.stampEmotion(titled, resources))
        assertNotNull(CassetteObject.stampEmotion(titled, resources))
    }

    @Test
    fun `the emotion is the language's, en and fr`() {
        val titled = ObjectFixtures.voice(7, "Call", souls = 1)
        assertEquals("Sadness", CassetteObject.stampEmotion(titled, resources(Locale.ENGLISH)))
        assertEquals("Tristesse", CassetteObject.stampEmotion(titled, resources(Locale.FRENCH)))
    }

    @Test
    fun `the aspect is a compact cassette's, for every moment`() {
        val fixtures =
            listOf(
                ObjectFixtures.noPhotoVoice(),
                ObjectFixtures.noPhotoWords(),
                ObjectFixtures.longest,
                ObjectFixtures.longest(photo = null),
                ObjectFixtures.noGlyph,
                ObjectFixtures.emojiTitle,
                ObjectFixtures.voice(3, null, souls = 8),
            ) + Photo.entries.map { ObjectFixtures.photo(it) }
        for (snapshot in fixtures) assertEquals(1.58f, CassetteObject.aspect(snapshot), 0f)
    }

    @Test
    fun `a voice with a photo reads as the proposal, instant`() {
        val withPhoto = MomentObjects.resolve("cassette", ObjectFixtures.voice(4, "Call", photo = Photo.PORTRAIT))
        assertSame(MomentObjects.INSTANT, withPhoto)
        assertSame(MomentObjects.CASSETTE, MomentObjects.resolve("cassette", ObjectFixtures.noPhotoVoice()))
    }

    @Test
    fun `registered`() {
        assertSame(CassetteObject, MomentObjectDrawings.of(MomentObjects.CASSETTE))
        assertTrue(MomentObjects.all.contains(MomentObjects.CASSETTE))
    }
}
