package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Emergency
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.devices.TvCommandAction
import com.example.model.CapabilityImplementationStatus
import com.example.model.DeviceControlUiState
import com.example.model.EmbodiedUiState
import com.example.model.HardwareCommandType
import com.example.model.HardwareConnectionType
import com.example.model.HardwareStatusLabel
import com.example.model.RobotState
import com.example.model.VirtualEntity
import com.example.ui.components.RobocoreTopBar
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlEmbodiedScreen(
    robotState: RobotState,
    embodiedState: EmbodiedUiState,
    onBackHome: () -> Unit,
    onToggleSimulation: (Boolean) -> Unit,
    onSelectTransport: (HardwareConnectionType) -> Unit,
    onDriveCommand: (HardwareCommandType) -> Unit,
    onEmergencyStop: () -> Unit,
    onClearEmergencyStop: () -> Unit,
    onRunVlaInstruction: (String) -> Unit,
    onMoveVirtualEntity: (VirtualEntity) -> Unit,
    onCancelTask: () -> Unit,
    deviceState: DeviceControlUiState = DeviceControlUiState(),
    onDiscoverDevices: () -> Unit = {},
    onProbeTvIp: (String, String) -> Unit = { _, _ -> },
    onSelectDevice: (String) -> Unit = {},
    onConnectDevice: (String) -> Unit = {},
    onDisconnectDevice: (String) -> Unit = {},
    onRemoveDevice: (String) -> Unit = {},
    onCancelDeviceTask: () -> Unit = {},
    onRunTvAction: (TvCommandAction, String, String, Int) -> Unit = { _, _, _, _ -> },
    onRunMultiStepTvTask: (String, String, String, Int?) -> Unit = { _, _, _, _ -> },
    onStartTvPairing: (String) -> Unit = {},
    onSubmitTvPairingPin: (String, String) -> Unit = { _, _ -> },
    onCancelTvPairing: () -> Unit = {},
    onSendTvText: (String) -> Unit = {}
) {
    BackHandler(onBack = onBackHome)

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("TV & Devices", "Hardware Sim & Sensors", "VLA & Reasoning", "Map & Safety", "Sensors & Skills")

    Column(modifier = Modifier.fillMaxSize()) {
        RobocoreTopBar(
            title = "TV, Devices, Hardware & VLA",
            subtitle = deviceState.connectedTelevision?.let { "TV: ${it.name} (${it.connectionStatus.label})" }
                ?: robotState.hardwareState.statusNote,
            onBackHome = onBackHome
        )

        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 8.dp) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(label, style = MaterialTheme.typography.labelLarge) }
                )
            }
        }

        when (selectedTab) {
            0 -> TvAndDevicesTab(
                deviceState = deviceState,
                onDiscoverDevices = onDiscoverDevices,
                onProbeTvIp = onProbeTvIp,
                onSelectDevice = onSelectDevice,
                onConnectDevice = onConnectDevice,
                onDisconnectDevice = onDisconnectDevice,
                onRemoveDevice = onRemoveDevice,
                onCancelDeviceTask = onCancelDeviceTask,
                onRunTvAction = onRunTvAction,
                onRunMultiStepTvTask = onRunMultiStepTvTask,
                onStartTvPairing = onStartTvPairing,
                onSubmitTvPairingPin = onSubmitTvPairingPin,
                onCancelTvPairing = onCancelTvPairing,
                onSendTvText = onSendTvText
            )
            1 -> HardwareSimTab(
                robotState = robotState,
                onToggleSimulation = onToggleSimulation,
                onSelectTransport = onSelectTransport,
                onDriveCommand = onDriveCommand,
                onEmergencyStop = onEmergencyStop,
                onClearEmergencyStop = onClearEmergencyStop
            )
            2 -> EmbodiedVlaTab(
                embodiedState = embodiedState,
                onRunVlaInstruction = onRunVlaInstruction,
                onCancelTask = onCancelTask
            )
            3 -> VirtualMapAndSafetyTab(
                embodiedState = embodiedState,
                onMoveVirtualEntity = onMoveVirtualEntity
            )
            4 -> FleetAndSkillsTab(embodiedState = embodiedState, deviceState = deviceState)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HardwareSimTab(
    robotState: RobotState,
    onToggleSimulation: (Boolean) -> Unit,
    onSelectTransport: (HardwareConnectionType) -> Unit,
    onDriveCommand: (HardwareCommandType) -> Unit,
    onEmergencyStop: () -> Unit,
    onClearEmergencyStop: () -> Unit
) {
    val hw = robotState.hardwareState
    Row(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Left: Simulated Drive Controls + E-STOP
        Column(
            modifier = Modifier.weight(0.48f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                color = StatusWarning.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, StatusWarning),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = hw.statusNote,
                    style = MaterialTheme.typography.labelLarge,
                    color = StatusWarning,
                    modifier = Modifier.padding(10.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Simulation Mode", style = MaterialTheme.typography.titleMedium)
                Switch(checked = hw.simulationEnabled, onCheckedChange = onToggleSimulation)
            }

            Button(
                onClick = if (hw.telemetry.emergencyStopActive) onClearEmergencyStop else onEmergencyStop,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (hw.telemetry.emergencyStopActive) StatusWarning else StatusError
                ),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("emergency_stop_button")
            ) {
                Icon(Icons.Default.Emergency, contentDescription = "Emergency stop")
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (hw.telemetry.emergencyStopActive) "CLEAR E-STOP" else "EMERGENCY STOP")
            }

            // Virtual D-Pad
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                FilledTonalButton(
                    onClick = { onDriveCommand(HardwareCommandType.MOVE_FORWARD) },
                    modifier = Modifier.width(150.dp).height(48.dp)
                ) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = "Simulated Forward")
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Forward (Sim)")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { onDriveCommand(HardwareCommandType.TURN_LEFT) },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Simulated Left")
                        Text("Left")
                    }
                    Button(
                        onClick = { onDriveCommand(HardwareCommandType.STOP) },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop")
                        Text("Stop")
                    }
                    FilledTonalButton(
                        onClick = { onDriveCommand(HardwareCommandType.TURN_RIGHT) },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Right")
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Simulated Right")
                    }
                }
                FilledTonalButton(
                    onClick = { onDriveCommand(HardwareCommandType.MOVE_BACKWARD) },
                    modifier = Modifier.width(150.dp).height(48.dp)
                ) {
                    Icon(Icons.Default.ArrowDownward, contentDescription = "Simulated Backward")
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Backward (Sim)")
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Virtual Odometry (Simulated Only)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "X=${"%.2f".format(hw.telemetry.virtualPoseX)}m • Y=${"%.2f".format(hw.telemetry.virtualPoseY)}m • Heading=${hw.telemetry.virtualHeadingDeg.toInt()}°",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text("Last Event: ${hw.telemetry.lastActionLabel}", style = MaterialTheme.typography.bodyMedium)
                }
            }

            Text("Future Transport Interfaces", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HardwareConnectionType.entries.forEach { type ->
                    FilterChip(
                        selected = hw.connectionType == type,
                        onClick = { onSelectTransport(type) },
                        label = { Text(type.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }

        // Right: Honest Sensor Registry + Protocol Packet Log
        Column(
            modifier = Modifier.weight(0.52f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Sensor Registry (Honest Hardware Status)", style = MaterialTheme.typography.titleMedium)
            LazyColumn(
                modifier = Modifier.weight(0.6f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(hw.sensorRegistry) { sensor ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(sensor.sensorType.displayName, style = MaterialTheme.typography.bodyMedium)
                                Text(sensor.stalenessNote ?: "Unit: ${sensor.unit}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = sensor.status.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (sensor.status == HardwareStatusLabel.NOT_CONNECTED) StatusWarning else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Text("Hardware Protocol Packets", style = MaterialTheme.typography.titleMedium)
            LazyColumn(
                modifier = Modifier.weight(0.4f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(hw.recentPackets) { pkt ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${pkt.commandId} | ${pkt.commandType.name} | ${pkt.resultLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmbodiedVlaTab(
    embodiedState: EmbodiedUiState,
    onRunVlaInstruction: (String) -> Unit,
    onCancelTask: () -> Unit
) {
    var instruction by remember { mutableStateOf("Find a red object in front of ROBOCORE") }

    Row(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(0.48f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Vision-Language-Action (VLA) Planner", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = instruction,
                onValueChange = { instruction = it },
                label = { Text("Embodied task instruction") },
                modifier = Modifier.fillMaxWidth()
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    "Find a red object",
                    "Move toward the dock marker",
                    "Check room lighting and report"
                ).forEach { preset ->
                    AssistChip(onClick = { instruction = preset }, label = { Text(preset, style = MaterialTheme.typography.labelSmall) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onRunVlaInstruction(instruction) },
                    enabled = !embodiedState.isGeneratingVla,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    if (embodiedState.isGeneratingVla) {
                        CircularProgressIndicator(strokeWidth = 2.dp)
                    } else {
                        Text("Generate VLA Plan")
                    }
                }
                OutlinedButton(onClick = onCancelTask, modifier = Modifier.height(48.dp)) {
                    Text("Cancel")
                }
            }

            // Sensor Fusion Summary
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Sensor Fusion Layer", style = MaterialTheme.typography.titleMedium)
                    Text(embodiedState.fusedSensorFrame.summary, style = MaterialTheme.typography.bodyMedium)
                    Text("Active: ${embodiedState.fusedSensorFrame.activeSources.joinToString()}", style = MaterialTheme.typography.labelSmall, color = StatusSuccess)
                    Text("Missing: ${embodiedState.fusedSensorFrame.missingSources.joinToString()}", style = MaterialTheme.typography.labelSmall, color = StatusWarning)
                }
            }

            // Task Progress Monitor
            val tp = embodiedState.taskProgress
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("TASK PROGRESS: ${tp.status.label}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    LinearProgressIndicator(progress = { tp.estimatedCompletion }, modifier = Modifier.fillMaxWidth())
                    Text("Subgoal: ${tp.currentSubgoal}", style = MaterialTheme.typography.bodyMedium)
                    Text("Evidence: ${tp.evidenceSummary}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Column(
            modifier = Modifier.weight(0.52f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            embodiedState.activeProposal?.let { prop ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("VLA Action Proposal (${prop.taskId})", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text("Category: ${prop.proposedActionCategory} • Confidence: ${(prop.confidence * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                        Text("Objective: ${prop.interpretedObjective}", style = MaterialTheme.typography.bodyMedium)
                        Text("Observation: ${prop.currentObservation}", style = MaterialTheme.typography.bodyMedium)
                        Text("Expected Outcome: ${prop.expectedOutcome}", style = MaterialTheme.typography.bodyMedium)
                        Text("Planner: ${prop.sourceModel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            embodiedState.activePlan?.let { plan ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Compositional Subgoals", style = MaterialTheme.typography.titleMedium)
                        plan.subgoals.forEach { sg ->
                            val color = when (sg.capabilityStatus) {
                                CapabilityImplementationStatus.IMPLEMENTED -> StatusSuccess
                                CapabilityImplementationStatus.SIMULATED -> MaterialTheme.colorScheme.primary
                                CapabilityImplementationStatus.UNAVAILABLE -> StatusWarning
                            }
                            Text("${sg.index}. ${sg.title} [${sg.capabilityStatus.label}]", style = MaterialTheme.typography.bodyMedium, color = color)
                        }
                    }
                }
            }

            embodiedState.worldPrediction?.let { wm ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("World Model Prediction (Unvalidated Sim)", style = MaterialTheme.typography.titleMedium)
                        Text(wm.predictedState, style = MaterialTheme.typography.bodyMedium)
                        Text("Uncertainty: ${(wm.uncertainty * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = StatusWarning)
                        wm.concerns.forEach { c -> Text("• $c", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
    }
}

@Composable
private fun VirtualMapAndSafetyTab(
    embodiedState: EmbodiedUiState,
    onMoveVirtualEntity: (VirtualEntity) -> Unit
) {
    val map = embodiedState.virtualMap
    val primaryColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.outline

    Row(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Lightweight 2D Virtual Arena Simulation Canvas
        Column(modifier = Modifier.weight(0.55f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(map.navigationStatus, style = MaterialTheme.typography.labelSmall, color = StatusWarning)
            Surface(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, outlineColor),
                shape = MaterialTheme.shapes.large
            ) {
                Canvas(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    // Grid
                    for (i in 1..4) {
                        val x = size.width * (i / 5f)
                        val y = size.height * (i / 5f)
                        drawLine(outlineColor.copy(alpha = 0.25f), Offset(x, 0f), Offset(x, size.height), 1f)
                        drawLine(outlineColor.copy(alpha = 0.25f), Offset(0f, y), Offset(size.width, y), 1f)
                    }
                    // Planned path
                    if (map.plannedPath.size >= 2) {
                        for (i in 0 until map.plannedPath.lastIndex) {
                            val a = map.plannedPath[i]
                            val b = map.plannedPath[i + 1]
                            drawLine(
                                color = primaryColor,
                                start = Offset(a.first * size.width, a.second * size.height),
                                end = Offset(b.first * size.width, b.second * size.height),
                                strokeWidth = 3f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                            )
                        }
                    }
                    // Entities & obstacles
                    map.entities.forEach { entity ->
                        val c = when (entity.colorTag) {
                            "RED" -> StatusError
                            "AMBER" -> StatusWarning
                            else -> primaryColor
                        }
                        val pt = Offset(entity.x * size.width, entity.y * size.height)
                        if (entity.isObstacle) {
                            drawRect(c.copy(alpha = 0.7f), topLeft = Offset(pt.x - 16f, pt.y - 16f), size = androidx.compose.ui.geometry.Size(32f, 32f))
                        } else {
                            drawCircle(c, radius = 14f, center = pt)
                        }
                    }
                    // Virtual Robot Pose
                    val rx = map.robotX * size.width
                    val ry = map.robotY * size.height
                    drawCircle(Color.White, radius = 18f, center = Offset(rx, ry))
                    drawCircle(primaryColor, radius = 12f, center = Offset(rx, ry))
                    val rad = Math.toRadians(map.robotHeadingDeg.toDouble())
                    drawLine(
                        Color.Black,
                        Offset(rx, ry),
                        Offset(rx + (cos(rad) * 18f).toFloat(), ry + (sin(rad) * 18f).toFloat()),
                        4f
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                map.entities.filter { !it.isObstacle }.forEach { target ->
                    OutlinedButton(onClick = { onMoveVirtualEntity(target) }, modifier = Modifier.height(48.dp)) {
                        Text("Sim Go: ${target.label}")
                    }
                }
            }
        }

        // Safety Supervisor & Motion Plan Separation
        Column(
            modifier = Modifier.weight(0.45f).fillMaxHeight().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Deterministic Safety Supervisor Log", style = MaterialTheme.typography.titleMedium)
            embodiedState.motionPlan?.let { mp ->
                Surface(color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, outlineColor), shape = MaterialTheme.shapes.medium) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Motion Plan (${mp.planId})", style = MaterialTheme.typography.titleMedium)
                        Text(mp.controllerStatus, style = MaterialTheme.typography.labelSmall, color = StatusWarning)
                    }
                }
            }
            if (embodiedState.safetyLog.isEmpty()) {
                Text("No safety checks triggered yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                embodiedState.safetyLog.forEach { entry ->
                    val c = if (entry.approved) StatusSuccess else StatusError
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, c.copy(alpha = 0.5f)),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("${entry.actionName}: ${if (entry.approved) "APPROVED" else "BLOCKED"}", style = MaterialTheme.typography.labelLarge, color = c)
                            Text(entry.reason, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FleetAndSkillsTab(embodiedState: EmbodiedUiState, deviceState: DeviceControlUiState) {
    Row(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(0.45f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LiveSensorRecordsSection(records = deviceState.sensorRecords)
            Text("Multi-Robot Architecture (Simulated Dashboard)", style = MaterialTheme.typography.titleMedium)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(embodiedState.multiRobotFleet) { agent ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${agent.name} (${agent.robotId})", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            Text("Status: ${agent.status} • Link: ${agent.communicationStatus}", style = MaterialTheme.typography.labelSmall)
                            Text("Capabilities: ${agent.capabilities.joinToString()}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        Column(modifier = Modifier.weight(0.55f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Skill Registry (Honest Implementation Status)", style = MaterialTheme.typography.titleMedium)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(embodiedState.skillRegistry) { skill ->
                    val statusColor = when (skill.implementationStatus) {
                        CapabilityImplementationStatus.IMPLEMENTED -> StatusSuccess
                        CapabilityImplementationStatus.SIMULATED -> MaterialTheme.colorScheme.primary
                        CapabilityImplementationStatus.UNAVAILABLE -> StatusWarning
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(skill.skillName, style = MaterialTheme.typography.titleMedium)
                                Text(skill.implementationStatus.label, style = MaterialTheme.typography.labelSmall, color = statusColor)
                            }
                            Text(skill.description, style = MaterialTheme.typography.bodyMedium)
                            Text("Safety: ${skill.safetyRequirements} • Tests: ${skill.testStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
