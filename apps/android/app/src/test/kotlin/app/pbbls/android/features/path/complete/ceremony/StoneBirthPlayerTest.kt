package app.pbbls.android.features.path.complete.ceremony

import android.app.Application
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.TestMonotonicFrameClock
import app.pbbls.android.core.data.stones.StonePicture
import app.pbbls.android.testing.FakeBirth
import app.pbbls.android.testing.FakeStonePictures
import app.pbbls.android.testing.PIXEL_TEST_SDK
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** iOS's `StoneBirthPlayerTests` and the birth's part of its `StoneCeremonyGateTests`. */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [PIXEL_TEST_SDK])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoneBirthPlayerTest {
    private val film = FakeBirth()
    private val pictures = FakeStonePictures().apply { birth = { film } }
    private val jobs = sampleJobs()

    private fun TestScope.player() = StoneBirthPlayer(backgroundScope + TestMonotonicFrameClock(this))

    private fun played(test: suspend TestScope.(StoneBirthPlayer) -> Unit) =
        runTest {
            val player = player()
            val ready = async { player.ready(jobs.hero, pictures) }
            runCurrent()
            assertTrue(ready.await())
            test(player)
        }

    @Test
    fun `of the images asked for while one is drawn, only the last is`() =
        played { player ->
            listOf(0.1, 0.2, 0.3, 0.4).forEach(player::show)
            advanceTimeBy(100)
            assertEquals(listOf(0.0, 0.4), film.draws)
            player.show(0.5)
            advanceTimeBy(100)
            assertEquals(listOf(0.0, 0.4, 0.5), film.draws)
        }

    /** To wait for the screen there leaves the GPU idle, which then slows down: 30 images a second in place of 60 (Pixel 8). */
    @Test
    fun `a late image is followed by the next at once`() =
        played { player ->
            val slow = CompletableDeferred<Unit>()
            film.gate = slow
            player.show(0.1)
            runCurrent()
            player.show(0.2)
            film.gate = null
            slow.complete(Unit)
            runCurrent()
            assertEquals(listOf(0.0, 0.1, 0.2), film.draws)
        }

    @Test
    fun `at its end the picture takes over, and the engine goes back to the other stones`() =
        played { player ->
            player.show(film.film.clock.ends - 0.01)
            player.show(film.film.clock.ends)
            assertFalse(player.isShowing)
            assertNull(player.image)
            advanceTimeBy(100)
            assertNull("an image that was under way goes nowhere", player.image)
            player.lose()
            assertFalse(player.isLost)
            assertEquals(1, film.closes)
        }

    @Test
    fun `a birth left on the way is lost once, fades, and gives the engine back`() =
        played { player ->
            player.lose()
            player.lose()
            assertTrue(player.isLost)
            assertFalse(player.isShowing)
            assertNotNull("it is still fading", player.image)
            assertEquals(1, film.closes)
            advanceTimeBy(300)
            assertNull(player.image)
            player.show(1.0)
            assertFalse(player.ready(jobs.hero, pictures))
            assertEquals(listOf(0.0), film.draws)
        }

    @Test
    fun `a birth that fails on the way is lost`() =
        played { player ->
            film.failure = IllegalStateException("gone")
            player.show(1.0)
            advanceTimeBy(300)
            assertTrue(player.isLost)
            assertNull(player.image)
            assertEquals(1, film.closes)
        }

    @Test
    fun `a first image that fails, or a birth nobody can give, is no birth`() =
        runTest {
            film.failure = IllegalStateException("no")
            val player = player()
            val first = async { player.ready(jobs.hero, pictures) }
            runCurrent()
            assertFalse(first.await())
            assertFalse(player.isShowing || player.isLost)
            assertEquals(1, film.closes)
            pictures.birth = { null }
            val second = async { player().ready(jobs.hero, pictures) }
            runCurrent()
            assertFalse(second.await())
        }

    @Test
    fun `a step left closes it, and nothing starts any more`() =
        played { player ->
            player.close()
            player.close()
            assertEquals(1, film.closes)
            assertFalse(player.isShowing || player.isLost)
            assertFalse(player.ready(jobs.hero, pictures))
        }

    @Test
    fun `the ceremony waits for the first image, no longer than its limit`() =
        runTest {
            pictures.picture = StonePicture.Ready(ImageBitmap(1, 1), exact = true)
            film.gate = CompletableDeferred()
            val late = player()
            launch { StoneCeremonyGate.await({ jobs }, pictures, late) }
            advanceTimeBy(StoneCeremonyGate.BIRTH_LIMIT_MS - 1)
            assertEquals(listOf(jobs.hero), pictures.born)
            assertEquals(0, film.closes)
            advanceUntilIdle()
            assertEquals(StoneCeremonyGate.BIRTH_LIMIT_MS, currentTime)
            runCurrent()
            assertFalse(late.isShowing || late.isLost)
            assertEquals("a late birth never joins", 1, film.closes)

            film.gate = null
            val inTime = player()
            launch { StoneCeremonyGate.await({ jobs }, pictures, inTime) }
            runCurrent()
            assertTrue(inTime.isShowing)
        }

    @Test
    fun `a birth interrupted as it opens can be asked for again`() =
        runTest {
            film.gate = CompletableDeferred()
            val player = player()
            val left = launch { player.ready(jobs.hero, pictures) }
            runCurrent()
            left.cancel()
            runCurrent()
            assertEquals(1, film.closes)
            film.gate = null
            val back = async { player.ready(jobs.hero, pictures) }
            runCurrent()
            assertTrue(back.await())
        }

    @Test
    fun `a stone with no picture to end on is not born, and one that never comes is waited for 1,5 s`() =
        runTest {
            pictures.picture = StonePicture.Failed
            val player = player()
            launch { StoneCeremonyGate.await({ jobs }, pictures, player) }
            advanceUntilIdle()
            assertEquals(0L, currentTime)
            assertTrue(pictures.born.isEmpty())
            assertEquals(listOf(jobs.hero, jobs.landing), pictures.asked)

            pictures.picture = StonePicture.Waiting
            launch { StoneCeremonyGate.await({ jobs }, pictures, birth = null) }
            advanceUntilIdle()
            assertEquals(StoneCeremonyGate.LIMIT_MS, currentTime)
        }
}
