package com.a36procam.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ModalBottomSheet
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

@Composable
fun DiagnosticsSheet(
    diagnostics: DeviceDiagnostics?,
    activeLensId: String?,
    onPickLensDirect: (LensProfile) -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Camera2 & Sensor Probe",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            if (diagnostics == null) {
                Text("Probing hardware…", color = TextSecondary)
            } else {
                // Device summary card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF171A22))
                        .border(0.6.dp, BorderHairline, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${diagnostics.manufacturer} ${diagnostics.model} (${diagnostics.device})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (diagnostics.isSamsungA36) CinemaGold else Color.White
                    )
                    Text(
                        text = "Android ${diagnostics.androidVersion} (API ${diagnostics.sdkInt})",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    Text(
                        text = "Standard IDs: ${diagnostics.discoveredIds.joinToString(", ").ifEmpty { "none" }}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = Color(0xFFCBD5E1)
                    )
                    if (diagnostics.probedHiddenIds.isNotEmpty()) {
                        Text(
                            text = "Hidden Samsung Aux IDs Unlocked: ${diagnostics.probedHiddenIds.joinToString(", ")}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = HorizonGreen
                        )
                    }
                    Text(
                        text = "Tap any sensor card below to switch directly to that Camera ID.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }

                // Individual lens hardware cards
                diagnostics.lenses.filter { !it.isZoomCropVirtual }.forEach { lens ->
                    val isActive = lens.id == activeLensId
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isActive) Color(0xFF201D12) else Color(0xFF161920))
                            .border(
                                width = if (isActive) 1.2.dp else 0.6.dp,
                                color = if (isActive) CinemaGold else BorderHairline,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                onPickLensDirect(lens)
                                onDismiss()
                            }
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "ID ${lens.id} · ${lens.role.friendlyName}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (isActive) CinemaGold else Color.White
                            )
                            Text(
                                text = lens.hardwareLevelName,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = when (lens.hardwareLevelName) {
                                    "LEVEL_3", "FULL" -> HorizonGreen
                                    "LIMITED" -> CinemaGold
                                    else -> RecRed
                                }
                            )
                        }

                        Text(
                            text = "${lens.megapixelsLabel} (${lens.bestPhotoResolutionLabel}) · f/${lens.aperture} · ${lens.equivalent35mm}mm eq · FoV ${lens.fovHorizontalDeg.toInt()}° · ${CameraCapabilitiesProbe.estimateSensorDiagInches(lens)}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = Color(0xFFCBD5E1)
                        )

                        Text(
                            text = "ISO ${lens.isoRange.lower}–${lens.isoRange.upper} · Exp ${ColorUtils.formatShutterSpeed(lens.exposureTimeRangeNs.lower)} to ${ColorUtils.formatShutterSpeed(lens.exposureTimeRangeNs.upper)}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = TextSecondary
                        )

                        Text(
                            text = "Open Gate 4:3: ${lens.openGateLabel} (${lens.openGateVideoSizes.size} modes)",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = if (lens.maxOpenGateVideoSize != null) HdrCyan else TextSecondary
                        )

                        // Capability chips
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            CapBadge("RAW", lens.supportsRaw, HorizonGreen)
                            CapBadge("OG4:3", lens.maxOpenGateVideoSize != null, HdrCyan)
                            CapBadge("OIS", lens.supportsOis, SonyOrange)
                            CapBadge("EIS", lens.supportsEis, SonyOrange)
                            CapBadge("HLG10", lens.supportsHlg10, HdrCyan)
                            CapBadge("CURVE", lens.supportsContrastCurve, SonyOrange)
                        }

                        if (lens.availableExtensions.isNotEmpty()) {
                            Text(
                                text = "Vendor ISP Ext: ${lens.availableExtensions.joinToString(", ") { it.label }}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = HdrCyan
                            )
                        }
                        if (lens.highSpeedProfiles.isNotEmpty()) {
                            Text(
                                text = "Slow-Mo: ${lens.highSpeedProfiles.joinToString(", ") { it.label }}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = Color(0xFFC4B5FD)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CapBadge(text: String, supported: Boolean, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (supported) color.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.05f))
            .border(
                0.5.dp,
                if (supported) color.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.1f),
                RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = if (supported) color else Color(0xFF64748B)
        )
    }
}
