package com.example.model

enum class RobotMode(val label: String) {
    DASHBOARD("Dashboard"),
    FULLSCREEN_ROBOT("Robot Display"),
    VOICE_COMMAND("Voice & Command"),
    VISION("Vision Camera"),
    DISPLAY_CONTROL("Display & Calibration"),
    CONTROL_HARDWARE("Hardware & VLA"),
    SETTINGS_DIAGNOSTICS("Settings & Diagnostics")
}

enum class RobotExpression(val label: String) {
    NEUTRAL("Neutral"),
    HAPPY("Happy"),
    CURIOUS("Curious"),
    LISTENING("Listening"),
    THINKING("Thinking"),
    SPEAKING("Speaking"),
    CONFUSED("Confused"),
    SURPRISED("Surprised"),
    SLEEPY("Sleepy"),
    ALERT("Alert"),
    ERROR("Error"),
    OFFLINE("Offline"),
    SUCCESS("Success"),
    STANDBY("Standby")
}

enum class GazeDirection {
    CENTER,
    LEFT,
    RIGHT,
    UP,
    DOWN
}

enum class EyeStyle(val id: String, val displayName: String, val description: String) {
    MINIMAL_GEOMETRIC("style_a", "Style A: Geometric", "Minimalist chamfered geometric lenses"),
    SOFT_EXPRESSIVE("style_b", "Style B: Expressive", "Soft rounded eyes with responsive eyelids"),
    FUTURISTIC_ROBOTIC("style_c", "Style C: Cybernetic", "Segmented futuristic visor optics")
}

enum class ThemeAccent(val id: String, val displayName: String) {
    CYAN("cyan", "Cyan"),
    BLUE("blue", "Soft Blue"),
    GREEN("green", "Emerald"),
    AMBER("amber", "Amber"),
    MAGENTA("magenta", "Neon Magenta"),
    VIOLET("violet", "Holo Violet")
}

enum class StudioPalette(val id: String, val displayName: String, val tagline: String) {
    CYBER_STUDIO("cyber", "Cyber Studio", "Electric cyan, deep indigo & neon magenta"),
    SYNTHWAVE_PRISM("synthwave", "Synthwave Prism", "Cinema violet, coral rose & aqua glow"),
    HOLO_EMERALD("holo_emerald", "Holo Emerald", "Bioluminescent emerald, teal & cobalt"),
    SOLAR_PLASMA("solar_plasma", "Solar Plasma", "Molten amber, crimson & electric teal")
}

enum class CompanionMood(val label: String) {
    ENERGETIC("Energetic"),
    CONTENT("Content"),
    CURIOUS("Curious"),
    PLAYFUL("Playful"),
    SLEEPY("Sleepy"),
    ALERT("Alert")
}

enum class ThemePolarity(val id: String, val displayName: String) {
    DARK("dark", "Dark"),
    LIGHT("light", "Light")
}

enum class BackgroundStyle(val id: String, val displayName: String) {
    DEEP_CHARCOAL("charcoal", "Cinema Studio"),
    OBSIDIAN_GRID("grid", "Holo Grid"),
    PURE_BLACK("black", "Deep Obsidian")
}

enum class OrientationPreference(val id: String, val displayName: String) {
    LANDSCAPE("landscape", "Landscape"),
    PORTRAIT("portrait", "Portrait"),
    AUTO("auto", "Auto")
}

enum class DisplayProfile(val id: String, val displayName: String, val summary: String) {
    NORMAL("normal", "Normal", "Balanced face, telemetry, and animations"),
    NIGHT("night", "Night", "Dim app brightness, dark palette, reduced motion"),
    PRESENTATION("presentation", "Presentation", "Full-screen face with minimal chrome"),
    LOW_POWER("low_power", "Low Power", "Reduced animation frequency for Redmi 7A battery"),
    STANDBY("standby", "Standby", "Calm standby face with low activity"),
    DARK_DISPLAY("dark_display", "Dark Display", "In-app black screen overlay; tap to wake")
}

enum class DashboardDensity(val id: String, val displayName: String) {
    STANDARD("standard", "Standard"),
    COMPACT("compact", "Compact")
}

