package app.pbbls.android.core.data.stones

import android.app.Application
import android.view.Surface
import androidx.test.core.app.ApplicationProvider
import app.pbbls.android.testing.GravityByHand
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.cos
import kotlin.math.sin

private const val G = 9.81f

private fun radians(degrees: Double) = Math.toRadians(degrees)

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class StoneTiltTest {
    /** The gravity of a phone lying on a table, its right edge raised by [right] degrees, or its top edge by [top]. */
    private fun raised(
        right: Double = 0.0,
        top: Double = 0.0,
    ): FloatArray {
        check(right == 0.0 || top == 0.0)
        return floatArrayOf(
            (G * sin(radians(right))).toFloat(),
            (G * sin(radians(top))).toFloat(),
            (G * cos(radians(right + top))).toFloat(),
        )
    }

    private fun LeanReader.read(
        gravity: FloatArray,
        rotation: Int = Surface.ROTATION_0,
    ) = lean(gravity[0], gravity[1], gravity[2], rotation)

    private fun assertLean(
        x: Float,
        y: Float,
        lean: Pair<Float, Float>?,
    ) {
        assertEquals(x, lean!!.first, 1e-4f)
        assertEquals(y, lean.second, 1e-4f)
    }

    @Test
    fun `the first reading is the rest, however the phone is held`() {
        for (held in listOf(0.0, 40.0, 80.0)) assertLean(0f, 0f, LeanReader().read(raised(top = held)))
    }

    /** Up and right are positive, as the web's: the lamp of the room is over the edge that comes closer to it. */
    @Test
    fun `the light goes to the raised edge, fully at 25 degrees`() {
        fun after(gravity: FloatArray) = LeanReader().run { read(raised()).let { read(gravity) } }
        assertLean(1f, 0f, after(raised(right = 25.0)))
        assertLean(-1f, 0f, after(raised(right = -25.0)))
        assertLean(0f, 1f, after(raised(top = 25.0)))
        assertLean(0f, -1f, after(raised(top = -25.0)))
        assertLean((sin(radians(10.0)) / sin(radians(25.0))).toFloat(), 0f, after(raised(right = 10.0)))
        assertLean(1f, 0f, after(raised(right = 70.0)))
    }

    @Test
    fun `under one degree it does not lean`() {
        val reader = LeanReader()
        reader.read(raised())
        assertLean(0f, 0f, reader.read(raised(right = 0.9)))
        assertTrue(reader.read(raised(right = 1.1))!!.first > 0.03f)
    }

    @Test
    fun `only the direction counts, not how strong the reading is`() {
        val reader = LeanReader()
        reader.read(raised())
        val twice = raised(right = 25.0).map { it * 2 }.toFloatArray()
        assertLean(1f, 0f, reader.read(twice))
    }

    @Test
    fun `a sensor that says nothing yet is not a rest`() {
        val reader = LeanReader()
        assertEquals(null, reader.read(floatArrayOf(0f, 0f, 0f)))
        assertLean(0f, 0f, reader.read(raised(top = 40.0)))
    }

    /** A tablet turned a quarter to the left: its own right edge is the top of the screen. */
    @Test
    fun `the lean is the screen's, whichever way it is turned, and turning starts anew`() {
        val reader = LeanReader()
        reader.read(raised())
        assertLean(0f, 0f, reader.read(raised(top = 40.0), Surface.ROTATION_90))

        fun turned(rotation: Int) = LeanReader().run { read(raised(), rotation).let { read(raised(right = 25.0), rotation) } }
        assertLean(0f, 1f, turned(Surface.ROTATION_90))
        assertLean(-1f, 0f, turned(Surface.ROTATION_180))
        assertLean(0f, -1f, turned(Surface.ROTATION_270))
    }

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun `it listens while it is collected, and each start has its own rest`() =
        runTest(UnconfinedTestDispatcher()) {
            val gravity = GravityByHand(app)
            val leans = mutableListOf<Pair<Float, Float>>()
            val tilt = GravityTilt(app) { Surface.ROTATION_0 }
            assertEquals(0, gravity.listeners)

            repeat(2) { round ->
                val listening = launch(start = CoroutineStart.UNDISPATCHED) { tilt.leans().collect { leans += it } }
                assertEquals(1, gravity.listeners)
                gravity.raise(rightDegrees = 25.0 * round)
                gravity.raise(rightDegrees = 25.0 * (round + 1))
                listening.cancel()
                assertEquals(0, gravity.listeners)
            }
            assertEquals(4, leans.size)
            assertLean(0f, 0f, leans[0])
            assertLean(1f, 0f, leans[1])
            assertLean(0f, 0f, leans[2])
            assertTrue(leans[3].first > 0.8f)
        }

    @Test
    fun `a phone without the sensor never leans`() =
        runTest(UnconfinedTestDispatcher()) {
            val leans = mutableListOf<Pair<Float, Float>>()
            val listening = launch { GravityTilt(app) { Surface.ROTATION_0 }.leans().collect { leans += it } }
            assertTrue(leans.isEmpty())
            listening.cancel()
        }
}
