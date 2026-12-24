package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.configureAppCheck
import com.example.model.RobotMode
import com.example.ui.components.ChromaticStudioBackground
import com.example.ui.screens.ControlEmbodiedScreen
import com.example.ui.screens.DashboardHostScreen
import com.example.ui.screens.DisplayCalibrationScreen
import com.example.ui.screens.SettingsDiagnosticsScreen
import com.example.ui.screens.VisionScreen
import com.example.ui.screens.VoiceCommandScreen
import com.example.ui.theme.RobocoreTheme

class MainActivity : ComponentActivity() {

    private val viewModel: RobocoreViewModel by viewModels {
        ViewModelProvider.AndroidViewModelFactory.getInstance(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check before UI, ViewModels, or AI calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        viewModel.attachActivity(this)

        setContent {
            val robotState by viewModel.robotState.collectAsStateWithLifecycle()
            val preferences by viewModel.preferences.collectAsStateWithLifecycle()
            val conversation by viewModel.conversationHistory.collectAsStateWithLifecycle()
            val commandHistory by viewModel.commandHistory.collectAsStateWithLifecycle()
            val routines by viewModel.routines.collectAsStateWithLifecycle()
            val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
            val ttsStatus by viewModel.ttsStatus.collectAsStateWithLifecycle()
            val ttsDetail by viewModel.ttsDetail.collectAsStateWithLifecycle()
            val capturedBitmap by viewModel.capturedBitmap.collectAsStateWithLifecycle()
            val captureInfo by viewModel.lastCaptureInfo.collectAsStateWithLifecycle()
            val useFrontCamera by viewModel.useFrontCamera.collectAsStateWithLifecycle()
            val embodiedState by viewModel.embodiedState.collectAsStateWithLifecycle()
            val deviceState by viewModel.deviceState.collectAsStateWithLifecycle()
            val manualBlinkPulse by viewModel.manualBlinkPulse.collectAsStateWithLifecycle()
            val touchBurstPulse by viewModel.touchBurstPulse.collectAsStateWithLifecycle()
            val handsFreeStatus by viewModel.handsFreeStatus.collectAsStateWithLifecycle()
            val liveAudioLevel by viewModel.container.voiceInputEngine.audioLevel.collectAsStateWithLifecycle()

            var pendingBackgroundStart = false

            val bluetoothScanLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) {
                viewModel.discoverDevices()
            }

            val startDeviceDiscovery = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.BLUETOOTH_CONNECT
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    bluetoothScanLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                } else {
                    viewModel.discoverDevices()
                }
            }

