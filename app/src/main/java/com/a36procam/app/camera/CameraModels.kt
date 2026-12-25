package com.a36procam.app.camera

import android.hardware.camera2.CameraCharacteristics
import android.util.Range
import android.util.Rational
import android.util.Size

enum class CameraMode(val label: String) {
    PHOTO("PHOTO"),
    PRO("PRO"),
    HDR("HDR+"),
    NIGHT("NIGHT"),
    PORTRAIT("PORTRAIT"),
    MACRO("MACRO"),
    VIDEO("VIDEO")
}

enum class CaptureFormat(val label: String) {
    JPG("JPG"),
    HEIC("HEIC"),
    RAW("RAW"),
    RAW_PLUS_JPG("RAW+JPG")
}

enum class FlashMode(val label: String) {
    OFF("OFF"),
    AUTO("AUTO"),
    ON("ON"),
    TORCH("TORCH")
}

enum class AspectRatioOption(val label: String, val ratio: Float) {
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_1_1("1:1", 1f),
    FULL("FULL", 0f) // Matches screen/sensor best fit
}

enum class GridMode(val label: String) {
    OFF("Off"),
    THIRDS("3×3"),
    GRID_4X4("4×4"),
    GOLDEN("Golden")
}

enum class WhiteBalancePreset(val label: String, val kelvin: Int) {
    AUTO("AWB", 0),
    DAYLIGHT("Day", 5500),
    CLOUDY("Cloud", 6800),
    TUNGSTEN("Tung", 3200),
    FLUORESCENT("Fluor", 4200),
    SHADE("Shade", 7500)
}

enum class FocusModeSetting(val label: String) {
    AFC("AF-C"),
    AFS("AF-S"),
    MF("MF")
}

enum class PeakingColor(val label: String, val argb: Int) {
    RED("Red", 0xFFFF3B30.toInt()),
    GOLD("Gold", 0xFFF5C542.toInt()),
    CYAN("Cyan", 0xFF38BDF8.toInt()),
    GREEN("Green", 0xFF4ADE80.toInt())
}

enum class LensRole(val shortLabel: String, val friendlyName: String) {
    ULTRAWIDE("0.6x", "Ultra Wide (8MP)"),
    MAIN("1x", "Wide Main (50MP)"),
    TELE_CROP("2x", "2x Lossless Crop"),
    MACRO("MACRO", "Macro (5MP)"),
    FRONT("SELFIE", "Front (12MP)"),
    AUX("AUX", "Aux Sensor")
}

enum class VideoResolution(val label: String, val width: Int, val height: Int) {
    UHD_4K("4K", 3840, 2160),
    FHD_1080P("1080p", 1920, 1080),
    HD_720P("720p", 1280, 720)
}

enum class VendorExtensionType(val label: String) {
    NONE("Standard"),
    HDR("HDR Ext"),
    NIGHT("Night Ext"),
    BOKEH("Bokeh Ext"),
    FACE_RETOUCH("Retouch Ext"),
    AUTO("Auto Ext")
}

data class HighSpeedProfile(
    val width: Int,
    val height: Int,
    val minFps: Int,
    val maxFps: Int
) {
    val label: String get() = "${if (height >= 1080) "1080p" else "720p"} ${maxFps}fps"
}

