package com.example.commands

import java.text.DecimalFormat
import kotlin.math.pow
import kotlin.math.sqrt

data class DynamicTaskMatch(
    val id: String,
    val executionDetail: String,
    val responseText: String,
    val timerSeconds: Int? = null,
    val timerLabel: String? = null,
    val reminderTitle: String? = null,
    val reminderMinutes: Int? = null
)

object SmartMathAndParser {

    private val formatter = DecimalFormat("#,##0.####")

    fun parseDynamicTask(rawInput: String, normalized: String): DynamicTaskMatch? {
        parseTimerCommand(normalized)?.let { return it }
        parseReminderCommand(rawInput, normalized)?.let { return it }
        parseUnitConversion(normalized)?.let { return it }
        parseArithmetic(normalized)?.let { return it }
        return null
    }

    private fun parseTimerCommand(normalized: String): DynamicTaskMatch? {
        if (!normalized.contains("timer") && !normalized.contains("countdown")) return null
        val match = Regex("(?:timer|countdown)(?:\\s+for)?\\s+(\\d+)\\s*(second|seconds|sec|secs|minute|minutes|min|mins|hour|hours|hr|hrs)").find(normalized)
            ?: Regex("(\\d+)\\s*(second|seconds|sec|secs|minute|minutes|min|mins|hour|hours|hr|hrs)\\s+timer").find(normalized)
            ?: return null

        val value = match.groupValues[1].toIntOrNull()?.coerceIn(1, 720) ?: return null
        val unit = match.groupValues[2]
        val seconds = when {
            unit.startsWith("sec") -> value
            unit.startsWith("min") -> value * 60
            else -> value * 3600
        }
        val label = "$value ${if (unit.startsWith("sec")) "sec" else if (unit.startsWith("min")) "min" else "hr"} Timer"
        return DynamicTaskMatch(
            id = "timer_dynamic",
            executionDetail = "Started $label ($seconds s)",
            responseText = "Timer started for $value ${if (unit.startsWith("sec")) "seconds" else if (unit.startsWith("min")) "minutes" else "hours"}.",
            timerSeconds = seconds,
            timerLabel = label
        )
    }

    private fun parseReminderCommand(rawInput: String, normalized: String): DynamicTaskMatch? {
        if (!normalized.startsWith("remind me")) return null
        val inMatch = Regex("remind me(?:\\s+to)?\\s+(.+?)\\s+in\\s+(\\d+)\\s*(minute|minutes|min|mins|hour|hours)").find(normalized)
        if (inMatch != null) {
            val title = inMatch.groupValues[1].trim().replaceFirstChar { it.uppercase() }
            val qty = inMatch.groupValues[2].toIntOrNull()?.coerceIn(1, 1440) ?: 5
            val unit = inMatch.groupValues[3]
            val mins = if (unit.startsWith("hour")) qty * 60 else qty
            return DynamicTaskMatch(
                id = "reminder_dynamic",
                executionDetail = "Scheduled reminder '$title' in $mins min",
                responseText = "Reminder set: $title in $mins minutes.",
                reminderTitle = title,
                reminderMinutes = mins
            )
        }
        val cleanTitle = rawInput.replace(Regex("(?i)remind me(?: to)?"), "").trim()
        if (cleanTitle.isNotBlank()) {
            return DynamicTaskMatch(
                id = "reminder_dynamic",
                executionDetail = "Saved quick reminder '$cleanTitle'",
                responseText = "Reminder saved: $cleanTitle (15 minutes from now).",
                reminderTitle = cleanTitle,
                reminderMinutes = 15
            )
        }
        return null
    }

