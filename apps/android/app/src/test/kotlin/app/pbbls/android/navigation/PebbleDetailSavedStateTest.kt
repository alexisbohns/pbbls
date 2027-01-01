package app.pbbls.android.navigation

import android.app.Application
import androidx.navigation3.runtime.serialization.NavKeySerializer
import androidx.savedstate.serialization.decodeFromSavedState
import androidx.savedstate.serialization.encodeToSavedState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A back stack saved before the face left [PebblesKey.PebbleDetail] is restored after process death
 * through `rememberNavBackStack`'s own serializer, from a bundle that still holds `face` and `request`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PebbleDetailSavedStateTest {
    @Test
    fun aDetailKeySavedWithAFaceStillRestores() {
        val saved = encodeToSavedState(NavKeySerializer<PebblesKey>(), PebblesKey.PebbleDetail("m1"))
        // The library's shape, asserted so that a change in it fails loudly rather than testing nothing.
        val value = saved.getBundle("value")
        assertNotNull(value)
        assertEquals("m1", value!!.getString("pebbleId"))
        // As phones hold it: the face was written as its Int ordinal, and 1 was the verso.
        value.putInt("face", 1)
        value.putInt("request", 3)

        assertEquals(PebblesKey.PebbleDetail("m1"), decodeFromSavedState(NavKeySerializer<PebblesKey>(), saved))
    }

    /** Before `isLanding` existed the bundle had no such entry. */
    @Test
    fun aDetailKeySavedBeforeLandingsStillRestores() {
        val saved = encodeToSavedState(NavKeySerializer<PebblesKey>(), PebblesKey.PebbleDetail("m1", isLanding = true))
        val value = saved.getBundle("value")!!
        assertTrue("the entry this test takes away", value.getBoolean("isLanding"))
        value.remove("isLanding")

        assertEquals(PebblesKey.PebbleDetail("m1"), decodeFromSavedState(NavKeySerializer<PebblesKey>(), saved))
    }
}
