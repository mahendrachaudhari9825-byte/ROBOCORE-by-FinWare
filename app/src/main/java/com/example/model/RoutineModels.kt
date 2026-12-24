package com.example.model

enum class RoutineActionType(val label: String) {
    SET_EXPRESSION("Set Eye Expression"),
    SET_THEME_POLARITY("Set Dark/Light Mode"),
    SET_BRIGHTNESS("Set App Brightness"),
    SET_ORIENTATION("Set Orientation"),
    SET_FULLSCREEN("Toggle Full-Screen"),
    SET_KEEP_AWAKE("Keep Screen Awake"),
    SET_ANIMATION_SPEED("Set Animation Speed"),
    SET_DISPLAY_PROFILE("Apply Display Profile"),
    SPEAK_TEXT("Speak Response"),
    REPORT_TIME_BATTERY("Speak Time & Battery"),
    DEVICE_LAUNCH_APP("TV/Device: Launch App"),
    DEVICE_SET_VOLUME("TV/Device: Volume Action"),
    DEVICE_SEARCH("TV/Device: Search Content")
}

data class RoutineAction(
    val type: RoutineActionType,
    val parameter: String
)

data class Routine(
    val id: String,
    val name: String,
    val triggerPhrase: String,
    val enabled: Boolean = true,
    val isPreset: Boolean = false,
    val actions: List<RoutineAction>,
    val scheduleLabel: String = "",
    val targetDeviceId: String = ""
)
