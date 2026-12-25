package com.a36procam.app.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/**
 * Provides smooth dual-axis horizon/roll and pitch readings for the viewfinder spirit level.
 */
class SensorLevelMonitor(
    context: Context,
    private val onUpdate: (rollDeg: Float, pitchDeg: Float, aligned: Boolean) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var smoothRoll = 0f
    private var smoothPitch = 0f
    private var lastNotifyMs = 0L

    fun start() {
        accelSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]

        // Angle of gravity vector projected onto X-Y plane (portrait roll around 0°)
        val rawRoll = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
        val xyNorm = sqrt(x * x + y * y)
        val rawPitch = Math.toDegrees(atan2(z.toDouble(), xyNorm.toDouble())).toFloat()

        // Normalize roll to [-45, 45] around nearest cardinal orientation
        val cardRoll = when {
            rawRoll in 45f..135f -> rawRoll - 90f
            rawRoll in -135f..-45f -> rawRoll + 90f
            rawRoll > 135f -> rawRoll - 180f
            rawRoll < -135f -> rawRoll + 180f
            else -> rawRoll
        }

        val alpha = 0.16f
        smoothRoll += alpha * (cardRoll - smoothRoll)
        smoothPitch += alpha * (rawPitch - smoothPitch)

        val now = System.currentTimeMillis()
        if (now - lastNotifyMs >= 50L) {
            lastNotifyMs = now
            val aligned = abs(smoothRoll) <= 1.2f && abs(smoothPitch) <= 8f
            onUpdate(smoothRoll, smoothPitch, aligned)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
