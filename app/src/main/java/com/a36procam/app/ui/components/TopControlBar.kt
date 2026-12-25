package com.a36procam.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import com.a36procam.app.ui.theme.*

/**
 * Authentic Sony Alpha / FX3 top EVF status bar.
 */
@Composable
fun TopControlBar(
    mode: CameraMode,
    lens: LensProfile?,
    settings: CameraSettings,
    videoConfig: VideoConfig,
    telemetry: LiveTelemetry,
    isRecording: Boolean,
    isHdr10Active: Boolean,
    recordingElapsedMs: Long,
    onToggleOpenGate: () -> Unit,
    onCycleNr: () -> Unit,
    onCycleVideoRes: () -> Unit,
    onCycleVideoFps: () -> Unit,
    onToggleHdr10: () -> Unit,
    onCycleDisp: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isVid = mode == CameraMode.VIDEO || mode == CameraMode.SLOW_QUICK || mode == CameraMode.WEBCAM
    val openGateActive = isVid && (videoConfig.enableOpenGate || videoConfig.resolution == VideoResolution.OPEN_GATE_4_3)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF060709))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Sony Mode Square Badge + Active Quality Flags
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (mode == CameraMode.PRO || isVid) SonyOrange else Color.White)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mode.sonyBadge,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.Black
                )
            }

            if (isVid) {
                EvfBadge(
                    text = if (openGateActive) "OG 4:3" else videoConfig.resolution.label,
                    active = openGateActive,
                    accent = if (openGateActive) HdrCyan else Color.White,
                    onClick = if (openGateActive) onToggleOpenGate else onCycleVideoRes
                )
                EvfBadge(
                    text = telemetry.activeVideoFpsLabel.ifEmpty { "${videoConfig.fps}p" },
                    active = false,
                    accent = Color.White,
                    onClick = onCycleVideoFps
                )
                if (!openGateActive && mode == CameraMode.VIDEO) {
                    EvfBadge(
                        text = "OG",
                        active = false,
                        accent = HdrCyan,
                        onClick = onToggleOpenGate
                    )
                }
                EvfBadge(
                    text = if (lens?.supportsHlg10 == true && videoConfig.enableHdr10Hlg) "HLG" else "8b",
                    active = isHdr10Active || (lens?.supportsHlg10 == true && videoConfig.enableHdr10Hlg),
                    accent = HdrCyan,
                    onClick = onToggleHdr10
                )
            } else {
                EvfBadge(
                    text = if (settings.useFull50Mp && lens?.supportsFullHighRes == true) "50M" else "12M",
                    active = settings.useFull50Mp && lens?.supportsFullHighRes == true,
                    accent = SonyOrange
                )
                EvfBadge(
                    text = settings.captureFormat.shortCode,
                    active = settings.captureFormat != CaptureFormat.JPG,
                    accent = if (settings.captureFormat.name.contains("RAW")) HorizonGreen else SonyOrange
                )
                EvfBadge(
                    text = settings.noiseReduction.shortCode,
                    active = settings.noiseReduction == NoiseReductionPreset.HIGH ||
                        settings.noiseReduction == NoiseReductionPreset.ULTRA,
                    accent = HorizonGreen,
                    onClick = onCycleNr
                )
                if (settings.blurFix != BlurFixMode.OFF) {
                    EvfBadge(
                        text = settings.blurFix.shortCode,
                        active = true,
                        accent = SonyOrange
                    )
                }
            }
        }

        // Center/Right: STBY / ● REC + DISP + MENU
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isVid) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (isRecording) RecRed.copy(alpha = 0.2f) else Color(0xFF171A20))
                        .border(
                            0.7.dp,
                            if (isRecording) RecRed else Color(0xFF333844),
                            RoundedCornerShape(3.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (isRecording) RecRed else Color(0xFF22C55E))
                    )
                    Text(
                        text = if (isRecording) ColorUtils.formatDuration(recordingElapsedMs) else "STBY",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isRecording) Color.White else HorizonGreen
                    )
                }
            }

            if (!isRecording) {
                EvfButton(text = "DISP", onClick = onCycleDisp)
                EvfButton(text = "MENU", highlight = true, onClick = onOpenMenu)
            }
        }
    }
}

@Composable
private fun EvfBadge(
    text: String,
    active: Boolean,
    accent: Color,
    onClick: (() -> Unit)? = null
) {
    val mod = Modifier
        .clip(RoundedCornerShape(3.dp))
        .background(if (active) accent.copy(alpha = 0.16f) else Color(0xFF13161B))
        .border(0.6.dp, if (active) accent else Color(0xFF2F3440), RoundedCornerShape(3.dp))
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }
        .padding(horizontal = 5.dp, vertical = 2.dp)
    Box(modifier = mod, contentAlignment = Alignment.Center) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) accent else Color(0xFFD1D5DB)
        )
    }
}

@Composable
private fun EvfButton(
    text: String,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(if (highlight) Color(0xFF20242C) else Color(0xFF13161B))
            .border(
                0.7.dp,
                if (highlight) Color.White.copy(alpha = 0.55f) else Color(0xFF333844),
                RoundedCornerShape(3.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
    }
}
