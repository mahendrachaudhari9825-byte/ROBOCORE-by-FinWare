package com.example.model

enum class CommandIntentCategory {
    DISPLAY,
    FACE,
    VOICE,
    CAMERA,
    AI,
    SYSTEM,
    TIME,
    DATE,
    NETWORK,
    BATTERY,
    HARDWARE,
    SETTINGS,
    ROBOT_MODE,
    DIAGNOSTICS,
    IDENTITY,
    ROUTINE,
    TIMER_ALARM,
    MATH_CONVERSION,
    SENSORS_TORCH,
    COMPANION_FUN,
    MEDIA_AUDIO
}

enum class ConfirmationPolicy {
    DIRECT,
    CONFIRM_FOR_CONSEQUENTIAL,
    SYSTEM_PERMISSION_REDIRECT
}

enum class CommandClassification(val label: String) {
    DISPLAY_COMMAND("Display command"),
    LOCAL_DEVICE_COMMAND("Local device command"),
    QUESTION("Local status question"),
    AI_CONVERSATION("Online AI conversation"),
    AMBIGUOUS_COMMAND("Ambiguous command"),
    UNSUPPORTED_REQUEST("Unsupported request")
}

enum class ExecutionStatus(val label: String) {
    PENDING("Pending"),
    SUCCESS("Success"),
    CLARIFICATION_NEEDED("Clarification Needed"),
    PERMISSION_REQUIRED("Permission Required"),
    BLOCKED_BY_SAFETY("Blocked by Safety Supervisor"),
    UNSUPPORTED("Unsupported"),
    FAILED("Failed")
}

data class RobotCommand(
    val id: String,
    val displayName: String,
    val category: CommandIntentCategory,
    val aliases: List<String>,
    val requiredParams: List<String> = emptyList(),
    val permissionRequirement: String? = null,
    val confirmationPolicy: ConfirmationPolicy = ConfirmationPolicy.DIRECT,
    val responseTemplate: String,
    val offlineAvailable: Boolean = true
)

data class RobotCommandResult(
    val commandReceived: String,
    val normalizedInput: String,
    val commandId: String?,
    val classification: CommandClassification,
    val executionDetail: String,
    val responseText: String,
    val status: ExecutionStatus,
    val timestampMs: Long = System.currentTimeMillis()
)

data class CommandHistoryItem(
    val id: Long = 0,
    val commandReceived: String,
    val classification: String,
    val executionDetail: String,
    val status: String,
    val timestampMs: Long = System.currentTimeMillis()
)
