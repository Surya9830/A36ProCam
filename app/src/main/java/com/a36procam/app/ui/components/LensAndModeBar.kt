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
import com.a36procam.app.ui.theme.CinemaGold
import com.a36procam.app.ui.theme.RecRed
import com.a36procam.app.ui.theme.SurfaceGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
            .clip(RoundedCornerShape(22.dp))
            .background(SurfaceGlass)
            .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        backPills.forEach { lens ->
            val selected = activeLens?.id == lens.id &&
                activeLens.isZoomCropVirtual == lens.isZoomCropVirtual
            val label = when {
                selected && lens.role == LensRole.MAIN && zoomRatio > 1.05f ->
                    String.format("%.1fx", zoomRatio)
                selected && lens.role == LensRole.TELE_CROP && zoomRatio > 2.05f ->
                    String.format("%.1fx", zoomRatio)
                lens.role == LensRole.MACRO -> "MACRO"
                else -> lens.role.shortLabel
            }
            Box(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(if (selected) CinemaGold else Color.Transparent)
                    .clickable { onSelectLens(lens) }
                    .padding(horizontal = if (lens.role == LensRole.MACRO) 9.dp else 11.dp),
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
    }
}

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
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CameraMode.entries.forEach { mode ->
            val selected = mode == activeMode
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isRecording) { onSelectMode(mode) }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = mode.label,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    letterSpacing = 1.sp,
                    color = if (selected) CinemaGold else Color(0xFF94A3B8)
                )
                Spacer(Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .size(width = if (selected) 16.dp else 0.dp, height = 2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(CinemaGold)
                )
            }
        }
    }
}

@Composable
fun ShutterDock(
    mode: CameraMode,
    isRecording: Boolean,
    isRecordingPaused: Boolean,
    isProcessing: Boolean,
    latestThumbUri: String?,
    onOpenGallery: () -> Unit,
    onShutterClick: () -> Unit,
    onFlipCamera: () -> Unit,
    onTogglePauseVideo: () -> Unit,
    onSnapshotVideo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left slot: Gallery thumbnail OR Pause button during video recording
        if (isRecording) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                    .clickable(onClick = onTogglePauseVideo),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isRecordingPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = "Pause/Resume",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        } else {
            GalleryThumbButton(
                uriString = latestThumbUri,
                onClick = onOpenGallery
            )
        }

        // Center slot: Shutter / Video Record Button
        val isVideo = mode == CameraMode.VIDEO
        val innerColor by animateColorAsState(
            targetValue = when {
                isProcessing -> Color(0xFF475569)
                isVideo -> RecRed
                mode == CameraMode.PRO -> CinemaGold
                else -> Color.White
            },
            label = "shutterInnerColor"
        )
        val innerSize by animateDpAsState(
            targetValue = if (isRecording) 30.dp else 62.dp,
            label = "shutterInnerSize"
        )
        val innerCorner by animateDpAsState(
            targetValue = if (isRecording) 8.dp else 31.dp,
            label = "shutterInnerCorner"
        )

        Box(
            modifier = Modifier
                .size(78.dp)
                .clip(CircleShape)
                .border(3.dp, Color.White, CircleShape)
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

        // Right slot: Flip Front/Back OR Snapshot during video recording
        if (isRecording) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                    .clickable(onClick = onSnapshotVideo),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoCamera,
                    contentDescription = "Snapshot",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                    .clickable(onClick = onFlipCamera),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Cameraswitch,
                    contentDescription = "Flip Camera",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun GalleryThumbButton(
    uriString: String?,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var thumb by remember { mutableStateOf<android.graphics.Bitmap?>(null) }

    LaunchedEffect(uriString) {
        thumb = if (uriString == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                try {
                    val uri = Uri.parse(uriString)
                    val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, opts)
                    }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(Color(0xFF1E222A))
            .border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb!!.asImageBitmap(),
                contentDescription = "Gallery",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.PhotoLibrary,
                contentDescription = "Gallery",
                tint = Color(0xFF94A3B8),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}
