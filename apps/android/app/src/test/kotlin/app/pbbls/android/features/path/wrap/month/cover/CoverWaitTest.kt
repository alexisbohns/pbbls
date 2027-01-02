package app.pbbls.android.features.path.wrap.month.cover

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import app.pbbls.android.core.common.cloth.ClothSand
import app.pbbls.android.core.common.cloth.RingPebble
import app.pbbls.android.core.data.cloth.ClothJob
import app.pbbls.android.core.data.cloth.ClothPicture
import app.pbbls.android.core.data.cloth.LocalClothPictures
import app.pbbls.android.core.data.stones.LocalStonePictures
import app.pbbls.android.features.path.wrap.intro.HapticsSpy
import app.pbbls.android.features.path.wrap.intro.IntroBeat
import app.pbbls.android.features.path.wrap.intro.IntroClock
import app.pbbls.android.features.path.wrap.intro.IntroHost
import app.pbbls.android.features.path.wrap.intro.IntroKey
import app.pbbls.android.features.path.wrap.intro.IntroLedger
import app.pbbls.android.features.path.wrap.intro.IntroSequence
import app.pbbls.android.testing.FakeClothPictures
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.YearMonth

/** The cover's opening (iOS `CoverWaitTests`): when it starts, and with which beats. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
class CoverWaitTest {
    @get:Rule
    val compose = createComposeRule()

    private val cloth = FakeClothPictures()
    private var told by mutableStateOf(0)
    private var isSeen by mutableStateOf(false)
    private var night by mutableStateOf(false)

    private fun sand(night: Boolean) = ClothJob(ClothSand(361.0, listOf(RingPebble(1, 2))), 2f, night)

    /** A cover whose sand is asked for, waiting for [expected] stones of which none comes. */
    private fun wait(expected: Int) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalClothPictures provides cloth, LocalStonePictures provides FakeStonePictures()) {
                // As the card does: composed only while it waits.
                if (told == 0) CoverWait(listOf(sand(night)), emptyList(), expected, isSeen, onReady = { told++ })
            }
        }
    }

    private fun pass(ms: Long) {
        // A state written just before reaches the recomposer first: no frame passes on its own here.
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    @Test
    fun `a missing stone is waited for, 550 ms, and only while the page is seen`() {
        cloth.picture = ClothPicture.Failed
        wait(expected = 2)
        pass(900)
        assertEquals(0, told)

        compose.runOnIdle { isSeen = true }
        pass(500)
        assertEquals(0, told)
        pass(100)
        assertEquals(1, told)
    }

    @Test
    fun `with nothing left to draw it is ready at once, seen or not`() {
        cloth.picture = ClothPicture.Failed
        wait(expected = 0)
        pass(50)
        assertEquals(1, told)
    }

    @Test
    fun `a change of light asks for other pictures, and does not start the wait again`() {
        isSeen = true
        wait(expected = 0)
        pass(300)
        compose.runOnIdle { night = true }
        pass(200)
        assertEquals(0, told)
        pass(100)
        assertEquals(1, told)
    }

    @Test
    fun `a sequence plays only once ready, with the beats of what is shown when it starts`() {
        val spy = HapticsSpy()
        val clock = IntroClock(YearMonth.of(2026, 10), IntroLedger(), spy)
        var ready by mutableStateOf(false)
        var beats by mutableStateOf(listOf(IntroBeat(IntroKey.Sand, 0.0, 1.0)))
        compose.setContent { IntroHost(clock, IntroSequence.Cover, { beats }, ready = ready) {} }
        compose.runOnIdle {
            clock.show(IntroSequence.Cover)
            clock.isActive = true
        }
        compose.waitForIdle()
        assertEquals(IntroClock.Phase.Waiting, clock.phase(IntroSequence.Cover))

        compose.runOnIdle { clock.isActive = false }
        ready = true
        compose.waitForIdle()
        beats = listOf(IntroBeat(IntroKey.Band, 0.0, 1.0))
        compose.waitForIdle()
        compose.runOnIdle { clock.isActive = true }
        compose.waitForIdle()
        assertEquals(listOf(IntroKey.Band), spy.beats.first().map { it.key })
    }
}
