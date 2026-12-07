package com.smartmotionrecorder.ui

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.smartmotionrecorder.ads.RewardedAdManager
import com.smartmotionrecorder.camera.MotionCameraController
import com.smartmotionrecorder.coin.CoinRepository
import com.smartmotionrecorder.coin.CoinViewModel
import com.smartmotionrecorder.data.MonitoringSettings
import com.smartmotionrecorder.data.MonitoringStatus
import com.smartmotionrecorder.data.RemoteCommand
import com.smartmotionrecorder.data.ServiceStateRepository
import com.smartmotionrecorder.data.SettingsDataStore
import com.smartmotionrecorder.drive.SafUploader
import com.smartmotionrecorder.service.BackgroundMonitorService
import com.smartmotionrecorder.service.RemoteControlService
import com.smartmotionrecorder.service.ServiceConfig
import com.smartmotionrecorder.ui.theme.MotionRecorderTheme
import com.smartmotionrecorder.util.MonitoringStateStore
import com.smartmotionrecorder.util.SnapshotRepository
import com.smartmotionrecorder.util.TamperWatchdogWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MotionRecorderTheme {
                val coinViewModel: CoinViewModel = viewModel()
                val coins by coinViewModel.coins.collectAsState()
                val bgServiceRunning by ServiceStateRepository.isBackgroundServiceRunning.collectAsState()
                val bgServiceState by ServiceStateRepository.serviceState.collectAsState()
                val bgTorchEnabled by ServiceStateRepository.torchEnabled.collectAsState()
                val bgTorchAvailable by ServiceStateRepository.torchAvailable.collectAsState()
                val snapshotVersion by SnapshotRepository.frameVersion.collectAsState()

                val context = LocalContext.current
                val scope = rememberCoroutineScope()
                val lifecycleOwner = LocalLifecycleOwner.current
                var previewProvider by remember { mutableStateOf<androidx.camera.core.Preview.SurfaceProvider?>(null) }
                var controller by remember { mutableStateOf<MotionCameraController?>(null) }

                var isMonitoring by remember { mutableStateOf(false) }
                var isRecording by remember { mutableStateOf(false) }
                var lastFile by remember { mutableStateOf<String?>(null) }
                var motionRatio by remember { mutableStateOf(0f) }
                var motionAvg by remember { mutableStateOf(0f) }
                val logs = remember { mutableStateListOf<String>() }

                val recordAudio = true
                val settingsStore = remember { SettingsDataStore(context) }
                val storedSettings by settingsStore.settingsFlow.collectAsState(initial = MonitoringSettings())
                var settings by remember { mutableStateOf(storedSettings) }
                var useBackCamera by remember { mutableStateOf(storedSettings.useBackCamera) }
                var showSettings by remember { mutableStateOf(false) }
                var isBackgroundMonitoring by remember { mutableStateOf(bgServiceRunning) }
                var appVisible by remember { mutableStateOf(true) }
                var bindingInProgress by remember { mutableStateOf(false) }
                var pendingMonitoringEnabled by remember { mutableStateOf<Boolean?>(null) }
                var torchEnabled by remember { mutableStateOf(false) }
                var torchAvailable by remember { mutableStateOf(false) }
                var scheduleAttempted by remember { mutableStateOf(false) }
                var scheduleInWindow by remember { mutableStateOf(false) }
                var bgPreviewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
                var recordings by remember { mutableStateOf<List<RecordedVideoItem>>(emptyList()) }

                fun refreshRecordings() {
                    val folder = settings.storageFolderName
                    scope.launch {
                        recordings = withContext(Dispatchers.IO) {
                            loadRecentRecordings(context, folder)
                        }
                    }
                }

                val neededPermissions = remember(recordAudio) {
                    buildList {
                        add(Manifest.permission.CAMERA)
                        if (recordAudio) add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                var pendingStart by remember { mutableStateOf(false) }
                var pendingStartBackground by remember { mutableStateOf(false) }
                var pendingStartBackgroundWithCoin by remember { mutableStateOf(false) }
                var lastError by remember { mutableStateOf<String?>(null) }
                lateinit var permissionLauncher: ActivityResultLauncher<Array<String>>
                var adReady by remember { mutableStateOf(false) }
                var adLoading by remember { mutableStateOf(false) }
                var adError by remember { mutableStateOf<String?>(null) }

                fun addSessionLog(message: String) {
                    logs.add(message)
                    if (logs.size > 100) {
                        logs.removeRange(0, logs.size - 100)
                    }
                    ServiceStateRepository.addLog(message)
                }

                val rewardedAdManager = remember {
                    RewardedAdManager(context, object : RewardedAdManager.Listener {
                        override fun onRewardEarned(amount: Int) {
                            coinViewModel.onWatchAdReward()
                            adReady = false
                            adLoading = false
                            adError = null
                            addSessionLog("Hadiah +5 koin diterima dari iklan demo")
                        }

                        override fun onAdFailed(message: String) {
                            adReady = false
                            adLoading = false
                            adError = message
                        }

                        override fun onAdClosed() {
                            adReady = false
                            adLoading = true
                        }

                        override fun onAdLoaded() {
                            adReady = true
                            adLoading = false
                            adError = null
                        }

                        override fun onAdLog(message: String) {
                            addSessionLog(message)
                        }
                    })
                }

                DisposableEffect(rewardedAdManager) {
                    onDispose {
                        rewardedAdManager.destroy()
                    }
                }

                fun missingPermissions(): List<String> = neededPermissions.filter {
                    ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                }

                fun requestPerms() {
                    val miss = missingPermissions()
                    if (miss.isNotEmpty()) {
                        permissionLauncher.launch(miss.toTypedArray())
                    }
                }

                fun applySettings(newSettings: MonitoringSettings) {
                    settings = newSettings
                    ServiceConfig.settings = newSettings
                    useBackCamera = newSettings.useBackCamera
                    scope.launch {
                        settingsStore.setSettings(newSettings)
                    }
                }

                fun stopMonitoring(reason: String = "manual", updateState: Boolean = true) {
                    isMonitoring = false
                    isRecording = false
                    controller?.setMonitoringEnabled(false)
                    motionRatio = 0f
                    motionAvg = 0f
                    ServiceStateRepository.setForegroundMonitoring(false)
                    ServiceStateRepository.setStatus(MonitoringStatus.IDLE)
                    ServiceStateRepository.updateMotion(0f, 0f)
                    addSessionLog("Monitoring stopped")
                    if (updateState) {
                        MonitoringStateStore.markMonitoringStopped(context, reason, expectedStop = true)
                    }
                }

                fun ensureController(): MotionCameraController {
                    if (controller == null) {
                        controller = MotionCameraController(
                            context = context,
                            lifecycleOwner = this@MainActivity,
                            callback = object : MotionCameraController.Callback {
                                override fun onMotion(ratio: Float, avg: Float) {
                                    ServiceStateRepository.updateMotion(ratio, avg)
                                    runOnUiThread {
                                        motionRatio = ratio
                                        motionAvg = avg
                                    }
                                }

                                override fun onMotionTrigger() {
                                    runOnUiThread {
                                        addSessionLog("Motion detected")
                                    }
                                }

                                override fun onRecordingStarted(path: String) {
                                    ServiceStateRepository.setStatus(MonitoringStatus.RECORDING)
                                    ServiceStateRepository.setLastSavedFile(path)
                                    ServiceConfig.lastSavedFile = path
                                    runOnUiThread {
                                        isRecording = true
                                        lastFile = path
                                        addSessionLog("Recording started: ${File(path).name}")
                                    }
                                }

                                override fun onRecordingStopped(path: String?) {
                                    ServiceStateRepository.setStatus(
                                        if (isMonitoring) MonitoringStatus.MONITORING else MonitoringStatus.IDLE
                                    )
                                    runOnUiThread {
                                        isRecording = false
                                        path?.let { addSessionLog("Recording stopped: ${File(it).name}") }
                                        if (path != null && settings.uploadToDrive && settings.safFolderUri.isNotBlank()) {
                                            SafUploader.enqueueCopy(
                                                context = context,
                                                filePath = path,
                                                treeUri = settings.safFolderUri,
                                                wifiOnly = settings.uploadWifiOnly
                                            )
                                            addSessionLog("Upload dijadwalkan ke folder SAF")
                                        }
                                    }
                                }

                                override fun onError(message: String) {
                                    runOnUiThread {
                                        addSessionLog("Error: $message")
                                        lastError = message
                                    }
                                }
                            }
                        )
                    }
                    return controller!!
                }

                fun bindCamera(monitoringEnabled: Boolean): Boolean {
                    if (bgServiceRunning || ServiceStateRepository.isBackgroundServiceRunning.value) {
                        return false
                    }
                    val provider = previewProvider
                    if (provider == null) {
                        lastError = "Preview belum siap, tunggu sebentar atau ulangi."
                        return false
                    }
                    if (bindingInProgress) {
                        pendingMonitoringEnabled = monitoringEnabled
                        return true
                    }
                    ServiceStateRepository.stopSnapshotCameraHook?.invoke()
                    bindingInProgress = true
                    pendingMonitoringEnabled = null
                    isMonitoring = monitoringEnabled
                    ServiceStateRepository.setForegroundMonitoring(monitoringEnabled)
                    ServiceStateRepository.setStatus(
                        if (monitoringEnabled) MonitoringStatus.MONITORING else MonitoringStatus.IDLE
                    )
                    scope.launch {
                        val instance = ensureController()
                        instance.start(provider, useBackCamera, recordAudio, settings, monitoringEnabled)
                        MonitoringStateStore.setPreviewActive(context, true)
                        ServiceStateRepository.setPreviewActive(true)
                        if (monitoringEnabled && !MonitoringStateStore.isExpected(context)) {
                            MonitoringStateStore.markMonitoringStarted(context, "fg")
                        }
                        if (monitoringEnabled) {
                            lastError = null
                        }
                        torchAvailable = instance.hasFlashUnit()
                        if (torchEnabled && torchAvailable) {
                            instance.setTorchEnabled(true)
                        } else if (!torchAvailable) {
                            torchEnabled = false
                        }
                        ServiceStateRepository.setTorchState(torchEnabled, torchAvailable)
                        bindingInProgress = false
                        val next = pendingMonitoringEnabled
                        if (next != null && next != monitoringEnabled) {
                            pendingMonitoringEnabled = null
                            bindCamera(next)
                        }
                    }
                    return true
                }

                fun startBackgroundMonitoringInternal(logStart: Boolean): Boolean {
                    if (torchEnabled) {
                        controller?.setTorchEnabled(false)
                        torchEnabled = false
                        ServiceStateRepository.setTorchEnabled(false)
                    }
                    torchAvailable = false
                    isMonitoring = false
                    isRecording = false
                    ServiceStateRepository.setForegroundMonitoring(false)
                    controller?.stop()
                    ServiceStateRepository.stopSnapshotCameraHook?.invoke()
                    ServiceConfig.settings = settings
                    val intent = Intent(context, BackgroundMonitorService::class.java).apply {
                        action = BackgroundMonitorService.ACTION_START
                        putExtra(BackgroundMonitorService.EXTRA_USE_BACK, useBackCamera)
                        putExtra(BackgroundMonitorService.EXTRA_RECORD_AUDIO, recordAudio)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        ContextCompat.startForegroundService(context, intent)
                    } else {
                        context.startService(intent)
                    }
                    isBackgroundMonitoring = true
                    if (logStart) {
                        addSessionLog("Start monitoring (BG Mode aktif)")
                    }
                    return true
                }

                fun startBackgroundMonitoringWithCoin(logStart: Boolean): Boolean {
                    val miss = missingPermissions()
                    if (miss.isNotEmpty()) {
                        pendingStartBackground = true
                        pendingStartBackgroundWithCoin = true
                        permissionLauncher.launch(miss.toTypedArray())
                        return false
                    }
                    val success = coinViewModel.tryStartMonitoring {
                        startBackgroundMonitoringInternal(logStart)
                    }
                    if (!success) {
                        lastError = "Koin tidak cukup atau start gagal"
                    } else {
                        lastError = null
                    }
                    return success
                }

                fun startBackgroundMonitoring() {
                    val miss = missingPermissions()
                    if (miss.isNotEmpty()) {
                        pendingStartBackground = true
                        pendingStartBackgroundWithCoin = false
                        permissionLauncher.launch(miss.toTypedArray())
                        return
                    }
                    if (bgServiceRunning) return

                    // Always start BackgroundMonitorService while MainActivity is in foreground
                    // so Android 12-14 grants full camera/microphone FGS eligibility even after exiting the app.
                    if (isMonitoring) {
                        startBackgroundMonitoringInternal(true)
                        lastError = null
                    } else {
                        val success = coinViewModel.tryStartMonitoring {
                            startBackgroundMonitoringInternal(true)
                        }
                        if (!success) {
                            lastError = if (coins <= 0) {
                                "Koin habis. Ketuk badge koin di kanan atas untuk menonton iklan demo."
                            } else {
                                "Koin tidak cukup atau start gagal"
                            }
                        } else {
                            lastError = null
                        }
                    }
                }

                fun stopBackgroundService(log: Boolean) {
                    val intent = Intent(context, BackgroundMonitorService::class.java).apply {
                        action = BackgroundMonitorService.ACTION_STOP
                    }
                    if (bgServiceRunning || ServiceStateRepository.isBackgroundServiceRunning.value) {
                        context.startService(intent)
                    }
                    if (log) {
                        addSessionLog("Stop monitoring (BG Mode)")
                    }
                }

                fun stopBackgroundMonitoring() {
                    isBackgroundMonitoring = false
                    stopBackgroundService(true)
                    isMonitoring = false
                    isRecording = false
                    MonitoringStateStore.markMonitoringStopped(context, "manual", expectedStop = true)
                }

                fun startMonitoringInternal(): Boolean {
                    val success = bindCamera(true)
                    if (success) {
                        MonitoringStateStore.markMonitoringStarted(context, "fg")
                    }
                    return success
                }

                fun startMonitoring() {
                    val miss = missingPermissions()
                    if (miss.isNotEmpty()) {
                        pendingStart = true
                        permissionLauncher.launch(miss.toTypedArray())
                        return
                    }
                    if (isBackgroundMonitoring || bgServiceRunning) {
                        stopBackgroundService(false)
                        isBackgroundMonitoring = false
                    }
                    val success = coinViewModel.tryStartMonitoring {
                        startMonitoringInternal()
                    }
                    if (!success) {
                        pendingStart = false
                        lastError = if (coins <= 0) {
                            "Koin habis. Ketuk badge koin di kanan atas untuk menambah koin."
                        } else {
                            "Koin tidak cukup atau start gagal"
                        }
                    } else {
                        lastError = null
                        addSessionLog("Monitoring dimulai (koin terpakai 1)")
                    }
                }

                fun isWithinScheduleWindow(): Boolean {
                    val now = java.util.Calendar.getInstance().let {
                        it.get(java.util.Calendar.HOUR_OF_DAY) * 60 + it.get(java.util.Calendar.MINUTE)
                    }
                    val start = settings.scheduleStartMinutes
                    val end = settings.scheduleEndMinutes
                    return if (start <= end) {
                        now in start until end
                    } else {
                        now >= start || now < end
                    }
                }

                permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { _ ->
                    val miss = missingPermissions()
                    if (miss.isEmpty()) {
                        if (pendingStartBackground) {
                            val useCoin = pendingStartBackgroundWithCoin
                            pendingStartBackground = false
                            pendingStartBackgroundWithCoin = false
                            pendingStart = false
                            if (useCoin) {
                                if (!settings.scheduleEnabled || !isWithinScheduleWindow()) {
                                    addSessionLog("Jadwal batal: di luar waktu")
                                    return@rememberLauncherForActivityResult
                                }
                                startBackgroundMonitoringWithCoin(true)
                            } else {
                                startBackgroundMonitoring()
                            }
                        } else if (pendingStart) {
                            pendingStart = false
                            startMonitoring()
                        } else if (previewProvider != null && appVisible && !bgServiceRunning) {
                            bindCamera(isMonitoring)
                        }
                    }
                }

                LaunchedEffect(Unit) {
                    requestPerms()
                    adLoading = true
                    rewardedAdManager.initialize()
                    MonitoringStateStore.consumeTamperMessage(context)?.let {
                        addSessionLog(it)
                        lastError = it
                    }
                }

                LaunchedEffect(bgServiceRunning, appVisible, snapshotVersion) {
                    if (!bgServiceRunning || !appVisible) {
                        if (!bgServiceRunning) bgPreviewBitmap = null
                        return@LaunchedEffect
                    }
                    val bytes = SnapshotRepository.get() ?: return@LaunchedEffect
                    val decoded = withContext(Dispatchers.Default) {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }
                    if (decoded != null) {
                        bgPreviewBitmap = decoded
                    }
                }

                LaunchedEffect(Unit) {
                    ServiceStateRepository.remoteCommands.collect { command ->
                        when (command) {
                            is RemoteCommand.StartMonitoring -> {
                                val started = startMonitoringInternal()
                                if (!started && command.useCoinAlreadySpent) {
                                    CoinRepository.get(context).refund(1)
                                }
                            }
                            RemoteCommand.StopMonitoring -> {
                                isBackgroundMonitoring = false
                                if (isMonitoring) {
                                    stopMonitoring("remote")
                                }
                            }
                            RemoteCommand.SwitchCamera -> {
                                settings = ServiceConfig.settings
                                useBackCamera = settings.useBackCamera
                                if (torchEnabled) {
                                    controller?.setTorchEnabled(false)
                                    torchEnabled = false
                                    ServiceStateRepository.setTorchEnabled(false)
                                }
                                if (appVisible && !bgServiceRunning && previewProvider != null) {
                                    bindCamera(isMonitoring)
                                }
                            }
                            RemoteCommand.ToggleTorch -> {
                                val next = !torchEnabled
                                if (controller?.setTorchEnabled(next) == true) {
                                    torchEnabled = next
                                    ServiceStateRepository.setTorchEnabled(next)
                                    addSessionLog(if (next) "Remote: senter dinyalakan" else "Remote: senter dimatikan")
                                }
                            }
                            RemoteCommand.SettingsUpdated -> {
                                settings = ServiceConfig.settings
                                useBackCamera = settings.useBackCamera
                            }
                        }
                    }
                }

                LaunchedEffect(storedSettings) {
                    if (settings != storedSettings) {
                        settings = storedSettings
                        useBackCamera = storedSettings.useBackCamera
                    }
                }

                LaunchedEffect(bgServiceRunning) {
                    isBackgroundMonitoring = bgServiceRunning
                    if (!bgServiceRunning && appVisible && previewProvider != null && !bindingInProgress) {
                        delay(250)
                        if (!ServiceStateRepository.isBackgroundServiceRunning.value && appVisible) {
                            bindCamera(isMonitoring)
                        }
                    }
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                                appVisible = true
                                MonitoringStateStore.setPreviewActive(context, true)
                                ServiceStateRepository.setPreviewActive(true)
                                ServiceStateRepository.stopSnapshotCameraHook?.invoke()
                            }
                            Lifecycle.Event.ON_STOP -> {
                                appVisible = false
                                MonitoringStateStore.setPreviewActive(context, false)
                                ServiceStateRepository.setPreviewActive(false)
                                val bgActive = ServiceStateRepository.isBackgroundServiceRunning.value
                                if (!bgActive && !isBackgroundMonitoring) {
                                    // Release foreground camera immediately so RemoteControlService can take over background preview seamlessly.
                                    if (torchEnabled) {
                                        controller?.setTorchEnabled(false)
                                        torchEnabled = false
                                        ServiceStateRepository.setTorchEnabled(false)
                                    }
                                    controller?.stop()
                                    if (settings.remoteControlEnabled) {
                                        val refreshIntent = Intent(context, RemoteControlService::class.java).apply {
                                            action = RemoteControlService.ACTION_REFRESH_CAMERA
                                        }
                                        context.startService(refreshIntent)
                                    }
                                }
                            }
                            Lifecycle.Event.ON_DESTROY -> {
                                appVisible = false
                                MonitoringStateStore.setPreviewActive(context, false)
                                ServiceStateRepository.setPreviewActive(false)
                                val bgActive = ServiceStateRepository.isBackgroundServiceRunning.value
                                if (!bgActive && !isBackgroundMonitoring) {
                                    controller?.stop()
                                }
                            }
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                LaunchedEffect(settings) {
                    ServiceConfig.settings = settings
                    MonitoringStateStore.setAntiTamperEnabled(context, settings.antiTamperEnabled)
                }

                LaunchedEffect(settings.antiTamperEnabled) {
                    val workManager = WorkManager.getInstance(context)
                    if (settings.antiTamperEnabled) {
                        val request = PeriodicWorkRequestBuilder<TamperWatchdogWorker>(
                            15, TimeUnit.MINUTES
                        ).build()
                        workManager.enqueueUniquePeriodicWork(
                            "tamper_watchdog",
                            ExistingPeriodicWorkPolicy.UPDATE,
                            request
                        )
                    } else {
                        workManager.cancelUniqueWork("tamper_watchdog")
                    }
                }

                LaunchedEffect(
                    settings.remoteControlEnabled,
                    settings.remoteControlPort,
                    settings.remoteControlPin
                ) {
                    ServiceConfig.settings = settings
                    val intent = Intent(context, RemoteControlService::class.java).apply {
                        if (settings.remoteControlEnabled) {
                            action = RemoteControlService.ACTION_START
                            putExtra(RemoteControlService.EXTRA_PORT, settings.remoteControlPort)
                            putExtra(RemoteControlService.EXTRA_PIN, settings.remoteControlPin)
                        } else {
                            action = RemoteControlService.ACTION_STOP
                        }
                    }
                    if (settings.remoteControlEnabled) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            ContextCompat.startForegroundService(context, intent)
                        } else {
                            context.startService(intent)
                        }
                    } else {
                        context.startService(intent)
                    }
                }

                LaunchedEffect(
                    settings,
                    isMonitoring,
                    previewProvider,
                    bgServiceRunning,
                    appVisible,
                    isBackgroundMonitoring,
                    bindingInProgress
                ) {
                    val bgActive = bgServiceRunning || ServiceStateRepository.isBackgroundServiceRunning.value
                    if (previewProvider != null && !bgActive && appVisible && !bindingInProgress && !isBackgroundMonitoring) {
                        bindCamera(isMonitoring)
                    }
                }

                LaunchedEffect(
                    settings.scheduleEnabled,
                    settings.scheduleStartMinutes,
                    settings.scheduleEndMinutes,
                    settings.scheduleBackgroundOnly
                ) {
                    scheduleAttempted = false
                    scheduleInWindow = false
                    if (!settings.scheduleEnabled) return@LaunchedEffect
                    while (isActive && settings.scheduleEnabled) {
                        val inWindow = isWithinScheduleWindow()
                        if (inWindow) {
                            if (!scheduleInWindow) {
                                scheduleInWindow = true
                                scheduleAttempted = false
                            }
                            if (!scheduleAttempted && !isMonitoring && !bgServiceRunning) {
                                val useBackground = settings.scheduleBackgroundOnly
                                val success = if (useBackground) {
                                    startBackgroundMonitoringWithCoin(true)
                                } else {
                                    coinViewModel.tryStartMonitoring {
                                        val ok = bindCamera(true)
                                        if (ok) {
                                            MonitoringStateStore.markMonitoringStarted(context, "fg")
                                        }
                                        ok
                                    }
                                }
                                if (success) {
                                    addSessionLog(
                                        if (useBackground) "Jadwal aktif: monitoring dimulai (BG)"
                                        else "Jadwal aktif: monitoring dimulai"
                                    )
                                    scheduleAttempted = true
                                    lastError = null
                                } else if (lastError?.contains("Preview belum siap") == true) {
                                    // retry later
                                } else {
                                    scheduleAttempted = true
                                    lastError = "Jadwal gagal: koin/izin belum siap"
                                }
                            }
                        } else {
                            if (scheduleInWindow) {
                                addSessionLog("Jadwal selesai: monitoring berhenti")
                            }
                            scheduleInWindow = false
                            scheduleAttempted = false
                            if (isMonitoring) {
                                stopMonitoring("schedule")
                            }
                            if (bgServiceRunning) {
                                isBackgroundMonitoring = false
                                stopBackgroundService(false)
                            }
                        }
                        delay(30_000)
                    }
                }

                LaunchedEffect(settings.torchUiEnabled) {
                    if (!settings.torchUiEnabled && torchEnabled) {
                        controller?.setTorchEnabled(false)
                        torchEnabled = false
                        ServiceStateRepository.setTorchEnabled(false)
                    }
                }

                LaunchedEffect(settings.antiTamperEnabled, isMonitoring, bgServiceRunning) {
                    if (!settings.antiTamperEnabled) return@LaunchedEffect
                    if (!isMonitoring || bgServiceRunning) return@LaunchedEffect
                    while (isActive) {
                        MonitoringStateStore.heartbeat(context)
                        delay(30_000)
                    }
                }

                val uiIsMonitoring = if (bgServiceRunning) true else isMonitoring
                val uiIsRecording = if (bgServiceRunning) bgServiceState.status == MonitoringStatus.RECORDING else isRecording
                val uiMotionAvg = if (bgServiceRunning) bgServiceState.motionRatioAvg else motionAvg
                val uiTorchEnabled = if (bgServiceRunning) bgTorchEnabled else torchEnabled
                val uiTorchAvailable = if (bgServiceRunning) bgTorchAvailable else torchAvailable
                val uiLastFile = bgServiceState.lastSavedFile ?: lastFile

                LaunchedEffect(uiLastFile, settings.storageFolderName) {
                    refreshRecordings()
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    MainScreen(
                        modifier = Modifier.fillMaxSize(),
                        isMonitoring = uiIsMonitoring,
                        isRecording = uiIsRecording,
                        isBackgroundMonitoring = isBackgroundMonitoring || bgServiceRunning,
                        bgPreviewBitmap = bgPreviewBitmap,
                        coins = coins,
                        adReady = adReady,
                        adLoading = adLoading,
                        adError = adError,
                        torchEnabled = uiTorchEnabled,
                        torchAvailable = uiTorchAvailable,
                        torchUiEnabled = settings.torchUiEnabled,
                        scheduleEnabled = settings.scheduleEnabled,
                        scheduleStartMinutes = settings.scheduleStartMinutes,
                        scheduleEndMinutes = settings.scheduleEndMinutes,
                        motionRatio = uiMotionAvg,
                        motionThreshold = settings.motionRatioThreshold,
                        useBackCamera = useBackCamera,
                        lastFile = uiLastFile,
                        recordings = recordings,
                        errorMessage = lastError,
                        logs = logs,
                        missingPermissions = missingPermissions(),
                        requestPermissions = { requestPerms() },
                        onStartMonitoring = { startMonitoring() },
                        onStopMonitoring = {
                            if (bgServiceRunning || isBackgroundMonitoring) {
                                stopBackgroundMonitoring()
                            } else {
                                stopMonitoring()
                            }
                        },
                        onStartBackground = { startBackgroundMonitoring() },
                        onStopBackground = { stopBackgroundMonitoring() },
                        onToggleCamera = {
                            val nextCam = !useBackCamera
                            applySettings(settings.copy(useBackCamera = nextCam))
                            if (bgServiceRunning) {
                                val switchIntent = Intent(context, BackgroundMonitorService::class.java).apply {
                                    action = BackgroundMonitorService.ACTION_SWITCH_CAMERA
                                    putExtra(BackgroundMonitorService.EXTRA_USE_BACK, nextCam)
                                    putExtra(BackgroundMonitorService.EXTRA_RECORD_AUDIO, recordAudio)
                                }
                                context.startService(switchIntent)
                                addSessionLog("Ganti kamera (BG Mode): ${if (nextCam) "Belakang" else "Depan"}")
                            } else {
                                if (torchEnabled) {
                                    controller?.setTorchEnabled(false)
                                    torchEnabled = false
                                    ServiceStateRepository.setTorchEnabled(false)
                                }
                                bindCamera(isMonitoring)
                            }
                        },
                        onToggleTorch = {
                            if (bgServiceRunning) {
                                val torchIntent = Intent(context, BackgroundMonitorService::class.java).apply {
                                    action = BackgroundMonitorService.ACTION_TOGGLE_TORCH
                                }
                                context.startService(torchIntent)
                            } else {
                                val next = !torchEnabled
                                val updated = controller?.setTorchEnabled(next) == true
                                if (updated) {
                                    torchEnabled = next
                                    ServiceStateRepository.setTorchEnabled(next)
                                }
                            }
                        },
                        onOpenSettings = { showSettings = true },
                        onScheduleStartChange = { minutes ->
                            applySettings(settings.copy(scheduleStartMinutes = minutes))
                        },
                        onScheduleEndChange = { minutes ->
                            applySettings(settings.copy(scheduleEndMinutes = minutes))
                        },
                        onShareLastVideo = { path -> shareVideo(path) },
                        onPlayVideo = { path -> playVideo(path) },
                        onRefreshRecordings = { refreshRecordings() },
                        onClearLogs = { logs.clear() },
                        onPreviewReady = { provider ->
                            if (previewProvider === provider) return@MainScreen
                            previewProvider = provider
                            MonitoringStateStore.setPreviewActive(context, true)
                            ServiceStateRepository.setPreviewActive(true)
                            val bgActive = bgServiceRunning || ServiceStateRepository.isBackgroundServiceRunning.value
                            if (!bgActive && !bindingInProgress && !isBackgroundMonitoring) {
                                bindCamera(isMonitoring)
                            }
                        },
                        onWatchAd = {
                            rewardedAdManager.show(this@MainActivity)
                        },
                        onRefreshAd = {
                            adLoading = true
                            adError = null
                            rewardedAdManager.loadAd(force = true)
                        }
                    )
                    AnimatedVisibility(
                        visible = showSettings,
                        enter = slideInHorizontally(initialOffsetX = { it / 4 }) + fadeIn(),
                        exit = slideOutHorizontally(targetOffsetX = { it / 4 }) + fadeOut()
                    ) {
                        SettingsScreen(
                            settings = settings,
                            onSettingsChange = { applySettings(it) },
                            onBack = { showSettings = false }
                        )
                    }
                }
            }
        }
    }
}

