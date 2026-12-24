package com.example.handsfree

enum class HandsFreeActionType(val description: String) {
    OPEN_APP("Open an installed app by name"),
    SWITCH_APP("Open recent apps switcher"),
    CLOSE_CURRENT_APP("Leave current app and return to home screen"),
    SCROLL_DOWN("Scroll down once"),
    SCROLL_UP("Scroll up once"),
    SCROLL_SLOW_DOWN("Continuously scroll down slowly until user says stop"),
    SCROLL_SLOW_UP("Continuously scroll up slowly until user says stop"),
    SCROLL_FAST_DOWN("Scroll down fast"),
    SCROLL_FAST_UP("Scroll up fast"),
    STOP_ALL("Immediately stop scrolling, listening actions, and speech"),
    TAP_BY_NAME("Tap an on-screen button or text by label"),
    TAP_BY_NUMBER("Tap a numbered on-screen button by index"),
    TYPE_TEXT("Type dictated text into focused or editable input"),
    SEARCH_TEXT("Type text and submit search"),
    DELETE_TEXT("Delete last word or clear editable input"),
    BACK("Press system Back"),
    HOME("Press system Home"),
    VOLUME_UP("Increase media volume"),
    VOLUME_DOWN("Decrease media volume"),
    VOLUME_MUTE("Mute volume"),
    MEDIA_PLAY("Play current media"),
    MEDIA_PAUSE("Pause current media"),
    MEDIA_NEXT("Skip to next video or track"),
    MEDIA_PREVIOUS("Go to previous video or track"),
    SHOW_NUMBERS("Show numbered overlay badges on clickable screen buttons"),
    HIDE_NUMBERS("Hide numbered overlay badges"),
    ASK_CLARIFICATION("Ask one short clarifying question"),
    SPEAK_REPLY("Speak a brief helpful answer")
}

data class ScreenElementNode(
    val index: Int,
    val label: String,
    val viewId: String?,
    val className: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val isClickable: Boolean,
    val isEditable: Boolean,
    val isSensitive: Boolean = false
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

data class ScreenSnapshot(
    val packageName: String,
    val appLabel: String,
    val elements: List<ScreenElementNode>,
    val hasSensitiveFields: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

data class PlannedDeviceAction(
    val type: HandsFreeActionType,
    val target: String = "",
    val text: String = "",
    val numberIndex: Int? = null,
    val spokenReply: String = "",
    val requiresConfirmation: Boolean = false,
    val confirmationPrompt: String? = null
)

data class PendingConfirmation(
    val actions: List<PlannedDeviceAction>,
    val prompt: String
)

data class HandsFreeConversationMemory(
    val currentAppPackage: String = "",
    val currentAppName: String = "",
    val lastScreenSummary: String = "",
    val lastRobotQuestion: String? = null,
    val lastTarget: String? = null,
    val lastActionType: HandsFreeActionType? = null
)

data class HandsFreeServiceStatus(
    val isServiceRunning: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isOverlayPermissionGranted: Boolean = false,
    val isAlwaysListeningActive: Boolean = false,
    val wakeWordRequired: Boolean = false,
    val isListeningNow: Boolean = false,
    val isContinuousScrolling: Boolean = false,
    val scrollDirectionLabel: String = "",
    val numbersOverlayVisible: Boolean = false,
    val currentAppLabel: String = "ROBOCORE",
    val lastHeardSpeech: String = "",
    val lastExecutedAction: String = "Ready",
    val lastSpokenReply: String = "",
    val pendingConfirmation: PendingConfirmation? = null,
    val detectedElements: List<ScreenElementNode> = emptyList()
)
