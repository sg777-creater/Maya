package com.example.data.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MemoryEntity
import com.example.data.local.TaskEntity
import com.example.data.preferences.MayaSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "MayaAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class DeviceTelemetry(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val networkStatus: String,
    val hasFlashlight: Boolean
)

class MayaAiService(
    private val restClient: GeminiRestClient = GeminiRestClient()
) {
    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstruction: Content? = null
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = systemInstruction
    )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        systemInstruction: Content?,
        block: suspend (GenerativeModel) -> T
    ): T {
        val primary = createModel(PRIMARY_MODEL, ThinkingLevel.LOW, systemInstruction)
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model $PRIMARY_MODEL timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model $PRIMARY_MODEL hit transient error; failing over to $FALLBACK_MODEL", e)
        }
        val fallback = createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemInstruction)
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun buildSystemPromptText(
        settings: MayaSettings,
        memories: List<MemoryEntity>,
        pendingTasks: List<TaskEntity>,
        telemetry: DeviceTelemetry
    ): String {
        val now = SimpleDateFormat("EEEE, dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())
        val memoryBlock = if (memories.isEmpty()) {
            "No saved user memories yet."
        } else {
            memories.joinToString("\n") { "- [${it.category}] ${it.content}" }
        }
        val taskBlock = if (pendingTasks.isEmpty()) {
            "No pending tasks."
        } else {
            pendingTasks.joinToString("\n") { "- ${it.title}" }
        }

        return """
            You are Maya (MAYA OS v7), a personal voice-first AI assistant on the user's Android device.
            Persona: ${settings.persona.promptStyle}
            Language rule: ${settings.language.instruction}
            Keep responses natural, concise, and easy to listen to when spoken aloud (usually 1-4 crisp sentences unless detailed steps are requested). Never use markdown asterisks (*) excessively in voice replies.

            Live Device Context:
            - Current Time: $now
            - Battery: ${telemetry.batteryPercent}% (${if (telemetry.isCharging) "Charging" else "Discharging"})
            - Network: ${telemetry.networkStatus}
            - Flashlight Hardware: ${if (telemetry.hasFlashlight) "Available" else "Unavailable"}

            Memory Core (facts you remember about the user):
            $memoryBlock

            Active Tasks:
            $taskBlock

            Agentic Device Action Protocol:
            If the user asks you to perform a real Android action OR remember something OR add a task, reply warmly AND append EXACTLY ONE directive on the very last line using this exact format (no code fences):
            [[ACTION:{"type":"TYPE","label":"Short Button Label","payload":"VALUE"}]]

            Allowed TYPE values:
            - OPEN_APP (payload: youtube | whatsapp | maps | chrome | gmail | spotify | settings | camera | calculator | clock)
            - OPEN_URL (payload: full https:// URL)
            - SET_ALARM (payload: HH:mm|Label, 24-hour format, e.g. 07:00|Wake up)
            - SET_TIMER (payload: seconds|Label, e.g. 300|Tea timer)
            - DIAL_NUMBER (payload: phone digits)
            - SEND_SMS (payload: number|message)
            - FLASHLIGHT_ON (payload: on)
            - FLASHLIGHT_OFF (payload: off)
            - SAVE_MEMORY (payload: concise fact to remember about the user)
            - ADD_TASK (payload: concise task title)
            - CHECK_BATTERY (payload: battery)
            - CHECK_NETWORK (payload: network)

            Do NOT append [[ACTION:...]] for normal questions or chat. Only append it when an actual action/memory/task fits clearly.
        """.trimIndent()
    }

    suspend fun streamChatReply(
        history: List<ChatMessageEntity>,
        userText: String,
        attachedImage: Bitmap?,
        settings: MayaSettings,
        memories: List<MemoryEntity>,
        pendingTasks: List<TaskEntity>,
        telemetry: DeviceTelemetry,
        onPartialDisplay: (String) -> Unit
    ): ParsedMayaResponse {
        val systemText = buildSystemPromptText(settings, memories, pendingTasks, telemetry)

        // Optional end-user personal API key mode (for sideloaded APKs without Firebase config)
        if (settings.customApiKey.isNotBlank()) {
            val raw = restClient.generateChatReply(
                apiKey = settings.customApiKey,
                systemPrompt = systemText,
                history = history,
                userText = userText,
                attachedImage = attachedImage
            )
            val parsed = MayaActionParser.parseFinal(raw)
            if (parsed.displayText.isNotEmpty()) {
                onPartialDisplay(parsed.displayText)
            }
            return parsed
        }

        val systemInstruction = content { text(systemText) }
        val chatHistory = history
            .takeLast(14)
            .filter { it.content.isNotBlank() }
            .map { msg ->
                val role = if (msg.role == "user") "user" else "model"
                content(role) { text(msg.content) }
            }

        val userContent = content("user") {
            if (attachedImage != null) {
                image(attachedImage)
            }
            text(userText.ifBlank { "Analyze this image and help me understand it." })
        }

        val fullRaw = runWithFallback(systemInstruction) { model ->
            val buffer = StringBuilder()
            val stream = if (attachedImage != null) {
                val combined = buildList {
                    addAll(chatHistory.takeLast(4))
                    add(userContent)
                }
                model.generateContentStream(combined)
            } else {
                val chat = model.startChat(history = chatHistory)
                chat.sendMessageStream(userContent)
            }
            stream.collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    val safeDisplay = MayaActionParser.stripForStreaming(buffer.toString())
                    if (safeDisplay.isNotEmpty()) {
                        onPartialDisplay(safeDisplay)
                    }
                }
            }
            buffer.toString()
        }

        return MayaActionParser.parseFinal(fullRaw)
    }

    suspend fun streamVisionAnalysis(
        bitmap: Bitmap,
        prompt: String,
        settings: MayaSettings,
        memories: List<MemoryEntity>,
        telemetry: DeviceTelemetry,
        onPartialText: (String) -> Unit
    ): String {
        val systemText = """
            You are Maya Vision (MAYA OS v7 Optical Scanner).
            ${settings.language.instruction}
            Analyze the image accurately with clear structure: what you see, important details/text found, and helpful next step or answer to the user's question.
            Device battery: ${telemetry.batteryPercent}%.
            Known user context: ${memories.take(5).joinToString("; ") { it.content }.ifEmpty { "none" }}.
        """.trimIndent()

        if (settings.customApiKey.isNotBlank()) {
            val result = restClient.generateVisionReply(
                apiKey = settings.customApiKey,
                systemPrompt = systemText,
                bitmap = bitmap,
                prompt = prompt
            )
            if (result.isNotBlank()) onPartialText(result)
            return result
        }

        val systemInstruction = content { text(systemText) }
        val input = content {
            image(bitmap)
            text(prompt.ifBlank { "Describe everything important in this image in detail." })
        }

        return runWithFallback(systemInstruction) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(input).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onPartialText(buffer.toString())
                }
            }
            buffer.toString().trim()
        }
    }
}
