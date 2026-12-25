package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.MayaRepository
import com.example.data.ai.DeviceTelemetry
import com.example.data.ai.MayaAction
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MayaDatabase
import com.example.data.local.MemoryEntity
import com.example.data.local.TaskEntity
import com.example.data.preferences.MayaLanguage
import com.example.data.preferences.MayaPersona
import com.example.data.preferences.MayaPreferences
import com.example.data.preferences.MayaSettings
import com.example.data.preferences.MayaVoicePreset
import com.example.system.DeviceControlManager
import com.example.system.ImageUtils
import com.example.system.MayaVoiceEngine
import com.example.system.MayaWakeService
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "MayaViewModel"

enum class MayaCoreState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    EXECUTING,
    ERROR
}

sealed interface VisionUiState {
    data object Empty : VisionUiState
    data object Scanning : VisionUiState
    data class Streaming(val text: String) : VisionUiState
    data class Success(val text: String) : VisionUiState
    data class Error(val message: String) : VisionUiState
}

class MayaViewModel(application: Application) : AndroidViewModel(application) {

    private val database = MayaDatabase.getInstance(application)
    private val repository = MayaRepository(
        chatDao = database.chatMessageDao(),
        memoryDao = database.memoryDao(),
        taskDao = database.taskDao()
    )
    private val preferences = MayaPreferences(application)
    private val deviceControl = DeviceControlManager(application)

    private var liveRelistenJob: Job? = null

    private val voiceEngine = MayaVoiceEngine(
        context = application,
        onSpeechResult = { transcript ->
            val fromLive = _isLiveTalkActive.value
            sendMessage(transcript, attachedImageUri = null, fromVoice = true, isLiveTurn = fromLive)
        },
        onSpeechError = { errMsg, code ->
            if (_isLiveTalkActive.value && (
                code == SpeechRecognizer.ERROR_NO_MATCH ||
                    code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                    code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                )
            ) {
                scheduleLiveRelisten(delayMs = if (code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1200L else 450L)
            } else {
                _statusBanner.value = errMsg
                _coreState.value = MayaCoreState.ERROR
            }
        },
        onSpeakingFinished = {
            if (_isLiveTalkActive.value) {
                scheduleLiveRelisten(delayMs = 420L)
            } else if (_coreState.value == MayaCoreState.SPEAKING) {
                _coreState.value = MayaCoreState.IDLE
            }
        }
    )

    val messages: StateFlow<List<ChatMessageEntity>> = repository.messages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memories: StateFlow<List<MemoryEntity>> = repository.memories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tasks: StateFlow<List<TaskEntity>> = repository.tasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<MayaSettings> = preferences.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MayaSettings())

    val isListening: StateFlow<Boolean> = voiceEngine.isListening
    val isSpeaking: StateFlow<Boolean> = voiceEngine.isSpeaking
    val partialTranscript: StateFlow<String> = voiceEngine.partialTranscript
    val rmsLevel: StateFlow<Float> = voiceEngine.rmsLevel
    val selectedVoiceLabel: StateFlow<String> = voiceEngine.selectedVoiceLabel

    private val _isLiveTalkActive = MutableStateFlow(false)
    val isLiveTalkActive: StateFlow<Boolean> = _isLiveTalkActive.asStateFlow()

    private val _liveTalkTurns = MutableStateFlow(0)
    val liveTalkTurns: StateFlow<Int> = _liveTalkTurns.asStateFlow()

    private val _coreState = MutableStateFlow(MayaCoreState.IDLE)
    val coreState: StateFlow<MayaCoreState> = _coreState.asStateFlow()

    private val _streamingReply = MutableStateFlow("")
    val streamingReply: StateFlow<String> = _streamingReply.asStateFlow()

    private val _latestReply = MutableStateFlow("Namaste! Main Maya hoon. Bolo, aaj main aapki kya madad karoon?")
    val latestReply: StateFlow<String> = _latestReply.asStateFlow()

    private val _latestTranscript = MutableStateFlow("")
    val latestTranscript: StateFlow<String> = _latestTranscript.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _telemetry = MutableStateFlow(deviceControl.getTelemetry())
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val _pendingChatImageUri = MutableStateFlow<Uri?>(null)
    val pendingChatImageUri: StateFlow<Uri?> = _pendingChatImageUri.asStateFlow()

    private val _visionImageUri = MutableStateFlow<Uri?>(null)
    val visionImageUri: StateFlow<Uri?> = _visionImageUri.asStateFlow()

    private val _visionUiState = MutableStateFlow<VisionUiState>(VisionUiState.Empty)
    val visionUiState: StateFlow<VisionUiState> = _visionUiState.asStateFlow()

