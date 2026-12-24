package com.example

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import androidx.camera.view.PreviewView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.example.ai.RobocoreException
import android.content.Intent
import com.example.commands.LocalCommandRegistry
import com.example.commands.UniversalDeviceCommand
import com.example.commands.UniversalDeviceCommandType
import com.example.core.RobocoreContainer
import com.example.core.SensorReflexEvent
import com.example.devices.TvCommandAction
import com.example.handsfree.HandsFreeServiceStatus
import com.example.handsfree.RobocoreHandsFreeController
import com.example.model.AIRequestState
import com.example.model.ActiveTimerState
import com.example.model.BackgroundStyle
import com.example.model.CalibrationPreferences
import com.example.model.CommandClassification
import com.example.model.CommandHistoryItem
import com.example.model.CompanionMood
import com.example.model.ConversationMessage
import com.example.model.DashboardDensity
import com.example.model.DeviceConnectionStatus
import com.example.model.DeviceControlUiState
import com.example.model.DeviceTaskStatus
import com.example.model.DiagnosticEntry
import com.example.model.DisplayProfile
import com.example.model.EmbodiedUiState
import com.example.model.ExecutionStatus
import com.example.model.EyeStyle
import com.example.model.GazeDirection
import com.example.model.HardwareCommandType
import com.example.model.HardwareConnectionType
import com.example.model.HardwareStatusLabel
import com.example.model.IntelligenceMode
import com.example.model.ListeningState
import com.example.model.OrientationPreference
import com.example.model.RobocoreError
import com.example.model.RobocorePreferences
import com.example.model.RobotCommandResult
import com.example.model.RobotExpression
import com.example.model.RobotMode
import com.example.model.RobotReminder
import com.example.model.RobotState
import com.example.model.Routine
import com.example.model.RoutineActionType
import com.example.model.SensorDataRecord
import com.example.model.SpeakingStyle
import com.example.model.SpeechOutputState
import com.example.model.StudioPalette
import com.example.model.SystemBanner
import com.example.model.ThemeAccent
import com.example.model.ThemePolarity
import com.example.model.UniversalSearchHit
import com.example.model.VirtualEntity
import com.example.model.VisionCapture
import com.example.voice.ChimeType
import com.example.voice.TtsInitStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.random.Random

class RobocoreViewModel(application: Application) : AndroidViewModel(application) {

    val container = RobocoreContainer(application)
    private var activityRef: WeakReference<Activity>? = null
    private var lastShownBannerId: String? = null

    private val _manualExpression = MutableStateFlow<RobotExpression?>(null)
    private val _gazeDirection = MutableStateFlow(GazeDirection.CENTER)
    private val _mode = MutableStateFlow(RobotMode.FULLSCREEN_ROBOT)
    private val _lastResponseText = MutableStateFlow("ROBOCORE V1 online. Offline Brain ready.")
    private val _lastCommandResult = MutableStateFlow<RobotCommandResult?>(null)
    private val _lastAiRequestTime = MutableStateFlow("Never")
    private val _aiRequestState = MutableStateFlow<AIRequestState>(AIRequestState.Idle)
    private val _activeBanner = MutableStateFlow<SystemBanner?>(null)
    private val _pendingClarification = MutableStateFlow<String?>(null)
    private val _lastTranscript = MutableStateFlow("")
    private val _lastConfidence = MutableStateFlow(0f)
    private val _activeTimer = MutableStateFlow<ActiveTimerState?>(null)
    private val _reminders = MutableStateFlow<List<RobotReminder>>(emptyList())
    private val _manualBlinkPulse = MutableStateFlow(0)
    val manualBlinkPulse: StateFlow<Int> = _manualBlinkPulse.asStateFlow()
    private val _touchBurstPulse = MutableStateFlow(0)
    val touchBurstPulse: StateFlow<Int> = _touchBurstPulse.asStateFlow()

    private var timerJob: Job? = null
    private var suppressNextHandsFreeLoop = false