private fun loadRecentRecordings(context: Context, storageFolderName: String): List<RecordedVideoItem> {
    val folderName = storageFolderName.ifBlank { "MotionRecorder" }
    val results = mutableListOf<RecordedVideoItem>()

    val privateDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), folderName)
    if (privateDir.exists() && privateDir.isDirectory) {
        privateDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".mp4", ignoreCase = true) && it.length() > 0L }
            ?.forEach { file ->
                results.add(
                    RecordedVideoItem(
                        id = "file:${file.name}",
                        name = file.name,
                        pathOrUri = file.absolutePath,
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
            context.contentResolver.query(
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
                    if (size <= 0L) continue
                    val modMs = cursor.getLong(modCol) * 1000L
                    val contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, mediaId)
                    results.add(
                        RecordedVideoItem(
                            id = "ms:$mediaId",
                            name = name,
                            pathOrUri = contentUri.toString(),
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

private fun ComponentActivity.resolveVideoUri(pathOrUri: String): Uri? {
    if (pathOrUri.startsWith("content://")) {
        return Uri.parse(pathOrUri)
    }
    val file = File(pathOrUri)
    if (file.exists()) {
        return try {
            val authority = "${applicationContext.packageName}.fileprovider"
            androidx.core.content.FileProvider.getUriForFile(this, authority, file)
        } catch (_: Exception) {
            null
        }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val fileName = File(pathOrUri).name
        try {
            contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Video.Media._ID),
                "${MediaStore.Video.Media.DISPLAY_NAME} = ?",
                arrayOf(fileName),
                "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    return ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                }
            }
        } catch (_: Exception) {
        }
    }
    return null
}

private fun ComponentActivity.shareVideo(pathOrUri: String) {
    val uri = resolveVideoUri(pathOrUri) ?: return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "video/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        startActivity(Intent.createChooser(intent, "Bagikan video"))
    } catch (_: Exception) {
    }
}

private fun ComponentActivity.playVideo(pathOrUri: String) {
    val uri = resolveVideoUri(pathOrUri) ?: return
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "video/mp4")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        startActivity(intent)
    } catch (_: Exception) {
    }
}
