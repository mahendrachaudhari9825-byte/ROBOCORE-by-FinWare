package com.example.model

enum class CapabilityImplementationStatus(val label: String) {
    IMPLEMENTED("Implemented"),
    SIMULATED("Simulated"),
    UNAVAILABLE("Hardware Required")
}

enum class TaskProgressStatus(val label: String) {
    NOT_STARTED("NOT STARTED"),
    IN_PROGRESS("IN PROGRESS"),
    WAITING("WAITING"),
    REQUIRES_REVIEW("REQUIRES REVIEW"),
    COMPLETED("COMPLETED"),
    FAILED("FAILED"),
    CANCELLED("CANCELLED")
}

data class VlaActionProposal(
    val taskId: String,
    val currentObservation: String,
    val interpretedObjective: String,
    val proposedActionCategory: String,
    val requiredCapabilities: List<String>,
    val expectedOutcome: String,
    val preconditions: List<String>,
    val confidence: Float,
    val safetyValidationRequired: Boolean,
    val sourceModel: String
)

data class SubgoalNode(
    val index: Int,
    val title: String,
    val requiredCapability: String,
    val capabilityStatus: CapabilityImplementationStatus,
    val isCompleted: Boolean = false
)

data class CompositionalTaskPlan(
    val taskId: String,
    val instruction: String,
    val subgoals: List<SubgoalNode>,
    val hasHardwareGap: Boolean
)

data class WorldModelPrediction(
    val proposalId: String,
    val predictedState: String,
    val expectedOutcome: String,
    val uncertainty: Float,
    val concerns: List<String>,
    val alternatives: List<String>,
    val isValidated: Boolean = false
)

data class TaskProgressState(
    val taskId: String = "none",
    val title: String = "No active embodied task",
    val status: TaskProgressStatus = TaskProgressStatus.NOT_STARTED,
    val currentSubgoal: String = "Waiting for instruction",
    val completedSubgoals: List<String> = emptyList(),
    val remainingSubgoals: List<String> = emptyList(),
    val currentObservation: String = "No camera frame supplied",
    val estimatedCompletion: Float = 0f,
    val uncertainty: Float = 0f,
    val evidenceSummary: String = "No completion evidence yet",
    val failureReason: String? = null
)

data class FusedSensorFrame(
    val activeSources: List<String>,
    val missingSources: List<String>,
    val conflictNotes: List<String>,
    val summary: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class VirtualEntity(
    val id: String,
    val label: String,
    val x: Float,
    val y: Float,
    val colorTag: String,
    val isObstacle: Boolean
)

data class VirtualMapState(
    val robotX: Float = 0.5f,
    val robotY: Float = 0.5f,
    val robotHeadingDeg: Float = 0f,
    val goalX: Float? = null,
    val goalY: Float? = null,
    val plannedPath: List<Pair<Float, Float>> = emptyList(),
    val entities: List<VirtualEntity> = emptyList(),
    val navigationStatus: String = "SIMULATED VIRTUAL MAP ONLY (No Physical SLAM)"
)

data class MotionPlanProposal(
    val planId: String,
    val highLevelGoal: String,
    val waypoints: List<String>,
    val controllerStatus: String = "Requires validated external microcontroller",
    val blockedPhysicalExecution: Boolean = true
)

data class SafetyValidationResult(
    val actionName: String,
    val approved: Boolean,
    val reason: String,
    val requiresUserConfirmation: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

data class SimulatedRobotAgent(
    val robotId: String,
    val name: String,
    val capabilities: List<String>,
    val status: String,
    val assignedTask: String,
    val communicationStatus: String,
    val completionPercent: Int
)

data class RobotSkillDefinition(
    val skillName: String,
    val description: String,
    val requirements: String,
    val inputParameters: String,
    val output: String,
    val implementationStatus: CapabilityImplementationStatus,
    val safetyRequirements: String,
    val testStatus: String
)

data class EmbodiedUiState(
    val activeProposal: VlaActionProposal? = null,
    val activePlan: CompositionalTaskPlan? = null,
    val worldPrediction: WorldModelPrediction? = null,
    val taskProgress: TaskProgressState = TaskProgressState(),
    val fusedSensorFrame: FusedSensorFrame = FusedSensorFrame(
        activeSources = listOf("Android Battery", "Android Clock", "Android Network"),
        missingSources = listOf("Ultrasonic", "IMU", "Wheel Encoders", "LiDAR/SLAM"),
        conflictNotes = emptyList(),
        summary = "Phone-only telemetry active. External robotics sensors not connected."
    ),
    val virtualMap: VirtualMapState = VirtualMapState(
        entities = listOf(
            VirtualEntity("obj_red", "Red Block (Sim)", 0.78f, 0.28f, "RED", isObstacle = false),
            VirtualEntity("obs_wall", "Box Obstacle (Sim)", 0.55f, 0.42f, "AMBER", isObstacle = true),
            VirtualEntity("obj_dock", "Dock Marker (Sim)", 0.20f, 0.78f, "CYAN", isObstacle = false)
        )
    ),
    val motionPlan: MotionPlanProposal? = null,
    val safetyLog: List<SafetyValidationResult> = emptyList(),
    val multiRobotFleet: List<SimulatedRobotAgent> = listOf(
        SimulatedRobotAgent(
            "ROBOCORE-01", "ROBOCORE Primary (This Phone)",
            listOf("Voice", "Camera Vision", "VLA Planning", "Display UI"),
            "Active (Simulation)", "Standby / Monitoring", "Local Host", 100
        ),
        SimulatedRobotAgent(
            "ROVER-NODE-02", "Future Motor Base (Sim)",
            listOf("Differential Drive", "Ultrasonic"),
            "Simulated Offline", "Unassigned", "Not Connected", 0
        )
    ),
    val skillRegistry: List<RobotSkillDefinition> = emptyList(),
    val isGeneratingVla: Boolean = false,
    val lastVlaError: String? = null
)
