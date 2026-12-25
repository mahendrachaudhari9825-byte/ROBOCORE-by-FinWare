package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.face.VoiceModeOrb
import com.example.face.VoiceOrbState
import com.example.handsfree.HandsFreeServiceStatus
import com.example.model.AIRequestState
import com.example.model.DeviceConnectionStatus
import com.example.model.DeviceControlUiState
import com.example.model.EyeStyle
import com.example.model.ListeningState
import com.example.model.RobocorePreferences
import com.example.model.RobotExpression
import com.example.model.RobotMode
import com.example.model.RobotState
import com.example.model.SpeechOutputState
import com.example.ui.components.GlassPillCard
import com.example.ui.components.SystemBannerCard
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess

private val PureBlack = Color(0xFF000000)
private val GoogleBlue = Color(0xFF4285F4)
private val GoogleRed = Color(0xFFEA4335)
private val GoogleYellow = Color(0xFFFBBC05)
private val GoogleGreen = Color(0xFF34A853)

@Composable
fun DashboardHostScreen(
    robotState: RobotState,
    preferences: RobocorePreferences,
    onNavigate: (RobotMode) -> Unit,
    onListenClick: () -> Unit,
    onStopListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onExpressionSelect: (RobotExpression) -> Unit,
    onDismissBanner: () -> Unit,
    onWakeFromDarkOverlay: () -> Unit,
    onEyeStyleSelect: (EyeStyle) -> Unit = {},
    onToggleAnimations: (Boolean) -> Unit = {},
    onToggleEyesClosed: (Boolean) -> Unit = {},
    manualBlinkPulse: Int = 0,
    touchBurstPulse: Int = 0,
    onFaceTouchReaction: (String) -> Unit = {},
    onCycleStudioPalette: () -> Unit = {},
    onToggleHandsFree: (Boolean) -> Unit = {},
    onToggleTorch: () -> Unit = {},
    onPauseResumeTimer: () -> Unit = {},
    onCancelTimer: () -> Unit = {},
    handsFreeStatus: HandsFreeServiceStatus = HandsFreeServiceStatus(),
    onToggleGlobalBackgroundVoice: () -> Unit = {},
    deviceState: DeviceControlUiState = DeviceControlUiState(),
    audioLevel: Float = 0f,
    modifier: Modifier = Modifier
) {
    val isFullScreenVoice = robotState.mode == RobotMode.FULLSCREEN_ROBOT
    var showMoreSheet by rememberSaveable { mutableStateOf(false) }

    if (isFullScreenVoice) {
        BackHandler { onNavigate(RobotMode.DASHBOARD) }
    } else if (showMoreSheet) {
        BackHandler { showMoreSheet = false }
    }

    val isListening = robotState.listeningState == ListeningState.LISTENING || handsFreeStatus.isListeningNow
    val isSpeaking = robotState.speechState == SpeechOutputState.SPEAKING
    val isThinking = robotState.aiRequestState is AIRequestState.Loading ||
        robotState.listeningState == ListeningState.PROCESSING

    val orbState = when {
        isSpeaking -> VoiceOrbState.SPEAKING
        isThinking -> VoiceOrbState.THINKING
        isListening -> VoiceOrbState.LISTENING
        else -> VoiceOrbState.IDLE
    }

    // Subtle organic reactivity when speaking even without mic input
    val effectiveAudioLevel = when {
        isListening -> audioLevel.coerceIn(0f, 1f)
        isSpeaking -> 0.52f
        isThinking -> 0.25f
        else -> 0f
    }

    val orbTapAction: () -> Unit = {
        when {
            isSpeaking -> onStopSpeaking()
            isListening -> onStopListening()
            else -> onListenClick()
        }
    }

    val tvConnected = deviceState.connectedTelevision?.connectionStatus == DeviceConnectionStatus.CONNECTED

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PureBlack)
            .testTag(if (isFullScreenVoice) "fullscreen_robot_face_container" else "minimal_orb_home_container")
    ) {
        if (isFullScreenVoice) {
            FullScreenVoiceOrbLayout(
                robotState = robotState,
                orbState = orbState,
                audioLevel = effectiveAudioLevel,
                animationsEnabled = preferences.face.animationsEnabled,
                handsFreeStatus = handsFreeStatus,
                tvConnected = tvConnected,
                onOrbTap = orbTapAction,
                onStopListening = onStopListening,
                onStopSpeaking = onStopSpeaking,
                onExitFullScreen = { onNavigate(RobotMode.DASHBOARD) }
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val orbDp = if (maxHeight < 420.dp) {
                    (maxHeight * 0.44f).coerceIn(124.dp, 184.dp)
                } else {
                    (minOf(maxWidth, maxHeight) * 0.62f).coerceIn(196.dp, 340.dp)
                }

                // Top: single ultra-minimal translucent glass status pill
                GlassPillCard(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 14.dp, start = 16.dp, end = 16.dp),
                    tintAlpha = 0.06f,
                    borderAlpha = 0.14f
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StatusDot(
                            color = when (orbState) {
                                VoiceOrbState.LISTENING -> GoogleRed
                                VoiceOrbState.THINKING -> GoogleYellow
                                VoiceOrbState.SPEAKING -> GoogleGreen
                                VoiceOrbState.IDLE -> GoogleBlue
                            }
                        )
                        Text(
                            text = "ROBOCORE",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White.copy(alpha = 0.92f)
                        )
                        Text(
                            text = "• ${robotState.currentTime}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.62f)
                        )
                        if (robotState.batteryStatus.percentage >= 0) {
                            Text(
                                text = "• ${robotState.batteryStatus.percentage}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.62f)
                            )
                        }
                        if (tvConnected) {
                            StatusDot(color = GoogleGreen)
                            Text(
                                text = "TV",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoogleGreen.copy(alpha = 0.95f)
                            )
                        }
                        if (handsFreeStatus.isServiceRunning) {
                            StatusDot(color = GoogleBlue)
                            Text(
                                text = "BG",
                                style = MaterialTheme.typography.labelSmall,
                                color = GoogleBlue.copy(alpha = 0.95f)
                            )
                        }
                    }
                }

                // Center: Pure black Voice Mode Orb centerpiece
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = orbTapAction
                            )
                            .testTag("orb_tap_target"),
                        contentAlignment = Alignment.Center
                    ) {
                        VoiceModeOrb(
                            state = orbState,
                            audioLevel = effectiveAudioLevel,
                            size = orbDp,
                            reducedMotionOverride = if (!preferences.face.animationsEnabled) true else null
                        )
                    }

                    Text(
                        text = when (orbState) {
                            VoiceOrbState.LISTENING -> "Listening…"
                            VoiceOrbState.THINKING -> "Thinking…"
                            VoiceOrbState.SPEAKING -> "Speaking • tap to stop"
                            VoiceOrbState.IDLE -> "Tap orb to talk"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.64f)
                    )
                }

                // Bottom: 1 compact glass caption + EXACTLY 4 dock options
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val captionText = when {
                        isListening && robotState.voiceSession.partialTranscript.isNotBlank() ->
                            "\"${robotState.voiceSession.partialTranscript}\""
                        handsFreeStatus.lastHeardSpeech.isNotBlank() && isListening ->
                            "\"${handsFreeStatus.lastHeardSpeech}\""
                        else -> robotState.lastResponseText
                    }
                    if (preferences.voice.showTextResponse && captionText.isNotBlank()) {
                        GlassPillCard(
                            shape = RoundedCornerShape(18.dp),
                            tintAlpha = 0.06f,
                            borderAlpha = 0.12f,
                            modifier = Modifier.widthIn(max = 520.dp)
                        ) {
                            Text(
                                text = captionText,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.84f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }

                    // 4-option ultra-minimal glass action dock
                    GlassPillCard(
                        shape = RoundedCornerShape(28.dp),
                        tintAlpha = 0.08f,
                        borderAlpha = 0.18f,
                        modifier = Modifier.widthIn(max = 460.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MinimalDockAction(
                                icon = when {
                                    isSpeaking -> Icons.Default.VolumeOff
                                    isListening -> Icons.Default.MicOff
                                    else -> Icons.Default.Mic
                                },
                                label = when {
                                    isSpeaking -> "Stop"
                                    isListening -> "Mute"
                                    else -> "Listen"
                                },
                                accent = when {
                                    isSpeaking -> GoogleGreen
                                    isListening -> GoogleRed
                                    else -> GoogleBlue
                                },
                                isHighlighted = isListening || isSpeaking,
                                tag = "dashboard_mic_button",
                                onClick = orbTapAction
                            )
                            MinimalDockAction(
                                icon = Icons.Default.AutoAwesome,
                                label = "Voice AI",
                                accent = GoogleYellow,
                                isHighlighted = false,
                                tag = "nav_voice_command",
                                onClick = { onNavigate(RobotMode.VOICE_COMMAND) }
                            )
                            MinimalDockAction(
                                icon = Icons.Default.Tv,
                                label = "TV Hub",
                                accent = if (tvConnected) GoogleGreen else Color.White.copy(alpha = 0.88f),
                                isHighlighted = tvConnected,
                                tag = "nav_hardware_vla",
                                onClick = { onNavigate(RobotMode.CONTROL_HARDWARE) }
                            )
                            MinimalDockAction(
                                icon = Icons.Default.Apps,
                                label = "More",
                                accent = Color.White.copy(alpha = 0.88f),
                                isHighlighted = showMoreSheet,
                                tag = "dashboard_more_button",
                                onClick = { showMoreSheet = true }
                            )
                        }
                    }
                }
            }
        }

        // Compact frosted-glass More menu sheet (keeps main screen strictly <= 4 options)
        AnimatedVisibility(
            visible = showMoreSheet && !isFullScreenVoice,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showMoreSheet = false }
                    ),
                contentAlignment = Alignment.BottomCenter
            ) {
                GlassPillCard(
                    shape = RoundedCornerShape(24.dp),
                    tintAlpha = 0.12f,
                    borderAlpha = 0.22f,
                    modifier = Modifier
                        .padding(16.dp)
                        .widthIn(max = 460.dp)
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .testTag("more_actions_sheet")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Quick Controls",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                            IconButton(onClick = { showMoreSheet = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Close quick menu", tint = Color.White.copy(alpha = 0.8f))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SheetTile(
                                icon = Icons.Default.Fullscreen,
                                label = "Voice Mode",
                                tag = "nav_fullscreen_robot",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    showMoreSheet = false
                                    onNavigate(RobotMode.FULLSCREEN_ROBOT)
                                }
                            )
                            SheetTile(
                                icon = Icons.Default.CameraAlt,
                                label = "Vision",
                                tag = "nav_vision",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    showMoreSheet = false
                                    onNavigate(RobotMode.VISION)
                                }
                            )
                            SheetTile(
                                icon = Icons.Default.DisplaySettings,
                                label = "Display",
                                tag = "nav_display",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    showMoreSheet = false
                                    onNavigate(RobotMode.DISPLAY_CONTROL)
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SheetTile(
                                icon = Icons.Default.AllInclusive,
                                label = if (handsFreeStatus.isServiceRunning) "BG Wake On" else "BG Wake",
                                active = handsFreeStatus.isServiceRunning,
                                tag = "sheet_bg_wake_button",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onToggleGlobalBackgroundVoice()
                                    showMoreSheet = false
                                }
                            )
                            if (robotState.sensorTelemetry.torchSupported) {
                                SheetTile(
                                    icon = if (robotState.sensorTelemetry.isTorchOn) Icons.Default.FlashlightOn else Icons.Default.FlashlightOff,
                                    label = if (robotState.sensorTelemetry.isTorchOn) "Torch On" else "Torch",
                                    active = robotState.sensorTelemetry.isTorchOn,
                                    tag = "sheet_torch_button",
                                    modifier = Modifier.weight(1f),
                                    onClick = onToggleTorch
                                )
                            }
                            SheetTile(
                                icon = Icons.Default.Settings,
                                label = "Settings",
                                tag = "nav_settings",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    showMoreSheet = false
                                    onNavigate(RobotMode.SETTINGS_DIAGNOSTICS)
                                }
                            )
                        }
                    }
                }
            }
        }

        // Non-intrusive notification banner
        robotState.activeBanner?.let { banner ->
            SystemBannerCard(
                banner = banner,
                onDismiss = onDismissBanner,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp, start = 24.dp, end = 24.dp)
            )
        }

        // Dark Display Mode overlay
        if (robotState.displayState.isDarkOverlayActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PureBlack)
                    .testTag("dark_display_overlay")
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onWakeFromDarkOverlay
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "DARK DISPLAY MODE\nTap anywhere to wake",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.35f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun FullScreenVoiceOrbLayout(
    robotState: RobotState,
    orbState: VoiceOrbState,
    audioLevel: Float,
    animationsEnabled: Boolean,
    handsFreeStatus: HandsFreeServiceStatus,
    tvConnected: Boolean,
    onOrbTap: () -> Unit,
    onStopListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onExitFullScreen: () -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack)
    ) {
        val orbSize = (minOf(maxWidth, maxHeight) * 0.74f).coerceIn(220.dp, 400.dp)

        // Centered Orb
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOrbTap
                ),
            contentAlignment = Alignment.Center
        ) {
            VoiceModeOrb(
                state = orbState,
                audioLevel = audioLevel,
                size = orbSize,
                reducedMotionOverride = if (!animationsEnabled) true else null
            )
        }

        // Top-left minimal state badge
        GlassPillCard(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(16.dp),
            tintAlpha = 0.06f,
            borderAlpha = 0.14f
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusDot(
                    color = when (orbState) {
                        VoiceOrbState.LISTENING -> GoogleRed
                        VoiceOrbState.THINKING -> GoogleYellow
                        VoiceOrbState.SPEAKING -> GoogleGreen
                        VoiceOrbState.IDLE -> GoogleBlue
                    }
                )
                val extras = buildString {
                    append(orbState.label.uppercase())
                    if (tvConnected) append(" • TV")
                    if (handsFreeStatus.isServiceRunning) append(" • BG")
                }
                Text(
                    text = extras,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }

        // Top-right exit button
        Surface(
            onClick = onExitFullScreen,
            shape = CircleShape,
            color = Color.White.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp)
                .size(48.dp)
                .testTag("exit_fullscreen_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.FullscreenExit,
                    contentDescription = "Exit voice mode",
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Bottom caption & quick mic/stop
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (robotState.lastResponseText.isNotBlank()) {
                Text(
                    text = robotState.lastResponseText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
            if (orbState == VoiceOrbState.LISTENING || orbState == VoiceOrbState.SPEAKING) {
                GlassPillCard(
                    modifier = Modifier
                        .height(48.dp)
                        .clickable { if (orbState == VoiceOrbState.SPEAKING) onStopSpeaking() else onStopListening() }
                        .testTag("fullscreen_mic_button"),
                    tintAlpha = 0.12f,
                    borderAlpha = 0.22f
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (orbState == VoiceOrbState.SPEAKING) Icons.Default.VolumeOff else Icons.Default.MicOff,
                            contentDescription = "Stop",
                            tint = if (orbState == VoiceOrbState.SPEAKING) StatusSuccess else StatusError,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (orbState == VoiceOrbState.SPEAKING) "Stop Voice" else "Stop Listening",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalDockAction(
    icon: ImageVector,
    label: String,
    accent: Color,
    isHighlighted: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (isHighlighted) accent.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick)
            .widthIn(min = 56.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = if (isHighlighted) 0.98f else 0.72f),
            maxLines = 1
        )
    }
}

@Composable
private fun SheetTile(
    icon: ImageVector,
    label: String,
    tag: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onClick: () -> Unit
) {
    val bg = if (active) GoogleBlue.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f)
    val border = if (active) GoogleBlue.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.12f)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = modifier
            .height(68.dp)
            .testTag(tag)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) GoogleBlue else Color.White.copy(alpha = 0.88f),
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StatusDot(color: Color) {
    Box(
        modifier = Modifier
            .size(7.dp)
            .background(color, CircleShape)
    )
}
