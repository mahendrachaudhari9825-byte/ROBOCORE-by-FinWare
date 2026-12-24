package com.example.core

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Unified snapshot of live phone, smart TV, hands-free foreground app, and recent cross-channel voice turns.
 * Shared between in-app Gemini chat (OnlineAiEngine) and background voice planner (GeminiHandsFreePlanner).
 */
data class UnifiedRobotContext(
    val connectedTvName: String? = null,
    val connectedTvIp: String? = null,
    val connectedTvStatus: String = "Disconnected",
    val isTvRemotePaired: Boolean = false,
    val activeTvApp: String? = null,
    val lastTvQuery: String? = null,
    val lastTvTaskSummary: String? = null,
    val tvCapabilitiesSummary: String = "None",
    val phoneBatteryPercent: Int = -1,
    val phoneCharging: Boolean = false,
    val networkLabel: String = "Unknown",
    val ambientLux: Int? = null,
    val currentPhoneAppLabel: String = "ROBOCORE",
    val backgroundVoiceRunning: Boolean = false,
    val lastUserUtterance: String = "",
    val lastAssistantReply: String = "",
    val recentTurns: List<String> = emptyList()
) {
    fun toSystemContextBlock(): String = buildString {
        appendLine("LIVE ROBOCORE CONTEXT (remember this during conversation):")
        if (connectedTvName != null) {
            append("- Smart TV: ").append(connectedTvName)
            if (!connectedTvIp.isNullOrBlank()) append(" (").append(connectedTvIp).append(")")
            append(" | Status: ").append(connectedTvStatus)
            append(" | Remote v2 Paired: ").append(if (isTvRemotePaired) "Yes" else "No")
            if (!activeTvApp.isNullOrBlank()) append(" | Active TV App: ").append(activeTvApp)
            if (!lastTvQuery.isNullOrBlank()) append(" | Last TV Search: \"").append(lastTvQuery).append("\"")
            appendLine()
            appendLine("- TV Protocols/Capabilities: $tvCapabilitiesSummary")
            if (!lastTvTaskSummary.isNullOrBlank()) {
                appendLine("- Last TV Action: $lastTvTaskSummary")
            }
        } else {
            appendLine("- Smart TV: None connected or registered yet.")
        }
        val batText = if (phoneBatteryPercent >= 0) "$phoneBatteryPercent%${if (phoneCharging) " charging" else ""}" else "Unknown"
        append("- Phone: Battery $batText | Network: $networkLabel | Foreground App: $currentPhoneAppLabel")
        if (ambientLux != null) append(" | Ambient Light: ${ambientLux} lux")
        append(" | Background Wake: ${if (backgroundVoiceRunning) "Active" else "Off"}")
        appendLine()
        if (recentTurns.isNotEmpty()) {
            appendLine("- Recent Cross-Channel Voice/Chat Turns:")
            recentTurns.takeLast(4).forEach { appendLine("  * $it") }
        }
    }.trim()
}

sealed interface SharedVoiceEvent {
    data class BackgroundTurn(
        val heardText: String,
        val actionSummary: String,
        val spokenReply: String,
        val appLabel: String,
        val timestampMs: Long = System.currentTimeMillis()
    ) : SharedVoiceEvent

    data class ForwardTvCommand(
        val rawTranscript: String,
        val timestampMs: Long = System.currentTimeMillis()
    ) : SharedVoiceEvent
}

object RobocoreContextBridge {
    private val _context = MutableStateFlow(UnifiedRobotContext())
    val context: StateFlow<UnifiedRobotContext> = _context.asStateFlow()

    private val _events = MutableSharedFlow<SharedVoiceEvent>(extraBufferCapacity = 24)
    val events: SharedFlow<SharedVoiceEvent> = _events.asSharedFlow()

    fun update(transform: (UnifiedRobotContext) -> UnifiedRobotContext) {
        _context.update(transform)
    }

    fun recordTurn(source: String, userText: String, replyText: String) {
        val cleanUser = userText.trim().take(120)
        val cleanReply = replyText.trim().take(140)
        if (cleanUser.isEmpty() && cleanReply.isEmpty()) return
        val formatted = "[$source] User: \"$cleanUser\" -> Robot: \"$cleanReply\""
        _context.update { cur ->
            cur.copy(
                lastUserUtterance = cleanUser.ifEmpty { cur.lastUserUtterance },
                lastAssistantReply = cleanReply.ifEmpty { cur.lastAssistantReply },
                recentTurns = (cur.recentTurns + formatted).takeLast(6)
            )
        }
    }

    fun emitBackgroundTurn(heardText: String, actionSummary: String, spokenReply: String, appLabel: String) {
        recordTurn("BG Voice ($appLabel)", heardText, spokenReply.ifBlank { actionSummary })
        _events.tryEmit(SharedVoiceEvent.BackgroundTurn(heardText, actionSummary, spokenReply, appLabel))
    }

    fun emitTvCommandForward(rawTranscript: String) {
        _events.tryEmit(SharedVoiceEvent.ForwardTvCommand(rawTranscript))
    }

    fun currentSummary(): String = _context.value.toSystemContextBlock()
}
