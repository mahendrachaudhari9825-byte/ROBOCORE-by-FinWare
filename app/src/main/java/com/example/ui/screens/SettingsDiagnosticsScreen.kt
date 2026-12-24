package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.handsfree.HandsFreeServiceStatus
import com.example.model.DiagnosticEntry
import com.example.model.IntelligenceMode
import com.example.model.RobocorePreferences
import com.example.model.RobotState
import com.example.model.SpeakingStyle
import com.example.ui.components.RobocoreTopBar
import com.example.ui.components.SkeuomorphicChassisCard
import com.example.ui.theme.LocalStudioColors
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.voice.TtsInitStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDiagnosticsScreen(
    robotState: RobotState,
    preferences: RobocorePreferences,
    diagnostics: List<DiagnosticEntry>,
    deviceSummary: String,
    ttsStatus: TtsInitStatus,
    ttsDetail: String,
    hasCameraHardware: Boolean,
    hasMicHardware: Boolean,
    handsFreeStatus: HandsFreeServiceStatus = HandsFreeServiceStatus(),
    onBackHome: () -> Unit,
    onOpenDisplayCalibration: () -> Unit,
    onVoiceEnabledChange: (Boolean) -> Unit,
    onSpeakResponsesChange: (Boolean) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSpeechPitchChange: (Float) -> Unit,
    onVoiceLanguageChange: (String) -> Unit,
    onSpeakingStyleChange: (SpeakingStyle) -> Unit,
    onIntelligenceModeChange: (IntelligenceMode) -> Unit,
    onSaveHistoryChange: (Boolean, Boolean) -> Unit,
    onHandsFreeLoopChange: (Boolean) -> Unit = {},
    onChimesEnabledChange: (Boolean) -> Unit = {},
    onProactiveSensorsChange: (Boolean) -> Unit = {},
    onAmbientLightAdaptiveChange: (Boolean) -> Unit = {},
    onStartBackgroundHandsFree: (Boolean) -> Unit = {},
    onStopBackgroundHandsFree: () -> Unit = {},
    onToggleNumbersOverlay: () -> Unit = {},
    onEmergencyStopAllVoice: () -> Unit = {},
    onOpenAccessibilitySettings: () -> Unit = {},
    onOpenOverlaySettings: () -> Unit = {},
    onOpenBatterySettings: () -> Unit = {},
    onClearHistory: () -> Unit,
    onClearDiagnostics: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestCameraPermission: () -> Unit
) {
    BackHandler(onBack = onBackHome)

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Voice & AI", "Background Control", "Diagnostics", "Capabilities")
    val studio = LocalStudioColors.current

    Column(modifier = Modifier.fillMaxSize()) {
        RobocoreTopBar(
            title = "Settings & Hands-Free Setup",
            subtitle = deviceSummary,
            onBackHome = onBackHome
        )

        TabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label, style = MaterialTheme.typography.labelLarge) }
                )
            }
        }

        when (selectedTab) {
            0 -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Eyes & Enclosure Studio", style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(onClick = onOpenDisplayCalibration, modifier = Modifier.height(48.dp)) {
                            Text("Display Studio")
                        }
                    }

                    Text("Intelligence Mode", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IntelligenceMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preferences.intelligence.mode == mode,
                                onClick = { onIntelligenceModeChange(mode) },
                                label = { Text(mode.displayName) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }

                    Text("Speaking Style", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpeakingStyle.entries.forEach { style ->
                            FilterChip(
                                selected = preferences.voice.speakingStyle == style,
                                onClick = { onSpeakingStyleChange(style) },
                                label = { Text(style.displayName) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }

                    Text("Speech Language (English, Hindi, Gujarati)", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("en-US" to "English (US)", "en-IN" to "English (IN)", "hi-IN" to "Hindi (hi-IN)", "gu-IN" to "Gujarati (gu-IN)").forEach { (tag, label) ->
                            FilterChip(
                                selected = preferences.voice.languageTag == tag,
                                onClick = { onVoiceLanguageChange(tag) },
                                label = { Text(label) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Enable Voice System", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = preferences.voice.voiceEnabled, onCheckedChange = onVoiceEnabledChange)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Speak Responses Aloud (TTS)", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = preferences.voice.speakResponses, onCheckedChange = onSpeakResponsesChange)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Hands-Free In-App Loop", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = preferences.voice.handsFreeLoopEnabled, onCheckedChange = onHandsFreeLoopChange)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Synth Audio Chimes", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = preferences.voice.chimesEnabled, onCheckedChange = onChimesEnabledChange)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Proactive Enclosure Motion Reflexes", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = preferences.intelligence.proactiveSensorsEnabled, onCheckedChange = onProactiveSensorsChange)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Ambient Light Adaptive Mood", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = preferences.intelligence.ambientLightAdaptiveEnabled, onCheckedChange = onAmbientLightAdaptiveChange)
                    }

                    Text("Speech Rate (${"%.2f".format(preferences.voice.speechRate)}x)", style = MaterialTheme.typography.bodyMedium)
                    Slider(value = preferences.voice.speechRate, onValueChange = onSpeechRateChange, valueRange = 0.5f..1.8f)

                    Text("Speech Pitch (${"%.2f".format(preferences.voice.speechPitch)}x)", style = MaterialTheme.typography.bodyMedium)
                    Slider(value = preferences.voice.speechPitch, onValueChange = onSpeechPitchChange, valueRange = 0.6f..1.6f)
                }
            }

            1 -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SkeuomorphicChassisCard(
                        accentBorder = if (handsFreeStatus.isServiceRunning) StatusSuccess else studio.primaryGlow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (handsFreeStatus.isServiceRunning) "Always-On Background Mic: ACTIVE" else "Always-On Background Mic: OFF",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (handsFreeStatus.isServiceRunning) StatusSuccess else studio.primaryGlow
                                    )
                                    Text(
                                        text = "App: ${handsFreeStatus.currentAppLabel} • Last: ${handsFreeStatus.lastExecutedAction}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        if (handsFreeStatus.isServiceRunning) onStopBackgroundHandsFree()
                                        else onStartBackgroundHandsFree(false)
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (handsFreeStatus.isServiceRunning) StatusError else MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("toggle_bg_handsfree_button")
                                ) {
                                    Icon(Icons.Default.Mic, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (handsFreeStatus.isServiceRunning) "Stop BG Mic" else "Start Always-On Mic")
                                }

                                OutlinedButton(
                                    onClick = onToggleNumbersOverlay,
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text(if (handsFreeStatus.numbersOverlayVisible) "Hide #" else "Show #")
                                }

                                OutlinedButton(
                                    onClick = onEmergencyStopAllVoice,
                                    border = BorderStroke(1.dp, StatusError),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = "Stop everything", tint = StatusError)
                                }
                            }
                        }
                    }

                    // Permissions checklist for cross-app hands-free control
                    PermissionStatusCard(
                        title = "1. Microphone (RECORD_AUDIO)",
                        granted = robotState.permissions.micGranted,
                        explanation = "Required for background speech recognition.",
                        onRequest = onRequestMicPermission,
                        onOpenSettings = onOpenAppSettings
                    )
                    PermissionStatusCard(
                        title = "2. Accessibility Control Service",
                        granted = handsFreeStatus.isAccessibilityEnabled,
                        explanation = "Allows scrolling, back, tapping buttons, and typing inside other apps.",
                        actionLabel = "Enable",
                        onRequest = onOpenAccessibilitySettings,
                        onOpenSettings = onOpenAccessibilitySettings
                    )
                    PermissionStatusCard(
                        title = "3. Floating Mic Orb & Numbers",
                        granted = handsFreeStatus.isOverlayPermissionGranted,
                        explanation = "Shows the minimal floating mic orb and numbered button badges over any app.",
                        actionLabel = "Allow",
                        onRequest = onOpenOverlaySettings,
                        onOpenSettings = onOpenOverlaySettings
                    )
                    PermissionStatusCard(
                        title = "4. Background Wake (Battery Exemption)",
                        granted = handsFreeStatus.isServiceRunning,
                        explanation = "Set ROBOCORE to Unrestricted / No restrictions so MIUI keeps it awake.",
                        actionLabel = "Battery",
                        onRequest = onOpenBatterySettings,
                        onOpenSettings = onOpenBatterySettings
                    )
                    PermissionStatusCard(
                        title = "Camera (CAMERA)",
                        granted = robotState.permissions.cameraGranted,
                        explanation = "Required only when opening Vision Camera mode.",
                        onRequest = onRequestCameraPermission,
                        onOpenSettings = onOpenAppSettings
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Security, contentDescription = "Safety", tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                "Safety Guardrails: Passwords and OTP fields are never entered or sent to AI. Send, Post, Delete, and Pay actions require voice confirmation. Say \"Stop\" to halt everything immediately.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Save Local Conversation History", style = MaterialTheme.typography.bodyLarge)
                        Switch(
                            checked = preferences.intelligence.saveConversationHistory,
                            onCheckedChange = { onSaveHistoryChange(it, preferences.intelligence.saveCommandHistory) }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Save Local Command History", style = MaterialTheme.typography.bodyLarge)
                        Switch(
                            checked = preferences.intelligence.saveCommandHistory,
                            onCheckedChange = { onSaveHistoryChange(preferences.intelligence.saveConversationHistory, it) }
                        )
                    }

                    Button(
                        onClick = onClearHistory,
                        colors = ButtonDefaults.buttonColors(containerColor = StatusError),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = "Delete history")
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Delete All Local History")
                    }
                }
            }

            2 -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("System Health Monitor", style = MaterialTheme.typography.titleMedium)
                    DiagnosticCategoryRow("APPLICATION", "ROBOCORE Active • $deviceSummary", true)
                    DiagnosticCategoryRow("HANDS-FREE", "Service=${handsFreeStatus.isServiceRunning} • A11y=${handsFreeStatus.isAccessibilityEnabled} • Overlay=${handsFreeStatus.isOverlayPermissionGranted}", handsFreeStatus.isAccessibilityEnabled)
                    DiagnosticCategoryRow("SENSORS", "Accel=${robotState.sensorTelemetry.accelAvailable} • Light=${robotState.sensorTelemetry.ambientLux?.toInt() ?: "N/A"}lx • Torch=${robotState.sensorTelemetry.torchSupported}", true)
                    DiagnosticCategoryRow("DISPLAY", "Brightness ${(robotState.displayState.appBrightness * 100).toInt()}% • WRITE_SETTINGS: ${robotState.displayState.canWriteSystemSettings}", true)
                    DiagnosticCategoryRow("VOICE", "Mic HW: $hasMicHardware • STT: ${robotState.voiceSession.isSpeechRecognizerAvailable} • TTS: ${ttsStatus.label}", ttsStatus == TtsInitStatus.READY)
                    DiagnosticCategoryRow("CAMERA", "Hardware: $hasCameraHardware • Permission: ${robotState.permissions.cameraGranted} • State: ${robotState.cameraState.label}", hasCameraHardware && robotState.permissions.cameraGranted)
                    DiagnosticCategoryRow("AI", "${robotState.aiState.label} • Last Request: ${robotState.lastAiRequestTime}", robotState.networkState.isConnected)
                    DiagnosticCategoryRow("NETWORK", "${robotState.networkState.transportLabel} (Wi-Fi=${robotState.networkState.isWifi})", robotState.networkState.isConnected)

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Diagnostic Log (${diagnostics.size})", style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(onClick = onClearDiagnostics, modifier = Modifier.height(48.dp)) {
                            Text("Clear Log")
                        }
                    }
                    if (diagnostics.isEmpty()) {
                        Text("No diagnostic errors recorded.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        diagnostics.forEach { d ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, StatusError.copy(alpha = 0.5f))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                    Text("[${d.category}] ${d.code}", style = MaterialTheme.typography.labelSmall, color = StatusError)
                                    Text(d.message, style = MaterialTheme.typography.bodyMedium)
                                    Text("Recovery: ${d.recoveryHint}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            3 -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("ROBOCORE Capabilities Status", style = MaterialTheme.typography.titleMedium)
                    val items = listOf(
                        "Animated Robot Face (14 Expressions, 3 Styles, Parallax)" to "IMPLEMENTED",
                        "180+ Voice Tasks, Timers, Math & Routines" to "IMPLEMENTED",
                        "Phase 1: Cross-App Open, Continuous Scroll, Back, Home, Media, Stop" to "IMPLEMENTED",
                        "Phase 2: Cross-App Tap by Name / Numbers (#), Dictate, Search, Delete" to "IMPLEMENTED",
                        "Phase 3: Gemini AI Multi-Step, Memory & Eng/Hin/Guj Speech" to "IMPLEMENTED (Requires Network)",
                        "Privacy Guard (Blocks Password/OTP + Confirms Send/Post/Delete/Pay)" to "IMPLEMENTED",
                        "Hardware Simulation & Sensor Registry" to "SIMULATED (No Physical Motors)"
                    )
                    items.forEach { (feature, status) ->
                        DiagnosticCategoryRow(feature, status, "IMPLEMENTED" in status, isWarning = "SIMULATED" in status)
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionStatusCard(
    title: String,
    granted: Boolean,
    explanation: String,
    actionLabel: String = "Grant",
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, if (granted) StatusSuccess.copy(alpha = 0.5f) else StatusWarning.copy(alpha = 0.6f)),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("$title — ${if (granted) "Ready" else "Setup Needed"}", style = MaterialTheme.typography.titleMedium)
                Text(explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!granted) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = onRequest, modifier = Modifier.height(48.dp)) { Text(actionLabel) }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticCategoryRow(
    category: String,
    detail: String,
    isHealthy: Boolean,
    isWarning: Boolean = false
) {
    val color = when {
        isWarning -> StatusWarning
        isHealthy -> StatusSuccess
        else -> StatusError
    }
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(category, style = MaterialTheme.typography.labelLarge, color = color)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
