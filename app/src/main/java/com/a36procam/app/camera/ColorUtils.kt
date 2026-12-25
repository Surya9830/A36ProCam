package com.a36procam.app.camera

import android.hardware.camera2.params.RggbChannelVector
import android.hardware.camera2.params.TonemapCurve
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

object ColorUtils {

    /**
     * Converts a correlated color temperature (Kelvin, 1800K–10000K) to Camera2 RGGB gains.
     */
    fun kelvinToRggb(kelvin: Int): RggbChannelVector {
        val temp = (kelvin.coerceIn(1800, 10000)) / 100.0
        val r: Double
        val g: Double
        val b: Double

        if (temp <= 66.0) {
            r = 255.0
            g = 99.4708025861 * ln(temp) - 161.1195681661
            b = if (temp <= 19.0) {
                0.0
            } else {
                138.5177312231 * ln(temp - 10.0) - 305.0447927307
            }
        } else {
            r = 329.698727446 * (temp - 60.0).pow(-0.1332047592)
            g = 288.1221695283 * (temp - 60.0).pow(-0.0755148492)
            b = 255.0
        }

        val rc = r.coerceIn(1.0, 255.0)
        val gc = g.coerceIn(1.0, 255.0)
        val bc = b.coerceIn(1.0, 255.0)

        val rGain = (gc / bc * 1.45).toFloat().coerceIn(0.8f, 4.0f)
        val bGain = (gc / rc * 1.45).toFloat().coerceIn(0.8f, 4.0f)
        return RggbChannelVector(
            (rGain * (kelvin / 5500f).pow(0.8f)).coerceIn(1.0f, 3.8f),
            1.0f,
            1.0f,
            (bGain * (5500f / kelvin).pow(0.9f)).coerceIn(1.0f, 3.8f)
        )
    }

    /**
     * Generates a hardware Camera2 TonemapCurve matching Sony Alpha Creative Looks.
     * Curves are piecewise-linear pairs [in0, out0, in1, out1, ...] in normalized [0..1] linear-to-sRGB space.
     */
    fun tonemapCurveForLook(look: CreativeLook): TonemapCurve? {
        return when (look) {
            CreativeLook.STANDARD, CreativeLook.BW -> null // Let HW HQ tonemap run cleanly
            CreativeLook.PORTRAIT -> TonemapCurve(
                floatArrayOf(0f, 0f, 0.25f, 0.28f, 0.50f, 0.54f, 0.75f, 0.79f, 1f, 0.99f),
                floatArrayOf(0f, 0f, 0.25f, 0.27f, 0.50f, 0.52f, 0.75f, 0.77f, 1f, 0.98f),
                floatArrayOf(0f, 0f, 0.25f, 0.25f, 0.50f, 0.50f, 0.75f, 0.74f, 1f, 0.96f)
            )
            CreativeLook.NEUTRAL -> TonemapCurve(
                floatArrayOf(0f, 0.02f, 0.25f, 0.29f, 0.50f, 0.52f, 0.75f, 0.74f, 1f, 0.96f),
                floatArrayOf(0f, 0.02f, 0.25f, 0.29f, 0.50f, 0.52f, 0.75f, 0.74f, 1f, 0.96f),
                floatArrayOf(0f, 0.02f, 0.25f, 0.29f, 0.50f, 0.52f, 0.75f, 0.74f, 1f, 0.96f)
            )
            CreativeLook.VIVID -> TonemapCurve(
                floatArrayOf(0f, 0f, 0.20f, 0.16f, 0.50f, 0.53f, 0.80f, 0.86f, 1f, 1f),
                floatArrayOf(0f, 0f, 0.20f, 0.16f, 0.50f, 0.53f, 0.80f, 0.86f, 1f, 1f),
                floatArrayOf(0f, 0f, 0.20f, 0.17f, 0.50f, 0.54f, 0.80f, 0.87f, 1f, 1f)
            )
            CreativeLook.FILM -> TonemapCurve(
                floatArrayOf(0f, 0.05f, 0.25f, 0.24f, 0.50f, 0.53f, 0.75f, 0.79f, 1f, 0.95f),
                floatArrayOf(0f, 0.04f, 0.25f, 0.22f, 0.50f, 0.51f, 0.75f, 0.77f, 1f, 0.93f),
                floatArrayOf(0f, 0.06f, 0.25f, 0.22f, 0.50f, 0.48f, 0.75f, 0.73f, 1f, 0.90f)
            )
            CreativeLook.SLOG -> TonemapCurve(
                floatArrayOf(0f, 0.09f, 0.15f, 0.28f, 0.40f, 0.50f, 0.70f, 0.70f, 1f, 0.88f),
                floatArrayOf(0f, 0.09f, 0.15f, 0.28f, 0.40f, 0.50f, 0.70f, 0.70f, 1f, 0.88f),
                floatArrayOf(0f, 0.09f, 0.15f, 0.28f, 0.40f, 0.50f, 0.70f, 0.70f, 1f, 0.88f)
            )
        }
    }