    init {
        viewModelScope.launch {
            voiceEngine.isListening.collect { listening ->
                if (listening) {
                    _coreState.value = MayaCoreState.LISTENING
                } else if (_coreState.value == MayaCoreState.LISTENING) {
                    _coreState.value = MayaCoreState.IDLE
                }
            }
        }
        viewModelScope.launch {
            voiceEngine.isSpeaking.collect { speaking ->
                if (speaking) {
                    _coreState.value = MayaCoreState.SPEAKING
                } else if (_coreState.value == MayaCoreState.SPEAKING) {
                    _coreState.value = MayaCoreState.IDLE
                }
            }
        }
    }

    fun refreshTelemetry() {
        _telemetry.value = deviceControl.getTelemetry()
    }

    fun dismissBanner() {
        _statusBanner.value = null
        if (_coreState.value == MayaCoreState.ERROR) {
            _coreState.value = MayaCoreState.IDLE
        }
    }

    private fun scheduleLiveRelisten(delayMs: Long = 450L) {
        liveRelistenJob?.cancel()
        liveRelistenJob = viewModelScope.launch {
            delay(delayMs)
            if (_isLiveTalkActive.value && !_coreState.value.let { it == MayaCoreState.THINKING || it == MayaCoreState.SPEAKING }) {
                startVoiceListening()
            }
        }
    }

    fun startLiveTalk(withGreeting: Boolean = true) {
        liveRelistenJob?.cancel()
        _statusBanner.value = null
        _isLiveTalkActive.value = true
        _liveTalkTurns.value = 0
        MayaWakeService.pause(getApplication())
        voiceEngine.playWakeChime()
        if (withGreeting) {
            val greeting = when (settings.value.language) {
                MayaLanguage.HINDI -> "जी, बोलो, मैं सुन रही हूँ!"
                MayaLanguage.ENGLISH -> "Hi! I'm listening, go ahead."
                MayaLanguage.HINGLISH -> "Ji bolo, main sun rahi hoon!"
            }
            _latestReply.value = greeting
            speakText(greeting)
        } else {
            startVoiceListening()
        }
    }

    fun stopLiveTalk() {
        liveRelistenJob?.cancel()
        _isLiveTalkActive.value = false
        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()
        _coreState.value = MayaCoreState.IDLE
        if (settings.value.wakeWordEnabled) {
            MayaWakeService.resume(getApplication())
        }
    }

    fun toggleLiveTalk() {
        if (_isLiveTalkActive.value) stopLiveTalk() else startLiveTalk(withGreeting = true)
    }

    fun handleWakeTrigger() {
        startLiveTalk(withGreeting = true)
    }

    fun startVoiceListening() {
        _statusBanner.value = null
        MayaWakeService.pause(getApplication())
        val locale = settings.value.language.speechLocale
        voiceEngine.startListening(localeTag = locale)
    }

    fun stopVoiceListening() {
        liveRelistenJob?.cancel()
        voiceEngine.stopListening()
    }

    fun stopSpeaking() {
        liveRelistenJob?.cancel()
        voiceEngine.stopSpeaking()
    }

    fun speakText(text: String) {
        val current = settings.value
        val preferFemale = current.voicePreset != MayaVoicePreset.CRISP_PRO
        voiceEngine.speak(
            text = text,
            localeTag = current.language.speechLocale,
            speechRate = current.speechRate,
            pitch = current.speechPitch,
            preferFemale = preferFemale
        )
    }

    fun setPendingChatImage(uri: Uri?) {
        _pendingChatImageUri.value = uri
    }

