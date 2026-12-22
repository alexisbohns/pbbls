package app.pbbls.android.features.path.objects.instant

import android.app.Application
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
import kotlin.math.abs

/** Port of iOS `InstantObjectTests`: an instant is a photo, or no instant; its shape is the photo window over the margin. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class InstantObjectTest {
    private fun near(
        expected: Float,
        actual: Float,
    ) = assertTrue("expected $expected, got $actual", abs(expected - actual) < 0.0005f)

    @Test
    fun `needs a photo and nothing else`() {
        assertEquals(MomentObjectNeeds(PhotoNeed.REQUIRED, words = false, voice = false), InstantObject.spec.needs)
        assertEquals("instant", InstantObject.spec.slug)
        assertFalse(InstantObject.spec.needs.metBy(ObjectFixtures.noPhotoWords()))
        assertFalse(InstantObject.spec.needs.metBy(ObjectFixtures.noPhotoVoice()))
        assertTrue(InstantObject.spec.needs.metBy(ObjectFixtures.photo(Photo.SQUARE)))
    }

    @Test
    fun `draws paper's grain, and only that`() {
        assertEquals(setOf(ObjectGrain.PAPER), InstantObject.spec.grains)
    }

    @Test
    fun `the aspect follows the photo's ratio`() {
        near(100f / 121f, InstantLayout.aspect(1f))
        near(100f / (33f + 88f / 1.5f), InstantLayout.aspect(1.5f))
        near(100f / 165f, InstantLayout.aspect(2f / 3f))
        val snapshot = ObjectFixtures.photo(Photo.LANDSCAPE)
        assertEquals(InstantLayout.aspect(snapshot.photoRatio), InstantObject.aspect(snapshot), 0f)
    }

    @Test
    fun `a panorama or a screenshot is cropped to 2 to 1 or 1 to 2`() {
        assertEquals(InstantLayout.aspect(2f), InstantLayout.aspect(4f), 0f)
        assertEquals(InstantLayout.aspect(0.5f), InstantLayout.aspect(0.2f), 0f)
    }

    @Test
    fun `a photo still probing is drawn square`() {
        assertEquals(InstantLayout.aspect(1f), InstantLayout.aspect(null), 0f)
    }

    @Test
    fun `the window is as tall as its ratio says, in units`() {
        near(88f, InstantLayout.windowHeight(1f))
        near(88f / 1.5f, InstantLayout.windowHeight(1.5f))
        near(176f, InstantLayout.windowHeight(0.1f))
    }

    @Test
    fun `a moment without a photo reads as the proposal, telegram for its words`() {
        val words = MomentObjects.resolve(InstantObject.spec.slug, ObjectFixtures.noPhotoWords())
        assertSame(MomentObjects.TELEGRAM, words)
        val photo = MomentObjects.resolve(InstantObject.spec.slug, ObjectFixtures.photo(Photo.PORTRAIT))
        assertSame(InstantObject.spec, photo)
    }

    @Test
    fun `registered`() {
        assertSame(InstantObject, MomentObjectDrawings.of(MomentObjects.INSTANT))
    }

    @Test
    fun `the date stamp - abbreviated weekday, day, month, year, then the time`() {
        val at = OffsetDateTime.parse("2026-07-11T22:40:00+02:00").toInstant()
        assertEquals("sam. 11 juil. 2026 · 22:40", InstantLayout.dateLine(at, ZoneId.of("Europe/Paris"), Locale.FRENCH))
    }

    @Test
    fun `the people column names four, as the print always does`() {
        assertEquals(4, InstantLayout.NAMED_IN_FULL)
    }
}
