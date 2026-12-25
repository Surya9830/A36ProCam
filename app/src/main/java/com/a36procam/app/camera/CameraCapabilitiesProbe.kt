package com.a36procam.app.camera

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.params.DynamicRangeProfiles
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.MediaRecorder
import android.os.Build
import android.util.Range
import android.util.Rational
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.concurrent.futures.await
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Probes every Camera2 sensor (including Samsung Galaxy A36 hidden physical/auxiliary IDs
 * such as 56/58/60/23/3), full-sensor 4:3 Open Gate video sizes, contrast curve tonemap
 * support, high-speed S&Q profiles, and CameraX Vendor Extensions.
 */
object CameraCapabilitiesProbe {

    private val samsungCandidateIds = listOf(
        "0", "1", "2", "3", "4", "20", "21", "23", "50", "52", "54", "56", "58", "60", "62"
    )

    suspend fun probeAll(context: Context): DeviceDiagnostics {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val discoveredSet = linkedSetOf<String>()
        val physicalParentMap = mutableMapOf<String, String>()
        val probedHidden = mutableListOf<String>()

        val standardIds = try {
            manager.cameraIdList.toList()
        } catch (_: Exception) {
            emptyList()
        }
        discoveredSet.addAll(standardIds)

        standardIds.forEach { id ->
            try {
                val chars = manager.getCameraCharacteristics(id)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                    if (caps?.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA) == true) {
                        chars.physicalCameraIds.forEach { pid ->
                            if (discoveredSet.add(pid)) {
                                physicalParentMap[pid] = id
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        samsungCandidateIds.forEach { candidate ->
            if (!discoveredSet.contains(candidate)) {
                try {
                    val chars = manager.getCameraCharacteristics(candidate)
                    val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    if (map != null) {
                        discoveredSet.add(candidate)
                        probedHidden.add(candidate)
                    }
                } catch (_: Exception) {
                }
            }
        }

        val backExtensions = probeCameraXExtensions(context, CameraSelector.LENS_FACING_BACK)
        val frontExtensions = probeCameraXExtensions(context, CameraSelector.LENS_FACING_FRONT)

        val rawProfiles = discoveredSet.mapNotNull { id ->
            buildLensProfile(
                manager = manager,
                id = id,
                parentId = physicalParentMap[id],
                backExt = backExtensions,
                frontExt = frontExtensions
            )
        }

        val classified = classifyAndSortLenses(rawProfiles)
        val isA36 = Build.MODEL.contains("A36", ignoreCase = true) ||
            Build.DEVICE.contains("a36", ignoreCase = true)

        return DeviceDiagnostics(
            model = Build.MODEL ?: "Unknown",
            manufacturer = Build.MANUFACTURER ?: "Unknown",
            device = Build.DEVICE ?: "Unknown",
            androidVersion = Build.VERSION.RELEASE ?: "?",
            sdkInt = Build.VERSION.SDK_INT,
            isSamsungA36 = isA36,
            discoveredIds = standardIds,
            probedHiddenIds = probedHidden,
            lenses = classified
        )
    }

    private suspend fun probeCameraXExtensions(
        context: Context,
        lensFacing: Int
    ): Set<VendorExtensionType> {
        val result = linkedSetOf<VendorExtensionType>()
        return try {
            val provider = ProcessCameraProvider.getInstance(context).await()
            val extManager = ExtensionsManager.getInstanceAsync(context, provider).await()
            val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            if (extManager.isExtensionAvailable(selector, ExtensionMode.HDR)) result.add(VendorExtensionType.HDR)
            if (extManager.isExtensionAvailable(selector, ExtensionMode.NIGHT)) result.add(VendorExtensionType.NIGHT)
            if (extManager.isExtensionAvailable(selector, ExtensionMode.BOKEH)) result.add(VendorExtensionType.BOKEH)
            if (extManager.isExtensionAvailable(selector, ExtensionMode.FACE_RETOUCH)) result.add(VendorExtensionType.FACE_RETOUCH)
            if (extManager.isExtensionAvailable(selector, ExtensionMode.AUTO)) result.add(VendorExtensionType.AUTO)
            result
        } catch (_: Exception) {
            result
        }
    }

    private fun buildLensProfile(
        manager: CameraManager,
        id: String,
        parentId: String?,
        backExt: Set<VendorExtensionType>,
        frontExt: Set<VendorExtensionType>
    ): LensProfile? {
        return try {
            val chars = manager.getCameraCharacteristics(id)
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return null
            val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: CameraCharacteristics.LENS_FACING_BACK
            val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toSet() ?: emptySet()

            val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            val focalMm = focalLengths?.firstOrNull() ?: 4.0f
            val apertures = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
            val aperture = apertures?.firstOrNull() ?: 1.8f
            val physicalSize = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            val sensorW = physicalSize?.width ?: 6.4f
            val sensorH = physicalSize?.height ?: 4.8f

            val fovH = Math.toDegrees(2.0 * atan((sensorW / (2.0 * focalMm)).toDouble())).toFloat()
            val diagMm = hypot(sensorW.toDouble(), sensorH.toDouble())
            val equiv35 = if (diagMm > 0.1) ((focalMm * 43.2666) / diagMm).roundToInt() else 25

            val hwLevel = chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
                ?: CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED
            val hwName = when (hwLevel) {
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "LEVEL_3"
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
                else -> "UNKNOWN"
            }

            val supportsRawCap = caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW)
            val rawSizes = safeGetSizes(map, ImageFormat.RAW_SENSOR)
            val raw10Sizes = safeGetSizes(map, ImageFormat.RAW10)
            val supportsRaw = supportsRawCap && rawSizes.isNotEmpty()
            val supportsRaw10 = raw10Sizes.isNotEmpty()

            val supportsManualSensor =
                caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
            val supportsManualPost =
                caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING)
            val tonemapModes = chars.get(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES)
            val supportsContrastCurve = tonemapModes?.contains(CameraMetadata.TONEMAP_MODE_CONTRAST_CURVE) == true

            val jpegSizes = safeGetSizes(map, ImageFormat.JPEG)
                .sortedByDescending { it.width.toLong() * it.height.toLong() }
            if (jpegSizes.isEmpty()) return null

            val highResJpeg = safeGetHighResSizes(map, ImageFormat.JPEG)
                .sortedByDescending { it.width.toLong() * it.height.toLong() }

            val allHighResCandidates = (jpegSizes + highResJpeg)
                .distinct()
                .sortedByDescending { it.width.toLong() * it.height.toLong() }
            val maxJpeg = jpegSizes.first()
            val maxHighRes = allHighResCandidates.firstOrNull()?.takeIf {
                it.width.toLong() * it.height.toLong() > 20_000_000L
            }

            val heicSizes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                safeGetSizes(map, ImageFormat.HEIC)
                    .sortedByDescending { it.width.toLong() * it.height.toLong() }
            } else emptyList()

            val videoSizes = try {
                map.getOutputSizes(MediaRecorder::class.java)?.toList()
                    ?.sortedByDescending { it.width.toLong() * it.height.toLong() } ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }

            // Detect ALL true 4:3 Open Gate video resolutions exposed for MediaRecorder
            // (cap at 3840 long edge so H.265 hardware encoder on Snapdragon 6 Gen 3 handles it smoothly)
            val openGateSizes = videoSizes
                .filter { size ->
                    val r = size.width.toFloat() / size.height.toFloat()
                    abs(r - (4f / 3f)) <= 0.04f &&
                        size.width in 960..4096 &&
                        size.height in 720..3120 &&
                        (size.width.toLong() * size.height.toLong()) <= 9_500_000L
                }
                .sortedByDescending { it.width.toLong() * it.height.toLong() }

            val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
            val supportsOis = oisModes?.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) == true

            val eisModes = chars.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
            val supportsEis = eisModes?.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON) == true
            val supportsPreviewStab = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                eisModes?.contains(CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION) == true
            } else false

