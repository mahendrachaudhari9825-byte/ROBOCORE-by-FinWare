package com.example.handsfree

import android.os.Build
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo

object ScreenPrivacyGuard {

    private val sensitiveKeywords = listOf(
        "password", "passcode", "pin", "otp", "one-time", "one time",
        "verification code", "security code", "cvv", "cvc", "secret",
        "ssn", "bank pin", "atm pin", "mpin", "upi pin"
    )

    private val confirmationKeywords = listOf(
        "send", "post", "publish", "tweet", "share now", "delete", "remove",
        "erase", "pay", "checkout", "buy now", "purchase", "transfer",
        "submit payment", "confirm order", "place order", "send money"
    )

    fun isSensitiveNode(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        if (node.isPassword) return true

        val variation = node.inputType and InputType.TYPE_MASK_VARIATION
        val cls = node.inputType and InputType.TYPE_MASK_CLASS
        if (cls == InputType.TYPE_CLASS_TEXT && (
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                )
        ) {
            return true
        }
        if (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) {
            return true
        }

        val combined = buildString {
            append(node.viewIdResourceName ?: "")
            append(' ')
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                append(node.hintText ?: "")
            }
            append(' ')
            append(node.contentDescription ?: "")
            append(' ')
            append(node.text ?: "")
        }.lowercase()

        return sensitiveKeywords.any { combined.contains(it) }
    }

    fun isActionDestructiveOrFinancial(
        action: PlannedDeviceAction,
        snapshot: ScreenSnapshot?
    ): String? {
        if (action.requiresConfirmation) {
            return action.confirmationPrompt ?: "Are you sure you want me to do that?"
        }

        val targetText = when (action.type) {
            HandsFreeActionType.TAP_BY_NAME -> action.target.lowercase()
            HandsFreeActionType.TAP_BY_NUMBER -> {
                val idx = action.numberIndex
                snapshot?.elements?.firstOrNull { it.index == idx }?.label?.lowercase().orEmpty()
            }
            HandsFreeActionType.DELETE_TEXT -> return if (action.text == "__CLEAR_ALL__") {
                "Clear all text in this box?"
            } else null
            else -> ""
        }

        if (targetText.isBlank()) return null
        val matched = confirmationKeywords.firstOrNull { key ->
            Regex("""\b${Regex.escape(key)}\b""").containsMatchIn(targetText)
        }
        return if (matched != null) {
            "Confirm before I tap \"$targetText\"?"
        } else {
            null
        }
    }

    fun sanitizeScreenForAi(snapshot: ScreenSnapshot?): String {
        if (snapshot == null) return "No external screen captured."
        if (snapshot.hasSensitiveFields) {
            return "App: ${snapshot.appLabel}. [SENSITIVE PASSWORD OR OTP SCREEN DETECTED — screen contents hidden from AI for your safety]."
        }
        val items = snapshot.elements
            .filter { !it.isSensitive && it.label.isNotBlank() }
            .take(25)
            .joinToString("\n") { el ->
                val kind = if (el.isEditable) "input" else "button"
                "[${el.index}] ($kind) ${el.label.take(48)}"
            }
        return if (items.isBlank()) {
            "App: ${snapshot.appLabel}. No labeled interactive controls visible."
        } else {
            "App: ${snapshot.appLabel}\nVisible controls:\n$items"
        }
    }
}
