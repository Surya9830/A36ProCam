package com.a36procam.app.camera

import android.hardware.camera2.params.RggbChannelVector
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

object ColorUtils {

    /**
     * Converts a correlated color temperature (Kelvin, 1800K–10000K) to Camera2 RGGB gains.
     * Uses Tanner Helland's blackbody RGB approximation normalized to green = 1.0f.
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

        // Invert slightly to balance white (warmer K setting boosts red relative to blue)
        val rGain = (gc / bc * 1.45).toFloat().coerceIn(0.8f, 4.0f)
        val bGain = (gc / rc * 1.45).toFloat().coerceIn(0.8f, 4.0f)
        // Normalize so that around 5500K is neutral (1.8 / 1.0 / 1.0 / 1.6ish baseline)
        val scale = 1.0f
        return RggbChannelVector(
            (rGain * (kelvin / 5500f).pow(0.8f)).coerceIn(1.0f, 3.8f) * scale,
            1.0f,
            1.0f,
            (bGain * (5500f / kelvin).pow(0.9f)).coerceIn(1.0f, 3.8f) * scale
        )
    }

    fun formatShutterSpeed(exposureNs: Long): String {
        if (exposureNs <= 0L) return "AUTO"
        val sec = exposureNs / 1_000_000_000.0
        return when {
            sec >= 0.4 -> String.format("%.1f\"", sec)
            sec >= 0.001 -> "1/${(1.0 / sec).roundToInt()}"
            else -> {
                val denom = (1.0 / sec).roundToInt()
                "1/$denom"
            }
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