enum class SpeakingStyle(val id: String, val displayName: String) {
    STANDARD("standard", "Standard"),
    FRIENDLY("friendly", "Friendly"),
    TECHNICAL("technical", "Technical"),
    CONCISE("concise", "Concise")
}

enum class IntelligenceMode(val id: String, val displayName: String) {
    HYBRID("hybrid", "Hybrid (Offline + Gemini)"),
    OFFLINE_ONLY("offline", "Offline Brain Only"),
    ONLINE_PREFERRED("online", "Online AI Preferred")
}

enum class SpeechOutputState {
    IDLE,
    SPEAKING,
    UNAVAILABLE,
    MUTED
}

enum class ListeningState {
    IDLE,
    LISTENING,
    PROCESSING,
    UNAVAILABLE,
    PERMISSION_REQUIRED
}

enum class AIState(val label: String) {
    READY_OFFLINE("Offline Ready"),
    READY_ONLINE("Gemini Ready"),
    THINKING("Thinking"),
    UNAVAILABLE("AI Unavailable"),
    DISABLED("Offline Mode")
}

enum class CameraState(val label: String) {
    CLOSED("Closed"),
    PERMISSION_REQUIRED("Permission Needed"),
    ACTIVE_PREVIEW("Active"),
    CAPTURED("Photo Ready"),
    UNAVAILABLE("Unavailable"),
    ERROR("Camera Error")
}

data class NetworkState(
    val isConnected: Boolean = false,
    val isWifi: Boolean = false,
    val transportLabel: String = "Offline"
)

data class BatteryStatus(
    val percentage: Int = -1,
    val isCharging: Boolean = false,
    val statusLabel: String = "Reading..."
)

data class DisplayState(
    val appBrightness: Float = 0.75f,
    val isFullScreen: Boolean = false,
    val keepScreenAwake: Boolean = true,
    val isDarkOverlayActive: Boolean = false,
    val orientation: OrientationPreference = OrientationPreference.LANDSCAPE,
    val activeProfile: DisplayProfile = DisplayProfile.NORMAL,
    val showCalibrationGrid: Boolean = false,
    val showBoundaryTest: Boolean = false,
    val showCenterMarker: Boolean = false,
    val canWriteSystemSettings: Boolean = false
)

data class VoiceSession(
    val isActive: Boolean = false,
    val partialTranscript: String = "",
    val lastTranscript: String = "",
    val confidence: Float = 0f,
    val languageTag: String = "en-US",
    val isSpeechRecognizerAvailable: Boolean = true,
    val isTtsReady: Boolean = false
)

