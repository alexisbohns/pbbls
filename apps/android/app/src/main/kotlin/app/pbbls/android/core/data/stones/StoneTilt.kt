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

/** The light leans all the way there, in degrees from how the phone was first held. */
private const val FULL_LEAN = 25.0

/** Below it the phone is held still. */
private const val NO_LEAN = 1.0

private fun sineOf(degrees: Double) = sin(degrees * PI / 180).toFloat()

/** How the phone is held, as a light's lean: -1 to 1 each way, up and right of the screen positive. */
fun interface StoneTilt {
    /** Listens while it is collected. The first lean of each collection is the rest. */
    fun leans(): Flow<Pair<Float, Float>>
}

/**
 * Turns readings of gravity into leans. At rest the sensor points up, away from the ground: raise an edge of the phone and
 * it points more to that edge. A lamp fixed in the room above it does the same, so gravity says where the light goes.
 */
internal class LeanReader {
    private var rotation = 0
    private var rest: Pair<Float, Float>? = null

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
        val now = right / length to up / length
        // A screen that has turned has other edges.
        val rest = rest?.takeIf { rotation == this.rotation } ?: now.also { this.rest = it }
        this.rotation = rotation
        val movedRight = now.first - rest.first
        val movedUp = now.second - rest.second
        if (hypot(movedRight, movedUp) < sineOf(NO_LEAN)) return 0f to 0f
        return share(movedRight) to share(movedUp)
    }

    private fun share(moved: Float) = (moved / sineOf(FULL_LEAN)).coerceIn(-1f, 1f)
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
