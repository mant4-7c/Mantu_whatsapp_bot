package com.example.engine

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import com.example.data.model.DeviceTelemetry
import com.example.data.model.SystemStatusSnapshot
import com.example.service.WhatsAppBotListenerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

class DeviceControlExecutor(private val context: Context) {

    @Volatile
    private var torchCurrentlyOn: Boolean = false

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun readTelemetry(): DeviceTelemetry {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f

        val networkSummary = readNetworkSummary()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val ringerModeLabel = when (audioManager?.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "Silent"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
            else -> "Normal"
        }
        val mediaVol = if (audioManager != null) {
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            ((cur * 100f) / max).toInt()
        } else 0

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val availRamMb = memInfo.availMem / (1024L * 1024L)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeStorageGb = (stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)).toFloat()

        val torchAvailable = findTorchCameraId() != null

        return DeviceTelemetry(
            batteryPercent = batteryPct,
            isCharging = isCharging,
            batteryTempC = tempC,
            networkSummary = networkSummary,
            ringerModeLabel = ringerModeLabel,
            mediaVolumePercent = mediaVol,
            availableRamMb = availRamMb,
            totalRamMb = totalRamMb,
            freeStorageGb = freeStorageGb,
            torchAvailable = torchAvailable,
            torchActive = torchCurrentlyOn,
            deviceModel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        )
    }

    fun formatTelemetryReport(t: DeviceTelemetry = readTelemetry()): String {
        val chargeTag = if (t.isCharging) "Charging" else "On Battery"
        val tempFormatted = String.format(Locale.US, "%.1f°C", t.batteryTempC)
        val storageFormatted = String.format(Locale.US, "%.1f GB", t.freeStorageGb)
        return buildString {
            append("Battery: ${t.batteryPercent}% ($chargeTag, $tempFormatted)\n")
            append("Network: ${t.networkSummary}\n")
            append("Audio: ${t.ringerModeLabel} (Media ${t.mediaVolumePercent}%)\n")
            append("RAM: ${t.availableRamMb}/${t.totalRamMb} MB free | Storage: $storageFormatted free")
        }
    }

    fun executeTorch(defaultMode: String, argument: String): Result<String> {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return Result.failure(IllegalStateException("CameraManager unavailable"))
        val cameraId = findTorchCameraId()
            ?: return Result.failure(IllegalStateException("No camera flashlight hardware found on this device"))

        val requested = argument.trim().lowercase(Locale.US).ifBlank {
            defaultMode.trim().lowercase(Locale.US)
        }
        val targetState = when {
            requested.startsWith("on") || requested == "1" || requested == "true" -> true
            requested.startsWith("off") || requested == "0" || requested == "false" -> false
            else -> !torchCurrentlyOn
        }

        return try {
            cameraManager.setTorchMode(cameraId, targetState)
            torchCurrentlyOn = targetState
            Result.success(if (targetState) "Torch ON" else "Torch OFF")
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Torch control failed: ${e.message ?: "hardware busy"}"))
        }
    }

    fun executeAudio(defaultConfig: String, argument: String): Result<String> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return Result.failure(IllegalStateException("AudioManager unavailable"))
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

        val token = argument.trim().lowercase(Locale.US).ifBlank {
            defaultConfig.trim().lowercase(Locale.US)
        }

        return try {
            val numericPercent = token.toIntOrNull()
            when {
                numericPercent != null -> {
                    val pct = numericPercent.coerceIn(0, 100)
                    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    val target = ((pct / 100f) * max).toInt()
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                    Result.success("Media volume set to $pct%")
                }
                token.contains("silent") -> {
                    if (notificationManager?.isNotificationPolicyAccessGranted == true) {
                        audioManager.ringerMode = AudioManager.RINGER_MODE_SILENT
                        Result.success("Ringer switched to SILENT")
                    } else {
                        Result.failure(IllegalStateException("Grant Do Not Disturb access in Settings to set Silent mode"))
                    }
                }
                token.contains("vibrate") -> {
                    if (notificationManager?.isNotificationPolicyAccessGranted == true) {
                        audioManager.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                        Result.success("Ringer switched to VIBRATE")
                    } else {
                        Result.failure(IllegalStateException("Grant Do Not Disturb access in Settings to switch Ringer mode"))
                    }
                }
                token.contains("normal") -> {
                    if (notificationManager?.isNotificationPolicyAccessGranted == true) {
                        audioManager.ringerMode = AudioManager.RINGER_MODE_NORMAL
                        Result.success("Ringer switched to NORMAL")
                    } else {
                        Result.failure(IllegalStateException("Grant Do Not Disturb access in Settings to switch Ringer mode"))
                    }
                }
                token.contains("mute") -> {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                    Result.success("Media volume muted (0%)")
                }
                token.contains("max") -> {
                    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0)
                    Result.success("Media volume set to MAX (100%)")
                }
                else -> {
                    // RING_FINDER: plays an unmistakable alert beep via ToneGenerator
                    val tone = ToneGenerator(AudioManager.STREAM_ALARM, 90)
                    tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900)
                    Result.success("Finder alert tone played")
                }
            }
        } catch (e: SecurityException) {
            Result.failure(IllegalStateException("DND permission required for ringer mode changes"))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Audio control error: ${e.message ?: "unknown"}"))
        }
    }

    @Suppress("DEPRECATION")
    fun executeVibrate(defaultPattern: String, argument: String): Result<String> {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator == null || !vibrator.hasVibrator()) {
            return Result.failure(IllegalStateException("No vibration motor detected on device"))
        }

        val mode = argument.trim().lowercase(Locale.US).ifBlank {
            defaultPattern.trim().lowercase(Locale.US)
        }
        val timings = when {
            mode.contains("long") -> longArrayOf(0, 900)
            mode.contains("pulse") -> longArrayOf(0, 180, 120, 180, 120, 180)
            else -> longArrayOf(0, 140, 90, 140, 90, 140, 180, 360, 120, 360, 120, 360)
        }
        val label = when {
            mode.contains("long") -> "Long Buzz (900ms)"
            mode.contains("pulse") -> "Triple Pulse"
            else -> "SOS Pattern"
        }

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                vibrator.vibrate(timings, -1)
            }
            Result.success("Vibrated: $label")
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Vibration failed: ${e.message ?: "unknown"}"))
        }
    }

    suspend fun executeWebhook(
        urlRaw: String,
        methodRaw: String,
        headersRaw: String,
        bodyRendered: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val trimmedUrl = urlRaw.trim()
        if (!trimmedUrl.startsWith("http://", ignoreCase = true) &&
            !trimmedUrl.startsWith("https://", ignoreCase = true)
        ) {
            return@withContext Result.failure(
                IllegalArgumentException("Webhook URL must start with http:// or https://")
            )
        }

        val method = methodRaw.trim().uppercase(Locale.US).let {
            if (it == "GET" || it == "POST" || it == "PUT") it else "POST"
        }

        try {
            val builder = Request.Builder().url(trimmedUrl)
            var contentType = "application/json; charset=utf-8"

            headersRaw.lines()
                .map { it.trim() }
                .filter { it.contains(":") }
                .forEach { line ->
                    val idx = line.indexOf(':')
                    val key = line.substring(0, idx).trim()
                    val value = line.substring(idx + 1).trim()
                    if (key.isNotEmpty() && value.isNotEmpty()) {
                        if (key.equals("Content-Type", ignoreCase = true)) {
                            contentType = value
                        } else {
                            builder.addHeader(key, value)
                        }
                    }
                }

            when (method) {
                "GET" -> builder.get()
                "PUT" -> builder.put(bodyRendered.toRequestBody(contentType.toMediaType()))
                else -> builder.post(bodyRendered.toRequestBody(contentType.toMediaType()))
            }

            httpClient.newCall(builder.build()).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                    .replace(Regex("\\s+"), " ")
                    .trim()
                val snippet = if (rawBody.length > 110) rawBody.take(110) + "..." else rawBody
                if (response.isSuccessful) {
                    val summary = if (snippet.isNotBlank()) {
                        "HTTP ${response.code} OK ($snippet)"
                    } else {
                        "HTTP ${response.code} OK"
                    }
                    Result.success(summary)
                } else {
                    Result.failure(IllegalStateException("HTTP ${response.code}: ${snippet.ifBlank { response.message }}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Webhook failed: ${e.message ?: "network error"}"))
        }
    }

    fun checkSystemStatus(listenerConnected: Boolean): SystemStatusSnapshot {
        val enabledListeners = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ).orEmpty()
        val expectedComponent = ComponentName(context, WhatsAppBotListenerService::class.java)
            .flattenToString()
        val accessGranted = enabledListeners.contains(expectedComponent) ||
            enabledListeners.contains(context.packageName)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val dndGranted = nm?.isNotificationPolicyAccessGranted == true

        return SystemStatusSnapshot(
            notificationAccessGranted = accessGranted,
            dndPolicyGranted = dndGranted,
            whatsAppInstalled = isPackageInstalled("com.whatsapp"),
            whatsAppBusinessInstalled = isPackageInstalled("com.whatsapp.w4b"),
            listenerConnected = listenerConnected
        )
    }

    fun launchNotificationListenerSettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun launchDndPolicySettings() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openDirectWhatsApp(
        phoneRaw: String,
        message: String,
        preferBusiness: Boolean = false
    ): Result<String> {
        val candidatePackages = if (preferBusiness) {
            listOf("com.whatsapp.w4b", "com.whatsapp")
        } else {
            listOf("com.whatsapp", "com.whatsapp.w4b")
        }
        val targetPackage = candidatePackages.firstOrNull { isPackageInstalled(it) }
            ?: return Result.failure(
                IllegalStateException("WhatsApp app is not installed on this device")
            )

        val digits = phoneRaw.filter { it.isDigit() }
        val encodedText = URLEncoder.encode(message, "UTF-8")

        // 1. If a phone number is provided, open that specific chat directly inside the WhatsApp app
        if (digits.isNotBlank()) {
            val nativeSchemeIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("whatsapp://send?phone=$digits&text=$encodedText")
            ).apply {
                setPackage(targetPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivity(nativeSchemeIntent)) {
                return Result.success("Opening WhatsApp chat...")
            }

            val apiLockedIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://api.whatsapp.com/send?phone=$digits&text=$encodedText")
            ).apply {
                setPackage(targetPackage)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivity(apiLockedIntent)) {
                return Result.success("Opening WhatsApp chat...")
            }
        }

        // 2. No phone number (or fallback): open WhatsApp's native chat picker with the command prefilled
        val shareToWhatsAppIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, message)
            setPackage(targetPackage)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (tryStartActivity(shareToWhatsAppIntent)) {
            return Result.success("Choose a chat inside WhatsApp...")
        }

        // 3. Last resort: launch the WhatsApp app directly (still never opens Chrome)
        val launchIntent = context.packageManager.getLaunchIntentForPackage(targetPackage)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (launchIntent != null && tryStartActivity(launchIntent)) {
            return Result.success("Opening WhatsApp app...")
        }

        return Result.failure(IllegalStateException("Could not open WhatsApp app directly"))
    }

    private fun tryStartActivity(intent: Intent): Boolean {
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun findTorchCameraId(): String? {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
            cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readNetworkSummary(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "Offline"
        val network = cm.activeNetwork ?: return "Offline"
        val caps = cm.getNetworkCapabilities(network) ?: return "Offline"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi Connected"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }
    }
}