    fun sendMessage(
        rawText: String,
        attachedImageUri: Uri? = _pendingChatImageUri.value,
        fromVoice: Boolean = false,
        isLiveTurn: Boolean = false
    ) {
        val text = rawText.trim()
        if (text.isEmpty() && attachedImageUri == null) return
        if (isLiveTurn) {
            _liveTalkTurns.value += 1
        }

        _pendingChatImageUri.value = null
        _statusBanner.value = null
        _latestTranscript.value = text.ifEmpty { "Image attached" }
        _streamingReply.value = ""
        _coreState.value = MayaCoreState.THINKING

        viewModelScope.launch {
            val currentSettings = settings.value
            if (currentSettings.customApiKey.isBlank() && !com.example.core.isFirebaseConfigured(getApplication())) {
                _streamingReply.value = ""
                _coreState.value = MayaCoreState.ERROR
                _statusBanner.value = "Open Memory → Engine Config and paste your Gemini API key to activate Maya."
                return@launch
            }
            try {
                val bitmap: Bitmap? = if (attachedImageUri != null) {
                    withContext(Dispatchers.IO) {
                        ImageUtils.decodeScaledBitmap(getApplication(), attachedImageUri, maxDimension = 1024)
                    }
                } else {
                    null
                }

                val freshTelemetry = deviceControl.getTelemetry()
                _telemetry.value = freshTelemetry

                repository.saveMessage(
                    ChatMessageEntity(
                        role = "user",
                        content = text.ifEmpty { "Analyze this image." },
                        imageUri = attachedImageUri?.toString()
                    )
                )

                val currentSettings = settings.value
                val parsed = repository.askMayaStreaming(
                    userText = text.ifEmpty { "Analyze this image and explain clearly." },
                    attachedImage = bitmap,
                    settings = currentSettings,
                    telemetry = freshTelemetry,
                    onPartialDisplay = { partial ->
                        _streamingReply.value = partial
                        _latestReply.value = partial
                    }
                )

                val finalReply = parsed.displayText.ifBlank {
                    "Sorry, I received an empty response. Please try again."
                }
                _streamingReply.value = ""
                _latestReply.value = finalReply

                val action = parsed.action
                var autoExecuted = false
                if (action != null) {
                    _coreState.value = MayaCoreState.EXECUTING
                    when (action.type) {
                        "SAVE_MEMORY" -> {
                            repository.addMemory("Fact", action.payload.ifBlank { text })
                            autoExecuted = true
                            _statusBanner.value = "Memory saved: ${action.payload}"
                        }
                        "ADD_TASK" -> {
                            repository.addTask(action.payload.ifBlank { action.label })
                            autoExecuted = true
                            _statusBanner.value = "Task added: ${action.payload}"
                        }
                        "FLASHLIGHT_ON", "FLASHLIGHT_OFF", "CHECK_BATTERY", "CHECK_NETWORK" -> {
                            val result = deviceControl.executeAction(action)
                            autoExecuted = result.success
                            _statusBanner.value = result.message
                        }
                        else -> {
                            // Launch intents automatically when triggered by voice, or offer card tap when typed
                            if (fromVoice) {
                                val result = deviceControl.executeAction(action)
                                autoExecuted = result.success
                                _statusBanner.value = result.message
                            }
                        }
                    }
                }

                repository.saveMessage(
                    ChatMessageEntity(
                        role = "model",
                        content = finalReply,
                        actionType = action?.type,
                        actionLabel = action?.label,
                        actionPayload = action?.payload,
                        actionExecuted = autoExecuted
                    )
                )

                if (isLiveTurn || (currentSettings.autoSpeak && (fromVoice || action != null || attachedImageUri == null))) {
                    speakText(finalReply)
                } else {
                    _coreState.value = MayaCoreState.IDLE
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Maya AI timed out", e)
                _streamingReply.value = ""
                _coreState.value = MayaCoreState.ERROR
                _statusBanner.value = "Maya timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Maya AI call failed", e)
                _streamingReply.value = ""
                _coreState.value = MayaCoreState.ERROR
                _statusBanner.value = e.localizedMessage ?: "Failed to reach Maya AI engine."
            }
        }
    }

    fun executeMessageAction(message: ChatMessageEntity) {
        val type = message.actionType ?: return
        val label = message.actionLabel ?: type
        val payload = message.actionPayload.orEmpty()
        viewModelScope.launch {
            val action = MayaAction(type = type, label = label, payload = payload)
            when (type) {
                "SAVE_MEMORY" -> {
                    repository.addMemory("Fact", payload)
                    repository.markActionExecuted(message.id, true)
                    _statusBanner.value = "Saved to Memory Core"
                }
                "ADD_TASK" -> {
                    repository.addTask(payload)
                    repository.markActionExecuted(message.id, true)
                    _statusBanner.value = "Added to Active Tasks"
                }
                else -> {
                    val result = deviceControl.executeAction(action)
                    repository.markActionExecuted(message.id, result.success)
                    _statusBanner.value = result.message
                }
            }
        }
    }

    fun clearChat() {
        viewModelScope.launch {
            repository.clearChat()
            _latestReply.value = "Chat history cleared. Ready for your next command!"
            _latestTranscript.value = ""
        }
    }

    // Vision Scanner
    fun selectVisionImage(uri: Uri?) {
        _visionImageUri.value = uri
        _visionUiState.value = VisionUiState.Empty
    }

