package com.smartmotionrecorder.service

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.smartmotionrecorder.camera.SnapshotCameraController
import com.smartmotionrecorder.coin.CoinRepository
import com.smartmotionrecorder.data.MonitoringStatus
import com.smartmotionrecorder.data.RemoteCommand
import com.smartmotionrecorder.data.ServiceStateRepository
import com.smartmotionrecorder.data.SettingsDataStore
import com.smartmotionrecorder.remote.LocalRemoteServer
import com.smartmotionrecorder.util.MonitoringStateStore
import com.smartmotionrecorder.util.NotificationUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File

class RemoteControlService : LifecycleService() {
    private var server: LocalRemoteServer? = null
    private var snapshotController: SnapshotCameraController? = null
    private var snapshotJob: Job? = null
    private var reactiveCameraJob: Job? = null
    private var port: Int = 8080
    private var pin: String = ""
    private val settingsStore by lazy { SettingsDataStore(applicationContext) }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                port = intent.getIntExtra(EXTRA_PORT, 8080).coerceIn(1024, 65535)
                pin = intent.getStringExtra(EXTRA_PIN) ?: ""
                startForegroundFlow()
            }
            ACTION_REFRESH_CAMERA -> {
                lifecycleScope.launch {
                    manageSnapshotCamera()
                }
            }
            ACTION_STOP -> stopSelf()
        }
        return START_STICKY
    }

    private fun startForegroundFlow() {
        NotificationUtil.ensureChannel(this)
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, RemoteControlService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        startForeground(
            NotificationUtil.REMOTE_NOTIFICATION_ID,
            NotificationUtil.buildRemoteNotification(this, port, stopIntent)
        )
        ServiceStateRepository.stopSnapshotCameraHook = {
            snapshotController?.stop()
        }
        startSnapshotMonitor()
        if (server == null) {
            server = LocalRemoteServer(object : LocalRemoteServer.Handler {
                override fun onStatus(): LocalRemoteServer.RemoteStatus {
                    val repo = CoinRepository.get(applicationContext)
                    val monitoring = MonitoringStateStore.isExpected(applicationContext) ||
                        ServiceStateRepository.isForegroundMonitoring.value ||
                        ServiceStateRepository.isBackgroundServiceRunning.value
                    val mode = when {
                        ServiceStateRepository.isBackgroundServiceRunning.value -> "bg"
                        ServiceStateRepository.isForegroundMonitoring.value -> "fg"
                        monitoring -> MonitoringStateStore.getMode(applicationContext)
                        else -> null
                    }
                    val state = ServiceStateRepository.serviceState.value
                    val settings = ServiceConfig.settings
                    val lastFile = state.lastSavedFile ?: ServiceConfig.lastSavedFile
                    return LocalRemoteServer.RemoteStatus(
                        monitoring = monitoring,
                        recording = state.status == MonitoringStatus.RECORDING,
                        mode = mode,
                        coins = repo.getCoins(),
                        lastFile = lastFile,
                        useBackCamera = settings.useBackCamera,
                        torchEnabled = ServiceStateRepository.torchEnabled.value,
                        torchAvailable = ServiceStateRepository.torchAvailable.value,
                        motionRatio = state.motionRatioAvg,
                        motionThreshold = settings.motionRatioThreshold,
                        stopDelayMs = settings.stopDelayMs,
                        autoExposureLock = settings.autoExposureLock,
                        appVisible = ServiceStateRepository.previewActive.value ||
                            MonitoringStateStore.isPreviewActive(applicationContext)
                    )
                }

                override fun onStart(): LocalRemoteServer.RemoteResult {
                    val alreadyRunning = MonitoringStateStore.isExpected(applicationContext) ||
                        ServiceStateRepository.isForegroundMonitoring.value ||
                        ServiceStateRepository.isBackgroundServiceRunning.value
                    if (alreadyRunning) {
                        return LocalRemoteServer.RemoteResult(false, "Monitoring sudah berjalan")
                    }
                    val settings = ServiceConfig.settings
                    if (!hasPermission(android.Manifest.permission.CAMERA)) {
                        return LocalRemoteServer.RemoteResult(false, "Izin kamera belum diberikan")
                    }
                    if (settings.recordAudio && !hasPermission(android.Manifest.permission.RECORD_AUDIO)) {
                        return LocalRemoteServer.RemoteResult(false, "Izin mikrofon belum diberikan")
                    }
                    val repo = CoinRepository.get(applicationContext)
                    if (!repo.spendCoin(1)) {
                        return LocalRemoteServer.RemoteResult(false, "Koin tidak cukup")
                    }
                    // If foreground preview is currently active, start monitoring inside MainActivity to avoid Camera2 contention.
                    if (ServiceStateRepository.previewActive.value || MonitoringStateStore.isPreviewActive(applicationContext)) {
                        ServiceStateRepository.addLog("Remote: mulai monitoring (FG)")
                        ServiceStateRepository.emitRemoteCommand(RemoteCommand.StartMonitoring(useCoinAlreadySpent = true))
                        return LocalRemoteServer.RemoteResult(true, "Monitoring dimulai (FG)")
                    }
                    runBlocking {
                        withContext(Dispatchers.Main) {
                            snapshotController?.stop()
                        }
                    }
                    val intent = Intent(applicationContext, BackgroundMonitorService::class.java).apply {
                        action = BackgroundMonitorService.ACTION_START
                        putExtra(BackgroundMonitorService.EXTRA_USE_BACK, settings.useBackCamera)
                        putExtra(BackgroundMonitorService.EXTRA_RECORD_AUDIO, settings.recordAudio)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        ContextCompat.startForegroundService(applicationContext, intent)
                    } else {
                        applicationContext.startService(intent)
                    }
                    ServiceStateRepository.addLog("Remote: mulai monitoring (BG)")
                    return LocalRemoteServer.RemoteResult(true, "Monitoring dimulai (BG)")
                }

                override fun onStop(): LocalRemoteServer.RemoteResult {
                    val isFg = ServiceStateRepository.isForegroundMonitoring.value
                    val isBg = ServiceStateRepository.isBackgroundServiceRunning.value
                    val isExpected = MonitoringStateStore.isExpected(applicationContext)
                    if (!isFg && !isBg && !isExpected) {
                        return LocalRemoteServer.RemoteResult(false, "Monitoring belum berjalan")
                    }
                    if (isBg || MonitoringStateStore.getMode(applicationContext) == "bg") {
                        val intent = Intent(applicationContext, BackgroundMonitorService::class.java).apply {
                            action = BackgroundMonitorService.ACTION_STOP
                        }
                        applicationContext.startService(intent)
                    }
                    if (isFg || ServiceStateRepository.previewActive.value || MonitoringStateStore.isPreviewActive(applicationContext)) {
                        ServiceStateRepository.emitRemoteCommand(RemoteCommand.StopMonitoring)
                    }
                    ServiceStateRepository.addLog("Remote: hentikan monitoring")
                    return LocalRemoteServer.RemoteResult(true, "Monitoring dihentikan")
                }

                override fun onGetSchedule(): LocalRemoteServer.ScheduleSettings {
                    val settings = ServiceConfig.settings
                    return LocalRemoteServer.ScheduleSettings(
                        enabled = settings.scheduleEnabled,
                        startMinutes = settings.scheduleStartMinutes,
                        endMinutes = settings.scheduleEndMinutes,
                        backgroundOnly = settings.scheduleBackgroundOnly
                    )
                }

                override fun onUpdateSchedule(schedule: LocalRemoteServer.ScheduleSettings): LocalRemoteServer.RemoteResult {
                    val updated = ServiceConfig.settings.copy(
                        scheduleEnabled = schedule.enabled,
                        scheduleStartMinutes = schedule.startMinutes,
                        scheduleEndMinutes = schedule.endMinutes,
                        scheduleBackgroundOnly = schedule.backgroundOnly
                    )
                    ServiceConfig.settings = updated
                    runBlocking {
                        settingsStore.setSettings(updated)
                    }
                    ServiceStateRepository.emitRemoteCommand(RemoteCommand.SettingsUpdated)
                    ServiceStateRepository.addLog("Remote: jadwal diperbarui")
                    return LocalRemoteServer.RemoteResult(true, "Jadwal disimpan")
                }

                override fun onToggleCamera(): LocalRemoteServer.RemoteResult {
                    val updated = ServiceConfig.settings.copy(
                        useBackCamera = !ServiceConfig.settings.useBackCamera
                    )
                    ServiceConfig.settings = updated
                    runBlocking {
                        settingsStore.setSettings(updated)
                    }
                    val camLabel = if (updated.useBackCamera) "Belakang" else "Depan"
                    if (ServiceStateRepository.isBackgroundServiceRunning.value) {
                        val intent = Intent(applicationContext, BackgroundMonitorService::class.java).apply {
                            action = BackgroundMonitorService.ACTION_SWITCH_CAMERA
                            putExtra(BackgroundMonitorService.EXTRA_USE_BACK, updated.useBackCamera)
                            putExtra(BackgroundMonitorService.EXTRA_RECORD_AUDIO, updated.recordAudio)
                        }
                        applicationContext.startService(intent)
                        ServiceStateRepository.addLog("Remote: ganti kamera -> $camLabel (BG)")
                        return LocalRemoteServer.RemoteResult(true, "Kamera diganti ke $camLabel (BG)")
                    }
                    if (ServiceStateRepository.previewActive.value || MonitoringStateStore.isPreviewActive(applicationContext)) {
                        ServiceStateRepository.emitRemoteCommand(RemoteCommand.SwitchCamera)
                        ServiceStateRepository.addLog("Remote: ganti kamera -> $camLabel")
                        return LocalRemoteServer.RemoteResult(true, "Kamera diganti ke $camLabel")
                    }
                    // App is in background and idle: immediately switch the background snapshot camera.
                    lifecycleScope.launch {
                        manageSnapshotCamera()
                    }
                    ServiceStateRepository.addLog("Remote: ganti kamera -> $camLabel (Preview BG)")
                    return LocalRemoteServer.RemoteResult(true, "Kamera diganti ke $camLabel")
                }

                override fun onToggleTorch(): LocalRemoteServer.RemoteResult {
                    if (!ServiceStateRepository.torchAvailable.value) {
                        return LocalRemoteServer.RemoteResult(false, "Senter tidak tersedia pada kamera aktif")
                    }
                    if (ServiceStateRepository.isBackgroundServiceRunning.value) {
                        val intent = Intent(applicationContext, BackgroundMonitorService::class.java).apply {
                            action = BackgroundMonitorService.ACTION_TOGGLE_TORCH
                        }
                        applicationContext.startService(intent)
                        return LocalRemoteServer.RemoteResult(true, "Status senter diubah (BG)")
                    }
                    if (ServiceStateRepository.previewActive.value || MonitoringStateStore.isPreviewActive(applicationContext)) {
                        ServiceStateRepository.emitRemoteCommand(RemoteCommand.ToggleTorch)
                        return LocalRemoteServer.RemoteResult(true, "Status senter diubah")
                    }
                    return LocalRemoteServer.RemoteResult(false, "Senter tersedia saat mode monitoring/layar aktif")
                }

                override fun onUpdateTuning(tuning: LocalRemoteServer.TuningSettings): LocalRemoteServer.RemoteResult {
                    val updated = ServiceConfig.settings.copy(
                        motionRatioThreshold = tuning.motionRatioThreshold,
                        stopDelayMs = tuning.stopDelayMs,
                        autoExposureLock = tuning.autoExposureLock
                    )
                    ServiceConfig.settings = updated
                    runBlocking {
                        settingsStore.setSettings(updated)
                    }
                    if (ServiceStateRepository.isBackgroundServiceRunning.value) {
                        val intent = Intent(applicationContext, BackgroundMonitorService::class.java).apply {
                            action = BackgroundMonitorService.ACTION_UPDATE_SETTINGS
                        }
                        applicationContext.startService(intent)
                    }
                    ServiceStateRepository.emitRemoteCommand(RemoteCommand.SettingsUpdated)
                    ServiceStateRepository.addLog("Remote: kalibrasi deteksi diperbarui")
                    return LocalRemoteServer.RemoteResult(true, "Kalibrasi disimpan")
                }

                override fun onGetLogs(): List<String> = ServiceStateRepository.logs.value

                override fun onGetRecordings(): List<LocalRemoteServer.RecordingItem> {
                    return listRecordings()
                }

                override fun onOpenRecording(id: String): LocalRemoteServer.RecordingStream? {
                    return openRecordingStream(id)
                }
            })
        }
        if (server?.matchesConfig(port, pin) != true) {
            server?.start(port, pin)
        }
    }

    private fun listRecordings(): List<LocalRemoteServer.RecordingItem> {
        val folderName = ServiceConfig.settings.storageFolderName.ifBlank { "MotionRecorder" }
        val results = mutableListOf<LocalRemoteServer.RecordingItem>()

        val privateDir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), folderName)
        if (privateDir.exists() && privateDir.isDirectory) {
            privateDir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".mp4", ignoreCase = true) }
                ?.forEach { file ->
                    results.add(
                        LocalRemoteServer.RecordingItem(
                            id = "file:${file.name}",
                            name = file.name,
                            sizeBytes = file.length(),
                            modifiedMs = file.lastModified()
                        )
                    )
                }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DATE_MODIFIED
            )
            val relPath = "${Environment.DIRECTORY_MOVIES}/$folderName/"
            val selection = "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
            val selectionArgs = arrayOf("$relPath%")
            val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            try {
                contentResolver.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                    val modCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
                    while (cursor.moveToNext() && results.size < 30) {
                        val mediaId = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "video_$mediaId.mp4"
                        val size = cursor.getLong(sizeCol)
                        val modMs = cursor.getLong(modCol) * 1000L
                        results.add(
                            LocalRemoteServer.RecordingItem(
                                id = "ms:$mediaId",
                                name = name,
                                sizeBytes = size,
                                modifiedMs = modMs
                            )
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }

        return results.sortedByDescending { it.modifiedMs }.take(20)
    }

    private fun openRecordingStream(id: String): LocalRemoteServer.RecordingStream? {
        if (id.startsWith("file:")) {
            val rawName = id.removePrefix("file:")
            if (rawName.contains('/') || rawName.contains('\\') || rawName.contains("..")) return null
            val folderName = ServiceConfig.settings.storageFolderName.ifBlank { "MotionRecorder" }
            val privateDir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), folderName)
            val file = File(privateDir, rawName)
            if (!file.exists() || !file.isFile) return null
            return LocalRemoteServer.RecordingStream(
                name = file.name,
                sizeBytes = file.length(),
                openStream = { file.inputStream() }
            )
        }
        if (id.startsWith("ms:")) {
            val mediaId = id.removePrefix("ms:").toLongOrNull() ?: return null
            val uri: Uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, mediaId)
            val projection = arrayOf(MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.SIZE)
            try {
                contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0) ?: "video_$mediaId.mp4"
                        val size = cursor.getLong(1)
                        return LocalRemoteServer.RecordingStream(
                            name = name,
                            sizeBytes = size,
                            openStream = { contentResolver.openInputStream(uri) }
                        )
                    }
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun startSnapshotMonitor() {
        if (reactiveCameraJob?.isActive != true) {
            reactiveCameraJob = lifecycleScope.launch {
                combine(
                    ServiceStateRepository.previewActive,
                    ServiceStateRepository.isBackgroundServiceRunning,
                    ServiceStateRepository.isForegroundMonitoring
                ) { preview, bg, fg -> Triple(preview, bg, fg) }
                    .collect {
                        manageSnapshotCamera()
                    }
            }
        }
        if (snapshotJob?.isActive == true) return
        snapshotJob = lifecycleScope.launch {
            while (isActive) {
                manageSnapshotCamera()
                delay(1500)
            }
        }
    }

    private suspend fun manageSnapshotCamera() {
        val settings = ServiceConfig.settings
        val shouldRun = settings.remoteControlEnabled &&
            hasPermission(android.Manifest.permission.CAMERA) &&
            !ServiceStateRepository.previewActive.value &&
            !MonitoringStateStore.isPreviewActive(applicationContext) &&
            !ServiceStateRepository.isBackgroundServiceRunning.value &&
            !ServiceStateRepository.isForegroundMonitoring.value &&
            !MonitoringStateStore.isExpected(applicationContext)
        if (shouldRun) {
            if (snapshotController == null) {
                snapshotController = SnapshotCameraController(this, this)
            }
            try {
                snapshotController?.start(settings.useBackCamera)
            } catch (_: Exception) {
                snapshotController?.stop()
            }
        } else {
            snapshotController?.stop()
        }
    }

    private fun hasPermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    override fun onDestroy() {
        ServiceStateRepository.stopSnapshotCameraHook = null
        reactiveCameraJob?.cancel()
        snapshotJob?.cancel()
        snapshotController?.stop()
        snapshotController = null
        server?.stop()
        server = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.smartmotionrecorder.action.REMOTE_START"
        const val ACTION_REFRESH_CAMERA = "com.smartmotionrecorder.action.REMOTE_REFRESH_CAMERA"
        const val ACTION_STOP = "com.smartmotionrecorder.action.REMOTE_STOP"
        const val EXTRA_PORT = "extra_port"
        const val EXTRA_PIN = "extra_pin"
    }
}
