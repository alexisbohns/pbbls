package app.pbbls.android

import android.content.ComponentCallbacks2
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeStonePictures
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Robolectric
import javax.inject.Inject

/** What the activity tells the stones' queue of the app's comings and goings. */
@HiltAndroidTest
class MainActivityStonesTest : AppUiTest() {
    @Inject lateinit var stones: FakeStonePictures

    @Test
    fun `no stone is drawn while the app is away`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertEquals(listOf(false), stones.pauses)

        activity.pause().stop()
        assertEquals(listOf(false, true), stones.pauses)

        activity.start().resume()
        assertEquals(listOf(false, true, false), stones.pauses)
        activity.close()
    }

    @Test
    fun `a rotation does not pause them`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()

        activity.recreate()

        assertEquals(emptyList<Boolean>(), stones.pauses.filter { it })
        activity.close()
    }

    @Test
    fun `memory is given back at the background levels only`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()

        activity.get().onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertEquals(0, stones.trimCount)

        activity.get().onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        assertEquals(1, stones.trimCount)
        activity.close()
    }
}
