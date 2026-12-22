package app.pbbls.android.features.path.objects

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import app.pbbls.android.ObjectFixtures
import app.pbbls.android.ObjectFixtures.Photo
import app.pbbls.android.features.path.objects.cassette.CassetteObject
import app.pbbls.android.features.path.objects.instant.InstantObject
import app.pbbls.android.features.path.objects.logic.MomentObjectSnapshot
import app.pbbls.android.features.path.objects.oldprint.OldPrintObject
import app.pbbls.android.features.path.objects.tag.TagObject
import app.pbbls.android.features.path.objects.telegram.TelegramObject
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The mark lands over twenty frames and the context changes with each. The people line reads the souls and nothing of
 * the landing, so none of the five models that print it may compose it again for a frame.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w390dp-h1200dp-xhdpi", sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ObjectPeopleLandingTest {
    @get:Rule
    val compose = createComposeRule()

    private fun extra(
        model: MomentObject,
        snapshot: MomentObjectSnapshot,
    ) = compose.extraPeopleCompositions(model, snapshot)

    @Test
    fun `the instant's people are not composed again by a landing`() =
        assertEquals(0, extra(InstantObject, ObjectFixtures.photo(Photo.LANDSCAPE)))

    @Test
    fun `the old print's people are not composed again by a landing`() =
        assertEquals(0, extra(OldPrintObject, ObjectFixtures.photo(Photo.LANDSCAPE)))

    @Test
    fun `the tag's people are not composed again by a landing`() = assertEquals(0, extra(TagObject, ObjectFixtures.photo(Photo.LANDSCAPE)))

    @Test
    fun `the telegram's people are not composed again by a landing`() =
        assertEquals(0, extra(TelegramObject, ObjectFixtures.words(1, "Rendez-vous dimanche", ObjectFixtures.NOTE, souls = 3)))

    @Test
    fun `the cassette's people are not composed again by a landing`() =
        assertEquals(0, extra(CassetteObject, ObjectFixtures.voice(5, "Sunday rehearsal", souls = 3)))
}
