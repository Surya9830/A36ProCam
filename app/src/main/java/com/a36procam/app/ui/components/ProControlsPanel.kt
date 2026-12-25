package com.a36procam.app.ui.components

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.a36procam.app.camera.*
import com.a36procam.app.ui.ProDialTab
import com.a36procam.app.ui.theme.CinemaGold
import com.a36procam.app.ui.theme.SurfaceGlass
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

private val standardIsos = listOf(50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 6400)
private val standardShuttersNs = listOf(
    83_333L,        // 1/12000
    125_000L,       // 1/8000
    250_000L,       // 1/4000
    500_000L,       // 1/2000
    1_000_000L,     // 1/1000
    2_000_000L,     // 1/500
    4_000_000L,     // 1/250
    8_000_000L,     // 1/125
    16_666_667L,    // 1/60
    33_333_333L,    // 1/30
    66_666_667L,    // 1/15
    125_000_000L,   // 1/8
    250_000_000L,   // 1/4
    500_000_000L,   // 0.5"
    1_000_000_000L, // 1"
    2_000_000_000L, // 2"
    4_000_000_000L, // 4"
    8_000_000_000L, // 8"
    15_000_000_000L,// 15"
    30_000_000_000L // 30"
)

@Composable
fun ProControlsPanel(
    lens: LensProfile?,
    pro: ProManualState,
    activeDial: ProDialTab,
    onSelectDial: (ProDialTab) -> Unit,
    onUpdatePro: ((ProManualState) -> ProManualState) -> Unit,
    modifier: Modifier = Modifier
) {
    if (lens == null) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceGlass)
            .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Active dial slider row
        when (activeDial) {
            ProDialTab.ISO -> {
                if (!lens.supportsManualSensor) {
                    LimitedNotice("ISO locked to AUTO on ${lens.role.shortLabel} (${lens.hardwareLevelName})")
                } else {
                    val isos = standardIsos.filter { it in lens.isoRange.lower..lens.isoRange.upper }
                        .ifEmpty { listOf(lens.isoRange.lower, lens.isoRange.upper) }
                    val idx = isos.indexOfFirst { it >= pro.isoValue }.let { if (it < 0) 0 else it }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AutoToggleChip(active = pro.isoAuto) {
                            onUpdatePro { it.copy(isoAuto = !it.isoAuto) }
                        }
                        Slider(
                            value = idx.toFloat(),
                            onValueChange = { v ->
                                val picked = isos[v.roundToInt().coerceIn(0, isos.lastIndex)]
                                onUpdatePro { it.copy(isoAuto = false, isoValue = picked) }
                            },
                            valueRange = 0f..(isos.lastIndex.coerceAtLeast(1).toFloat()),
                            modifier = Modifier.weight(1f),
                            colors = goldSliderColors()
                        )
                        DialValueBadge(if (pro.isoAuto) "AUTO" else "${pro.isoValue}")
                    }
                }
            }

            ProDialTab.SHUTTER -> {
                if (!lens.supportsManualSensor) {
                    LimitedNotice("Shutter locked to AUTO on ${lens.role.shortLabel}")
                } else {
                    val speeds = standardShuttersNs.filter {
                        it in lens.exposureTimeRangeNs.lower..lens.exposureTimeRangeNs.upper
                    }.ifEmpty { listOf(lens.exposureTimeRangeNs.lower, lens.exposureTimeRangeNs.upper) }
                    val idx = speeds.indexOfFirst { it >= pro.shutterNs }.let { if (it < 0) speeds.lastIndex / 2 else it }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AutoToggleChip(active = pro.shutterAuto) {
                            onUpdatePro { it.copy(shutterAuto = !it.shutterAuto) }
                        }
                        Slider(
                            value = idx.toFloat(),
                            onValueChange = { v ->
                                val picked = speeds[v.roundToInt().coerceIn(0, speeds.lastIndex)]
                                onUpdatePro { it.copy(shutterAuto = false, shutterNs = picked) }
                            },
                            valueRange = 0f..(speeds.lastIndex.coerceAtLeast(1).toFloat()),
                            modifier = Modifier.weight(1f),
                            colors = goldSliderColors()
                        )
                        DialValueBadge(if (pro.shutterAuto) "AUTO" else ColorUtils.formatShutterSpeed(pro.shutterNs))
                    }
                }
            }

            ProDialTab.EV -> {
                val min = lens.aeCompRange.lower.toFloat()
                val max = lens.aeCompRange.upper.toFloat()
                val stepRatio = lens.aeCompStep.toFloat()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AutoToggleChip(label = "0", active = pro.evStep == 0) {
                        onUpdatePro { it.copy(evStep = 0) }
                    }
                    Slider(
                        value = pro.evStep.toFloat().coerceIn(min, max),
                        onValueChange = { v -> onUpdatePro { it.copy(evStep = v.roundToInt()) } },
                        valueRange = min..max.coerceAtLeast(min + 1f),
                        modifier = Modifier.weight(1f),
                        colors = goldSliderColors()
                    )
                    DialValueBadge(ColorUtils.formatEv(pro.evStep, stepRatio))
                }
            }

            ProDialTab.FOCUS -> {
                if (!lens.supportsAutofocus || !lens.supportsManualSensor || lens.minFocusDistance <= 0f) {
                    LimitedNotice("Fixed-focus lens (${lens.role.shortLabel})")
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AutoToggleChip(
                            label = pro.focusMode.label,
                            active = pro.focusMode != FocusModeSetting.MF
                        ) {
                            onUpdatePro {
                                val next = when (it.focusMode) {
                                    FocusModeSetting.AFC -> FocusModeSetting.AFS
                                    FocusModeSetting.AFS -> FocusModeSetting.MF
                                    FocusModeSetting.MF -> FocusModeSetting.AFC
                                }
                                it.copy(focusMode = next)
                            }
                        }
                        Slider(
                            value = pro.focusDistance.coerceIn(0f, lens.minFocusDistance),
                            onValueChange = { d ->
                                onUpdatePro { it.copy(focusMode = FocusModeSetting.MF, focusDistance = d) }
                            },
                            valueRange = 0f..lens.minFocusDistance,
                            modifier = Modifier.weight(1f),
                            colors = goldSliderColors()
                        )
                        val label = when {
                            pro.focusMode != FocusModeSetting.MF -> pro.focusMode.label
                            pro.focusDistance <= 0.1f -> "∞"
                            else -> String.format("%.2fm", 1f / pro.focusDistance)
                        }
                        DialValueBadge(label)
                    }
                }
            }

            ProDialTab.WB -> {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WhiteBalancePreset.entries.forEach { preset ->
                            val selected = pro.wbPreset == preset
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) CinemaGold else Color.White.copy(alpha = 0.08f))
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
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) Color.Black else Color.White
                                )
                            }
                        }
                    }
                    if (pro.wbPreset != WhiteBalancePreset.AUTO) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Slider(
                                value = pro.wbKelvin.toFloat().coerceIn(2200f, 9500f),
                                onValueChange = { k ->
                                    onUpdatePro { it.copy(wbKelvin = (k / 100f).roundToInt() * 100) }
                                },
                                valueRange = 2200f..9500f,
                                modifier = Modifier.weight(1f),
                                colors = goldSliderColors()
                            )
                            DialValueBadge("${pro.wbKelvin}K")
                        }
                    }
                }
            }
        }

        // Bottom selector strip: ISO | SS | EV | MF | WB | AE/AF Lock
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProDialTab.entries.forEach { tab ->
                val selected = activeDial == tab
                val readout = when (tab) {
                    ProDialTab.ISO -> if (pro.isoAuto) "AUTO" else "${pro.isoValue}"
                    ProDialTab.SHUTTER -> if (pro.shutterAuto) "AUTO" else ColorUtils.formatShutterSpeed(pro.shutterNs)
                    ProDialTab.EV -> ColorUtils.formatEv(pro.evStep, lens.aeCompStep.toFloat())
                    ProDialTab.FOCUS -> if (pro.focusMode != FocusModeSetting.MF) pro.focusMode.label else "MF"
                    ProDialTab.WB -> if (pro.wbPreset == WhiteBalancePreset.AUTO) "AWB" else "${pro.wbKelvin}K"
                }
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) CinemaGold.copy(alpha = 0.16f) else Color.Transparent)
                        .clickable { onSelectDial(tab) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = tab.label,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) CinemaGold else Color(0xFF94A3B8)
                    )
                    Text(
                        text = readout,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) Color.White else Color(0xFFE2E8F0)
                    )
                }
            }

            // AE/AF Lock button
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (pro.aeAfLocked) CinemaGold else Color.White.copy(alpha = 0.08f))
                    .clickable { onUpdatePro { it.copy(aeAfLocked = !it.aeAfLocked) } },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (pro.aeAfLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    contentDescription = "AE/AF Lock",
                    tint = if (pro.aeAfLocked) Color.Black else Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun AutoToggleChip(
    active: Boolean,
    label: String = "A",
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) CinemaGold else Color.White.copy(alpha = 0.1f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) Color.Black else Color.White
        )
    }
}

@Composable
private fun DialValueBadge(text: String) {
    Text(
        text = text,
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = CinemaGold,
        modifier = Modifier.widthIn(min = 44.dp)
    )
}

@Composable
private fun LimitedNotice(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        color = Color(0xFFFCD34D),
        modifier = Modifier.padding(vertical = 8.dp)
    )
}

@Composable
private fun goldSliderColors() = SliderDefaults.colors(
    thumbColor = CinemaGold,
    activeTrackColor = CinemaGold,
    inactiveTrackColor = Color.White.copy(alpha = 0.22f)
)
