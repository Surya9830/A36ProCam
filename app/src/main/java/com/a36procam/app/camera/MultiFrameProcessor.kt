package com.a36procam.app.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * On-device computational photography engine for Galaxy A36:
 * - Aligns handheld burst frames via fast coarse-to-fine luminance SAD matching
 * - HDR+ Mode: Mertens-style well-exposedness exposure fusion (preserves highlights & lifts shadows)
 * - Night Mode: Ghost-resistant temporal multi-frame noise reduction + gentle shadow lift & sharpening
 */
object MultiFrameProcessor {

    private const val MAX_WORKING_EDGE = 3264

    suspend fun fuseHdr(
        jpegFrames: List<ByteArray>,
        onProgress: (String) -> Unit = {}
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (jpegFrames.isEmpty()) return@withContext null
        onProgress("Decoding ${jpegFrames.size} HDR frames…")
        val bitmaps = jpegFrames.mapNotNull { decodeOriented(it, MAX_WORKING_EDGE) }
        if (bitmaps.isEmpty()) return@withContext null
        if (bitmaps.size == 1) return@withContext bitmaps.first()

        val baseIdx = bitmaps.size / 2
        val base = bitmaps[baseIdx]
        val w = base.width
        val h = base.height

        onProgress("Aligning burst frames…")
        val shifts = bitmaps.mapIndexed { idx, bmp ->
            if (idx == baseIdx || bmp.width != w || bmp.height != h) 0 to 0
            else estimateShift(base, bmp, maxShift = 20)
        }

        onProgress("Fusing dynamic range…")
        val numFrames = bitmaps.size
        val accumR = FloatArray(w * h)
        val accumG = FloatArray(w * h)
        val accumB = FloatArray(w * h)
        val weightSum = FloatArray(w * h)

        val rowBuf = IntArray(w)
        // Gaussian exposure curve centered at mid-gray 0.5 with wide sigma for natural tone
        val sigmaSq2 = 2.0 * 0.24 * 0.24

        for (f in 0 until numFrames) {
            val bmp = bitmaps[f]
            if (bmp.width != w || bmp.height != h) continue
            val (dx, dy) = shifts[f]
            for (y in 0 until h) {
                val sy = (y + dy).coerceIn(0, h - 1)
                bmp.getPixels(rowBuf, 0, w, 0, sy, w, 1)
                val outRow = y * w
                for (x in 0 until w) {
                    val sx = (x + dx).coerceIn(0, w - 1)
                    val c = rowBuf[sx]
                    val r = ((c shr 16) and 0xFF) / 255f
                    val g = ((c shr 8) and 0xFF) / 255f
                    val b = (c and 0xFF) / 255f

                    val dr = r - 0.5f
                    val dg = g - 0.5f
                    val db = b - 0.5f
                    // Exposedness weight favors well-exposed pixels from each bracket
                    val wExp = exp(-(dr * dr + dg * dg + db * db) / (sigmaSq2 * 3.0)).toFloat()
                    // Slight saturation preference keeps sky/foliage vivid
                    val maxC = max(r, max(g, b))
                    val minC = min(r, min(g, b))
                    val sat = maxC - minC
                    val weight = (wExp * (0.85f + 0.35f * sat)) + 0.01f

                    val idx = outRow + x
                    accumR[idx] += r * weight
                    accumG[idx] += g * weight
                    accumB[idx] += b * weight
                    weightSum[idx] += weight
                }
            }
        }

        bitmaps.forEach { it.recycle() }

        onProgress("Tone mapping & sharpening…")
        val outPixels = IntArray(w * h)
        for (i in outPixels.indices) {
            val inv = 1f / weightSum[i].coerceAtLeast(1e-5f)
            val r = applyNaturalTone((accumR[i] * inv).coerceIn(0f, 1f), shadowLift = 0.08f, contrast = 1.06f)
            val g = applyNaturalTone((accumG[i] * inv).coerceIn(0f, 1f), shadowLift = 0.08f, contrast = 1.06f)
            val b = applyNaturalTone((accumB[i] * inv).coerceIn(0f, 1f), shadowLift = 0.08f, contrast = 1.06f)
            outPixels[i] = (0xFF shl 24) or
                ((r * 255f).roundToInt().coerceIn(0, 255) shl 16) or
                ((g * 255f).roundToInt().coerceIn(0, 255) shl 8) or
                (b * 255f).roundToInt().coerceIn(0, 255)
        }

        applySubtleUnsharp(outPixels, w, h, amount = 0.28f)
        Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    suspend fun stackNight(
        jpegFrames: List<ByteArray>,
        onProgress: (String) -> Unit = {}
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (jpegFrames.isEmpty()) return@withContext null
        onProgress("Decoding ${jpegFrames.size} Night frames…")
        val bitmaps = jpegFrames.mapNotNull { decodeOriented(it, MAX_WORKING_EDGE) }
        if (bitmaps.isEmpty()) return@withContext null
        if (bitmaps.size == 1) return@withContext bitmaps.first()

        val base = bitmaps[0]
        val w = base.width
        val h = base.height

        onProgress("Aligning handheld frames…")
        val shifts = bitmaps.mapIndexed { idx, bmp ->
            if (idx == 0 || bmp.width != w || bmp.height != h) 0 to 0
            else estimateShift(base, bmp, maxShift = 24)
        }

        onProgress("Denoising shadows (${bitmaps.size}-frame stack)…")
        val total = w * h
        val baseRow = IntArray(w)
        val curRow = IntArray(w)
        val outPixels = IntArray(total)

        // Process row-by-row to minimize peak RAM usage on mid-range devices
        val rSum = FloatArray(w)
        val gSum = FloatArray(w)
        val bSum = FloatArray(w)
        val wSum = FloatArray(w)

        for (y in 0 until h) {
            base.getPixels(baseRow, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val c = baseRow[x]
                rSum[x] = ((c shr 16) and 0xFF).toFloat()
                gSum[x] = ((c shr 8) and 0xFF).toFloat()
                bSum[x] = (c and 0xFF).toFloat()
                wSum[x] = 1f
            }

            for (f in 1 until bitmaps.size) {
                val bmp = bitmaps[f]
                if (bmp.width != w || bmp.height != h) continue
                val (dx, dy) = shifts[f]
                val sy = (y + dy).coerceIn(0, h - 1)
                bmp.getPixels(curRow, 0, w, 0, sy, w, 1)
                for (x in 0 until w) {
                    val sx = (x + dx).coerceIn(0, w - 1)
                    val bc = baseRow[x]
                    val cc = curRow[sx]
                    val br = (bc shr 16) and 0xFF
                    val bg = (bc shr 8) and 0xFF
                    val bb = bc and 0xFF
                    val cr = (cc shr 16) and 0xFF
                    val cg = (cc shr 8) and 0xFF
                    val cb = cc and 0xFF

                    // Motion / ghost rejection: similar pixels merge fully, moving objects fade out
                    val diff = (abs(cr - br) + abs(cg - bg) + abs(cb - bb)) / 3f
                    val weight = when {
                        diff < 18f -> 1.0f
                        diff < 46f -> 1.0f - (diff - 18f) / 28f
                        else -> 0f
                    }
                    if (weight > 0f) {
                        rSum[x] += cr * weight
                        gSum[x] += cg * weight
                        bSum[x] += cb * weight
                        wSum[x] += weight
                    }
                }
            }

            val outRow = y * w
            for (x in 0 until w) {
                val inv = 1f / wSum[x]
                val r = applyNaturalTone((rSum[x] * inv / 255f).coerceIn(0f, 1f), shadowLift = 0.14f, contrast = 1.08f)
                val g = applyNaturalTone((gSum[x] * inv / 255f).coerceIn(0f, 1f), shadowLift = 0.14f, contrast = 1.08f)
                val b = applyNaturalTone((bSum[x] * inv / 255f).coerceIn(0f, 1f), shadowLift = 0.14f, contrast = 1.08f)
                outPixels[outRow + x] = (0xFF shl 24) or
                    ((r * 255f).roundToInt().coerceIn(0, 255) shl 16) or
                    ((g * 255f).roundToInt().coerceIn(0, 255) shl 8) or
                    (b * 255f).roundToInt().coerceIn(0, 255)
            }
        }

        bitmaps.forEach { it.recycle() }

        onProgress("Enhancing night micro-detail…")
        applySubtleUnsharp(outPixels, w, h, amount = 0.24f)
        Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyNaturalTone(v: Float, shadowLift: Float, contrast: Float): Float {
        // Gentle filmic shadow lift without blowing highlights
        val lifted = v + shadowLift * v * (1f - v) * (1f - v)
        val centered = (lifted - 0.5f) * contrast + 0.5f
        return centered.coerceIn(0f, 1f)
    }

    private fun applySubtleUnsharp(pixels: IntArray, w: Int, h: Int, amount: Float) {
        if (w < 4 || h < 4 || amount <= 0f) return
        val copy = pixels.clone()
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = copy[idx]
                val l = copy[idx - 1]
                val r = copy[idx + 1]
                val u = copy[idx - w]
                val d = copy[idx + w]

                val cr = (c shr 16) and 0xFF
                val cg = (c shr 8) and 0xFF
                val cb = c and 0xFF

                val avgR = (((l shr 16) and 0xFF) + ((r shr 16) and 0xFF) + ((u shr 16) and 0xFF) + ((d shr 16) and 0xFF)) * 0.25f
                val avgG = (((l shr 8) and 0xFF) + ((r shr 8) and 0xFF) + ((u shr 8) and 0xFF) + ((d shr 8) and 0xFF)) * 0.25f
                val avgB = ((l and 0xFF) + (r and 0xFF) + (u and 0xFF) + (d and 0xFF)) * 0.25f

                // Noise gate prevents amplifying flat sky/night grain
                val detail = (abs(cr - avgR) + abs(cg - avgG) + abs(cb - avgB)) / 3f
                if (detail < 4f) continue

                val nr = (cr + (cr - avgR) * amount).roundToInt().coerceIn(0, 255)
                val ng = (cg + (cg - avgG) * amount).roundToInt().coerceIn(0, 255)
                val nb = (cb + (cb - avgB) * amount).roundToInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
    }

    private fun estimateShift(base: Bitmap, target: Bitmap, maxShift: Int): Pair<Int, Int> {
        val sw = 128
        val sh = max(64, (base.height.toFloat() / base.width.toFloat() * sw).roundToInt())
        val bSmall = Bitmap.createScaledBitmap(base, sw, sh, true)
        val tSmall = Bitmap.createScaledBitmap(target, sw, sh, true)
        val bLuma = extractLuma(bSmall)
        val tLuma = extractLuma(tSmall)
        bSmall.recycle()
        tSmall.recycle()

        val scaleX = base.width.toFloat() / sw.toFloat()
        val scaleY = base.height.toFloat() / sh.toFloat()
        val searchR = (maxShift / scaleX).roundToInt().coerceIn(3, 12)

        var bestDx = 0
        var bestDy = 0
        var bestErr = Long.MAX_VALUE

        val margin = searchR + 2
        for (dy in -searchR..searchR) {
            for (dx in -searchR..searchR) {
                var err = 0L
                for (y in margin until sh - margin step 2) {
                    val rowB = y * sw
                    val rowT = (y + dy) * sw
                    for (x in margin until sw - margin step 2) {
                        err += abs(bLuma[rowB + x] - tLuma[rowT + x + dx])
                    }
                }
                if (err < bestErr) {
                    bestErr = err
                    bestDx = dx
                    bestDy = dy
                }
            }
        }
        return (bestDx * scaleX).roundToInt() to (bestDy * scaleY).roundToInt()
    }

    private fun extractLuma(bmp: Bitmap): IntArray {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val luma = IntArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = (77 * r + 150 * g + 29 * b) shr 8
        }
        return luma
    }

    private fun decodeOriented(bytes: ByteArray, maxEdge: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val longEdge = max(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (longEdge / sample > maxEdge * 1.4f) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null

            val rotation = try {
                val exif = ExifInterface(ByteArrayInputStream(bytes))
                when (exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } catch (_: Exception) {
                0f
            }

            if (rotation == 0f) {
                raw
            } else {
                val m = Matrix().apply { postRotate(rotation) }
                val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                if (rotated != raw) raw.recycle()
                rotated
            }
        } catch (_: Exception) {
            null
        }
    }
}
