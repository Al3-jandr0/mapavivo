package com.pronectis.mapavivo

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.atan2

/** Hacia dónde apunta el celular, en grados desde el norte verdadero. Solo consume mientras está encendida. */
class Compass(context: Context, private val changed: () -> Unit) : SensorEventListener {
    private val sensors = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        ?: sensors.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
    private val matrix = FloatArray(9)
    private var declination = 0f

    /** Hacia dónde apunta, o null mientras no se sabe. */
    var heading: Float? = null
        private set
    /** Inclinación hacia la derecha y hacia atrás, de -1 a 1. */
    var roll = 0f
        private set
    var pitch = 0f
        private set

    /** Diferencia entre el norte magnético y el verdadero en esta zona. */
    fun setPlace(lat: Double, lon: Double) {
        declination = GeomagneticField(lat.toFloat(), lon.toFloat(), 0f, System.currentTimeMillis()).declination
    }

    fun start() { sensor?.let { sensors.registerListener(this, it, SAMPLE_US) } }
    fun stop() = sensors.unregisterListener(this)

    override fun onSensorChanged(event: SensorEvent) {
        // Algunos teléfonos mandan más de 4 valores y getRotationMatrix no los acepta.
        val v = if (event.values.size > 4) event.values.copyOf(4) else event.values
        SensorManager.getRotationMatrixFromVector(matrix, v)
        // Se suman "hacia arriba de la pantalla" y "hacia atrás del teléfono": así sirve tanto con el
        // celular acostado en la mano como parado delante de la cara, sin saltos en el medio.
        roll = matrix[6]
        pitch = matrix[7]
        val east = matrix[1] - matrix[2]
        val north = matrix[4] - matrix[5]
        if (east * east + north * north >= 0.01f) {
            heading = (Math.toDegrees(atan2(east, north).toDouble()).toFloat() + declination + 360f) % 360f
        }
        changed()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object { const val SAMPLE_US = 33_000 }
}
