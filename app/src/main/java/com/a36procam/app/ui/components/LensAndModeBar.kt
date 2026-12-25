package com.a36procam.app.ui.components

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.a36procam.app.camera.CameraMode
import com.a36procam.app.camera.LensProfile
import com.a36procam.app.camera.LensRole
import com.a36procam.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Focal-length lens pills styled like Sony G-Master prime indicators (16mm / 25mm / 50mm / MAC).
 */
@Composable
fun LensSelectorBar(
    lenses: List<LensProfile>,
    activeLens: LensProfile?,
    zoomRatio: Float,
    onSelectLens: (LensProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    val backPills = lenses.filter {
        it.isBackFacing && it.role in setOf(
            LensRole.ULTRAWIDE,
            LensRole.MAIN,
            LensRole.TELE_CROP,
            LensRole.MACRO
        )
    }
    if (backPills.isEmpty() || activeLens?.isBackFacing == false) return

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black.copy(alpha = 0.72f))
            .border(0.7.dp, BorderHairline, RoundedCornerShape(4.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        backPills.forEach { lens ->
            val selected = activeLens?.id == lens.id &&
                activeLens.isZoomCropVirtual == lens.isZoomCropVirtual
            val label = when {
                selected && lens.role == LensRole.MAIN && zoomRatio > 1.05f ->
                    "${(lens.equivalent35mm * zoomRatio).toInt()}mm"
                selected && lens.role == LensRole.TELE_CROP && zoomRatio > 2.05f ->
                    "${(lens.equivalent35mm * zoomRatio).toInt()}mm"
                else -> lens.role.focalBadge
            }
            Box(
                modifier = Modifier
                    .height(26.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (selected) SonyOrange else Color.Transparent)
                    .clickable { onSelectLens(lens) }
                    .padding(horizontal = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) Color.Black else Color.White
                )
            }
        }
    }
}

/**
 * Sony Alpha Mode Dial strip: iAUTO | M | HDR+ | NIGHT | PORTRAIT | MACRO | MOVIE | S&Q
 */
@Composable
fun ModeCarouselBar(
    activeMode: CameraMode,
    isRecording: Boolean,
    onSelectMode: (CameraMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF060709))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CameraMode.entries.forEach { mode ->
            val selected = mode == activeMode
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clickable(enabled = !isRecording) { onSelectMode(mode) }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = mode.label,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                    letterSpacing = 0.8.sp,
                    color = if (selected) SonyOrange else Color(0xFF7B8392)
                )
                Spacer(Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .size(width = if (selected) 18.dp else 0.dp, height = 2.dp)
                        .background(SonyOrange)
                )
            }
        }
    }
}

/**
 * Authentic Sony physical control deck: PLAY | Fn | Shutter | C1 (Probe) | FLIP
 */
@Composable
fun ShutterDock(
    mode: CameraMode,
    isRecording: Boolean,
    isRecordingPaused: Boolean,
    isProcessing: Boolean,
    fnOpen: Boolean,
    latestThumbUri: String?,
    onOpenGallery: () -> Unit,
    onToggleFn: () -> Unit,
    onShutterClick: () -> Unit,
    onOpenProbe: () -> Unit,
    onFlipCamera: () -> Unit,
    onTogglePauseVideo: () -> Unit,
    onSnapshotVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isVideo = mode == CameraMode.VIDEO || mode == CameraMode.SLOW_QUICK
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF060709))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Slot 1: PLAY (Gallery) or Pause
        if (isRecording) {
            DeckButton(
                icon = if (isRecordingPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                label = if (isRecordingPaused) "RES" else "PAUS",
                onClick = onTogglePauseVideo
            )
        } else {
            GalleryThumbButton(uriString = latestThumbUri, onClick = onOpenGallery)
        }

        // Slot 2: Sony Fn button
        DeckTextButton(
            text = "Fn",
            sub = "QUICK",
            active = fnOpen,
            onClick = onToggleFn
        )

        // Slot 3: Machined Sony Shutter / Movie Record Button
        val innerColor by animateColorAsState(
            targetValue = when {
                isProcessing -> Color(0xFF475569)
                isVideo -> RecRed
                mode == CameraMode.PRO -> SonyOrange
                else -> Color(0xFFE5E7EB)
            },
            label = "shutterInnerColor"
        )
        val outerRingColor = if (isVideo) RecRed else if (mode == CameraMode.PRO) SonyOrange else Color(0xFF9CA3AF)
        val innerSize by animateDpAsState(targetValue = if (isRecording) 26.dp else 54.dp, label = "sSize")
        val innerCorner by animateDpAsState(targetValue = if (isRecording) 6.dp else 27.dp, label = "sCorner")

        Box(
            modifier = Modifier
                .size(70.dp)
                .clip(CircleShape)
                .background(Color(0xFF1A1D24))
                .border(2.5.dp, outerRingColor, CircleShape)
                .clickable(enabled = !isProcessing, onClick = onShutterClick),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(innerSize)
                    .clip(RoundedCornerShape(innerCorner))
                    .background(innerColor)
            )
        }

        // Slot 4: C1 (Camera2 Sensor Probe) or Snapshot while recording
        if (isRecording) {
            DeckButton(
                icon = Icons.Rounded.PhotoCamera,
                label = "SNAP",
                onClick = onSnapshotVideo
            )
        } else {
            DeckTextButton(
                text = "C1",
                sub = "PROBE",
                active = false,
                onClick = onOpenProbe
            )
        }

        // Slot 5: Flip Front/Back
        DeckButton(
            icon = Icons.Rounded.Cameraswitch,
            label = "FLIP",
            onClick = onFlipCamera
        )
    }
}

@Composable
private fun DeckButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .size(width = 44.dp, height = 46.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF14171D))
            .border(0.7.dp, Color(0xFF2D313A), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(label, fontFamily = FontFamily.Monospace, fontSize = 7.sp, color = TextSecondary)
    }
}

@Composable
private fun DeckTextButton(
    text: String,
    sub: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .size(width = 44.dp, height = 46.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) SonyOrange else Color(0xFF14171D))
            .border(0.8.dp, if (active) SonyOrange else Color(0xFF3A404D), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = text,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (active) Color.Black else Color.White
        )
        Text(
            text = sub,
            fontFamily = FontFamily.Monospace,
            fontSize = 6.5.sp,
            color = if (active) Color.Black else TextSecondary
        )
    }
}

@Composable
private fun GalleryThumbButton(uriString: String?, onClick: () -> Unit) {
    val context = LocalContext.current
    var thumb by remember { mutableStateOf<android.graphics.Bitmap?>(null) }

    LaunchedEffect(uriString) {
        thumb = if (uriString == null) null else withContext(Dispatchers.IO) {
            try {
                val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                context.contentResolver.openInputStream(Uri.parse(uriString))?.use { s ->
                    BitmapFactory.decodeStream(s, null, opts)
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 46.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFF14171D))
            .border(0.9.dp, Color(0xFF3E4452), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb!!.asImageBitmap(),
                contentDescription = "Play Gallery",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Text("PLAY", fontFamily = FontFamily.Monospace, fontSize = 6.5.sp, color = TextSecondary)
            }
        }
    }
}
