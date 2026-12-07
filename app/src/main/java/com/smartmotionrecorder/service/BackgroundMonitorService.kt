package com.smartmotionrecorder.service

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.smartmotionrecorder.camera.MotionCameraController
import com.smartmotionrecorder.data.MonitoringSettings
import com.smartmotionrecorder.data.MonitoringStatus
import com.smartmotionrecorder.data.ServiceStateRepository
import com.smartmotionrecorder.util.MonitoringStateStore
import com.smartmotionrecorder.util.NotificationUtil
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class BackgroundMonitorService : LifecycleService() {
    private var controller: MotionCameraController? = null
    private var useBackCamera: Boolean = true
    private var recordAudio: Boolean = true
    private var settings: MonitoringSettings = MonitoringSettings()
    private var heartbeatJob: Job? = null
    private var stoppedByUser: Boolean = false
    private var torchEnabled: Boolean = false
    private var lastNotificationMs: Long = 0L
    private var lastNotificationStatus: MonitoringStatus = MonitoringStatus.IDLE

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                stoppedByUser = false
                useBackCamera = intent.getBooleanExtra(EXTRA_USE_BACK, true)
                recordAudio = intent.getBooleanExtra(EXTRA_RECORD_AUDIO, true)
                settings = ServiceConfig.settings
                startForegroundFlow()
            }
            ACTION_SWITCH_CAMERA -> {
                useBackCamera = intent.getBooleanExtra(EXTRA_USE_BACK, useBackCamera)
                recordAudio = intent.getBooleanExtra(EXTRA_RECORD_AUDIO, recordAudio)
                settings = ServiceConfig.settings
                torchEnabled = false
                startForegroundFlow()
            }
            ACTION_TOGGLE_TORCH -> {
                val next = !torchEnabled
                if (controller?.setTorchEnabled(next) == true) {
                    torchEnabled = next
                    ServiceStateRepository.setTorchEnabled(next)
                    ServiceStateRepository.addLog(if (next) "Senter diaktifkan (bg)" else "Senter dimatikan (bg)")
                }
            }
            ACTION_UPDATE_SETTINGS -> {
                settings = ServiceConfig.settings
                lifecycleScope.launch {
                    controller?.start(
                        previewProvider = null,
                        useBackCamera = useBackCamera,
                        recordAudio = recordAudio,
                        settings = settings,
                        monitoringEnabled = true
                    )
                }
            }
            ACTION_STOP -> {
                stoppedByUser = true
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startForegroundFlow() {
        NotificationUtil.ensureChannel(this)
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, BackgroundMonitorService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        startForeground(
            NotificationUtil.NOTIFICATION_ID,
            NotificationUtil.buildNotification(
                context = this,
                status = MonitoringStatus.MONITORING,
                ratio = 0f,
                lastFile = ServiceStateRepository.serviceState.value.lastSavedFile,
                stopIntent = stopIntent
            )
        )
        lastNotificationStatus = MonitoringStatus.MONITORING
        lastNotificationMs = System.currentTimeMillis()
        MonitoringStateStore.markMonitoringStarted(this, "bg")
        ServiceStateRepository.setBackgroundServiceRunning(true)
        startHeartbeat()
        if (controller == null) {
            controller = MotionCameraController(
                context = this,
                lifecycleOwner = this,
                callback = object : MotionCameraController.Callback {
                    override fun onMotion(ratio: Float, avg: Float) {
                        ServiceStateRepository.updateMotion(ratio, avg)
                        val now = System.currentTimeMillis()
                        if (now - lastNotificationMs >= NOTIFICATION_THROTTLE_MS) {
                            lastNotificationMs = now
                            updateNotification(
                                ServiceStateRepository.serviceState.value.status,
                                avg,
                                ServiceStateRepository.serviceState.value.lastSavedFile
                            )
                        }
                    }

                    override fun onMotionTrigger() {
                        ServiceStateRepository.addLog("Motion detected (bg)")
                    }

                    override fun onRecordingStarted(path: String) {
                        ServiceStateRepository.setStatus(MonitoringStatus.RECORDING)
                        ServiceStateRepository.setLastSavedFile(path)
                        ServiceConfig.lastSavedFile = path
                        lastNotificationStatus = MonitoringStatus.RECORDING
                        lastNotificationMs = System.currentTimeMillis()
                        updateNotification(
                            MonitoringStatus.RECORDING,
                            ServiceStateRepository.serviceState.value.motionRatioAvg,
                            path
                        )
                        ServiceStateRepository.addLog("Recording started (bg): ${path.substringAfterLast('/')}")
                    }

                    override fun onRecordingStopped(path: String?) {
                        ServiceStateRepository.setStatus(MonitoringStatus.MONITORING)
                        lastNotificationStatus = MonitoringStatus.MONITORING
                        lastNotificationMs = System.currentTimeMillis()
                        updateNotification(
                            MonitoringStatus.MONITORING,
                            ServiceStateRepository.serviceState.value.motionRatioAvg,
                            path ?: ServiceStateRepository.serviceState.value.lastSavedFile
                        )
                        ServiceStateRepository.addLog("Recording stopped (bg)")
                    }

                    override fun onError(message: String) {
                        ServiceStateRepository.setMessage("Error: $message")
                        updateNotification(
                            ServiceStateRepository.serviceState.value.status,
                            ServiceStateRepository.serviceState.value.motionRatioAvg,
                            ServiceStateRepository.serviceState.value.lastSavedFile
                        )
                    }
                }
            )
        }
        ServiceStateRepository.setStatus(MonitoringStatus.MONITORING)
        lifecycleScope.launch {
            controller?.start(
                previewProvider = null, // bg mode tanpa preview
                useBackCamera = useBackCamera,
                recordAudio = recordAudio,
                settings = settings,
                monitoringEnabled = true
            )
            val hasFlash = controller?.hasFlashUnit() == true
            if (!hasFlash) {
                torchEnabled = false
            }
            ServiceStateRepository.setTorchState(torchEnabled && hasFlash, hasFlash)
        }
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = lifecycleScope.launch {
            while (isActive) {
                MonitoringStateStore.heartbeat(this@BackgroundMonitorService)
                delay(30_000)
            }
        }
    }

    private fun updateNotification(status: MonitoringStatus, ratio: Float, lastFile: String?) {
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, BackgroundMonitorService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationUtil.buildNotification(
            context = this,
            status = status,
            ratio = ratio,
            lastFile = lastFile,
            stopIntent = stopIntent
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        manager.notify(NotificationUtil.NOTIFICATION_ID, notif)
    }

    override fun onDestroy() {
        if (torchEnabled) {
            controller?.setTorchEnabled(false)
            torchEnabled = false
        }
        controller?.stop()
        heartbeatJob?.cancel()
        ServiceStateRepository.setBackgroundServiceRunning(false)
        ServiceStateRepository.setTorchState(enabled = false, available = false)
        ServiceStateRepository.updateMotion(0f, 0f)
        if (MonitoringStateStore.isExpected(this)) {
            if (stoppedByUser) {
                MonitoringStateStore.markMonitoringStopped(this, "manual", expectedStop = true)
                ServiceStateRepository.addLog("Stop monitoring (bg)")
            } else {
                MonitoringStateStore.markMonitoringStopped(this, "service_killed", expectedStop = false)
                if (settings.antiTamperEnabled) {
                    NotificationUtil.showTamperNotification(this, "Monitoring berhenti tiba-tiba")
                }
            }
        }
        ServiceStateRepository.setStatus(MonitoringStatus.IDLE)
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_THROTTLE_MS = 1500L
        const val ACTION_START = "com.smartmotionrecorder.action.START_BG"
        const val ACTION_SWITCH_CAMERA = "com.smartmotionrecorder.action.SWITCH_CAMERA"
        const val ACTION_TOGGLE_TORCH = "com.smartmotionrecorder.action.TOGGLE_TORCH"
        const val ACTION_UPDATE_SETTINGS = "com.smartmotionrecorder.action.UPDATE_SETTINGS_BG"
        const val ACTION_STOP = "com.smartmotionrecorder.action.STOP_BG"
        const val EXTRA_USE_BACK = "extra_use_back"
        const val EXTRA_RECORD_AUDIO = "extra_record_audio"
    }
}
