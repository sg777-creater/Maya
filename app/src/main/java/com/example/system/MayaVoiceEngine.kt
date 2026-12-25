package com.example.system

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "MayaVoiceEngine"

class MayaVoiceEngine(
    private val context: Context,
    private val onSpeechResult: (String) -> Unit,
    private val onSpeechError: (String, Int) -> Unit,
    private val onSpeakingFinished: () -> Unit = {}
) : TextToSpeech.OnInitListener {

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var isTtsReady = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeVoiceName: String = "System Default"

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _selectedVoiceLabel = MutableStateFlow("Auto-Selecting Sweet Voice…")
    val selectedVoiceLabel: StateFlow<String> = _selectedVoiceLabel.asStateFlow()

    init {
        try {
            textToSpeech = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize TextToSpeech", e)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isTtsReady = true
            textToSpeech?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                }

                override fun onDone(utteranceId: String?) {
                    _isSpeaking.value = false
                    mainHandler.post { onSpeakingFinished() }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _isSpeaking.value = false
                    mainHandler.post { onSpeakingFinished() }
                }
            })
            selectBestSweetVoice(localeTag = "hi-IN", preferFemale = true)
        } else {
            Log.w(TAG, "TTS init returned non-success status: $status")
        }
    }

    /**
     * Picks the cleanest, sweetest high-quality voice available on the device for the requested locale.
     */
    private fun selectBestSweetVoice(localeTag: String, preferFemale: Boolean): Voice? {
        val tts = textToSpeech ?: return null
        val targetLocale = Locale.forLanguageTag(localeTag)
        val voices = try {
            tts.voices?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }

        val matchingLocale = voices.filter { voice ->
            voice.locale.language.equals(targetLocale.language, ignoreCase = true)
        }.ifEmpty {
            voices.filter { it.locale.language.equals("en", ignoreCase = true) }
        }

        if (matchingLocale.isEmpty()) return null

        val femaleHints = listOf(
            "hia", "hib", "hid", "hie", "hin-ind", "ena", "enc", "end",
            "ene", "enf", "female", "woman", "sfg", "tpf", "iol", "iog"
        )
        val maleHints = listOf("male", "man", "iob", "iom", "hif", "hic", "tpc")

        val ranked = matchingLocale.maxByOrNull { voice ->
            val name = voice.name.lowercase()
            var score = 0
            // Prefer exact regional match (e.g. hi-IN or en-IN)
            if (voice.locale.country.equals(targetLocale.country, ignoreCase = true)) score += 30
            if (voice.locale.country.equals("IN", ignoreCase = true)) score += 20
            // Prefer higher quality neural/network voices over robotic low quality
            score += voice.quality / 10
            if (!voice.isNetworkConnectionRequired) score += 8 else score += 16
            if (name.contains("local") && voice.quality >= Voice.QUALITY_HIGH) score += 12
            if (name.contains("neural") || name.contains("wavenet") || name.contains("studio")) score += 35
            if (preferFemale) {
                if (femaleHints.any { it in name }) score += 28
                if (maleHints.any { it in name }) score -= 22
            }
            score
        }

        if (ranked != null) {
            try {
                tts.voice = ranked
                activeVoiceName = "${ranked.locale.toLanguageTag()} · ${ranked.name.substringAfterLast('-')}"
                _selectedVoiceLabel.value = activeVoiceName
            } catch (e: Exception) {
                Log.w(TAG, "Failed setting preferred voice ${ranked.name}", e)
            }
        }
        return ranked
    }

    fun playWakeChime() {
        try {
            val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55)
            toneGen.startTone(ToneGenerator.TONE_PROP_ACK, 160)
            mainHandler.postDelayed({ toneGen.release() }, 260)
        } catch (_: Exception) {
        }
    }

    fun startListening(localeTag: String = "en-IN") {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onSpeechError("Speech recognition service is not available on this device.", -1)
            return
        }

        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            _isListening.value = true
                            _partialTranscript.value = ""
                        }

                        override fun onBeginningOfSpeech() = Unit

                        override fun onRmsChanged(rmsdB: Float) {
                            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                            _rmsLevel.value = normalized
                        }

                        override fun onBufferReceived(buffer: ByteArray?) = Unit

                        override fun onEndOfSpeech() {
                            _isListening.value = false
                            _rmsLevel.value = 0f
                        }

                        override fun onError(error: Int) {
                            _isListening.value = false
                            _rmsLevel.value = 0f
                            val message = when (error) {
                                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                    "Network error during speech recognition."
                                SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Speak again."
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Voice engine busy. Retrying…"
                                else -> "Voice recognition failed ($error)."
                            }
                            onSpeechError(message, error)
                        }

                        override fun onResults(results: Bundle?) {
                            _isListening.value = false
                            _rmsLevel.value = 0f
                            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val text = matches?.firstOrNull()?.trim().orEmpty()
                            _partialTranscript.value = text
                            if (text.isNotEmpty()) {
                                onSpeechResult(text)
                            } else {
                                onSpeechError("No speech recognized.", SpeechRecognizer.ERROR_NO_MATCH)
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {
                            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val text = matches?.firstOrNull()?.trim().orEmpty()
                            if (text.isNotEmpty()) {
                                _partialTranscript.value = text
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) = Unit
                    })
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                _isListening.value = false
                _rmsLevel.value = 0f
                Log.e(TAG, "Error starting SpeechRecognizer", e)
                onSpeechError(e.localizedMessage ?: "Could not start voice engine.", -1)
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            }
            _isListening.value = false
            _rmsLevel.value = 0f
        }
    }

    fun speak(
        text: String,
        localeTag: String = "hi-IN",
        speechRate: Float = 0.96f,
        pitch: Float = 1.12f,
        preferFemale: Boolean = true
    ) {
        if (!isTtsReady) {
            onSpeakingFinished()
            return
        }
        val cleanText = text
            .replace(Regex("[*_`#]+"), "")
            .replace(Regex("\\[\\[.*?]]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleanText.isEmpty()) {
            onSpeakingFinished()
            return
        }

        try {
            val tts = textToSpeech ?: return
            val picked = selectBestSweetVoice(localeTag, preferFemale)
            if (picked == null) {
                val targetLocale = Locale.forLanguageTag(localeTag)
                val langResult = tts.isLanguageAvailable(targetLocale)
                tts.language = if (langResult >= TextToSpeech.LANG_AVAILABLE) targetLocale else Locale.US
            }
            tts.setSpeechRate(speechRate.coerceIn(0.6f, 1.8f))
            tts.setPitch(pitch.coerceIn(0.6f, 1.6f))
            _isSpeaking.value = true
            tts.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        } catch (e: Exception) {
            _isSpeaking.value = false
            Log.e(TAG, "Error speaking text", e)
            onSpeakingFinished()
        }
    }

    fun stopSpeaking() {
        try {
            textToSpeech?.stop()
        } catch (_: Exception) {
        }
        _isSpeaking.value = false
    }

    fun release() {
        mainHandler.removeCallbacksAndMessages(null)
        try {
            speechRecognizer?.destroy()
            speechRecognizer = null
            textToSpeech?.stop()
            textToSpeech?.shutdown()
            textToSpeech = null
        } catch (_: Exception) {
        }
    }
}
