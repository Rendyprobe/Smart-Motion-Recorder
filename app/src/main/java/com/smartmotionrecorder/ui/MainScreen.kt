package com.smartmotionrecorder.ui

import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    isMonitoring: Boolean,
    isRecording: Boolean,
    isBackgroundMonitoring: Boolean,
    coins: Int,
    adReady: Boolean,
    adLoading: Boolean,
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
    onPreviewReady: (androidx.camera.core.Preview.SurfaceProvider) -> Unit,
    onWatchAd: () -> Unit,
    onRefreshAd: () -> Unit
) {
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    var showAdConfirm by remember { mutableStateOf(false) }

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
                    onStopBackground = onStopBackground,
                    onToggleCamera = onToggleCamera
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
                LatestRecordingCard(
                    lastFile = lastFile,
                    onShareClick = onShareLastVideo
                )
            }

            item {
                ActivityLogCard(logs = logs)
            }
        }

        if (showAdConfirm) {
            CoinRewardDialog(
                adReady = adReady,
                adLoading = adLoading,
                onDismiss = { showAdConfirm = false },
                onConfirm = {
                    showAdConfirm = false
                    if (adReady && !adLoading) {
                        onWatchAd()
                    } else if (!adLoading) {
                        onRefreshAd()
                    }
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
    onStopBackground: () -> Unit,
    onToggleCamera: () -> Unit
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp),
                onClick = onToggleCamera,
                border = BorderStroke(1.dp, AppColors.SurfaceBorder),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = AppColors.SurfaceCard,
                    contentColor = AppColors.TextPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Default.FlipCameraAndroid,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = AppColors.CyanPrimary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Ganti Kamera",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }

            OutlinedButton(
                modifier = Modifier
                    .weight(1f)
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
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBackgroundMonitoring) "Hentikan BG" else "Mode BG",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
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
private fun LatestRecordingCard(
    lastFile: String?,
    onShareClick: (String) -> Unit
) {
    SectionCard(
        title = "Rekaman Terakhir",
        icon = Icons.Default.Movie,
        iconTint = AppColors.CyanPrimary
    ) {
        if (lastFile != null) {
            val fileName = remember(lastFile) { File(lastFile).name }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = AppColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Siap dibagikan atau diputar",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextSecondary
                    )
                }
                Button(
                    onClick = { onShareClick(lastFile) },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AppColors.CyanContainer,
                        contentColor = AppColors.OnCyanContainer
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Bagikan", style = MaterialTheme.typography.labelMedium)
                }
            }
        } else {
            Text(
                text = "Belum ada video yang terekam pada sesi ini.",
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextMuted
            )
        }
    }
}

@Composable
private fun ActivityLogCard(logs: List<String>) {
    val recentLogs = remember(logs.size) { logs.asReversed().take(25) }
    SectionCard(
        title = "Log Aktivitas",
        subtitle = if (logs.isEmpty()) "Menunggu event kamera" else "${logs.size} catatan sesi",
        icon = Icons.Default.History,
        iconTint = AppColors.StatusMonitoring
    ) {
        if (recentLogs.isEmpty()) {
            Text(
                text = "Belum ada aktivitas tercatat.",
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextMuted
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recentLogs.forEachIndexed { index, entry ->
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
                            color = AppColors.TextPrimary
                        )
                    }
                    if (index < recentLogs.lastIndex) {
                        Divider(color = AppColors.SurfaceBorderSubtle)
                    }
                }
            }
        }
    }
}

@Composable
private fun CoinRewardDialog(
    adReady: Boolean,
    adLoading: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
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
            Text(
                text = when {
                    adReady -> "Tonton iklan singkat untuk mendapatkan +5 koin monitoring?"
                    adLoading -> "Iklan sedang dimuat. Mohon tunggu sebentar."
                    else -> "Iklan belum tersedia saat ini. Muat ulang iklan?"
                },
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AppColors.CyanPrimary,
                    contentColor = AppColors.OnCyanPrimary
                )
            ) {
                Text(
                    text = when {
                        adReady -> "Tonton Iklan"
                        adLoading -> "Tutup"
                        else -> "Muat Ulang"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = AppColors.TextSecondary)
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
