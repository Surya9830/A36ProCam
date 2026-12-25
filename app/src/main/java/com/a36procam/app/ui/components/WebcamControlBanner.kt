package com.a36procam.app.ui.components

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.a36procam.app.camera.WebcamCodec
import com.a36procam.app.camera.WebcamConfig
import com.a36procam.app.camera.WebcamStatus
import com.a36procam.app.ui.theme.*

/**
 * Sony-styled USB Tethering Webcam status & quick controls overlay shown in USB CAM mode.
 */
@Composable
fun WebcamControlBanner(
    config: WebcamConfig,
    status: WebcamStatus,
    onToggleCodec: () -> Unit,
    onCycleBitrate: () -> Unit,
    onToggleAudio: () -> Unit,
    onToggleDimSaver: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isLive = status.isVideoClientConnected

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xE80A0C10))
            .border(
                width = 1.dp,
                color = if (isLive) HorizonGreen else HdrCyan.copy(alpha = 0.7f),
                shape = RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isLive) HorizonGreen else SonyOrange)
                )
                Text(
                    text = if (isLive) "USB LIVE → PC" else "WAITING FOR PC",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isLive) HorizonGreen else SonyOrange
                )
            }
            Text(
                text = if (isLive) "${status.encodedKbps / 1000.0f} Mbps".replace(".0 Mbps", " Mbps")
                else status.primaryIp,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }

        Text(
            text = "IP: ${status.primaryIp}  ·  V:${config.videoPort}  A:${config.audioPort}  C:${config.controlPort}  ·  ${status.activeStreamLabel}",
            fontFamily = FontFamily.Monospace,
            fontSize = 8.5.sp,
            color = TextSecondary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MiniBtn(
                text = config.codec.label,
                active = config.codec == WebcamCodec.HEVC,
                accent = HdrCyan,
                onClick = onToggleCodec,
                modifier = Modifier.weight(1f)
            )
            MiniBtn(
                text = "${config.bitrateMbps}M",
                active = config.bitrateMbps >= 35,
                accent = SonyOrange,
                onClick = onCycleBitrate,
                modifier = Modifier.weight(1f)
            )
            MiniBtn(
                text = if (config.enableAudio) "MIC ON" else "MUTE",
                active = config.enableAudio,
                accent = HorizonGreen,
                onClick = onToggleAudio,
                modifier = Modifier.weight(1f)
            )
            MiniBtn(
                text = if (config.screenDimSaver) "DIM ON" else "DIM",
                active = config.screenDimSaver,
                accent = SonyOrange,
                onClick = onToggleDimSaver,
                modifier = Modifier.weight(1f)
            )
            MiniBtn(
                text = "TETHER",
                active = false,
                accent = HdrCyan,
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent("android.settings.TETHER_SETTINGS").apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    }.onFailure {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        }
                    }
                },
                modifier = Modifier.weight(1.1f)
            )
        }
    }
}

@Composable
private fun MiniBtn(
    text: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(26.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(if (active) accent.copy(alpha = 0.22f) else Color(0xFF171A21))
            .border(0.6.dp, if (active) accent else BorderHairline, RoundedCornerShape(3.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) accent else Color.White
        )
    }
}
