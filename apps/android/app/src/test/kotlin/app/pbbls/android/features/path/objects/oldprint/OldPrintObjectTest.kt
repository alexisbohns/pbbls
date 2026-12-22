package app.pbbls.android.features.path.objects.oldprint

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

/** Port of iOS `OldPrintObjectTests`: an old print is a photo, or no old print; its shape is the border, the frame and the photo over the margin. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class OldPrintObjectTest {
    private fun near(
        expected: Float,
        actual: Float,
    ) = assertTrue("expected $expected, got $actual", abs(expected - actual) < 0.0005f)

    @Test
    fun `needs a photo, and nothing else`() {
        assertEquals(MomentObjectNeeds(PhotoNeed.REQUIRED, words = false, voice = false), OldPrintObject.spec.needs)
        assertEquals("old-print", OldPrintObject.spec.slug)
        assertFalse(OldPrintObject.spec.needs.metBy(ObjectFixtures.noPhotoWords()))
        assertFalse(OldPrintObject.spec.needs.metBy(ObjectFixtures.noPhotoVoice()))
        assertTrue(OldPrintObject.spec.needs.metBy(ObjectFixtures.photo(Photo.SQUARE)))
    }

    @Test
    fun `draws paper's grain, and only that`() {
        assertEquals(setOf(ObjectGrain.PAPER), OldPrintObject.spec.grains)
    }

    @Test
    fun `the aspect follows the photo's ratio`() {
        near(100f / 116.7f, OldPrintLayout.aspect(1f))
        near(100f / 86.5f, OldPrintLayout.aspect(1.5f))
        near(100f / 162f, OldPrintLayout.aspect(2f / 3f))
        val snapshot = ObjectFixtures.photo(Photo.LANDSCAPE)
        assertEquals(OldPrintLayout.aspect(snapshot.photoRatio), OldPrintObject.aspect(snapshot), 0f)
    }

    @Test
    fun `a panorama or a screenshot is cropped to 2 to 1 or 1 to 2`() {
        assertEquals(OldPrintLayout.aspect(2f), OldPrintLayout.aspect(4f), 0f)
        assertEquals(OldPrintLayout.aspect(0.5f), OldPrintLayout.aspect(0.2f), 0f)
        assertEquals(OldPrintLayout.aspect(1f), OldPrintLayout.aspect(null), 0f)
    }

    @Test
    fun `the edge markings - the day either side, the date and the time between`() {
        val at = OffsetDateTime.parse("2026-08-03T19:05:00+02:00").toInstant()
        val paris = ZoneId.of("Europe/Paris")
        assertEquals(OldPrintLayout.Edge("▸ 3", "03/08/2026 · 19:05", "3A"), OldPrintLayout.edge(at, paris, Locale.FRENCH))
        assertEquals(
            OldPrintLayout.Edge("▸ 3", "08/03/2026 · 7:05\u202FPM", "3A"),
            OldPrintLayout.edge(at, paris, Locale.US),
        )
    }

    @Test
    fun `the day is the moment's own in the zone it was lived in`() {
        val at = OffsetDateTime.parse("2026-08-03T23:30:00+00:00").toInstant()
        assertEquals("▸ 4", OldPrintLayout.edge(at, ZoneId.of("Europe/Paris"), Locale.FRENCH).leading)
        assertEquals("▸ 3", OldPrintLayout.edge(at, ZoneId.of("UTC"), Locale.FRENCH).leading)
    }

    @Test
    fun `a moment without a photo reads as the proposal, telegram for its words`() {
        assertSame(MomentObjects.TELEGRAM, MomentObjects.resolve(OldPrintObject.spec.slug, ObjectFixtures.noPhotoWords()))
        assertSame(OldPrintObject.spec, MomentObjects.resolve(OldPrintObject.spec.slug, ObjectFixtures.photo(Photo.PORTRAIT)))
    }

    @Test
    fun `registered`() {
        assertSame(OldPrintObject, MomentObjectDrawings.of(MomentObjects.OLD_PRINT))
    }

    @Test
    fun `the photo is as wide as the frame leaves it, and the print names four people`() {
        near(90.6f, OldPrintLayout.PHOTO)
        assertEquals(4, OldPrintLayout.NAMED_IN_FULL)
        near(90.6f / 1.5f, OldPrintLayout.photoHeight(1.5f))
    }

    @Test
    fun `the film edge keeps its size while its runs and their gaps fit, and shrinks to 0 point 7 at most`() {
        assertEquals(1f, OldPrintLayout.edgeScale(listOf(30f, 100f, 30f), gap = 10f, room = 180f), 0f)
        assertEquals(1f, OldPrintLayout.edgeScale(listOf(30f, 100f, 30f), gap = 10f, room = 200f), 0f)
        // 180 of room for 200 used: set at 0.9.
        assertEquals(0.9f, OldPrintLayout.edgeScale(listOf(30f, 120f, 30f), gap = 10f, room = 180f), 0.0001f)
        // Past 0.7 it stops, and the runs truncate.
        assertEquals(0.7f, OldPrintLayout.edgeScale(listOf(100f, 400f, 100f), gap = 10f, room = 180f), 0f)
    }
}
