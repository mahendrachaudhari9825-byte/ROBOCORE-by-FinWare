package com.example.embodied

import android.graphics.Bitmap
import com.example.ai.HybridIntelligenceManager
import com.example.hardware.SafetySupervisor
import com.example.model.BatteryStatus
import com.example.model.CapabilityImplementationStatus
import com.example.model.CompositionalTaskPlan
import com.example.model.EmbodiedUiState
import com.example.model.FusedSensorFrame
import com.example.model.IntelligenceMode
import com.example.model.MotionPlanProposal
import com.example.model.NetworkState
import com.example.model.RobotSkillDefinition
import com.example.model.SubgoalNode
import com.example.model.TaskProgressState
import com.example.model.TaskProgressStatus
import com.example.model.VirtualEntity
import com.example.model.VlaActionProposal
import com.example.model.WorldModelPrediction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import kotlin.math.hypot

class EmbodiedEngine(
    private val hybridIntelligenceManager: HybridIntelligenceManager,
    private val safetySupervisor: SafetySupervisor
) {

    private val _uiState = MutableStateFlow(
        EmbodiedUiState(skillRegistry = buildInitialSkills())
    )
    val uiState: StateFlow<EmbodiedUiState> = _uiState.asStateFlow()

    fun updateSensorFusion(network: NetworkState, battery: BatteryStatus, hasCameraImage: Boolean) {
        val active = mutableListOf("Android Clock", "Battery (${battery.statusLabel})", "Network (${network.transportLabel})")
        if (hasCameraImage) active.add("Camera Frame Supplied")
        val missing = listOf("Ultrasonic Distance", "IMU 6-Axis", "Wheel Encoders", "Motor Pack Voltage")
        _uiState.update { current ->
            current.copy(
                fusedSensorFrame = FusedSensorFrame(
                    activeSources = active,
                    missingSources = missing,
                    conflictNotes = emptyList(),
                    summary = "${active.size} smartphone telemetry sources active; ${missing.size} external hardware sensors NOT CONNECTED."
                ),
                safetyLog = safetySupervisor.auditLog.value
            )
        }
    }

    suspend fun evaluateVlaInstruction(
        instruction: String,
        bitmap: Bitmap?,
        intelligenceMode: IntelligenceMode,
        network: NetworkState
    ) {
        if (instruction.isBlank()) return
        val taskId = "TASK-${UUID.randomUUID().toString().take(6).uppercase()}"
        val plan = composeTaskPlan(taskId, instruction)

        _uiState.update {
            it.copy(
                isGeneratingVla = true,
                lastVlaError = null,
                activePlan = plan,
                taskProgress = TaskProgressState(
                    taskId = taskId,
                    title = instruction,
                    status = TaskProgressStatus.IN_PROGRESS,
                    currentSubgoal = plan.subgoals.firstOrNull()?.title ?: "Analyze instruction",
                    completedSubgoals = emptyList(),
                    remainingSubgoals = plan.subgoals.map { sg -> sg.title },
                    currentObservation = if (bitmap != null) "Camera frame supplied (${bitmap.width}x${bitmap.height})" else "No camera image supplied",
                    estimatedCompletion = 0.25f,
                    uncertainty = if (bitmap == null) 0.55f else 0.25f,
                    evidenceSummary = "Compositional subgoals decomposed; awaiting perception & safety check."
                )
            )
        }

        val sensorSummary = _uiState.value.fusedSensorFrame.summary
        val onlineResult = hybridIntelligenceManager.generateVlaProposal(
            instruction = instruction,
            sensorSummary = sensorSummary,
            bitmap = bitmap,
            mode = intelligenceMode,
            network = network
        )

        val proposal = onlineResult.getOrElse {
            buildDeterministicVlaProposal(taskId, instruction, bitmap != null, sensorSummary)
        }

        val safety = safetySupervisor.validateAiActionProposal(proposal.proposedActionCategory)
        val prediction = buildWorldModelPrediction(proposal)
        val motionPlan = buildMotionPlan(instruction)

        val completed = plan.subgoals.filter {
            it.capabilityStatus == CapabilityImplementationStatus.IMPLEMENTED
        }.map { it.title }
        val remaining = plan.subgoals.filter {
            it.capabilityStatus != CapabilityImplementationStatus.IMPLEMENTED
        }.map { it.title }

        val finalStatus = when {
            !safety.approved -> TaskProgressStatus.FAILED
            plan.hasHardwareGap -> TaskProgressStatus.REQUIRES_REVIEW
            bitmap == null && "image" in instruction.lowercase() -> TaskProgressStatus.WAITING
            else -> TaskProgressStatus.COMPLETED
        }

        _uiState.update { current ->
            current.copy(
                isGeneratingVla = false,
                activeProposal = proposal,
                worldPrediction = prediction,
                motionPlan = motionPlan,
                safetyLog = safetySupervisor.auditLog.value,
                taskProgress = TaskProgressState(
                    taskId = taskId,
                    title = instruction,
                    status = finalStatus,
                    currentSubgoal = remaining.firstOrNull() ?: "Finished software steps",
                    completedSubgoals = completed,
                    remainingSubgoals = remaining,
                    currentObservation = proposal.currentObservation,
                    estimatedCompletion = completed.size.toFloat() / plan.subgoals.size.coerceAtLeast(1),
                    uncertainty = prediction.uncertainty,
                    evidenceSummary = if (plan.hasHardwareGap) {
                        "Software perception/planning complete. Physical actuation requires motor controller."
                    } else {
                        "Verified against local capability registry and Safety Supervisor."
                    },
                    failureReason = if (!safety.approved) safety.reason else null
                )
            )
        }
    }

    fun navigateVirtualRobotTo(entity: VirtualEntity) {
        _uiState.update { current ->
            val map = current.virtualMap
            val steps = 5
            val path = (0..steps).map { i ->
                val t = i / steps.toFloat()
                (map.robotX + (entity.x - map.robotX) * t) to (map.robotY + (entity.y - map.robotY) * t)
            }
            val dist = hypot((entity.x - map.robotX).toDouble(), (entity.y - map.robotY).toDouble())
            current.copy(
                virtualMap = map.copy(
                    robotX = entity.x,
                    robotY = entity.y,
                    goalX = entity.x,
                    goalY = entity.y,
                    plannedPath = path,
                    navigationStatus = "SIMULATED: Moved virtual marker to ${entity.label} (dist=${"%.2f".format(dist)}u). Physical SLAM not active."
                ),
                motionPlan = MotionPlanProposal(
                    planId = "MP-${UUID.randomUUID().toString().take(5).uppercase()}",
                    highLevelGoal = "Virtual approach to ${entity.label}",
                    waypoints = path.mapIndexed { idx, p -> "W$idx (${"%.2f".format(p.first)}, ${"%.2f".format(p.second)})" },
                    controllerStatus = "SIMULATED ONLY — Requires validated external microcontroller",
                    blockedPhysicalExecution = true
                )
            )
        }
    }

    fun cancelActiveTask() {
        _uiState.update { current ->
            current.copy(
                taskProgress = current.taskProgress.copy(
                    status = TaskProgressStatus.CANCELLED,
                    evidenceSummary = "Cancelled explicitly by user."
                )
            )
        }
    }

    private fun composeTaskPlan(taskId: String, instruction: String): CompositionalTaskPlan {
        val lower = instruction.lowercase()
        val subgoals = when {
            "find" in lower || "red" in lower || "object" in lower || "look" in lower -> listOf(
                SubgoalNode(1, "Observe environment via CameraX", "Camera Vision", CapabilityImplementationStatus.IMPLEMENTED, true),
                SubgoalNode(2, "Identify candidate objects & color", "Gemini Vision / Perception", CapabilityImplementationStatus.IMPLEMENTED, true),
                SubgoalNode(3, "Estimate spatial distance", "Ultrasonic / Depth Sensor", CapabilityImplementationStatus.UNAVAILABLE, false),
                SubgoalNode(4, "Report visual finding to user", "TTS & Display UI", CapabilityImplementationStatus.IMPLEMENTED, true)
            )
            "move" in lower || "go" in lower || "navigate" in lower -> listOf(
                SubgoalNode(1, "Plan virtual 2D route", "Virtual Map Simulator", CapabilityImplementationStatus.SIMULATED, true),
                SubgoalNode(2, "Validate motion safety bounds", "Safety Supervisor", CapabilityImplementationStatus.IMPLEMENTED, true),
                SubgoalNode(3, "Send PWM motor signals", "External Microcontroller", CapabilityImplementationStatus.UNAVAILABLE, false)
            )
            else -> listOf(
                SubgoalNode(1, "Parse instruction & context", "Intent & VLA Engine", CapabilityImplementationStatus.IMPLEMENTED, true),
                SubgoalNode(2, "Check Safety Supervisor policy", "Safety Supervisor", CapabilityImplementationStatus.IMPLEMENTED, true),
                SubgoalNode(3, "Execute approved software response", "Display / Voice", CapabilityImplementationStatus.IMPLEMENTED, true)
            )
        }
        return CompositionalTaskPlan(
            taskId = taskId,
            instruction = instruction,
            subgoals = subgoals,
            hasHardwareGap = subgoals.any { it.capabilityStatus == CapabilityImplementationStatus.UNAVAILABLE }
        )
    }

    private fun buildDeterministicVlaProposal(
        taskId: String,
        instruction: String,
        hasImage: Boolean,
        sensorSummary: String
    ): VlaActionProposal {
        val lower = instruction.lowercase()
        val category = when {
            "move" in lower || "drive" in lower || "navigate" in lower -> "SIMULATED_NAVIGATE"
            "brightness" in lower || "theme" in lower -> "DISPLAY_ADJUST"
            "find" in lower || "see" in lower || "look" in lower -> "PERCEIVE"
            else -> "REPORT_HARDWARE_GAP"
        }
        return VlaActionProposal(
            taskId = taskId,
            currentObservation = if (hasImage) "Camera frame available; $sensorSummary" else "No camera frame; $sensorSummary",
            interpretedObjective = instruction,
            proposedActionCategory = category,
            requiredCapabilities = listOf("SafetySupervisor", if (hasImage) "CameraVision" else "OfflineIntentEngine"),
            expectedOutcome = "Structured V1+ action plan evaluated safely without unverified motor signals.",
            preconditions = listOf("Safety Supervisor approval", "Hardware availability check"),
            confidence = if (hasImage) 0.78f else 0.62f,
            safetyValidationRequired = true,
            sourceModel = "Offline Deterministic VLA Planner"
        )
    }

    private fun buildWorldModelPrediction(proposal: VlaActionProposal): WorldModelPrediction {
        val isNav = proposal.proposedActionCategory == "SIMULATED_NAVIGATE"
        return WorldModelPrediction(
            proposalId = proposal.taskId,
            predictedState = if (isNav) {
                "Virtual robot advances in simulation arena; physical chassis remains stationary."
            } else {
                "Software UI / Voice state updates to reflect '${proposal.interpretedObjective}'."
            },
            expectedOutcome = proposal.expectedOutcome,
            uncertainty = if (isNav) 0.68f else 0.22f,
            concerns = if (isNav) {
                listOf("No physical distance sensor or wheel encoders connected", "Physical obstacles cannot be detected continuously")
            } else {
                listOf("Prediction is unvalidated against physical actuators")
            },
            alternatives = listOf("Use Vision Camera capture for explicit scene check", "Inspect Virtual Arena simulation"),
            isValidated = false
        )
    }

    private fun buildMotionPlan(instruction: String): MotionPlanProposal = MotionPlanProposal(
        planId = "MP-${UUID.randomUUID().toString().take(5).uppercase()}",
        highLevelGoal = instruction,
        waypoints = listOf("Start (0.50, 0.50)", "Safety Gate Check", "Target Evaluation"),
        controllerStatus = "NOT CONNECTED — Low-level microcontroller required for physical motion",
        blockedPhysicalExecution = true
    )

    private fun buildInitialSkills(): List<RobotSkillDefinition> = listOf(
        RobotSkillDefinition(
            "Display & Enclosure Control",
            "Adjust app brightness, polarity, accent, orientation, full-screen, and dark overlay.",
            "Android Window API",
            "Brightness %, Theme, Orientation",
            "Updated DisplayState",
            CapabilityImplementationStatus.IMPLEMENTED,
            "Never pretends to power off hardware screen",
            "Unit + Manual Verified"
        ),
        RobotSkillDefinition(
            "Voice & Local Command Engine",
            "SpeechRecognizer push-to-talk, TTS output, deterministic intent routing.",
            "RECORD_AUDIO (optional), TTS",
            "Spoken or typed command",
            "CommandResult + Speech",
            CapabilityImplementationStatus.IMPLEMENTED,
            "Explicit tap-to-listen; no silent recording",
            "Unit Tested"
        ),
        RobotSkillDefinition(
            "Camera Vision Understanding",
            "CameraX single-frame capture + Gemini Vision scene analysis.",
            "CAMERA permission + Online AI",
            "Explicit shutter capture",
            "Text description",
            CapabilityImplementationStatus.IMPLEMENTED,
            "No continuous streaming; immediate release on exit",
            "Implemented"
        ),
        RobotSkillDefinition(
            "Differential Drive Locomotion",
            "Forward, backward, turn, and E-Stop commands.",
            "ESP32/Arduino + Motor Driver",
            "Velocity / Direction packet",
            "Virtual Pose (Sim)",
            CapabilityImplementationStatus.SIMULATED,
            "Mandatory SafetySupervisor + E-Stop",
            "Simulated Only"
        ),
        RobotSkillDefinition(
            "Physical SLAM & Obstacle Avoidance",
            "Real-time 2D/3D mapping and autonomous navigation.",
            "LiDAR / Depth / Wheel Encoders",
            "Scan stream",
            "Occupancy Grid",
            CapabilityImplementationStatus.UNAVAILABLE,
            "Hardware-level emergency stop required",
            "Architecture Ready"
        )
    )
}
