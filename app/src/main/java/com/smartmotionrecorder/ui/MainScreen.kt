package com.smartmotionrecorder.ui

import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.smartmotionrecorder.ui.components.AppScreenBackground
import com.smartmotionrecorder.ui.components.CoinPillBadge
import com.smartmotionrecorder.ui.components.SectionCard
import com.smartmotionrecorder.ui.components.StatusPill
import com.smartmotionrecorder.ui.theme.AppColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RecordedVideoItem(
    val id: String,
    val name: String,
    val pathOrUri: String,
    val sizeBytes: Long,
    val modifiedMs: Long
)

@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    isMonitoring: Boolean,
    isRecording: Boolean,
    isBackgroundMonitoring: Boolean,
    bgPreviewBitmap: ImageBitmap? = null,
    coins: Int,
    adReady: Boolean,
    adLoading: Boolean,
    adError: String? = null,
    torchEnabled: Boolean,
    torchAvailable: Boolean,
    torchUiEnabled: Boolean,
    scheduleEnabled: Boolean,
    scheduleStartMinutes: Int,
    scheduleEndMinutes: Int,
    motionRatio: Float,
    motionThreshold: Float = 0.03f,
    useBackCamera: Boolean = true,
    lastFile: String?,
    recordings: List<RecordedVideoItem> = emptyList(),
    errorMessage: String?,
    logs: List<String>,
    missingPermissions: List<String>,
    requestPermissions: () -> Unit,
    onStartMonitoring: () -> Unit,
    onStopMonitoring: () -> Unit,
    onStartBackground: () -> Unit,
    onStopBackground: () -> Unit,
    onToggleCamera: () -> Unit,
    onToggleTorch: () -> Unit,
    onOpenSettings: () -> Unit,
    onScheduleStartChange: (Int) -> Unit,
    onScheduleEndChange: (Int) -> Unit,
    onShareLastVideo: (String) -> Unit,
    onPlayVideo: (String) -> Unit = {},
    onRefreshRecordings: () -> Unit = {},
    onClearLogs: () -> Unit = {},
    onPreviewReady: (androidx.camera.core.Preview.SurfaceProvider) -> Unit,
    onWatchAd: () -> Unit,
    onRefreshAd: () -> Unit
) {
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    var showAdConfirm by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var selectedHubTab by remember { mutableStateOf(0) } // 0 = Log, 1 = Rekaman

    val (statusLabel, statusAccent, statusContainer, shouldPulse) = when {
        isRecording -> Quadruple("RECORDING", AppColors.StatusRecording, AppColors.StatusRecordingContainer, true)
        isMonitoring -> Quadruple("MONITORING", AppColors.StatusMonitoring, AppColors.StatusMonitoringContainer, true)
        isBackgroundMonitoring -> Quadruple("BG MODE", AppColors.IndigoSecondary, AppColors.IndigoContainer, true)
        else -> Quadruple("SIAGA", AppColors.StatusIdle, AppColors.StatusIdleContainer, false)
    }

    AppScreenBackground(modifier = modifier) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                TopHeaderBar(
                    coins = coins,
                    adReady = adReady,
                    adLoading = adLoading,
                    onAddCoinClick = { showAdConfirm = true },
                    onOpenSettings = onOpenSettings
                )
            }

            if (missingPermissions.isNotEmpty()) {
                item {
                    PermissionWarningBanner(onGrantClick = requestPermissions)
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                item {
                    ErrorBanner(message = errorMessage)
                }
            }

            item {
                CameraViewportCard(
                    statusLabel = statusLabel,
                    statusAccent = statusAccent,
                    statusContainer = statusContainer,
                    shouldPulse = shouldPulse,
                    useBackCamera = useBackCamera,
                    isBackgroundMonitoring = isBackgroundMonitoring,
                    bgPreviewBitmap = bgPreviewBitmap,
                    torchUiEnabled = torchUiEnabled,
                    torchEnabled = torchEnabled,
                    torchAvailable = torchAvailable,
                    permissionsGranted = missingPermissions.isEmpty(),
                    motionRatio = motionRatio,
                    motionThreshold = motionThreshold,
                    onToggleTorch = onToggleTorch,
                    onToggleCamera = onToggleCamera,
                    onPreviewReady = onPreviewReady
                )
            }

            item {
                ControlDeck(
                    isMonitoring = isMonitoring,
                    isBackgroundMonitoring = isBackgroundMonitoring,
                    onStartMonitoring = onStartMonitoring,
                    onStopMonitoring = onStopMonitoring,
                    onStartBackground = onStartBackground,
                    onStopBackground = onStopBackground
                )
            }

            if (scheduleEnabled) {
                item {
                    ScheduleControlCard(
                        startMinutes = scheduleStartMinutes,
                        endMinutes = scheduleEndMinutes,
                        is24Hour = is24Hour,
                        onStartChange = onScheduleStartChange,
                        onEndChange = onScheduleEndChange
                    )
                }
            }

            item {
                CompactActivityHubCard(
                    selectedTab = selectedHubTab,
                    onTabSelected = { tab ->
                        selectedHubTab = tab
                        if (tab == 1) onRefreshRecordings()
                    },
                    lastFile = lastFile,
                    recordings = recordings,
                    logs = logs,
                    onPlayVideo = onPlayVideo,
                    onShareVideo = onShareLastVideo,
                    onOpenFullSheet = {
                        onRefreshRecordings()
                        showHistorySheet = true
                    }
                )
            }
        }

        if (showHistorySheet) {
            ActivityHistoryBottomSheet(
                initialTab = selectedHubTab,
                logs = logs,
                recordings = recordings,
                onDismiss = { showHistorySheet = false },
                onClearLogs = onClearLogs,
                onPlayVideo = onPlayVideo,
                onShareVideo = onShareLastVideo,
                onRefreshRecordings = onRefreshRecordings
            )
        }

        if (showAdConfirm) {
            CoinRewardDialog(
                adReady = adReady,
                adLoading = adLoading,
                adError = adError,
                onDismiss = { showAdConfirm = false },
                onWatchAd = {
                    showAdConfirm = false
                    onWatchAd()
                },
                onRefreshAd = {
                    onRefreshAd()
                }
            )
        }
    }
}

