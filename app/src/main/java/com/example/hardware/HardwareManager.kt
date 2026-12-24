package com.example.hardware

import com.example.model.HardwareCommand
import com.example.model.HardwareCommandType
import com.example.model.HardwareConnectionState
import com.example.model.HardwareConnectionType
import com.example.model.HardwareDevice
import com.example.model.HardwareStatusLabel
import com.example.model.HardwareTelemetry
import com.example.model.SafetyValidationResult
import com.example.model.SensorReading
import com.example.model.SensorType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

class SafetySupervisor {

    private val _auditLog = MutableStateFlow<List<SafetyValidationResult>>(emptyList())
    val auditLog: StateFlow<List<SafetyValidationResult>> = _auditLog.asStateFlow()

    fun validateHardwareCommand(
        commandType: HardwareCommandType,
        connectionState: HardwareConnectionState,
        requiresPhysicalController: Boolean
    ): SafetyValidationResult {
        if (commandType == HardwareCommandType.EMERGENCY_STOP || commandType == HardwareCommandType.STOP) {
            return record(
                SafetyValidationResult(
                    actionName = commandType.name,
                    approved = true,
                    reason = "Stop / Emergency Stop commands are always permitted.",
                    requiresUserConfirmation = false
                )
            )
        }

        if (connectionState.telemetry.emergencyStopActive) {
            return record(
                SafetyValidationResult(
                    actionName = commandType.name,
                    approved = false,
                    reason = "Blocked: Emergency Stop is active. Clear E-STOP before issuing movement.",
                    requiresUserConfirmation = true
                )
            )
        }

        if (requiresPhysicalController && !connectionState.isPhysicalHardwareConnected) {
            return record(
                SafetyValidationResult(
                    actionName = commandType.name,
                    approved = false,
                    reason = "Blocked: Physical motor controller is not connected. Only simulated execution is allowed.",
                    requiresUserConfirmation = false
                )
            )
        }

        return record(
            SafetyValidationResult(
                actionName = commandType.name,
                approved = true,
                reason = "Approved for ${connectionState.connectionType.label}.",
                requiresUserConfirmation = false
            )
        )
    }

    fun validateAiActionProposal(category: String): SafetyValidationResult {
        val normalized = category.uppercase()
        val allowed = normalized in setOf(
            "PERCEIVE", "COMMUNICATE", "DISPLAY_ADJUST", "SIMULATED_NAVIGATE", "REPORT_HARDWARE_GAP"
        )
        return record(
            SafetyValidationResult(
                actionName = "AI_PROPOSAL:$normalized",
                approved = allowed,
                reason = if (allowed) {
                    "Proposal adheres to V1 safety bounds (no direct physical actuation)."
                } else {
                    "Blocked: AI reasoning cannot directly issue unrestricted motor or hardware signals."
                },
                requiresUserConfirmation = normalized == "SIMULATED_NAVIGATE"
            )
        )
    }

    private fun record(result: SafetyValidationResult): SafetyValidationResult {
        _auditLog.update { (listOf(result) + it).take(30) }
        return result
    }
}

class SimulatedHardwareDevice : HardwareDevice {
    override val deviceId: String = "ROBOCORE-SIM-V1"
    override val connectionType: HardwareConnectionType = HardwareConnectionType.SIMULATION
    private var active = true

    override suspend fun connect(): Boolean {
        active = true
        return true
    }

    override suspend fun disconnect() {
        active = false
    }

    override suspend fun sendCommand(command: HardwareCommand): HardwareCommand {
        return command.copy(
            acknowledged = true,
            resultLabel = "Simulated locally (no physical motors)"
        )
    }

    override fun isConnected(): Boolean = active
}

