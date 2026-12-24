package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material3.Button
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
import com.example.face.RobotFaceCanvas
import com.example.model.BackgroundStyle
import com.example.model.CalibrationPreferences
import com.example.model.DashboardDensity
import com.example.model.DisplayProfile
import com.example.model.EyeStyle
import com.example.model.OrientationPreference
import com.example.model.RobocorePreferences
import com.example.model.RobotExpression
import com.example.model.RobotState
import com.example.model.StudioPalette
import com.example.model.ThemeAccent
import com.example.model.ThemePolarity
import com.example.ui.components.ChromaticStudioBackground
import com.example.ui.components.RobocoreTopBar
import com.example.ui.components.SkeuomorphicChassisCard
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DisplayCalibrationScreen(
    robotState: RobotState,
    preferences: RobocorePreferences,
    onBackHome: () -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onOpenSystemWriteSettings: () -> Unit,
    onPolarityChange: (ThemePolarity) -> Unit,
    onAccentChange: (ThemeAccent) -> Unit,
    onBackgroundChange: (BackgroundStyle) -> Unit,
    onOrientationChange: (OrientationPreference) -> Unit,
    onFullScreenChange: (Boolean) -> Unit,
    onKeepAwakeChange: (Boolean) -> Unit,
    onDarkOverlay: (Boolean) -> Unit,
    onProfileSelect: (DisplayProfile) -> Unit,
    onDensityChange: (DashboardDensity) -> Unit,
    onHideLabelsChange: (Boolean) -> Unit,
    onResetDisplayDefaults: () -> Unit,
    onEyeStyleChange: (EyeStyle) -> Unit,
    onEyeColorChange: (Long) -> Unit,
    onEyeSizeChange: (Float) -> Unit,
    onEyeSpacingChange: (Float) -> Unit,
    onBlinkSpeedChange: (Float) -> Unit,
    onAnimationsEnabledChange: (Boolean) -> Unit,
    onEyesClosedChange: (Boolean) -> Unit,
    onExpressionSelect: (RobotExpression) -> Unit,
    onUpdateCalibration: ((CalibrationPreferences) -> CalibrationPreferences) -> Unit,
    onResetCalibration: () -> Unit,
    onToggleGrid: () -> Unit,
    onToggleBoundary: () -> Unit,
    onToggleCenterMarker: () -> Unit,
    onStudioPaletteChange: (StudioPalette) -> Unit = {},
    onChromaticGradientsChange: (Boolean) -> Unit = {}
) {
    BackHandler(onBack = onBackHome)

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Display & Profiles", "Robot Face & Eyes", "Enclosure Calibration")

    Column(modifier = Modifier.fillMaxSize()) {
        RobocoreTopBar(
            title = "Display, Eyes & Calibration",
            subtitle = "App Brightness: ${(robotState.displayState.appBrightness * 100).roundToInt()}% • Profile: ${robotState.displayState.activeProfile.displayName}",
            onBackHome = onBackHome
        )

        TabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(title, style = MaterialTheme.typography.labelLarge) }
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
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        "Application Brightness: ${(robotState.displayState.appBrightness * 100).roundToInt()}%",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Slider(
                        value = robotState.displayState.appBrightness,
                        onValueChange = onBrightnessChange,
                        valueRange = 0.05f..1.0f,
                        modifier = Modifier.testTag("app_brightness_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("System-Wide Brightness Access (Optional)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (robotState.displayState.canWriteSystemSettings) {
                                    "WRITE_SETTINGS granted. App-window brightness still defaults for safe per-app control."
                                } else {
                                    "Optional permission not granted. App-window brightness works independently without system permissions."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(onClick = onOpenSystemWriteSettings, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Default.SettingsBrightness, contentDescription = "System write settings")
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Android Settings")
                        }
                    }

                    Text("Smart Display Profiles", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DisplayProfile.entries.forEach { profile ->
                            FilterChip(
                                selected = robotState.displayState.activeProfile == profile,
                                onClick = { onProfileSelect(profile) },
                                label = { Text(profile.displayName) }
                            )
                        }
                    }

                    Text("Shynography Chromatic Studio Palette", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioPalette.entries.forEach { palette ->
                            FilterChip(
                                selected = preferences.display.studioPalette == palette,
                                onClick = { onStudioPaletteChange(palette) },
                                label = { Text(palette.displayName) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("palette_chip_${palette.id}")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Full Chromatic Gradients Across Face & Screens", style = MaterialTheme.typography.bodyLarge)
                        Switch(
                            checked = preferences.display.chromaticGradientsEnabled,
                            onCheckedChange = onChromaticGradientsChange
                        )
                    }

                    Text("Theme Polarity & Accent", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemePolarity.entries.forEach { polarity ->
                            FilterChip(
                                selected = preferences.display.polarity == polarity,
                                onClick = { onPolarityChange(polarity) },
                                label = { Text(polarity.displayName) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                        ThemeAccent.entries.forEach { accent ->
                            FilterChip(
                                selected = preferences.display.accent == accent,
                                onClick = { onAccentChange(accent) },
                                label = { Text(accent.displayName) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }

                    Text("Background Style & Density", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BackgroundStyle.entries.forEach { bg ->
                            FilterChip(
                                selected = preferences.display.backgroundStyle == bg,
                                onClick = { onBackgroundChange(bg) },
                                label = { Text(bg.displayName) }
                            )
                        }
                        DashboardDensity.entries.forEach { density ->
                            FilterChip(
                                selected = preferences.display.dashboardDensity == density,
                                onClick = { onDensityChange(density) },
                                label = { Text("${density.displayName} Density") }
                            )
                        }
                    }

                    Text("App Orientation Lock", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OrientationPreference.entries.forEach { orient ->
                            FilterChip(
                                selected = robotState.displayState.orientation == orient,
                                onClick = { onOrientationChange(orient) },
                                label = { Text(orient.displayName) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Immersive Full-Screen Mode", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = robotState.displayState.isFullScreen, onCheckedChange = onFullScreenChange)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Keep Screen Awake in Robot Mode", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = robotState.displayState.keepScreenAwake, onCheckedChange = onKeepAwakeChange)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Hide Telemetry Field Labels", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = preferences.display.hideDashboardLabels, onCheckedChange = onHideLabelsChange)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { onDarkOverlay(true) }, modifier = Modifier.height(48.dp)) {
                            Text("Dark Display Overlay")
                        }
                        OutlinedButton(onClick = onResetDisplayDefaults, modifier = Modifier.height(48.dp)) {
                            Icon(Icons.Default.RestartAlt, contentDescription = "Reset display defaults")
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reset Display Defaults")
                        }
                    }
                }
            }

            1 -> {
                Row(
                    modifier = Modifier.fillMaxSize().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SkeuomorphicChassisCard(
                        modifier = Modifier.weight(0.45f).fillMaxHeight(),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            ChromaticStudioBackground(isFaceBackdrop = true)
                            RobotFaceCanvas(
                                expression = robotState.expression,
                                gazeDirection = robotState.gazeDirection,
                                facePreferences = preferences.face,
                                isListening = false,
                                isSpeaking = false,
                                faceOffsetX = preferences.calibration.faceOffsetX,
                                faceOffsetY = preferences.calibration.faceOffsetY,
                                tiltX = robotState.sensorTelemetry.tiltX,
                                tiltY = robotState.sensorTelemetry.tiltY
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(0.55f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Eye Design Style", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            EyeStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = preferences.face.eyeStyle == style,
                                    onClick = { onEyeStyleChange(style) },
                                    label = { Text(style.displayName) }
                                )
                            }
                        }

                        Text("Test All 14 Expressions", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            RobotExpression.entries.forEach { expr ->
                                FilterChip(
                                    selected = robotState.expression == expr,
                                    onClick = { onExpressionSelect(expr) },
                                    label = { Text(expr.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Text("Eye Colour", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                "Cyan" to 0xFF00E5FFL,
                                "Blue" to 0xFF4C9AFFL,
                                "Emerald" to 0xFF00FF9DL,
                                "Neon Magenta" to 0xFFFF2E93L,
                                "Holo Violet" to 0xFF9D4EDDL,
                                "Amber" to 0xFFFFB800L,
                                "Ice White" to 0xFFF1F5F9L
                            ).forEach { (label, hex) ->
                                FilterChip(
                                    selected = preferences.face.eyeColorHex == hex,
                                    onClick = { onEyeColorChange(hex) },
                                    label = { Text(label) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                        }

                        Text("Eye Size (${(preferences.face.eyeSizeScale * 100).roundToInt()}%)", style = MaterialTheme.typography.bodyMedium)
                        Slider(value = preferences.face.eyeSizeScale, onValueChange = onEyeSizeChange, valueRange = 0.6f..1.5f)

                        Text("Eye Spacing (${(preferences.face.eyeSpacingScale * 100).roundToInt()}%)", style = MaterialTheme.typography.bodyMedium)
                        Slider(value = preferences.face.eyeSpacingScale, onValueChange = onEyeSpacingChange, valueRange = 0.7f..1.4f)

                        Text("Blink Speed (${"%.1f".format(preferences.face.blinkSpeedMultiplier)}x)", style = MaterialTheme.typography.bodyMedium)
                        Slider(value = preferences.face.blinkSpeedMultiplier, onValueChange = onBlinkSpeedChange, valueRange = 0.5f..2.0f)

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Enable Eye Animations", style = MaterialTheme.typography.bodyLarge)
                            Switch(checked = preferences.face.animationsEnabled, onCheckedChange = onAnimationsEnabledChange)
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Close Eyelids Manually", style = MaterialTheme.typography.bodyLarge)
                            Switch(checked = preferences.face.eyesClosedManually, onCheckedChange = onEyesClosedChange)
                        }
                    }
                }
            }

            2 -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Physical Cardboard Enclosure Alignment", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Adjust layout positioning inside the app so ROBOCORE's eyes and telemetry align cleanly behind your cardboard cutout. Does not modify OS display resolution.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text("Horizontal Face Offset: ${preferences.calibration.faceOffsetX.roundToInt()} px", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = preferences.calibration.faceOffsetX,
                        onValueChange = { v -> onUpdateCalibration { it.copy(faceOffsetX = v) } },
                        valueRange = -120f..120f
                    )

                    Text("Vertical Face Offset: ${preferences.calibration.faceOffsetY.roundToInt()} px", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = preferences.calibration.faceOffsetY,
                        onValueChange = { v -> onUpdateCalibration { it.copy(faceOffsetY = v) } },
                        valueRange = -80f..80f
                    )

                    Text("Enclosure Safe Margin: ${preferences.calibration.safeMarginDp} dp", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = preferences.calibration.safeMarginDp.toFloat(),
                        onValueChange = { v -> onUpdateCalibration { it.copy(safeMarginDp = v.roundToInt()) } },
                        valueRange = 0f..48f
                    )

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = robotState.displayState.showCalibrationGrid,
                            onClick = onToggleGrid,
                            leadingIcon = { Icon(Icons.Default.GridOn, contentDescription = null) },
                            label = { Text("Calibration Grid") }
                        )
                        FilterChip(
                            selected = robotState.displayState.showBoundaryTest,
                            onClick = onToggleBoundary,
                            label = { Text("Boundary Frame Test") }
                        )
                        FilterChip(
                            selected = robotState.displayState.showCenterMarker,
                            onClick = onToggleCenterMarker,
                            label = { Text("Center Marker") }
                        )
                    }

                    OutlinedButton(onClick = onResetCalibration, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Default.RestartAlt, contentDescription = "Restore factory alignment")
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Restore Factory Positioning")
                    }
                }
            }
        }
    }
}
