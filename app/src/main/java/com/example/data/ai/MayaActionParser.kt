package com.example.data.ai

import org.json.JSONObject

data class MayaAction(
    val type: String, // OPEN_APP, SET_ALARM, SET_TIMER, DIAL_NUMBER, OPEN_URL, FLASHLIGHT_ON, FLASHLIGHT_OFF, SAVE_MEMORY, ADD_TASK, CHECK_BATTERY, CHECK_NETWORK, SEND_SMS
    val label: String,
    val payload: String
)

data class ParsedMayaResponse(
    val displayText: String,
    val action: MayaAction?
)

object MayaActionParser {
    private const val MARKER_START = "[[ACTION:"
    private const val MARKER_END = "]]"

    /**
     * Strips any complete or in-progress [[ACTION:{...}]] directive so users only see clean reply text during streaming.
     */
    fun stripForStreaming(raw: String): String {
        val markerIndex = raw.indexOf(MARKER_START)
        if (markerIndex >= 0) {
            return raw.substring(0, markerIndex).trimEnd()
        }
        // Hide trailing partial marker prefix while streaming token by token.
        val possiblePartial = listOf("[[ACTION", "[[ACTIO", "[[ACTI", "[[ACT", "[[AC", "[[A", "[[")
        val trimmed = raw.trimEnd()
        for (prefix in possiblePartial) {
            if (trimmed.endsWith(prefix)) {
                return trimmed.removeSuffix(prefix).trimEnd()
            }
        }
        return raw
    }

    /**
     * Extracts clean display text and an optional structured MayaAction from the final response.
     */
    fun parseFinal(raw: String): ParsedMayaResponse {
        val start = raw.indexOf(MARKER_START)
        if (start < 0) {
            return ParsedMayaResponse(displayText = raw.trim(), action = null)
        }
        val end = raw.indexOf(MARKER_END, startIndex = start + MARKER_START.length)
        if (end < 0) {
            return ParsedMayaResponse(displayText = raw.substring(0, start).trim(), action = null)
        }

        val jsonPayload = raw.substring(start + MARKER_START.length, end).trim()
        val before = raw.substring(0, start).trim()
        val after = raw.substring(end + MARKER_END.length).trim()
        val cleanText = listOf(before, after).filter { it.isNotEmpty() }.joinToString("\n")

        val action = try {
            val obj = JSONObject(jsonPayload)
            val type = obj.optString("type").trim().uppercase()
            val label = obj.optString("label").trim()
            val payload = obj.optString("payload").trim()
            if (type.isNotEmpty() && label.isNotEmpty()) {
                MayaAction(type = type, label = label, payload = payload)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }

        return ParsedMayaResponse(displayText = cleanText, action = action)
    }
}
