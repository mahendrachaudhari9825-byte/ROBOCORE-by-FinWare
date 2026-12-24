package com.example.core

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Log
import com.example.model.CompanionMood
import com.example.model.SensorReflexTelemetry
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.math.sqrt

private const val TAG = "SensorReflexManager"

sealed interface SensorReflexEvent {
    data object ShakeOrBump : SensorReflexEvent
    data class AmbientDarknessChanged(val isDarkRoom: Boolean, val lux: Float) : SensorReflexEvent
}

class SensorReflexManager(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager

    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val lightSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val torchCameraId: String? = findTorchCameraId()

    private val _telemetry = MutableStateFlow(
        SensorReflexTelemetry(
            accelAvailable = accelerometer != null,
            lightAvailable = lightSensor != null,
            torchSupported = torchCameraId != null,
            lastSensorEvent = buildInitialStatus()
        )
    )
    val telemetry: StateFlow<SensorReflexTelemetry> = _telemetry.asStateFlow()

    private val _events = MutableSharedFlow<SensorReflexEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<SensorReflexEvent> = _events.asSharedFlow()

    private var registered = false
    private var lastAccelEmitMs = 0L
    private var lastShakeMs = 0L
    private var smoothedX = 0f
    private var smoothedY = 0f
    private var lastIsDarkRoom: Boolean? = null

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                _telemetry.update { it.copy(isTorchOn = enabled) }
            }
        }
    }

    fun start() {
        if (registered) return
        try {
            accelerometer?.let {
                sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
            }
            lightSensor?.let {
                sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
            }
            if (torchCameraId != null) {
                cameraManager?.registerTorchCallback(torchCallback, null)
            }
            registered = true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to register all sensors: ${e.localizedMessage}")
        }
    }

    fun stop() {
        if (!registered) return
        try {
            sensorManager?.unregisterListener(this)
            if (torchCameraId != null) {
                cameraManager?.unregisterTorchCallback(torchCallback)
            }
        } catch (_: Exception) {
        }
        registered = false
    }

    fun setTorch(enabled: Boolean): Boolean {
        val camId = torchCameraId ?: return false
        return try {
            cameraManager?.setTorchMode(camId, enabled)
            _telemetry.update {
                it.copy(
                    isTorchOn = enabled,
                    lastSensorEvent = if (enabled) "Rear LED torch ON" else "Rear LED torch OFF"
                )
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Torch toggle failed: ${e.localizedMessage}")
            false
        }
    }

    fun boostMood(mood: CompanionMood, energyDelta: Int, eventLabel: String) {
        _telemetry.update {
            it.copy(
                mood = mood,
                energyLevel = (it.energyLevel + energyDelta).coerceIn(10, 100),
                lastSensorEvent = eventLabel
            )
        }
    }

    fun clearShakeFlag() {
        _telemetry.update { it.copy(isShaken = false) }
    }

    override fun onSensorChanged(event: SensorEvent?) {
        event ?: return
        val now = System.currentTimeMillis()
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                val ax = event.values.getOrNull(0) ?: 0f
                val ay = event.values.getOrNull(1) ?: 0f
                val az = event.values.getOrNull(2) ?: 9.8f
                val mag = sqrt(ax * ax + ay * ay + az * az)
                val linearDelta = abs(mag - SensorManager.GRAVITY_EARTH)

                if (linearDelta > 6.5f && now - lastShakeMs > 2400L) {
                    lastShakeMs = now
                    _telemetry.update {
                        it.copy(
                            isShaken = true,
                            mood = CompanionMood.ALERT,
                            lastSensorEvent = "Motion bump detected"
                        )
                    }
                    _events.tryEmit(SensorReflexEvent.ShakeOrBump)
                }

                if (now - lastAccelEmitMs >= 110L) {
                    lastAccelEmitMs = now
                    val normX = (ay / 9.8f).coerceIn(-1f, 1f)
                    val normY = (ax / 9.8f).coerceIn(-1f, 1f)
                    smoothedX = smoothedX * 0.78f + normX * 0.22f
                    smoothedY = smoothedY * 0.78f + normY * 0.22f
                    _telemetry.update {
                        it.copy(
                            tiltX = smoothedX,
                            tiltY = smoothedY,
                            isShaken = if (now - lastShakeMs > 1800L) false else it.isShaken
                        )
                    }
                }
            }

            Sensor.TYPE_LIGHT -> {
                val lux = event.values.getOrNull(0) ?: return
                val isDark = lux < 12f
                _telemetry.update { it.copy(ambientLux = lux) }
                if (lastIsDarkRoom != isDark) {
                    lastIsDarkRoom = isDark
                    _telemetry.update {
                        it.copy(
                            lastSensorEvent = if (isDark) "Dim room detected (${lux.toInt()} lx)" else "Room lit (${lux.toInt()} lx)"
                        )
                    }
                    _events.tryEmit(SensorReflexEvent.AmbientDarknessChanged(isDark, lux))
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun findTorchCameraId(): String? {
        return try {
            val ids = cameraManager?.cameraIdList ?: return null
            ids.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val lens = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && lens == CameraCharacteristics.LENS_FACING_BACK
            } ?: ids.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun buildInitialStatus(): String {
        val parts = mutableListOf<String>()
        if (accelerometer != null) parts += "IMU Ready"
        if (lightSensor != null) parts += "Light Sensor Ready"
        if (torchCameraId != null) parts += "Torch Ready"
        return if (parts.isEmpty()) "Sensors unavailable on host" else parts.joinToString(" • ")
    }
}
