package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Input
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.devices.TvCommandAction
import com.example.model.CapabilityState
import com.example.model.DeviceConnectionStatus
import com.example.model.DeviceControlUiState
import com.example.model.DeviceTaskStatus
import com.example.model.HardwareStatusLabel
import com.example.model.RegisteredDevice
import com.example.model.SensorDataRecord
import com.example.ui.components.SkeuomorphicChassisCard
import com.example.ui.theme.LocalStudioColors
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvAndDevicesTab(
    deviceState: DeviceControlUiState,
    onDiscoverDevices: () -> Unit,
    onProbeTvIp: (String, String) -> Unit,
    onSelectDevice: (String) -> Unit,
    onConnectDevice: (String) -> Unit,
    onDisconnectDevice: (String) -> Unit,
    onRemoveDevice: (String) -> Unit,
    onCancelDeviceTask: () -> Unit,
    onRunTvAction: (TvCommandAction, String, String, Int) -> Unit,
    onRunMultiStepTvTask: (String, String, String, Int?) -> Unit,
    onStartTvPairing: (String) -> Unit = {},
    onSubmitTvPairingPin: (String, String) -> Unit = { _, _ -> },
    onCancelTvPairing: () -> Unit = {},
    onSendTvText: (String) -> Unit = {}
) {
    var manualIp by remember { mutableStateOf("") }
    var manualName by remember { mutableStateOf("HiSilicon Smart TV") }
    var tvSearchQuery by remember { mutableStateOf("cricket highlights") }
    var pairingPin by remember { mutableStateOf("") }
    var tvTextInput by remember { mutableStateOf("") }
    val studio = LocalStudioColors.current

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // LEFT COLUMN: Discovery, Manual TV IP Probe, Device List, Task Execution Tracker
        Column(
            modifier = Modifier
                .weight(0.5f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SkeuomorphicChassisCard(
                shape = MaterialTheme.shapes.medium,
                accentBorder = studio.primaryGlow.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Universal Device Discovery", style = MaterialTheme.typography.titleMedium, color = studio.primaryGlow)
                            Text(deviceState.lastDiscoverySummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onDiscoverDevices,
                            enabled = !deviceState.isDiscovering,
                            modifier = Modifier.height(48.dp).testTag("discover_devices_button")
                        ) {
                            if (deviceState.isDiscovering) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Radar, contentDescription = "Discover local devices")
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (deviceState.isDiscovering) "Scanning" else "Discover")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = manualIp,
                            onValueChange = { manualIp = it },
                            label = { Text("TV IP (e.g. 192.168.1.40)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("manual_tv_ip_input")
                        )
                        OutlinedTextField(
                            value = manualName,
                            onValueChange = { manualName = it },
                            label = { Text("TV Name") },
                            singleLine = true,
                            modifier = Modifier.weight(0.8f)
                        )
                        FilledTonalButton(
                            onClick = {
                                if (manualIp.isNotBlank()) {
                                    onProbeTvIp(manualIp, manualName)
                                }
                            },
                            modifier = Modifier.height(48.dp).testTag("probe_tv_ip_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Probe and add TV IP")
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Probe")
                        }
                    }
                }
            }

            // Registered Devices List
            Text("Device Registry (${deviceState.registeredDevices.size})", style = MaterialTheme.typography.titleMedium)
            if (deviceState.registeredDevices.isEmpty()) {
                SkeuomorphicChassisCard(shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No devices registered yet. Tap Discover (Wi-Fi SSDP / DIAL / mDNS & paired Bluetooth) or enter your TV's local Wi-Fi IP above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                deviceState.registeredDevices.forEach { dev ->
                    RegisteredDeviceRowCard(
                        device = dev,
                        isSelected = dev.deviceId == deviceState.selectedDeviceId,
                        onSelect = { onSelectDevice(dev.deviceId) },
                        onConnect = { onConnectDevice(dev.deviceId) },
                        onDisconnect = { onDisconnectDevice(dev.deviceId) },
                        onRemove = { onRemoveDevice(dev.deviceId) }
                    )
                }
            }

            // Active / Latest Multi-Step TV Task Tracker
            deviceState.activeTaskExecution?.let { task ->
                val taskAccent = when (task.status) {
                    DeviceTaskStatus.COMPLETED -> StatusSuccess
                    DeviceTaskStatus.REQUIRES_REVIEW -> StatusWarning
                    DeviceTaskStatus.FAILED, DeviceTaskStatus.CANCELLED -> StatusError
                    else -> studio.primaryGlow
                }
                SkeuomorphicChassisCard(
                    shape = MaterialTheme.shapes.medium,
                    accentBorder = taskAccent.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth().testTag("tv_task_tracker_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "TASK ${task.taskId}: ${task.status.label}",
                                style = MaterialTheme.typography.labelLarge,
                                color = taskAccent
                            )
                            if (task.status == DeviceTaskStatus.RUNNING || task.status == DeviceTaskStatus.WAITING) {
                                OutlinedButton(onClick = onCancelDeviceTask, modifier = Modifier.height(48.dp)) {
                                    Icon(Icons.Default.Cancel, contentDescription = "Cancel TV task")
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Cancel")
                                }
                            }
                        }
                        Text("Instruction: ${task.instruction}", style = MaterialTheme.typography.bodySmall)
                        task.steps.forEach { step ->
                            val stepColor = when (step.status) {
                                DeviceTaskStatus.COMPLETED -> StatusSuccess
                                DeviceTaskStatus.REQUIRES_REVIEW -> StatusWarning
                                DeviceTaskStatus.FAILED -> StatusError
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Text(
                                text = "${step.index}. ${step.actionLabel} [${step.status.label}] — ${step.detail}",
                                style = MaterialTheme.typography.labelSmall,
                                color = stepColor
                            )
                        }
                        Text(task.summary, style = MaterialTheme.typography.bodyMedium)
                        task.recoverySuggestion?.let { hint ->
                            Text("Recovery: $hint", style = MaterialTheme.typography.labelSmall, color = StatusWarning)
                        }
                    }
                }
            }
        }

        // RIGHT COLUMN: TV Hardware Investigation Profile, Capability Matrix & Verified Remote Controls
        Column(
            modifier = Modifier
                .weight(0.5f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val activeDev = deviceState.activeDevice
            if (activeDev == null) {
                SkeuomorphicChassisCard(shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Integrated Television Control", style = MaterialTheme.typography.titleMedium, color = studio.primaryGlow)
                        Text(
                            text = "Select or discover a television on the left to inspect its runtime capability matrix (DIAL, UPnP AVTransport/RenderingControl, Android TV Remote), launch YouTube, or test volume/playback.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                // Android TV Remote v2 Pairing & Advanced Remote Console
                val pair = deviceState.tvPairingState
                val isPaired = activeDev.tvProfile?.isAndroidTvPaired == true || pair.status == com.example.devices.AndroidTvPairingStatus.PAIRED
                val pairColor = when {
                    isPaired -> StatusSuccess
                    pair.status == com.example.devices.AndroidTvPairingStatus.AWAITING_PIN ||
                        pair.status == com.example.devices.AndroidTvPairingStatus.CONNECTING -> StatusWarning
                    pair.status == com.example.devices.AndroidTvPairingStatus.FAILED -> StatusError
                    else -> studio.primaryGlow
                }
                SkeuomorphicChassisCard(
                    shape = MaterialTheme.shapes.medium,
                    accentBorder = pairColor.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth().testTag("tv_remote_console_card")
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${activeDev.name} — Full Remote", style = MaterialTheme.typography.titleMedium, color = studio.secondaryGlow)
                                Text(
                                    text = if (isPaired) "Android TV Remote v2 Paired (Full D-Pad, Vol, Power, Input)" else pair.message,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = pairColor
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            if (!isPaired) {
                                FilledTonalButton(
                                    onClick = { onStartTvPairing(activeDev.deviceId) },
                                    modifier = Modifier.height(48.dp).testTag("tv_pair_button")
                                ) {
                                    Icon(Icons.Default.VpnKey, contentDescription = "Pair TV", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Pair TV")
                                }
                            }
                        }

                        if (pair.status == com.example.devices.AndroidTvPairingStatus.AWAITING_PIN && !isPaired) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = pairingPin,
                                    onValueChange = { pairingPin = it.take(6).uppercase() },
                                    label = { Text("TV Screen PIN (6 hex chars)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("tv_pairing_pin_input")
                                )
                                Button(
                                    onClick = { onSubmitTvPairingPin(activeDev.deviceId, pairingPin) },
                                    modifier = Modifier.height(48.dp).testTag("tv_submit_pin_button")
                                ) { Text("Verify") }
                                OutlinedButton(
                                    onClick = onCancelTvPairing,
                                    modifier = Modifier.height(48.dp)
                                ) { Text("Cancel") }
                            }
                        }

                        // YouTube Deep-Link / Multi-Step Search
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = tvSearchQuery,
                                onValueChange = { tvSearchQuery = it },
                                label = { Text("YouTube TV Query") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    onRunMultiStepTvTask(
                                        "Open YouTube on TV, search $tvSearchQuery and play first result",
                                        "YouTube",
                                        tvSearchQuery,
                                        1
                                    )
                                },
                                modifier = Modifier.height(48.dp).testTag("tv_youtube_multistep_button")
                            ) {
                                Icon(Icons.Default.Search, contentDescription = "Launch YouTube and search on TV")
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Run YT")
                            }
                        }

                        // Power / Input / Settings / Nav row
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.POWER_TOGGLE, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.PowerSettingsNew, contentDescription = null, tint = StatusError, modifier = Modifier.size(16.dp)) },
                                label = { Text("Power") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.INPUT_SWITCH, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.Input, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("HDMI / Input") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.HOME_SETTINGS, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Settings") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.NAV_BACK, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Back") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.NAV_HOME, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Home") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.NAV_MENU, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.Menu, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Menu") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.SEARCH_KEY, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Search") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }

                        // Tactile D-Pad Grid
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { onRunTvAction(TvCommandAction.NAV_UP, "", "", 1) },
                                modifier = Modifier.width(88.dp).height(48.dp)
                            ) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "D-Pad Up") }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                FilledTonalButton(
                                    onClick = { onRunTvAction(TvCommandAction.NAV_LEFT, "", "", 1) },
                                    modifier = Modifier.width(72.dp).height(48.dp)
                                ) { Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "D-Pad Left") }
                                Button(
                                    onClick = { onRunTvAction(TvCommandAction.NAV_SELECT, "", "", 1) },
                                    modifier = Modifier.width(76.dp).height(48.dp)
                                ) { Text("OK") }
                                FilledTonalButton(
                                    onClick = { onRunTvAction(TvCommandAction.NAV_RIGHT, "", "", 1) },
                                    modifier = Modifier.width(72.dp).height(48.dp)
                                ) { Icon(Icons.Default.KeyboardArrowRight, contentDescription = "D-Pad Right") }
                            }
                            FilledTonalButton(
                                onClick = { onRunTvAction(TvCommandAction.NAV_DOWN, "", "", 1) },
                                modifier = Modifier.width(88.dp).height(48.dp)
                            ) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "D-Pad Down") }
                        }

                        // Media Transport Row
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.MEDIA_PREVIOUS, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.SkipPrevious, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Prev") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.REWIND, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.FastRewind, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Rew") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.PLAY, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Play") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.PAUSE, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Pause") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.FAST_FORWARD, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.FastForward, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("FF") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.MEDIA_NEXT, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Next") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }

                        // Volume & Channel Row
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.VOLUME_DOWN, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.VolumeDown, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Vol -") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.MUTE, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.VolumeOff, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Mute") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.VOLUME_UP, "", "", 1) },
                                leadingIcon = { Icon(Icons.Default.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("Vol +") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.CHANNEL_DOWN, "", "", 1) },
                                label = { Text("Ch -") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                            AssistChip(
                                onClick = { onRunTvAction(TvCommandAction.CHANNEL_UP, "", "", 1) },
                                label = { Text("Ch +") },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }

                        // Quick App Launchers
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("YouTube", "Netflix", "Prime Video", "Hotstar").forEach { app ->
                                AssistChip(
                                    onClick = { onRunTvAction(TvCommandAction.LAUNCH_APP, app, "", 1) },
                                    leadingIcon = { Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(app) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                        }

                        // IME Text Input to TV
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = tvTextInput,
                                onValueChange = { tvTextInput = it },
                                label = { Text("Type text to TV input") },
                                singleLine = true,
                                modifier = Modifier.weight(1f).testTag("tv_text_input")
                            )
                            FilledTonalButton(
                                onClick = {
                                    if (tvTextInput.isNotBlank()) {
                                        onSendTvText(tvTextInput)
                                        tvTextInput = ""
                                    }
                                },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Default.Send, contentDescription = "Send text to TV", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Send")
                            }
                        }
                    }
                }

                // Hardware Profile & Runtime Capability Matrix
                activeDev.tvProfile?.let { profile ->
                    SkeuomorphicChassisCard(shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("HiSilicon TV Profile & Live Probe", style = MaterialTheme.typography.titleMedium)
                            Text("Hardware: ${profile.chipset} (${profile.board}) • ${profile.abi}", style = MaterialTheme.typography.bodySmall)
                            Text("Investigation Metadata: ${profile.reportedOsPie} [${profile.buildFingerprint}] vs Settings ${profile.reportedOsSettings} • Root: ${if (profile.rooted) "Yes" else "No"} • ${profile.hdcpLevel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Runtime Probe: ${profile.probedProtocolsSummary}", style = MaterialTheme.typography.labelSmall, color = studio.primaryGlow)
                        }
                    }
                }

                SkeuomorphicChassisCard(shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Capability Matrix (Honest Verification)", style = MaterialTheme.typography.titleMedium)
                        activeDev.capabilities.values.forEach { cap ->
                            val c = when (cap.state) {
                                CapabilityState.SUPPORTED -> StatusSuccess
                                CapabilityState.AVAILABLE_BUT_UNTESTED, CapabilityState.PERMISSION_REQUIRED -> StatusWarning
                                CapabilityState.UNSUPPORTED, CapabilityState.DISCONNECTED -> StatusError
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(cap.key.label, style = MaterialTheme.typography.bodyMedium)
                                    Text("${cap.protocolHint} — ${cap.reason}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    color = c.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, c.copy(alpha = 0.5f)),
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = cap.state.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RegisteredDeviceRowCard(
    device: RegisteredDevice,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRemove: () -> Unit
) {
    val studio = LocalStudioColors.current
    val statusColor = when (device.connectionStatus) {
        DeviceConnectionStatus.CONNECTED -> StatusSuccess
        DeviceConnectionStatus.CONNECTING, DeviceConnectionStatus.DETECTED -> studio.primaryGlow
        DeviceConnectionStatus.UNREACHABLE, DeviceConnectionStatus.ERROR -> StatusError
        DeviceConnectionStatus.DISCONNECTED -> StatusWarning
    }
    SkeuomorphicChassisCard(
        shape = MaterialTheme.shapes.medium,
        accentBorder = if (isSelected) studio.primaryGlow else statusColor.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(device.name, style = MaterialTheme.typography.titleMedium, color = if (isSelected) studio.primaryGlow else MaterialTheme.colorScheme.onSurface)
                    Text(
                        "${device.category.label} • ${device.connectionType.label} • ${device.ipAddress.ifBlank { device.hardwareAddress }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(device.connectionStatus.label, style = MaterialTheme.typography.labelLarge, color = statusColor)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = onSelect, modifier = Modifier.height(48.dp)) {
                    Text(if (isSelected) "Selected" else "Inspect")
                }
                if (device.connectionStatus == DeviceConnectionStatus.CONNECTED) {
                    OutlinedButton(onClick = onDisconnect, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Default.LinkOff, contentDescription = "Disconnect ${device.name}", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Disconnect")
                    }
                } else {
                    Button(onClick = onConnect, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Default.Link, contentDescription = "Connect ${device.name}", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (device.connectionStatus == DeviceConnectionStatus.UNREACHABLE) "Retry" else "Connect")
                    }
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove ${device.name}", tint = StatusError)
                }
            }
        }
    }
}

@Composable
fun LiveSensorRecordsSection(records: List<SensorDataRecord>) {
    if (records.isEmpty()) return
    SkeuomorphicChassisCard(shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Sensors, contentDescription = "Live sensor records", tint = MaterialTheme.colorScheme.primary)
                Text("Standardized Sensor Telemetry (Live vs Disconnected)", style = MaterialTheme.typography.titleMedium)
            }
            records.forEach { rec ->
                val color = if (rec.isValid) StatusSuccess else StatusWarning
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            imageVector = if (rec.isValid) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = color,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(rec.sourceName, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(
                        text = if (rec.isValid) "${rec.value} ${rec.unit}" else rec.connectionState.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = color
                    )
                }
            }
        }
    }
}
