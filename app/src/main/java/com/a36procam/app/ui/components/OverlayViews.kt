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
import androidx.compose.ui.geometry.Size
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
import com.a36procam.app.camera.FrameGuideOption
import com.a36procam.app.camera.GridMode
import com.a36procam.app.camera.LiveTelemetry
import com.a36procam.app.ui.theme.*
import kotlin.math.abs

@Composable
fun AnalysisOverlayImage(bitmap: Bitmap?, modifier: Modifier = Modifier) {
    if (bitmap == null) return
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "Focus Peaking / Zebra overlay",
        contentScale = ContentScale.Crop,
        modifier = modifier.fillMaxSize()
    )
}

/**
 * Crisp Sony EVF corner framing ticks.
 */
@Composable
fun SonyCornerMarksOverlay(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize().padding(6.dp)) {
        val w = size.width
        val h = size.height
        val len = 14.dp.toPx()
        val stroke = 1.2.dp.toPx()
        val color = Color.White.copy(alpha = 0.45f)

        // Top-left
        drawLine(color, Offset(0f, 0f), Offset(len, 0f), stroke)
        drawLine(color, Offset(0f, 0f), Offset(0f, len), stroke)
        // Top-right
        drawLine(color, Offset(w, 0f), Offset(w - len, 0f), stroke)
        drawLine(color, Offset(w, 0f), Offset(w, len), stroke)
        // Bottom-left
        drawLine(color, Offset(0f, h), Offset(len, h), stroke)
        drawLine(color, Offset(0f, h), Offset(0f, h - len), stroke)
        // Bottom-right
        drawLine(color, Offset(w, h), Offset(w - len, h), stroke)
        drawLine(color, Offset(w, h), Offset(w, h - len), stroke)
    }
}

/**
 * Draws Open Gate 4:3 crop guides (16:9, 2.39:1 Cinema Anamorphic, or 9:16 Vertical Reels/Shorts)
 * so you can compose multi-platform frames while capturing the full 4:3 sensor!
 */
@Composable
fun OpenGateGuideOverlay(
    guide: FrameGuideOption,
    modifier: Modifier = Modifier
) {
    if (guide == FrameGuideOption.OFF) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val vw = size.width
        val vh = size.height
        // Assume active portrait viewfinder corresponds to sensor mounted 90° (treat guide relative to 3:4 portrait or horizontal box)
        val viewRatio = vw / vh
        val shade = Color.Black.copy(alpha = 0.42f)
        val lineColor = HdrCyan.copy(alpha = 0.85f)
        val stroke = 1.dp.toPx()

        when (guide) {
            FrameGuideOption.GUIDE_16_9 -> {
                // Horizontal 16:9 strip inside 4:3/tall frame (for portrait/landscape YouTube framing)
                val targetH = vw * (9f / 16f)
                val top = (vh - targetH) / 2f
                if (top > 0f) {
                    drawRect(shade, Offset(0f, 0f), Size(vw, top))
                    drawRect(shade, Offset(0f, top + targetH), Size(vw, top))
                    drawLine(lineColor, Offset(0f, top), Offset(vw, top), stroke)
                    drawLine(lineColor, Offset(0f, top + targetH), Offset(vw, top + targetH), stroke)
                }
            }
            FrameGuideOption.GUIDE_239_1 -> {
                // Ultra-wide 2.39:1 Anamorphic Cinema scope bars
                val targetH = vw / 2.39f
                val top = (vh - targetH) / 2f
                if (top > 0f) {
                    drawRect(shade, Offset(0f, 0f), Size(vw, top))
                    drawRect(shade, Offset(0f, top + targetH), Size(vw, top))
                    drawLine(SonyOrange.copy(alpha = 0.85f), Offset(0f, top), Offset(vw, top), stroke)
                    drawLine(SonyOrange.copy(alpha = 0.85f), Offset(0f, top + targetH), Offset(vw, top + targetH), stroke)
                }
            }
            FrameGuideOption.GUIDE_9_16 -> {
                val targetW = vh * (9f / 16f)
                if (targetW < vw) {
                    val side = (vw - targetW) / 2f
                    drawRect(shade, Offset(0f, 0f), Size(side, vh))
                    drawRect(shade, Offset(side + targetW, 0f), Size(side, vh))
                    drawLine(lineColor, Offset(side, 0f), Offset(side, vh), stroke)
                    drawLine(lineColor, Offset(side + targetW, 0f), Offset(side + targetW, vh), stroke)
                } else if (viewRatio < 9f / 16f) {
                    drawRect(lineColor, Offset(2f, 2f), Size(vw - 4f, vh - 4f), style = Stroke(stroke))
                }
            }
            FrameGuideOption.OFF -> Unit
        }
    }
}

