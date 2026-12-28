package app.pbbls.android.features.path

import app.pbbls.android.core.model.EmotionRef
import app.pbbls.android.testing.UiFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The moment a press hands the page it opens: kept in memory, once, for its own id, and only a pebble's. */
class PathSeedsTest {
    private val seeds = PathSeeds()

    @Test
    fun `a pressed pebble is read once by its id`() {
        val moment = UiFixtures.pathMoment(id = "m-1")
        seeds.put(moment)

        assertEquals(moment, seeds.take("m-1"))
        assertNull("read once", seeds.take("m-1"))
    }

    @Test
    fun `the seeded detail keeps the second emotion`() {
        val second = EmotionRef(id = "e-2", slug = "disgusted", name = "Disgust")
        val moment = UiFixtures.pathMoment(id = "m-1", pebble = UiFixtures.pathPebble().copy(secondaryEmotion = second))

        assertEquals(second, moment.toSeedDetail()?.pebble?.secondaryEmotion)
    }

    @Test
    fun `another moment's page leaves the seed for its own`() {
        val moment = UiFixtures.pathMoment(id = "m-1")
        seeds.put(moment)

        assertNull(seeds.take("m-2"))
        assertEquals(moment, seeds.take("m-1"))
    }

    @Test
    fun `the last press wins`() {
        seeds.put(UiFixtures.pathMoment(id = "m-1"))
        val second = UiFixtures.pathMoment(id = "m-2")
        seeds.put(second)

        assertNull(seeds.take("m-1"))
        assertEquals(second, seeds.take("m-2"))
    }

    @Test
    fun `a moment with no pebble is a seed too, its page draws its object`() {
        val bare = UiFixtures.pathMoment(id = "m-1", pebble = null)
        seeds.put(bare)

        assertEquals(bare, seeds.take("m-1"))
    }

    @Test
    fun `a pebble with no emotion is no seed, and forgets the one before`() {
        seeds.put(UiFixtures.pathMoment(id = "m-1"))
        seeds.put(UiFixtures.pathMoment(id = "m-2", pebble = UiFixtures.pathPebble().copy(emotion = null)))

        assertNull(seeds.take("m-1"))
        assertNull(seeds.take("m-2"))
    }

    @Test
    fun `pressing the moment already open leaves no seed behind`() {
        seeds.opened("m-1")

        seeds.put(UiFixtures.pathMoment(id = "m-1"))

        assertNull(seeds.take("m-1"))
    }

    @Test
    fun `a page that opens takes the seed of the press it answers, and no later one`() {
        seeds.put(UiFixtures.pathMoment(id = "m-1"))
        seeds.opened("m-1")

        // Opened without taking: the press's seed is dropped with it.
        assertNull(seeds.take("m-1"))
    }

    @Test
    fun `a closed page leaves its moment free to be seeded again`() {
        seeds.opened("m-1")
        seeds.closed("m-1")
        val moment = UiFixtures.pathMoment(id = "m-1")

        seeds.put(moment)

        assertEquals(moment, seeds.take("m-1"))
    }

    @Test
    fun `two pages of one moment keep it taken until both are gone`() {
        seeds.opened("m-1")
        seeds.opened("m-1")
        seeds.closed("m-1")

        seeds.put(UiFixtures.pathMoment(id = "m-1"))
        assertNull("one page is still open", seeds.take("m-1"))

        seeds.closed("m-1")
        val moment = UiFixtures.pathMoment(id = "m-1")
        seeds.put(moment)
        assertEquals(moment, seeds.take("m-1"))
    }
}
