package com.example.commands

import com.example.devices.TvCommandAction
import com.example.model.CommandClassification
import com.example.model.CommandIntentCategory
import com.example.model.DeviceContextMemory
import com.example.model.RobotCommand
import com.example.model.Routine

enum class UniversalDeviceCommandType {
    DISCOVER_DEVICES,
    LIST_CONNECTED_DEVICES,
    TV_LAUNCH_APP,
    TV_SEARCH,
    TV_MULTI_STEP,
    TV_ACTION,
    UNIVERSAL_SEARCH,
    CONFIRM_SENSITIVE_ACTION
}

data class UniversalDeviceCommand(
    val type: UniversalDeviceCommandType,
    val tvAction: TvCommandAction? = null,
    val appName: String = "YouTube",
    val query: String = "",
    val resultIndex: Int = 1,
    val requiresConfirmation: Boolean = false,
    val confirmationPrompt: String? = null
)

data class RoutedIntent(
    val normalizedInput: String,
    val command: RobotCommand?,
    val matchedRoutine: Routine?,
    val dynamicTask: DynamicTaskMatch? = null,
    val deviceCommand: UniversalDeviceCommand? = null,
    val classification: CommandClassification,
    val extractedPercent: Int? = null,
    val clarificationQuestion: String? = null,
    val clarificationToken: String? = null,
    val shouldRouteToOnlineAi: Boolean = false
)

class IntentRouter {

    private val numberWords = mapOf(
        "zero" to 0, "ten" to 10, "twenty" to 20, "thirty" to 30,
        "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70,
        "eighty" to 80, "ninety" to 90, "hundred" to 100
    )

