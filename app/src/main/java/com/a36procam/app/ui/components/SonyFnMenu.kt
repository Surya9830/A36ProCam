package com.a36procam.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.a36procam.app.camera.*
import com.a36procam.app.ui.theme.*

/**
 * Iconic Sony Alpha 2x6 Fn (Function) quick-settings matrix directly above the shutter deck.
 */
@Composable
fun SonyFnMenu(
    lens: LensProfile?,
    settings: CameraSettings,
    pro: ProManualState,
    videoConfig: VideoConfig,
    onToggleOpenGate: () -> Unit,
    onCycleGuide: () -> Unit,
    onCycleNr: () -> Unit,
    onCycleBlurFix: () -> Unit,
    onCycleLook: () -> Unit,
    onCycleFormat: () -> Unit,
    onCycleFocus: () -> Unit,
    onToggleUwLowNoise: () -> Unit,
    onToggleHlg10: () -> Unit,
    onCycleFlash: () -> Unit,
    onCycleTimer: () -> Unit,
    onTogglePeaking: () -> Unit,
    onToggleZebra: () -> Unit,
    onToggle50Mp: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xEE0B0D11))
            .border(1.dp, BorderHairline, RoundedCornerShape(8.dp))
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Fn  QUICK MENU",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = SonyOrange
            )
            Text(
                text = "CLOSE ×",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = TextSecondary,
                modifier = Modifier.clickable(onClick = onClose).padding(horizontal = 4.dp)
            )
        }

        // Row 1: Core Cinema / Quality Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FnTile("OPEN GATE", if (videoConfig.enableOpenGate) "4:3 ON" else "16:9", videoConfig.enableOpenGate, HdrCyan, onToggleOpenGate, Modifier.weight(1f))
            FnTile("GUIDE", videoConfig.openGateGuide.label, videoConfig.openGateGuide != FrameGuideOption.OFF, SonyOrange, onCycleGuide, Modifier.weight(1f))
            FnTile("NOISE FIX", settings.noiseReduction.shortCode, settings.noiseReduction != NoiseReductionPreset.MIN, HorizonGreen, onCycleNr, Modifier.weight(1f))
            FnTile("BLUR FIX", settings.blurFix.shortCode, settings.blurFix != BlurFixMode.OFF, SonyOrange, onCycleBlurFix, Modifier.weight(1f))
            FnTile("LOOK", settings.creativeLook.code, settings.creativeLook != CreativeLook.STANDARD, SonyOrange, onCycleLook, Modifier.weight(1f))
            FnTile("FORMAT", settings.captureFormat.shortCode, settings.captureFormat != CaptureFormat.JPG, HorizonGreen, onCycleFormat, Modifier.weight(1f))
        }

        // Row 2: Hardware / Assists
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FnTile("FOCUS", pro.focusMode.label, pro.focusMode == FocusModeSetting.MF, SonyOrange, onCycleFocus, Modifier.weight(1f))
            FnTile("UW CLEAN", if (videoConfig.uwLowNoiseMode) "ON" else "OFF", videoConfig.uwLowNoiseMode, HorizonGreen, onToggleUwLowNoise, Modifier.weight(1f))
            FnTile("HLG10", if (lens?.supportsHlg10 == true && videoConfig.enableHdr10Hlg) "10b" else "8b", lens?.supportsHlg10 == true && videoConfig.enableHdr10Hlg, HdrCyan, onToggleHlg10, Modifier.weight(1f))
            FnTile("RES", if (settings.useFull50Mp) "50M" else "12M", settings.useFull50Mp, SonyOrange, onToggle50Mp, Modifier.weight(1f))
            FnTile("PEAK", if (settings.showFocusPeaking) "ON" else "OFF", settings.showFocusPeaking, SonyOrange, onTogglePeaking, Modifier.weight(1f))
            FnTile("ZEBRA", if (settings.showZebra) "ON" else "OFF", settings.showZebra, RecRed, onToggleZebra, Modifier.weight(1f))
        }

        // Row 3 mini bar: Flash + Timer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FnTile("FLASH", settings.flashMode.label, settings.flashMode != FlashMode.OFF, FocusAmber, onCycleFlash, Modifier.weight(1f))
            FnTile("DRIVE", if (settings.timerSeconds == 0) "SINGLE" else "${settings.timerSeconds}s", settings.timerSeconds > 0, SonyOrange, onCycleTimer, Modifier.weight(1f))
        }
    }
}

@Composable
private fun FnTile(
    title: String,
    value: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) accent.copy(alpha = 0.18f) else Color(0xFF17191F))
            .border(
                width = if (active) 1.dp else 0.6.dp,
                color = if (active) accent else Color(0xFF323742),
                shape = RoundedCornerShape(4.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            fontFamily = FontFamily.Monospace,
            fontSize = 7.5.sp,
            color = TextSecondary,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) accent else Color.White,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
    }
}
