package com.a36procam.app.camera

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

data class FrameAnalysisResult(
    val lumaHistogram: FloatArray,
    val rHistogram: FloatArray,
    val gHistogram: FloatArray,
    val bHistogram: FloatArray,
    val overexposedPercent: Float,
    val overlayBitmap: Bitmap?
)

/**
 * Computes real-time RGB + Luminance histograms, Sobel Focus Peaking highlights,
 * and Zebra overexposure stripes directly on a downsampled viewfinder Bitmap.
 */
object FrameAnalyzer {

    private const val BINS = 48

    fun analyze(
        bitmap: Bitmap,
        computeHistogram: Boolean,
        computePeaking: Boolean,
        peakingColorArgb: Int,
        computeZebra: Boolean,
        isFrontMirrored: Boolean = false
    ): FrameAnalysisResult {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val lumaBins = IntArray(BINS)
        val rBins = IntArray(BINS)
        val gBins = IntArray(BINS)
        val bBins = IntArray(BINS)
        var overCount = 0

        val lumaMap = if (computePeaking || computeZebra) IntArray(w * h) else null

        for (i in pixels.indices) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val luma = (77 * r + 150 * g + 29 * b) shr 8

            if (computeHistogram) {
                rBins[(r * BINS) shr 8]++
                gBins[(g * BINS) shr 8]++
                bBins[(b * BINS) shr 8]++
                lumaBins[(luma * BINS) shr 8]++
                if (luma >= 245) overCount++
            }
            if (lumaMap != null) {
                lumaMap[i] = luma
            }
        }

        val lumaF = normalize(lumaBins)
        val rF = normalize(rBins)
        val gF = normalize(gBins)
        val bF = normalize(bBins)
        val overPct = if (pixels.isNotEmpty()) (overCount * 100f) / pixels.size else 0f

        var overlay: Bitmap? = null
        if ((computePeaking || computeZebra) && lumaMap != null) {
            val out = IntArray(w * h)
            val zebraColor = Color.argb(150, 255, 65, 54)
            val edgeThreshold = 42

            for (y in 1 until h - 1) {
                val rowOff = y * w
                for (x in 1 until w - 1) {
                    val dstX = if (isFrontMirrored) (w - 1 - x) else x
                    val idx = rowOff + x
                    val dstIdx = rowOff + dstX
                    val luma = lumaMap[idx]

                    var pixelOut = 0
                    if (computeZebra && luma >= 242 && ((x + y) and 3) < 2) {
                        pixelOut = zebraColor
                    }
                    if (computePeaking) {
                        val tl = lumaMap[idx - w - 1]
                        val tc = lumaMap[idx - w]
                        val tr = lumaMap[idx - w + 1]
                        val ml = lumaMap[idx - 1]
                        val mr = lumaMap[idx + 1]
                        val bl = lumaMap[idx + w - 1]
                        val bc = lumaMap[idx + w]
                        val br = lumaMap[idx + w + 1]

                        val gx = -tl + tr - 2 * ml + 2 * mr - bl + br
                        val gy = -tl - 2 * tc - tr + bl + 2 * bc + br
                        val mag = abs(gx) + abs(gy)
                        if (mag > edgeThreshold * 4) {
                            pixelOut = peakingColorArgb
                        }
                    }
                    out[dstIdx] = pixelOut
                }
            }
            overlay = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
        }

        return FrameAnalysisResult(
            lumaHistogram = lumaF,
            rHistogram = rF,
            gHistogram = gF,
            bHistogram = bF,
            overexposedPercent = overPct,
            overlayBitmap = overlay
        )
    }

    private fun normalize(bins: IntArray): FloatArray {
        val out = FloatArray(bins.size)
        var max = 1
        for (v in bins) {
            if (v > max) max = v
        }
        val inv = 1f / max.toFloat()
        for (i in bins.indices) {
            out[i] = (bins[i] * inv).coerceIn(0f, 1f)
        }
        return out
    }
}
