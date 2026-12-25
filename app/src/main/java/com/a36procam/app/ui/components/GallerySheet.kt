package com.a36procam.app.ui.components

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.a36procam.app.camera.ColorUtils
import com.a36procam.app.camera.MediaItem
import com.a36procam.app.data.ExifMetadata
import com.a36procam.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun GallerySheet(
    items: List<MediaItem>,
    selectedExif: ExifMetadata?,
    onRequestExif: (MediaItem) -> Unit,
    onDeleteItem: (MediaItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedItem by remember { mutableStateOf<MediaItem?>(items.firstOrNull()) }
    var showExif by remember { mutableStateOf(false) }

    LaunchedEffect(selectedItem?.uriString) {
        selectedItem?.let { if (!it.isVideo) onRequestExif(it) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = OledBlack,
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .padding(horizontal = 14.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "A36 ProCam Gallery (${items.size})",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                selectedItem?.let { item ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!item.isVideo) {
                            IconButtonSmall(Icons.Rounded.Info, active = showExif) {
                                showExif = !showExif
                            }
                        }
                        IconButtonSmall(Icons.Rounded.Share) {
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = item.mimeType
                                putExtra(Intent.EXTRA_STREAM, Uri.parse(item.uriString))
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(share, "Share capture"))
                        }
                        IconButtonSmall(Icons.Rounded.DeleteOutline, tint = RecRed) {
                            onDeleteItem(item)
                            selectedItem = items.firstOrNull { it.uriString != item.uriString }
                        }
                    }
                }
            }

            if (items.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text("No captures yet — saved to DCIM/A36ProCam", color = TextSecondary)
                }
            } else {
                // Active Preview with Pinch-to-Zoom
                val current = selectedItem ?: items.first()
                var scale by remember(current.uriString) { mutableFloatStateOf(1f) }
                var offsetX by remember(current.uriString) { mutableFloatStateOf(0f) }
                var offsetY by remember(current.uriString) { mutableFloatStateOf(0f) }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF0D0F14))
                        .pointerInput(current.uriString) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = newScale
                                if (newScale > 1f) {
                                    offsetX += pan.x
                                    offsetY += pan.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (current.isVideo) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.clickable {
                                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.parse(current.uriString), "video/*")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(viewIntent)
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayCircleFilled,
                                contentDescription = "Play video",
                                tint = CinemaGold,
                                modifier = Modifier.size(64.dp)
                            )
                            Text(current.displayName, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            Text(
                                "${current.width}×${current.height} · ${ColorUtils.formatFileSize(current.sizeBytes)} · Tap to play",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                        }
                    } else {
                        GalleryBitmapImage(
                            uriString = current.uriString,
                            sampleSize = 2,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offsetX
                                    translationY = offsetY
                                }
                        )
                    }

                    // Format badge
                    if (current.isRaw || current.isVideo) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (current.isRaw) HorizonGreen else HdrCyan)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (current.isRaw) "RAW DNG" else "VIDEO",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black
                            )
                        }
                    }

                    // EXIF inspector overlay
                    if (showExif && !current.isVideo && selectedExif != null) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.8f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(current.displayName, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = CinemaGold)
                            Text(
                                "${current.width}×${current.height} · ${ColorUtils.formatFileSize(current.sizeBytes)} · ${selectedExif.aperture} · ${selectedExif.shutter} · ISO ${selectedExif.iso} · ${selectedExif.focalLength}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = Color.White
                            )
                            Text(
                                "${selectedExif.software} · GPS: ${selectedExif.gps}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }

                // Thumbnail strip
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 62.dp),
                    modifier = Modifier.fillMaxWidth().height(126.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(items, key = { it.uriString }) { item ->
                        val isSel = item.uriString == current.uriString
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF1A1E26))
                                .border(
                                    width = if (isSel) 2.dp else 0.5.dp,
                                    color = if (isSel) CinemaGold else BorderHairline,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { selectedItem = item },
                            contentAlignment = Alignment.Center
                        ) {
                            if (item.isVideo) {
                                Icon(Icons.Rounded.Videocam, null, tint = HdrCyan, modifier = Modifier.size(22.dp))
                            } else {
                                GalleryBitmapImage(
                                    uriString = item.uriString,
                                    sampleSize = 10,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            if (item.isRaw) {
                                Text(
                                    text = "RAW",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = HorizonGreen,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .background(Color.Black.copy(alpha = 0.7f))
                                        .padding(horizontal = 3.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryBitmapImage(
    uriString: String,
    sampleSize: Int,
    contentScale: ContentScale,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var bmp by remember(uriString, sampleSize) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uriString, sampleSize) {
        bmp = withContext(Dispatchers.IO) {
            try {
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                context.contentResolver.openInputStream(Uri.parse(uriString))?.use { s ->
                    BitmapFactory.decodeStream(s, null, opts)
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    if (bmp != null) {
        Image(
            bitmap = bmp!!.asImageBitmap(),
            contentDescription = null,
            contentScale = contentScale,
            modifier = modifier
        )
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Image, null, tint = Color(0xFF475569))
        }
    }
}

@Composable
private fun IconButtonSmall(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean = false,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (active) CinemaGold else Color.White.copy(alpha = 0.1f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) Color.Black else tint,
            modifier = Modifier.size(18.dp)
        )
    }
}
