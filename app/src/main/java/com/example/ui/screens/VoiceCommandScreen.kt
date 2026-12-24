package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.commands.LocalCommandRegistry
import com.example.model.AIRequestState
import com.example.model.CommandHistoryItem
import com.example.model.CommandIntentCategory
import com.example.model.ConversationMessage
import com.example.model.DeviceControlUiState
import com.example.model.ExecutionStatus
import com.example.model.ListeningState
import com.example.model.RobotState
import com.example.model.Routine
import com.example.model.RoutineAction
import com.example.model.RoutineActionType
import com.example.model.SpeechOutputState
import com.example.model.UniversalSearchHit
import com.example.ui.components.RobocoreTopBar
import com.example.ui.components.SkeuomorphicChassisCard
import com.example.ui.theme.LocalStudioColors
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceCommandScreen(
    robotState: RobotState,
    conversation: List<ConversationMessage>,
    commandHistory: List<CommandHistoryItem>,
    routines: List<Routine>,
    onBackHome: () -> Unit,
    onListenClick: () -> Unit,
    onStopListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSubmitCommand: (String) -> Unit,
    onClearHistory: () -> Unit,
    onRunRoutine: (Routine) -> Unit,
    onToggleRoutine: (Routine) -> Unit,
    onDeleteRoutine: (Routine) -> Unit,
    onSaveCustomRoutine: (String, String, List<RoutineAction>) -> Unit,
    deviceState: DeviceControlUiState = DeviceControlUiState(),
    onUniversalSearch: (String) -> Unit = {},
    onExecuteSearchHit: (UniversalSearchHit) -> Unit = {},
    onUpdateRoutineDetails: (Routine, String, String, String) -> Unit = { _, _, _, _ -> }
) {
    BackHandler(onBack = onBackHome)

    var commandInput by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        "Command & Chat",
        "Universal Search",
        "Scenes & Routines",
        "History",
        "${LocalCommandRegistry.commands.size}+ Voice Tasks"
    )
    val studio = LocalStudioColors.current

    Column(modifier = Modifier.fillMaxSize()) {
        RobocoreTopBar(
            title = "Voice & Command Centre",
            subtitle = "Speech: ${if (robotState.voiceSession.isSpeechRecognizerAvailable) "Available" else "Manual Fallback"} • ${LocalCommandRegistry.commands.size} Offline Tasks Ready",
            onBackHome = onBackHome,
            isSpeaking = robotState.speechState == SpeechOutputState.SPEAKING,
            onStopSpeaking = onStopSpeaking,
            isMicActive = robotState.listeningState == ListeningState.LISTENING
        )

        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 8.dp) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }

        when (selectedTab) {
            0 -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Left: Input, Push-to-Talk, Quick Commands, Command Execution Readout
                    Column(
                        modifier = Modifier
                            .weight(0.48f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val isListening = robotState.listeningState == ListeningState.LISTENING
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = if (isListening) onStopListening else onListenClick,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isListening) StatusError else MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("voice_listen_button")
                            ) {
                                Icon(if (isListening) Icons.Default.MicOff else Icons.Default.Mic, contentDescription = "Microphone")
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isListening) "Stop" else "Tap to Speak")
                            }

                            OutlinedTextField(
                                value = commandInput,
                                onValueChange = { commandInput = it },
                                label = { Text("Voice command, timer, math, or AI") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = {
                                    if (commandInput.isNotBlank()) {
                                        onSubmitCommand(commandInput)
                                        commandInput = ""
                                    }
                                }),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("manual_command_input")
                            )

                            IconButton(
                                onClick = {
                                    if (commandInput.isNotBlank()) {
                                        onSubmitCommand(commandInput)
                                        commandInput = ""
                                    }
                                },
                                modifier = Modifier.testTag("send_command_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send command")
                            }
                        }

                        if (!robotState.voiceSession.isSpeechRecognizerAvailable) {
                            Surface(
                                color = StatusWarning.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, StatusWarning),
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(
                                    text = "Speech recognition service unavailable on this device/emulator. Manual command input is active.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StatusWarning,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (robotState.aiRequestState is AIRequestState.Loading) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(modifier = Modifier.padding(4.dp), strokeWidth = 2.dp)
                                Text("Thinking via Gemini...", style = MaterialTheme.typography.bodyMedium)
                            }
                        }

                        robotState.lastCommandResult?.let { res ->
                            val statusColor = when (res.status) {
                                ExecutionStatus.SUCCESS -> StatusSuccess
                                ExecutionStatus.CLARIFICATION_NEEDED, ExecutionStatus.PERMISSION_REQUIRED -> StatusWarning
                                else -> StatusError
                            }
                            SkeuomorphicChassisCard(
                                shape = MaterialTheme.shapes.medium,
                                accentBorder = statusColor.copy(alpha = 0.7f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("COMMAND RECEIVED: \"${res.commandReceived}\"", style = MaterialTheme.typography.labelSmall)
                                    Text("CLASSIFICATION: ${res.classification.label}", style = MaterialTheme.typography.bodyMedium, color = studio.primaryGlow)
                                    Text("EXECUTION: ${res.executionDetail}", style = MaterialTheme.typography.bodyMedium)
                                    Text("RESULT: ${res.status.label}", style = MaterialTheme.typography.labelLarge, color = statusColor)
                                }
                            }
                        }

                        Text("Quick Hands-Free Samples", style = MaterialTheme.typography.titleMedium)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "Connect to my television",
                                "Open YouTube on my TV",
                                "What devices are connected?",
                                "Movie time",
                                "Set timer for 2 minutes",
                                "Convert 10 km to miles",
                                "Calculate 24 * 15",
                                "Flip a coin",
                                "Turn on flashlight",
                                "Pat face"
                            ).forEach { sample ->
                                AssistChip(
                                    onClick = { onSubmitCommand(sample) },
                                    label = { Text(sample, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                )
                            }
                        }
                    }

                    // Right: Live Conversation Stream
                    SkeuomorphicChassisCard(
                        modifier = Modifier
                            .weight(0.52f)
                            .fillMaxHeight(),
                        shape = MaterialTheme.shapes.medium,
                        accentBorder = studio.primaryGlow.copy(alpha = 0.45f)
                    ) {
                        Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Conversation Log", style = MaterialTheme.typography.titleMedium)
                                OutlinedButton(onClick = onClearHistory, modifier = Modifier.height(48.dp)) {
                                    Text("Clear History")
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            if (conversation.isEmpty()) {
                                Text(
                                    text = "No saved conversation messages yet. Say or type a command to begin.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(conversation) { msg ->
                                        Surface(
                                            color = if (msg.isUser) studio.primaryGlow.copy(alpha = 0.16f)
                                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                            border = BorderStroke(
                                                1.dp,
                                                if (msg.isUser) studio.primaryGlow.copy(alpha = 0.45f) else studio.secondaryGlow.copy(alpha = 0.3f)
                                            ),
                                            shape = MaterialTheme.shapes.medium,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp)) {
                                                Text(
                                                    text = if (msg.isUser) "USER" else "ROBOCORE (${msg.sourceLabel})",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (msg.isUser) studio.primaryGlow else studio.secondaryGlow
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                UniversalSearchTabContent(
                    deviceState = deviceState,
                    onSearch = onUniversalSearch,
                    onExecuteHit = onExecuteSearchHit
                )
            }

            2 -> {
                RoutinesTabContent(
                    routines = routines,
                    onRunRoutine = onRunRoutine,
                    onToggleRoutine = onToggleRoutine,
                    onDeleteRoutine = onDeleteRoutine,
                    onSaveCustomRoutine = onSaveCustomRoutine,
                    onUpdateRoutineDetails = onUpdateRoutineDetails
                )
            }

            3 -> {
                Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Recent Command Classifications", style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(onClick = onClearHistory, modifier = Modifier.height(48.dp)) {
                            Text("Delete All")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (commandHistory.isEmpty()) {
                        Text("No commands logged yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(commandHistory) { item ->
                                SkeuomorphicChassisCard(shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                        Text("\"${item.commandReceived}\"", style = MaterialTheme.typography.titleMedium)
                                        Text("${item.classification} • ${item.status} — ${item.executionDetail}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                VoiceTasksCatalogTab(
                    onRunTask = { phrase ->
                        onSubmitCommand(phrase)
                        selectedTab = 0
                    }
                )
            }
        }
    }
}

@Composable
private fun VoiceTasksCatalogTab(
    onRunTask: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<CommandIntentCategory?>(null) }
    val studio = LocalStudioColors.current

    val filteredCommands = remember(searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        LocalCommandRegistry.commands.filter { c ->
            val catOk = selectedCategory == null || c.category == selectedCategory
            val textOk = q.isEmpty() ||
                c.displayName.lowercase().contains(q) ||
                c.aliases.any { it.lowercase().contains(q) }
            catOk && textOk
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search tasks") },
                label = { Text("Search ${LocalCommandRegistry.commands.size}+ offline voice commands") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("voice_tasks_search_input")
            )
            Surface(
                color = studio.primaryGlow.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, studio.primaryGlow.copy(alpha = 0.5f)),
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = "${filteredCommands.size} Tasks",
                    style = MaterialTheme.typography.labelLarge,
                    color = studio.primaryGlow,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = selectedCategory == null,
                onClick = { selectedCategory = null },
                label = { Text("All (${LocalCommandRegistry.commands.size})") },
                modifier = Modifier.minimumInteractiveComponentSize()
            )
            CommandIntentCategory.entries.forEach { cat ->
                val count = remember(cat) { LocalCommandRegistry.commands.count { it.category == cat } }
                if (count > 0) {
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                        label = { Text("${cat.name.replace('_', ' ')} ($count)", style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("voice_tasks_catalog_list"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filteredCommands, key = { it.id }) { command ->
                SkeuomorphicChassisCard(
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = command.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = studio.primaryGlow
                            )
                            Text(
                                text = "Say: ${command.aliases.take(3).joinToString(" • ") { "\"$it\"" }}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = command.category.name.replace('_', ' '),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = { onRunTask(command.aliases.first()) },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Run ${command.displayName}", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Run")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UniversalSearchTabContent(
    deviceState: DeviceControlUiState,
    onSearch: (String) -> Unit,
    onExecuteHit: (UniversalSearchHit) -> Unit
) {
    var query by remember { mutableStateOf(deviceState.lastSearchQuery) }
    val studio = LocalStudioColors.current

    Column(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Universal search") },
                label = { Text("Search devices, TV YouTube, phone apps & scenes") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                modifier = Modifier.weight(1f).testTag("universal_search_input")
            )
            Button(
                onClick = { onSearch(query) },
                modifier = Modifier.height(48.dp).testTag("universal_search_button")
            ) {
                Text("Search")
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("YouTube", "Cricket highlights", "Movie time", "Applications", "TV").forEach { quick ->
                AssistChip(
                    onClick = {
                        query = quick
                        onSearch(quick)
                    },
                    label = { Text(quick, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        if (deviceState.universalSearchResults.isEmpty()) {
            SkeuomorphicChassisCard(shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Enter a query above to search registered devices, supported TV DIAL apps, installed smartphone apps, scenes, and offline commands.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(deviceState.universalSearchResults, key = { it.id }) { hit ->
                    SkeuomorphicChassisCard(
                        shape = MaterialTheme.shapes.medium,
                        accentBorder = if (hit.isExecutable) studio.primaryGlow.copy(alpha = 0.45f) else StatusWarning.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(hit.title, style = MaterialTheme.typography.titleMedium, color = studio.primaryGlow)
                                Text("${hit.sourceDeviceName} • ${hit.sourceApp}", style = MaterialTheme.typography.labelSmall, color = studio.secondaryGlow)
                                Text(hit.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = { onExecuteHit(hit) },
                                enabled = hit.isExecutable,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(hit.actionHint)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutinesTabContent(
    routines: List<Routine>,
    onRunRoutine: (Routine) -> Unit,
    onToggleRoutine: (Routine) -> Unit,
    onDeleteRoutine: (Routine) -> Unit,
    onSaveCustomRoutine: (String, String, List<RoutineAction>) -> Unit,
    onUpdateRoutineDetails: (Routine, String, String, String) -> Unit
) {
    var newName by remember { mutableStateOf("") }
    var newTrigger by remember { mutableStateOf("") }
    var speakText by remember { mutableStateOf("Scene activated.") }
    var editingRoutine by remember { mutableStateOf<Routine?>(null) }
    var editName by remember { mutableStateOf("") }
    var editTrigger by remember { mutableStateOf("") }
    var editSchedule by remember { mutableStateOf("") }

    Row(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LazyColumn(
            modifier = Modifier.weight(0.6f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(routines, key = { it.id }) { routine ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(routine.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Voice trigger: \"${routine.triggerPhrase}\"" +
                                        if (routine.scheduleLabel.isNotBlank()) " • Schedule: ${routine.scheduleLabel}" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = routine.enabled,
                                    onCheckedChange = { onToggleRoutine(routine) }
                                )
                                IconButton(onClick = {
                                    editingRoutine = routine
                                    editName = routine.name
                                    editTrigger = routine.triggerPhrase
                                    editSchedule = routine.scheduleLabel
                                }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit scene ${routine.name}")
                                }
                                IconButton(onClick = { onRunRoutine(routine) }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Run scene ${routine.name}", tint = StatusSuccess)
                                }
                                if (!routine.isPreset) {
                                    IconButton(onClick = { onDeleteRoutine(routine) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete scene", tint = StatusError)
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        routine.actions.forEach { act ->
                            Text("• ${act.type.label}: ${act.parameter.ifBlank { "auto" }}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.weight(0.4f).fillMaxHeight(),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            shape = MaterialTheme.shapes.medium
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val targetEdit = editingRoutine
                if (targetEdit != null) {
                    Text("Edit Scene / Schedule", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Scene Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editTrigger,
                        onValueChange = { editTrigger = it },
                        label = { Text("Voice Trigger") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editSchedule,
                        onValueChange = { editSchedule = it },
                        label = { Text("Schedule Note (e.g. Daily 8:30 PM)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onUpdateRoutineDetails(targetEdit, editName, editTrigger, editSchedule)
                                editingRoutine = null
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text("Save")
                        }
                        OutlinedButton(onClick = { editingRoutine = null }, modifier = Modifier.height(48.dp)) {
                            Text("Cancel")
                        }
                    }
                } else {
                    Text("Create Scene / Routine", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Scene Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newTrigger,
                        onValueChange = { newTrigger = it },
                        label = { Text("Voice Trigger Phrase") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = speakText,
                        onValueChange = { speakText = it },
                        label = { Text("Spoken Confirmation") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onSaveCustomRoutine(
                                newName,
                                newTrigger,
                                listOf(
                                    RoutineAction(RoutineActionType.SET_EXPRESSION, "HAPPY"),
                                    RoutineAction(RoutineActionType.SPEAK_TEXT, speakText)
                                )
                            )
                            newName = ""
                            newTrigger = ""
                        },
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Save scene")
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Scene")
                    }
                }
            }
        }
    }
}
