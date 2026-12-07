package com.smartmotionrecorder.data

import androidx.camera.core.Preview
import com.smartmotionrecorder.util.LogBuffer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

sealed class RemoteCommand {
    data class StartMonitoring(val useCoinAlreadySpent: Boolean = true) : RemoteCommand()
    data object StopMonitoring : RemoteCommand()
    data object SwitchCamera : RemoteCommand()
    data object ToggleTorch : RemoteCommand()
    data object SettingsUpdated : RemoteCommand()
}

object ServiceStateRepository {
    private val _serviceState = MutableStateFlow(ServiceState())
    val serviceState: StateFlow<ServiceState> = _serviceState.asStateFlow()

    private val _isBackgroundServiceRunning = MutableStateFlow(false)
    val isBackgroundServiceRunning: StateFlow<Boolean> = _isBackgroundServiceRunning.asStateFlow()

    private val _isForegroundMonitoring = MutableStateFlow(false)
    val isForegroundMonitoring: StateFlow<Boolean> = _isForegroundMonitoring.asStateFlow()

    private val _previewActive = MutableStateFlow(false)
    val previewActive: StateFlow<Boolean> = _previewActive.asStateFlow()

    private val _torchEnabled = MutableStateFlow(false)
    val torchEnabled: StateFlow<Boolean> = _torchEnabled.asStateFlow()

    private val _torchAvailable = MutableStateFlow(false)
    val torchAvailable: StateFlow<Boolean> = _torchAvailable.asStateFlow()

    private val _remoteCommands = MutableSharedFlow<RemoteCommand>(extraBufferCapacity = 16)
    val remoteCommands: SharedFlow<RemoteCommand> = _remoteCommands.asSharedFlow()

    @Volatile
    var stopSnapshotCameraHook: (() -> Unit)? = null

    private val logBuffer = LogBuffer()
    val logs = logBuffer.logs

    val previewSurfaceProvider = MutableStateFlow<Preview.SurfaceProvider?>(null)

    fun setStatus(status: MonitoringStatus) {
        _serviceState.update { it.copy(status = status) }
    }

    fun updateMotion(ratio: Float, ratioAvg: Float) {
        _serviceState.update { it.copy(motionRatio = ratio, motionRatioAvg = ratioAvg) }
    }

    fun setLastSavedFile(path: String?) {
        _serviceState.update { it.copy(lastSavedFile = path) }
    }

    fun setMessage(message: String?) {
        _serviceState.update { it.copy(message = message) }
        message?.let { logBuffer.add("Message: $it") }
    }

    fun addLog(message: String) {
        logBuffer.add(message)
    }

    fun setBackgroundServiceRunning(running: Boolean) {
        _isBackgroundServiceRunning.value = running
    }

    fun setForegroundMonitoring(monitoring: Boolean) {
        _isForegroundMonitoring.value = monitoring
    }

    fun setPreviewActive(active: Boolean) {
        _previewActive.value = active
    }

    fun setTorchState(enabled: Boolean, available: Boolean) {
        _torchEnabled.value = enabled
        _torchAvailable.value = available
    }

    fun setTorchEnabled(enabled: Boolean) {
        _torchEnabled.value = enabled
    }

    fun emitRemoteCommand(command: RemoteCommand) {
        _remoteCommands.tryEmit(command)
    }
}