@Composable
private fun TopHeaderBar(
    coins: Int,
    adReady: Boolean,
    adLoading: Boolean,
    onAddCoinClick: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AppColors.CyanContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Videocam,
                    contentDescription = null,
                    tint = AppColors.CyanPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column {
                Text(
                    text = "Smart Motion",
                    style = MaterialTheme.typography.titleLarge,
                    color = AppColors.TextPrimary
                )
                Text(
                    text = "Detektor Gerak Pintar",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CoinPillBadge(
                coins = coins,
                adReady = adReady,
                adLoading = adLoading,
                onAddClick = onAddCoinClick
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = AppColors.SurfaceCardElevated,
                border = BorderStroke(1.dp, AppColors.SurfaceBorder)
            ) {
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Pengaturan",
                        tint = AppColors.TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionWarningBanner(onGrantClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = AppColors.WarningAmberContainer,
        border = BorderStroke(1.dp, AppColors.WarningAmber.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = AppColors.WarningAmber,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Izin diperlukan",
                    style = MaterialTheme.typography.titleSmall,
                    color = AppColors.TextPrimary
                )
                Text(
                    text = "Aktifkan akses kamera, mikrofon, dan notifikasi untuk mulai merekam.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary
                )
            }
            Button(
                onClick = onGrantClick,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.WarningAmber,
                    contentColor = AppColors.OnWarningAmber
                )
            ) {
                Text("Izinkan", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = AppColors.StatusRecordingContainer,
        border = BorderStroke(1.dp, AppColors.StatusRecording.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = AppColors.StatusRecording,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextPrimary
            )
        }
    }
}

@Composable
private fun CameraViewportCard(
    statusLabel: String,
    statusAccent: Color,
    statusContainer: Color,
    shouldPulse: Boolean,
    useBackCamera: Boolean,
    isBackgroundMonitoring: Boolean,
    bgPreviewBitmap: ImageBitmap?,
    torchUiEnabled: Boolean,
    torchEnabled: Boolean,
    torchAvailable: Boolean,
    permissionsGranted: Boolean,
    motionRatio: Float,
    motionThreshold: Float,
    onToggleTorch: () -> Unit,
    onToggleCamera: () -> Unit,
    onPreviewReady: (androidx.camera.core.Preview.SurfaceProvider) -> Unit
) {
    val context = LocalContext.current
    val borderColor by animateColorAsState(
        targetValue = if (statusAccent == AppColors.StatusIdle) AppColors.SurfaceBorder else statusAccent.copy(alpha = 0.7f),
        animationSpec = tween(300),
        label = "viewport_border"
    )

    val maxScale = (motionThreshold * 3f).coerceAtLeast(0.12f)
    val normalizedMotion = (motionRatio / maxScale).coerceIn(0f, 1f)
    val animatedMotion by animateFloatAsState(
        targetValue = normalizedMotion,
        animationSpec = tween(180),
        label = "motion_bar"
    )
    val meterColor by animateColorAsState(
        targetValue = when {
            motionRatio >= motionThreshold -> AppColors.StatusRecording
            motionRatio >= motionThreshold * 0.65f -> AppColors.WarningAmber
            else -> AppColors.CyanPrimary
        },
        animationSpec = tween(200),
        label = "meter_color"
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(370.dp),
        shape = RoundedCornerShape(24.dp),
        color = Color.Black,
        border = BorderStroke(1.5.dp, borderColor)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (isBackgroundMonitoring) {
                if (bgPreviewBitmap != null) {
                    Image(
                        bitmap = bgPreviewBitmap,
                        contentDescription = "Pratinjau Background Mode",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Kamera aktif di layanan latar belakang...",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextSecondary
                        )
                    }
                }
            } else {
                AndroidView(
                    factory = {
                        PreviewView(context).apply {
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            onPreviewReady(surfaceProvider)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    update = { view -> onPreviewReady(view.surfaceProvider) }
                )
            }

            // Top HUD scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(AppColors.HudScrim, Color.Transparent)
                        )
                    )
            )

            // Top HUD controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill(
                        label = statusLabel,
                        accentColor = statusAccent,
                        containerColor = statusContainer,
                        pulse = shouldPulse
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = AppColors.HudScrim,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                    ) {
                        Text(
                            text = if (useBackCamera) "Belakang" else "Depan",
                            style = MaterialTheme.typography.labelSmall,
                            color = AppColors.TextPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (torchUiEnabled) {
                        val torchActive = torchEnabled && torchAvailable
                        Surface(
                            shape = CircleShape,
                            color = if (torchActive) AppColors.WarningAmberContainer else AppColors.HudScrim,
                            border = BorderStroke(
                                1.dp,
                                if (torchActive) AppColors.WarningAmber else Color.White.copy(alpha = 0.16f)
                            )
                        ) {
                            IconButton(
                                onClick = onToggleTorch,
                                enabled = torchAvailable && permissionsGranted,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (torchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                                    contentDescription = "Senter",
                                    tint = when {
                                        !torchAvailable -> AppColors.TextMuted
                                        torchEnabled -> AppColors.WarningAmber
                                        else -> AppColors.TextPrimary
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = AppColors.HudScrim,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                    ) {
                        IconButton(
                            onClick = onToggleCamera,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FlipCameraAndroid,
                                contentDescription = "Ganti Kamera",
                                tint = AppColors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            if (!permissionsGranted) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = AppColors.HudScrim,
                    border = BorderStroke(1.dp, AppColors.WarningAmber.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "Pratinjau kamera menunggu izin kamera & audio",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.WarningAmber,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            // Bottom Motion Telemetry HUD
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, AppColors.HudScrim, AppColors.ObsidianBg.copy(alpha = 0.92f))
                        )
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Intensitas Gerakan",
                            style = MaterialTheme.typography.labelMedium,
                            color = AppColors.TextSecondary
                        )
                        Text(
                            text = "${"%.3f".format(motionRatio)} / ${"%.3f".format(motionThreshold)}",
                            style = MaterialTheme.typography.labelMedium.merge(
                                TextStyle(fontFeatureSettings = "tnum")
                            ),
                            color = AppColors.TextPrimary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedMotion)
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(meterColor)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlDeck(
    isMonitoring: Boolean,
    isBackgroundMonitoring: Boolean,
    onStartMonitoring: () -> Unit,
    onStopMonitoring: () -> Unit,
    onStartBackground: () -> Unit,
    onStopBackground: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(14.dp),
            onClick = { if (isMonitoring) onStopMonitoring() else onStartMonitoring() },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isMonitoring) AppColors.StatusRecording else AppColors.CyanPrimary,
                contentColor = if (isMonitoring) AppColors.OnStatusRecording else AppColors.OnCyanPrimary
            )
        ) {
            Icon(
                imageVector = if (isMonitoring) Icons.Default.Stop else Icons.Default.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isMonitoring) "Hentikan Monitoring" else "Mulai Monitoring",
                style = MaterialTheme.typography.labelLarge
            )
            if (!isMonitoring) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = AppColors.OnCyanPrimary.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "-1 koin",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.OnCyanPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }

        OutlinedButton(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(14.dp),
            onClick = { if (isBackgroundMonitoring) onStopBackground() else onStartBackground() },
            border = BorderStroke(
                1.dp,
                if (isBackgroundMonitoring) AppColors.IndigoSecondary else AppColors.SurfaceBorder
            ),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = if (isBackgroundMonitoring) AppColors.IndigoContainer else AppColors.SurfaceCard,
                contentColor = if (isBackgroundMonitoring) AppColors.OnIndigoContainer else AppColors.TextPrimary
            )
        ) {
            Icon(
                imageVector = Icons.Default.Layers,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = AppColors.IndigoSecondary
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (isBackgroundMonitoring) "Hentikan Latar Belakang (BG)" else "Monitor Latar Belakang (BG)",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ScheduleControlCard(
    startMinutes: Int,
    endMinutes: Int,
    is24Hour: Boolean,
    onStartChange: (Int) -> Unit,
    onEndChange: (Int) -> Unit
) {
    val context = LocalContext.current
    val showPicker = { minutes: Int, onSelected: (Int) -> Unit ->
        TimePickerDialog(
            context,
            { _, h, m -> onSelected(h * 60 + m) },
            minutes / 60,
            minutes % 60,
            is24Hour
        ).show()
    }

    SectionCard(
        title = "Jadwal Otomatis",
        subtitle = "Ketuk jam untuk mengubah rentang aktif",
        icon = Icons.Default.Schedule,
        iconTint = AppColors.IndigoSecondary
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TimeChip(
                label = "Mulai",
                timeText = formatMinutes(startMinutes),
                modifier = Modifier.weight(1f)
            ) {
                showPicker(startMinutes, onStartChange)
            }
            TimeChip(
                label = "Selesai",
                timeText = formatMinutes(endMinutes),
                modifier = Modifier.weight(1f)
            ) {
                showPicker(endMinutes, onEndChange)
            }
        }
    }
}

@Composable
private fun TimeChip(
    label: String,
    timeText: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = AppColors.SurfaceCardElevated,
        border = BorderStroke(1.dp, AppColors.SurfaceBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextSecondary
            )
            Text(
                text = timeText,
                style = MaterialTheme.typography.titleSmall.merge(
                    TextStyle(fontFeatureSettings = "tnum")
                ),
                color = AppColors.IndigoSecondary
            )
        }
    }
}

@Composable
private fun CompactActivityHubCard(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    lastFile: String?,
    recordings: List<RecordedVideoItem>,
    logs: List<String>,
    onPlayVideo: (String) -> Unit,
    onShareVideo: (String) -> Unit,
    onOpenFullSheet: () -> Unit
) {
    val previewLogs = remember(logs.size, logs.lastOrNull()) { logs.asReversed().take(3) }
    val latestPath = lastFile ?: recordings.firstOrNull()?.pathOrUri
    val latestName = remember(latestPath, recordings.firstOrNull()?.name) {
        when {
            lastFile != null -> File(lastFile).name
            recordings.isNotEmpty() -> recordings.first().name
            else -> null
        }
    }

    SectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HubTabChip(
                    label = if (logs.isEmpty()) "Log" else "Log (${logs.size})",
                    icon = Icons.Default.History,
                    selected = selectedTab == 0,
                    accentColor = AppColors.StatusMonitoring,
                    onClick = { onTabSelected(0) }
                )
                HubTabChip(
                    label = if (recordings.isEmpty()) "Rekaman" else "Rekaman (${recordings.size})",
                    icon = Icons.Default.Movie,
                    selected = selectedTab == 1,
                    accentColor = AppColors.CyanPrimary,
                    onClick = { onTabSelected(1) }
                )
            }

            IconButton(
                onClick = onOpenFullSheet,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.OpenInFull,
                    contentDescription = "Lihat semua riwayat",
                    tint = AppColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Divider(color = AppColors.SurfaceBorderSubtle)

        if (selectedTab == 0) {
            if (previewLogs.isEmpty()) {
                Text(
                    text = "Belum ada aktivitas tercatat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextMuted
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    previewLogs.forEachIndexed { index, entry ->
                        LogEntryRow(entry = entry, maxLines = 2)
                        if (index < previewLogs.lastIndex) {
                            Divider(color = AppColors.SurfaceBorderSubtle)
                        }
                    }
                    if (logs.size > 3) {
                        TextButton(
                            onClick = onOpenFullSheet,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(
                                text = "Lihat semua (${logs.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = AppColors.CyanPrimary
                            )
                        }
                    }
                }
            }
        } else {
            if (latestPath != null && latestName != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = latestName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = AppColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (recordings.size > 1) {
                                "${recordings.size} video tersimpan · ketuk lihat semua"
                            } else {
                                "Siap diputar atau dibagikan"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextSecondary
                        )
                    }
                    IconButton(
                        onClick = { onPlayVideo(latestPath) },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(AppColors.SurfaceCardElevated)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayCircleOutline,
                            contentDescription = "Putar",
                            tint = AppColors.CyanPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = { onShareVideo(latestPath) },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(AppColors.CyanContainer)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Bagikan",
                            tint = AppColors.OnCyanContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (recordings.size > 1) {
                    TextButton(
                        onClick = onOpenFullSheet,
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text(
                            text = "Lihat semua rekaman (${recordings.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = AppColors.CyanPrimary
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Belum ada video pada sesi ini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted
                    )
                    TextButton(
                        onClick = onOpenFullSheet,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = "Cek Folder",
                            style = MaterialTheme.typography.labelMedium,
                            color = AppColors.CyanPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HubTabChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) accentColor.copy(alpha = 0.16f) else AppColors.SurfaceInput,
        border = BorderStroke(
            1.dp,
            if (selected) accentColor.copy(alpha = 0.5f) else AppColors.SurfaceBorderSubtle
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accentColor else AppColors.TextMuted,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary
            )
        }
    }
}

@Composable
private fun LogEntryRow(entry: String, maxLines: Int = Int.MAX_VALUE) {
    val dotColor = when {
        entry.contains("Error", ignoreCase = true) ||
            entry.contains("gagal", ignoreCase = true) -> AppColors.StatusRecording
        entry.contains("Recording started", ignoreCase = true) -> AppColors.StatusRecording
        entry.contains("Motion", ignoreCase = true) -> AppColors.CyanPrimary
        entry.contains("Monitoring", ignoreCase = true) -> AppColors.StatusMonitoring
        else -> AppColors.TextMuted
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = entry,
            style = MaterialTheme.typography.bodySmall,
            color = AppColors.TextPrimary,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActivityHistoryBottomSheet(
    initialTab: Int,
    logs: List<String>,
    recordings: List<RecordedVideoItem>,
    onDismiss: () -> Unit,
    onClearLogs: () -> Unit,
    onPlayVideo: (String) -> Unit,
    onShareVideo: (String) -> Unit,
    onRefreshRecordings: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var sheetTab by remember(initialTab) { mutableStateOf(initialTab) }
    var logFilter by remember { mutableStateOf(0) } // 0 = Semua, 1 = Error, 2 = Gerakan/Rekam

    val filteredLogs = remember(logs.size, logs.lastOrNull(), logFilter) {
        val reversed = logs.asReversed()
        when (logFilter) {
            1 -> reversed.filter {
                it.contains("Error", ignoreCase = true) || it.contains("gagal", ignoreCase = true)
            }
            2 -> reversed.filter {
                it.contains("Motion", ignoreCase = true) || it.contains("Recording", ignoreCase = true)
            }
            else -> reversed
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AppColors.SurfaceCardElevated,
        contentColor = AppColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HubTabChip(
                        label = "Log (${logs.size})",
                        icon = Icons.Default.History,
                        selected = sheetTab == 0,
                        accentColor = AppColors.StatusMonitoring,
                        onClick = { sheetTab = 0 }
                    )
                    HubTabChip(
                        label = "Rekaman (${recordings.size})",
                        icon = Icons.Default.Movie,
                        selected = sheetTab == 1,
                        accentColor = AppColors.CyanPrimary,
                        onClick = {
                            sheetTab = 1
                            onRefreshRecordings()
                        }
                    )
                }
                if (sheetTab == 0 && logs.isNotEmpty()) {
                    TextButton(onClick = onClearLogs) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = null,
                            tint = AppColors.StatusRecording,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Bersihkan", color = AppColors.StatusRecording, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            if (sheetTab == 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Semua", "Error", "Gerakan & Rekam").forEachIndexed { idx, title ->
                        val active = logFilter == idx
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { logFilter = idx },
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) AppColors.CyanContainer else AppColors.SurfaceInput,
                            border = BorderStroke(
                                1.dp,
                                if (active) AppColors.CyanPrimary else AppColors.SurfaceBorderSubtle
                            )
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) AppColors.OnCyanContainer else AppColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                if (filteredLogs.isEmpty()) {
                    Text(
                        text = "Tidak ada log untuk filter ini.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(filteredLogs) { index, entry ->
                            LogEntryRow(entry = entry)
                            if (index < filteredLogs.lastIndex) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Divider(color = AppColors.SurfaceBorderSubtle)
                            }
                        }
                    }
                }
            } else {
                if (recordings.isEmpty()) {
                    Text(
                        text = "Belum ada video tersimpan di folder rekaman.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextMuted,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(recordings) { _, item ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = AppColors.SurfaceInput,
                                border = BorderStroke(1.dp, AppColors.SurfaceBorderSubtle)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = AppColors.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatFileSize(item.sizeBytes)} · ${formatTimestamp(item.modifiedMs)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = AppColors.TextSecondary
                                        )
                                    }
                                    IconButton(
                                        onClick = { onPlayVideo(item.pathOrUri) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayCircleOutline,
                                            contentDescription = "Putar",
                                            tint = AppColors.CyanPrimary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onShareVideo(item.pathOrUri) },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Share,
                                            contentDescription = "Bagikan",
                                            tint = AppColors.TextPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    if (bytes < 1024L * 1024L) return "${bytes / 1024L} KB"
    return "%.1f MB".format(bytes / (1024f * 1024f))
}

private fun formatTimestamp(ms: Long): String {
    if (ms <= 0L) return "-"
    return SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date(ms))
}

@Composable
private fun CoinRewardDialog(
    adReady: Boolean,
    adLoading: Boolean,
    adError: String?,
    onDismiss: () -> Unit,
    onWatchAd: () -> Unit,
    onRefreshAd: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.SurfaceCardElevated,
        titleContentColor = AppColors.TextPrimary,
        textContentColor = AppColors.TextSecondary,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = "Tambah Koin",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = when {
                        adReady -> "Iklan demo AdMob siap. Tonton iklan singkat untuk mendapatkan +5 koin monitoring?"
                        adLoading -> "Sedang memuat iklan demo AdMob. Mohon tunggu sebentar..."
                        !adError.isNullOrBlank() -> adError
                        else -> "Iklan belum dimuat. Tekan Muat Ulang untuk meminta iklan demo AdMob."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                if (adLoading && !adReady) {
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp)),
                        color = AppColors.CyanPrimary,
                        trackColor = AppColors.SurfaceInput
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (adReady) onWatchAd() else onRefreshAd()
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (adReady) AppColors.StatusMonitoring else AppColors.CyanPrimary,
                    contentColor = if (adReady) AppColors.OnStatusMonitoring else AppColors.OnCyanPrimary
                )
            ) {
                Text(
                    text = if (adReady) "Tonton Iklan" else "Muat Ulang",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", color = AppColors.TextSecondary)
            }
        }
    )
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)

private fun formatMinutes(totalMinutes: Int): String {
    val minutes = ((totalMinutes % (24 * 60)) + (24 * 60)) % (24 * 60)
    val hour = minutes / 60
    val minute = minutes % 60
    return "%02d:%02d".format(hour, minute)
}