    private fun parseUnitConversion(normalized: String): DynamicTaskMatch? {
        val convRegex = Regex("(?:convert\\s+)?(-?\\d+(?:\\.\\d+)?)\\s*(km|kilometer|kilometers|mile|miles|mi|c|celsius|f|fahrenheit|kg|kilogram|kilograms|lb|lbs|pound|pounds|cm|centimeter|centimeters|inch|inches|in|m|meter|meters|ft|foot|feet)\\s+(?:to|in|into)\\s+(km|kilometer|kilometers|mile|miles|mi|c|celsius|f|fahrenheit|kg|kilogram|kilograms|lb|lbs|pound|pounds|cm|centimeter|centimeters|inch|inches|in|m|meter|meters|ft|foot|feet)")
        val m = convRegex.find(normalized) ?: return null
        val value = m.groupValues[1].toDoubleOrNull() ?: return null
        val from = normalizeUnit(m.groupValues[2])
        val to = normalizeUnit(m.groupValues[3])
        if (from == to) return null

        val converted: Double? = when (from to to) {
            "km" to "mi" -> value * 0.621371
            "mi" to "km" -> value * 1.60934
            "c" to "f" -> (value * 9.0 / 5.0) + 32.0
            "f" to "c" -> (value - 32.0) * 5.0 / 9.0
            "kg" to "lb" -> value * 2.20462
            "lb" to "kg" -> value / 2.20462
            "cm" to "in" -> value / 2.54
            "in" to "cm" -> value * 2.54
            "m" to "ft" -> value * 3.28084
            "ft" to "m" -> value / 3.28084
            else -> null
        }

        converted ?: return null
        val formattedIn = formatter.format(value)
        val formattedOut = formatter.format(converted)
        return DynamicTaskMatch(
            id = "math_dynamic_convert",
            executionDetail = "Converted $formattedIn $from -> $formattedOut $to",
            responseText = "$formattedIn $from is $formattedOut $to."
        )
    }

    private fun normalizeUnit(u: String): String = when {
        u.startsWith("km") || u.startsWith("kilometer") -> "km"
        u.startsWith("mi") -> "mi"
        u == "c" || u.startsWith("celsius") -> "c"
        u == "f" || u.startsWith("fahrenheit") -> "f"
        u.startsWith("kg") || u.startsWith("kilogram") -> "kg"
        u.startsWith("lb") || u.startsWith("pound") -> "lb"
        u.startsWith("cm") || u.startsWith("centimeter") -> "cm"
        u.startsWith("in") -> "in"
        u == "m" || u.startsWith("meter") -> "m"
        u.startsWith("ft") || u.startsWith("foot") || u.startsWith("feet") -> "ft"
        else -> u
    }

    private fun parseArithmetic(normalized: String): DynamicTaskMatch? {
        val sqrtMatch = Regex("square root of\\s+(\\d+(?:\\.\\d+)?)").find(normalized)
        if (sqrtMatch != null) {
            val n = sqrtMatch.groupValues[1].toDoubleOrNull() ?: return null
            val res = formatter.format(sqrt(n))
            return DynamicTaskMatch(
                id = "math_dynamic_calc",
                executionDetail = "Computed sqrt($n) = $res",
                responseText = "The square root of ${formatter.format(n)} is $res."
            )
        }

        val pctMatch = Regex("(\\d+(?:\\.\\d+)?)\\s*%\\s+of\\s+(\\d+(?:\\.\\d+)?)").find(normalized)
            ?: Regex("(\\d+(?:\\.\\d+)?)\\s+percent\\s+of\\s+(\\d+(?:\\.\\d+)?)").find(normalized)
        if (pctMatch != null) {
            val p = pctMatch.groupValues[1].toDoubleOrNull() ?: return null
            val total = pctMatch.groupValues[2].toDoubleOrNull() ?: return null
            val res = formatter.format((p / 100.0) * total)
            return DynamicTaskMatch(
                id = "math_dynamic_calc",
                executionDetail = "Computed $p% of $total = $res",
                responseText = "${formatter.format(p)}% of ${formatter.format(total)} is $res."
            )
        }

        val exprMatch = Regex("(-?\\d+(?:\\.\\d+)?)\\s*(plus|\\+|minus|-|times|multiplied by|x|\\*|divided by|over|/|to the power of|\\^)\\s*(-?\\d+(?:\\.\\d+)?)").find(normalized)
            ?: return null

        val a = exprMatch.groupValues[1].toDoubleOrNull() ?: return null
        val op = exprMatch.groupValues[2]
        val b = exprMatch.groupValues[3].toDoubleOrNull() ?: return null

        val result = when (op) {
            "plus", "+" -> a + b
            "minus", "-" -> a - b
            "times", "multiplied by", "x", "*" -> a * b
            "divided by", "over", "/" -> if (b == 0.0) return DynamicTaskMatch(
                id = "math_dynamic_calc",
                executionDetail = "Division by zero prevented",
                responseText = "Division by zero is undefined."
            ) else a / b
            "to the power of", "^" -> a.pow(b.coerceIn(-12.0, 12.0))
            else -> return null
        }

        val out = formatter.format(result)
        return DynamicTaskMatch(
            id = "math_dynamic_calc",
            executionDetail = "Calculated ${formatter.format(a)} $op ${formatter.format(b)} = $out",
            responseText = "${formatter.format(a)} $op ${formatter.format(b)} equals $out."
        )
    }
}
