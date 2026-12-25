package com.a36procam.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.a36procam.app.camera.*
import com.a36procam.app.ui.theme.CinemaGold
import com.a36procam.app.ui.theme.HdrCyan
import com.a36procam.app.ui.theme.SurfaceObsidian
import com.a36procam.app.ui.theme.TextSecondary

@Composable
fun QuickSettingsSheet(
    lens: LensProfile?,
    settings: CameraSettings,
    videoConfig: VideoConfig,
    onUpdateSettings: ((CameraSettings) -> CameraSettings) -> Unit,
    onUpdateVideo: ((VideoConfig) -> VideoConfig) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SurfaceObsidian,
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "A36 ProCam Settings",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            SectionHeader("STILL PHOTO QUALITY")
            ChoiceRow("Capture Format", CaptureFormat.entries.map { it.label }, CaptureFormat.entries.indexOf(settings.captureFormat)) { idx ->
                onUpdateSettings { it.copy(captureFormat = CaptureFormat.entries[idx]) }
            }
            ChoiceRow("JPEG Quality", listOf("92", "96", "100"), listOf(92, 96, 100).indexOf(settings.jpegQuality).coerceAtLeast(2)) { idx ->
                onUpdateSettings { it.copy(jpegQuality = listOf(92, 96, 100)[idx]) }
            }
            ToggleRow("Full 50MP Mode (Main Sensor)", "Uses high-res output sizes when exposed", settings.useFull50Mp) { v ->
                onUpdateSettings { it.copy(useFull50Mp = v) }
            }
            ToggleRow("Optical Stabilization (OIS)", "Hardware OIS on Sony IMX882", settings.enableOisPhoto) { v ->
                onUpdateSettings { it.copy(enableOisPhoto = v) }
            }

            SectionHeader("COMPUTATIONAL HDR+ & NIGHT")
            ChoiceRow("HDR+ Burst Frames", listOf("3", "5"), if (settings.multiFrameHdrCount >= 5) 1 else 0) { idx ->
                onUpdateSettings { it.copy(multiFrameHdrCount = if (idx == 1) 5 else 3) }
            }
            ChoiceRow("Night Stack Frames", listOf("3", "5", "7"), listOf(3, 5, 7).indexOf(settings.multiFrameNightCount).coerceAtLeast(1)) { idx ->
                onUpdateSettings { it.copy(multiFrameNightCount = listOf(3, 5, 7)[idx]) }
            }
            ToggleRow("Prefer Samsung ISP Extensions", "Use vendor Night/HDR when available; off = custom RAW/YUV stacker", settings.preferVendorExtensions) { v ->
                onUpdateSettings { it.copy(preferVendorExtensions = v) }
            }

            SectionHeader("PRO VIDEO (4K / 1080p60 / HLG10)")
            ChoiceRow("Bitrate (Mbps)", listOf("35", "60", "85", "100"), listOf(35, 60, 85, 100).indexOf(videoConfig.bitrateMbps).coerceAtLeast(1)) { idx ->
                onUpdateVideo { it.copy(bitrateMbps = listOf(35, 60, 85, 100)[idx]) }
            }
            ToggleRow("10-bit HDR Video (HLG10)", "HEVC Main10HDR10 when lens exposes HLG10", videoConfig.enableHdr10Hlg, accent = HdrCyan) { v ->
                onUpdateVideo { it.copy(enableHdr10Hlg = v) }
            }
            ToggleRow("Video OIS", "Hardware lens stabilization", videoConfig.enableOis) { v ->
                onUpdateVideo { it.copy(enableOis = v) }
            }
            ToggleRow("Video Gyro-EIS", "Electronic preview & recording stabilization", videoConfig.enableEis) { v ->
                onUpdateVideo { it.copy(enableEis = v) }
            }
            ToggleRow("Record Audio (AAC 48kHz 256kbps)", "Disable for silent time-lapses / b-roll", videoConfig.recordAudio) { v ->
                onUpdateVideo { it.copy(recordAudio = v) }
            }

            val hsProfiles = lens?.highSpeedProfiles.orEmpty()
            if (hsProfiles.isNotEmpty()) {
                SectionHeader("SLOW-MOTION (HIGH-SPEED)")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ChipOption(
                        label = "Off",
                        selected = videoConfig.slowMoProfile == null
                    ) { onUpdateVideo { it.copy(slowMoProfile = null) } }
                    hsProfiles.take(3).forEach { profile ->
                        ChipOption(
                            label = profile.label,
                            selected = videoConfig.slowMoProfile == profile
                        ) { onUpdateVideo { it.copy(slowMoProfile = profile) } }
                    }
                }
            }

            SectionHeader("VIEWFINDER PRO OVERLAYS")
            ChoiceRow("Composition Grid", GridMode.entries.map { it.label }, GridMode.entries.indexOf(settings.gridMode)) { idx ->
                onUpdateSettings { it.copy(gridMode = GridMode.entries[idx]) }
            }
            ToggleRow("Live RGB + Luma Histogram", "Real-time exposure & clip warning", settings.showHistogram) { v ->
                onUpdateSettings { it.copy(showHistogram = v) }
            }
            ToggleRow("Focus Peaking", "Sobel edge highlight for MF & Macro", settings.showFocusPeaking) { v ->
                onUpdateSettings { it.copy(showFocusPeaking = v) }
            }
            if (settings.showFocusPeaking) {
                ChoiceRow("Peaking Color", PeakingColor.entries.map { it.label }, PeakingColor.entries.indexOf(settings.peakingColor)) { idx ->
                    onUpdateSettings { it.copy(peakingColor = PeakingColor.entries[idx]) }
                }
            }
            ToggleRow("Zebra Stripes (Overexposure)", "Flags blown highlights ≥ 95%", settings.showZebra) { v ->
                onUpdateSettings { it.copy(showZebra = v) }
            }
            ToggleRow("Virtual Horizon Level", "Turns green when perfectly level", settings.showLevel) { v ->
                onUpdateSettings { it.copy(showLevel = v) }
            }

            SectionHeader("CAPTURE & METADATA")
            ToggleRow("Save GPS Location (EXIF)", "Writes coordinates to JPG/MP4", settings.enableGeotag) { v ->
                onUpdateSettings { it.copy(enableGeotag = v) }
            }
            ToggleRow("Volume Keys as Shutter", "Press Volume Up/Down to shoot", settings.volumeButtonShutter) { v ->
                onUpdateSettings { it.copy(volumeButtonShutter = v) }
            }
            ToggleRow("Mirror Front Preview", "Applies selfie mirror flip", settings.mirrorFrontCamera) { v ->
                onUpdateSettings { it.copy(mirrorFrontCamera = v) }
            }
            ToggleRow("Shutter Sound", "Plays Android shutter click", settings.enableShutterSound) { v ->
                onUpdateSettings { it.copy(enableShutterSound = v) }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = CinemaGold,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color = CinemaGold,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, fontSize = 14.sp, color = Color.White)
            Text(text = subtitle, fontSize = 11.sp, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = accent
            )
        )
    }
}

@Composable
private fun ChoiceRow(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = label, fontSize = 13.sp, color = Color.White)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEachIndexed { idx, opt ->
                ChipOption(
                    label = opt,
                    selected = idx == selectedIndex,
                    onClick = { onSelect(idx) }
                )
            }
        }
    }
}

@Composable
private fun ChipOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) CinemaGold else Color.White.copy(alpha = 0.08f))
            .border(
                width = 0.6.dp,
                color = if (selected) CinemaGold else Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Color.Black else Color.White
        )
    }
}
