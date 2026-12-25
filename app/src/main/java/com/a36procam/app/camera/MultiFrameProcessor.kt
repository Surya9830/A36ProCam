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
 * Insane-quality on-device computational photography engine for Samsung Galaxy A36 5G:
 * - Laplacian sharpness scoring & automatic blurry-frame rejection (Blur Fix Burst)
 * - Fast coarse-to-fine handheld frame alignment
 * - Chroma + Luma edge-preserving denoise (crushes blotchy grain on 8MP UW & low-light shots!)
 * - HDR+ Mertens-style exposure fusion
 * - Night ghost-resistant temporal stacker + shadow lift
 * - Noise-gated unsharp masking & Sony Creative Look grading
 */
object MultiFrameProcessor {

    private const val MAX_WORKING_EDGE = 3400

    suspend fun fuseHdr(
        jpegFrames: List<ByteArray>,
        nrPreset: NoiseReductionPreset = NoiseReductionPreset.HIGH,
        look: CreativeLook = CreativeLook.STANDARD,
        onProgress: (String) -> Unit = {}
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (jpegFrames.isEmpty()) return@withContext null
        onProgress("Decoding ${jpegFrames.size} HDR frames…")
        val bitmaps = jpegFrames.mapNotNull { decodeOriented(it, MAX_WORKING_EDGE) }
        if (bitmaps.isEmpty()) return@withContext null
        if (bitmaps.size == 1) {
            return@withContext enhanceSingleFrame(bitmaps.first(), nrPreset, look, onProgress)
        }

        val baseIdx = bitmaps.size / 2
        val base = bitmaps[baseIdx]
        val w = base.width
        val h = base.height

        onProgress("Aligning handheld brackets…")
        val shifts = bitmaps.mapIndexed { idx, bmp ->
            if (idx == baseIdx || bmp.width != w || bmp.height != h) 0 to 0
            else estimateShift(base, bmp, maxShift = 22)
        }

        onProgress("Fusing dynamic range…")
        val numFrames = bitmaps.size
        val accumR = FloatArray(w * h)
        val accumG = FloatArray(w * h)
        val accumB = FloatArray(w * h)
        val weightSum = FloatArray(w * h)
        val rowBuf = IntArray(w)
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
                    val wExp = exp(-(dr * dr + dg * dg + db * db) / (sigmaSq2 * 3.0)).toFloat()
                    val sat = max(r, max(g, b)) - min(r, min(g, b))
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

        onProgress("Applying NR Fix & Look (${look.code})…")
        val outPixels = IntArray(w * h)
        for (i in outPixels.indices) {
            val inv = 1f / weightSum[i].coerceAtLeast(1e-5f)
            val rT = applyNaturalTone((accumR[i] * inv).coerceIn(0f, 1f), shadowLift = 0.09f, contrast = 1.07f)
            val gT = applyNaturalTone((accumG[i] * inv).coerceIn(0f, 1f), shadowLift = 0.09f, contrast = 1.07f)
            val bT = applyNaturalTone((accumB[i] * inv).coerceIn(0f, 1f), shadowLift = 0.09f, contrast = 1.07f)
            val graded = ColorUtils.applyCreativeLookToRgb(rT, gT, bT, look)
            outPixels[i] = packRgb(graded[0], graded[1], graded[2])
        }

        if (nrPreset == NoiseReductionPreset.HIGH || nrPreset == NoiseReductionPreset.ULTRA) {
            applyChromaLumaDenoise(outPixels, w, h, strength = if (nrPreset == NoiseReductionPreset.ULTRA) 1.0f else 0.65f)
        }
        applySubtleUnsharp(outPixels, w, h, amount = 0.30f, noiseGate = if (nrPreset == NoiseReductionPreset.ULTRA) 6f else 4f)
        Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    suspend fun stackNight(
        jpegFrames: List<ByteArray>,
        nrPreset: NoiseReductionPreset = NoiseReductionPreset.ULTRA,
        look: CreativeLook = CreativeLook.STANDARD,
        onProgress: (String) -> Unit = {}
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (jpegFrames.isEmpty()) return@withContext null
        onProgress("Scoring sharpness of ${jpegFrames.size} Night frames…")
        val decoded = jpegFrames.mapNotNull { decodeOriented(it, MAX_WORKING_EDGE) }
        if (decoded.isEmpty()) return@withContext null
        if (decoded.size == 1) {
            return@withContext enhanceSingleFrame(decoded.first(), nrPreset, look, onProgress)
        }

        // Rank by sharpness so the sharpest frame becomes the anchor (kills hand-shake blur!)
        val ranked = decoded.map { it to computeSharpnessScore(it) }.sortedByDescending { it.second }
        val base = ranked[0].first
        val bitmaps = ranked.map { it.first }
        val w = base.width
        val h = base.height

        onProgress("Aligning sharpest frames…")
        val shifts = bitmaps.mapIndexed { idx, bmp ->
            if (idx == 0 || bmp.width != w || bmp.height != h) 0 to 0
            else estimateShift(base, bmp, maxShift = 26)
        }

        onProgress("Denoising shadows (${bitmaps.size}-frame stack)…")
        val outPixels = mergeAlignedStack(bitmaps, shifts, w, h, shadowLift = 0.14f, contrast = 1.09f, look = look)
        bitmaps.forEach { it.recycle() }

        onProgress("Chroma NR & micro-detail…")
        applyChromaLumaDenoise(outPixels, w, h, strength = if (nrPreset == NoiseReductionPreset.MIN) 0.35f else 0.9f)
        applySubtleUnsharp(outPixels, w, h, amount = 0.28f, noiseGate = 5.5f)
        Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Blur Fix + Noise Fix burst mode:
     * Captures a fast burst, computes Laplacian variance sharpness, drops the blurriest frames,
     * aligns & stacks the sharpest frames for clean texture, applies chroma/luma denoise + crisp deblur!
     */
    suspend fun processBlurFixBurst(
        jpegFrames: List<ByteArray>,
        nrPreset: NoiseReductionPreset,
        look: CreativeLook,
        onProgress: (String) -> Unit = {}
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (jpegFrames.isEmpty()) return@withContext null
        onProgress("Analyzing frame sharpness…")
        val decoded = jpegFrames.mapNotNull { decodeOriented(it, MAX_WORKING_EDGE) }
        if (decoded.isEmpty()) return@withContext null
        if (decoded.size == 1) {
            return@withContext enhanceSingleFrame(decoded.first(), nrPreset, look, onProgress)
        }

        val ranked = decoded.map { it to computeSharpnessScore(it) }.sortedByDescending { it.second }
        val keepCount = max(1, (ranked.size * 2 + 2) / 3) // Keep top ~67% sharpest frames
        val kept = ranked.take(keepCount).map { it.first }
        ranked.drop(keepCount).forEach { it.first.recycle() }

        val base = kept[0]
        val w = base.width
        val h = base.height
        val shifts = kept.mapIndexed { idx, bmp ->
            if (idx == 0 || bmp.width != w || bmp.height != h) 0 to 0
            else estimateShift(base, bmp, maxShift = 20)
        }

        onProgress("Stacking $keepCount sharpest frames…")
        val outPixels = mergeAlignedStack(kept, shifts, w, h, shadowLift = 0.05f, contrast = 1.06f, look = look)
        kept.forEach { it.recycle() }

        onProgress("Deblurring & cleaning chroma noise…")
        if (nrPreset != NoiseReductionPreset.MIN) {
            val strength = when (nrPreset) {
                NoiseReductionPreset.ULTRA -> 1.0f
                NoiseReductionPreset.HIGH -> 0.72f
                else -> 0.42f
            }
            applyChromaLumaDenoise(outPixels, w, h, strength = strength)
        }
        applySubtleUnsharp(outPixels, w, h, amount = 0.36f, noiseGate = 4.5f)
        Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun enhanceSingleFrame(
        bmp: Bitmap,
        nrPreset: NoiseReductionPreset,
        look: CreativeLook,
        onProgress: (String) -> Unit
    ): Bitmap {
        onProgress("Enhancing single frame…")
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        bmp.recycle()
        for (i in px.indices) {
            val c = px[i]
            val graded = ColorUtils.applyCreativeLookToRgb(
                ((c shr 16) and 0xFF) / 255f,
                ((c shr 8) and 0xFF) / 255f,
                (c and 0xFF) / 255f,
                look
            )
            px[i] = packRgb(graded[0], graded[1], graded[2])
        }
        if (nrPreset == NoiseReductionPreset.HIGH || nrPreset == NoiseReductionPreset.ULTRA) {
            applyChromaLumaDenoise(px, w, h, strength = if (nrPreset == NoiseReductionPreset.ULTRA) 0.95f else 0.55f)
        }
        applySubtleUnsharp(px, w, h, amount = 0.28f, noiseGate = 4.5f)
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun mergeAlignedStack(
        bitmaps: List<Bitmap>,
        shifts: List<Pair<Int, Int>>,
        w: Int,
        h: Int,
        shadowLift: Float,
        contrast: Float,
        look: CreativeLook
    ): IntArray {
        val base = bitmaps[0]
        val baseRow = IntArray(w)
        val curRow = IntArray(w)
        val outPixels = IntArray(w * h)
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
                val rT = applyNaturalTone((rSum[x] * inv / 255f).coerceIn(0f, 1f), shadowLift, contrast)
                val gT = applyNaturalTone((gSum[x] * inv / 255f).coerceIn(0f, 1f), shadowLift, contrast)
                val bT = applyNaturalTone((bSum[x] * inv / 255f).coerceIn(0f, 1f), shadowLift, contrast)
                val graded = ColorUtils.applyCreativeLookToRgb(rT, gT, bT, look)
                outPixels[outRow + x] = packRgb(graded[0], graded[1], graded[2])
            }
        }
        return outPixels
    }

    /**
     * Fast edge-preserving chroma + mild luma denoise.
     * Targets blotchy color grain (Cb/Cr) much more strongly than luma detail so foliage, hair,
     * and text stay razor-sharp while shadows & Ultra Wide skies become silky clean!
     */
    private fun applyChromaLumaDenoise(pixels: IntArray, w: Int, h: Int, strength: Float) {
        if (w < 6 || h < 6 || strength <= 0.01f) return
        val copy = pixels.clone()
        val lumaThreshold = (18f + strength * 12f).roundToInt()

        for (y in 2 until h - 2) {
            val row = y * w
            for (x in 2 until w - 2) {
                val idx = row + x
                val c = copy[idx]
                val cr = (c shr 16) and 0xFF
                val cg = (c shr 8) and 0xFF
                val cb = c and 0xFF
                val cLuma = (77 * cr + 150 * cg + 29 * cb) shr 8

                var accCb = 0f
                var accCr = 0f
                var accL = 0f
                var wSum = 0f

                // Sparse 5-tap cross-plus-diagonal kernel (fast even on 12MP!)
                val offsets = intArrayOf(-w * 2, -2, -w - 1, -w + 1, 0, w - 1, w + 1, 2, w * 2)
                for (off in offsets) {
                    val nc = copy[idx + off]
                    val nr = (nc shr 16) and 0xFF
                    val ng = (nc shr 8) and 0xFF
                    val nb = nc and 0xFF
                    val nLuma = (77 * nr + 150 * ng + 29 * nb) shr 8
                    val dL = abs(nLuma - cLuma)
                    if (dL < lumaThreshold * 2) {
                        val wt = if (off == 0) 2.0f else (1f - (dL / (lumaThreshold * 2.2f))).coerceAtLeast(0.1f)
                        accL += nLuma * wt
                        accCb += (nb - nLuma) * wt
                        accCr += (nr - nLuma) * wt
                        wSum += wt
                    }
                }
                if (wSum <= 0.01f) continue

                val avgL = accL / wSum
                val avgCb = accCb / wSum
                val avgCr = accCr / wSum

                val cCb = (cb - cLuma).toFloat()
                val cCr = (cr - cLuma).toFloat()

                // Strong chroma smoothing (kills purple/green grain), gentle luma smoothing (keeps texture)
                val chromaMix = (0.72f * strength).coerceIn(0f, 0.85f)
                val lumaMix = (0.28f * strength).coerceIn(0f, 0.42f)

                val outL = cLuma + (avgL - cLuma) * lumaMix
                val outCb = cCb + (avgCb - cCb) * chromaMix
                val outCr = cCr + (avgCr - cCr) * chromaMix

                val nr = (outL + outCr).roundToInt().coerceIn(0, 255)
                val nb = (outL + outCb).roundToInt().coerceIn(0, 255)
                val ng = ((outL - 0.299f * nr - 0.114f * nb) / 0.587f).roundToInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
    }

    /**
     * Laplacian variance sharpness score on a downsampled thumbnail. Higher = sharper!
     */
    private fun computeSharpnessScore(bitmap: Bitmap): Double {
        val sw = 240
        val sh = max(120, (bitmap.height.toFloat() / bitmap.width.toFloat() * sw).roundToInt())
        val small = Bitmap.createScaledBitmap(bitmap, sw, sh, true)
        val luma = extractLuma(small)
        small.recycle()

        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        for (y in 1 until sh - 1) {
            val row = y * sw
            for (x in 1 until sw - 1) {
                val idx = row + x
                val lap = (luma[idx - 1] + luma[idx + 1] + luma[idx - sw] + luma[idx + sw] - 4 * luma[idx]).toDouble()
                sum += lap
                sumSq += lap * lap
                count++
            }
        }
        if (count == 0) return 0.0
        val mean = sum / count
        return (sumSq / count) - (mean * mean)
    }

    private fun applyNaturalTone(v: Float, shadowLift: Float, contrast: Float): Float {
        val lifted = v + shadowLift * v * (1f - v) * (1f - v)
        val centered = (lifted - 0.5f) * contrast + 0.5f
        return centered.coerceIn(0f, 1f)
    }

    private fun applySubtleUnsharp(pixels: IntArray, w: Int, h: Int, amount: Float, noiseGate: Float) {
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

                val detail = (abs(cr - avgR) + abs(cg - avgG) + abs(cb - avgB)) / 3f
                if (detail < noiseGate) continue

                val nr = (cr + (cr - avgR) * amount).roundToInt().coerceIn(0, 255)
                val ng = (cg + (cg - avgG) * amount).roundToInt().coerceIn(0, 255)
                val nb = (cb + (cb - avgB) * amount).roundToInt().coerceIn(0, 255)
                pixels[idx] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
            }
        }
    }

    private fun packRgb(r: Float, g: Float, b: Float): Int =
        (0xFF shl 24) or
            ((r * 255f).roundToInt().coerceIn(0, 255) shl 16) or
            ((g * 255f).roundToInt().coerceIn(0, 255) shl 8) or
            (b * 255f).roundToInt().coerceIn(0, 255)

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
