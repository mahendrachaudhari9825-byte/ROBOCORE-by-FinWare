package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.ConversationMessage
import com.example.model.RobocoreError
import com.example.model.SpeakingStyle
import com.example.model.VlaActionProposal
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

private const val TAG = "OnlineAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

class OnlineAiEngine {

    private fun systemPromptFor(style: SpeakingStyle, unifiedContextSummary: String = ""): Content = content {
        val styleGuidance = when (style) {
            SpeakingStyle.STANDARD -> "Be clear, calm, helpful, and concise."
            SpeakingStyle.FRIENDLY -> "Be warm, approachable, and encouraging while staying concise."
            SpeakingStyle.TECHNICAL -> "Use accurate robotics and engineering terminology concisely."
            SpeakingStyle.CONCISE -> "Keep every answer under two crisp sentences."
        }
        val contextBlock = if (unifiedContextSummary.isNotBlank()) "\n\n$unifiedContextSummary" else ""
        text(
            "You are ROBOCORE V1, a smartphone-powered personal robot operating inside a physical enclosure on Android. " +
                "You currently have a touchscreen, speaker, microphone, camera, battery, Wi-Fi, and integrated Smart TV control when connected. " +
                "You do NOT have physical motors, ultrasonic sensors, or an Arduino/ESP32 connected yet. " +
                "Never pretend physical movement or unavailable hardware succeeded. $styleGuidance$contextBlock"
        )
    }