            var supportsHlg10 = false
            var supportsHdr10Plus = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val drp = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES)
                if (drp != null) {
                    val profiles = drp.supportedProfiles
                    supportsHlg10 = profiles.contains(DynamicRangeProfiles.HLG10)
                    supportsHdr10Plus = profiles.contains(DynamicRangeProfiles.HDR10_PLUS) ||
                        profiles.contains(DynamicRangeProfiles.HDR10)
                }
            }

            val minFocusDist = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            val supportsAf = minFocusDist > 0f &&
                (chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.any {
                    it != CameraMetadata.CONTROL_AF_MODE_OFF
                } == true)

            val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
                ?: Range(50, 3200)
            val expRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
                ?: Range(100_000L, 1_000_000_000L)
            val aeCompRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
                ?: Range(-4, 4)
            val aeCompStep = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)
                ?: Rational(1, 2)
            val maxZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f
            val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.toList() ?: emptyList()

            val hsProfiles = mutableListOf<HighSpeedProfile>()
            try {
                map.highSpeedVideoSizes?.forEach { hsSize ->
                    map.getHighSpeedVideoFpsRangesFor(hsSize)?.forEach { range ->
                        if (range.upper >= 120) {
                            hsProfiles.add(
                                HighSpeedProfile(
                                    width = hsSize.width,
                                    height = hsSize.height,
                                    minFps = range.lower,
                                    maxFps = range.upper
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {
            }

            val sortedHs = hsProfiles
                .distinctBy { "${it.width}x${it.height}@${it.maxFps}" }
                .sortedWith(compareByDescending<HighSpeedProfile> { it.height }.thenByDescending { it.maxFps })

            val initialRole = if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
                LensRole.FRONT
            } else {
                LensRole.AUX
            }

            LensProfile(
                id = id,
                logicalParentId = parentId,
                role = initialRole,
                facing = facing,
                focalLengthMm = focalMm,
                equivalent35mm = equiv35,
                aperture = aperture,
                fovHorizontalDeg = fovH,
                hardwareLevel = hwLevel,
                hardwareLevelName = hwName,
                supportsRaw = supportsRaw,
                supportsRaw10 = supportsRaw10,
                supportsManualSensor = supportsManualSensor,
                supportsManualPostProc = supportsManualPost,
                supportsContrastCurve = supportsContrastCurve,
                supportsFullHighRes = maxHighRes != null,
                supportsOis = supportsOis,
                supportsEis = supportsEis,
                supportsPreviewStabilization = supportsPreviewStab,
                supportsHlg10 = supportsHlg10,
                supportsHdr10Plus = supportsHdr10Plus,
                supportsHeic = heicSizes.isNotEmpty(),
                supportsFlash = hasFlash,
                supportsAutofocus = supportsAf,
                minFocusDistance = minFocusDist,
                isoRange = isoRange,
                exposureTimeRangeNs = expRange,
                aeCompRange = aeCompRange,
                aeCompStep = aeCompStep,
                maxDigitalZoom = maxZoom.coerceAtLeast(1f),
                jpegSizes = jpegSizes,
                highResJpegSizes = highResJpeg,
                rawSizes = rawSizes.sortedByDescending { it.width.toLong() * it.height.toLong() },
                videoSizes = videoSizes,
                openGateVideoSizes = openGateSizes,
                heicSizes = heicSizes,
                fpsRanges = fpsRanges,
                highSpeedProfiles = sortedHs,
                maxJpegSize = maxJpeg,
                maxHighResJpegSize = maxHighRes,
                maxOpenGateVideoSize = openGateSizes.firstOrNull(),
                maxRawSize = rawSizes.maxByOrNull { it.width.toLong() * it.height.toLong() },
                availableExtensions = if (facing == CameraCharacteristics.LENS_FACING_FRONT) frontExt else backExt,
                sensorWidthMm = sensorW,
                sensorHeightMm = sensorH
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun classifyAndSortLenses(raw: List<LensProfile>): List<LensProfile> {
        val back = raw.filter { it.isBackFacing }
        val front = raw.filter { !it.isBackFacing }

        val mainCandidates = back.sortedWith(
            compareByDescending<LensProfile> { it.supportsOis }
                .thenByDescending { it.supportsRaw }
                .thenByDescending { (it.maxHighResJpegSize ?: it.maxJpegSize).let { s -> s.width.toLong() * s.height.toLong() } }
                .thenBy { it.id.toIntOrNull() ?: 99 }
        )

        val chosenMain = mainCandidates.firstOrNull { it.id == "0" } ?: mainCandidates.firstOrNull()
        val chosenUW = back
            .filter { it.id != chosenMain?.id }
            .filter { it.fovHorizontalDeg >= 88f || it.equivalent35mm <= 20 || it.id == "2" || it.id == "58" }
            .sortedWith(compareByDescending<LensProfile> { it.fovHorizontalDeg }.thenBy { it.id.toIntOrNull() ?: 99 })
            .firstOrNull()

        val chosenMacro = back
            .filter { it.id != chosenMain?.id && it.id != chosenUW?.id }
            .filter {
                it.id == "60" ||
                    (!it.supportsAutofocus && it.maxJpegSize.width in 1600..3200) ||
                    (it.aperture >= 2.35f && it.maxJpegSize.width <= 3200)
            }
            .sortedWith(compareByDescending<LensProfile> { it.id == "60" }.thenByDescending { it.supportsRaw })
            .firstOrNull()

        val chosenFront = front
            .sortedWith(
                compareByDescending<LensProfile> { it.id == "1" }
                    .thenByDescending { it.maxJpegSize.width.toLong() * it.maxJpegSize.height.toLong() }
            )
            .firstOrNull()

        val result = mutableListOf<LensProfile>()
        val usedIds = mutableSetOf<String>()

        chosenUW?.let {
            result.add(it.copy(role = LensRole.ULTRAWIDE))
            usedIds.add(it.id)
        }
        chosenMain?.let {
            result.add(it.copy(role = LensRole.MAIN))
            usedIds.add(it.id)
            if (it.maxDigitalZoom >= 2f) {
                result.add(
                    it.copy(
                        role = LensRole.TELE_CROP,
                        isZoomCropVirtual = true,
                        virtualZoomRatio = 2.0f
                    )
                )
            }
        }
        chosenMacro?.let {
            result.add(it.copy(role = LensRole.MACRO))
            usedIds.add(it.id)
        }
        chosenFront?.let {
            result.add(it.copy(role = LensRole.FRONT))
            usedIds.add(it.id)
        }

        raw.filter { !usedIds.contains(it.id) }
            .sortedBy { it.id.toIntOrNull() ?: 999 }
            .forEach { extra ->
                result.add(
                    extra.copy(
                        role = if (extra.isBackFacing) LensRole.AUX else LensRole.FRONT
                    )
                )
            }

        return result
    }

    private fun safeGetSizes(map: StreamConfigurationMap, format: Int): List<Size> = try {
        map.getOutputSizes(format)?.toList() ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    private fun safeGetHighResSizes(map: StreamConfigurationMap, format: Int): List<Size> = try {
        map.getHighResolutionOutputSizes(format)?.toList() ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    fun chooseBestPreviewSize(sizes: List<Size>, targetRatio: Float, maxW: Int = 1920, maxH: Int = 1440): Size {
        val capped = sizes.filter { it.width <= maxW && it.height <= maxH }
        val pool = capped.ifEmpty { sizes }
        return pool.minByOrNull { s ->
            val r = s.width.toFloat() / s.height.toFloat()
            val ratioDiff = abs(r - targetRatio)
            val areaPenalty = if (s.width >= 1280) 0f else 0.35f
            ratioDiff + areaPenalty
        } ?: Size(1440, 1080)
    }

    fun chooseBestPhotoSize(lens: LensProfile, aspect: AspectRatioOption, useFull50Mp: Boolean): Size {
        val candidates = if (useFull50Mp && lens.highResJpegSizes.isNotEmpty()) {
            (lens.highResJpegSizes + lens.jpegSizes).distinct()
        } else {
            lens.jpegSizes
        }
        if (aspect == AspectRatioOption.FULL) {
            return candidates.maxByOrNull { it.width.toLong() * it.height.toLong() } ?: lens.maxJpegSize
        }
        val target = aspect.ratio
        val matching = candidates.filter {
            val r = it.width.toFloat() / it.height.toFloat()
            abs(r - target) < 0.08f
        }
        val pool = matching.ifEmpty { candidates }
        return pool.maxByOrNull { it.width.toLong() * it.height.toLong() } ?: lens.maxJpegSize
    }

    /**
     * Picks the highest clean 4:3 Open Gate video size exposed by the lens for MediaRecorder.
     * Falls back cleanly to standard 1440×1080 or closest 4:3 video size, or 16:9 if unavailable.
     */
    fun chooseBestOpenGateSize(lens: LensProfile): Size {
        // Prefer ~2880×2160 / 2560×1920 / 2048×1536 / 1920×1440 / 1440×1080 (all even H.265 friendly)
        val goodOg = lens.openGateVideoSizes.filter { it.width % 16 == 0 && it.height % 16 == 0 }
        return goodOg.firstOrNull()
            ?: lens.openGateVideoSizes.firstOrNull()
            ?: lens.videoSizes.firstOrNull {
                abs((it.width.toFloat() / it.height.toFloat()) - (4f / 3f)) <= 0.08f
            }
            ?: Size(1920, 1080)
    }

    fun chooseBestVideoSize(lens: LensProfile, target: VideoResolution, openGate: Boolean = false): Size {
        if (openGate || target == VideoResolution.OPEN_GATE_4_3) {
            return chooseBestOpenGateSize(lens)
        }
        val exact = lens.videoSizes.firstOrNull { it.width == target.width && it.height == target.height }
        if (exact != null) return exact
        return lens.videoSizes.minByOrNull {
            abs(it.width - target.width) + abs(it.height - target.height)
        } ?: Size(1920, 1080)
    }

    fun estimateSensorDiagInches(lens: LensProfile): String {
        val diagMm = sqrt(lens.sensorWidthMm * lens.sensorWidthMm + lens.sensorHeightMm * lens.sensorHeightMm)
        if (diagMm <= 0.1f) return "—"
        val typeRatio = 16.0 / diagMm
        return String.format("1/%.2f\"", typeRatio)
    }
}
