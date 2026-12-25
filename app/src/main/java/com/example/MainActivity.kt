package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.configureAppCheck
import com.example.data.preferences.MayaLanguage
import com.example.system.MayaWakeService
import com.example.ui.components.MayaFloatingBottomNav
import com.example.ui.components.MayaStatusBanner
import com.example.ui.components.MayaTab
import com.example.ui.components.MayaTopHudBar
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.CoreScreen
import com.example.ui.screens.MemoryScreen
import com.example.ui.screens.VisionScreen
import com.example.ui.theme.MayaTheme
import com.example.viewmodel.MayaCoreState
import com.example.viewmodel.MayaViewModel

class MainActivity : ComponentActivity() {
    private var wakeTriggerCounter = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI, ViewModels, or Firebase operations.
        configureAppCheck(this, intent)

        configureLockScreenWake()
        enableEdgeToEdge()

        if (intent?.getBooleanExtra(MayaWakeService.EXTRA_WAKE_TRIGGER, false) == true) {
            wakeTriggerCounter.intValue += 1
        }

        setContent {
            MayaTheme {
                MayaAppShell(wakeTriggerCount = wakeTriggerCounter.intValue)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(MayaWakeService.EXTRA_WAKE_TRIGGER, false)) {
            configureLockScreenWake()
            wakeTriggerCounter.intValue += 1
        }
    }

    private fun configureLockScreenWake() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
    }
}