    private fun createChatModel(
        modelName: String,
        level: ThinkingLevel,
        style: SpeakingStyle,
        unifiedContextSummary: String = ""
    ): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemPromptFor(style, unifiedContextSummary)
        )

    private val vlaSchema = Schema.obj(
        properties = mapOf(
            "interpretedObjective" to Schema.string("Clear objective inferred from instruction and observation"),
            "currentObservation" to Schema.string("Concise summary of visual/sensor context"),
            "proposedActionCategory" to Schema.enumeration(
                listOf("PERCEIVE", "COMMUNICATE", "DISPLAY_ADJUST", "SIMULATED_NAVIGATE", "REPORT_HARDWARE_GAP"),
                "Safe V1+ action category"
            ),
            "requiredCapabilities" to Schema.array(Schema.string(), "List of capabilities required"),
            "expectedOutcome" to Schema.string("Expected state after action"),
            "preconditions" to Schema.array(Schema.string(), "Preconditions required before execution"),
            "confidence" to Schema.double("Confidence between 0.0 and 1.0"),
            "safetyValidationRequired" to Schema.boolean("Whether deterministic safety validation is required")
        )
    )

    private fun vlaConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = vlaSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryVlaModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = vlaConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackVlaModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = vlaConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, "gemini-4-hydrogen") }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; failing over to gemini-3.5-flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, "gemini-3.5-flash-lite") }
    }

    suspend fun streamConversation(
        userMessage: String,
        history: List<ConversationMessage>,
        speakingStyle: SpeakingStyle,
        unifiedContextSummary: String = "",
        onPartial: (String) -> Unit
    ): Result<Pair<String, String>> {
        val primary by lazy { createChatModel("gemini-4-hydrogen", ThinkingLevel.LOW, speakingStyle, unifiedContextSummary) }
        val fallback by lazy { createChatModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, speakingStyle, unifiedContextSummary) }
        val chatHistory = history.takeLast(8).map { msg ->
            content(role = if (msg.isUser) "user" else "model") { text(msg.text) }
        }

        return try {
            val result = runWithFallback(primary, fallback) { model, modelId ->
                val chat = model.startChat(history = chatHistory)
                val buffer = StringBuilder()
                chat.sendMessageStream(userMessage).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onPartial(buffer.toString())
                    }
                }
                buffer.toString().trim() to modelId
            }
            if (result.first.isBlank()) {
                Result.failure(RobocoreException(RobocoreError.InvalidAiResponse("Model returned an empty response.")))
            } else {
                Result.success(result)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Conversation timed out", e)
            Result.failure(RobocoreException(RobocoreError.AiRequestTimeout))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Conversation failed", e)
            Result.failure(RobocoreException(RobocoreError.AiServiceUnavailable(e.localizedMessage ?: "Request failed")))
        }
    }

    suspend fun analyzeImage(
        bitmap: Bitmap,
        promptText: String,
        speakingStyle: SpeakingStyle,
        onPartial: (String) -> Unit
    ): Result<Pair<String, String>> {
        val primary by lazy { createChatModel("gemini-4-hydrogen", ThinkingLevel.LOW, speakingStyle) }
        val fallback by lazy { createChatModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, speakingStyle) }
        val safeBitmap = downscaleForRedmi7A(bitmap, maxDim = 1024)
        val multimodalPrompt = content {
            image(safeBitmap)
            text(promptText)
        }
        return try {
            val result = runWithFallback(primary, fallback) { model, modelId ->
                val buffer = StringBuilder()
                model.generateContentStream(multimodalPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                        onPartial(buffer.toString())
                    }
                }
                buffer.toString().trim() to modelId
            }
            if (result.first.isBlank()) {
                Result.failure(RobocoreException(RobocoreError.InvalidAiResponse("Empty vision description.")))
            } else {
                Result.success(result)
            }
        } catch (e: TimeoutCancellationException) {
            Result.failure(RobocoreException(RobocoreError.AiRequestTimeout))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Image analysis failed", e)
            Result.failure(RobocoreException(RobocoreError.AiServiceUnavailable(e.localizedMessage ?: "Vision request failed")))
        }
    }

    suspend fun generateStructuredVlaProposal(
        instruction: String,
        sensorSummary: String,
        capturedBitmap: Bitmap?
    ): Result<VlaActionProposal> {
        val promptContent = content {
            if (capturedBitmap != null) {
                image(downscaleForRedmi7A(capturedBitmap, maxDim = 768))
            }
            text(
                "Create a structured Vision-Language-Action (VLA) proposal for ROBOCORE V1. " +
                    "Instruction: \"$instruction\". Current sensors: $sensorSummary. " +
                    "Note: No physical motors are attached yet; propose perception, display, or simulated actions only."
            )
        }

        return try {
            val (jsonStr, modelUsed) = runWithFallback(primaryVlaModel, fallbackVlaModel) { model, modelId ->
                val buffer = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString() to modelId
            }
            if (jsonStr.isBlank()) {
                return Result.failure(RobocoreException(RobocoreError.InvalidAiResponse("Empty VLA JSON.")))
            }
            val json = JSONObject(jsonStr)
            val reqArr = json.optJSONArray("requiredCapabilities")
            val preArr = json.optJSONArray("preconditions")
            val reqList = if (reqArr != null) (0 until reqArr.length()).map { reqArr.getString(it) } else emptyList()
            val preList = if (preArr != null) (0 until preArr.length()).map { preArr.getString(it) } else emptyList()

            Result.success(
                VlaActionProposal(
                    taskId = "VLA-${UUID.randomUUID().toString().take(6).uppercase()}",
                    currentObservation = json.optString("currentObservation", sensorSummary),
                    interpretedObjective = json.optString("interpretedObjective", instruction),
                    proposedActionCategory = json.optString("proposedActionCategory", "PERCEIVE"),
                    requiredCapabilities = reqList,
                    expectedOutcome = json.optString("expectedOutcome", "Structured evaluation complete"),
                    preconditions = preList,
                    confidence = json.optDouble("confidence", 0.75).toFloat().coerceIn(0f, 1f),
                    safetyValidationRequired = json.optBoolean("safetyValidationRequired", true),
                    sourceModel = modelUsed
                )
            )
        } catch (e: TimeoutCancellationException) {
            Result.failure(RobocoreException(RobocoreError.AiRequestTimeout))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "VLA generation failed", e)
            Result.failure(RobocoreException(RobocoreError.AiServiceUnavailable(e.localizedMessage ?: "VLA error")))
        }
    }

    private fun downscaleForRedmi7A(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
    }
}

class RobocoreException(val error: RobocoreError) : Exception(error.userMessage)
