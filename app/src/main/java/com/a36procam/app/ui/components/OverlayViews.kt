package com.a36procam.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.a36procam.app.camera.GridMode
import com.a36procam.app.camera.LiveTelemetry
import com.a36procam.app.ui.theme.CinemaGold
import com.a36procam.app.ui.theme.HorizonGreen
import com.a36procam.app.ui.theme.RecRed
import com.a36procam.app.ui.theme.SurfaceGlass
import kotlin.math.abs

@Composable
fun AnalysisOverlayImage(
    bitmap: Bitmap?,
    modifier: Modifier = Modifier
) {
    if (bitmap == null) return
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "Focus Peaking / Zebra overlay",
        contentScale = ContentScale.Crop,
        modifier = modifier.fillMaxSize()
    )
}

@Composable
fun CompositionGridOverlay(
    gridMode: GridMode,
    modifier: Modifier = Modifier
) {
    if (gridMode == GridMode.OFF) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val color = Color.White.copy(alpha = 0.28f)
        val stroke = 1.dp.toPx()

        when (gridMode) {
            GridMode.THIRDS -> {
                for (i in 1..2) {
                    drawLine(color, Offset(w * i / 3f, 0f), Offset(w * i / 3f, h), stroke)
                    drawLine(color, Offset(0f, h * i / 3f), Offset(w, h * i / 3f), stroke)
                }
            }
            GridMode.GRID_4X4 -> {
                for (i in 1..3) {
                    drawLine(color, Offset(w * i / 4f, 0f), Offset(w * i / 4f, h), stroke)
                    drawLine(color, Offset(0f, h * i / 4f), Offset(w, h * i / 4f), stroke)
                }
            }
            GridMode.GOLDEN -> {
                val phi1 = 0.382f
                val phi2 = 0.618f
                drawLine(color, Offset(w * phi1, 0f), Offset(w * phi1, h), stroke)
                drawLine(color, Offset(w * phi2, 0f), Offset(w * phi2, h), stroke)
                drawLine(color, Offset(0f, h * phi1), Offset(w, h * phi1), stroke)
                drawLine(color, Offset(0f, h * phi2), Offset(w, h * phi2), stroke)
            }
            GridMode.OFF -> Unit
        }
    }
}

