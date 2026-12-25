package com.a36procam.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.a36procam.app.camera.*
import com.a36procam.app.ui.theme.CinemaGold
import com.a36procam.app.ui.theme.HdrCyan
import com.a36procam.app.ui.theme.HorizonGreen
import com.a36procam.app.ui.theme.RecRed
import com.a36procam.app.ui.theme.SurfaceGlass

@Composable
fun TopControlBar(
    mode: CameraMode,
    lens: LensProfile?,
    settings: CameraSettings,
    videoConfig: VideoConfig,
    isRecording: Boolean,
    isHdr10Active: Boolean,
    recordingElapsedMs: Long,
    onCycleFlash: () -> Unit,
    onCycleTimer: () -> Unit,
    onCycleAspect: () -> Unit,
    onCycleFormat: () -> Unit,
    onToggle50Mp: () -> Unit,
    onCycleVideoRes: () -> Unit,
    onCycleVideoFps: () -> Unit,
    onToggleHdr10: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isRecording) {
        // Minimal clean recording HUD
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .border(1.dp, RecRed.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(RecRed)
                )
                Text(
                    text = ColorUtils.formatDuration(recordingElapsedMs),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color.White
                )
                Text(
                    text = "${videoConfig.resolution.label}·${videoConfig.fps}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    color = Color(0xFFCBD5E1)
                )
                if (isHdr10Active) {
                    Text(
                        text = "HLG10",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = HdrCyan
                    )
                }
            }
        }
        return
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Flash / Torch
        val flashIcon = when (settings.flashMode) {
            FlashMode.OFF -> Icons.Rounded.FlashOff
            FlashMode.AUTO -> Icons.Rounded.FlashAuto
            FlashMode.ON -> Icons.Rounded.FlashOn
            FlashMode.TORCH -> Icons.Rounded.Highlight
        }
        TopIconChip(
            icon = flashIcon,
            active = settings.flashMode != FlashMode.OFF,
            onClick = onCycleFlash
        )

        if (mode == CameraMode.VIDEO) {
            // Video controls: Resolution | FPS | 10-bit HLG
            TopTextPill(
                text = videoConfig.slowMoProfile?.label ?: videoConfig.resolution.label,
                active = true,
                accentColor = CinemaGold,
                onClick = onCycleVideoRes
            )
            TopTextPill(
                text = "${videoConfig.slowMoProfile?.maxFps ?: videoConfig.fps}fps",
                active = videoConfig.fps >= 60 || videoConfig.slowMoProfile != null,
                accentColor = CinemaGold,
                onClick = onCycleVideoFps
            )
            TopTextPill(
                text = if (lens?.supportsHlg10 == true && videoConfig.enableHdr10Hlg) "HLG10" else "8-BIT",
                active = lens?.supportsHlg10 == true && videoConfig.enableHdr10Hlg,
                accentColor = HdrCyan,
                onClick = onToggleHdr10
            )
        } else {
            // Photo controls: Timer | Format/RAW | Aspect | 50MP
            TopTextPill(
                text = if (settings.timerSeconds == 0) "⏱" else "${settings.timerSeconds}s",
                active = settings.timerSeconds > 0,
                onClick = onCycleTimer
            )
            TopTextPill(
                text = settings.captureFormat.label,
                active = settings.captureFormat != CaptureFormat.JPG,
                accentColor = if (settings.captureFormat.name.contains("RAW")) HorizonGreen else CinemaGold,
                onClick = onCycleFormat
            )
            TopTextPill(
                text = settings.aspectRatio.label,
                active = false,
                onClick = onCycleAspect
            )
            if (lens?.supportsFullHighRes == true) {
                TopTextPill(
                    text = if (settings.useFull50Mp) "50M" else "12M",
                    active = settings.useFull50Mp,
                    accentColor = CinemaGold,
                    onClick = onToggle50Mp
                )
            }
        }

        // Camera2 Hardware Probe
        TopIconChip(
            icon = Icons.Rounded.Memory,
            active = false,
            onClick = onOpenDiagnostics
        )

        // Settings
        TopIconChip(
            icon = Icons.Rounded.Settings,
            active = false,
            onClick = onOpenSettings
        )
    }
}

@Composable
private fun TopIconChip(
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (active) CinemaGold.copy(alpha = 0.22f) else SurfaceGlass)
            .border(
                width = 0.6.dp,
                color = if (active) CinemaGold else Color.White.copy(alpha = 0.14f),
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) CinemaGold else Color.White,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun TopTextPill(
    text: String,
    active: Boolean,
    accentColor: Color = CinemaGold,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(if (active) accentColor.copy(alpha = 0.2f) else SurfaceGlass)
            .border(
                width = 0.6.dp,
                color = if (active) accentColor else Color.White.copy(alpha = 0.14f),
                shape = RoundedCornerShape(15.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) accentColor else Color.White
        )
    }
}