data class SpeechRecognitionResult(
    val transcript: String,
    val confidence: Float,
    val isFinal: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

data class PermissionStatus(
    val micGranted: Boolean = false,
    val cameraGranted: Boolean = false,
    val micRationaleNeeded: Boolean = false,
    val cameraRationaleNeeded: Boolean = false,
    val micPermanentlyDenied: Boolean = false,
    val cameraPermanentlyDenied: Boolean = false
)

data class VisionCapture(
    val id: String,
    val width: Int,
    val height: Int,
    val timestampMs: Long,
    val lensFacingLabel: String,
    val analysisText: String? = null
)

sealed interface AIRequestState {
    data object Idle : AIRequestState
    data object Loading : AIRequestState
    data class Streaming(val partialText: String) : AIRequestState
    data class Success(val text: String, val modelUsed: String) : AIRequestState
    data class Error(val error: RobocoreError) : AIRequestState
}

data class FacePreferences(
    val eyeStyle: EyeStyle = EyeStyle.SOFT_EXPRESSIVE,
    val eyeColorHex: Long = 0xFF00E5FF,
    val eyeSizeScale: Float = 1.0f,
    val eyeSpacingScale: Float = 1.0f,
    val blinkSpeedMultiplier: Float = 1.0f,
    val expressionIntensity: Float = 1.0f,
    val animationsEnabled: Boolean = true,
    val eyesClosedManually: Boolean = false
)

data class DisplayPreferences(
    val polarity: ThemePolarity = ThemePolarity.DARK,
    val accent: ThemeAccent = ThemeAccent.CYAN,
    val studioPalette: StudioPalette = StudioPalette.CYBER_STUDIO,
    val chromaticGradientsEnabled: Boolean = true,
    val backgroundStyle: BackgroundStyle = BackgroundStyle.DEEP_CHARCOAL,
    val appBrightness: Float = 0.75f,
    val orientation: OrientationPreference = OrientationPreference.LANDSCAPE,
    val fullScreenDefault: Boolean = false,
    val keepScreenAwake: Boolean = true,
    val defaultProfile: DisplayProfile = DisplayProfile.NORMAL,
    val dashboardDensity: DashboardDensity = DashboardDensity.STANDARD,
    val hideDashboardLabels: Boolean = false
)

data class VoicePreferences(
    val voiceEnabled: Boolean = true,
    val speakResponses: Boolean = true,
    val showTextResponse: Boolean = true,
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val languageTag: String = "en-US",
    val speakingStyle: SpeakingStyle = SpeakingStyle.STANDARD,
    val handsFreeLoopEnabled: Boolean = false,
    val chimesEnabled: Boolean = true
)

data class IntelligencePreferences(
    val mode: IntelligenceMode = IntelligenceMode.HYBRID,
    val saveConversationHistory: Boolean = true,
    val saveCommandHistory: Boolean = true,
    val proactiveSensorsEnabled: Boolean = true,
    val ambientLightAdaptiveEnabled: Boolean = true
)

data class CalibrationPreferences(
    val faceOffsetX: Float = 0f,
    val faceOffsetY: Float = 0f,
    val dashboardPaddingDp: Int = 8,
    val uiScale: Float = 1.0f,
    val safeMarginDp: Int = 4
)

data class RobocorePreferences(
    val face: FacePreferences = FacePreferences(),
    val display: DisplayPreferences = DisplayPreferences(),
    val voice: VoicePreferences = VoicePreferences(),
    val intelligence: IntelligencePreferences = IntelligencePreferences(),
    val calibration: CalibrationPreferences = CalibrationPreferences()
)

sealed class RobocoreError(
    val category: String,
    val code: String,
    val userMessage: String,
    val recoveryHint: String
) {
    data object MicrophonePermissionDenied : RobocoreError(
        "VOICE", "MIC_PERM_DENIED",
        "Microphone permission is required for voice commands.",
        "Grant Microphone permission in the prompt or system settings, or use manual text input."
    )

    data object CameraPermissionDenied : RobocoreError(
        "CAMERA", "CAM_PERM_DENIED",
        "Camera permission is required for Vision mode.",
        "Grant Camera permission when prompted or in Android app settings."
    )

    data object SpeechRecognitionUnavailable : RobocoreError(
        "VOICE", "STT_UNAVAILABLE",
        "No compatible Android speech recognition service was found on this device.",
        "Use the manual command input field or install/enable Google Speech Services."
    )

    data class SpeechRecognitionTimeout(val detail: String) : RobocoreError(
        "VOICE", "STT_TIMEOUT",
        "Didn't catch that: $detail",
        "Tap Listen and speak clearly within a few seconds."
    )

    data class TtsInitializationFailure(val detail: String) : RobocoreError(
        "VOICE", "TTS_INIT_FAILED",
        "Text-to-Speech unavailable: $detail",
        "Visual responses remain active. Check Android TTS engine in device settings."
    )

    data object NoNetworkConnection : RobocoreError(
        "NETWORK", "NO_NETWORK",
        "No internet connection detected.",
        "Offline Brain commands work normally. Connect to Wi-Fi for Gemini AI."
    )

    data class AiServiceUnavailable(val detail: String) : RobocoreError(
        "AI", "AI_UNAVAILABLE",
        "Online AI unavailable: $detail",
        "Using Offline Brain for local commands. Verify Wi-Fi and App Check status."
    )

    data object AiRequestTimeout : RobocoreError(
        "AI", "AI_TIMEOUT",
        "AI request timed out before completing.",
        "Check connection quality and tap Retry, or switch to Offline mode."
    )

    data class InvalidAiResponse(val detail: String) : RobocoreError(
        "AI", "AI_INVALID_RESPONSE",
        "Received an unreadable AI response: $detail",
        "Please rephrase or retry your request."
    )

    data class UnsupportedCommand(val commandText: String) : RobocoreError(
        "APPLICATION", "UNSUPPORTED_CMD",
        "\"$commandText\" is not a supported command.",
        "Check supported commands in Voice & Command Centre or ask in Online AI mode."
    )

    data class CameraInitFailure(val detail: String) : RobocoreError(
        "CAMERA", "CAM_INIT_FAILED",
        "Camera failed to start: $detail",
        "Close other camera apps and tap Retry."
    )

    data class LocalStorageFailure(val detail: String) : RobocoreError(
        "STORAGE", "STORAGE_FAILED",
        "Local storage error: $detail",
        "Check available device storage on Redmi 7A."
    )

    data class HardwareConnectionFailure(val detail: String) : RobocoreError(
        "HARDWARE", "HW_CONN_FAILED",
        "Hardware connection unavailable: $detail",
        "Physical hardware is not attached yet. Simulation mode remains active."
    )

    data class InvalidRoutine(val detail: String) : RobocoreError(
        "APPLICATION", "INVALID_ROUTINE",
        "Routine cannot run: $detail",
        "Edit the routine actions in the Command Centre."
    )

    data class DisplaySettingFailure(val detail: String) : RobocoreError(
        "DISPLAY", "DISPLAY_FAILED",
        "Display control notice: $detail",
        "App-window controls remain active even without system WRITE_SETTINGS."
    )
}

data class SystemBanner(
    val id: String,
    val message: String,
    val isWarning: Boolean = false
)

data class ConversationMessage(
    val id: Long = 0,
    val isUser: Boolean,
    val text: String,
    val sourceLabel: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class DiagnosticEntry(
    val id: Long = 0,
    val category: String,
    val severity: String,
    val code: String,
    val message: String,
    val recoveryHint: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class SensorReflexTelemetry(
    val accelAvailable: Boolean = false,
    val lightAvailable: Boolean = false,
    val torchSupported: Boolean = false,
    val isTorchOn: Boolean = false,
    val ambientLux: Float? = null,
    val tiltX: Float = 0f,
    val tiltY: Float = 0f,
    val isShaken: Boolean = false,
    val mood: CompanionMood = CompanionMood.CONTENT,
    val energyLevel: Int = 92,
    val lastSensorEvent: String = "Monitoring enclosure sensors"
)

data class ActiveTimerState(
    val id: String,
    val label: String,
    val remainingSeconds: Int,
    val totalSeconds: Int,
    val isPomodoro: Boolean = false,
    val isStopwatch: Boolean = false,
    val isRunning: Boolean = true
)

data class RobotReminder(
    val id: String,
    val title: String,
    val dueAtMs: Long,
    val dueLabel: String
)

data class RobotState(
    val mode: RobotMode = RobotMode.FULLSCREEN_ROBOT,
    val expression: RobotExpression = RobotExpression.NEUTRAL,
    val gazeDirection: GazeDirection = GazeDirection.CENTER,
    val speechState: SpeechOutputState = SpeechOutputState.IDLE,
    val listeningState: ListeningState = ListeningState.IDLE,
    val aiState: AIState = AIState.READY_OFFLINE,
    val networkState: NetworkState = NetworkState(),
    val cameraState: CameraState = CameraState.CLOSED,
    val displayState: DisplayState = DisplayState(),
    val hardwareState: HardwareConnectionState = HardwareConnectionState(),
    val batteryStatus: BatteryStatus = BatteryStatus(),
    val sensorTelemetry: SensorReflexTelemetry = SensorReflexTelemetry(),
    val activeTimer: ActiveTimerState? = null,
    val remindersCount: Int = 0,
    val totalCommandsAvailable: Int = 0,
    val currentTime: String = "--:--",
    val currentDate: String = "---",
    val voiceSession: VoiceSession = VoiceSession(),
    val lastCommandResult: RobotCommandResult? = null,
    val lastResponseText: String = "ROBOCORE online. 160+ voice tasks & sensors active.",
    val lastAiRequestTime: String = "Never",
    val aiRequestState: AIRequestState = AIRequestState.Idle,
    val permissions: PermissionStatus = PermissionStatus(),
    val activeBanner: SystemBanner? = null,
    val pendingClarification: String? = null
)