@Composable
fun CompositionGridOverlay(gridMode: GridMode, modifier: Modifier = Modifier) {
    if (gridMode == GridMode.OFF) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val color = Color.White.copy(alpha = 0.24f)
        val stroke = 0.8.dp.toPx()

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
                drawLine(color, Offset(w * 0.382f, 0f), Offset(w * 0.382f, h), stroke)
                drawLine(color, Offset(w * 0.618f, 0f), Offset(w * 0.618f, h), stroke)
                drawLine(color, Offset(0f, h * 0.382f), Offset(w, h * 0.382f), stroke)
                drawLine(color, Offset(0f, h * 0.618f), Offset(w, h * 0.618f), stroke)
            }
            GridMode.OFF -> Unit
        }
    }
}

@Composable
fun VirtualHorizonOverlay(rollDeg: Float, isAligned: Boolean, modifier: Modifier = Modifier) {
    val lineColor = if (isAligned) HorizonGreen else Color.White.copy(alpha = 0.65f)
    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val innerGap = 18.dp.toPx()
        val armLen = 48.dp.toPx()

        // Fixed Sony-style outer reference wings
        drawLine(lineColor.copy(alpha = 0.4f), Offset(cx - armLen - 16.dp.toPx(), cy), Offset(cx - armLen - 6.dp.toPx(), cy), 1.4.dp.toPx(), StrokeCap.Round)
        drawLine(lineColor.copy(alpha = 0.4f), Offset(cx + armLen + 6.dp.toPx(), cy), Offset(cx + armLen + 16.dp.toPx(), cy), 1.4.dp.toPx(), StrokeCap.Round)

        rotate(degrees = -rollDeg.coerceIn(-45f, 45f), pivot = Offset(cx, cy)) {
            drawLine(lineColor, Offset(cx - armLen, cy), Offset(cx - innerGap, cy), 1.8.dp.toPx(), StrokeCap.Round)
            drawLine(lineColor, Offset(cx + innerGap, cy), Offset(cx + armLen, cy), 1.8.dp.toPx(), StrokeCap.Round)
            drawCircle(lineColor, radius = 2.dp.toPx(), center = Offset(cx, cy))
        }
    }
}

