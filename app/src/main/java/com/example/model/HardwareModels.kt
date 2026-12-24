package com.example.model

enum class HardwareConnectionType(val label: String) {
    NONE("No Hardware"),
    SIMULATION("Local Simulation"),
    BLUETOOTH_CLASSIC("Bluetooth Classic (Future)"),
    BLE("Bluetooth Low Energy (Future)"),
    WIFI_SOCKET("Wi-Fi Controller (Future)"),
    USB_SERIAL("USB Serial OTG (Future)")
}

enum class HardwareStatusLabel(val label: String) {
    NOT_CONNECTED("NOT CONNECTED"),
    SIMULATED("SIMULATED"),
    CONNECTED("CONNECTED"),
    ERROR("ERROR")
}

enum class HardwareCommandType {
    MOVE_FORWARD,
    MOVE_BACKWARD,
    TURN_LEFT,
    TURN_RIGHT,
    STOP,
    EMERGENCY_STOP,
    PING
}

enum class SensorType(val displayName: String, val unit: String) {
    ULTRASONIC_DISTANCE("Ultrasonic Distance", "cm"),
    IR_PROXIMITY("IR Proximity", "bool"),
    TEMPERATURE("Chassis Temperature", "°C"),
    AMBIENT_LIGHT("Ambient Light", "lux"),
    BATTERY_VOLTAGE("Motor Pack Voltage", "V"),
    WHEEL_ENCODER("Wheel Encoders", "ticks"),
    IMU_GYRO("6-Axis IMU", "deg/s"),
    TOUCH_BUMPER("Touch Bumper", "state"),
    FORCE_GRIPPER("Force Sensor", "N")
}

data class SensorReading(
    val sensorId: String,
    val sensorType: SensorType,
    val reading: String?,
    val unit: String,
    val timestampMs: Long?,
    val isValid: Boolean,
    val status: HardwareStatusLabel,
    val stalenessNote: String? = null
)

data class HardwareCommand(
    val commandId: String,
    val deviceId: String,
    val commandType: HardwareCommandType,
    val payload: Map<String, String> = emptyMap(),
    val timestampMs: Long = System.currentTimeMillis(),
    val acknowledged: Boolean = false,
    val resultLabel: String = "Pending",
    val errorStatus: String? = null
)

data class HardwareTelemetry(
    val virtualPoseX: Float = 0f,
    val virtualPoseY: Float = 0f,
    val virtualHeadingDeg: Float = 0f,
    val virtualLinearSpeed: Float = 0f,
    val lastActionLabel: String = "Idle (Simulated)",
    val emergencyStopActive: Boolean = false
)

data class HardwareConnectionState(
    val connectionType: HardwareConnectionType = HardwareConnectionType.SIMULATION,
    val statusLabel: HardwareStatusLabel = HardwareStatusLabel.SIMULATED,
    val isPhysicalHardwareConnected: Boolean = false,
    val simulationEnabled: Boolean = true,
    val deviceId: String = "ROBOCORE-SIM-V1",
    val statusNote: String = "SIMULATION — NO PHYSICAL HARDWARE CONNECTED",
    val telemetry: HardwareTelemetry = HardwareTelemetry(),
    val sensorRegistry: List<SensorReading> = emptyList(),
    val recentPackets: List<HardwareCommand> = emptyList()
)

interface HardwareDevice {
    val deviceId: String
    val connectionType: HardwareConnectionType
    suspend fun connect(): Boolean
    suspend fun disconnect()
    suspend fun sendCommand(command: HardwareCommand): HardwareCommand
    fun isConnected(): Boolean
}
