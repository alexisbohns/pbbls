package app.pbbls.android.features.path.objects

import app.pbbls.android.ObjectFixtures
import app.pbbls.android.ObjectFixtures.Photo
import app.pbbls.android.features.path.objects.logic.MomentObjects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The lab's moments are iOS's `ObjectReferenceFixtures`: same titles, same ids, the shapes each model's needs ask for. */
class ObjectFixturesTest {
    @Test
    fun `ids and the date are iOS's`() {
        assertEquals("00000000-0000-4000-f0b2-000000000001", ObjectFixtures.photo(Photo.PORTRAIT).momentId)
        assertEquals("00000000-0000-4000-f0b2-000000000003", ObjectFixtures.photo(Photo.LANDSCAPE).momentId)
        assertEquals("00000000-0000-4000-f0b2-000000000010", ObjectFixtures.noPhotoWords().momentId)
        assertEquals("00000000-0000-4000-f0b2-000000000011", ObjectFixtures.noPhotoVoice().momentId)
        assertEquals("00000000-0000-4000-f0b2-000000000021", ObjectFixtures.words(1, "T", "N").momentId)
        assertEquals("00000000-0000-4000-f0b2-000000000032", ObjectFixtures.voice(2, "T").momentId)
        // Saturday 11 July 2026, 22:40 in Paris.
        assertEquals(Instant.parse("2026-07-11T20:40:00Z"), ObjectFixtures.photo(Photo.SQUARE).happenedAt)
    }

    @Test
    fun `the three photos carry their titles, charges, emotions and people`() {
        val portrait = ObjectFixtures.photo(Photo.PORTRAIT)
        val square = ObjectFixtures.photo(Photo.SQUARE)
        val landscape = ObjectFixtures.photo(Photo.LANDSCAPE)
        assertEquals(
            listOf("Mara on the seawall", "The last evening", "Forest walk, all of us"),
            listOf(portrait, square, landscape).map {
                it.name
            },
        )
        assertEquals(listOf(0, -1, 1), listOf(portrait, square, landscape).map { it.positiveness })
        assertEquals(listOf("peaceful", "sad", "joyful"), listOf(portrait, square, landscape).map { it.emotion?.slug })
        assertEquals(listOf(1, 2, 4), listOf(portrait, square, landscape).map { it.souls.size })
        assertEquals(listOf(2f / 3, 1f, 1.5f), listOf(portrait, square, landscape).map { it.photoRatio })
        assertEquals(listOf("lab/portrait", "lab/square", "lab/landscape"), listOf(portrait, square, landscape).map { it.photoPath })
        assertTrue(listOf(portrait, square, landscape).all { it.glyph != null })
    }

    @Test
    fun `the unsealed twin keeps the moment and loses the pebble`() {
        val sealed = ObjectFixtures.photo(Photo.SQUARE)
        val bare = ObjectFixtures.photo(Photo.SQUARE, pebble = false)
        assertEquals(sealed.momentId, bare.momentId)
        assertTrue(sealed.hasPebble)
        assertTrue(!bare.hasPebble)
        assertNull(bare.emotion)
        assertTrue(bare.souls.isEmpty())
    }

    @Test
    fun `coverage is the three photos, then words, then a voice, in both states`() {
        for (pebble in listOf(true, false)) {
            val coverage = ObjectFixtures.coverage(pebble)
            assertEquals(5, coverage.size)
            assertEquals(listOf(true, true, true, false, false), coverage.map { it.hasPhoto })
            assertNotNull(coverage[3].excerpt)
            assertTrue(coverage[4].hasVoice)
        }
    }

    @Test
    fun `the longest case is a 120 character title, eight souls and a full excerpt`() {
        assertTrue(ObjectFixtures.LONG_TITLE.length in 100..120)
        assertEquals(ObjectFixtures.LONG_TITLE, ObjectFixtures.longest.name)
        assertEquals(8, ObjectFixtures.longest.souls.size)
        assertEquals(3, ObjectFixtures.longest.intensity)
        val full = requireNotNull(ObjectFixtures.longest(Photo.PORTRAIT).excerpt)
        assertTrue(full.codePointCount(0, full.length) <= 160)
        assertTrue(full.length > ObjectFixtures.NOTE.length)
        assertTrue(!ObjectFixtures.longest(photo = null).hasPhoto)
    }

    @Test
    fun `the picnic's souls come first, Mara before the neighbours`() {
        val names = ObjectFixtures.longest.souls.map { it.name }
        assertEquals(listOf("Mara", "Elio", "Nadia", "Jules", "Bruno"), names.take(5))
    }

    @Test
    fun `the emoji title and the stone without a glyph are what they say`() {
        assertEquals("🎉🎉🎉", ObjectFixtures.emojiTitle.name)
        assertNull(ObjectFixtures.noGlyph.glyph)
        assertEquals(1, ObjectFixtures.noGlyph.intensity)
    }

    @Test
    fun `every kind of moment meets the needs of the model made for it`() {
        assertTrue(MomentObjects.INSTANT.needs.metBy(ObjectFixtures.photo(Photo.PORTRAIT)))
        assertTrue(MomentObjects.TELEGRAM.needs.metBy(ObjectFixtures.noPhotoWords()))
        assertTrue(MomentObjects.CASSETTE.needs.metBy(ObjectFixtures.noPhotoVoice()))
        assertTrue(!MomentObjects.CASSETTE.needs.metBy(ObjectFixtures.voice(1, "T", photo = Photo.SQUARE)))
    }

    @Test
    fun `the context draws with the week's palette, souls and the lab's photos`() {
        val sealed = ObjectFixtures.context(ObjectFixtures.photo(Photo.LANDSCAPE))
        assertNotNull(sealed.palette)
        assertTrue(sealed.soulsById.isNotEmpty())
        assertNotNull(sealed.photos)
        assertNull(ObjectFixtures.context(ObjectFixtures.photo(Photo.LANDSCAPE, pebble = false)).palette)
        assertEquals(MomentObjectForm.OPENED, ObjectFixtures.context(ObjectFixtures.noGlyph, MomentObjectForm.OPENED).form)
    }
}