data class LensProfile(
    val id: String,
    val logicalParentId: String? = null,
    val role: LensRole,
    val facing: Int,
    val focalLengthMm: Float,
    val equivalent35mm: Int,
    val aperture: Float,
    val fovHorizontalDeg: Float,
    val hardwareLevel: Int,
    val hardwareLevelName: String,
    val supportsRaw: Boolean,
    val supportsRaw10: Boolean,
    val supportsManualSensor: Boolean,
    val supportsManualPostProc: Boolean,
    val supportsFullHighRes: Boolean,
    val supportsOis: Boolean,
    val supportsEis: Boolean,
    val supportsPreviewStabilization: Boolean,
    val supportsHlg10: Boolean,
    val supportsHdr10Plus: Boolean,
    val supportsHeic: Boolean,
    val supportsFlash: Boolean,
    val supportsAutofocus: Boolean,
    val isZoomCropVirtual: Boolean = false,
    val virtualZoomRatio: Float = 1f,
    val minFocusDistance: Float,
    val isoRange: Range<Int>,
    val exposureTimeRangeNs: Range<Long>,
    val aeCompRange: Range<Int>,
    val aeCompStep: Rational,
    val maxDigitalZoom: Float,
    val jpegSizes: List<Size>,
    val highResJpegSizes: List<Size>,
    val rawSizes: List<Size>,
    val videoSizes: List<Size>,
    val heicSizes: List<Size>,
    val fpsRanges: List<Range<Int>>,
    val highSpeedProfiles: List<HighSpeedProfile>,
    val maxJpegSize: Size,
    val maxHighResJpegSize: Size?,
    val maxRawSize: Size?,
    val availableExtensions: Set<VendorExtensionType> = emptySet(),
    val sensorWidthMm: Float,
    val sensorHeightMm: Float
) {
    val isBackFacing: Boolean get() = facing == CameraCharacteristics.LENS_FACING_BACK

    val megapixelsLabel: String
        get() {
            val best = maxHighResJpegSize ?: maxJpegSize
            val mp = (best.width.toLong() * best.height.toLong()) / 1_000_000.0
            return if (mp >= 40) "50MP" else String.format("%.1fMP", mp).replace(".0MP", "MP")
        }

    val bestPhotoResolutionLabel: String
        get() {
            val best = maxHighResJpegSize ?: maxJpegSize
            return "${best.width}×${best.height}"
        }

    val isFullManualCapable: Boolean
        get() = supportsManualSensor && hardwareLevel != CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY
}

data class ProManualState(
    val isoAuto: Boolean = true,
    val isoValue: Int = 100,
    val shutterAuto: Boolean = true,
    val shutterNs: Long = 8_000_000L, // 1/125s
    val evStep: Int = 0,
    val focusMode: FocusModeSetting = FocusModeSetting.AFC,
    val focusDistance: Float = 0f, // 0 = infinity
    val wbPreset: WhiteBalancePreset = WhiteBalancePreset.AUTO,
    val wbKelvin: Int = 5500,
    val aeAfLocked: Boolean = false
)

data class VideoConfig(
    val resolution: VideoResolution = VideoResolution.UHD_4K,
    val fps: Int = 30,
    val bitrateMbps: Int = 60,
    val enableHdr10Hlg: Boolean = true,
    val enableOis: Boolean = true,
    val enableEis: Boolean = true,
    val recordAudio: Boolean = true,
    val slowMoProfile: HighSpeedProfile? = null
)

data class CameraSettings(
    val captureFormat: CaptureFormat = CaptureFormat.JPG,
    val aspectRatio: AspectRatioOption = AspectRatioOption.RATIO_4_3,
    val flashMode: FlashMode = FlashMode.OFF,
    val timerSeconds: Int = 0,
    val jpegQuality: Int = 100,
    val useFull50Mp: Boolean = false,
    val enableOisPhoto: Boolean = true,
    val multiFrameHdrCount: Int = 3,
    val multiFrameNightCount: Int = 5,
    val preferVendorExtensions: Boolean = true,
    val gridMode: GridMode = GridMode.THIRDS,
    val showHistogram: Boolean = true,
    val showFocusPeaking: Boolean = false,
    val peakingColor: PeakingColor = PeakingColor.GOLD,
    val showZebra: Boolean = false,
    val showLevel: Boolean = true,
    val enableGeotag: Boolean = false,
    val enableShutterSound: Boolean = false,
    val volumeButtonShutter: Boolean = true,
    val mirrorFrontCamera: Boolean = true,
    val hdrVendorBoost: Boolean = true
)

data class LiveTelemetry(
    val iso: Int = 0,
    val exposureTimeNs: Long = 0L,
    val focusDistance: Float = 0f,
    val afState: Int = 0,
    val aeState: Int = 0,
    val lumaHistogram: FloatArray = FloatArray(48),
    val rHistogram: FloatArray = FloatArray(48),
    val gHistogram: FloatArray = FloatArray(48),
    val bHistogram: FloatArray = FloatArray(48),
    val overexposedPercent: Float = 0f,
    val levelRollDeg: Float = 0f,
    val levelPitchDeg: Float = 0f,
    val isLevelAligned: Boolean = false
)

data class DeviceDiagnostics(
    val model: String,
    val manufacturer: String,
    val device: String,
    val androidVersion: String,
    val sdkInt: Int,
    val isSamsungA36: Boolean,
    val discoveredIds: List<String>,
    val probedHiddenIds: List<String>,
    val lenses: List<LensProfile>
)

data class MediaItem(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val dateAddedSec: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val isVideo: Boolean,
    val isRaw: Boolean
)
