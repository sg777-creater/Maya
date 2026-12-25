package com.example.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

private const val TAG = "MayaWakeService"
private const val CHANNEL_ID = "maya_wake_channel"
private const val ALERT_CHANNEL_ID = "maya_wake_alert_channel"
private const val NOTIFICATION_ID = 7001
private const val WAKE_ALERT_NOTIFICATION_ID = 7002

class MayaWakeService : Service() {

    private var speechRecognizer: SpeechRecognizer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isServiceActive = false
    private var isPausedForActiveChat = false
    private var lastTriggerTimeMs = 0L

    companion object {
        const val ACTION_START = "com.example.action.START_WAKE"
        const val ACTION_STOP = "com.example.action.STOP_WAKE"
        const val ACTION_PAUSE = "com.example.action.PAUSE_WAKE"
        const val ACTION_RESUME = "com.example.action.RESUME_WAKE"
        const val EXTRA_WAKE_TRIGGER = "extra_maya_wake_trigger"

        private val WAKE_PATTERNS = listOf(
            "maya", "maaya", "mya", "maiya", "meya", "माया", "माइया", "माय"
        )

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, MayaWakeService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MayaWakeService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun pause(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, MayaWakeService::class.java).apply {
                action = ACTION_PAUSE
            }
            context.startService(intent)
        }

        fun resume(context: Context) {
            if (!isRunning) return
            val intent = Intent(context, MayaWakeService::class.java).apply {
                action = ACTION_RESUME
            }
            context.startService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        acquirePartialWakeLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                isServiceActive = false
                isRunning = false
                stopRecognizer()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                isPausedForActiveChat = true
                stopRecognizer()
                return START_STICKY
            }
            ACTION_RESUME -> {
                isPausedForActiveChat = false
                if (isServiceActive) {
                    scheduleNextListen(delayMs = 600L)
                }
                return START_STICKY
            }
            else -> {
                isServiceActive = true
                isRunning = true
                isPausedForActiveChat = false
                startAsForeground()
                scheduleNextListen(delayMs = 300L)
                return START_STICKY
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAsForeground() {
        val notification = buildPersistentNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Maya Wake Word Engine",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Listens in background for the word \"Maya\""
                    setShowBadge(false)
                }
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    ALERT_CHANNEL_ID,
                    "Maya Wake Activation",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Wakes Maya when you say \"Maya\""
                }
            )
        }
    }

    private fun buildPersistentNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MayaWakeService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Maya OS v7 Listening")
            .setContentText("Say \"Maya\" anytime to wake & live talk")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun acquirePartialWakeLock() {
        try {
            val pm = getSystemService(PowerManager::class.java)
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "MayaAI::WakeWordCpuLock"
            ).apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L) // Keep CPU alive up to 6h window per start
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not acquire partial wake lock", e)
        }
    }

    private fun scheduleNextListen(delayMs: Long) {
        mainHandler.removeCallbacks(restartRunnable)
        if (!isServiceActive || isPausedForActiveChat) return
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    private val restartRunnable = Runnable {
        if (isServiceActive && !isPausedForActiveChat) {
            beginWakeListenCycle()
        }
    }

    private fun beginWakeListenCycle() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Log.e(TAG, "SpeechRecognizer unavailable for wake word")
            return
        }
        try {
            stopRecognizer()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) = Unit
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() = Unit

                    override fun onError(error: Int) {
                        val backoff = when (error) {
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1400L
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                                isServiceActive = false
                                isRunning = false
                                stopSelf()
                                return
                            }
                            else -> 550L
                        }
                        scheduleNextListen(backoff)
                    }

                    override fun onResults(results: Bundle?) {
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        if (matches.any { containsWakeWord(it) }) {
                            onWakeWordDetected()
                        } else {
                            scheduleNextListen(350L)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        if (matches.any { containsWakeWord(it) }) {
                            onWakeWordDetected()
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Wake listen cycle error", e)
            scheduleNextListen(1200L)
        }
    }

    private fun containsWakeWord(transcript: String): Boolean {
        val normalized = transcript.lowercase().trim()
        return WAKE_PATTERNS.any { word ->
            normalized == word ||
                normalized.contains(" $word") ||
                normalized.contains("$word ") ||
                normalized.startsWith(word)
        }
    }

    private fun onWakeWordDetected() {
        val now = System.currentTimeMillis()
        if (now - lastTriggerTimeMs < 3500L) return
        lastTriggerTimeMs = now

        stopRecognizer()
        isPausedForActiveChat = true

        // Play soft sweet activation chime
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 65)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 180)
            mainHandler.postDelayed({ tg.release() }, 280)
        } catch (_: Exception) {
        }

        // Briefly wake screen if device is locked or screen is off
        try {
            val pm = getSystemService(PowerManager::class.java)
            @Suppress("DEPRECATION")
            val screenLock = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "MayaAI::WakeScreen"
            )
            screenLock.acquire(4000L)
        } catch (_: Exception) {
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
            )
            putExtra(EXTRA_WAKE_TRIGGER, true)
        }

        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            2,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Post full-screen intent notification for Android 10+ background / lockscreen wake
        val alertNotification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Maya Activated")
            .setContentText("Listening to you…")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .build()

        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(WAKE_ALERT_NOTIFICATION_ID, alertNotification)
        mainHandler.postDelayed({ nm.cancel(WAKE_ALERT_NOTIFICATION_ID) }, 4000L)

        try {
            startActivity(launchIntent)
        } catch (e: Exception) {
            Log.w(TAG, "Direct launch blocked by OS; relying on full-screen intent", e)
        }
    }

    private fun stopRecognizer() {
        mainHandler.removeCallbacks(restartRunnable)
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    override fun onDestroy() {
        isServiceActive = false
        isRunning = false
        stopRecognizer()
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        super.onDestroy()
    }
}