    fun normalize(raw: String): String {
        return raw.lowercase()
            .replace("robocore", "")
            .replace("please", "")
            .replace("can you", "")
            .replace("could you", "")
            .replace(Regex("[^a-z0-9\\s%+.\\-*/^]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun route(
        rawInput: String,
        routines: List<Routine>,
        pendingClarification: String?,
        deviceContext: DeviceContextMemory = DeviceContextMemory(),
        hasConnectedTv: Boolean = false
    ): RoutedIntent {
        val normalized = normalize(rawInput)
        if (normalized.isBlank()) {
            return RoutedIntent(
                normalizedInput = "",
                command = null,
                matchedRoutine = null,
                classification = CommandClassification.UNSUPPORTED_REQUEST
            )
        }

        // Clarification follow-up: "Make it dark"
        if (pendingClarification == "make_it_dark") {
            return when {
                "theme" in normalized || "dark mode" in normalized -> {
                    val cmd = LocalCommandRegistry.commands.first { it.id == "theme_dark" }
                    RoutedIntent(normalized, cmd, null, classification = CommandClassification.DISPLAY_COMMAND)
                }
                "dim" in normalized || "brightness" in normalized || "display" in normalized -> {
                    val cmd = LocalCommandRegistry.commands.first { it.id == "display_brightness_down" }
                    RoutedIntent(normalized, cmd, null, classification = CommandClassification.DISPLAY_COMMAND)
                }
                else -> buildStandardRoute(rawInput, normalized, routines, deviceContext, hasConnectedTv)
            }
        }

        // Clarification follow-up: TV vs Phone search disambiguation
        if (pendingClarification != null && pendingClarification.startsWith("search_target:")) {
            val savedQuery = pendingClarification.removePrefix("search_target:").trim()
            return when {
                "tv" in normalized || "television" in normalized || "big screen" in normalized -> {
                    RoutedIntent(
                        normalizedInput = normalized,
                        command = null,
                        matchedRoutine = null,
                        deviceCommand = UniversalDeviceCommand(
                            type = UniversalDeviceCommandType.TV_SEARCH,
                            tvAction = TvCommandAction.SEARCH_CONTENT,
                            appName = deviceContext.activeAppName ?: "YouTube",
                            query = savedQuery
                        ),
                        classification = CommandClassification.LOCAL_DEVICE_COMMAND
                    )
                }
                "phone" in normalized || "mobile" in normalized || "here" in normalized -> {
                    RoutedIntent(
                        normalizedInput = normalized,
                        command = null,
                        matchedRoutine = null,
                        deviceCommand = UniversalDeviceCommand(
                            type = UniversalDeviceCommandType.UNIVERSAL_SEARCH,
                            query = savedQuery
                        ),
                        classification = CommandClassification.LOCAL_DEVICE_COMMAND
                    )
                }
                else -> buildStandardRoute(rawInput, normalized, routines, deviceContext, hasConnectedTv)
            }
        }

        // Explicit ambiguity check
        if (normalized == "make it dark" || normalized == "darker") {
            return RoutedIntent(
                normalizedInput = normalized,
                command = null,
                matchedRoutine = null,
                classification = CommandClassification.AMBIGUOUS_COMMAND,
                clarificationQuestion = "Do you mean dark theme or a dimmer display?",
                clarificationToken = "make_it_dark"
            )
        }

        return buildStandardRoute(rawInput, normalized, routines, deviceContext, hasConnectedTv)
    }

    private fun buildStandardRoute(
        rawInput: String,
        normalized: String,
        routines: List<Routine>,
        deviceContext: DeviceContextMemory,
        hasConnectedTv: Boolean
    ): RoutedIntent {
        // 0. Universal Device Control & Integrated Television Intent Routing
        parseUniversalDeviceIntent(rawInput, normalized, deviceContext, hasConnectedTv)?.let { devRoute ->
            return devRoute
        }

        // 1. Check exact or substring brightness percentage
        if (("brightness" in normalized || "bright" in normalized) && extractPercent(normalized) != null) {
            val pct = extractPercent(normalized)!!
            val cmd = LocalCommandRegistry.commands.first { it.id == "display_brightness_percent" }
            return RoutedIntent(
                normalizedInput = normalized,
                command = cmd,
                matchedRoutine = null,
                classification = CommandClassification.DISPLAY_COMMAND,
                extractedPercent = pct
            )
        }

        // 2. Check dynamic parameterized tasks (custom timer, reminder, unit conversion, math)
        SmartMathAndParser.parseDynamicTask(rawInput, normalized)?.let { dyn ->
            return RoutedIntent(
                normalizedInput = normalized,
                command = null,
                matchedRoutine = null,
                dynamicTask = dyn,
                classification = CommandClassification.LOCAL_DEVICE_COMMAND
            )
        }

        // 3. Check local user/preset routines by trigger phrase (including Movie/Cricket/Good Night/Study Time)
        val routine = routines.firstOrNull { r ->
            r.enabled && normalize(r.triggerPhrase).let { trigger ->
                trigger.isNotBlank() && (normalized == trigger || normalized.contains(trigger))
            }
        }
        if (routine != null) {
            return RoutedIntent(
                normalizedInput = normalized,
                command = null,
                matchedRoutine = routine,
                classification = CommandClassification.LOCAL_DEVICE_COMMAND
            )
        }

        // 4. Deterministic command registry match (longest alias match first)
        var bestCommand: RobotCommand? = null
        var bestScore = 0
        for (cmd in LocalCommandRegistry.commands) {
            for (alias in cmd.aliases) {
                val normAlias = normalize(alias)
                if (normalized == normAlias) {
                    bestCommand = cmd
                    bestScore = 1000 + normAlias.length
                    break
                } else if (normalized.contains(normAlias) && normAlias.length >= 4) {
                    if (normAlias.length > bestScore) {
                        bestScore = normAlias.length
                        bestCommand = cmd
                    }
                }
            }
            if (bestScore >= 1000) break
        }

        // Extra natural variations for face/battery/dark mode requested in Master Prompt
        if (bestCommand == null) {
            bestCommand = matchAdditionalNaturalPhrases(normalized)
        }

        if (bestCommand != null) {
            val classification = when (bestCommand.category) {
                CommandIntentCategory.DISPLAY, CommandIntentCategory.FACE ->
                    CommandClassification.DISPLAY_COMMAND
                CommandIntentCategory.TIME, CommandIntentCategory.DATE,
                CommandIntentCategory.BATTERY, CommandIntentCategory.NETWORK,
                CommandIntentCategory.IDENTITY, CommandIntentCategory.SYSTEM,
                CommandIntentCategory.SENSORS_TORCH ->
                    CommandClassification.QUESTION
                else -> CommandClassification.LOCAL_DEVICE_COMMAND
            }
            return RoutedIntent(
                normalizedInput = normalized,
                command = bestCommand,
                matchedRoutine = null,
                classification = classification
            )
        }

        // 5. Conversational / Open-ended question -> route to Online AI if enabled
        return RoutedIntent(
            normalizedInput = normalized,
            command = null,
            matchedRoutine = null,
            classification = CommandClassification.AI_CONVERSATION,
            shouldRouteToOnlineAi = true
        )
    }

    private fun parseUniversalDeviceIntent(
        rawInput: String,
        normalized: String,
        context: DeviceContextMemory,
        hasConnectedTv: Boolean
    ): RoutedIntent? {
        val mentionsTv = normalized.contains("tv") ||
            normalized.contains("television") ||
            normalized.contains("big screen")

        // Discovery / Connect / Device status
        if (normalized.contains("connect to my tv") ||
            normalized.contains("connect to tv") ||
            normalized.contains("connect to my television") ||
            normalized.contains("connect television") ||
            normalized.contains("discover device") ||
            normalized.contains("scan for tv") ||
            normalized.contains("find tv")
        ) {
            return RoutedIntent(
                normalizedInput = normalized,
                command = null,
                matchedRoutine = null,
                deviceCommand = UniversalDeviceCommand(
                    type = UniversalDeviceCommandType.DISCOVER_DEVICES,
                    tvAction = TvCommandAction.CONNECT_TV
                ),
                classification = CommandClassification.LOCAL_DEVICE_COMMAND
            )
        }

        if (normalized.contains("what devices are connected") ||
            normalized.contains("connected devices") ||
            normalized.contains("device status") ||
            normalized.contains("find a connected device")
        ) {
            return RoutedIntent(
                normalizedInput = normalized,
                command = null,
                matchedRoutine = null,
                deviceCommand = UniversalDeviceCommand(
                    type = UniversalDeviceCommandType.LIST_CONNECTED_DEVICES
                ),
                classification = CommandClassification.QUESTION
            )
        }

        // Universal app/content search
        if (normalized.contains("show me available applications") ||
            normalized.contains("available applications") ||
            normalized.startsWith("universal search ")
        ) {
            val q = normalized.removePrefix("universal search ").trim().ifBlank { "applications" }
            return RoutedIntent(
                normalizedInput = normalized,
                command = null,
                matchedRoutine = null,
                deviceCommand = UniversalDeviceCommand(
                    type = UniversalDeviceCommandType.UNIVERSAL_SEARCH,
                    query = q
                ),
                classification = CommandClassification.LOCAL_DEVICE_COMMAND
            )
        }

        // Multi-step TV instructions: e.g. "open youtube search for cricket highlights and play the first result"
        if (normalized.contains("youtube") && (normalized.contains("search") || normalized.contains("find")) &&
            (mentionsTv || context.activeDeviceId != null || normalized.contains("first result") || normalized.contains("second result"))
        ) {
            val searchQuery = extractSearchQuery(normalized)
            val resultIdx = when {
                normalized.contains("second result") || normalized.contains("2nd result") -> 2
                normalized.contains("first result") || normalized.contains("1st result") -> 1
                else -> null
            }
            return RoutedIntent(
                normalizedInput = normalized,
                command = null,
                matchedRoutine = null,
                deviceCommand = UniversalDeviceCommand(
                    type = UniversalDeviceCommandType.TV_MULTI_STEP,
                    appName = "YouTube",
                    query = searchQuery,
                    resultIndex = resultIdx ?: 1
                ),
                classification = CommandClassification.LOCAL_DEVICE_COMMAND
            )
        }

        // Launch App on TV ("open youtube on my tv", "launch youtube on tv", "start youtube on the big screen")
        if (mentionsTv && (normalized.contains("open ") || normalized.contains("launch ") || normalized.contains("start "))) {
            val appName = extractAppName(normalized)
            return RoutedIntent(
                normalizedInput = normalized,
                command = null,
                matchedRoutine = null,
                deviceCommand = UniversalDeviceCommand(
                    type = UniversalDeviceCommandType.TV_LAUNCH_APP,
                    tvAction = TvCommandAction.LAUNCH_APP,
                    appName = appName
                ),
                classification = CommandClassification.LOCAL_DEVICE_COMMAND
            )
        }

        // TV Volume, Channels, Playback & Navigation
        if (mentionsTv) {
            val tvAction = when {
                normalized.contains("volume up") || normalized.contains("increase") || normalized.contains("louder") -> TvCommandAction.VOLUME_UP
                normalized.contains("volume down") || normalized.contains("decrease") || normalized.contains("quieter") -> TvCommandAction.VOLUME_DOWN
                normalized.contains("mute") -> TvCommandAction.MUTE
                normalized.contains("play") -> TvCommandAction.PLAY
                normalized.contains("pause") -> TvCommandAction.PAUSE
                normalized.contains("channel up") || normalized.contains("next channel") -> TvCommandAction.CHANNEL_UP
                normalized.contains("channel down") || normalized.contains("previous channel") -> TvCommandAction.CHANNEL_DOWN
                normalized.contains("home") -> TvCommandAction.NAV_HOME
                normalized.contains("back") -> TvCommandAction.NAV_BACK
                normalized.contains("menu") -> TvCommandAction.NAV_MENU
                normalized.contains("up") -> TvCommandAction.NAV_UP
                normalized.contains("down") -> TvCommandAction.NAV_DOWN
                normalized.contains("left") -> TvCommandAction.NAV_LEFT
                normalized.contains("right") -> TvCommandAction.NAV_RIGHT
                else -> null
            }
            if (tvAction != null) {
                return RoutedIntent(
                    normalizedInput = normalized,
                    command = null,
                    matchedRoutine = null,
                    deviceCommand = UniversalDeviceCommand(
                        type = UniversalDeviceCommandType.TV_ACTION,
                        tvAction = tvAction
                    ),
                    classification = CommandClassification.LOCAL_DEVICE_COMMAND
                )
            }
        }

        // Contextual TV result selection ("open the first result", "select the second result")
        if (normalized.contains("first result") || normalized.contains("second result")) {
            val idx = if (normalized.contains("second")) 2 else 1
            return RoutedIntent(
                normalizedInput = normalized,
                command = null,
                matchedRoutine = null,
                deviceCommand = UniversalDeviceCommand(
                    type = UniversalDeviceCommandType.TV_ACTION,
                    tvAction = TvCommandAction.SELECT_RESULT,
                    resultIndex = idx
                ),
                classification = CommandClassification.LOCAL_DEVICE_COMMAND
            )
        }

        // Contextual / TV Search ("search for cricket highlights", "find technology videos", "find cricket highlights on my tv")
        if (normalized.startsWith("search for ") ||
            normalized.startsWith("search ") ||
            normalized.startsWith("find ") && (mentionsTv || normalized.contains("video") || normalized.contains("highlight") || normalized.contains("documentar"))
        ) {
            val q = extractSearchQuery(normalized)
            if (q.isNotBlank()) {
                if (mentionsTv || context.activeDeviceId != null) {
                    return RoutedIntent(
                        normalizedInput = normalized,
                        command = null,
                        matchedRoutine = null,
                        deviceCommand = UniversalDeviceCommand(
                            type = UniversalDeviceCommandType.TV_SEARCH,
                            tvAction = TvCommandAction.SEARCH_CONTENT,
                            appName = context.activeAppName ?: "YouTube",
                            query = q
                        ),
                        classification = CommandClassification.LOCAL_DEVICE_COMMAND
                    )
                } else if (hasConnectedTv) {
                    return RoutedIntent(
                        normalizedInput = normalized,
                        command = null,
                        matchedRoutine = null,
                        classification = CommandClassification.AMBIGUOUS_COMMAND,
                        clarificationQuestion = "Should I search for \"$q\" on your connected TV or on this phone?",
                        clarificationToken = "search_target:$q"
                    )
                } else {
                    return RoutedIntent(
                        normalizedInput = normalized,
                        command = null,
                        matchedRoutine = null,
                        deviceCommand = UniversalDeviceCommand(
                            type = UniversalDeviceCommandType.UNIVERSAL_SEARCH,
                            query = q
                        ),
                        classification = CommandClassification.LOCAL_DEVICE_COMMAND
                    )
                }
            }
        }

        return null
    }

    private fun extractAppName(normalized: String): String {
        return when {
            normalized.contains("youtube") -> "YouTube"
            normalized.contains("netflix") -> "Netflix"
            normalized.contains("prime") -> "PrimeVideo"
            normalized.contains("hotstar") -> "Hotstar"
            normalized.contains("spotify") -> "Spotify"
            normalized.contains("settings") -> "Settings"
            else -> {
                val stripped = normalized
                    .replace("on my television", "")
                    .replace("on television", "")
                    .replace("on the television", "")
                    .replace("on my tv", "")
                    .replace("on the tv", "")
                    .replace("on tv", "")
                    .replace("on the big screen", "")
                    .replace("open ", "")
                    .replace("launch ", "")
                    .replace("start ", "")
                    .trim()
                stripped.replaceFirstChar { it.uppercase() }.ifBlank { "YouTube" }
            }
        }
    }

    private fun extractSearchQuery(normalized: String): String {
        var q = normalized
        val idxSearchFor = q.indexOf("search for ")
        val idxSearch = q.indexOf("search ")
        val idxFind = q.indexOf("find ")
        q = when {
            idxSearchFor >= 0 -> q.substring(idxSearchFor + "search for ".length)
            idxSearch >= 0 -> q.substring(idxSearch + "search ".length)
            idxFind >= 0 -> q.substring(idxFind + "find ".length)
            else -> q
        }
        return q
            .replace("and play the first result", "")
            .replace("and play first result", "")
            .replace("and play the second result", "")
            .replace("on my television", "")
            .replace("on my tv", "")
            .replace("on tv", "")
            .trim()
    }

    private fun matchAdditionalNaturalPhrases(normalized: String): RobotCommand? {
        val byId = LocalCommandRegistry.commands.associateBy { it.id }
        return when {
            normalized.contains("switch your face to happy") || normalized.contains("face to happy") -> byId["face_happy"]
            normalized.contains("battery level of this phone") || normalized.contains("phone battery") -> byId["system_battery"]
            else -> null
        }
    }

    private fun extractPercent(normalized: String): Int? {
        Regex("\\b(\\d{1,3})\\b").find(normalized)?.let { match ->
            val value = match.groupValues[1].toIntOrNull()
            if (value != null && value in 0..100) return value
        }
        for ((word, value) in numberWords) {
            if (Regex("\\b$word\\b").containsMatchIn(normalized)) {
                return value
            }
        }
        return null
    }
}
