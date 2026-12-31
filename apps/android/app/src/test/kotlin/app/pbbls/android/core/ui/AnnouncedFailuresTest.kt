package app.pbbls.android.core.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import app.pbbls.android.testing.PIXEL_TEST_SDK
import app.pbbls.android.testing.PageWindow
import app.pbbls.android.testing.afterAnnouncement
import app.pbbls.android.testing.announced
import app.pbbls.android.testing.liveTexts
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class AnnouncedFailuresTest {
    @get:Rule
    val compose = createComposeRule()

    private var photo by mutableStateOf<Failure?>(null)
    private var save by mutableStateOf<Failure?>(null)
    private var isCovered by mutableStateOf(false)
    private var isBehind by mutableStateOf(false)

    private fun show() = compose.setContent { PageWindow(isFocused = !isBehind) { AnnouncedFailures(photo, save, isCovered = isCovered) } }

    @Test
    fun `a failure is said after the page is there, once`() {
        photo = Failure("No photo.")
        show()
        compose.waitForIdle()
        assertEquals("it comes empty, then changes", emptyList<String>(), compose.liveTexts())
        assertEquals(listOf("No photo."), compose.announced())
        compose.afterAnnouncement()
        assertEquals(emptyList<String>(), compose.liveTexts())
        assertEquals(emptyList<String>(), compose.announced())
    }

    @Test
    fun `the same failure again is said again`() {
        save = Failure("No answer.", times = 1)
        show()
        compose.announced()
        save = Failure("No answer.", times = 2)
        compose.waitForIdle()
        assertEquals("it empties first, or nothing changes", emptyList<String>(), compose.liveTexts())
        assertEquals(listOf("No answer."), compose.announced())
    }

    @Test
    fun `one that went and came back is said again`() {
        photo = Failure("No photo.")
        show()
        compose.announced()
        photo = null
        assertEquals(emptyList<String>(), compose.announced())
        photo = Failure("No photo.")
        assertEquals(listOf("No photo."), compose.announced())
    }

    @Test
    fun `a second failure is said without the first, and two at once together`() {
        photo = Failure("No photo.")
        show()
        compose.announced()
        compose.afterAnnouncement()
        save = Failure("No answer.")
        assertEquals(listOf("No answer."), compose.announced())
        compose.afterAnnouncement()
        photo = Failure("No photo.", times = 1)
        save = Failure("No answer.", times = 1)
        assertEquals(listOf("No photo. No answer."), compose.announced())
    }

    @Test
    fun `what a question over the page says is not said here, then or after`() {
        isCovered = true
        save = Failure("No answer.")
        show()
        assertEquals(emptyList<String>(), compose.announced())
        isCovered = false
        assertEquals(emptyList<String>(), compose.announced())
        save = Failure("No answer.", times = 1)
        assertEquals(listOf("No answer."), compose.announced())
    }

    @Test
    fun `a page made again does not repeat what was heard`() {
        photo = Failure("No photo.")
        val again = StateRestorationTester(compose)
        again.setContent { AnnouncedFailures(photo, save) }
        assertEquals(listOf("No photo."), compose.announced())
        compose.afterAnnouncement()
        again.emulateSavedInstanceStateRestore()
        assertEquals(emptyList<String>(), compose.announced())
    }

    @Test
    fun `what comes behind another window is said once that window is gone`() {
        isBehind = true
        show()
        compose.announced()
        photo = Failure("No photo.")
        assertEquals(emptyList<String>(), compose.announced())
        isBehind = false
        assertEquals(listOf("No photo."), compose.announced())
        compose.afterAnnouncement()
        isBehind = true
        compose.announced()
        isBehind = false
        assertEquals("heard once", emptyList<String>(), compose.announced())
    }

    @Test
    fun `what the sheet itself says is not said here, then or after`() {
        isBehind = true
        save = Failure("No voice.", isSaidOver = true)
        photo = Failure("No photo.")
        show()
        assertEquals(emptyList<String>(), compose.announced())
        save = Failure("No voice.")
        isBehind = false
        assertEquals(listOf("No photo."), compose.announced())
        compose.afterAnnouncement()
        save = Failure("No voice.", times = 1)
        assertEquals("another one", listOf("No voice."), compose.announced())
    }
}