    /**
     * Software Creative Look grading applied cleanly to computational HDR/Night/BlurFix output pixels.
     */
    fun applyCreativeLookToRgb(rIn: Float, gIn: Float, bIn: Float, look: CreativeLook): FloatArray {
        var r = rIn.coerceIn(0f, 1f)
        var g = gIn.coerceIn(0f, 1f)
        var b = bIn.coerceIn(0f, 1f)
        when (look) {
            CreativeLook.STANDARD -> { /* natural balanced */ }
            CreativeLook.PORTRAIT -> {
                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                r = (luma + (r - luma) * 0.96f) * 1.03f
                g = (luma + (g - luma) * 0.96f) * 1.01f
                b = (luma + (b - luma) * 0.94f) * 0.98f
            }
            CreativeLook.NEUTRAL -> {
                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                r = (luma + (r - luma) * 0.88f - 0.5f) * 0.94f + 0.5f
                g = (luma + (g - luma) * 0.88f - 0.5f) * 0.94f + 0.5f
                b = (luma + (b - luma) * 0.88f - 0.5f) * 0.94f + 0.5f
            }
            CreativeLook.VIVID -> {
                val luma = 0.299f * r + 0.587f * g + 0.114f * b
                r = (luma + (r - luma) * 1.24f - 0.5f) * 1.10f + 0.5f
                g = (luma + (g - luma) * 1.24f - 0.5f) * 1.10f + 0.5f
                b = (luma + (b - luma) * 1.24f - 0.5f) * 1.10f + 0.5f
            }
            CreativeLook.FILM -> {
                // Warm matte highlights + subtle faded blacks
                r = (0.04f + r * 0.91f) * 1.03f
                g = (0.04f + g * 0.90f)
                b = (0.06f + b * 0.84f)
            }
            CreativeLook.BW -> {
                val luma = (0.299f * r + 0.587f * g + 0.114f * b - 0.5f) * 1.18f + 0.5f
                r = luma; g = luma; b = luma
            }
            CreativeLook.SLOG -> {
                // Flat high-dynamic-range look for post color grading
                r = (0.08f + r.pow(0.76f) * 0.80f)
                g = (0.08f + g.pow(0.76f) * 0.80f)
                b = (0.08f + b.pow(0.76f) * 0.80f)
            }
        }
        return floatArrayOf(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
    }

    fun formatShutterSpeed(exposureNs: Long): String {
        if (exposureNs <= 0L) return "AUTO"
        val sec = exposureNs / 1_000_000_000.0
        return when {
            sec >= 0.4 -> String.format("%.1f\"", sec)
            sec >= 0.001 -> "1/${(1.0 / sec).roundToInt()}"
            else -> "1/${(1.0 / sec).roundToInt()}"
        }
    }

    fun formatEv(steps: Int, stepRatio: Float): String {
        val ev = steps * stepRatio
        return when {
            steps > 0 -> String.format("+%.1f", ev)
            steps < 0 -> String.format("%.1f", ev)
            else -> "0.0"
        }
    }

    fun formatDuration(elapsedMs: Long): String {
        val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
        val hrs = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hrs > 0) {
            String.format("%02d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format("%02d:%02d", mins, secs)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.0f KB", kb)
        val mb = kb / 1024.0
        return String.format("%.1f MB", mb)
    }
}