@Composable
fun VirtualHorizonOverlay(
    rollDeg: Float,
    isAligned: Boolean,
    modifier: Modifier = Modifier
) {
    val lineColor = if (isAligned) HorizonGreen else Color.White.copy(alpha = 0.72f)
    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val innerGap = 18.dp.toPx()
        val armLen = 46.dp.toPx()

        // Fixed reference ticks
        drawLine(
            color = lineColor.copy(alpha = 0.4f),
            start = Offset(cx - armLen - 16.dp.toPx(), cy),
            end = Offset(cx - armLen - 6.dp.toPx(), cy),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = lineColor.copy(alpha = 0.4f),
            start = Offset(cx + armLen + 6.dp.toPx(), cy),
            end = Offset(cx + armLen + 16.dp.toPx(), cy),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Rotating horizon indicator
        rotate(degrees = -rollDeg.coerceIn(-45f, 45f), pivot = Offset(cx, cy)) {
            drawLine(
                color = lineColor,
                start = Offset(cx - armLen, cy),
                end = Offset(cx - innerGap, cy),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = lineColor,
                start = Offset(cx + innerGap, cy),
                end = Offset(cx + armLen, cy),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(
                color = lineColor,
                radius = 2.5.dp.toPx(),
                center = Offset(cx, cy)
            )
        }
    }
}

@Composable
fun FocusReticleOverlay(
    normX: Float,
    normY: Float,
    isLocked: Boolean,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val boxSize = 68.dp
        val xOffset = (maxWidth * normX) - (boxSize / 2)
        val yOffset = (maxHeight * normY) - (boxSize / 2)
        val color = if (isLocked) CinemaGold else Color.White

        Box(
            modifier = Modifier
                .offset(x = xOffset.coerceIn(8.dp, maxWidth - boxSize - 8.dp),
                    y = yOffset.coerceIn(8.dp, maxHeight - boxSize - 8.dp))
                .size(boxSize)
                .border(1.5.dp, color, RoundedCornerShape(6.dp))
        ) {
            if (isLocked) {
                Text(
                    text = "AE/AF LOCK",
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (-16).dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(CinemaGold)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
fun LiveHistogramBadge(
    telemetry: LiveTelemetry,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceGlass)
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .width(116.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        ) {
            val w = size.width
            val h = size.height
            drawCurve(telemetry.rHistogram, Color(0xFFFF5252).copy(alpha = 0.55f), w, h)
            drawCurve(telemetry.gHistogram, Color(0xFF69F0AE).copy(alpha = 0.50f), w, h)
            drawCurve(telemetry.bHistogram, Color(0xFF40C4FF).copy(alpha = 0.55f), w, h)
            drawCurve(telemetry.lumaHistogram, Color.White.copy(alpha = 0.85f), w, h, strokeOnly = true)
        }
        Spacer(Modifier.height(3.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val clipColor = if (telemetry.overexposedPercent >= 3.5f) RecRed else Color(0xFF94A3B8)
            Text(
                text = "RGB",
                fontFamily = FontFamily.Monospace,
                fontSize = 8.sp,
                color = Color(0xFFCBD5E1)
            )
            Text(
                text = if (telemetry.overexposedPercent >= 1f) {
                    "CLIP ${String.format("%.0f%%", telemetry.overexposedPercent)}"
                } else "OK",
                fontFamily = FontFamily.Monospace,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                color = clipColor
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCurve(
    bins: FloatArray,
    color: Color,
    w: Float,
    h: Float,
    strokeOnly: Boolean = false
) {
    if (bins.isEmpty()) return
    val path = Path()
    val step = w / (bins.size - 1).coerceAtLeast(1)
    path.moveTo(0f, h)
    for (i in bins.indices) {
        val x = i * step
        val y = h - (bins[i].coerceIn(0f, 1f) * h)
        path.lineTo(x, y)
    }
    if (strokeOnly) {
        drawPath(path, color = color, style = Stroke(width = 1.2.dp.toPx()))
    } else {
        path.lineTo(w, h)
        path.close()
        drawPath(path, color = color)
    }
}

@Composable
fun AudioMeterBar(
    amplitude: Float,
    modifier: Modifier = Modifier
) {
    val activeBars = (amplitude * 12).toInt().coerceIn(0, 12)
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceGlass)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until 12) {
            val active = i < activeBars
            val color = when {
                !active -> Color.White.copy(alpha = 0.14f)
                i >= 10 -> RecRed
                i >= 7 -> CinemaGold
                else -> HorizonGreen
            }
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(if (i % 2 == 0) 10.dp else 7.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(color)
            )
        }
    }
}

@Composable
fun TelemetryChipBar(
    iso: Int,
    exposureNs: Long,
    rollDeg: Float,
    is50MpActive: Boolean,
    isRawActive: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceGlass)
            .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iso > 0) {
            Text(
                text = "ISO $iso",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = Color.White
            )
        }
        if (exposureNs > 0L) {
            Text(
                text = com.a36procam.app.camera.ColorUtils.formatShutterSpeed(exposureNs),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = Color.White
            )
        }
        if (is50MpActive) {
            Text(
                text = "50MP",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = CinemaGold
            )
        }
        if (isRawActive) {
            Text(
                text = "DNG",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = HorizonGreen
            )
        }
        if (abs(rollDeg) > 0.3f) {
            Text(
                text = String.format("%.1f°", rollDeg),
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                color = if (abs(rollDeg) <= 1.2f) HorizonGreen else Color(0xFF94A3B8)
            )
        }
    }
}
