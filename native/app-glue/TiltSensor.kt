package com.posesathi.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Device roll (left/right tilt) in degrees from level, read from the accelerometer.
 * ~0 degrees = phone held upright and level for a portrait photo; positive/negative =
 * tilted toward one side. Feeds FrameConditions.tiltDeg, which PhotoCoach already reads
 * (LEVEL_PHONE hint, PhotoThresholds.maxTiltDeg) but had no real input for until now.
 *
 * Approximation, not verified on a real device: the exact axis mapping depends on how the
 * phone is held (portrait vs. landscape) and may need recalibrating alongside
 * PhotoThresholds.maxTiltDeg once this is tested on hardware.
 */
class TiltSensor(context: Context) : SensorEventListener {
    private val manager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    @Volatile var degrees: Float? = null
        private set

    /** How far the back camera points below level; negative means it points up. */
    @Volatile var pitch: Float? = null
        private set

    fun start() {
        val sensor = accelerometer ?: return
        manager?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        manager?.unregisterListener(this)
        degrees = null
        pitch = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val x = event.values[0]
        val y = event.values[1]
        // Portrait hold: y carries most of gravity when level; x grows as the phone leans
        // to one side. atan2 keeps the sign (which side) and stays defined near y = 0.
        // Measured from the nearest upright or sideways hold, so turning the phone is not "tilted".
        // With the phone close to flat there is no horizon to judge.
        val roll = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
        degrees = if (hypot(x, y) < 4f) null else {
            val off = roll - 90f * Math.round(roll / 90f)
            degrees?.let { it * 0.8f + off * 0.2f } ?: off
        }
        // The back camera looks along -z, so gravity on +z means it is tipped downwards.
        val z = event.values[2]
        val now = Math.toDegrees(atan2(z.toDouble(), hypot(x.toDouble(), y.toDouble()))).toFloat()
        // Smoothed, so a shaking hand does not flip the hint.
        pitch = pitch?.let { it * 0.8f + now * 0.2f } ?: now
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
