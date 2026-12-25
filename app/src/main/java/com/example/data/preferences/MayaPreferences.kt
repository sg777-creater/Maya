package com.example.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.mayaDataStore by preferencesDataStore(name = "maya_engine_prefs")

enum class MayaLanguage(val displayName: String, val speechLocale: String, val instruction: String) {
    HINGLISH(
        displayName = "Hinglish",
        speechLocale = "hi-IN",
        instruction = "Reply naturally in Hinglish (Hindi written in English/Roman script mixed with clear English terms, matching the user's vibe)."
    ),
    ENGLISH(
        displayName = "English",
        speechLocale = "en-IN",
        instruction = "Reply clearly and concisely in natural English."
    ),
    HINDI(
        displayName = "हिन्दी",
        speechLocale = "hi-IN",
        instruction = "Reply clearly in natural Hindi (Devanagari script)."
    )
}

enum class MayaPersona(val displayName: String, val tagline: String, val promptStyle: String) {
    JARVIS_PRO(
        displayName = "JARVIS Pro",
        tagline = "Sharp, loyal, futuristic command style",
        promptStyle = "You are sharp, composed, proactive, and slightly futuristic like JARVIS—confident, warm, concise, and action-oriented."
    ),
    FRIENDLY(
        displayName = "Friendly Maya",
        tagline = "Warm, playful, everyday companion",
        promptStyle = "You are friendly, cheerful, supportive, and conversational like a smart close friend who loves helping."
    ),
    TACTICAL(
        displayName = "Tactical",
        tagline = "Ultra-brief, high-speed answers",
        promptStyle = "Be ultra-concise, direct, and structured. Give answers immediately with zero fluff."
    )
}

data class MayaSettings(
    val language: MayaLanguage = MayaLanguage.HINGLISH,
    val persona: MayaPersona = MayaPersona.JARVIS_PRO,
    val autoSpeak: Boolean = true,
    val speechRate: Float = 1.02f,
    val speechPitch: Float = 1.04f,
    val customApiKey: String = ""
)

class MayaPreferences(private val context: Context) {
    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val PERSONA = stringPreferencesKey("persona")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val CUSTOM_API_KEY = stringPreferencesKey("custom_api_key")
    }

    val settings: Flow<MayaSettings> = context.mayaDataStore.data.map { prefs ->
        val language = prefs[Keys.LANGUAGE]
            ?.let { name -> MayaLanguage.entries.find { it.name == name } }
            ?: MayaLanguage.HINGLISH
        val persona = prefs[Keys.PERSONA]
            ?.let { name -> MayaPersona.entries.find { it.name == name } }
            ?: MayaPersona.JARVIS_PRO
        MayaSettings(
            language = language,
            persona = persona,
            autoSpeak = prefs[Keys.AUTO_SPEAK] ?: true,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.02f,
            speechPitch = prefs[Keys.SPEECH_PITCH] ?: 1.04f,
            customApiKey = prefs[Keys.CUSTOM_API_KEY].orEmpty()
        )
    }

    suspend fun setLanguage(language: MayaLanguage) {
        context.mayaDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setPersona(persona: MayaPersona) {
        context.mayaDataStore.edit { it[Keys.PERSONA] = persona.name }
    }

    suspend fun setAutoSpeak(enabled: Boolean) {
        context.mayaDataStore.edit { it[Keys.AUTO_SPEAK] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.mayaDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.8f) }
    }

    suspend fun setSpeechPitch(pitch: Float) {
        context.mayaDataStore.edit { it[Keys.SPEECH_PITCH] = pitch.coerceIn(0.6f, 1.6f) }
    }

    suspend fun setCustomApiKey(apiKey: String) {
        context.mayaDataStore.edit { it[Keys.CUSTOM_API_KEY] = apiKey.trim() }
    }
}
