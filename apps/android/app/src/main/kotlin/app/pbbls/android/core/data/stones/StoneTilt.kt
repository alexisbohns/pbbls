package app.pbbls.android.core.data.stones

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * How soon the light answers, in degrees: seven tenths of the way there. It goes on more and more gently, and never hits an
 * end.
 */
private const val QUICK = 8.0

/** The rest is never further than this: past it, it follows the phone, so that turning back is seen at once. */
private const val REACH = 16.0

/** Below it the phone is held still. */
private const val NO_LEAN = 0.5

/** A hand is never quite still: less than this since the last lean draws nothing again. */
private const val STEP = 0.15

private fun sineOf(degrees: Double) = sin(degrees * PI / 180)

/** How the phone is held, as a light's lean: -1 to 1 each way, up and right of the screen positive. */
fun interface StoneTilt {
    /** Listens while it is collected. The first lean of each collection is the rest. */
    fun leans(): Flow<Pair<Float, Float>>
}

/**
 * Turns readings of gravity into leans. At rest the sensor points up, away from the ground: raise an edge of the phone and
 * it points more to that edge. A lamp fixed in the room above it does the same, so gravity says where the light goes. The
 * numbers and the rule are iOS's `StoneLean`.
 */
internal class LeanReader {
    private var rotation = 0
    private var rest: Way? = null

    /** The reading of the last lean. */
    private var held = Way(0.0, 0.0)

    /** In the device's own axes, with the [rotation] of its screen, a `Surface.ROTATION_…`. Null for a reading of nothing. */
    fun lean(
        x: Float,
        y: Float,
        z: Float,
        rotation: Int,
    ): Pair<Float, Float>? {
        val length = sqrt(x * x + y * y + z * z)
        if (length == 0f) return null
        val (right, up) =
            when (rotation) {
                Surface.ROTATION_90 -> -y to x
                Surface.ROTATION_180 -> -x to -y
                Surface.ROTATION_270 -> y to -x
                else -> x to y
            }
        val now = Way(right.toDouble() / length, up.toDouble() / length)
        // A screen that has turned has other edges.
        val rest = rest?.takeIf { rotation == this.rotation }
        this.rotation = rotation
        if (rest == null) {
            this.rest = now
            held = now
            return 0f to 0f
        }
        if ((now - held).size >= sineOf(STEP)) held = now
        var moved = held - rest
        val far = moved.size / sineOf(REACH)
        if (far > 1) {
            val followed = rest + moved * (1 - 1 / far)
            this.rest = followed
            moved = held - followed
        }
        // From nothing, not from a jump, once the phone is no longer still.
        val size = moved.size
        if (size <= sineOf(NO_LEAN)) return 0f to 0f
        val answer = (size - sineOf(NO_LEAN)) / sineOf(QUICK)
        val share = moved * (answer / sqrt(1 + answer * answer) / size)
        return share.right.toFloat() to share.up.toFloat()
    }

    private class Way(
        val right: Double,
        val up: Double,
    ) {
        val size get() = hypot(right, up)

        operator fun minus(other: Way) = Way(right - other.right, up - other.up)

        operator fun plus(other: Way) = Way(right + other.right, up + other.up)

        operator fun times(by: Double) = Way(right * by, up * by)
    }
}

/** The phone's own gravity sensor, which needs no permission at this rate. A phone without one never leans. */
internal class GravityTilt(
    private val context: Context,
    /** Read at each reading: a large screen turns, half a turn without a word to the app. */
    private val rotation: () -> Int,
) : StoneTilt {
    override fun leans(): Flow<Pair<Float, Float>> =
        callbackFlow {
            val sensors = context.getSystemService(SensorManager::class.java)
            val reader = LeanReader()
            val listener =
                object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        val (x, y, z) = event.values
                        reader.lean(x, y, z, rotation())?.let(::trySend)
                    }

                    override fun onAccuracyChanged(
                        sensor: Sensor?,
                        accuracy: Int,
                    ) = Unit
                }
            sensors?.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let {
                sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_GAME)
            }
            awaitClose { sensors?.unregisterListener(listener) }
        }.conflate()
}