class HardwareManager(
    private val safetySupervisor: SafetySupervisor
) {
    private val simulatedDevice = SimulatedHardwareDevice()

    private val _state = MutableStateFlow(
        HardwareConnectionState(
            connectionType = HardwareConnectionType.SIMULATION,
            statusLabel = HardwareStatusLabel.SIMULATED,
            isPhysicalHardwareConnected = false,
            simulationEnabled = true,
            deviceId = simulatedDevice.deviceId,
            statusNote = "SIMULATION — NO PHYSICAL HARDWARE CONNECTED",
            telemetry = HardwareTelemetry(),
            sensorRegistry = defaultSensorRegistry(simulateSensors = false)
        )
    )
    val state: StateFlow<HardwareConnectionState> = _state.asStateFlow()

    fun setSimulationEnabled(enabled: Boolean) {
        _state.update { current ->
            current.copy(
                simulationEnabled = enabled,
                connectionType = if (enabled) HardwareConnectionType.SIMULATION else HardwareConnectionType.NONE,
                statusLabel = if (enabled) HardwareStatusLabel.SIMULATED else HardwareStatusLabel.NOT_CONNECTED,
                statusNote = if (enabled) {
                    "SIMULATION — NO PHYSICAL HARDWARE CONNECTED"
                } else {
                    "NOT CONNECTED — Waiting for future controller"
                }
            )
        }
    }

    fun selectFutureTransport(type: HardwareConnectionType) {
        // Honest status: future transports are not physically paired yet
        _state.update { current ->
            current.copy(
                connectionType = type,
                isPhysicalHardwareConnected = false,
                statusLabel = if (type == HardwareConnectionType.SIMULATION) {
                    HardwareStatusLabel.SIMULATED
                } else {
                    HardwareStatusLabel.NOT_CONNECTED
                },
                statusNote = if (type == HardwareConnectionType.SIMULATION) {
                    "SIMULATION — NO PHYSICAL HARDWARE CONNECTED"
                } else {
                    "${type.label}: Not connected — no physical controller detected"
                }
            )
        }
    }

    fun triggerEmergencyStop() {
        _state.update { current ->
            val packet = HardwareCommand(
                commandId = "CMD-${UUID.randomUUID().toString().take(6).uppercase()}",
                deviceId = current.deviceId,
                commandType = HardwareCommandType.EMERGENCY_STOP,
                acknowledged = true,
                resultLabel = "E-STOP engaged"
            )
            current.copy(
                telemetry = current.telemetry.copy(
                    virtualLinearSpeed = 0f,
                    lastActionLabel = "EMERGENCY STOP ENGAGED",
                    emergencyStopActive = true
                ),
                recentPackets = (listOf(packet) + current.recentPackets).take(15)
            )
        }
        safetySupervisor.validateHardwareCommand(HardwareCommandType.EMERGENCY_STOP, _state.value, false)
    }

    fun clearEmergencyStop() {
        _state.update { current ->
            current.copy(
                telemetry = current.telemetry.copy(
                    emergencyStopActive = false,
                    lastActionLabel = "E-STOP cleared (Simulated Idle)"
                )
            )
        }
    }

    suspend fun sendSimulatedDriveCommand(commandType: HardwareCommandType): SafetyValidationResult {
        val current = _state.value
        val validation = safetySupervisor.validateHardwareCommand(
            commandType = commandType,
            connectionState = current,
            requiresPhysicalController = !current.simulationEnabled
        )
        if (!validation.approved) {
            val rejected = HardwareCommand(
                commandId = "CMD-${UUID.randomUUID().toString().take(6).uppercase()}",
                deviceId = current.deviceId,
                commandType = commandType,
                acknowledged = false,
                resultLabel = "Blocked",
                errorStatus = validation.reason
            )
            _state.update { it.copy(recentPackets = (listOf(rejected) + it.recentPackets).take(15)) }
            return validation
        }

        val rawPacket = HardwareCommand(
            commandId = "CMD-${UUID.randomUUID().toString().take(6).uppercase()}",
            deviceId = current.deviceId,
            commandType = commandType,
            payload = mapOf("mode" to "virtual_sim_only")
        )
        val processed = simulatedDevice.sendCommand(rawPacket)

        _state.update { stateNow ->
            val t = stateNow.telemetry
            val rad = Math.toRadians(t.virtualHeadingDeg.toDouble())
            val nextTelemetry = when (commandType) {
                HardwareCommandType.MOVE_FORWARD -> t.copy(
                    virtualPoseX = (t.virtualPoseX + (cos(rad) * 0.25).toFloat()).coerceIn(-2f, 2f),
                    virtualPoseY = (t.virtualPoseY + (sin(rad) * 0.25).toFloat()).coerceIn(-2f, 2f),
                    virtualLinearSpeed = 0.25f,
                    lastActionLabel = "Virtual Forward (Sim)"
                )
                HardwareCommandType.MOVE_BACKWARD -> t.copy(
                    virtualPoseX = (t.virtualPoseX - (cos(rad) * 0.25).toFloat()).coerceIn(-2f, 2f),
                    virtualPoseY = (t.virtualPoseY - (sin(rad) * 0.25).toFloat()).coerceIn(-2f, 2f),
                    virtualLinearSpeed = -0.25f,
                    lastActionLabel = "Virtual Backward (Sim)"
                )
                HardwareCommandType.TURN_LEFT -> t.copy(
                    virtualHeadingDeg = (t.virtualHeadingDeg - 30f + 360f) % 360f,
                    virtualLinearSpeed = 0f,
                    lastActionLabel = "Virtual Left -30° (Sim)"
                )
                HardwareCommandType.TURN_RIGHT -> t.copy(
                    virtualHeadingDeg = (t.virtualHeadingDeg + 30f) % 360f,
                    virtualLinearSpeed = 0f,
                    lastActionLabel = "Virtual Right +30° (Sim)"
                )
                HardwareCommandType.STOP, HardwareCommandType.EMERGENCY_STOP -> t.copy(
                    virtualLinearSpeed = 0f,
                    lastActionLabel = "Virtual Stop (Sim)"
                )
                HardwareCommandType.PING -> t.copy(lastActionLabel = "Simulated Ping OK")
            }
            stateNow.copy(
                telemetry = nextTelemetry,
                recentPackets = (listOf(processed) + stateNow.recentPackets).take(15)
            )
        }
        return validation
    }

    private fun defaultSensorRegistry(simulateSensors: Boolean): List<SensorReading> =
        SensorType.entries.map { type ->
            SensorReading(
                sensorId = "SEN-${type.name}",
                sensorType = type,
                reading = null,
                unit = type.unit,
                timestampMs = null,
                isValid = false,
                status = if (simulateSensors) HardwareStatusLabel.SIMULATED else HardwareStatusLabel.NOT_CONNECTED,
                stalenessNote = "No physical sensor attached"
            )
        }
}
