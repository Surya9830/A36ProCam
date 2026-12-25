package com.a36procam.app.camera

import android.hardware.camera2.CameraCharacteristics
import android.util.Range
import android.util.Rational
import android.util.Size

enum class CameraMode(val label: String, val sonyBadge: String) {
    PHOTO("AUTO", "iAUTO"),
    PRO("M", "M"),
    HDR("HDR+", "HDR"),
    NIGHT("NIGHT", "NGT"),
    PORTRAIT("PORTRAIT", "PORT"),
    MACRO("MACRO", "MAC"),
    VIDEO("MOVIE", "MOV"),
    SLOW_QUICK("S&Q", "S&Q"),
    WEBCAM("USB CAM", "USB")
}

enum class CaptureFormat(val label: String, val shortCode: String) {
    JPG("JPG", "J"),
    HEIC("HEIF", "H"),
    RAW("RAW", "R"),
    RAW_PLUS_JPG("RAW+JPG", "R+J")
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
    FULL("FULL", 0f)
}

enum class GridMode(val label: String) {
    OFF("Off"),
    THIRDS("3×3"),
    GRID_4X4("4×4"),
    GOLDEN("Golden")
}

enum class FrameGuideOption(val label: String, val ratio: Float) {
    OFF("Off", 0f),
    GUIDE_16_9("16:9", 16f / 9f),
    GUIDE_239_1("2.39:1", 2.39f),
    GUIDE_9_16("9:16", 9f / 16f)
}

enum class DispOverlayMode(val label: String) {
    FULL("FULL"),
    INFO("INFO"),
    CLEAN("CLEAN")
}

enum class NoiseReductionPreset(val label: String, val shortCode: String, val description: String) {
    MIN("Minimal", "NR-", "Low smoothing for raw texture / grading"),
    STD("Standard", "NR", "Balanced hardware noise reduction"),
    HIGH("High", "NR+", "Strong HW HQ + hot-pixel + chroma denoise"),
    ULTRA("Ultra", "NR++", "Max HW denoise + UW low-noise shutter + frame stack")
}

enum class BlurFixMode(val label: String, val shortCode: String) {
    OFF("Off", "OFF"),
    AUTO("Auto", "BF"),
    PRO_BURST("Burst", "BF+") // Multi-frame sharpest-frame picker + deblur sharpen
}

enum class CreativeLook(val label: String, val code: String, val description: String) {
    STANDARD("Standard", "ST", "Balanced Sony-style natural color"),
    PORTRAIT("Portrait", "PT", "Soft skin tones & warm highlights"),
    NEUTRAL("Neutral", "NT", "Restrained contrast for editing"),
    VIVID("Vivid", "VV", "Punchy skies, greens & crisp contrast"),
    FILM("Film", "FL", "Warm matte highlights & deep cinema shadows"),
    BW("Monochrome", "BW", "Rich high-contrast black & white"),
    SLOG("S-Log Flat", "LOG", "Flat lifted shadow curve for color grading")
}

enum class AntiBandingMode(val label: String) {
    HZ_50("50Hz"),
    HZ_60("60Hz"),
    AUTO("Auto"),
    OFF("Off")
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
    ORANGE("Orange", 0xFFFF6A00.toInt()),
    RED("Red", 0xFFFF3B30.toInt()),
    YELLOW("Yellow", 0xFFF5C542.toInt()),
    WHITE("White", 0xFFFFFFFF.toInt()),
    CYAN("Cyan", 0xFF00D4FF.toInt())
}

enum class LensRole(val shortLabel: String, val friendlyName: String, val focalBadge: String) {
    ULTRAWIDE("0.6x", "Ultra Wide (8MP)", "16mm"),
    MAIN("1x", "Wide Main (50MP)", "25mm"),
    TELE_CROP("2x", "2x Lossless Crop", "50mm"),
    MACRO("MACRO", "Macro (5MP)", "MAC"),
    FRONT("SELFIE", "Front (12MP)", "25mm"),
    AUX("AUX", "Aux Sensor", "AUX")
}

