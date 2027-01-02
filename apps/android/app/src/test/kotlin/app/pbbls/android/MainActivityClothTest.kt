package app.pbbls.android

import android.content.ComponentCallbacks2
import app.pbbls.android.testing.AppUiTest
import app.pbbls.android.testing.FakeClothPictures
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Robolectric
import javax.inject.Inject

/** What the activity tells the cloth's queue of the app's comings and goings. */
@HiltAndroidTest
class MainActivityClothTest : AppUiTest() {
    @Inject lateinit var cloth: FakeClothPictures

    @Test
    fun `no cloth is drawn while the app is away`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()

        activity.pause().stop()
        activity.start().resume()

        assertEquals(listOf(false, true, false), cloth.pauses)
        activity.close()
    }

    @Test
    fun `a rotation does not pause it`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()

        activity.recreate()

        assertEquals(emptyList<Boolean>(), cloth.pauses.filter { it })
        activity.close()
    }

    @Test
    fun `memory is given back at the background levels only`() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup()

        activity.get().onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
        assertEquals(0, cloth.trimCount)

        activity.get().onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        assertEquals(1, cloth.trimCount)
        activity.close()
    }
}
