package app.pbbls.android.features.path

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
    fun `a moment with no pebble is no seed`() {
        seeds.put(UiFixtures.pathMoment(id = "m-1", pebble = null))

        assertNull(seeds.take("m-1"))
    }

    @Test
    fun `a bare press forgets the one before`() {
        seeds.put(UiFixtures.pathMoment(id = "m-1"))
        seeds.put(UiFixtures.pathMoment(id = "m-2", pebble = null))

        assertNull(seeds.take("m-1"))
    }
}