@Composable
fun FocusReticleOverlay(normX: Float, normY: Float, isLocked: Boolean, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val boxSize = 64.dp
        val xOffset = (maxWidth * normX) - (boxSize / 2)
        val yOffset = (maxHeight * normY) - (boxSize / 2)
        val color = if (isLocked) HorizonGreen else SonyOrange

        Box(
            modifier = Modifier
                .offset(
                    x = xOffset.coerceIn(8.dp, maxWidth - boxSize - 8.dp),
                    y = yOffset.coerceIn(8.dp, maxHeight - boxSize - 8.dp)
                )
                .size(boxSize)
                .border(1.4.dp, color, RoundedCornerShape(2.dp))
        ) {
            if (isLocked) {
                Text(
                    text = "AE/AF-L",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = (-14).dp)
                        .background(HorizonGreen)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
fun LiveHistogramBadge(telemetry: LiveTelemetry, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black.copy(alpha = 0.62f))
            .border(0.6.dp, Color(0xFF3A404D), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 5.dp)
            .width(106.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(30.dp)) {
            val w = size.width
            val h = size.height
            drawCurve(telemetry.rHistogram, Color(0xFFFF453A).copy(alpha = 0.52f), w, h)
            drawCurve(telemetry.gHistogram, Color(0xFF32D74B).copy(alpha = 0.45f), w, h)
            drawCurve(telemetry.bHistogram, Color(0xFF0A84FF).copy(alpha = 0.52f), w, h)
            drawCurve(telemetry.lumaHistogram, Color.White.copy(alpha = 0.9f), w, h, strokeOnly = true)
        }
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "HIST",
                fontFamily = FontFamily.Monospace,
                fontSize = 7.5.sp,
                color = TextSecondary
            )
            val clipColor = if (telemetry.overexposedPercent >= 3.5f) RecRed else HorizonGreen
            Text(
                text = if (telemetry.overexposedPercent >= 1f) {
                    "CLIP ${String.format("%.0f%%", telemetry.overexposedPercent)}"
                } else "OK",
                fontFamily = FontFamily.Monospace,
                fontSize = 7.5.sp,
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
        path.lineTo(i * step, h - (bins[i].coerceIn(0f, 1f) * h))
    }
    if (strokeOnly) {
        drawPath(path, color = color, style = Stroke(width = 1.dp.toPx()))
    } else {
        path.lineTo(w, h)
        path.close()
        drawPath(path, color = color)
    }
}

/**
 * Dual-channel Sony FX3-style CH1/CH2 audio level meter.
 */
@Composable
fun AudioMeterBar(amplitude: Float, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color.Black.copy(alpha = 0.65f))
            .border(0.5.dp, Color(0xFF333844), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        MeterRow("CH1", amplitude)
        MeterRow("CH2", (amplitude * 0.94f).coerceIn(0f, 1f))
    }
}

@Composable
private fun MeterRow(label: String, amp: Float) {
    val active = (amp * 10).toInt().coerceIn(0, 10)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 7.sp,
            color = TextSecondary,
            modifier = Modifier.width(16.dp)
        )
        for (i in 0 until 10) {
            val on = i < active
            val col = when {
                !on -> Color.White.copy(alpha = 0.14f)
                i >= 8 -> RecRed
                i >= 6 -> SonyOrange
                else -> HorizonGreen
            }
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(4.dp)
                    .background(col)
            )
        }
    }
}

/**
 * Compact Sony top-right status chips showing live Noise Alert, Blur Risk, Active Video Res, & Roll.
 */
@Composable
fun TelemetryStatusStack(
    telemetry: LiveTelemetry,
    isVideo: Boolean,
    openGateActive: Boolean,
    openGateGuide: FrameGuideOption,
    uwLowNoiseActive: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (isVideo && telemetry.activeVideoSizeLabel.isNotEmpty()) {
            StatusChip(
                text = if (openGateActive) "OG ${telemetry.activeVideoSizeLabel}" else telemetry.activeVideoSizeLabel,
                color = if (openGateActive) HdrCyan else Color.White
            )
        }
        if (openGateActive && openGateGuide != FrameGuideOption.OFF) {
            StatusChip(text = "GUIDE ${openGateGuide.label}", color = SonyOrange)
        }
        if (uwLowNoiseActive) {
            StatusChip(text = "UW NR ACTIVE", color = HorizonGreen)
        }
        if (telemetry.isNoiseAlert) {
            StatusChip(text = "HIGH ISO NR", color = FocusAmber)
        }
        if (telemetry.isBlurRisk) {
            StatusChip(text = "SLOW SHUTTER", color = RecRed)
        }
        if (abs(telemetry.levelRollDeg) > 0.3f) {
            StatusChip(
                text = String.format("%+.1f°", telemetry.levelRollDeg),
                color = if (telemetry.isLevelAligned) HorizonGreen else Color(0xFFCBD5E1)
            )
        }
    }
}

@Composable
private fun StatusChip(text: String, color: Color) {
    Text(
        text = text,
        fontFamily = FontFamily.Monospace,
        fontSize = 8.5.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(Color.Black.copy(alpha = 0.66f))
            .border(0.5.dp, color.copy(alpha = 0.5f), RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp, vertical = 2.dp)
    )
}
