package com.a36procam.app.data

import android.content.Context
import android.content.SharedPreferences
import com.a36procam.app.camera.*

class CameraPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("a36_procam_prefs", Context.MODE_PRIVATE)

    fun loadSettings(): CameraSettings = CameraSettings(
        captureFormat = enumValueOfOr(prefs.getString("capture_format", null), CaptureFormat.JPG),
        aspectRatio = enumValueOfOr(prefs.getString("aspect_ratio", null), AspectRatioOption.RATIO_4_3),
        flashMode = enumValueOfOr(prefs.getString("flash_mode", null), FlashMode.OFF),
        timerSeconds = prefs.getInt("timer_seconds", 0),
        jpegQuality = prefs.getInt("jpeg_quality", 100),
        useFull50Mp = prefs.getBoolean("use_full_50mp", false),
        enableOisPhoto = prefs.getBoolean("enable_ois_photo", true),
        noiseReduction = enumValueOfOr(prefs.getString("nr_preset", null), NoiseReductionPreset.HIGH),
        blurFix = enumValueOfOr(prefs.getString("blur_fix", null), BlurFixMode.AUTO),
        creativeLook = enumValueOfOr(prefs.getString("creative_look", null), CreativeLook.STANDARD),
        antiBanding = enumValueOfOr(prefs.getString("anti_banding", null), AntiBandingMode.HZ_50),
        multiFrameHdrCount = prefs.getInt("mf_hdr_count", 3),
        multiFrameNightCount = prefs.getInt("mf_night_count", 5),
        preferVendorExtensions = prefs.getBoolean("prefer_vendor_ext", false),
        gridMode = enumValueOfOr(prefs.getString("grid_mode", null), GridMode.THIRDS),
        dispMode = enumValueOfOr(prefs.getString("disp_mode", null), DispOverlayMode.FULL),
        showHistogram = prefs.getBoolean("show_histogram", true),
        showFocusPeaking = prefs.getBoolean("show_peaking", false),
        peakingColor = enumValueOfOr(prefs.getString("peaking_color", null), PeakingColor.ORANGE),
        showZebra = prefs.getBoolean("show_zebra", false),
        showLevel = prefs.getBoolean("show_level", true),
        zebraThreshold = prefs.getInt("zebra_threshold", 240),
        enableGeotag = prefs.getBoolean("enable_geotag", false),
        enableShutterSound = prefs.getBoolean("enable_shutter_sound", false),
        volumeButtonShutter = prefs.getBoolean("volume_shutter", true),
        mirrorFrontCamera = prefs.getBoolean("mirror_front", true)
    )

    fun saveSettings(s: CameraSettings) {
        prefs.edit()
            .putString("capture_format", s.captureFormat.name)
            .putString("aspect_ratio", s.aspectRatio.name)
            .putString("flash_mode", s.flashMode.name)
            .putInt("timer_seconds", s.timerSeconds)
            .putInt("jpeg_quality", s.jpegQuality)
            .putBoolean("use_full_50mp", s.useFull50Mp)
            .putBoolean("enable_ois_photo", s.enableOisPhoto)
            .putString("nr_preset", s.noiseReduction.name)
            .putString("blur_fix", s.blurFix.name)
            .putString("creative_look", s.creativeLook.name)
            .putString("anti_banding", s.antiBanding.name)
            .putInt("mf_hdr_count", s.multiFrameHdrCount)
            .putInt("mf_night_count", s.multiFrameNightCount)
            .putBoolean("prefer_vendor_ext", s.preferVendorExtensions)
            .putString("grid_mode", s.gridMode.name)
            .putString("disp_mode", s.dispMode.name)
            .putBoolean("show_histogram", s.showHistogram)
            .putBoolean("show_peaking", s.showFocusPeaking)
            .putString("peaking_color", s.peakingColor.name)
            .putBoolean("show_zebra", s.showZebra)
            .putBoolean("show_level", s.showLevel)
            .putInt("zebra_threshold", s.zebraThreshold)
            .putBoolean("enable_geotag", s.enableGeotag)
            .putBoolean("enable_shutter_sound", s.enableShutterSound)
            .putBoolean("volume_shutter", s.volumeButtonShutter)
            .putBoolean("mirror_front", s.mirrorFrontCamera)
            .apply()
    }

    fun loadVideoConfig(): VideoConfig = VideoConfig(
        resolution = enumValueOfOr(prefs.getString("video_res", null), VideoResolution.UHD_4K),
        fps = prefs.getInt("video_fps", 30),
        bitrateMbps = prefs.getInt("video_bitrate", 85),
        enableHdr10Hlg = prefs.getBoolean("video_hlg10", true),
        enableOpenGate = prefs.getBoolean("video_open_gate", false),
        openGateGuide = enumValueOfOr(prefs.getString("video_og_guide", null), FrameGuideOption.GUIDE_16_9),
        enableOis = prefs.getBoolean("video_ois", true),
        enableEis = prefs.getBoolean("video_eis", true),
        recordAudio = prefs.getBoolean("video_audio", true),
        uwLowNoiseMode = prefs.getBoolean("video_uw_low_noise", true)
    )

    fun saveVideoConfig(v: VideoConfig) {
        prefs.edit()
            .putString("video_res", v.resolution.name)
            .putInt("video_fps", v.fps)
            .putInt("video_bitrate", v.bitrateMbps)
            .putBoolean("video_hlg10", v.enableHdr10Hlg)
            .putBoolean("video_open_gate", v.enableOpenGate)
            .putString("video_og_guide", v.openGateGuide.name)
            .putBoolean("video_ois", v.enableOis)
            .putBoolean("video_eis", v.enableEis)
            .putBoolean("video_audio", v.recordAudio)
            .putBoolean("video_uw_low_noise", v.uwLowNoiseMode)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumValueOfOr(name: String?, fallback: T): T {
        if (name == null) return fallback
        return try {
            enumValueOf<T>(name)
        } catch (_: Exception) {
            fallback
        }
    }
}
