package com.example.data.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.data.local.ChatMessageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

private const val TAG = "GeminiRestClient"
private val REST_MODEL_CANDIDATES = listOf(
    "gemini-3.5-flash-lite",
    "gemini-3.8-flash",
    "gemini-4-hydrogen"
)

/**
 * Direct REST client used ONLY when the user explicitly enters their own Gemini API key in Settings.
 * Sends the key strictly via the x-goog-api-key header (never in the URL query string).
 */
class GeminiRestClient {

    suspend fun generateChatReply(
        apiKey: String,
        systemPrompt: String,
        history: List<ChatMessageEntity>,
        userText: String,
        attachedImage: Bitmap?
    ): String = withContext(Dispatchers.IO) {
        val contents = JSONArray()
        history.takeLast(12).filter { it.content.isNotBlank() }.forEach { msg ->
            contents.put(
                JSONObject()
                    .put("role", if (msg.role == "user") "user" else "model")
                    .put("parts", JSONArray().put(JSONObject().put("text", msg.content)))
            )
        }

        val userParts = JSONArray()
        if (attachedImage != null) {
            userParts.put(encodeBitmapPart(attachedImage))
        }
        userParts.put(JSONObject().put("text", userText.ifBlank { "Analyze this image." }))
        contents.put(JSONObject().put("role", "user").put("parts", userParts))

        val payload = JSONObject()
            .put("contents", contents)
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )

        executeWithModelFallback(apiKey.trim(), payload)
    }

    suspend fun generateVisionReply(
        apiKey: String,
        systemPrompt: String,
        bitmap: Bitmap,
        prompt: String
    ): String = withContext(Dispatchers.IO) {
        val userParts = JSONArray()
            .put(encodeBitmapPart(bitmap))
            .put(JSONObject().put("text", prompt.ifBlank { "Describe this image clearly." }))

        val payload = JSONObject()
            .put(
                "contents",
                JSONArray().put(JSONObject().put("role", "user").put("parts", userParts))
            )
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
            )

        executeWithModelFallback(apiKey.trim(), payload)
    }

    private fun encodeBitmapPart(bitmap: Bitmap): JSONObject {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, stream)
        val b64 = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        return JSONObject().put(
            "inlineData",
            JSONObject()
                .put("mimeType", "image/jpeg")
                .put("data", b64)
        )
    }

    private fun executeWithModelFallback(apiKey: String, payload: JSONObject): String {
        var lastError = "Failed to connect to Gemini API."
        for (model in REST_MODEL_CANDIDATES) {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 35_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            try {
                conn.outputStream.use { out ->
                    out.write(payload.toString().toByteArray(Charsets.UTF_8))
                }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()

                if (code in 200..299) {
                    val json = JSONObject(body)
                    val candidates = json.optJSONArray("candidates")
                    val firstParts = candidates
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts")
                    val text = buildString {
                        if (firstParts != null) {
                            for (i in 0 until firstParts.length()) {
                                val t = firstParts.optJSONObject(i)?.optString("text").orEmpty()
                                append(t)
                            }
                        }
                    }.trim()
                    if (text.isNotEmpty()) {
                        return text
                    }
                    lastError = "Model returned an empty response."
                } else {
                    val parsedMsg = try {
                        JSONObject(body).optJSONObject("error")?.optString("message")
                    } catch (_: Exception) {
                        null
                    }
                    lastError = parsedMsg?.takeIf { it.isNotBlank() } ?: "HTTP $code from Gemini API"
                    Log.w(TAG, "Model $model failed with HTTP $code: $lastError")
                    // Stop retrying if the key itself is invalid/unauthorized
                    if (code == 401 || code == 403 || (code == 400 && lastError.contains("api key", ignoreCase = true))) {
                        throw IllegalStateException("API key error: $lastError")
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
        throw IllegalStateException(lastError)
    }
}
