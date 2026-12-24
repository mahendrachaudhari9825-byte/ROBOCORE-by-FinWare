package com.example.ai

import android.graphics.Bitmap
import com.example.model.AIState
import com.example.model.ConversationMessage
import com.example.model.IntelligenceMode
import com.example.model.NetworkState
import com.example.model.RobocoreError
import com.example.model.SpeakingStyle
import com.example.model.VlaActionProposal

class HybridIntelligenceManager(
    private val onlineAiEngine: OnlineAiEngine
) {

    fun evaluateAiState(mode: IntelligenceMode, network: NetworkState): AIState {
        return when {
            mode == IntelligenceMode.OFFLINE_ONLY -> AIState.DISABLED
            !network.isConnected -> AIState.READY_OFFLINE
            else -> AIState.READY_ONLINE
        }
    }

    suspend fun askOnlineAi(
        prompt: String,
        mode: IntelligenceMode,
        network: NetworkState,
        history: List<ConversationMessage>,
        style: SpeakingStyle,
        unifiedContextSummary: String = "",
        onPartial: (String) -> Unit
    ): Result<Pair<String, String>> {
        if (mode == IntelligenceMode.OFFLINE_ONLY) {
            return Result.failure(
                RobocoreException(
                    RobocoreError.AiServiceUnavailable("Offline Brain mode is selected. Switch to Hybrid or Online mode for Gemini conversations.")
                )
            )
        }
        if (!network.isConnected) {
            return Result.failure(RobocoreException(RobocoreError.NoNetworkConnection))
        }
        return onlineAiEngine.streamConversation(prompt, history, style, unifiedContextSummary, onPartial)
    }

    suspend fun analyzeCapturedImage(
        bitmap: Bitmap,
        prompt: String,
        mode: IntelligenceMode,
        network: NetworkState,
        style: SpeakingStyle,
        onPartial: (String) -> Unit
    ): Result<Pair<String, String>> {
        if (mode == IntelligenceMode.OFFLINE_ONLY) {
            return Result.failure(
                RobocoreException(
                    RobocoreError.AiServiceUnavailable("Offline mode is active; photo captured locally, online vision analysis disabled.")
                )
            )
        }
        if (!network.isConnected) {
            return Result.failure(RobocoreException(RobocoreError.NoNetworkConnection))
        }
        return onlineAiEngine.analyzeImage(bitmap, prompt, style, onPartial)
    }

    suspend fun generateVlaProposal(
        instruction: String,
        sensorSummary: String,
        bitmap: Bitmap?,
        mode: IntelligenceMode,
        network: NetworkState
    ): Result<VlaActionProposal> {
        if (mode == IntelligenceMode.OFFLINE_ONLY || !network.isConnected) {
            return Result.failure(RobocoreException(RobocoreError.NoNetworkConnection))
        }
        return onlineAiEngine.generateStructuredVlaProposal(instruction, sensorSummary, bitmap)
    }
}