    val preferences: StateFlow<RobocorePreferences> = container.settingsDataStore.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, RobocorePreferences())

    val conversationHistory: StateFlow<List<ConversationMessage>> = container.repository.conversationFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val commandHistory: StateFlow<List<CommandHistoryItem>> = container.repository.commandHistoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val routines: StateFlow<List<Routine>> = container.repository.routinesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val diagnostics: StateFlow<List<DiagnosticEntry>> = container.repository.diagnosticsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val ttsStatus: StateFlow<TtsInitStatus> = container.ttsEngine.initStatus
    val ttsDetail: StateFlow<String> = container.ttsEngine.statusDetail
    val capturedBitmap: StateFlow<Bitmap?> = container.cameraVisionManager.capturedBitmap
    val lastCaptureInfo: StateFlow<VisionCapture?> = container.cameraVisionManager.lastCaptureInfo
    val useFrontCamera: StateFlow<Boolean> = container.cameraVisionManager.useFrontCamera
    val embodiedState: StateFlow<EmbodiedUiState> = container.embodiedEngine.uiState
    val deviceState: StateFlow<DeviceControlUiState> = container.deviceControlEngine.uiState
    val handsFreeStatus: StateFlow<HandsFreeServiceStatus> = RobocoreHandsFreeController.status

    private val _robotState = MutableStateFlow(
        RobotState(totalCommandsAvailable = LocalCommandRegistry.commands.size)
    )
    val robotState: StateFlow<RobotState> = _robotState.asStateFlow()

    init {
        container.systemMonitor.start()
        container.sensorReflexManager.start()
        container.ttsEngine.initialize()

        viewModelScope.launch {
            container.repository.ensureDefaultRoutines()
        }

        // Sync persisted registered TVs/devices from Room into DeviceControlEngine
        viewModelScope.launch {
            container.repository.devicesFlow.collect { savedDevices ->
                container.deviceControlEngine.syncPersistedDevices(savedDevices)
            }
        }

        // Publish structured SensorDataRecord entries combining live phone sensors & honest disconnected hardware slots
        viewModelScope.launch {
            combine(
                container.sensorReflexManager.telemetry,
                container.systemMonitor.batteryStatus,
                container.systemMonitor.networkState,
                container.hardwareManager.state
            ) { reflex, bat, net, hw ->
                val now = System.currentTimeMillis()
                val liveRecords = listOf(
                    SensorDataRecord(
                        sensorId = "phone_imu",
                        sourceName = "Smartphone Accelerometer",
                        timestampMs = now,
                        value = if (reflex.accelAvailable) "X=${"%.2f".format(reflex.tiltX)}, Y=${"%.2f".format(reflex.tiltY)}" else null,
                        unit = "m/s²",
                        isValid = reflex.accelAvailable,
                        confidence = if (reflex.accelAvailable) 0.95f else null,
                        connectionState = if (reflex.accelAvailable) HardwareStatusLabel.CONNECTED else HardwareStatusLabel.NOT_CONNECTED
                    ),
                    SensorDataRecord(
                        sensorId = "phone_light",
                        sourceName = "Ambient Light Sensor",
                        timestampMs = now,
                        value = reflex.ambientLux?.let { "${it.toInt()}" },
                        unit = "lux",
                        isValid = reflex.lightAvailable && reflex.ambientLux != null,
                        confidence = if (reflex.lightAvailable) 0.9f else null,
                        connectionState = if (reflex.lightAvailable) HardwareStatusLabel.CONNECTED else HardwareStatusLabel.NOT_CONNECTED
                    ),
                    SensorDataRecord(
                        sensorId = "phone_battery",
                        sourceName = "Battery Telemetry",
                        timestampMs = now,
                        value = if (bat.percentage >= 0) "${bat.percentage}" else null,
                        unit = "%",
                        isValid = bat.percentage >= 0,
                        confidence = 1.0f,
                        connectionState = HardwareStatusLabel.CONNECTED
                    ),
                    SensorDataRecord(
                        sensorId = "phone_network",
                        sourceName = "Wi-Fi / Network Link",
                        timestampMs = now,
                        value = net.transportLabel,
                        unit = "link",
                        isValid = net.isConnected,
                        confidence = 1.0f,
                        connectionState = if (net.isConnected) HardwareStatusLabel.CONNECTED else HardwareStatusLabel.NOT_CONNECTED
                    )
                )
                val extRecords = hw.sensorRegistry.map { ext ->
                    SensorDataRecord(
                        sensorId = "hw_${ext.sensorType.name.lowercase()}",
                        sourceName = ext.sensorType.displayName,
                        timestampMs = ext.timestampMs ?: now,
                        value = ext.reading,
                        unit = ext.unit,
                        isValid = ext.isValid && ext.reading != null && ext.status == HardwareStatusLabel.CONNECTED,
                        confidence = null,
                        connectionState = ext.status
                    )
                }
                liveRecords + extRecords
            }.collect { records ->
                container.deviceControlEngine.updateSensorRecords(records)
            }
        }

        // Sync live TV + phone + background voice state into unified RobocoreContextBridge
        viewModelScope.launch {
            combine(
                deviceState,
                container.systemMonitor.batteryStatus,
                container.systemMonitor.networkState,
                container.sensorReflexManager.telemetry,
                handsFreeStatus
            ) { dev, bat, net, reflex, hf ->
                val tv = dev.connectedTelevision ?: dev.activeDevice
                com.example.core.UnifiedRobotContext(
                    connectedTvName = tv?.name,
                    connectedTvIp = tv?.ipAddress?.takeIf { it.isNotBlank() },
                    connectedTvStatus = tv?.connectionStatus?.label ?: "Disconnected",
                    isTvRemotePaired = tv?.tvProfile?.isAndroidTvPaired == true || dev.tvPairingState.status == com.example.devices.AndroidTvPairingStatus.PAIRED,
                    activeTvApp = dev.deviceContext.activeAppName,
                    lastTvQuery = dev.deviceContext.lastQuery,
                    lastTvTaskSummary = dev.activeTaskExecution?.summary,
                    tvCapabilitiesSummary = tv?.tvProfile?.probedProtocolsSummary ?: "None",
                    phoneBatteryPercent = bat.percentage,
                    phoneCharging = bat.isCharging,
                    networkLabel = net.transportLabel,
                    ambientLux = reflex.ambientLux?.toInt(),
                    currentPhoneAppLabel = hf.currentAppLabel,
                    backgroundVoiceRunning = hf.isServiceRunning
                )
            }.collect { snap ->
                container.contextBridge.update { cur ->
                    snap.copy(
                        lastUserUtterance = cur.lastUserUtterance,
                        lastAssistantReply = cur.lastAssistantReply,
                        recentTurns = cur.recentTurns
                    )
                }
            }
        }

        // Collect background voice turns & forwarded TV commands into the unified in-app assistant
        viewModelScope.launch {
            container.contextBridge.events.collect { event ->
                when (event) {
                    is com.example.core.SharedVoiceEvent.BackgroundTurn -> {
                        if (event.spokenReply.isNotBlank()) {
                            _lastResponseText.value = event.spokenReply
                        } else if (event.actionSummary.isNotBlank()) {
                            _lastResponseText.value = event.actionSummary
                        }
                        if (preferences.value.intelligence.saveConversationHistory && event.heardText.isNotBlank()) {
                            container.repository.addConversationMessage(isUser = true, text = event.heardText, sourceLabel = "BG Voice")
                            val reply = event.spokenReply.ifBlank { event.actionSummary }
                            if (reply.isNotBlank()) {
                                container.repository.addConversationMessage(isUser = false, text = reply, sourceLabel = "BG Voice (${event.appLabel})")
                            }
                        }
                    }
                    is com.example.core.SharedVoiceEvent.ForwardTvCommand -> {
                        processInput(event.rawTranscript)
                    }
                }
            }
        }

        // Sync preferences to TTS, SynthAudioEngine, and DisplayControlManager
        viewModelScope.launch {
            preferences.collect { prefs ->
                container.synthAudioEngine.enabled = prefs.voice.chimesEnabled
                container.ttsEngine.updateSettings(
                    rate = prefs.voice.speechRate,
                    pitch = prefs.voice.speechPitch,
                    languageTag = prefs.voice.languageTag,
                    muted = !prefs.voice.voiceEnabled || !prefs.voice.speakResponses
                )
                container.displayControlManager.syncFromPreferences(
                    prefs = prefs.display,
                    activity = activityRef?.get(),
                    forceFullScreen = _mode.value == RobotMode.FULLSCREEN_ROBOT
                )
            }
        }

        // Proactive companion reactions to physical motion bumps & ambient lighting changes
        viewModelScope.launch {
            container.sensorReflexManager.events.collect { event ->
                val intel = preferences.value.intelligence
                when (event) {
                    is SensorReflexEvent.ShakeOrBump -> {
                        if (intel.proactiveSensorsEnabled) {
                            _manualExpression.value = RobotExpression.SURPRISED
                            _touchBurstPulse.value++
                            container.synthAudioEngine.play(ChimeType.SURPRISE)
                            _lastResponseText.value = "Whoa! Motion bump detected in enclosure."
                            delay(1800L)
                            container.sensorReflexManager.clearShakeFlag()
                            if (_manualExpression.value == RobotExpression.SURPRISED) {
                                _manualExpression.value = RobotExpression.NEUTRAL
                            }
                        }
                    }
                    is SensorReflexEvent.AmbientDarknessChanged -> {
                        if (intel.ambientLightAdaptiveEnabled) {
                            if (event.isDarkRoom) {
                                _manualExpression.value = RobotExpression.SLEEPY
                                showBannerOnce(
                                    id = "ambient_dark_${event.lux.toInt()}",
                                    message = "Dim environment (${event.lux.toInt()} lx) detected — calm optic mode."
                                )
                            } else if (_manualExpression.value == RobotExpression.SLEEPY) {
                                _manualExpression.value = RobotExpression.NEUTRAL
                            }
                        }
                    }
                }
            }
        }

        // Hands-free continuous conversation loop: reopen SpeechRecognizer after TTS finishes speaking
        viewModelScope.launch {
            container.ttsEngine.utteranceCompletedFlow.collect {
                if (suppressNextHandsFreeLoop) {
                    suppressNextHandsFreeLoop = false
                    return@collect
                }
                if (preferences.value.voice.handsFreeLoopEnabled &&
                    container.permissionManager.hasMicrophonePermission() &&
                    _mode.value != RobotMode.VISION
                ) {
                    delay(480L)
                    if (preferences.value.voice.handsFreeLoopEnabled) {
                        startVoiceListening { }
                    }
                }
            }
        }

        // Keep Embodied sensor fusion in sync with honest smartphone telemetry
        viewModelScope.launch {
            combine(
                container.systemMonitor.networkState,
                container.systemMonitor.batteryStatus,
                capturedBitmap
            ) { net, bat, bmp -> Triple(net, bat, bmp != null) }
                .collect { (net, bat, hasBmp) ->
                    container.embodiedEngine.updateSensorFusion(net, bat, hasBmp)
                }
        }

        // Combine reactive telemetry into single immutable RobotState
        viewModelScope.launch {
            val secondaryTelemetryFlow = combine(
                container.sensorReflexManager.telemetry,
                _activeTimer,
                _reminders
            ) { sensors, timer, reminders -> Triple(sensors, timer, reminders) }

            combine(
                _mode,
                _manualExpression,
                _gazeDirection,
                container.ttsEngine.speechState,
                container.voiceInputEngine.listeningState,
                container.systemMonitor.networkState,
                container.cameraVisionManager.cameraState,
                container.displayControlManager.displayState,
                container.hardwareManager.state,
                container.systemMonitor.batteryStatus,
                container.systemMonitor.currentTime,
                container.systemMonitor.currentDate,
                preferences,
                container.permissionManager.status,
                _aiRequestState,
                _activeBanner,
                secondaryTelemetryFlow
            ) { values ->
                val mode = values[0] as RobotMode
                val manualExpr = values[1] as RobotExpression?
                val gaze = values[2] as GazeDirection
                val speech = values[3] as SpeechOutputState
                val listening = values[4] as ListeningState
                val network = values[5] as com.example.model.NetworkState
                val camera = values[6] as com.example.model.CameraState
                val display = values[7] as com.example.model.DisplayState
                val hardware = values[8] as com.example.model.HardwareConnectionState
                val battery = values[9] as com.example.model.BatteryStatus
                val time = values[10] as String
                val date = values[11] as String
                val prefs = values[12] as RobocorePreferences
                val perms = values[13] as com.example.model.PermissionStatus
                val aiReq = values[14] as AIRequestState
                val banner = values[15] as SystemBanner?
                @Suppress("UNCHECKED_CAST")
                val secondary = values[16] as Triple<com.example.model.SensorReflexTelemetry, ActiveTimerState?, List<RobotReminder>>

                val aiState = if (aiReq is AIRequestState.Loading || aiReq is AIRequestState.Streaming) {
                    com.example.model.AIState.THINKING
                } else {
                    container.hybridIntelligenceManager.evaluateAiState(prefs.intelligence.mode, network)
                }

                // Derive honest robot expression matching actual runtime state
                val derivedExpr = when {
                    listening == ListeningState.LISTENING -> RobotExpression.LISTENING
                    listening == ListeningState.PROCESSING || aiReq is AIRequestState.Loading -> RobotExpression.THINKING
                    speech == SpeechOutputState.SPEAKING -> RobotExpression.SPEAKING
                    aiReq is AIRequestState.Error -> RobotExpression.ERROR
                    display.activeProfile == DisplayProfile.STANDBY -> RobotExpression.STANDBY
                    manualExpr != null -> manualExpr
                    !network.isConnected && prefs.intelligence.mode == IntelligenceMode.ONLINE_PREFERRED -> RobotExpression.OFFLINE
                    else -> RobotExpression.NEUTRAL
                }

                RobotState(
                    mode = mode,
                    expression = derivedExpr,
                    gazeDirection = gaze,
                    speechState = speech,
                    listeningState = listening,
                    aiState = aiState,
                    networkState = network,
                    cameraState = camera,
                    displayState = display,
                    hardwareState = hardware,
                    batteryStatus = battery,
                    sensorTelemetry = secondary.first,
                    activeTimer = secondary.second,
                    remindersCount = secondary.third.size,
                    totalCommandsAvailable = LocalCommandRegistry.commands.size,
                    currentTime = time,
                    currentDate = date,
                    voiceSession = com.example.model.VoiceSession(
                        isActive = listening == ListeningState.LISTENING || listening == ListeningState.PROCESSING,
                        partialTranscript = container.voiceInputEngine.partialText.value,
                        lastTranscript = _lastTranscript.value,
                        confidence = _lastConfidence.value,
                        languageTag = prefs.voice.languageTag,
                        isSpeechRecognizerAvailable = container.systemMonitor.isSpeechRecognitionAvailable(),
                        isTtsReady = container.ttsEngine.initStatus.value == TtsInitStatus.READY
                    ),
                    lastCommandResult = _lastCommandResult.value,
                    lastResponseText = _lastResponseText.value,
                    lastAiRequestTime = _lastAiRequestTime.value,
                    aiRequestState = aiReq,
                    permissions = perms,
                    activeBanner = banner,
                    pendingClarification = _pendingClarification.value
                )
            }.collect { next ->
                _robotState.value = next
            }
        }

        // Non-intrusive startup notification based on real connectivity
        viewModelScope.launch {
            delay(500L)
            val net = container.systemMonitor.networkState.value
            showBannerOnce(
                id = if (net.isConnected) "startup_online" else "startup_offline",
                message = if (net.isConnected) {
                    "Internet connected. Hybrid Brain + ${LocalCommandRegistry.commands.size} offline tasks ready."
                } else {
                    "Offline mode active. ${LocalCommandRegistry.commands.size} local tasks & sensors ready."
                }
            )
        }
    }

    fun attachActivity(activity: Activity) {
        activityRef = WeakReference(activity)
        container.permissionManager.refresh()
        container.displayControlManager.syncFromPreferences(
            prefs = preferences.value.display,
            activity = activity,
            forceFullScreen = _mode.value == RobotMode.FULLSCREEN_ROBOT
        )
    }

    fun onResume() {
        container.permissionManager.refresh()
        container.systemMonitor.refreshNow()
        container.sensorReflexManager.start()
        container.displayControlManager.refreshSystemWriteCapability(activityRef?.get())
        RobocoreHandsFreeController.refreshPermissionsStatus(getApplication())
    }

    fun refreshHandsFreePermissions() {
        RobocoreHandsFreeController.refreshPermissionsStatus(getApplication())
    }

    fun startGlobalHandsFreeService(wakeWordRequired: Boolean = false) {
        if (!container.permissionManager.hasMicrophonePermission()) {
            reportError(RobocoreError.MicrophonePermissionDenied)
            return
        }
        // Release in-app SpeechRecognizer so background foreground service holds the mic cleanly
        container.voiceInputEngine.stopListening()
        RobocoreHandsFreeController.startService(getApplication(), wakeWordRequired)
    }

    fun stopGlobalHandsFreeService() {
        RobocoreHandsFreeController.stopService(getApplication())
    }

    fun toggleGlobalHandsFreeListening() {
        if (!container.permissionManager.hasMicrophonePermission()) {
            reportError(RobocoreError.MicrophonePermissionDenied)
            return
        }
        container.voiceInputEngine.stopListening()
        RobocoreHandsFreeController.toggleAlwaysListening(getApplication())
    }

    fun toggleGlobalNumbersOverlay() {
        RobocoreHandsFreeController.toggleNumbersOverlay(getApplication())
    }

    fun stopGlobalEverything() {
        container.voiceInputEngine.stopListening()
        container.ttsEngine.stop()
        RobocoreHandsFreeController.triggerImmediateStop(getApplication())
    }

    fun navigateTo(mode: RobotMode) {
        if (_mode.value == RobotMode.VISION && mode != RobotMode.VISION) {
            container.cameraVisionManager.releaseCamera()
        }
        if (mode == RobotMode.VISION) {
            // Release rear LED torch before CameraX opens camera hardware
            container.sensorReflexManager.setTorch(false)
        }
        _mode.value = mode
        if (mode == RobotMode.FULLSCREEN_ROBOT) {
            container.displayControlManager.setFullScreen(true, activityRef?.get())
        } else if (!preferences.value.display.fullScreenDefault) {
            container.displayControlManager.setFullScreen(false, activityRef?.get())
        }
    }

    fun startVoiceListening(onNeedPermission: () -> Unit) {
        if (!container.permissionManager.hasMicrophonePermission()) {
            reportError(RobocoreError.MicrophonePermissionDenied)
            onNeedPermission()
            return
        }
        container.ttsEngine.stop()
        container.voiceInputEngine.startListening(
            languageTag = preferences.value.voice.languageTag,
            onResult = { result ->
                _lastTranscript.value = result.transcript
                _lastConfidence.value = result.confidence
                if (result.confidence < 0.45f) {
                    val prompt = "Recognition confidence was low (${(result.confidence * 100).toInt()}%). Please repeat the command."
                    _manualExpression.value = RobotExpression.CONFUSED
                    respond(prompt, speak = true)
                } else {
                    processInput(result.transcript)
                }
            },
            onError = { err ->
                reportError(err)
            }
        )
    }

    fun stopVoiceListening() {
        container.voiceInputEngine.stopListening()
    }

    fun stopSpeaking() {
        container.ttsEngine.stop()
    }

    fun onMicPermissionResult(granted: Boolean, shouldShowRationale: Boolean) {
        container.permissionManager.onMicPermissionResult(granted, shouldShowRationale)
        if (!granted) {
            reportError(RobocoreError.MicrophonePermissionDenied)
        } else {
            showBannerOnce("mic_granted", "Microphone ready. Tap Listen to speak.")
        }
    }

    fun onCameraPermissionResult(granted: Boolean, shouldShowRationale: Boolean) {
        container.permissionManager.onCameraPermissionResult(granted, shouldShowRationale)
        if (!granted) {
            reportError(RobocoreError.CameraPermissionDenied)
        }
    }

    fun processInput(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        viewModelScope.launch {
            if (preferences.value.intelligence.saveConversationHistory) {
                container.repository.addConversationMessage(true, trimmed, "User")
            }

            val devState = deviceState.value
            val routed = container.intentRouter.route(
                rawInput = trimmed,
                routines = routines.value,
                pendingClarification = _pendingClarification.value,
                deviceContext = devState.deviceContext,
                hasConnectedTv = devState.connectedTelevision != null
            )

            // Ambiguous command
            if (routed.clarificationQuestion != null) {
                _pendingClarification.value = routed.clarificationToken ?: "make_it_dark"
                _manualExpression.value = RobotExpression.CURIOUS
                val result = RobotCommandResult(
                    commandReceived = trimmed,
                    normalizedInput = routed.normalizedInput,
                    commandId = null,
                    classification = routed.classification,
                    executionDetail = "Clarification requested",
                    responseText = routed.clarificationQuestion,
                    status = ExecutionStatus.CLARIFICATION_NEEDED
                )
                recordCommandResult(result, speak = true)
                return@launch
            }
            _pendingClarification.value = null

            // Universal Device & Integrated Television Commands
            if (routed.deviceCommand != null) {
                val result = handleUniversalDeviceCommand(routed.deviceCommand, trimmed, routed.normalizedInput)
                recordCommandResult(result, speak = true)
                return@launch
            }

            // Local routine / scene
            if (routed.matchedRoutine != null) {
                executeRoutine(routed.matchedRoutine)
                val result = RobotCommandResult(
                    commandReceived = trimmed,
                    normalizedInput = routed.normalizedInput,
                    commandId = routed.matchedRoutine.id,
                    classification = CommandClassification.LOCAL_DEVICE_COMMAND,
                    executionDetail = "Triggered scene '${routed.matchedRoutine.name}'",
                    responseText = "Scene ${routed.matchedRoutine.name} running.",
                    status = ExecutionStatus.SUCCESS
                )
                recordCommandResult(result, speak = false)
                return@launch
            }

            // Dynamic parameterized task (custom timer, reminder, math, unit conversion)
            if (routed.dynamicTask != null) {
                val dyn = routed.dynamicTask
                dyn.timerSeconds?.let { sec ->
                    startTimer(seconds = sec, label = dyn.timerLabel ?: "Timer", isPomodoro = false, isStopwatch = false)
                }
                if (dyn.reminderTitle != null && dyn.reminderMinutes != null) {
                    addReminder(dyn.reminderTitle, dyn.reminderMinutes)
                }
                container.synthAudioEngine.play(ChimeType.SUCCESS)
                val result = RobotCommandResult(
                    commandReceived = trimmed,
                    normalizedInput = routed.normalizedInput,
                    commandId = dyn.id,
                    classification = CommandClassification.LOCAL_DEVICE_COMMAND,
                    executionDetail = dyn.executionDetail,
                    responseText = dyn.responseText,
                    status = ExecutionStatus.SUCCESS
                )
                recordCommandResult(result, speak = true)
                return@launch
            }

            // Deterministic Local Command
            if (routed.command != null) {
                val result = executeLocalCommand(routed.command, trimmed, routed.normalizedInput, routed.extractedPercent)
                recordCommandResult(result, speak = routed.command.id != "voice_stop" && routed.command.id != "voice_mute")
                return@launch
            }

            // Online AI Conversation
            handleOnlineConversation(trimmed, routed.normalizedInput)
        }
    }

    private suspend fun handleUniversalDeviceCommand(
        cmd: UniversalDeviceCommand,
        raw: String,
        normalized: String
    ): RobotCommandResult {
        val hasCam = container.permissionManager.hasCameraPermission()
        return when (cmd.type) {
            UniversalDeviceCommandType.DISCOVER_DEVICES -> {
                _manualExpression.value = RobotExpression.CURIOUS
                val report = container.deviceControlEngine.discoverDevices(hasCam)
                val firstTv = report.devices.firstOrNull { it.category == com.example.model.DeviceCategory.TELEVISION }
                val finalMessage = if (firstTv != null && firstTv.ipAddress.isNotBlank()) {
                    val (_, connMsg) = container.deviceControlEngine.connectDevice(firstTv.deviceId, hasCam)
                    connMsg
                } else {
                    report.summary
                }
                _manualExpression.value = if (firstTv != null) RobotExpression.HAPPY else RobotExpression.NEUTRAL
                RobotCommandResult(
                    commandReceived = raw,
                    normalizedInput = normalized,
                    commandId = "device_discover",
                    classification = CommandClassification.LOCAL_DEVICE_COMMAND,
                    executionDetail = "${report.devices.size} device(s) detected",
                    responseText = finalMessage,
                    status = if (report.devices.isNotEmpty()) ExecutionStatus.SUCCESS else ExecutionStatus.FAILED
                )
            }

            UniversalDeviceCommandType.LIST_CONNECTED_DEVICES -> {
                val list = deviceState.value.registeredDevices
                val connected = list.filter { it.connectionStatus == DeviceConnectionStatus.CONNECTED }
                val msg = when {
                    connected.isNotEmpty() ->
                        "Connected devices: ${connected.joinToString { "${it.name} (${it.connectionType.label})" }}."
                    list.isNotEmpty() ->
                        "${list.size} registered device(s) found (${list.joinToString { "${it.name}: ${it.connectionStatus.label}" }}), none actively connected."
                    else ->
                        "No external devices are connected yet. Open Hardware & Devices or say \"Connect to my television\"."
                }
                RobotCommandResult(
                    commandReceived = raw,
                    normalizedInput = normalized,
                    commandId = "device_list_connected",
                    classification = CommandClassification.QUESTION,
                    executionDetail = "${connected.size} connected / ${list.size} registered",
                    responseText = msg,
                    status = ExecutionStatus.SUCCESS
                )
            }

            UniversalDeviceCommandType.TV_LAUNCH_APP -> {
                val exec = container.deviceControlEngine.executeSingleTvCommand(
                    action = TvCommandAction.LAUNCH_APP,
                    appName = cmd.appName,
                    hasCameraPermission = hasCam
                )
                taskToCommandResult(raw, normalized, "tv_launch_${cmd.appName.lowercase()}", exec)
            }

            UniversalDeviceCommandType.TV_SEARCH -> {
                val exec = container.deviceControlEngine.executeSingleTvCommand(
                    action = TvCommandAction.SEARCH_CONTENT,
                    appName = cmd.appName,
                    query = cmd.query,
                    hasCameraPermission = hasCam
                )
                taskToCommandResult(raw, normalized, "tv_search", exec)
            }

            UniversalDeviceCommandType.TV_MULTI_STEP -> {
                val exec = container.deviceControlEngine.executeMultiStepYouTubeTvTask(
                    instruction = raw,
                    appName = cmd.appName,
                    searchQuery = cmd.query,
                    selectResultIndex = cmd.resultIndex,
                    hasCameraPermission = hasCam
                )
                taskToCommandResult(raw, normalized, "tv_multistep", exec)
            }

            UniversalDeviceCommandType.TV_ACTION -> {
                val exec = container.deviceControlEngine.executeSingleTvCommand(
                    action = cmd.tvAction ?: TvCommandAction.PLAY,
                    appName = cmd.appName,
                    query = cmd.query,
                    resultIndex = cmd.resultIndex,
                    hasCameraPermission = hasCam
                )
                taskToCommandResult(raw, normalized, "tv_action_${cmd.tvAction?.name?.lowercase()}", exec)
            }

            UniversalDeviceCommandType.UNIVERSAL_SEARCH -> {
                val hits = runUniversalSearchInternal(cmd.query)
                val reply = if (hits.isEmpty()) {
                    "No matches found for \"${cmd.query}\" across devices, TV apps, scenes, or phone apps."
                } else {
                    "Found ${hits.size} result(s) for \"${cmd.query}\": ${hits.take(3).joinToString("; ") { "${it.title} (${it.sourceApp})" }}."
                }
                RobotCommandResult(
                    commandReceived = raw,
                    normalizedInput = normalized,
                    commandId = "universal_search",
                    classification = CommandClassification.LOCAL_DEVICE_COMMAND,
                    executionDetail = "${hits.size} search hit(s)",
                    responseText = reply,
                    status = ExecutionStatus.SUCCESS
                )
            }

            UniversalDeviceCommandType.CONFIRM_SENSITIVE_ACTION -> {
                RobotCommandResult(
                    commandReceived = raw,
                    normalizedInput = normalized,
                    commandId = "device_confirm",
                    classification = CommandClassification.AMBIGUOUS_COMMAND,
                    executionDetail = "Confirmation required",
                    responseText = cmd.confirmationPrompt ?: "Please confirm this sensitive device action.",
                    status = ExecutionStatus.CLARIFICATION_NEEDED
                )
            }
        }
    }

    private fun taskToCommandResult(
        raw: String,
        normalized: String,
        cmdId: String,
        exec: com.example.model.DeviceTaskExecution
    ): RobotCommandResult {
        val status = when (exec.status) {
            DeviceTaskStatus.COMPLETED -> {
                _manualExpression.value = RobotExpression.HAPPY
                container.synthAudioEngine.play(ChimeType.SUCCESS)
                ExecutionStatus.SUCCESS
            }
            DeviceTaskStatus.REQUIRES_REVIEW -> {
                _manualExpression.value = RobotExpression.CURIOUS
                ExecutionStatus.PERMISSION_REQUIRED
            }
            DeviceTaskStatus.FAILED, DeviceTaskStatus.CANCELLED -> {
                _manualExpression.value = RobotExpression.ERROR
                ExecutionStatus.FAILED
            }
            else -> ExecutionStatus.SUCCESS
        }
        return RobotCommandResult(
            commandReceived = raw,
            normalizedInput = normalized,
            commandId = cmdId,
            classification = CommandClassification.LOCAL_DEVICE_COMMAND,
            executionDetail = "${exec.status.label} (${exec.targetDeviceName})",
            responseText = exec.summary,
            status = status
        )
    }

    private suspend fun executeLocalCommand(
        cmd: com.example.model.RobotCommand,
        raw: String,
        normalized: String,
        extractedPercent: Int?
    ): RobotCommandResult {
        val act = activityRef?.get()
        var detail = "Completed"
        var response = cmd.responseTemplate
        var status = ExecutionStatus.SUCCESS

        when (cmd.id) {
            // Identity & Companion
            "identity_who", "identity_capabilities", "companion_good_morning", "companion_good_afternoon" -> {
                _manualExpression.value = RobotExpression.HAPPY
                container.synthAudioEngine.play(ChimeType.WAKE)
            }
            "companion_good_evening" -> {
                _manualExpression.value = RobotExpression.NEUTRAL
                container.synthAudioEngine.play(ChimeType.ACK)
            }
            "companion_good_night" -> {
                _manualExpression.value = RobotExpression.SLEEPY
                container.synthAudioEngine.play(ChimeType.STANDBY)
            }
            "companion_mood" -> {
                val st = _robotState.value.sensorTelemetry
                response = "My current companion mood is ${st.mood.label} with ${st.energyLevel}% energy."
                detail = "Mood: ${st.mood.label}"
            }
            "companion_energy" -> {
                val e = _robotState.value.sensorTelemetry.energyLevel
                response = "Companion energy level is $e percent."
                detail = "Energy: $e%"
            }
            "companion_compliment", "companion_thank_you", "companion_recharge" -> {
                _manualExpression.value = RobotExpression.HAPPY
                container.sensorReflexManager.boostMood(CompanionMood.PLAYFUL, +10, "Mood boosted via voice")
                container.synthAudioEngine.play(ChimeType.PET_PURR)
                detail = "Companion mood boosted"
            }
            "identity_status" -> {
                val st = _robotState.value
                response = "Battery ${st.batteryStatus.statusLabel}, ${st.networkState.transportLabel}, mood ${st.sensorTelemetry.mood.label}, ${st.totalCommandsAvailable} local tasks ready."
                detail = "Reported device status"
            }

            // Time, Timers, Stopwatch & Reminders
            "time_now" -> {
                response = "The current time is ${_robotState.value.currentTime}."
                detail = "Read system clock"
            }
            "date_today", "time_day_of_week" -> {
                response = "Today is ${_robotState.value.currentDate}."
                detail = "Read system date"
            }
            "timer_1m" -> startTimer(60, "1 min Timer", isPomodoro = false, isStopwatch = false)
            "timer_3m" -> startTimer(180, "3 min Timer", isPomodoro = false, isStopwatch = false)
            "timer_5m" -> startTimer(300, "5 min Timer", isPomodoro = false, isStopwatch = false)
            "timer_10m" -> startTimer(600, "10 min Timer", isPomodoro = false, isStopwatch = false)
            "timer_15m" -> startTimer(900, "15 min Timer", isPomodoro = false, isStopwatch = false)
            "timer_pomodoro" -> {
                startTimer(25 * 60, "Pomodoro Focus", isPomodoro = true, isStopwatch = false)
                _manualExpression.value = RobotExpression.CURIOUS
            }
            "timer_custom" -> startTimer(120, "2 min Timer", isPomodoro = false, isStopwatch = false)
            "timer_pause" -> pauseTimer()
            "timer_resume" -> resumeTimer()
            "timer_cancel" -> cancelTimer()
            "timer_status" -> {
                val t = _activeTimer.value
                response = if (t == null) {
                    "No timer or stopwatch is currently running."
                } else if (t.isStopwatch) {
                    "Stopwatch elapsed: ${formatDuration(t.remainingSeconds)}."
                } else {
                    "${t.label}: ${formatDuration(t.remainingSeconds)} remaining."
                }
            }
            "stopwatch_start" -> startTimer(0, "Stopwatch", isPomodoro = false, isStopwatch = true)
            "stopwatch_stop" -> {
                val t = _activeTimer.value
                response = if (t != null && t.isStopwatch) {
                    "Stopwatch stopped at ${formatDuration(t.remainingSeconds)}."
                } else "Stopwatch stopped."
                cancelTimer()
            }
            "reminder_list" -> {
                val list = _reminders.value
                response = if (list.isEmpty()) "You have no active reminders."
                else "Active reminders: " + list.joinToString("; ") { "${it.title} (${it.dueLabel})" }
            }
            "reminder_clear" -> {
                _reminders.value = emptyList()
                detail = "Cleared reminders"
            }

            // Math & Oracles
            "math_coin_flip" -> {
                val side = if (Random.nextBoolean()) "Heads" else "Tails"
                _manualExpression.value = RobotExpression.HAPPY
                response = "Coin flip result: $side!"
                detail = "Coin -> $side"
            }
            "math_roll_d6" -> {
                val roll = Random.nextInt(1, 7)
                response = "Rolled a $roll on a six-sided die."
                detail = "D6 -> $roll"
            }
            "math_roll_d20" -> {
                val roll = Random.nextInt(1, 21)
                response = "Rolled a $roll on a 20-sided die."
                detail = "D20 -> $roll"
            }
            "math_random_100" -> {
                val num = Random.nextInt(1, 101)
                response = "Your random number between 1 and 100 is $num."
                detail = "Random -> $num"
            }
            "math_yes_no" -> {
                val picks = listOf("Yes, definitely.", "Signs point to yes.", "Maybe—check telemetry first.", "Not right now.", "Ask again in a moment.")
                response = picks.random()
            }
            "math_countdown_5" -> {
                startTimer(5, "5s Launch Countdown", isPomodoro = false, isStopwatch = false)
            }

            // Display & Studio Palettes
            "display_brightness_up" -> {
                val next = (preferences.value.display.appBrightness + 0.15f).coerceIn(0.05f, 1.0f)
                setAppBrightness(next)
                val pct = (next * 100).toInt()
                response = "Application brightness increased to $pct%."
                detail = "Window brightness -> $pct%"
            }
            "display_brightness_down" -> {
                val next = (preferences.value.display.appBrightness - 0.15f).coerceIn(0.05f, 1.0f)
                setAppBrightness(next)
                val pct = (next * 100).toInt()
                response = "Application brightness decreased to $pct%."
                detail = "Window brightness -> $pct%"
            }
            "display_brightness_max" -> setAppBrightness(1.0f)
            "display_brightness_min" -> setAppBrightness(0.05f)
            "display_brightness_comfortable" -> setAppBrightness(0.65f)
            "display_brightness_percent" -> {
                val pct = (extractedPercent ?: 50).coerceIn(5, 100)
                setAppBrightness(pct / 100f)
                response = "Application brightness set to $pct%."
                detail = "Window brightness -> $pct%"
            }
            "palette_cyber" -> setStudioPalette(StudioPalette.CYBER_STUDIO)
            "palette_synthwave" -> setStudioPalette(StudioPalette.SYNTHWAVE_PRISM)
            "palette_emerald" -> setStudioPalette(StudioPalette.HOLO_EMERALD)
            "palette_plasma" -> setStudioPalette(StudioPalette.SOLAR_PLASMA)
            "theme_dark" -> setThemePolarity(ThemePolarity.DARK)
            "theme_light" -> setThemePolarity(ThemePolarity.LIGHT)
            "theme_blue" -> setThemeAccent(ThemeAccent.BLUE)
            "theme_cyan" -> setThemeAccent(ThemeAccent.CYAN)
            "theme_green" -> setThemeAccent(ThemeAccent.GREEN)
            "theme_magenta" -> setThemeAccent(ThemeAccent.MAGENTA)
            "theme_violet" -> setThemeAccent(ThemeAccent.VIOLET)
            "theme_reset" -> {
                container.settingsDataStore.updateDisplay {
                    it.copy(
                        polarity = ThemePolarity.DARK,
                        accent = ThemeAccent.CYAN,
                        studioPalette = StudioPalette.CYBER_STUDIO
                    )
                }
            }
            "bg_cinema" -> setBackgroundStyle(BackgroundStyle.DEEP_CHARCOAL)
            "bg_grid" -> setBackgroundStyle(BackgroundStyle.OBSIDIAN_GRID)
            "bg_obsidian" -> setBackgroundStyle(BackgroundStyle.PURE_BLACK)
            "orientation_landscape" -> setOrientation(OrientationPreference.LANDSCAPE)
            "orientation_portrait" -> setOrientation(OrientationPreference.PORTRAIT)
            "orientation_auto" -> setOrientation(OrientationPreference.AUTO)
            "fullscreen_enter" -> container.displayControlManager.setFullScreen(true, act)
            "fullscreen_exit" -> {
                container.displayControlManager.setFullScreen(false, act)
                if (_mode.value == RobotMode.FULLSCREEN_ROBOT) _mode.value = RobotMode.DASHBOARD
            }
            "profile_night" -> applyDisplayProfile(DisplayProfile.NIGHT)
            "profile_presentation" -> applyDisplayProfile(DisplayProfile.PRESENTATION)
            "profile_low_power" -> applyDisplayProfile(DisplayProfile.LOW_POWER)
            "display_black_screen" -> container.displayControlManager.setDarkOverlay(true, act)
            "display_restore_normal" -> {
                container.displayControlManager.setDarkOverlay(false, act)
                applyDisplayProfile(DisplayProfile.NORMAL)
                _manualExpression.value = RobotExpression.NEUTRAL
            }
            "display_keep_awake" -> setKeepScreenAwake(true)
            "display_allow_sleep" -> setKeepScreenAwake(false)
            "display_density_compact" -> setDashboardDensity(DashboardDensity.COMPACT)
            "display_density_standard" -> setDashboardDensity(DashboardDensity.STANDARD)
            "display_toggle_grid" -> toggleCalibrationGrid()
            "display_toggle_boundary" -> toggleBoundaryTest()
            "display_toggle_center" -> toggleCenterMarker()
            "display_reset" -> {
                container.settingsDataStore.resetDisplayDefaults()
                container.displayControlManager.setDarkOverlay(false, act)
            }

            // Face Expressions, Gaze, Eye Styles & Gestures
            "face_neutral" -> _manualExpression.value = RobotExpression.NEUTRAL
            "face_happy" -> _manualExpression.value = RobotExpression.HAPPY
            "face_curious" -> _manualExpression.value = RobotExpression.CURIOUS
            "face_listening" -> _manualExpression.value = RobotExpression.LISTENING
            "face_thinking" -> _manualExpression.value = RobotExpression.THINKING
            "face_speaking" -> _manualExpression.value = RobotExpression.SPEAKING
            "face_confused" -> _manualExpression.value = RobotExpression.CONFUSED
            "face_surprised" -> _manualExpression.value = RobotExpression.SURPRISED
            "face_sleepy" -> _manualExpression.value = RobotExpression.SLEEPY
            "face_alert" -> _manualExpression.value = RobotExpression.ALERT
            "face_error" -> _manualExpression.value = RobotExpression.ERROR
            "face_offline" -> _manualExpression.value = RobotExpression.OFFLINE
            "face_success" -> _manualExpression.value = RobotExpression.SUCCESS
            "face_standby" -> _manualExpression.value = RobotExpression.STANDBY
            "face_gaze_left" -> _gazeDirection.value = GazeDirection.LEFT
            "face_gaze_right" -> _gazeDirection.value = GazeDirection.RIGHT
            "face_gaze_up" -> _gazeDirection.value = GazeDirection.UP
            "face_gaze_down" -> _gazeDirection.value = GazeDirection.DOWN
            "face_gaze_center" -> _gazeDirection.value = GazeDirection.CENTER
            "face_style_geometric" -> setEyeStyle(EyeStyle.MINIMAL_GEOMETRIC)
            "face_style_expressive" -> setEyeStyle(EyeStyle.SOFT_EXPRESSIVE)
            "face_style_cybernetic" -> setEyeStyle(EyeStyle.FUTURISTIC_ROBOTIC)
            "face_eye_color_blue" -> setEyeColor(0xFF4C9AFF)
            "face_eye_color_cyan" -> setEyeColor(0xFF00F0FF)
            "face_eye_color_green" -> setEyeColor(0xFF00FF9D)
            "face_eye_color_magenta" -> setEyeColor(0xFFFF2E93)
            "face_eye_color_amber" -> setEyeColor(0xFFFFB800)
            "face_eye_size_up" -> container.settingsDataStore.updateFace { it.copy(eyeSizeScale = (it.eyeSizeScale + 0.12f).coerceAtMost(1.5f)) }
            "face_eye_size_down" -> container.settingsDataStore.updateFace { it.copy(eyeSizeScale = (it.eyeSizeScale - 0.12f).coerceAtLeast(0.6f)) }
            "face_eye_spacing_up" -> container.settingsDataStore.updateFace { it.copy(eyeSpacingScale = (it.eyeSpacingScale + 0.1f).coerceAtMost(1.4f)) }
            "face_eye_spacing_down" -> container.settingsDataStore.updateFace { it.copy(eyeSpacingScale = (it.eyeSpacingScale - 0.1f).coerceAtLeast(0.7f)) }
            "face_close_eyes" -> setEyesClosed(true)
            "face_open_eyes" -> setEyesClosed(false)
            "face_anim_stop" -> setAnimationsEnabled(false)
            "face_anim_start" -> setAnimationsEnabled(true)
            "face_blink_faster" -> setBlinkSpeed(1.6f)
            "face_anim_slower" -> setBlinkSpeed(0.65f)
            "face_blink_now" -> triggerBlinkPulse()
            "face_pet" -> onFaceTouchReaction("HEAD_PAT")

            // Voice, Chimes & Hands-Free Loop
            "voice_stop" -> {
                suppressNextHandsFreeLoop = true
                container.ttsEngine.stop()
                detail = "TTS playback halted"
            }
            "voice_repeat" -> {
                val repeated = container.ttsEngine.repeatLast()
                if (!repeated) {
                    response = "There is no previous response to repeat."
                    status = ExecutionStatus.FAILED
                }
            }
            "voice_slower" -> setSpeechRate((preferences.value.voice.speechRate - 0.15f).coerceAtLeast(0.5f))
            "voice_faster" -> setSpeechRate((preferences.value.voice.speechRate + 0.15f).coerceAtMost(1.8f))
            "voice_normal_speed" -> setSpeechRate(1.0f)
            "voice_higher_pitch" -> setSpeechPitch((preferences.value.voice.speechPitch + 0.15f).coerceAtMost(1.6f))
            "voice_lower_pitch" -> setSpeechPitch((preferences.value.voice.speechPitch - 0.15f).coerceAtLeast(0.6f))
            "voice_mute" -> {
                container.settingsDataStore.updateVoice { it.copy(speakResponses = false) }
                container.ttsEngine.stop()
            }
            "voice_unmute" -> container.settingsDataStore.updateVoice { it.copy(voiceEnabled = true, speakResponses = true) }
            "voice_handsfree_on" -> setHandsFreeLoop(true)
            "voice_handsfree_off" -> {
                suppressNextHandsFreeLoop = true
                setHandsFreeLoop(false)
            }
            "voice_chimes_on" -> setChimesEnabled(true)
            "voice_chimes_off" -> setChimesEnabled(false)
            "voice_test_chime" -> container.synthAudioEngine.play(ChimeType.PET_PURR)
            "voice_style_friendly" -> setSpeakingStyle(SpeakingStyle.FRIENDLY)
            "voice_style_technical" -> setSpeakingStyle(SpeakingStyle.TECHNICAL)
            "voice_style_concise" -> setSpeakingStyle(SpeakingStyle.CONCISE)
            "voice_lang_en_in" -> setVoiceLanguage("en-IN")

            // Sensors, Torch & Telemetry
            "torch_on" -> {
                val ok = container.sensorReflexManager.setTorch(true)
                if (!ok) {
                    response = "Rear LED flashlight is not available on this device or camera is busy."
                    status = ExecutionStatus.FAILED
                }
            }
            "torch_off" -> container.sensorReflexManager.setTorch(false)
            "torch_toggle" -> {
                val ok = toggleTorch()
                if (!ok) {
                    response = "Rear LED flashlight unavailable."
                    status = ExecutionStatus.FAILED
                } else {
                    response = if (_robotState.value.sensorTelemetry.isTorchOn) "Flashlight ON." else "Flashlight OFF."
                }
            }
            "sensor_light" -> {
                val st = _robotState.value.sensorTelemetry
                response = if (!st.lightAvailable || st.ambientLux == null) {
                    "Ambient light sensor is unavailable on this device."
                } else {
                    "Ambient room light is ${st.ambientLux.toInt()} lux."
                }
            }
            "sensor_tilt" -> {
                val st = _robotState.value.sensorTelemetry
                response = if (!st.accelAvailable) {
                    "Accelerometer sensor is unavailable on this device."
                } else {
                    "Enclosure tilt: X=${"%.2f".format(st.tiltX)}, Y=${"%.2f".format(st.tiltY)}."
                }
            }
            "sensor_summary" -> {
                val st = _robotState.value.sensorTelemetry
                val lux = st.ambientLux?.let { "${it.toInt()} lx" } ?: "N/A"
                response = "Sensors: IMU=${st.accelAvailable}, Light=$lux, Torch=${if (st.isTorchOn) "ON" else "OFF"}, Mood=${st.mood.label}."
            }
            "sensor_proactive_on" -> setProactiveSensors(true)
            "sensor_proactive_off" -> setProactiveSensors(false)
            "system_battery" -> {
                val bat = _robotState.value.batteryStatus.statusLabel
                response = "Battery level is $bat."
            }
            "system_charging" -> {
                val bat = _robotState.value.batteryStatus
                response = if (bat.isCharging) "Charger connected (${bat.statusLabel})." else "Running on battery (${bat.statusLabel})."
            }
            "system_wifi" -> {
                val net = _robotState.value.networkState.transportLabel
                response = "Network state: $net."
            }
            "system_device_info" -> {
                response = container.systemMonitor.deviceSummary()
            }
            "system_refresh" -> container.systemMonitor.refreshNow()
            "system_diagnostics" -> navigateTo(RobotMode.SETTINGS_DIAGNOSTICS)
            "system_clear_history" -> clearAllLocalHistory()

            // Camera Vision & Navigation
            "camera_open", "camera_capture", "camera_describe" -> navigateTo(RobotMode.VISION)
            "camera_close" -> {
                container.cameraVisionManager.releaseCamera()
                navigateTo(RobotMode.DASHBOARD)
            }
            "mode_robot_fullscreen" -> navigateTo(RobotMode.FULLSCREEN_ROBOT)
            "mode_dashboard" -> navigateTo(RobotMode.DASHBOARD)
            "mode_standby" -> {
                applyDisplayProfile(DisplayProfile.STANDBY)
                _manualExpression.value = RobotExpression.STANDBY
                container.synthAudioEngine.play(ChimeType.STANDBY)
            }
            "mode_wake" -> {
                container.displayControlManager.setDarkOverlay(false, act)
                applyDisplayProfile(DisplayProfile.NORMAL)
                _manualExpression.value = RobotExpression.HAPPY
                container.synthAudioEngine.play(ChimeType.WAKE)
            }
            "mode_command_centre" -> navigateTo(RobotMode.VOICE_COMMAND)
            "mode_hardware" -> navigateTo(RobotMode.CONTROL_HARDWARE)

            // Companion Fun
            "fun_sing" -> {
                _manualExpression.value = RobotExpression.HAPPY
                container.synthAudioEngine.play(ChimeType.PET_PURR)
            }
            "fun_joke", "fun_fact", "fun_motivation", "fun_trivia", "fun_greetings_check" -> {
                _manualExpression.value = RobotExpression.HAPPY
            }

            // AI & Hardware Sim
            "ai_online", "ai_hybrid" -> setIntelligenceMode(IntelligenceMode.HYBRID)
            "ai_offline" -> setIntelligenceMode(IntelligenceMode.OFFLINE_ONLY)
            "ai_check" -> {
                val net = _robotState.value.networkState
                val mode = preferences.value.intelligence.mode
                response = "Intelligence mode is ${mode.displayName}. Network is ${net.transportLabel}. Last AI request: ${_lastAiRequestTime.value}."
            }
            "hw_sim_on" -> setHardwareSimulationEnabled(true)
            "hw_sim_off" -> setHardwareSimulationEnabled(false)
            "hw_sim_forward" -> sendSimulatedDrive(HardwareCommandType.MOVE_FORWARD)
            "hw_estop" -> triggerEmergencyStop()
            "hw_estop_clear" -> clearEmergencyStop()
            "safety_physical_screen_off" -> {
                status = ExecutionStatus.BLOCKED_BY_SAFETY
                detail = "Android platform limitation explained"
            }
            "hardware_move_unconnected" -> {
                status = ExecutionStatus.BLOCKED_BY_SAFETY
                _manualExpression.value = RobotExpression.CONFUSED
                detail = "Physical motor controller not connected"
            }
        }

        return RobotCommandResult(
            commandReceived = raw,
            normalizedInput = normalized,
            commandId = cmd.id,
            classification = when (cmd.category) {
                com.example.model.CommandIntentCategory.DISPLAY,
                com.example.model.CommandIntentCategory.FACE -> CommandClassification.DISPLAY_COMMAND
                com.example.model.CommandIntentCategory.TIME,
                com.example.model.CommandIntentCategory.DATE,
                com.example.model.CommandIntentCategory.BATTERY,
                com.example.model.CommandIntentCategory.NETWORK,
                com.example.model.CommandIntentCategory.IDENTITY,
                com.example.model.CommandIntentCategory.SYSTEM,
                com.example.model.CommandIntentCategory.SENSORS_TORCH -> CommandClassification.QUESTION
                else -> CommandClassification.LOCAL_DEVICE_COMMAND
            },
            executionDetail = detail,
            responseText = response,
            status = status
        )
    }

    private fun startTimer(seconds: Int, label: String, isPomodoro: Boolean, isStopwatch: Boolean) {
        timerJob?.cancel()
        _activeTimer.value = ActiveTimerState(
            id = UUID.randomUUID().toString().take(6),
            label = label,
            remainingSeconds = seconds,
            totalSeconds = seconds.coerceAtLeast(1),
            isPomodoro = isPomodoro,
            isStopwatch = isStopwatch,
            isRunning = true
        )
        runTimerTicker()
    }

    private fun runTimerTicker() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                val current = _activeTimer.value ?: break
                if (!current.isRunning) continue
                if (current.isStopwatch) {
                    _activeTimer.value = current.copy(remainingSeconds = current.remainingSeconds + 1)
                } else {
                    val next = current.remainingSeconds - 1
                    if (next <= 0) {
                        _activeTimer.value = null
                        _manualExpression.value = RobotExpression.ALERT
                        container.synthAudioEngine.play(ChimeType.TIMER_DONE)
                        respond("${current.label} finished!", speak = true)
                        showBannerOnce("timer_done_${current.id}", "${current.label} completed!")
                        break
                    } else {
                        _activeTimer.value = current.copy(remainingSeconds = next)
                    }
                }
            }
        }
    }

    fun pauseTimer() {
        _activeTimer.update { it?.copy(isRunning = false) }
    }

    fun resumeTimer() {
        _activeTimer.update { it?.copy(isRunning = true) }
    }

    fun cancelTimer() {
        timerJob?.cancel()
        timerJob = null
        _activeTimer.value = null
    }

    private fun addReminder(title: String, minutesFromNow: Int) {
        val dueAt = System.currentTimeMillis() + minutesFromNow * 60_000L
        val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(dueAt))
        _reminders.update {
            it + RobotReminder(
                id = UUID.randomUUID().toString().take(6),
                title = title,
                dueAtMs = dueAt,
                dueLabel = fmt
            )
        }
    }

    private fun formatDuration(sec: Int): String {
        val m = sec / 60
        val s = sec % 60
        return if (m > 0) "${m}m ${s}s" else "${s}s"
    }

    fun triggerBlinkPulse() {
        _manualBlinkPulse.value++
    }

    fun onFaceTouchReaction(gesture: String) {
        when (gesture) {
            "TAP_BLINK" -> {
                _manualBlinkPulse.value++
                container.synthAudioEngine.play(ChimeType.ACK)
            }
            "HEAD_PAT" -> {
                _manualExpression.value = RobotExpression.HAPPY
                _touchBurstPulse.value++
                container.sensorReflexManager.boostMood(CompanionMood.PLAYFUL, +6, "Head pat received")
                container.synthAudioEngine.play(ChimeType.PET_PURR)
                _lastResponseText.value = "Happy purr! Enclosure pat felt great."
            }
            "DOUBLE_TAP" -> {
                _manualExpression.value = RobotExpression.SURPRISED
                _touchBurstPulse.value++
                container.sensorReflexManager.boostMood(CompanionMood.CURIOUS, +3, "Double-tap surprise")
                container.synthAudioEngine.play(ChimeType.SURPRISE)
                _lastResponseText.value = "Whoa! Quick double-tap surprise."
            }
            "LONG_PRESS" -> {
                _manualExpression.value = RobotExpression.CURIOUS
                _touchBurstPulse.value++
                container.synthAudioEngine.play(ChimeType.WAKE)
                _lastResponseText.value = "Curious scan active."
            }
        }
    }

    fun toggleTorch(): Boolean {
        val next = !_robotState.value.sensorTelemetry.isTorchOn
        val ok = container.sensorReflexManager.setTorch(next)
        if (!ok) {
            showBannerOnce("torch_unavail", "Rear LED flashlight unavailable or camera in use.", isWarning = true)
        } else {
            container.synthAudioEngine.play(ChimeType.ACK)
        }
        return ok
    }

    private suspend fun handleOnlineConversation(raw: String, normalized: String) {
        val prefs = preferences.value
        val net = container.systemMonitor.networkState.value
        if (prefs.intelligence.mode == IntelligenceMode.OFFLINE_ONLY || !net.isConnected) {
            val offlineMsg = if (prefs.intelligence.mode == IntelligenceMode.OFFLINE_ONLY) {
                "Offline Brain mode is active. I only execute local commands offline; switch to Hybrid mode for Gemini AI."
            } else {
                "No internet connection detected. Local commands still work offline; connect to Wi-Fi for Gemini conversation."
            }
            _manualExpression.value = RobotExpression.OFFLINE
            recordCommandResult(
                RobotCommandResult(
                    commandReceived = raw,
                    normalizedInput = normalized,
                    commandId = null,
                    classification = CommandClassification.UNSUPPORTED_REQUEST,
                    executionDetail = "Online AI unavailable offline",
                    responseText = offlineMsg,
                    status = ExecutionStatus.FAILED
                ),
                speak = true
            )
            return
        }

        _aiRequestState.value = AIRequestState.Loading
        val result = container.hybridIntelligenceManager.askOnlineAi(
            prompt = raw,
            mode = prefs.intelligence.mode,
            network = net,
            history = conversationHistory.value,
            style = prefs.voice.speakingStyle,
            unifiedContextSummary = container.contextBridge.currentSummary(),
            onPartial = { partial ->
                _aiRequestState.value = AIRequestState.Streaming(partial)
                _lastResponseText.value = partial
            }
        )

        result.onSuccess { (reply, modelUsed) ->
            container.contextBridge.recordTurn("In-App Chat", raw, reply)
            _aiRequestState.value = AIRequestState.Success(reply, modelUsed)
            _lastAiRequestTime.value = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            _manualExpression.value = RobotExpression.HAPPY
            recordCommandResult(
                RobotCommandResult(
                    commandReceived = raw,
                    normalizedInput = normalized,
                    commandId = "online_ai",
                    classification = CommandClassification.AI_CONVERSATION,
                    executionDetail = "Responded via $modelUsed",
                    responseText = reply,
                    status = ExecutionStatus.SUCCESS
                ),
                speak = true,
                sourceLabel = modelUsed
            )
        }.onFailure { throwable ->
            val err = (throwable as? RobocoreException)?.error
                ?: RobocoreError.AiServiceUnavailable(throwable.localizedMessage ?: "Request failed")
            _aiRequestState.value = AIRequestState.Error(err)
            reportError(err)
            recordCommandResult(
                RobotCommandResult(
                    commandReceived = raw,
                    normalizedInput = normalized,
                    commandId = null,
                    classification = CommandClassification.AI_CONVERSATION,
                    executionDetail = err.code,
                    responseText = err.userMessage,
                    status = ExecutionStatus.FAILED
                ),
                speak = true
            )
        }
    }

    private suspend fun recordCommandResult(
        result: RobotCommandResult,
        speak: Boolean,
        sourceLabel: String = "Offline Brain"
    ) {
        _lastCommandResult.value = result
        respond(result.responseText, speak = speak)

        if (preferences.value.intelligence.saveCommandHistory) {
            container.repository.addCommandHistory(
                commandReceived = result.commandReceived,
                classification = result.classification.label,
                executionDetail = result.executionDetail,
                status = result.status.label
            )
        }
        if (preferences.value.intelligence.saveConversationHistory) {
            container.repository.addConversationMessage(false, result.responseText, sourceLabel)
        }
    }

    fun respond(text: String, speak: Boolean) {
        _lastResponseText.value = text
        if (speak && preferences.value.voice.voiceEnabled && preferences.value.voice.speakResponses) {
            container.ttsEngine.speak(text)
        }
    }

    // Face & Display Controls
    fun setManualExpression(expression: RobotExpression) {
        _manualExpression.value = expression
    }

    fun setGaze(direction: GazeDirection) {
        _gazeDirection.value = direction
    }

    fun setEyeStyle(style: EyeStyle) {
        viewModelScope.launch { container.settingsDataStore.updateFace { it.copy(eyeStyle = style) } }
    }

    fun setEyeColor(hex: Long) {
        viewModelScope.launch { container.settingsDataStore.updateFace { it.copy(eyeColorHex = hex) } }
    }

    fun setEyeSize(scale: Float) {
        viewModelScope.launch { container.settingsDataStore.updateFace { it.copy(eyeSizeScale = scale) } }
    }

    fun setEyeSpacing(scale: Float) {
        viewModelScope.launch { container.settingsDataStore.updateFace { it.copy(eyeSpacingScale = scale) } }
    }

    fun setBlinkSpeed(multiplier: Float) {
        viewModelScope.launch { container.settingsDataStore.updateFace { it.copy(blinkSpeedMultiplier = multiplier) } }
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsDataStore.updateFace { it.copy(animationsEnabled = enabled) } }
    }

    fun setEyesClosed(closed: Boolean) {
        viewModelScope.launch { container.settingsDataStore.updateFace { it.copy(eyesClosedManually = closed) } }
    }

    fun setAppBrightness(value: Float) {
        val clamped = container.displayControlManager.setAppBrightness(value, activityRef?.get())
        viewModelScope.launch { container.settingsDataStore.updateDisplay { it.copy(appBrightness = clamped) } }
    }

    fun setThemePolarity(polarity: ThemePolarity) {
        viewModelScope.launch { container.settingsDataStore.updateDisplay { it.copy(polarity = polarity) } }
    }

    fun setStudioPalette(palette: StudioPalette) {
        viewModelScope.launch { container.settingsDataStore.updateDisplay { it.copy(studioPalette = palette) } }
    }

    fun cycleStudioPalette() {
        val all = StudioPalette.entries
        val currentIdx = all.indexOf(preferences.value.display.studioPalette)
        val next = all[(currentIdx + 1) % all.size]
        setStudioPalette(next)
        container.synthAudioEngine.play(ChimeType.ACK)
    }

    fun setChromaticGradientsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsDataStore.updateDisplay { it.copy(chromaticGradientsEnabled = enabled) } }
    }

    fun setHandsFreeLoop(enabled: Boolean) {
        viewModelScope.launch { container.settingsDataStore.updateVoice { it.copy(handsFreeLoopEnabled = enabled) } }
        if (enabled) {
            container.synthAudioEngine.play(ChimeType.WAKE)
        }
    }

    fun setChimesEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsDataStore.updateVoice { it.copy(chimesEnabled = enabled) } }
    }

    fun setProactiveSensors(enabled: Boolean) {
        viewModelScope.launch { container.settingsDataStore.updateIntelligence { it.copy(proactiveSensorsEnabled = enabled) } }
    }

    fun setAmbientLightAdaptive(enabled: Boolean) {
        viewModelScope.launch { container.settingsDataStore.updateIntelligence { it.copy(ambientLightAdaptiveEnabled = enabled) } }
    }

    fun setThemeAccent(accent: ThemeAccent) {
        viewModelScope.launch { container.settingsDataStore.updateDisplay { it.copy(accent = accent) } }
    }

    fun setBackgroundStyle(style: BackgroundStyle) {
        viewModelScope.launch { container.settingsDataStore.updateDisplay { it.copy(backgroundStyle = style) } }
    }

    fun setOrientation(orientation: OrientationPreference) {
        container.displayControlManager.setOrientation(orientation, activityRef?.get())
        viewModelScope.launch { container.settingsDataStore.updateDisplay { it.copy(orientation = orientation) } }
    }

    fun setFullScreen(enabled: Boolean) {
        container.displayControlManager.setFullScreen(enabled, activityRef?.get())
        viewModelScope.launch { container.settingsDataStore.updateDisplay { it.copy(fullScreenDefault = enabled) } }
    }

    fun setKeepScreenAwake(enabled: Boolean) {
        container.displayControlManager.setKeepScreenAwake(enabled, activityRef?.get())
        viewModelScope.launch { container.settingsDataStore.updateDisplay { it.copy(keepScreenAwake = enabled) } }
    }

    fun setDarkDisplayOverlay(enabled: Boolean) {
        container.displayControlManager.setDarkOverlay(enabled, activityRef?.get())
    }

    fun applyDisplayProfile(profile: DisplayProfile) {
        container.displayControlManager.setProfile(profile, activityRef?.get())
        viewModelScope.launch {
            when (profile) {
                DisplayProfile.NIGHT -> container.settingsDataStore.updateDisplay {
                    it.copy(polarity = ThemePolarity.DARK, appBrightness = 0.22f, defaultProfile = profile)
                }
                DisplayProfile.LOW_POWER -> {
                    container.settingsDataStore.updateFace { it.copy(animationsEnabled = false) }
                    container.settingsDataStore.updateDisplay { it.copy(defaultProfile = profile, keepScreenAwake = false) }
                }
                DisplayProfile.NORMAL -> {
                    container.settingsDataStore.updateFace { it.copy(animationsEnabled = true, eyesClosedManually = false) }
                    container.settingsDataStore.updateDisplay { it.copy(defaultProfile = profile, appBrightness = 0.75f) }
                }
                else -> container.settingsDataStore.updateDisplay { it.copy(defaultProfile = profile) }
            }
        }
    }

    fun setDashboardDensity(density: DashboardDensity) {
        viewModelScope.launch { container.settingsDataStore.updateDisplay { it.copy(dashboardDensity = density) } }
    }

    fun setHideLabels(hide: Boolean) {
        viewModelScope.launch { container.settingsDataStore.updateDisplay { it.copy(hideDashboardLabels = hide) } }
    }

    fun resetDisplayDefaults() {
        viewModelScope.launch {
            container.settingsDataStore.resetDisplayDefaults()
            container.displayControlManager.setDarkOverlay(false, activityRef?.get())
        }
    }

    fun updateCalibration(transform: (CalibrationPreferences) -> CalibrationPreferences) {
        viewModelScope.launch { container.settingsDataStore.updateCalibration(transform) }
    }

    fun resetCalibration() {
        viewModelScope.launch { container.settingsDataStore.resetCalibrationDefaults() }
    }

    fun toggleCalibrationGrid() = container.displayControlManager.toggleCalibrationGrid()
    fun toggleBoundaryTest() = container.displayControlManager.toggleBoundaryTest()
    fun toggleCenterMarker() = container.displayControlManager.toggleCenterMarker()

    // Voice & Intelligence settings
    fun setVoiceEnabled(enabled: Boolean) {
        viewModelScope.launch { container.settingsDataStore.updateVoice { it.copy(voiceEnabled = enabled) } }
    }

    fun setSpeakResponses(enabled: Boolean) {
        viewModelScope.launch { container.settingsDataStore.updateVoice { it.copy(speakResponses = enabled) } }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { container.settingsDataStore.updateVoice { it.copy(speechRate = rate) } }
    }

    fun setSpeechPitch(pitch: Float) {
        viewModelScope.launch { container.settingsDataStore.updateVoice { it.copy(speechPitch = pitch) } }
    }

    fun setVoiceLanguage(tag: String) {
        viewModelScope.launch { container.settingsDataStore.updateVoice { it.copy(languageTag = tag) } }
    }

    fun setSpeakingStyle(style: SpeakingStyle) {
        viewModelScope.launch { container.settingsDataStore.updateVoice { it.copy(speakingStyle = style) } }
    }

    fun setIntelligenceMode(mode: IntelligenceMode) {
        viewModelScope.launch { container.settingsDataStore.updateIntelligence { it.copy(mode = mode) } }
    }

    fun setSaveHistory(saveConvo: Boolean, saveCommands: Boolean) {
        viewModelScope.launch {
            container.settingsDataStore.updateIntelligence {
                it.copy(saveConversationHistory = saveConvo, saveCommandHistory = saveCommands)
            }
        }
    }

    fun clearAllLocalHistory() {
        viewModelScope.launch {
            container.repository.clearConversationHistory()
            container.repository.clearCommandHistory()
            showBannerOnce("history_cleared", "Local conversation and command history deleted.")
        }
    }

    fun clearDiagnostics() {
        viewModelScope.launch { container.repository.clearDiagnostics() }
    }

    // Camera Vision Actions
    fun bindCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        container.cameraVisionManager.bindPreview(lifecycleOwner, previewView) { reportError(it) }
    }

    fun toggleCameraLens(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        container.cameraVisionManager.toggleLens(lifecycleOwner, previewView) { reportError(it) }
    }

    fun capturePhoto() {
        container.cameraVisionManager.capturePhoto(
            onCaptured = {
                showBannerOnce("photo_captured_${System.currentTimeMillis() / 1000}", "Photo captured locally.")
            },
            onError = { reportError(it) }
        )
    }

    fun clearCapturedPhoto() {
        container.cameraVisionManager.clearCapture()
    }

    fun releaseCamera() {
        container.cameraVisionManager.releaseCamera()
    }

    fun analyzeCapturedPhoto(prompt: String = "Describe what you see clearly for a personal robot.") {
        val bmp = capturedBitmap.value ?: return
        val net = container.systemMonitor.networkState.value
        val prefs = preferences.value
        viewModelScope.launch {
            _aiRequestState.value = AIRequestState.Loading
            val res = container.hybridIntelligenceManager.analyzeCapturedImage(
                bitmap = bmp,
                prompt = prompt,
                mode = prefs.intelligence.mode,
                network = net,
                style = prefs.voice.speakingStyle,
                onPartial = { partial ->
                    _aiRequestState.value = AIRequestState.Streaming(partial)
                    container.cameraVisionManager.updateAnalysis(partial)
                }
            )
            res.onSuccess { (text, model) ->
                _aiRequestState.value = AIRequestState.Success(text, model)
                _lastAiRequestTime.value = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
                container.cameraVisionManager.updateAnalysis(text)
                respond(text, speak = true)
            }.onFailure { throwable ->
                val err = (throwable as? RobocoreException)?.error
                    ?: RobocoreError.AiServiceUnavailable("Vision analysis failed")
                _aiRequestState.value = AIRequestState.Error(err)
                reportError(err)
                container.cameraVisionManager.updateAnalysis("Unavailable: ${err.userMessage}")
            }
        }
    }

    fun verifyTvScreenWithVision(expectedApp: String = "YouTube") {
        val prompt = """
            [Visual Estimate — TV Verification]
            Look at the television screen in this photograph.
            1. Does the TV appear powered ON and visible?
            2. Is $expectedApp open, or are search results / a video player visible?
            3. Briefly describe what is shown on the TV screen in 1-2 sentences, and note if glare or framing makes verification uncertain.
        """.trimIndent()
        val bmp = capturedBitmap.value ?: return
        val net = container.systemMonitor.networkState.value
        val prefs = preferences.value
        viewModelScope.launch {
            _aiRequestState.value = AIRequestState.Loading
            val res = container.hybridIntelligenceManager.analyzeCapturedImage(
                bitmap = bmp,
                prompt = prompt,
                mode = prefs.intelligence.mode,
                network = net,
                style = prefs.voice.speakingStyle,
                onPartial = { partial ->
                    val labeled = "[Visual Estimate — Unverified Device State]\n$partial"
                    _aiRequestState.value = AIRequestState.Streaming(labeled)
                    container.cameraVisionManager.updateAnalysis(labeled)
                }
            )
            res.onSuccess { (text, model) ->
                val labeled = "[Visual Estimate — Unverified Device State via $model]\n$text"
                _aiRequestState.value = AIRequestState.Success(labeled, model)
                _lastAiRequestTime.value = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
                container.cameraVisionManager.updateAnalysis(labeled)
                respond(labeled, speak = true)
            }.onFailure { throwable ->
                val err = (throwable as? RobocoreException)?.error
                    ?: RobocoreError.AiServiceUnavailable("TV visual check failed")
                _aiRequestState.value = AIRequestState.Error(err)
                reportError(err)
                container.cameraVisionManager.updateAnalysis("Visual TV check unavailable: ${err.userMessage}")
            }
        }
    }

    // Universal Device Control, Integrated TV & Universal Search
    fun discoverDevices() {
        viewModelScope.launch {
            val report = container.deviceControlEngine.discoverDevices(container.permissionManager.hasCameraPermission())
            showBannerOnce("disc_${System.currentTimeMillis() / 2000}", report.summary)
            _lastResponseText.value = report.summary
        }
    }

    fun probeAndAddTvIp(ipAddress: String, customName: String = "HiSilicon Smart TV") {
        val clean = ipAddress.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val dev = container.deviceControlEngine.probeAndAddTvIp(
                ipAddress = clean,
                name = customName.ifBlank { "Smart TV ($clean)" },
                hasCameraPermission = container.permissionManager.hasCameraPermission()
            )
            val msg = if (dev.connectionStatus == DeviceConnectionStatus.CONNECTED) {
                "Connected to ${dev.name} (${dev.tvProfile?.probedProtocolsSummary})."
            } else {
                "No supported TV endpoint responded at $clean."
            }
            _lastResponseText.value = msg
            showBannerOnce("probe_${dev.deviceId}_${dev.connectionStatus.name}", msg, isWarning = dev.connectionStatus != DeviceConnectionStatus.CONNECTED)
        }
    }

    fun selectDevice(deviceId: String) {
        container.deviceControlEngine.selectDevice(deviceId)
    }

    fun connectDevice(deviceId: String) {
        viewModelScope.launch {
            val (ok, msg) = container.deviceControlEngine.connectDevice(deviceId, container.permissionManager.hasCameraPermission())
            _lastResponseText.value = msg
            showBannerOnce("conn_${deviceId}_$ok", msg, isWarning = !ok)
        }
    }

    fun disconnectDevice(deviceId: String) {
        viewModelScope.launch {
            val msg = container.deviceControlEngine.disconnectDevice(deviceId)
            _lastResponseText.value = msg
        }
    }

    fun removeDevice(deviceId: String) {
        viewModelScope.launch {
            val msg = container.deviceControlEngine.removeDevice(deviceId)
            _lastResponseText.value = msg
        }
    }

    fun cancelDeviceTask() {
        container.deviceControlEngine.cancelActiveTask()
        _lastResponseText.value = "Active device task cancelled."
    }

    fun runTvAction(action: TvCommandAction, appName: String = "YouTube", query: String = "", resultIndex: Int = 1) {
        viewModelScope.launch {
            val exec = container.deviceControlEngine.executeSingleTvCommand(
                action = action,
                appName = appName,
                query = query,
                resultIndex = resultIndex,
                hasCameraPermission = container.permissionManager.hasCameraPermission()
            )
            _lastResponseText.value = exec.summary
        }
    }

    fun runMultiStepTvTask(instruction: String, appName: String = "YouTube", query: String = "", selectIndex: Int? = 1) {
        viewModelScope.launch {
            val exec = container.deviceControlEngine.executeMultiStepYouTubeTvTask(
                instruction = instruction,
                appName = appName,
                searchQuery = query,
                selectResultIndex = selectIndex,
                hasCameraPermission = container.permissionManager.hasCameraPermission()
            )
            _lastResponseText.value = exec.summary
        }
    }

    fun startTvPairing(deviceId: String) {
        viewModelScope.launch {
            val state = container.deviceControlEngine.startTvPairing(deviceId)
            _lastResponseText.value = state.message
        }
    }

    fun submitTvPairingPin(deviceId: String, pinCode: String) {
        viewModelScope.launch {
            val state = container.deviceControlEngine.submitTvPairingPin(
                deviceId = deviceId,
                pinCode = pinCode,
                hasCameraPermission = container.permissionManager.hasCameraPermission()
            )
            _lastResponseText.value = state.message
        }
    }

    fun cancelTvPairing() {
        container.deviceControlEngine.cancelTvPairing()
        _lastResponseText.value = "TV pairing cancelled."
    }

    fun sendTvText(text: String) {
        viewModelScope.launch {
            val exec = container.deviceControlEngine.sendTvText(
                text = text,
                hasCameraPermission = container.permissionManager.hasCameraPermission()
            )
            _lastResponseText.value = exec.summary
        }
    }

    fun runUniversalSearch(query: String) {
        runUniversalSearchInternal(query)
    }

    private fun runUniversalSearchInternal(query: String): List<UniversalSearchHit> {
        val hits = container.universalSearchEngine.search(
            query = query,
            devices = deviceState.value.registeredDevices,
            routines = routines.value
        )
        container.deviceControlEngine.updateSearchResults(query, hits)
        return hits
    }

    fun executeSearchHit(hit: UniversalSearchHit) {
        if (!hit.isExecutable) {
            showBannerOnce("hit_unavail_${hit.id}", hit.subtitle, isWarning = true)
            return
        }
        when {
            hit.id.startsWith("dev_") && hit.sourceDeviceId != null -> {
                selectDevice(hit.sourceDeviceId)
                connectDevice(hit.sourceDeviceId)
            }
            hit.id.startsWith("tv_search_") -> {
                runMultiStepTvTask(
                    instruction = "Open YouTube on TV and search \"${hit.queryText}\"",
                    appName = "YouTube",
                    query = hit.queryText,
                    selectIndex = null
                )
            }
            hit.id.startsWith("tv_app_") -> {
                runTvAction(TvCommandAction.LAUNCH_APP, appName = hit.sourceApp)
            }
            hit.id.startsWith("scene_") -> {
                val rId = hit.id.removePrefix("scene_")
                routines.value.firstOrNull { it.id == rId }?.let { executeRoutine(it) }
            }
            hit.id.startsWith("app_") -> {
                val pkg = hit.id.removePrefix("app_")
                try {
                    val ctx = getApplication<Application>()
                    val launchIntent = ctx.packageManager.getLaunchIntentForPackage(pkg)
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        ctx.startActivity(launchIntent)
                        _lastResponseText.value = "Opened ${hit.sourceApp} on phone."
                    } else {
                        showBannerOnce("app_err_$pkg", "No launchable screen for ${hit.sourceApp}.", isWarning = true)
                    }
                } catch (_: Exception) {
                    showBannerOnce("app_err_$pkg", "Unable to launch ${hit.sourceApp}.", isWarning = true)
                }
            }
            hit.id.startsWith("cmd_") -> {
                processInput(hit.queryText)
            }
        }
    }

    // Hardware Simulation & Embodied VLA
    fun setHardwareSimulationEnabled(enabled: Boolean) {
        container.hardwareManager.setSimulationEnabled(enabled)
    }

    fun selectHardwareTransport(type: HardwareConnectionType) {
        container.hardwareManager.selectFutureTransport(type)
    }

    fun sendSimulatedDrive(type: HardwareCommandType) {
        viewModelScope.launch {
            val validation = container.hardwareManager.sendSimulatedDriveCommand(type)
            if (!validation.approved) {
                showBannerOnce("hw_blocked_${System.currentTimeMillis() / 1000}", validation.reason, isWarning = true)
            }
        }
    }

    fun triggerEmergencyStop() {
        container.hardwareManager.triggerEmergencyStop()
        _manualExpression.value = RobotExpression.ALERT
        respond("Emergency Stop engaged. Simulated motion halted.", speak = true)
    }

    fun clearEmergencyStop() {
        container.hardwareManager.clearEmergencyStop()
        _manualExpression.value = RobotExpression.NEUTRAL
    }

    fun runEmbodiedVla(instruction: String) {
        viewModelScope.launch {
            container.embodiedEngine.evaluateVlaInstruction(
                instruction = instruction,
                bitmap = capturedBitmap.value,
                intelligenceMode = preferences.value.intelligence.mode,
                network = container.systemMonitor.networkState.value
            )
        }
    }

    fun moveVirtualRobotTo(entity: VirtualEntity) {
        container.embodiedEngine.navigateVirtualRobotTo(entity)
    }

    fun cancelEmbodiedTask() {
        container.embodiedEngine.cancelActiveTask()
    }

    // Smart Routines & Scenes (with honest TV capability checking)
    fun executeRoutine(routine: Routine) {
        viewModelScope.launch {
            val skippedTvSteps = mutableListOf<String>()
            val executedSteps = mutableListOf<String>()
            val hasCam = container.permissionManager.hasCameraPermission()

            for (action in routine.actions) {
                when (action.type) {
                    RoutineActionType.SET_EXPRESSION -> {
                        RobotExpression.entries.find { it.name == action.parameter }?.let {
                            _manualExpression.value = it
                            executedSteps += "Face ${it.label}"
                        }
                    }
                    RoutineActionType.SET_THEME_POLARITY -> {
                        ThemePolarity.entries.find { it.name == action.parameter }?.let {
                            setThemePolarity(it)
                            executedSteps += "Theme ${it.name}"
                        }
                    }
                    RoutineActionType.SET_BRIGHTNESS -> {
                        action.parameter.toFloatOrNull()?.let {
                            setAppBrightness(it)
                            executedSteps += "Brightness ${(it * 100).toInt()}%"
                        }
                    }
                    RoutineActionType.SET_ORIENTATION -> {
                        OrientationPreference.entries.find { it.name == action.parameter }?.let {
                            setOrientation(it)
                            executedSteps += it.name
                        }
                    }
                    RoutineActionType.SET_FULLSCREEN -> {
                        setFullScreen(action.parameter.toBooleanStrictOrNull() ?: true)
                    }
                    RoutineActionType.SET_KEEP_AWAKE -> {
                        setKeepScreenAwake(action.parameter.toBooleanStrictOrNull() ?: true)
                    }
                    RoutineActionType.SET_ANIMATION_SPEED -> {
                        action.parameter.toFloatOrNull()?.let { setBlinkSpeed(it) }
                    }
                    RoutineActionType.SET_DISPLAY_PROFILE -> {
                        DisplayProfile.entries.find { it.name == action.parameter }?.let {
                            applyDisplayProfile(it)
                            executedSteps += "Profile ${it.name}"
                        }
                    }
                    RoutineActionType.SPEAK_TEXT -> {
                        respond(action.parameter, speak = true)
                    }
                    RoutineActionType.REPORT_TIME_BATTERY -> {
                        val msg = "Time is ${_robotState.value.currentTime}. Battery is ${_robotState.value.batteryStatus.statusLabel}."
                        respond(msg, speak = true)
                    }
                    RoutineActionType.DEVICE_LAUNCH_APP -> {
                        val exec = container.deviceControlEngine.executeSingleTvCommand(
                            action = TvCommandAction.LAUNCH_APP,
                            appName = action.parameter.ifBlank { "YouTube" },
                            hasCameraPermission = hasCam
                        )
                        if (exec.status == DeviceTaskStatus.COMPLETED) {
                            executedSteps += "TV ${action.parameter}"
                        } else {
                            skippedTvSteps += "TV launch ${action.parameter} (${exec.status.label})"
                        }
                    }
                    RoutineActionType.DEVICE_SEARCH -> {
                        val exec = container.deviceControlEngine.executeSingleTvCommand(
                            action = TvCommandAction.SEARCH_CONTENT,
                            appName = "YouTube",
                            query = action.parameter,
                            hasCameraPermission = hasCam
                        )
                        if (exec.status == DeviceTaskStatus.COMPLETED) {
                            executedSteps += "TV Search"
                        } else {
                            skippedTvSteps += "TV search (${exec.status.label})"
                        }
                    }
                    RoutineActionType.DEVICE_SET_VOLUME -> {
                        val act = when (action.parameter.uppercase()) {
                            "UP" -> TvCommandAction.VOLUME_UP
                            "DOWN" -> TvCommandAction.VOLUME_DOWN
                            else -> TvCommandAction.MUTE
                        }
                        val exec = container.deviceControlEngine.executeSingleTvCommand(act, hasCameraPermission = hasCam)
                        if (exec.status == DeviceTaskStatus.COMPLETED) {
                            executedSteps += "TV ${action.parameter}"
                        } else {
                            skippedTvSteps += "TV ${action.parameter} (${exec.status.label})"
                        }
                    }
                }
            }
            val summary = if (skippedTvSteps.isEmpty()) {
                "Scene '${routine.name}' completed (${executedSteps.size} steps)."
            } else {
                "Scene '${routine.name}' partial: phone steps ran, skipped/unverified TV actions: ${skippedTvSteps.joinToString()}."
            }
            _lastResponseText.value = summary
            showBannerOnce("routine_${routine.id}_${skippedTvSteps.size}", summary, isWarning = skippedTvSteps.isNotEmpty())
        }
    }

    fun saveCustomRoutine(name: String, trigger: String, actions: List<com.example.model.RoutineAction>, scheduleLabel: String = "") {
        if (name.isBlank() || trigger.isBlank() || actions.isEmpty()) {
            reportError(RobocoreError.InvalidRoutine("Name, trigger phrase, and at least one action are required."))
            return
        }
        viewModelScope.launch {
            container.repository.saveRoutine(
                Routine(
                    id = "custom_${UUID.randomUUID().toString().take(6)}",
                    name = name.trim(),
                    triggerPhrase = trigger.trim().lowercase(),
                    enabled = true,
                    isPreset = false,
                    actions = actions,
                    scheduleLabel = scheduleLabel.trim()
                )
            )
        }
    }

    fun updateRoutineDetails(routine: Routine, newName: String, newTrigger: String, newSchedule: String) {
        if (newName.isBlank() || newTrigger.isBlank()) return
        viewModelScope.launch {
            container.repository.saveRoutine(
                routine.copy(
                    name = newName.trim(),
                    triggerPhrase = newTrigger.trim().lowercase(),
                    scheduleLabel = newSchedule.trim()
                )
            )
        }
    }

    fun toggleRoutineEnabled(routine: Routine) {
        viewModelScope.launch {
            container.repository.saveRoutine(routine.copy(enabled = !routine.enabled))
        }
    }

    fun deleteRoutine(routine: Routine) {
        viewModelScope.launch {
            container.repository.deleteRoutine(routine.id)
        }
    }

    fun dismissBanner() {
        _activeBanner.value = null
    }

    private fun showBannerOnce(id: String, message: String, isWarning: Boolean = false) {
        if (lastShownBannerId == id) return
        lastShownBannerId = id
        _activeBanner.value = SystemBanner(id = id, message = message, isWarning = isWarning)
    }

    private fun reportError(error: RobocoreError) {
        _lastResponseText.value = error.userMessage
        showBannerOnce("err_${error.code}", error.userMessage, isWarning = true)
        viewModelScope.launch {
            container.repository.logError(error)
        }
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        container.systemMonitor.stop()
        container.sensorReflexManager.stop()
        container.voiceInputEngine.stopListening()
        container.ttsEngine.shutdown()
        container.cameraVisionManager.releaseCamera()
        container.deviceControlEngine.androidTvRemoteClient.disconnectRemote()
    }
}