@Composable
private fun MayaAppShell(
    wakeTriggerCount: Int,
    viewModel: MayaViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val coreState by viewModel.coreState.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val isLiveTalkActive by viewModel.isLiveTalkActive.collectAsStateWithLifecycle()
    val liveTalkTurns by viewModel.liveTalkTurns.collectAsStateWithLifecycle()
    val selectedVoiceLabel by viewModel.selectedVoiceLabel.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val latestTranscript by viewModel.latestTranscript.collectAsStateWithLifecycle()
    val latestReply by viewModel.latestReply.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val rmsLevel by viewModel.rmsLevel.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val pendingChatImageUri by viewModel.pendingChatImageUri.collectAsStateWithLifecycle()
    val visionImageUri by viewModel.visionImageUri.collectAsStateWithLifecycle()
    val visionUiState by viewModel.visionUiState.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MayaTab.CORE) }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    var pendingWakeEnable by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        if (pendingWakeEnable) {
            pendingWakeEnable = false
            viewModel.setWakeWordEnabled(true)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            if (pendingWakeEnable) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    pendingWakeEnable = false
                    viewModel.setWakeWordEnabled(true)
                }
            } else {
                viewModel.startVoiceListening()
            }
        } else {
            pendingWakeEnable = false
        }
    }

    // Automatically activate Live Talk when woken up by saying "Maya"
    LaunchedEffect(wakeTriggerCount) {
        if (wakeTriggerCount > 0) {
            currentTab = MayaTab.CORE
            if (hasMicPermission) {
                viewModel.handleWakeTrigger()
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    DisposableEffect(lifecycleOwner, settings.wakeWordEnabled, isLiveTalkActive) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.refreshTelemetry()
                    hasMicPermission = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (isLiveTalkActive || isListening) {
                        MayaWakeService.pause(context)
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    // Hand microphone back to background "Maya" wake service when user leaves app
                    if (settings.wakeWordEnabled && hasMicPermission && !isLiveTalkActive) {
                        MayaWakeService.resume(context)
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Return to Core tab on back press from secondary tabs
    BackHandler(enabled = currentTab != MayaTab.CORE) {
        currentTab = MayaTab.CORE
    }

    val onTriggerVoice: () -> Unit = {
        when {
            isLiveTalkActive -> viewModel.stopLiveTalk()
            isListening -> viewModel.stopVoiceListening()
            isSpeaking -> viewModel.stopSpeaking()
            hasMicPermission -> viewModel.startVoiceListening()
            else -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val onToggleLiveTalk: () -> Unit = {
        if (isLiveTalkActive) {
            viewModel.stopLiveTalk()
        } else if (hasMicPermission) {
            viewModel.startLiveTalk(withGreeting = true)
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val onToggleWakeWord: (Boolean) -> Unit = { enable ->
        if (!enable) {
            viewModel.setWakeWordEnabled(false)
        } else if (!hasMicPermission) {
            pendingWakeEnable = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingWakeEnable = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.setWakeWordEnabled(true)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            MayaTopHudBar(
                coreState = coreState,
                language = settings.language,
                autoSpeak = settings.autoSpeak,
                onCycleLanguage = {
                    val entries = MayaLanguage.entries
                    val next = entries[(entries.indexOf(settings.language) + 1) % entries.size]
                    viewModel.setLanguage(next)
                },
                onToggleAutoSpeak = { viewModel.setAutoSpeak(!settings.autoSpeak) }
            )

            MayaStatusBanner(
                message = statusBanner,
                isError = coreState == MayaCoreState.ERROR,
                onDismiss = viewModel::dismissBanner
            )

            Crossfade(
                targetState = currentTab,
                animationSpec = tween(durationMillis = 220),
                label = "tab_crossfade",
                modifier = Modifier.weight(1f)
            ) { tab ->
                when (tab) {
                    MayaTab.CORE -> CoreScreen(
                        coreState = coreState,
                        isListening = isListening,
                        isSpeaking = isSpeaking,
                        isLiveTalkActive = isLiveTalkActive,
                        liveTalkTurns = liveTalkTurns,
                        wakeWordEnabled = settings.wakeWordEnabled,
                        hasMicPermission = hasMicPermission,
                        rmsLevel = rmsLevel,
                        partialTranscript = partialTranscript,
                        latestTranscript = latestTranscript,
                        latestReply = latestReply,
                        streamingReply = streamingReply,
                        memoryCount = memories.size,
                        pendingTaskCount = tasks.count { !it.isDone },
                        telemetry = telemetry,
                        onOrbClick = onTriggerVoice,
                        onToggleLiveTalk = onToggleLiveTalk,
                        onToggleWakeWord = onToggleWakeWord,
                        onRequestMicPermission = {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onStopSpeaking = viewModel::stopSpeaking,
                        onSpeakLatest = { viewModel.speakText(latestReply) },
                        onQuickCommand = { cmd ->
                            viewModel.sendMessage(cmd, fromVoice = false)
                        },
                        onNavigateTab = { currentTab = it }
                    )

                    MayaTab.CHAT -> ChatScreen(
                        messages = messages,
                        streamingReply = streamingReply,
                        coreState = coreState,
                        pendingImageUri = pendingChatImageUri,
                        isListening = isListening,
                        onSelectImage = viewModel::setPendingChatImage,
                        onSendMessage = { text -> viewModel.sendMessage(text) },
                        onMicClick = onTriggerVoice,
                        onSpeakMessage = viewModel::speakText,
                        onExecuteAction = viewModel::executeMessageAction,
                        onClearChat = viewModel::clearChat
                    )

                    MayaTab.VISION -> VisionScreen(
                        imageUri = visionImageUri,
                        visionUiState = visionUiState,
                        onSelectImage = viewModel::selectVisionImage,
                        onAnalyze = viewModel::analyzeVisionImage,
                        onSpeakResult = viewModel::speakText,
                        onSaveToMemory = viewModel::saveVisionResultToMemory
                    )

                    MayaTab.MEMORY -> MemoryScreen(
                        memories = memories,
                        tasks = tasks,
                        settings = settings,
                        selectedVoiceLabel = selectedVoiceLabel,
                        telemetry = telemetry,
                        onAddMemory = viewModel::addMemory,
                        onDeleteMemory = viewModel::deleteMemory,
                        onAddTask = viewModel::addTask,
                        onToggleTask = viewModel::toggleTask,
                        onDeleteTask = viewModel::deleteTask,
                        onSetLanguage = viewModel::setLanguage,
                        onSetPersona = viewModel::setPersona,
                        onSetVoicePreset = viewModel::setVoicePreset,
                        onSetWakeWordEnabled = onToggleWakeWord,
                        onSetAutoSpeak = viewModel::setAutoSpeak,
                        onSetSpeechRate = viewModel::setSpeechRate,
                        onSetSpeechPitch = viewModel::setSpeechPitch,
                        onSetCustomApiKey = viewModel::setCustomApiKey
                    )
                }
            }
        }

        MayaFloatingBottomNav(
            currentTab = currentTab,
            onSelectTab = { currentTab = it },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}
