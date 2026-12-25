package com.a36procam.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.a36procam.app.camera.*
import com.a36procam.app.ui.ProDialTab
import com.a36procam.app.ui.theme.*
import kotlin.math.roundToInt

private val standardIsos = listOf(50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 6400)
private val standardShuttersNs = listOf(
    83_333L, 125_000L, 250_000L, 500_000L, 1_000_000L, 2_000_000L, 4_000_000L, 8_000_000L,
    16_666_667L, 33_333_333L, 66_666_667L, 125_000_000L, 250_000_000L, 500_000_000L,
    1_000_000_000L, 2_000_000_000L, 4_000_000_000L, 8_000_000_000L, 15_000_000_000L, 30_000_000_000L
)

/**
 * Iconic Sony Alpha bottom exposure readout bar:
 *   1/250  |  F1.8  |  ISO 100  |  ±0.0  |  AWB  |  AF-C  |  [ST]  |  AE-L
 * Tapping any readout expands the Sony ruler control wheel with orange needle above it!
 */
@Composable
fun SonyExposureStripAndDial(
    lens: LensProfile?,
    mode: CameraMode,
    pro: ProManualState,
    settings: CameraSettings,
    telemetry: LiveTelemetry,
    activeDial: ProDialTab?,
    onToggleDial: (ProDialTab) -> Unit,
    onUpdatePro: ((ProManualState) -> ProManualState) -> Unit,
    onSelectLook: (CreativeLook) -> Unit,
    modifier: Modifier = Modifier
) {
    if (lens == null) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF060709)),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // Expandable Sony Ruler Dial Drawer
        if (activeDial != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0E1015))
                    .border(width = 0.6.dp, color = BorderHairline)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                when (activeDial) {
                    ProDialTab.ISO -> {
                        if (!lens.supportsManualSensor || mode != CameraMode.PRO) {
                            DialHint(
                                if (mode != CameraMode.PRO) "Switch to M mode for manual ISO lock"
                                else "ISO AUTO on ${lens.role.shortLabel} (${lens.hardwareLevelName})"
                            )
                        } else {
                            val isos = standardIsos.filter { it in lens.isoRange.lower..lens.isoRange.upper }
                                .ifEmpty { listOf(lens.isoRange.lower, lens.isoRange.upper) }
                            val idx = isos.indexOfFirst { it >= pro.isoValue }.let { if (it < 0) 0 else it }
                            SonyRulerRow(
                                label = "ISO",
                                autoActive = pro.isoAuto,
                                valueText = if (pro.isoAuto) "AUTO" else "${pro.isoValue}",
                                sliderValue = idx.toFloat(),
                                sliderRange = 0f..isos.lastIndex.coerceAtLeast(1).toFloat(),
                                onAutoToggle = { onUpdatePro { it.copy(isoAuto = !it.isoAuto) } },
                                onSlide = { v ->
                                    val picked = isos[v.roundToInt().coerceIn(0, isos.lastIndex)]
                                    onUpdatePro { it.copy(isoAuto = false, isoValue = picked) }
                                }
                            )
                        }
                    }

                    ProDialTab.SHUTTER -> {
                        if (!lens.supportsManualSensor || mode != CameraMode.PRO) {
                            DialHint(
                                if (mode != CameraMode.PRO) "Switch to M mode for manual Shutter Speed"
                                else "Shutter AUTO on ${lens.role.shortLabel}"
                            )
                        } else {
                            val speeds = standardShuttersNs.filter {
                                it in lens.exposureTimeRangeNs.lower..lens.exposureTimeRangeNs.upper
                            }.ifEmpty { listOf(lens.exposureTimeRangeNs.lower, lens.exposureTimeRangeNs.upper) }
                            val idx = speeds.indexOfFirst { it >= pro.shutterNs }.let { if (it < 0) speeds.lastIndex / 2 else it }
                            SonyRulerRow(
                                label = "SS",
                                autoActive = pro.shutterAuto,
                                valueText = if (pro.shutterAuto) "AUTO" else ColorUtils.formatShutterSpeed(pro.shutterNs),
                                sliderValue = idx.toFloat(),
                                sliderRange = 0f..speeds.lastIndex.coerceAtLeast(1).toFloat(),
                                onAutoToggle = { onUpdatePro { it.copy(shutterAuto = !it.shutterAuto) } },
                                onSlide = { v ->
                                    val picked = speeds[v.roundToInt().coerceIn(0, speeds.lastIndex)]
                                    onUpdatePro { it.copy(shutterAuto = false, shutterNs = picked) }
                                }
                            )
                        }
                    }

                    ProDialTab.EV -> {
                        val min = lens.aeCompRange.lower.toFloat()
                        val max = lens.aeCompRange.upper.toFloat()
                        SonyRulerRow(
                            label = "EV",
                            autoActive = pro.evStep == 0,
                            autoLabel = "0.0",
                            valueText = ColorUtils.formatEv(pro.evStep, lens.aeCompStep.toFloat()),
                            sliderValue = pro.evStep.toFloat().coerceIn(min, max),
                            sliderRange = min..max.coerceAtLeast(min + 1f),
                            onAutoToggle = { onUpdatePro { it.copy(evStep = 0) } },
                            onSlide = { v -> onUpdatePro { it.copy(evStep = v.roundToInt()) } }
                        )
                    }

                    ProDialTab.FOCUS -> {
                        if (!lens.supportsAutofocus || !lens.supportsManualSensor || lens.minFocusDistance <= 0f) {
                            DialHint("Fixed-focus lens (${lens.role.shortLabel})")
                        } else {
                            val label = when {
                                pro.focusMode != FocusModeSetting.MF -> pro.focusMode.label
                                pro.focusDistance <= 0.1f -> "∞"
                                else -> String.format("%.2fm", 1f / pro.focusDistance)
                            }
                            SonyRulerRow(
                                label = "FOCUS",
                                autoActive = pro.focusMode != FocusModeSetting.MF,
                                autoLabel = pro.focusMode.label,
                                valueText = label,
                                sliderValue = pro.focusDistance.coerceIn(0f, lens.minFocusDistance),
                                sliderRange = 0f..lens.minFocusDistance,
                                onAutoToggle = {
                                    onUpdatePro {
                                        val next = when (it.focusMode) {
                                            FocusModeSetting.AFC -> FocusModeSetting.AFS
                                            FocusModeSetting.AFS -> FocusModeSetting.MF
                                            FocusModeSetting.MF -> FocusModeSetting.AFC
                                        }
                                        it.copy(focusMode = next)
                                    }
                                },
                                onSlide = { d -> onUpdatePro { it.copy(focusMode = FocusModeSetting.MF, focusDistance = d) } }
                            )
                        }
                    }

                    ProDialTab.WB -> {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                WhiteBalancePreset.entries.forEach { preset ->
                                    val selected = pro.wbPreset == preset
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(if (selected) SonyOrange else Color(0xFF1A1D24))
                                            .clickable {
                                                onUpdatePro {
                                                    it.copy(
                                                        wbPreset = preset,
                                                        wbKelvin = if (preset == WhiteBalancePreset.AUTO) 5500 else preset.kelvin
                                                    )
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = preset.label,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) Color.Black else Color.White
                                        )
                                    }
                                }
                            }
                            if (pro.wbPreset != WhiteBalancePreset.AUTO) {
                                SonyRulerRow(
                                    label = "TEMP",
                                    autoActive = false,
                                    autoLabel = "AWB",
                                    valueText = "${pro.wbKelvin}K",
                                    sliderValue = pro.wbKelvin.toFloat().coerceIn(2200f, 9500f),
                                    sliderRange = 2200f..9500f,
                                    onAutoToggle = { onUpdatePro { it.copy(wbPreset = WhiteBalancePreset.AUTO) } },
                                    onSlide = { k -> onUpdatePro { it.copy(wbKelvin = (k / 100f).roundToInt() * 100) } }
                                )
                            }
                        }
                    }

                    ProDialTab.LOOK -> {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CreativeLook.entries.forEach { look ->
                                val sel = settings.creativeLook == look
                                Column(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (sel) SonyOrange else Color(0xFF1A1D24))
                                        .border(0.6.dp, if (sel) SonyOrange else BorderHairline, RoundedCornerShape(4.dp))
                                        .clickable { onSelectLook(look) }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = look.code,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (sel) Color.Black else Color.White
                                    )
                                    Text(
                                        text = look.label,
                                        fontSize = 8.sp,
                                        color = if (sel) Color.Black else TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Single classic Sony Alpha bottom LCD exposure strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .border(0.5.dp, Color(0xFF1F232C))
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val shutterText = if (!pro.shutterAuto && mode == CameraMode.PRO) {
                ColorUtils.formatShutterSpeed(pro.shutterNs)
            } else if (telemetry.exposureTimeNs > 0L) {
                ColorUtils.formatShutterSpeed(telemetry.exposureTimeNs)
            } else "AUTO"
            SonyReadoutCell(
                value = shutterText,
                sub = "SS",
                selected = activeDial == ProDialTab.SHUTTER,
                warn = telemetry.isBlurRisk,
                onClick = { onToggleDial(ProDialTab.SHUTTER) }
            )

            // Fixed physical aperture readout (Sony Alpha style!)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 3.dp)
            ) {
                Text(
                    text = "F${String.format("%.1f", lens.aperture)}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFD1D5DB)
                )
                Text(
                    text = "AP",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 7.sp,
                    color = TextSecondary
                )
            }

            val isoText = if (!pro.isoAuto && mode == CameraMode.PRO) {
                "${pro.isoValue}"
            } else if (telemetry.iso > 0) "${telemetry.iso}" else "AUTO"
            SonyReadoutCell(
                value = isoText,
                sub = "ISO",
                selected = activeDial == ProDialTab.ISO,
                warn = telemetry.isNoiseAlert,
                onClick = { onToggleDial(ProDialTab.ISO) }
            )

            SonyReadoutCell(
                value = ColorUtils.formatEv(pro.evStep, lens.aeCompStep.toFloat()),
                sub = "EV",
                selected = activeDial == ProDialTab.EV,
                onClick = { onToggleDial(ProDialTab.EV) }
            )

            SonyReadoutCell(
                value = if (pro.wbPreset == WhiteBalancePreset.AUTO) "AWB" else "${pro.wbKelvin / 100}",
                sub = "WB",
                selected = activeDial == ProDialTab.WB,
                onClick = { onToggleDial(ProDialTab.WB) }
            )

            SonyReadoutCell(
                value = pro.focusMode.label,
                sub = "AF",
                selected = activeDial == ProDialTab.FOCUS,
                onClick = { onToggleDial(ProDialTab.FOCUS) }
            )

            SonyReadoutCell(
                value = settings.creativeLook.code,
                sub = "LOOK",
                selected = activeDial == ProDialTab.LOOK,
                accent = if (settings.creativeLook != CreativeLook.STANDARD) SonyOrange else Color.White,
                onClick = { onToggleDial(ProDialTab.LOOK) }
            )

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (pro.aeAfLocked) SonyOrange else Color(0xFF15181F))
                    .border(0.6.dp, if (pro.aeAfLocked) SonyOrange else Color(0xFF2D313A), RoundedCornerShape(3.dp))
                    .clickable { onUpdatePro { it.copy(aeAfLocked = !it.aeAfLocked) } },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (pro.aeAfLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    contentDescription = "AE/AF Lock",
                    tint = if (pro.aeAfLocked) Color.Black else Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun SonyReadoutCell(
    value: String,
    sub: String,
    selected: Boolean,
    warn: Boolean = false,
    accent: Color = Color.White,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(if (selected) SonyOrange.copy(alpha = 0.2f) else Color.Transparent)
            .border(
                width = if (selected) 0.9.dp else 0.dp,
                color = if (selected) SonyOrange else Color.Transparent,
                shape = RoundedCornerShape(3.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 2.dp)
    ) {
        Text(
            text = value,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            color = when {
                selected -> SonyOrange
                warn -> FocusAmber
                else -> accent
            }
        )
        Text(
            text = sub,
            fontFamily = FontFamily.Monospace,
            fontSize = 7.sp,
            color = if (selected) SonyOrange else TextSecondary
        )
    }
}

@Composable
private fun SonyRulerRow(
    label: String,
    autoActive: Boolean,
    autoLabel: String = "A",
    valueText: String,
    sliderValue: Float,
    sliderRange: ClosedFloatingPointRange<Float>,
    onAutoToggle: () -> Unit,
    onSlide: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // Subtle Sony ruler tick strip with orange center needle
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .padding(horizontal = 42.dp)
        ) {
            val count = 24
            val step = size.width / count
            for (i in 0..count) {
                val h = if (i % 6 == 0) size.height else size.height * 0.55f
                drawLine(
                    color = if (i == count / 2) SonyOrange else Color.White.copy(alpha = 0.28f),
                    start = Offset(i * step, size.height - h),
                    end = Offset(i * step, size.height),
                    strokeWidth = if (i == count / 2) 1.5.dp.toPx() else 0.8.dp.toPx()
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (autoActive) SonyOrange else Color(0xFF1E222A))
                    .clickable(onClick = onAutoToggle)
                    .padding(horizontal = 7.dp, vertical = 4.dp)
            ) {
                Text(
                    text = autoLabel,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (autoActive) Color.Black else Color.White
                )
            }
            Slider(
                value = sliderValue,
                onValueChange = onSlide,
                valueRange = sliderRange,
                modifier = Modifier.weight(1f).height(24.dp),
                colors = SliderDefaults.colors(
                    thumbColor = SonyOrange,
                    activeTrackColor = SonyOrange,
                    inactiveTrackColor = Color(0xFF333844)
                )
            )
            Text(
                text = valueText,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = SonyOrange,
                modifier = Modifier.widthIn(min = 46.dp)
            )
        }
    }
}

@Composable
private fun DialHint(text: String) {
    Text(
        text = text,
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        color = FocusAmber,
        modifier = Modifier.padding(vertical = 4.dp)
    )
}
