package app.pbbls.android.testing

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor
import kotlin.math.cos
import kotlin.math.sin

/** A gravity sensor that reads what a test says. Make it before anything listens. */
class GravityByHand(
    context: Context,
) {
    private val sensors = shadowOf(context.getSystemService(SensorManager::class.java))
    private val sensor = ShadowSensor.newInstance(Sensor.TYPE_GRAVITY).also(sensors::addSensor)

    val listeners: Int get() = sensors.listeners.size

    /** The phone on a table, its right edge raised by so much. */
    fun raise(rightDegrees: Double) = read(sin(Math.toRadians(rightDegrees)), 0.0, cos(Math.toRadians(rightDegrees)))

    fun read(
        x: Double,
        y: Double,
        z: Double,
    ) {
        val gravity = doubleArrayOf(x, y, z).map { (it * SensorManager.GRAVITY_EARTH).toFloat() }.toFloatArray()
        sensors.sendSensorEventToListeners(
            SensorEventBuilder
                .newBuilder()
                .setSensor(sensor)
                .setValues(gravity)
                .build(),
        )
    }
}