    fun analyzeVisionImage(prompt: String) {
        val uri = _visionImageUri.value ?: return
        _visionUiState.value = VisionUiState.Scanning
        _coreState.value = MayaCoreState.THINKING

        viewModelScope.launch {
            if (settings.value.customApiKey.isBlank() && !com.example.core.isFirebaseConfigured(getApplication())) {
                _visionUiState.value = VisionUiState.Error(
                    "Open Memory → Engine Config and paste your Gemini API key to use Maya Vision."
                )
                _coreState.value = MayaCoreState.ERROR
                return@launch
            }
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    ImageUtils.decodeScaledBitmap(getApplication(), uri, maxDimension = 1024)
                }
                if (bitmap == null) {
                    _visionUiState.value = VisionUiState.Error("Could not read selected image.")
                    _coreState.value = MayaCoreState.ERROR
                    return@launch
                }

                val freshTelemetry = deviceControl.getTelemetry()
                _telemetry.value = freshTelemetry

                val result = repository.analyzeVisionStreaming(
                    bitmap = bitmap,
                    prompt = prompt,
                    settings = settings.value,
                    telemetry = freshTelemetry,
                    onPartialText = { partial ->
                        _visionUiState.value = VisionUiState.Streaming(partial)
                    }
                )

                if (result.isNotBlank()) {
                    _visionUiState.value = VisionUiState.Success(result)
                    _latestReply.value = result
                    _coreState.value = MayaCoreState.IDLE
                } else {
                    _visionUiState.value = VisionUiState.Error("Vision engine returned an empty result.")
                    _coreState.value = MayaCoreState.ERROR
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Vision scan timed out", e)
                _visionUiState.value = VisionUiState.Error("Vision scan timed out. Please try again.")
                _coreState.value = MayaCoreState.ERROR
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Vision scan failed", e)
                _visionUiState.value = VisionUiState.Error(e.localizedMessage ?: "Vision analysis failed.")
                _coreState.value = MayaCoreState.ERROR
            }
        }
    }

    fun saveVisionResultToMemory(text: String) {
        val summary = text.take(240).trim()
        if (summary.isEmpty()) return
        viewModelScope.launch {
            repository.addMemory("Vision", summary)
            _statusBanner.value = "Vision insight saved to Memory Core"
        }
    }

    // Memory & Tasks
    fun addMemory(category: String, content: String) {
        if (content.isBlank()) return
        viewModelScope.launch {
            repository.addMemory(category, content)
            _statusBanner.value = "Memory stored"
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch { repository.deleteMemory(id) }
    }

    fun addTask(title: String, detail: String = "") {
        if (title.isBlank()) return
        viewModelScope.launch {
            repository.addTask(title, detail)
            _statusBanner.value = "Task created"
        }
    }

    fun toggleTask(task: TaskEntity) {
        viewModelScope.launch { repository.toggleTaskDone(task.id, !task.isDone) }
    }

    fun deleteTask(id: Long) {
        viewModelScope.launch { repository.deleteTask(id) }
    }

    // Settings
    fun setLanguage(language: MayaLanguage) {
        viewModelScope.launch { preferences.setLanguage(language) }
    }

    fun setPersona(persona: MayaPersona) {
        viewModelScope.launch { preferences.setPersona(persona) }
    }

    fun setAutoSpeak(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoSpeak(enabled) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { preferences.setSpeechRate(rate) }
    }

    fun setSpeechPitch(pitch: Float) {
        viewModelScope.launch { preferences.setSpeechPitch(pitch) }
    }

    fun setVoicePreset(preset: MayaVoicePreset) {
        viewModelScope.launch {
            preferences.setVoicePreset(preset)
            val sample = when (settings.value.language) {
                MayaLanguage.HINDI -> "नमस्ते! मेरी आवाज़ अब ${preset.displayName} मोड में है।"
                MayaLanguage.ENGLISH -> "Hi! My voice is now set to ${preset.displayName}."
                MayaLanguage.HINGLISH -> "Namaste! Meri aawaaz ab ${preset.displayName} mode mein hai."
            }
            voiceEngine.speak(
                text = sample,
                localeTag = settings.value.language.speechLocale,
                speechRate = preset.defaultRate,
                pitch = preset.defaultPitch,
                preferFemale = preset != MayaVoicePreset.CRISP_PRO
            )
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setWakeWordEnabled(enabled)
            if (enabled) {
                MayaWakeService.start(getApplication())
                _statusBanner.value = "Wake Word ON: Say \"Maya\" anytime to activate"
            } else {
                MayaWakeService.stop(getApplication())
                _statusBanner.value = "Background Wake Word turned OFF"
            }
        }
    }

    fun setCustomApiKey(apiKey: String) {
        viewModelScope.launch {
            preferences.setCustomApiKey(apiKey)
            _statusBanner.value = if (apiKey.isBlank()) {
                "Cleared personal API key (using Firebase AI)"
            } else {
                "Personal Gemini API key saved on device"
            }
            if (_coreState.value == MayaCoreState.ERROR) {
                _coreState.value = MayaCoreState.IDLE
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceEngine.release()
    }
}
