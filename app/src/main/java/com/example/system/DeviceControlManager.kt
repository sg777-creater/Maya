package com.example.system

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import com.example.data.ai.DeviceTelemetry
import com.example.data.ai.MayaAction

private const val TAG = "DeviceControlManager"

data class ActionExecutionResult(
    val success: Boolean,
    val message: String
)

class DeviceControlManager(private val context: Context) {

    private var torchEnabled: Boolean = false

    fun getTelemetry(): DeviceTelemetry {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        return DeviceTelemetry(
            batteryPercent = percent,
            isCharging = isCharging,
            networkStatus = getNetworkStatus(),
            hasFlashlight = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
        )
    }

    private fun getNetworkStatus(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "Unknown"
        val network = cm.activeNetwork ?: return "Offline"
        val caps = cm.getNetworkCapabilities(network) ?: return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Connected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }
    }

    fun executeAction(action: MayaAction): ActionExecutionResult {
        return try {
            when (action.type) {
                "OPEN_APP" -> openApp(action.payload)
                "OPEN_URL" -> openUrl(action.payload)
                "SET_ALARM" -> setAlarm(action.payload)
                "SET_TIMER" -> setTimer(action.payload)
                "DIAL_NUMBER" -> dialNumber(action.payload)
                "SEND_SMS" -> sendSms(action.payload)
                "FLASHLIGHT_ON" -> setFlashlight(true)
                "FLASHLIGHT_OFF" -> setFlashlight(false)
                "CHECK_BATTERY" -> {
                    val t = getTelemetry()
                    ActionExecutionResult(
                        true,
                        "Battery ${t.batteryPercent}%${if (t.isCharging) " (Charging)" else ""}"
                    )
                }
                "CHECK_NETWORK" -> {
                    ActionExecutionResult(true, "Network: ${getNetworkStatus()}")
                }
                else -> ActionExecutionResult(false, "Unsupported action: ${action.type}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed executing action ${action.type}", e)
            ActionExecutionResult(false, e.localizedMessage ?: "Could not run ${action.label}")
        }
    }

    private fun openApp(rawApp: String): ActionExecutionResult {
        val app = rawApp.trim().lowercase()
        val pm = context.packageManager

        val packageMap = mapOf(
            "youtube" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "maps" to "com.google.android.apps.maps",
            "chrome" to "com.android.chrome",
            "gmail" to "com.google.android.gm",
            "spotify" to "com.spotify.music"
        )

        val specialIntent = when (app) {
            "settings" -> Intent(Settings.ACTION_SETTINGS)
            "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            "clock" -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
            "calculator" -> Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_APP_CALCULATOR)
            }
            else -> packageMap[app]?.let { pkg -> pm.getLaunchIntentForPackage(pkg) }
        }

        if (specialIntent != null) {
            specialIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return if (specialIntent.resolveActivity(pm) != null) {
                context.startActivity(specialIntent)
                ActionExecutionResult(true, "Opening ${rawApp.replaceFirstChar { it.uppercase() }}")
            } else {
                fallbackWebForApp(app)
            }
        }
        return fallbackWebForApp(app)
    }

    private fun fallbackWebForApp(app: String): ActionExecutionResult {
        val url = when (app) {
            "youtube" -> "https://www.youtube.com"
            "maps" -> "https://maps.google.com"
            "gmail" -> "https://mail.google.com"
            "spotify" -> "https://open.spotify.com"
            else -> null
        }
        return if (url != null) {
            openUrl(url)
        } else {
            ActionExecutionResult(false, "$app is not installed on this device.")
        }
    }

    private fun openUrl(rawUrl: String): ActionExecutionResult {
        val url = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
            rawUrl
        } else {
            "https://$rawUrl"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return ActionExecutionResult(true, "Opened $url")
    }

    private fun setAlarm(payload: String): ActionExecutionResult {
        val parts = payload.split("|")
        val timeParts = parts.getOrNull(0)?.trim()?.split(":") ?: emptyList()
        val hour = timeParts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 7
        val minute = timeParts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
        val label = parts.getOrNull(1)?.trim().takeUnless { it.isNullOrEmpty() } ?: "Maya Alarm"

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            val formatted = String.format("%02d:%02d", hour, minute)
            ActionExecutionResult(true, "Alarm set for $formatted ($label)")
        } else {
            ActionExecutionResult(false, "No Clock app available to set alarms.")
        }
    }

    private fun setTimer(payload: String): ActionExecutionResult {
        val parts = payload.split("|")
        val seconds = parts.getOrNull(0)?.trim()?.toIntOrNull()?.coerceAtLeast(1) ?: 60
        val label = parts.getOrNull(1)?.trim().takeUnless { it.isNullOrEmpty() } ?: "Maya Timer"

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            ActionExecutionResult(true, "Timer set for ${seconds}s ($label)")
        } else {
            ActionExecutionResult(false, "No Clock app available to set timers.")
        }
    }

    private fun dialNumber(rawNumber: String): ActionExecutionResult {
        val digits = rawNumber.filter { it.isDigit() || it == '+' }
        if (digits.isBlank()) {
            return ActionExecutionResult(false, "No phone number provided.")
        }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$digits")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return ActionExecutionResult(true, "Opening dialer for $digits")
    }

    private fun sendSms(payload: String): ActionExecutionResult {
        val parts = payload.split("|", limit = 2)
        val number = parts.getOrNull(0)?.filter { it.isDigit() || it == '+' }.orEmpty()
        val message = parts.getOrNull(1)?.trim().orEmpty()
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply {
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return ActionExecutionResult(true, "Drafted message to ${number.ifEmpty { "contact" }}")
    }

    private fun setFlashlight(enable: Boolean): ActionExecutionResult {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return ActionExecutionResult(false, "Camera hardware unavailable.")
        val torchCameraId = cameraManager.cameraIdList.firstOrNull { id ->
            val chars = cameraManager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: return ActionExecutionResult(false, "No flashlight available on this device.")

        cameraManager.setTorchMode(torchCameraId, enable)
        torchEnabled = enable
        return ActionExecutionResult(true, if (enable) "Flashlight turned ON" else "Flashlight turned OFF")
    }
}
