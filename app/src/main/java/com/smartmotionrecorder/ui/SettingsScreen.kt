package com.smartmotionrecorder.ui

import android.os.Build
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smartmotionrecorder.data.MonitoringSettings
import com.smartmotionrecorder.data.StorageMode
import com.smartmotionrecorder.ui.components.AppScreenBackground
import com.smartmotionrecorder.ui.components.SectionCard
import com.smartmotionrecorder.ui.components.SettingSliderRow
import com.smartmotionrecorder.ui.components.SettingToggleRow
import com.smartmotionrecorder.ui.theme.AppColors
import kotlinx.coroutines.launch
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

@Composable
fun SettingsScreen(
    settings: MonitoringSettings,
    onSettingsChange: (MonitoringSettings) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var showSyncInfo by remember { mutableStateOf(false) }
    var localIp by remember { mutableStateOf(getLocalIpAddress()) }
    var portInput by remember(settings.remoteControlPort) { mutableStateOf(settings.remoteControlPort.toString()) }
    var pinInput by remember(settings.remoteControlPin) { mutableStateOf(settings.remoteControlPin) }

    val saveDir = remember(settings.storageFolderName, settings.storageMode) {
        val folder = settings.storageFolderName.ifBlank { "MotionRecorder" }
        when (settings.storageMode) {
            StorageMode.APP_PRIVATE ->
                File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), folder).absolutePath
            StorageMode.PUBLIC_MEDIASTORE -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                "${Environment.DIRECTORY_MOVIES}/$folder"
            } else {
                File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), folder).absolutePath
            }
        }
    }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = AppColors.CyanPrimary,
        unfocusedBorderColor = AppColors.SurfaceBorder,
        focusedContainerColor = AppColors.SurfaceInput,
        unfocusedContainerColor = AppColors.SurfaceInput,
        focusedTextColor = AppColors.TextPrimary,
        unfocusedTextColor = AppColors.TextPrimary,
        focusedLabelColor = AppColors.CyanPrimary,
        unfocusedLabelColor = AppColors.TextSecondary,
        cursorColor = AppColors.CyanPrimary
    )

    AppScreenBackground {
        Scaffold(
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = AppColors.SurfaceCardElevated,
                        contentColor = AppColors.TextPrimary,
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            containerColor = Color.Transparent
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SettingsTopBar(onBack = onBack)

                // 1. Deteksi Gerakan
                SectionCard(
                    title = "Sensitivitas Deteksi",
                    subtitle = "Atur tingkat kepekaan sensor kamera",
                    icon = Icons.Default.Tune,
                    iconTint = AppColors.CyanPrimary
                ) {
                    SettingSliderRow(
                        label = "Ambang rasio gerakan",
                        valueText = "%.3f".format(settings.motionRatioThreshold),
                        value = settings.motionRatioThreshold,
                        range = 0.001f..0.2f,
                        steps = 0
                    ) { onSettingsChange(settings.copy(motionRatioThreshold = it)) }

                    Divider(color = AppColors.SurfaceBorderSubtle)

                    SettingSliderRow(
                        label = "Beda kecerahan piksel",
                        valueText = "${settings.pixelDiffThreshold}",
                        value = settings.pixelDiffThreshold.toFloat(),
                        range = 5f..80f,
                        steps = 15
                    ) { onSettingsChange(settings.copy(pixelDiffThreshold = it.toInt())) }

                    Divider(color = AppColors.SurfaceBorderSubtle)

                    SettingSliderRow(
                        label = "Frame beruntun pemicu",
                        valueText = "${settings.consecutiveMotionFrames} frame",
                        value = settings.consecutiveMotionFrames.toFloat(),
                        range = 1f..5f,
                        steps = 3
                    ) { onSettingsChange(settings.copy(consecutiveMotionFrames = it.toInt())) }

                    Divider(color = AppColors.SurfaceBorderSubtle)

                    SettingSliderRow(
                        label = "Interval analisis frame",
                        valueText = "Tiap ${settings.analyzeEveryNthFrame}",
                        value = settings.analyzeEveryNthFrame.toFloat(),
                        range = 1f..5f,
                        steps = 3
                    ) { onSettingsChange(settings.copy(analyzeEveryNthFrame = it.toInt())) }

                    Divider(color = AppColors.SurfaceBorderSubtle)

                    SettingSliderRow(
                        label = "Downsample stride",
                        valueText = "${settings.downsampleStride}x",
                        value = settings.downsampleStride.toFloat(),
                        range = 2f..8f,
                        steps = 6
                    ) { onSettingsChange(settings.copy(downsampleStride = it.toInt())) }

                    Divider(color = AppColors.SurfaceBorderSubtle)

                    val delayMinutes = (settings.stopDelayMs / 1000f / 60f).coerceAtLeast(1f)
                    SettingSliderRow(
                        label = "Jeda henti otomatis",
                        valueText = "${delayMinutes.format(1)} mnt",
                        value = settings.stopDelayMs.toFloat(),
                        range = 60_000f..600_000f,
                        steps = 8,
                        helperText = "Rekaman berhenti otomatis setelah ~${delayMinutes.format(1)} menit tanpa gerakan."
                    ) { onSettingsChange(settings.copy(stopDelayMs = it.toInt())) }
                }

                // 2. Penyimpanan
                SectionCard(
                    title = "Penyimpanan Video",
                    subtitle = "Pilih lokasi folder rekaman",
                    icon = Icons.Default.Folder,
                    iconTint = AppColors.WarningAmber
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StorageToggle(
                            label = "App (Private)",
                            selected = settings.storageMode == StorageMode.APP_PRIVATE,
                            onClick = { onSettingsChange(settings.copy(storageMode = StorageMode.APP_PRIVATE)) },
                            modifier = Modifier.weight(1f)
                        )
                        StorageToggle(
                            label = "Galeri (MediaStore)",
                            selected = settings.storageMode == StorageMode.PUBLIC_MEDIASTORE,
                            onClick = { onSettingsChange(settings.copy(storageMode = StorageMode.PUBLIC_MEDIASTORE)) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    OutlinedTextField(
                        value = settings.storageFolderName,
                        onValueChange = { onSettingsChange(settings.copy(storageFolderName = it)) },
                        label = { Text("Nama folder") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = textFieldColors
                    )

                    Text(
                        text = "Mode Galeri menyimpan ke Movies/<folder> pada Android 10+. Pada Android 7–9 tetap memakai folder aplikasi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextSecondary
                    )

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = AppColors.SurfaceInput,
                        border = BorderStroke(1.dp, AppColors.SurfaceBorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = saveDir,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = AppColors.TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(saveDir))
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Lokasi folder disalin")
                                    }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ContentCopy,
                                    contentDescription = "Salin lokasi folder",
                                    tint = AppColors.CyanPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                // 3. Otomasi
                SectionCard(
                    title = "Otomasi & Jadwal",
                    subtitle = "Jalankan monitoring secara terjadwal",
                    icon = Icons.Default.Schedule,
                    iconTint = AppColors.IndigoSecondary
                ) {
                    SettingToggleRow(
                        title = "Jadwal auto start/stop",
                        description = "Atur jam mulai dan selesai di halaman monitoring.",
                        checked = settings.scheduleEnabled,
                        onCheckedChange = { onSettingsChange(settings.copy(scheduleEnabled = it)) }
                    )
                    if (settings.scheduleEnabled) {
                        Divider(color = AppColors.SurfaceBorderSubtle)
                        SettingToggleRow(
                            title = "Jadwal gunakan BG saja",
                            description = "Menjalankan jadwal di latar belakang tanpa preview kamera.",
                            checked = settings.scheduleBackgroundOnly,
                            onCheckedChange = { onSettingsChange(settings.copy(scheduleBackgroundOnly = it)) }
                        )
                    }
                }

                // 4. Kamera & Tampilan
                SectionCard(
                    title = "Kamera & Tampilan",
                    icon = Icons.Default.CameraAlt,
                    iconTint = AppColors.CyanPrimary
                ) {
                    SettingToggleRow(
                        title = "Auto exposure lock",
                        description = "Mengunci eksposur agar perubahan cahaya tidak memicu false motion.",
                        checked = settings.autoExposureLock,
                        onCheckedChange = { onSettingsChange(settings.copy(autoExposureLock = it)) }
                    )
                    Divider(color = AppColors.SurfaceBorderSubtle)
                    SettingToggleRow(
                        title = "Tampilkan ikon senter",
                        description = "Menampilkan tombol cepat lampu flash di pratinjau kamera.",
                        checked = settings.torchUiEnabled,
                        onCheckedChange = { onSettingsChange(settings.copy(torchUiEnabled = it)) }
                    )
                }

                // 5. Keamanan
                SectionCard(
                    title = "Keamanan",
                    icon = Icons.Default.Security,
                    iconTint = AppColors.StatusMonitoring
                ) {
                    SettingToggleRow(
                        title = "Proteksi anti-tamper",
                        description = "Kirim notifikasi jika monitoring berhenti mendadak tanpa aksi pengguna.",
                        checked = settings.antiTamperEnabled,
                        onCheckedChange = { onSettingsChange(settings.copy(antiTamperEnabled = it)) }
                    )
                }

                // 6. Remote Lokal
                SectionCard(
                    title = "Kontrol Remote Lokal",
                    subtitle = "Kendalikan kamera lewat browser di jaringan Wi-Fi sama",
                    icon = Icons.Default.Wifi,
                    iconTint = AppColors.IndigoSecondary
                ) {
                    SettingToggleRow(
                        title = "Aktifkan kontrol remote",
                        description = "Start dari remote tetap menggunakan 1 koin.",
                        checked = settings.remoteControlEnabled,
                        onCheckedChange = { onSettingsChange(settings.copy(remoteControlEnabled = it)) }
                    )

                    if (settings.remoteControlEnabled) {
                        val parsedPort = portInput.toIntOrNull()
                        val portValid = parsedPort != null && parsedPort in 1024..65535
                        val hasRemoteChanges = portInput != settings.remoteControlPort.toString() ||
                            pinInput.trim() != settings.remoteControlPin

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = portInput,
                                onValueChange = { input ->
                                    portInput = input.filter { it.isDigit() }.take(5)
                                },
                                label = { Text("Port (1024–65535)") },
                                isError = !portValid,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = textFieldColors
                            )
                            OutlinedTextField(
                                value = pinInput,
                                onValueChange = { pinInput = it.take(16) },
                                label = { Text("PIN (opsional)") },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = textFieldColors
                            )
                        }

                        if (!portValid) {
                            Text(
                                text = "Port harus berupa angka antara 1024 dan 65535.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppColors.StatusRecording
                            )
                        }

                        if (hasRemoteChanges && portValid && parsedPort != null) {
                            Button(
                                onClick = {
                                    onSettingsChange(
                                        settings.copy(
                                            remoteControlPort = parsedPort,
                                            remoteControlPin = pinInput.trim()
                                        )
                                    )
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Konfigurasi remote diterapkan")
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.IndigoSecondary,
                                    contentColor = AppColors.OnIndigoSecondary
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Terapkan Port & PIN", style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        val remoteUrl = if (localIp != null) {
                            val base = "http://$localIp:${settings.remoteControlPort}"
                            if (settings.remoteControlPin.isNotBlank()) {
                                "$base/?pin=${settings.remoteControlPin}"
                            } else {
                                base
                            }
                        } else {
                            "http://IP-HP:${settings.remoteControlPort}"
                        }

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = AppColors.IndigoContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, AppColors.IndigoSecondary.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = remoteUrl,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = AppColors.OnIndigoContainer
                                    )
                                    Text(
                                        text = if (settings.remoteControlPin.isNotBlank()) {
                                            "PIN aktif: buka URL di browser atau masukkan PIN di layar kunci web."
                                        } else {
                                            "Buka URL di atas lewat browser perangkat lain di Wi-Fi yang sama."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AppColors.TextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { localIp = getLocalIpAddress() },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Perbarui IP",
                                        tint = AppColors.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (localIp != null) {
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(remoteUrl))
                                            scope.launch {
                                                snackbarHostState.showSnackbar("URL remote disalin")
                                            }
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContentCopy,
                                            contentDescription = "Salin URL remote",
                                            tint = AppColors.IndigoSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 7. Sinkronisasi Cloud
                SectionCard(
                    title = "Sinkronisasi Cloud (Eksternal)",
                    icon = Icons.Default.CloudUpload,
                    iconTint = AppColors.CyanPrimary
                ) {
                    Text(
                        text = "Gunakan aplikasi sync seperti FolderSync atau Autosync untuk mengunggah otomatis video dari folder lokal ke Google Drive atau cloud lain dengan mode Upload only.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppColors.TextSecondary
                    )
                    TextButton(
                        onClick = { showSyncInfo = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = AppColors.CyanPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Cara kerja sinkronisasi",
                            color = AppColors.CyanPrimary,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            if (showSyncInfo) {
                AlertDialog(
                    onDismissRequest = { showSyncInfo = false },
                    containerColor = AppColors.SurfaceCardElevated,
                    titleContentColor = AppColors.TextPrimary,
                    textContentColor = AppColors.TextSecondary,
                    shape = RoundedCornerShape(20.dp),
                    title = {
                        Text(
                            text = "Mekanisme Sinkronisasi",
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    text = {
                        Text(
                            text = "1. Aplikasi menyimpan video ke folder lokal.\n" +
                                "2. Aplikasi sync (FolderSync / Autosync) mengunggahnya ke cloud.\n" +
                                "3. Pilih mode Upload only agar file tidak diunduh ulang.\n" +
                                "4. Pastikan folder sumber sama dengan lokasi rekaman di atas.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = { showSyncInfo = false },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppColors.CyanPrimary,
                                contentColor = AppColors.OnCyanPrimary
                            )
                        ) {
                            Text("Mengerti", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingsTopBar(onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = AppColors.SurfaceCardElevated,
            border = BorderStroke(1.dp, AppColors.SurfaceBorder)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Kembali",
                    tint = AppColors.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Column {
            Text(
                text = "Pengaturan",
                style = MaterialTheme.typography.titleLarge,
                color = AppColors.TextPrimary
            )
            Text(
                text = "Kalibrasi deteksi, penyimpanan & sistem",
                style = MaterialTheme.typography.bodySmall,
                color = AppColors.TextSecondary
            )
        }
    }
}

@Composable
private fun StorageToggle(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) AppColors.CyanContainer else AppColors.SurfaceInput,
        border = BorderStroke(
            1.dp,
            if (selected) AppColors.CyanPrimary else AppColors.SurfaceBorder
        )
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) AppColors.OnCyanContainer else AppColors.TextSecondary,
                maxLines = 1
            )
        }
    }
}

private fun Float.format(decimals: Int): String = "%.${decimals}f".format(this)

private fun getLocalIpAddress(): String? {
    return try {
        val candidates = mutableListOf<Pair<Int, String>>()
        val interfaces = NetworkInterface.getNetworkInterfaces()
        for (intf in interfaces) {
            if (!intf.isUp || intf.isLoopback) continue
            val name = intf.name.lowercase()
            val addresses = intf.inetAddresses
            for (addr in addresses) {
                if (!addr.isLoopbackAddress && addr is Inet4Address) {
                    val host = addr.hostAddress ?: continue
                    val score = when {
                        name.startsWith("wlan") || name.startsWith("ap") -> 3
                        addr.isSiteLocalAddress -> 2
                        else -> 1
                    }
                    candidates.add(score to host)
                }
            }
        }
        candidates.maxByOrNull { it.first }?.second
    } catch (_: Exception) {
        null
    }
}