enum class VideoResolution(val label: String, val width: Int, val height: Int, val sonyCode: String) {
    UHD_4K("4K", 3840, 2160, "XAVC HS 4K"),
    FHD_1080P("1080p", 1920, 1080, "XAVC S HD"),
    HD_720P("720p", 1280, 720, "HD"),
    OPEN_GATE_4_3("OG 4:3", 2880, 2160, "OPEN GATE 4:3")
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
    val supportsContrastCurve: Boolean,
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
    val openGateVideoSizes: List<Size>,
    val heicSizes: List<Size>,
    val fpsRanges: List<Range<Int>>,
    val highSpeedProfiles: List<HighSpeedProfile>,
    val maxJpegSize: Size,
    val maxHighResJpegSize: Size?,
    val maxOpenGateVideoSize: Size?,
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

    val openGateLabel: String
        get() = maxOpenGateVideoSize?.let { "${it.width}×${it.height}" } ?: "N/A"
}

data class ProManualState(
    val isoAuto: Boolean = true,
    val isoValue: Int = 100,
    val shutterAuto: Boolean = true,
    val shutterNs: Long = 8_000_000L, // 1/125s
    val evStep: Int = 0,
    val focusMode: FocusModeSetting = FocusModeSetting.AFC,
    val focusDistance: Float = 0f,
    val wbPreset: WhiteBalancePreset = WhiteBalancePreset.AUTO,
    val wbKelvin: Int = 5500,
    val aeAfLocked: Boolean = false
)

data class VideoConfig(
    val resolution: VideoResolution = VideoResolution.UHD_4K,
    val fps: Int = 30,
    val bitrateMbps: Int = 85,
    val enableHdr10Hlg: Boolean = true,
    val enableOpenGate: Boolean = false,
    val openGateGuide: FrameGuideOption = FrameGuideOption.GUIDE_16_9,
    val enableOis: Boolean = true,
    val enableEis: Boolean = true,
    val recordAudio: Boolean = true,
    val uwLowNoiseMode: Boolean = true, // Optimizes UW/Macro fps & NR for drastically cleaner video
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
    val noiseReduction: NoiseReductionPreset = NoiseReductionPreset.HIGH,
    val blurFix: BlurFixMode = BlurFixMode.AUTO,
    val creativeLook: CreativeLook = CreativeLook.STANDARD,
    val antiBanding: AntiBandingMode = AntiBandingMode.HZ_50, // India 50Hz AC default
    val multiFrameHdrCount: Int = 3,
    val multiFrameNightCount: Int = 5,
    val preferVendorExtensions: Boolean = false, // Default to our custom NR/BlurFix/CreativeLook pipeline
    val gridMode: GridMode = GridMode.THIRDS,
    val dispMode: DispOverlayMode = DispOverlayMode.FULL,
    val showHistogram: Boolean = true,
    val showFocusPeaking: Boolean = false,
    val peakingColor: PeakingColor = PeakingColor.ORANGE,
    val showZebra: Boolean = false,
    val showLevel: Boolean = true,
    val zebraThreshold: Int = 240,
    val enableGeotag: Boolean = false,
    val enableShutterSound: Boolean = false,
    val volumeButtonShutter: Boolean = true,
    val mirrorFrontCamera: Boolean = true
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
    val isLevelAligned: Boolean = false,
    val activeVideoSizeLabel: String = "",
    val activeVideoFpsLabel: String = "",
    val isNoiseAlert: Boolean = false,
    val isBlurRisk: Boolean = false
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

enum class WebcamCodec(val label: String, val mime: String) {
    H264("H.264", "video/avc"),
    HEVC("H.265", "video/hevc")
}

data class WebcamConfig(
    val codec: WebcamCodec = WebcamCodec.H264,
    val bitrateMbps: Int = 25,
    val enableAudio: Boolean = true,
    val screenDimSaver: Boolean = false,
    val videoPort: Int = 5858,
    val audioPort: Int = 5859,
    val controlPort: Int = 5860,
    val discoveryPort: Int = 5861
)

data class WebcamStatus(
    val isServerRunning: Boolean = false,
    val localIps: List<String> = emptyList(),
    val primaryIp: String = "",
    val isVideoClientConnected: Boolean = false,
    val isAudioClientConnected: Boolean = false,
    val isControlClientConnected: Boolean = false,
    val encodedKbps: Int = 0,
    val framesSent: Long = 0L,
    val activeStreamLabel: String = "",
    val lastRemoteCommand: String = ""
)