            val notifPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) {
                viewModel.startGlobalHandsFreeService(wakeWordRequired = false)
            }

            val launchBackgroundHandsFree = {
                val hasMic = ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            this@MainActivity,
                            Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        viewModel.startGlobalHandsFreeService(wakeWordRequired = false)
                    }
                }
            }

            val micPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                val rationale = ActivityCompat.shouldShowRequestPermissionRationale(
                    this@MainActivity,
                    Manifest.permission.RECORD_AUDIO
                )
                viewModel.onMicPermissionResult(granted, rationale)
                if (granted) {
                    if (pendingBackgroundStart) {
                        pendingBackgroundStart = false
                        launchBackgroundHandsFree()
                    } else {
                        viewModel.startVoiceListening { }
                    }
                } else {
                    pendingBackgroundStart = false
                }
            }

            val cameraPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                val rationale = ActivityCompat.shouldShowRequestPermissionRationale(
                    this@MainActivity,
                    Manifest.permission.CAMERA
                )
                viewModel.onCameraPermissionResult(granted, rationale)
            }

            val toggleBackgroundService: () -> Unit = {
                if (handsFreeStatus.isServiceRunning) {
                    viewModel.stopGlobalHandsFreeService()
                } else {
                    val hasMic = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!hasMic) {
                        pendingBackgroundStart = true
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        launchBackgroundHandsFree()
                    }
                }
            }

            RobocoreTheme(
                polarity = preferences.display.polarity,
                accent = preferences.display.accent,
                studioPalette = preferences.display.studioPalette,
                chromaticGradientsEnabled = preferences.display.chromaticGradientsEnabled,
                backgroundStyle = preferences.display.backgroundStyle
            ) {
                val useInsets = if (robotState.displayState.isFullScreen || robotState.displayState.isDarkOverlayActive) {
                    WindowInsets(0, 0, 0, 0)
                } else {
                    WindowInsets.safeDrawing
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    ChromaticStudioBackground(isFaceBackdrop = robotState.mode == RobotMode.FULLSCREEN_ROBOT)

                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = Color.Transparent,
                        contentWindowInsets = useInsets
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            when (robotState.mode) {
                                RobotMode.DASHBOARD, RobotMode.FULLSCREEN_ROBOT -> {
                                    DashboardHostScreen(
                                        robotState = robotState,
                                        preferences = preferences,
                                        onNavigate = viewModel::navigateTo,
                                        onListenClick = {
                                            viewModel.startVoiceListening {
                                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        },
                                        onStopListening = viewModel::stopVoiceListening,
                                        onStopSpeaking = viewModel::stopSpeaking,
                                        onExpressionSelect = viewModel::setManualExpression,
                                        onDismissBanner = viewModel::dismissBanner,
                                        onWakeFromDarkOverlay = { viewModel.setDarkDisplayOverlay(false) },
                                        onEyeStyleSelect = viewModel::setEyeStyle,
                                        onToggleAnimations = viewModel::setAnimationsEnabled,
                                        onToggleEyesClosed = viewModel::setEyesClosed,
                                        manualBlinkPulse = manualBlinkPulse,
                                        touchBurstPulse = touchBurstPulse,
                                        onFaceTouchReaction = viewModel::onFaceTouchReaction,
                                        onCycleStudioPalette = viewModel::cycleStudioPalette,
                                        onToggleHandsFree = viewModel::setHandsFreeLoop,
                                        onToggleTorch = { viewModel.toggleTorch() },
                                        onPauseResumeTimer = {
                                            if (robotState.activeTimer?.isRunning == true) {
                                                viewModel.pauseTimer()
                                            } else {
                                                viewModel.resumeTimer()
                                            }
                                        },
                                        onCancelTimer = viewModel::cancelTimer,
                                        handsFreeStatus = handsFreeStatus,
                                        onToggleGlobalBackgroundVoice = toggleBackgroundService,
                                        deviceState = deviceState,
                                        audioLevel = liveAudioLevel
                                    )
                                }

                                RobotMode.VOICE_COMMAND -> {
                                    VoiceCommandScreen(
                                        robotState = robotState,
                                        conversation = conversation,
                                        commandHistory = commandHistory,
                                        routines = routines,
                                        onBackHome = { viewModel.navigateTo(RobotMode.DASHBOARD) },
                                        onListenClick = {
                                            viewModel.startVoiceListening {
                                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        },
                                        onStopListening = viewModel::stopVoiceListening,
                                        onStopSpeaking = viewModel::stopSpeaking,
                                        onSubmitCommand = viewModel::processInput,
                                        onClearHistory = viewModel::clearAllLocalHistory,
                                        onRunRoutine = viewModel::executeRoutine,
                                        onToggleRoutine = viewModel::toggleRoutineEnabled,
                                        onDeleteRoutine = viewModel::deleteRoutine,
                                        onSaveCustomRoutine = viewModel::saveCustomRoutine,
                                        deviceState = deviceState,
                                        onUniversalSearch = viewModel::runUniversalSearch,
                                        onExecuteSearchHit = viewModel::executeSearchHit,
                                        onUpdateRoutineDetails = viewModel::updateRoutineDetails
                                    )
                                }

                                RobotMode.VISION -> {
                                    VisionScreen(
                                        robotState = robotState,
                                        capturedBitmap = capturedBitmap,
                                        captureInfo = captureInfo,
                                        useFrontCamera = useFrontCamera,
                                        hasCameraHardware = viewModel.container.systemMonitor.isCameraHardwareAvailable(),
                                        onRequestCameraPermission = {
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        },
                                        onBindCamera = viewModel::bindCamera,
                                        onToggleLens = viewModel::toggleCameraLens,
                                        onCapture = viewModel::capturePhoto,
                                        onRetake = viewModel::clearCapturedPhoto,
                                        onAnalyzePhoto = viewModel::analyzeCapturedPhoto,
                                        onVerifyTvScreen = { viewModel.verifyTvScreenWithVision() },
                                        onReleaseCamera = viewModel::releaseCamera,
                                        onBackHome = { viewModel.navigateTo(RobotMode.DASHBOARD) }
                                    )
                                }

                                RobotMode.DISPLAY_CONTROL -> {
                                    DisplayCalibrationScreen(
                                        robotState = robotState,
                                        preferences = preferences,
                                        onBackHome = { viewModel.navigateTo(RobotMode.DASHBOARD) },
                                        onBrightnessChange = viewModel::setAppBrightness,
                                        onOpenSystemWriteSettings = {
                                            startActivity(viewModel.container.permissionManager.createWriteSettingsIntent())
                                        },
                                        onPolarityChange = viewModel::setThemePolarity,
                                        onAccentChange = viewModel::setThemeAccent,
                                        onBackgroundChange = viewModel::setBackgroundStyle,
                                        onOrientationChange = viewModel::setOrientation,
                                        onFullScreenChange = viewModel::setFullScreen,
                                        onKeepAwakeChange = viewModel::setKeepScreenAwake,
                                        onDarkOverlay = viewModel::setDarkDisplayOverlay,
                                        onProfileSelect = viewModel::applyDisplayProfile,
                                        onDensityChange = viewModel::setDashboardDensity,
                                        onHideLabelsChange = viewModel::setHideLabels,
                                        onResetDisplayDefaults = viewModel::resetDisplayDefaults,
                                        onEyeStyleChange = viewModel::setEyeStyle,
                                        onEyeColorChange = viewModel::setEyeColor,
                                        onEyeSizeChange = viewModel::setEyeSize,
                                        onEyeSpacingChange = viewModel::setEyeSpacing,
                                        onBlinkSpeedChange = viewModel::setBlinkSpeed,
                                        onAnimationsEnabledChange = viewModel::setAnimationsEnabled,
                                        onEyesClosedChange = viewModel::setEyesClosed,
                                        onExpressionSelect = viewModel::setManualExpression,
                                        onUpdateCalibration = viewModel::updateCalibration,
                                        onResetCalibration = viewModel::resetCalibration,
                                        onToggleGrid = viewModel::toggleCalibrationGrid,
                                        onToggleBoundary = viewModel::toggleBoundaryTest,
                                        onToggleCenterMarker = viewModel::toggleCenterMarker,
                                        onStudioPaletteChange = viewModel::setStudioPalette,
                                        onChromaticGradientsChange = viewModel::setChromaticGradientsEnabled
                                    )
                                }

                                RobotMode.CONTROL_HARDWARE -> {
                                    ControlEmbodiedScreen(
                                        robotState = robotState,
                                        embodiedState = embodiedState,
                                        onBackHome = { viewModel.navigateTo(RobotMode.DASHBOARD) },
                                        onToggleSimulation = viewModel::setHardwareSimulationEnabled,
                                        onSelectTransport = viewModel::selectHardwareTransport,
                                        onDriveCommand = viewModel::sendSimulatedDrive,
                                        onEmergencyStop = viewModel::triggerEmergencyStop,
                                        onClearEmergencyStop = viewModel::clearEmergencyStop,
                                        onRunVlaInstruction = viewModel::runEmbodiedVla,
                                        onMoveVirtualEntity = viewModel::moveVirtualRobotTo,
                                        onCancelTask = viewModel::cancelEmbodiedTask,
                                        deviceState = deviceState,
                                        onDiscoverDevices = startDeviceDiscovery,
                                        onProbeTvIp = viewModel::probeAndAddTvIp,
                                        onSelectDevice = viewModel::selectDevice,
                                        onConnectDevice = viewModel::connectDevice,
                                        onDisconnectDevice = viewModel::disconnectDevice,
                                        onRemoveDevice = viewModel::removeDevice,
                                        onCancelDeviceTask = viewModel::cancelDeviceTask,
                                        onRunTvAction = viewModel::runTvAction,
                                        onRunMultiStepTvTask = viewModel::runMultiStepTvTask,
                                        onStartTvPairing = viewModel::startTvPairing,
                                        onSubmitTvPairingPin = viewModel::submitTvPairingPin,
                                        onCancelTvPairing = viewModel::cancelTvPairing,
                                        onSendTvText = viewModel::sendTvText
                                    )
                                }

                                RobotMode.SETTINGS_DIAGNOSTICS -> {
                                    SettingsDiagnosticsScreen(
                                        robotState = robotState,
                                        preferences = preferences,
                                        diagnostics = diagnostics,
                                        deviceSummary = viewModel.container.systemMonitor.deviceSummary(),
                                        ttsStatus = ttsStatus,
                                        ttsDetail = ttsDetail,
                                        hasCameraHardware = viewModel.container.systemMonitor.isCameraHardwareAvailable(),
                                        hasMicHardware = viewModel.container.systemMonitor.isMicrophoneHardwareAvailable(),
                                        handsFreeStatus = handsFreeStatus,
                                        onBackHome = { viewModel.navigateTo(RobotMode.DASHBOARD) },
                                        onOpenDisplayCalibration = { viewModel.navigateTo(RobotMode.DISPLAY_CONTROL) },
                                        onVoiceEnabledChange = viewModel::setVoiceEnabled,
                                        onSpeakResponsesChange = viewModel::setSpeakResponses,
                                        onSpeechRateChange = viewModel::setSpeechRate,
                                        onSpeechPitchChange = viewModel::setSpeechPitch,
                                        onVoiceLanguageChange = viewModel::setVoiceLanguage,
                                        onSpeakingStyleChange = viewModel::setSpeakingStyle,
                                        onIntelligenceModeChange = viewModel::setIntelligenceMode,
                                        onSaveHistoryChange = viewModel::setSaveHistory,
                                        onHandsFreeLoopChange = viewModel::setHandsFreeLoop,
                                        onChimesEnabledChange = viewModel::setChimesEnabled,
                                        onProactiveSensorsChange = viewModel::setProactiveSensors,
                                        onAmbientLightAdaptiveChange = viewModel::setAmbientLightAdaptive,
                                        onStartBackgroundHandsFree = { toggleBackgroundService() },
                                        onStopBackgroundHandsFree = viewModel::stopGlobalHandsFreeService,
                                        onToggleNumbersOverlay = viewModel::toggleGlobalNumbersOverlay,
                                        onEmergencyStopAllVoice = viewModel::stopGlobalEverything,
                                        onOpenAccessibilitySettings = {
                                            safeStartActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                        },
                                        onOpenOverlaySettings = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                                safeStartActivity(
                                                    Intent(
                                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                        Uri.parse("package:$packageName")
                                                    )
                                                )
                                            }
                                        },
                                        onOpenBatterySettings = {
                                            safeStartActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                        },
                                        onClearHistory = viewModel::clearAllLocalHistory,
                                        onClearDiagnostics = viewModel::clearDiagnostics,
                                        onOpenAppSettings = {
                                            safeStartActivity(viewModel.container.permissionManager.createAppDetailsIntent())
                                        },
                                        onRequestMicPermission = {
                                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        },
                                        onRequestCameraPermission = {
                                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun safeStartActivity(intent: Intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (_: Exception) {
            try {
                startActivity(viewModel.container.permissionManager.createAppDetailsIntent())
            } catch (_: Exception) {
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onResume()
    }
}
