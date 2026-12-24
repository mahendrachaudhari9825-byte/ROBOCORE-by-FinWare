package com.example.handsfree

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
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

private const val TAG = "HandsFreePlanner"

data class PlannerResult(
    val actions: List<PlannedDeviceAction>,
    val spokenReply: String = "",
    val followUpQuestion: String? = null,
    val suggestedTarget: String? = null,
    val confirmPending: Boolean = false,
    val cancelPending: Boolean = false,
    val usedOnlineAi: Boolean = false
)

class GeminiHandsFreePlanner {

    private val actionEnumNames = HandsFreeActionType.entries.map { it.name }

    private val plannerSchema = Schema.obj(
        properties = mapOf(
            "actions" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "actionType" to Schema.enumeration(actionEnumNames, "Mapped device action"),
                        "target" to Schema.string("App name or button label target, or empty"),
                        "text" to Schema.string("Text to type or search, or empty"),
                        "numberIndex" to Schema.integer("1-based numbered badge index when actionType is TAP_BY_NUMBER, else 0"),
                        "requiresConfirmation" to Schema.boolean("True if action sends, posts, deletes, or pays"),
                        "confirmationPrompt" to Schema.string("Short confirmation question if requiresConfirmation is true")
                    )
                ),
                "Ordered list of device actions (max 4 steps)"
            ),
            "spokenReply" to Schema.string("Brief natural reply in user's language (English, Hindi, or Gujarati), under 18 words"),
            "followUpQuestion" to Schema.string("Optional single short question if unsure, or empty"),
            "suggestedTarget" to Schema.string("Optional target remembered for follow-up 'yes' or 'that one'")
        )
    )

    private fun buildModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = plannerSchema
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are ROBOCORE's hands-free Android device controller. " +
                        "Understand English, Hindi, Gujarati, and mixed Hinglish/Gujlish commands. " +
                        "Map the user's speech into a concise sequence of actions from the fixed schema. " +
                        "Safety rules: " +
                        "1) NEVER enter passwords or OTPs. " +
                        "2) Set requiresConfirmation=true for send, post, publish, delete, pay, or transfer actions. " +
                        "3) Use memory (currentAppName, lastRobotQuestion, lastTarget) so 'yes', 'that one', or 'again' work naturally. " +
                        "4) If unsure, return ASK_CLARIFICATION with one short question."
                )
            }
        )

    private val primaryModel by lazy { buildModel("gemini-4-hydrogen", ThinkingLevel.MINIMAL) }
    private val fallbackModel by lazy { buildModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL) }

    suspend fun plan(
        rawTranscript: String,
        snapshot: ScreenSnapshot?,
        memory: HandsFreeConversationMemory,
        pendingConfirmation: PendingConfirmation?,
        allowOnlineAi: Boolean,
        unifiedContextSummary: String = ""
    ): PlannerResult {
        val cleaned = rawTranscript.trim()
        if (cleaned.isEmpty()) {
            return PlannerResult(emptyList())
        }

        // 1. Instant STOP check (always highest priority)
        if (isStopPhrase(cleaned)) {
            return PlannerResult(
                actions = listOf(PlannedDeviceAction(HandsFreeActionType.STOP_ALL, spokenReply = "Stopped.")),
                spokenReply = "Stopped.",
                cancelPending = true
            )
        }

        // 2. Pending confirmation yes/no resolution
        if (pendingConfirmation != null) {
            if (isAffirmative(cleaned)) {
                return PlannerResult(actions = emptyList(), confirmPending = true)
            }
            if (isNegative(cleaned)) {
                return PlannerResult(
                    actions = emptyList(),
                    spokenReply = "Cancelled.",
                    cancelPending = true
                )
            }
        }

        // 3. Conversational memory follow-ups ("yes" to last robot question, "again", "that one")
        if (isAffirmative(cleaned) && !memory.lastRobotQuestion.isNullOrBlank()) {
            val target = memory.lastTarget
            if (!target.isNullOrBlank()) {
                return applySafetyChecks(
                    PlannerResult(
                        actions = listOf(PlannedDeviceAction(HandsFreeActionType.TAP_BY_NAME, target = target)),
                        spokenReply = "Opening $target.",
                        suggestedTarget = target
                    ),
                    snapshot
                )
            }
        }

        if (isAgainPhrase(cleaned) && memory.lastActionType != null) {
            return applySafetyChecks(
                PlannerResult(
                    actions = listOf(
                        PlannedDeviceAction(
                            type = memory.lastActionType,
                            target = memory.lastTarget.orEmpty(),
                            spokenReply = "Doing that again."
                        )
                    ),
                    spokenReply = "Doing that again."
                ),
                snapshot
            )
        }

        if (isThatOnePhrase(cleaned) && !memory.lastTarget.isNullOrBlank()) {
            return applySafetyChecks(
                PlannerResult(
                    actions = listOf(PlannedDeviceAction(HandsFreeActionType.TAP_BY_NAME, target = memory.lastTarget)),
                    spokenReply = "Tapping ${memory.lastTarget}.",
                    suggestedTarget = memory.lastTarget
                ),
                snapshot
            )
        }

        // 4. Deterministic Phase 1 + Phase 2 fast parser (supports multi-step "open X and search Y")
        val fastActions = parseDeterministicMultiStep(cleaned)
        if (fastActions != null && fastActions.isNotEmpty()) {
            return applySafetyChecks(
                PlannerResult(
                    actions = fastActions,
                    spokenReply = fastActions.lastOrNull()?.spokenReply.orEmpty(),
                    suggestedTarget = fastActions.lastOrNull()?.target?.takeIf { it.isNotBlank() }
                ),
                snapshot
            )
        }

        // 5. Phase 3 Gemini AI intent-to-action mapping (never sends password/OTP screen contents)
        if (!allowOnlineAi) {
            return PlannerResult(
                actions = listOf(
                    PlannedDeviceAction(
                        type = HandsFreeActionType.ASK_CLARIFICATION,
                        spokenReply = "Say open app, scroll, tap number, or connect Wi-Fi for smart AI."
                    )
                ),
                spokenReply = "Offline mode: say open app, scroll, back, tap, or type.",
                followUpQuestion = "What would you like me to tap or open?"
            )
        }

        return queryGeminiPlanner(cleaned, snapshot, memory, unifiedContextSummary)
    }

    fun parseDeterministicMultiStep(raw: String): List<PlannedDeviceAction>? {
        val segments = splitMultiStep(raw)
        val result = mutableListOf<PlannedDeviceAction>()
        for (segment in segments) {
            val single = parseDeterministicSingle(segment) ?: return null
            result += single
        }
        return result.ifEmpty { null }
    }

    private fun splitMultiStep(raw: String): List<String> {
        val connectors = listOf(" and then ", " then ", " and ", " aur ", " pachi ")
        var working = raw.trim()
        for (conn in connectors) {
            val idx = working.lowercase().indexOf(conn)
            if (idx > 0) {
                val left = working.substring(0, idx).trim()
                val right = working.substring(idx + conn.length).trim()
                if (looksLikeCommandVerb(right) && looksLikeCommandVerb(left)) {
                    return listOf(left) + splitMultiStep(right)
                }
            }
        }
        return listOf(working)
    }

    private fun looksLikeCommandVerb(text: String): Boolean {
        val low = text.trim().lowercase()
        val prefixes = listOf(
            "open ", "launch ", "start ", "switch", "close", "scroll", "slow", "fast", "swipe",
            "tap", "click", "press", "select", "type", "dictate", "write", "search", "delete",
            "clear", "back", "home", "volume", "mute", "play", "pause", "next", "previous",
            "show number", "hide number", "stop", "kholo", "likho", "dabao", "khojo", "upar", "niche"
        )
        return prefixes.any { low.startsWith(it) || low.contains(" $it") }
    }

    private fun parseDeterministicSingle(raw: String): PlannedDeviceAction? {
        val low = raw.trim().lowercase().replace(Regex("""[?.!,]+$"""), "").trim()
        if (low.isEmpty()) return null

        if (isStopPhrase(low)) {
            return PlannedDeviceAction(HandsFreeActionType.STOP_ALL, spokenReply = "Stopped.")
        }

        // Back / Home / Switch / Close
        if (low in setOf("back", "go back", "piche", "wapas", "pachhu", "pachho")) {
            return PlannedDeviceAction(HandsFreeActionType.BACK, spokenReply = "Back.")
        }
        if (low in setOf("home", "go home", "home screen", "ghar jao")) {
            return PlannedDeviceAction(HandsFreeActionType.HOME, spokenReply = "Home screen.")
        }
        if (low in setOf("switch app", "switch apps", "recent apps", "recents", "app switcher")) {
            return PlannedDeviceAction(HandsFreeActionType.SWITCH_APP, spokenReply = "App switcher.")
        }
        if (low in setOf("close app", "close this app", "exit app", "band karo app")) {
            return PlannedDeviceAction(HandsFreeActionType.CLOSE_CURRENT_APP, spokenReply = "Closing app.")
        }

        // Numbers overlay
        if (low.contains("show number") || low == "number buttons" || low == "numbers") {
            return PlannedDeviceAction(HandsFreeActionType.SHOW_NUMBERS, spokenReply = "Showing button numbers.")
        }
        if (low.contains("hide number") || low == "clear numbers") {
            return PlannedDeviceAction(HandsFreeActionType.HIDE_NUMBERS, spokenReply = "Numbers hidden.")
        }

        // Scrolling (slow continuous vs single/fast)
        if ((low.contains("slow") || low.contains("gently") || low.contains("dheere") || low.contains("dhime")) &&
            (low.contains("down") || low.contains("niche"))
        ) {
            return PlannedDeviceAction(HandsFreeActionType.SCROLL_SLOW_DOWN, spokenReply = "Slowly scrolling down. Say stop anytime.")
        }
        if ((low.contains("slow") || low.contains("gently") || low.contains("dheere") || low.contains("dhime")) &&
            (low.contains("up") || low.contains("upar"))
        ) {
            return PlannedDeviceAction(HandsFreeActionType.SCROLL_SLOW_UP, spokenReply = "Slowly scrolling up. Say stop anytime.")
        }
        if ((low.contains("fast") || low.contains("quick") || low.contains("jaldi")) &&
            (low.contains("down") || low.contains("niche"))
        ) {
            return PlannedDeviceAction(HandsFreeActionType.SCROLL_FAST_DOWN, spokenReply = "Fast scroll down.")
        }
        if ((low.contains("fast") || low.contains("quick") || low.contains("jaldi")) &&
            (low.contains("up") || low.contains("upar"))
        ) {
            return PlannedDeviceAction(HandsFreeActionType.SCROLL_FAST_UP, spokenReply = "Fast scroll up.")
        }
        if (low in setOf("scroll down", "swipe down", "niche", "niche jao", "scroll")) {
            return PlannedDeviceAction(HandsFreeActionType.SCROLL_DOWN, spokenReply = "Scrolled down.")
        }
        if (low in setOf("scroll up", "swipe up", "upar", "upar jao")) {
            return PlannedDeviceAction(HandsFreeActionType.SCROLL_UP, spokenReply = "Scrolled up.")
        }

        // Volume & Media
        if (low in setOf("volume up", "increase volume", "louder", "awaz badhao")) {
            return PlannedDeviceAction(HandsFreeActionType.VOLUME_UP, spokenReply = "Volume up.")
        }
        if (low in setOf("volume down", "decrease volume", "quieter", "awaz kam", "awaz kam karo")) {
            return PlannedDeviceAction(HandsFreeActionType.VOLUME_DOWN, spokenReply = "Volume down.")
        }
        if (low in setOf("mute", "mute volume", "awaz band")) {
            return PlannedDeviceAction(HandsFreeActionType.VOLUME_MUTE, spokenReply = "Muted.")
        }
        if (low in setOf("play", "play video", "play music", "resume video", "chalu karo")) {
            return PlannedDeviceAction(HandsFreeActionType.MEDIA_PLAY, spokenReply = "Playing.")
        }
        if (low in setOf("pause", "pause video", "pause music")) {
            return PlannedDeviceAction(HandsFreeActionType.MEDIA_PAUSE, spokenReply = "Paused.")
        }
        if (low in setOf("next", "next video", "next song", "skip", "agla", "agla video")) {
            return PlannedDeviceAction(HandsFreeActionType.MEDIA_NEXT, spokenReply = "Next.")
        }
        if (low in setOf("previous", "prev", "previous video", "previous song", "pichhla")) {
            return PlannedDeviceAction(HandsFreeActionType.MEDIA_PREVIOUS, spokenReply = "Previous.")
        }

        // Delete text
        if (low in setOf("clear text", "delete all", "clear box", "sab mitao")) {
            return PlannedDeviceAction(
                type = HandsFreeActionType.DELETE_TEXT,
                text = "__CLEAR_ALL__",
                requiresConfirmation = true,
                confirmationPrompt = "Clear all text in this box?"
            )
        }
        if (low in setOf("delete", "delete text", "delete word", "backspace", "mitao")) {
            return PlannedDeviceAction(HandsFreeActionType.DELETE_TEXT, spokenReply = "Deleted last word.")
        }

        // Open app
        val openPrefixes = listOf("open ", "launch ", "start ")
        for (prefix in openPrefixes) {
            if (low.startsWith(prefix)) {
                val app = raw.trim().substring(prefix.length).trim()
                if (app.isNotBlank()) {
                    return PlannedDeviceAction(HandsFreeActionType.OPEN_APP, target = app, spokenReply = "Opening $app.")
                }
            }
        }
        if (low.endsWith(" kholo") || low.endsWith(" chalu karo")) {
            val app = low.removeSuffix(" kholo").removeSuffix(" chalu karo").trim()
            if (app.isNotBlank()) {
                return PlannedDeviceAction(HandsFreeActionType.OPEN_APP, target = app, spokenReply = "Opening $app.")
            }
        }

        // Search text
        val searchPrefixes = listOf("search for ", "search ", "khojo ")
        for (prefix in searchPrefixes) {
            if (low.startsWith(prefix)) {
                val q = raw.trim().substring(prefix.length).trim()
                if (q.isNotBlank()) {
                    return PlannedDeviceAction(HandsFreeActionType.SEARCH_TEXT, text = q, spokenReply = "Searching $q.")
                }
            }
        }

        // Type / Dictate text
        val typePrefixes = listOf("type ", "dictate ", "write ", "enter ", "likho ")
        for (prefix in typePrefixes) {
            if (low.startsWith(prefix)) {
                val txt = raw.trim().substring(prefix.length).trim()
                if (txt.isNotBlank()) {
                    return PlannedDeviceAction(HandsFreeActionType.TYPE_TEXT, text = txt, spokenReply = "Typed.")
                }
            }
        }

        // Tap by number or name
        val tapMatch = Regex("""^(?:tap|click|press|select|hit|number)\s+(.+)$""").find(low)
        if (tapMatch != null) {
            val arg = tapMatch.groupValues[1].trim()
            val num = parseSpokenNumber(arg.removePrefix("number ").removePrefix("#").trim())
            if (num != null) {
                return PlannedDeviceAction(
                    type = HandsFreeActionType.TAP_BY_NUMBER,
                    numberIndex = num,
                    spokenReply = "Tapped $num."
                )
            }
            if (arg.isNotBlank()) {
                return PlannedDeviceAction(
                    type = HandsFreeActionType.TAP_BY_NAME,
                    target = arg,
                    spokenReply = "Tapped $arg."
                )
            }
        }

        val pureNum = parseSpokenNumber(low.removeSuffix(" dabao").trim())
        if (pureNum != null && (low.endsWith("dabao") || low.startsWith("#"))) {
            return PlannedDeviceAction(HandsFreeActionType.TAP_BY_NUMBER, numberIndex = pureNum, spokenReply = "Tapped $pureNum.")
        }

        return null
    }

    private suspend fun queryGeminiPlanner(
        userText: String,
        snapshot: ScreenSnapshot?,
        memory: HandsFreeConversationMemory,
        unifiedContextSummary: String = ""
    ): PlannerResult {
        val screenSummary = ScreenPrivacyGuard.sanitizeScreenForAi(snapshot)
        val prompt = buildString {
            appendLine("User speech: \"$userText\"")
            appendLine("Current app: ${memory.currentAppName.ifBlank { snapshot?.appLabel ?: "Unknown" }}")
            if (!memory.lastRobotQuestion.isNullOrBlank()) {
                appendLine("Last question robot asked: \"${memory.lastRobotQuestion}\"")
            }
            if (!memory.lastTarget.isNullOrBlank()) {
                appendLine("Last referenced target: \"${memory.lastTarget}\"")
            }
            if (unifiedContextSummary.isNotBlank()) {
                appendLine(unifiedContextSummary)
            }
            appendLine("Screen state:\n$screenSummary")
        }

        return try {
            val jsonText = runWithModelFallback { model ->
                val resp = model.generateContent(prompt)
                resp.text.orEmpty()
            }
            val json = JSONObject(jsonText)
            val arr = json.optJSONArray("actions")
            val actions = mutableListOf<PlannedDeviceAction>()
            if (arr != null) {
                for (i in 0 until arr.length().coerceAtMost(4)) {
                    val obj = arr.getJSONObject(i)
                    val typeName = obj.optString("actionType", "SPEAK_REPLY")
                    val actionType = HandsFreeActionType.entries.firstOrNull { it.name == typeName }
                        ?: HandsFreeActionType.SPEAK_REPLY
                    val numIdx = obj.optInt("numberIndex", 0).takeIf { it > 0 }
                    actions += PlannedDeviceAction(
                        type = actionType,
                        target = obj.optString("target", ""),
                        text = obj.optString("text", ""),
                        numberIndex = numIdx,
                        spokenReply = json.optString("spokenReply", ""),
                        requiresConfirmation = obj.optBoolean("requiresConfirmation", false),
                        confirmationPrompt = obj.optString("confirmationPrompt", "").takeIf { it.isNotBlank() }
                    )
                }
            }
            val reply = json.optString("spokenReply", "").trim()
            val followUp = json.optString("followUpQuestion", "").trim().takeIf { it.isNotBlank() }
            val suggestedTarget = json.optString("suggestedTarget", "").trim().takeIf { it.isNotBlank() }

            applySafetyChecks(
                PlannerResult(
                    actions = actions,
                    spokenReply = followUp ?: reply,
                    followUpQuestion = followUp,
                    suggestedTarget = suggestedTarget,
                    usedOnlineAi = true
                ),
                snapshot
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Gemini hands-free mapping failed", e)
            PlannerResult(
                actions = listOf(PlannedDeviceAction(HandsFreeActionType.ASK_CLARIFICATION)),
                spokenReply = "Sorry, I couldn't map that. Try open app, scroll, tap, or search.",
                followUpQuestion = "What action should I take?"
            )
        }
    }

    private suspend fun runWithModelFallback(block: suspend (GenerativeModel) -> String): String {
        try {
            return withTimeout(12_000L) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val isTransient = e is RequestTimeoutException ||
                e is QuotaExceededException ||
                (e is ServerException && !"app check".let { it in e.message.orEmpty().lowercase() })
            if (!isTransient) throw e
        }
        return withTimeout(16_000L) { block(fallbackModel) }
    }

    private fun applySafetyChecks(result: PlannerResult, snapshot: ScreenSnapshot?): PlannerResult {
        val checked = result.actions.map { action ->
            val prompt = ScreenPrivacyGuard.isActionDestructiveOrFinancial(action, snapshot)
            if (prompt != null) {
                action.copy(requiresConfirmation = true, confirmationPrompt = prompt)
            } else {
                action
            }
        }
        return result.copy(actions = checked)
    }

    fun isStopPhrase(text: String): Boolean {
        val low = text.trim().lowercase().replace(Regex("""[?.!]+$"""), "")
        return low in setOf(
            "stop", "stop it", "stop scrolling", "halt", "cancel", "freeze",
            "ruko", "ruk jao", "band karo", "rok", "roko",
            "thamb", "thobho", "ubha raho", "bandh karo"
        )
    }

    private fun isAffirmative(text: String): Boolean {
        val low = text.trim().lowercase().replace(Regex("""[?.!]+$"""), "")
        return low in setOf("yes", "yeah", "yep", "ok", "okay", "sure", "confirm", "do it", "haan", "ha", "ji", "karo", "kholo")
    }

    private fun isNegative(text: String): Boolean {
        val low = text.trim().lowercase().replace(Regex("""[?.!]+$"""), "")
        return low in setOf("no", "nope", "cancel", "don't", "do not", "nahi", "na", "mat", "rehne do", "nako")
    }

    private fun isAgainPhrase(text: String): Boolean {
        val low = text.trim().lowercase()
        return low in setOf("again", "do it again", "repeat", "one more", "phir se", "fari thi")
    }

    private fun isThatOnePhrase(text: String): Boolean {
        val low = text.trim().lowercase()
        return low in setOf("that one", "open that", "tap that", "yeh wala", "wo wala", "te dabao")
    }

    private fun parseSpokenNumber(token: String): Int? {
        token.toIntOrNull()?.let { return it }
        return when (token) {
            "one", "ek" -> 1
            "two", "do", "be" -> 2
            "three", "teen", "tran" -> 3
            "four", "char" -> 4
            "five", "paanch", "panch" -> 5
            "six", "chhah", "chha" -> 6
            "seven", "saat" -> 7
            "eight", "aath" -> 8
            "nine", "nau", "nav" -> 9
            "ten", "das" -> 10
            "eleven" -> 11
            "twelve" -> 12
            "thirteen" -> 13
            "fourteen" -> 14
            "fifteen" -> 15
            "sixteen" -> 16
            "seventeen" -> 17
            "eighteen" -> 18
            "nineteen" -> 19
            "twenty" -> 20
            else -> null
        }
    }
}
