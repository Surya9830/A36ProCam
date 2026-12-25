package com.a36procam.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.a36procam.app.camera.*
import com.a36procam.app.ui.theme.*

private enum class SonyMenuTab(val label: String, val accent: Color) {
    SHOOTING("Shoot", SonyMenuRed),
    MOVIE("Movie", SonyMenuBlue),
    QUALITY("NR/Fix", SonyOrange),
    FOCUS("Focus", SonyMenuPurple),
    DISPLAY("Disp", SonyMenuGreen),
    SETUP("Setup", SonyMenuYellow)
}

/**
 * Authentic Sony Alpha tabbed MENU with color-coded left category rail.
 */
@Composable
fun QuickSettingsSheet(
    lens: LensProfile?,
    settings: CameraSettings,
    videoConfig: VideoConfig,
    onUpdateSettings: ((CameraSettings) -> CameraSettings) -> Unit,
    onUpdateVideo: ((VideoConfig) -> VideoConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableStateOf(SonyMenuTab.SHOOTING) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0A0B0E),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.76f)
                .padding(bottom = 18.dp)
        ) {
            // Sony Header Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF14161C))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MENU  ·  ${activeTab.label.uppercase()}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = activeTab.accent
                )
                Text(
                    text = "A36 ProCam",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = TextSecondary
                )
            }

            Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                // Left color-coded vertical Sony tab rail
                Column(
                    modifier = Modifier
                        .width(74.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF060709))
                        .border(0.5.dp, BorderHairline)
                ) {
                    SonyMenuTab.entries.forEach { tab ->
                        val selected = tab == activeTab
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .background(if (selected) Color(0xFF181B22) else Color.Transparent)
                                .clickable { activeTab = tab },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .fillMaxHeight()
                                    .background(if (selected) tab.accent else tab.accent.copy(alpha = 0.28f))
                            )
                            Text(
                                text = tab.label,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White else TextSecondary,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }

                // Right settings list pane
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (activeTab) {
                        SonyMenuTab.SHOOTING -> {
                            MenuChoice("File Format", CaptureFormat.entries.map { it.label }, CaptureFormat.entries.indexOf(settings.captureFormat)) { idx ->
                                onUpdateSettings { it.copy(captureFormat = CaptureFormat.entries[idx]) }
                            }
                            MenuChoice("JPEG Quality", listOf("92", "96", "100"), listOf(92, 96, 100).indexOf(settings.jpegQuality).coerceAtLeast(2)) { idx ->
                                onUpdateSettings { it.copy(jpegQuality = listOf(92, 96, 100)[idx]) }
                            }
                            MenuToggle("Full 50MP Mode", "Uses Sony IMX882 high-res stream", settings.useFull50Mp) { v ->
                                onUpdateSettings { it.copy(useFull50Mp = v) }
                            }
                            MenuToggle("Optical Stabilizer (OIS)", "Hardware lens OIS on photos", settings.enableOisPhoto) { v ->
                                onUpdateSettings { it.copy(enableOisPhoto = v) }
                            }
                            MenuChoice("HDR+ Frames", listOf("3", "5"), if (settings.multiFrameHdrCount >= 5) 1 else 0) { idx ->
                                onUpdateSettings { it.copy(multiFrameHdrCount = if (idx == 1) 5 else 3) }
                            }
                            MenuChoice("Night Frames", listOf("3", "5", "7"), listOf(3, 5, 7).indexOf(settings.multiFrameNightCount).coerceAtLeast(1)) { idx ->
                                onUpdateSettings { it.copy(multiFrameNightCount = listOf(3, 5, 7)[idx]) }
                            }
                            MenuChoice("Aspect Ratio", AspectRatioOption.entries.map { it.label }, AspectRatioOption.entries.indexOf(settings.aspectRatio)) { idx ->
                                onUpdateSettings { it.copy(aspectRatio = AspectRatioOption.entries[idx]) }
                            }
                        }

                        SonyMenuTab.MOVIE -> {
                            MenuToggle("Open Gate (4:3 Full Sensor)", "Active OG size: ${lens?.openGateLabel ?: "auto"}", videoConfig.enableOpenGate, HdrCyan) { v ->
                                onUpdateVideo {
                                    it.copy(
                                        enableOpenGate = v,
                                        resolution = if (v) VideoResolution.OPEN_GATE_4_3 else VideoResolution.UHD_4K,
                                        slowMoProfile = null
                                    )
                                }
                            }
                            MenuChoice("Open Gate Frame Guide", FrameGuideOption.entries.map { it.label }, FrameGuideOption.entries.indexOf(videoConfig.openGateGuide)) { idx ->
                                onUpdateVideo { it.copy(openGateGuide = FrameGuideOption.entries[idx]) }
                            }
                            MenuChoice("Video Bitrate (Mbps)", listOf("50", "85", "100", "120"), listOf(50, 85, 100, 120).indexOf(videoConfig.bitrateMbps).coerceAtLeast(1)) { idx ->
                                onUpdateVideo { it.copy(bitrateMbps = listOf(50, 85, 100, 120)[idx]) }
                            }
                            MenuToggle("10-bit HLG HDR (HEVC)", "Main10HDR10 where lens exposes HLG10", videoConfig.enableHdr10Hlg, HdrCyan) { v ->
                                onUpdateVideo { it.copy(enableHdr10Hlg = v) }
                            }
                            MenuToggle("UW Low-Noise Video Mode", "HQ NR + restrained sharpen + 30p light budget on 0.6x/Macro", videoConfig.uwLowNoiseMode, HorizonGreen) { v ->
                                onUpdateVideo { it.copy(uwLowNoiseMode = v) }
                            }
                            MenuToggle("Video OIS", "Hardware optical stabilization", videoConfig.enableOis) { v ->
                                onUpdateVideo { it.copy(enableOis = v) }
                            }
                            MenuToggle("Video Gyro-EIS", "Preview + recording electronic stab", videoConfig.enableEis) { v ->
                                onUpdateVideo { it.copy(enableEis = v) }
                            }
                            MenuToggle("Audio Rec (48kHz AAC)", "CH1/CH2 stereo level meter", videoConfig.recordAudio) { v ->
                                onUpdateVideo { it.copy(recordAudio = v) }
                            }
                            val hsProfiles = lens?.highSpeedProfiles.orEmpty()
                            if (hsProfiles.isNotEmpty()) {
                                MenuChoice(
                                    "S&Q High-Speed Profile",
                                    listOf("Auto") + hsProfiles.take(3).map { it.label },
                                    if (videoConfig.slowMoProfile == null) 0 else hsProfiles.indexOf(videoConfig.slowMoProfile).coerceAtLeast(0) + 1
                                ) { idx ->
                                    onUpdateVideo { it.copy(slowMoProfile = if (idx == 0) null else hsProfiles[idx - 1]) }
                                }
                            }
                        }

                        SonyMenuTab.QUALITY -> {
                            MenuChoice("Noise Fix (NR Level)", NoiseReductionPreset.entries.map { it.shortCode }, NoiseReductionPreset.entries.indexOf(settings.noiseReduction)) { idx ->
                                onUpdateSettings { it.copy(noiseReduction = NoiseReductionPreset.entries[idx]) }
                            }
                            Text(
                                text = settings.noiseReduction.description,
                                fontSize = 10.sp,
                                color = HorizonGreen
                            )
                            MenuChoice("Blur Fix (Sharpness)", BlurFixMode.entries.map { it.label }, BlurFixMode.entries.indexOf(settings.blurFix)) { idx ->
                                onUpdateSettings { it.copy(blurFix = BlurFixMode.entries[idx]) }
                            }
                            Text(
                                text = "Burst mode scores sharpness (Laplacian variance), discards blurry frames, stacks & denoises.",
                                fontSize = 10.sp,
                                color = TextSecondary
                            )
                            MenuChoice("Anti-Banding (Flicker)", AntiBandingMode.entries.map { it.label }, AntiBandingMode.entries.indexOf(settings.antiBanding)) { idx ->
                                onUpdateSettings { it.copy(antiBanding = AntiBandingMode.entries[idx]) }
                            }
                            MenuChoice("Creative Look", CreativeLook.entries.map { it.code }, CreativeLook.entries.indexOf(settings.creativeLook)) { idx ->
                                onUpdateSettings { it.copy(creativeLook = CreativeLook.entries[idx]) }
                            }
                            Text(
                                text = "${settings.creativeLook.label}: ${settings.creativeLook.description}",
                                fontSize = 10.sp,
                                color = SonyOrange
                            )
                            MenuToggle("Prefer Samsung ISP Ext", "Off = custom NR/BlurFix/Look stacker", settings.preferVendorExtensions) { v ->
                                onUpdateSettings { it.copy(preferVendorExtensions = v) }
                            }
                        }

                        SonyMenuTab.FOCUS -> {
                            Text(
                                text = "Switch AF-C / AF-S / MF instantly from the bottom LCD strip or Fn menu.",
                                fontSize = 10.5.sp,
                                color = TextSecondary
                            )
                            MenuToggle("Focus Peaking", "Sobel edge highlight for MF / Macro", settings.showFocusPeaking) { v ->
                                onUpdateSettings { it.copy(showFocusPeaking = v) }
                            }
                            if (settings.showFocusPeaking) {
                                MenuChoice("Peaking Color", PeakingColor.entries.map { it.label }, PeakingColor.entries.indexOf(settings.peakingColor)) { idx ->
                                    onUpdateSettings { it.copy(peakingColor = PeakingColor.entries[idx]) }
                                }
                            }
                            MenuToggle("Zebra Warning", "Stripes highlights ≥ 95%", settings.showZebra, RecRed) { v ->
                                onUpdateSettings { it.copy(showZebra = v) }
                            }
                        }

                        SonyMenuTab.DISPLAY -> {
                            MenuChoice("DISP Mode", DispOverlayMode.entries.map { it.label }, DispOverlayMode.entries.indexOf(settings.dispMode)) { idx ->
                                onUpdateSettings { it.copy(dispMode = DispOverlayMode.entries[idx]) }
                            }
                            MenuChoice("Grid Line", GridMode.entries.map { it.label }, GridMode.entries.indexOf(settings.gridMode)) { idx ->
                                onUpdateSettings { it.copy(gridMode = GridMode.entries[idx]) }
                            }
                            MenuToggle("Live RGB Histogram", "Real-time exposure & clip warning", settings.showHistogram) { v ->
                                onUpdateSettings { it.copy(showHistogram = v) }
                            }
                            MenuToggle("Virtual Horizon Level", "Dual-axis roll indicator", settings.showLevel) { v ->
                                onUpdateSettings { it.copy(showLevel = v) }
                            }
                            MenuToggle("Mirror Front Camera", "Flip selfie preview horizontally", settings.mirrorFrontCamera) { v ->
                                onUpdateSettings { it.copy(mirrorFrontCamera = v) }
                            }
                        }

                        SonyMenuTab.SETUP -> {
                            MenuToggle("EXIF GPS Geotag", "Embed coordinates in JPG/MP4", settings.enableGeotag) { v ->
                                onUpdateSettings { it.copy(enableGeotag = v) }
                            }
                            MenuToggle("Volume Key Shutter", "Use Volume Up/Down to shoot", settings.volumeButtonShutter) { v ->
                                onUpdateSettings { it.copy(volumeButtonShutter = v) }
                            }
                            MenuToggle("Shutter Sound", "Android camera shutter click", settings.enableShutterSound) { v ->
                                onUpdateSettings { it.copy(enableShutterSound = v) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuToggle(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color = SonyOrange,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(text = title, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Color.White)
            Text(text = subtitle, fontSize = 10.sp, color = TextSecondary)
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
private fun MenuChoice(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(text = label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Color.White)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            options.forEachIndexed { idx, opt ->
                val sel = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (sel) SonyOrange else Color(0xFF181B22))
                        .border(0.6.dp, if (sel) SonyOrange else BorderHairline, RoundedCornerShape(3.dp))
                        .clickable { onSelect(idx) }
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = opt,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sel) Color.Black else Color.White
                    )
                }
            }
        }
    }
}
