package com.a36procam.app.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.camera2.params.DynamicRangeProfiles
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.location.Location
import android.media.CamcorderProfile
import android.media.Image
import android.media.ImageReader
import android.media.MediaActionSound
import android.media.MediaCodecInfo
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import android.view.Surface
import android.view.TextureView
import com.a36procam.app.data.MediaRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * High-capability Camera2 engine engineered specifically around the Samsung Galaxy A36 5G
 * (Sony IMX882 50MP OIS RAW10, GalaxyCore GC08A3 8MP UW, GC05A3 5MP Macro RAW10, GC12A2 12MP Front,
 * 4K@30 / 1080p@60 / 10-bit HLG HDR Video, OIS + gyro-EIS, RAW+JPG DNG, and Multi-Frame HDR/Night).
 */
class ProCamera2Engine(
    private val context: Context,
    private val onTelemetry: (LiveTelemetry) -> Unit,
    private val onOverlayBitmap: (Bitmap?) -> Unit,
    private val onStatusMessage: (String) -> Unit,
    private val onProcessingState: (Boolean, String) -> Unit,
    private val onMediaSaved: (Uri, Boolean) -> Unit,
    private val onVideoRecordingChanged: (Boolean, Boolean, Long, Boolean) -> Unit, // recording, paused, startMs, isHdr10
    private val onAudioAmplitude: (Float) -> Unit
) {

    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var imageThread: HandlerThread? = null
    private var imageHandler: Handler? = null

    private var textureView: TextureView? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequestBuilder: CaptureRequest.Builder? = null
    private var characteristics: CameraCharacteristics? = null

    private var photoImageReader: ImageReader? = null
    private var rawImageReader: ImageReader? = null
    private var mediaRecorder: MediaRecorder? = null
    private var pendingVideoUri: Uri? = null
    private var videoRecordStartMs: Long = 0L
    private var isRecording = false
    private var isRecordingPaused = false
    private var isCurrentVideoHdr10 = false

    private var activeLens: LensProfile? = null
    private var activeMode: CameraMode = CameraMode.PHOTO
    private var currentSettings: CameraSettings = CameraSettings()
    private var currentPro: ProManualState = ProManualState()
    private var currentVideoConfig: VideoConfig = VideoConfig()
    private var currentZoom: Float = 1f
    private var currentRotationDeg: Int = 0
    private var lastLocation: Location? = null
    private var activePhotoSize: Size = Size(4080, 3060)
    private var activePreviewSize: Size = Size(1440, 1080)

    private val sessionExecutor = Executors.newSingleThreadExecutor()
    private val actionSound = MediaActionSound()
    private val isBusyOpening = AtomicBoolean(false)

    // RAW + JPG pairing buffer
    @Volatile
    private var pendingRawResult: TotalCaptureResult? = null
    @Volatile
    private var pendingRawImage: Image? = null

    // Multi-frame burst capture state
    @Volatile
    private var isBurstCollecting = false
    private var burstTargetCount = 0
    private var burstModeTag: CameraMode = CameraMode.HDR
    private val burstFrames = mutableListOf<ByteArray>()
    private var lastCaptureIso = 0
    private var lastCaptureExpNs = 0L

    // Telemetry throttling
    private var lastTelemetryMs = 0L
    private var lastAnalysisMs = 0L
    private var isAnalyzing = AtomicBoolean(false)
    private var latestLumaHist = FloatArray(48)
    private var latestRHist = FloatArray(48)
    private var latestGHist = FloatArray(48)
    private var latestBHist = FloatArray(48)
    private var latestOverPct = 0f

    // Audio meter polling
    private val audioPollRunnable = object : Runnable {
        override fun run() {
            if (isRecording && !isRecordingPaused) {
                val amp = try {
                    ((mediaRecorder?.maxAmplitude ?: 0) / 32767f).coerceIn(0f, 1f)
                } catch (_: Exception) {
                    0f
                }
                onAudioAmplitude(amp)
                cameraHandler?.postDelayed(this, 85L)
            } else {
                onAudioAmplitude(0f)
            }
        }
    }

    fun startThreads() {
        if (cameraThread == null) {
            cameraThread = HandlerThread("A36Camera2Thread").also { it.start() }
            cameraHandler = Handler(cameraThread!!.looper)
        }
        if (imageThread == null) {
            imageThread = HandlerThread("A36ImageReaderThread").also { it.start() }
            imageHandler = Handler(imageThread!!.looper)
        }
    }

    fun stopThreads() {
        closeCamera()
        cameraThread?.quitSafely()
        cameraThread = null
        cameraHandler = null
        imageThread?.quitSafely()
        imageThread = null
        imageHandler = null
    }

    fun attachTextureView(view: TextureView) {
        textureView = view
        if (view.isAvailable && activeLens != null && cameraDevice == null) {
            openCameraInternal(activeLens!!)
        }
    }

    fun updateDeviceOrientation(degrees: Int) {
        currentRotationDeg = degrees
    }

    fun updateLocation(location: Location?) {
        lastLocation = location
    }

    fun configureAndOpen(
        lens: LensProfile,
        mode: CameraMode,
        settings: CameraSettings,
        pro: ProManualState,
        videoConfig: VideoConfig
    ) {
        startThreads()
        val lensChanged = activeLens?.id != lens.id
        val modeGroupChanged = (activeMode == CameraMode.VIDEO) != (mode == CameraMode.VIDEO)
        val formatChanged = currentSettings.captureFormat != settings.captureFormat ||
            currentSettings.useFull50Mp != settings.useFull50Mp ||
            currentSettings.aspectRatio != settings.aspectRatio
        val videoChanged = activeMode == CameraMode.VIDEO && (
            currentVideoConfig.resolution != videoConfig.resolution ||
                currentVideoConfig.fps != videoConfig.fps ||
                currentVideoConfig.enableHdr10Hlg != videoConfig.enableHdr10Hlg ||
                currentVideoConfig.slowMoProfile != videoConfig.slowMoProfile
            )

        activeLens = lens
        activeMode = mode
        currentSettings = settings
        currentPro = pro
        currentVideoConfig = videoConfig
        if (lensChanged) {
            currentZoom = lens.virtualZoomRatio.coerceIn(1f, lens.maxDigitalZoom)
        }

        val view = textureView ?: return
        if (!view.isAvailable) return

        cameraHandler?.post {
            if (isRecording) {
                // While actively recording video, only allow live request updates (AE/AF/WB/Zoom/Torch)
                applyRequestParameters()
                return@post
            }
            if (lensChanged || cameraDevice == null) {
                openCameraInternal(lens)
            } else if (modeGroupChanged || formatChanged || videoChanged) {
                recreateSession()
            } else {
                applyRequestParameters()
            }
        }
    }

    fun updateLiveControls(
        settings: CameraSettings,
        pro: ProManualState,
        videoConfig: VideoConfig,
        zoomRatio: Float
    ) {
        val needsSessionRebuild =
            currentSettings.captureFormat != settings.captureFormat ||
                currentSettings.useFull50Mp != settings.useFull50Mp ||
                currentSettings.aspectRatio != settings.aspectRatio ||
                (activeMode == CameraMode.VIDEO && (
                    currentVideoConfig.resolution != videoConfig.resolution ||
                        currentVideoConfig.fps != videoConfig.fps ||
                        currentVideoConfig.enableHdr10Hlg != videoConfig.enableHdr10Hlg ||
                        currentVideoConfig.slowMoProfile != videoConfig.slowMoProfile
                    ))

        currentSettings = settings
        currentPro = pro
        currentVideoConfig = videoConfig
        activeLens?.let {
            currentZoom = zoomRatio.coerceIn(1f, it.maxDigitalZoom)
        }

        cameraHandler?.post {
            if (needsSessionRebuild && !isRecording) {
                recreateSession()
            } else {
                applyRequestParameters()
            }
        }
    }

    fun setZoom(zoomRatio: Float) {
        val lens = activeLens ?: return
        currentZoom = zoomRatio.coerceIn(1f, lens.maxDigitalZoom)
        cameraHandler?.post { applyRequestParameters() }
    }

    fun closeCamera() {
        val ch = cameraHandler
        if (ch != null && Thread.currentThread() != ch.looper.thread) {
            try {
                if (isRecording) stopVideoRecording()
            } catch (_: Exception) {
            }
        }
        try {
            captureSession?.close()
            captureSession = null
        } catch (_: Exception) {
        }
        try {
            cameraDevice?.close()
            cameraDevice = null
        } catch (_: Exception) {
        }
        closeReaders()
        releaseMediaRecorder()
    }

    @SuppressLint("MissingPermission")
    private fun openCameraInternal(lens: LensProfile) {
        if (isBusyOpening.getAndSet(true)) return
        try {
            closeSessionOnly()
            cameraDevice?.close()
            cameraDevice = null
            characteristics = cameraManager.getCameraCharacteristics(lens.id)

            cameraManager.openCamera(
                lens.id,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        isBusyOpening.set(false)
                        cameraDevice = camera
                        recreateSession()
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        isBusyOpening.set(false)
                        camera.close()
                        if (cameraDevice === camera) cameraDevice = null
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        isBusyOpening.set(false)
                        camera.close()
                        if (cameraDevice === camera) cameraDevice = null
                        onStatusMessage("Camera error ($error) on ID ${lens.id}")
                    }
                },
                cameraHandler
            )
        } catch (e: Exception) {
            isBusyOpening.set(false)
            onStatusMessage("Unable to open lens ${lens.id}: ${e.localizedMessage}")
        }
    }

    private fun closeSessionOnly() {
        try {
            captureSession?.stopRepeating()
        } catch (_: Exception) {
        }
        try {
            captureSession?.close()
        } catch (_: Exception) {
        }
        captureSession = null
        closeReaders()
    }

    private fun closeReaders() {
        try {
            photoImageReader?.close()
        } catch (_: Exception) {
        }
        photoImageReader = null
        try {
            rawImageReader?.close()
        } catch (_: Exception) {
        }
        rawImageReader = null
        try {
            pendingRawImage?.close()
        } catch (_: Exception) {
        }
        pendingRawImage = null
        pendingRawResult = null
    }

    private fun recreateSession() {
        val device = cameraDevice ?: return
        val lens = activeLens ?: return
        val chars = characteristics ?: return
        val view = textureView ?: return
        val surfaceTexture = view.surfaceTexture ?: return

        closeSessionOnly()

        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
        val targetRatio = if (activeMode == CameraMode.VIDEO) {
            16f / 9f
        } else if (currentSettings.aspectRatio == AspectRatioOption.FULL) {
            val viewRatio = if (view.height > 0 && view.width > 0) {
                view.height.toFloat() / view.width.toFloat()
            } else 16f / 9f
            viewRatio.coerceIn(1.3f, 2.2f)
        } else {
            currentSettings.aspectRatio.ratio
        }

        val previewSizes = map.getOutputSizes(SurfaceTexture::class.java)?.toList()
            ?: listOf(Size(1440, 1080))
        activePreviewSize = CameraCapabilitiesProbe.chooseBestPreviewSize(previewSizes, targetRatio)
        surfaceTexture.setDefaultBufferSize(activePreviewSize.width, activePreviewSize.height)
        configureTextureTransform(view, activePreviewSize)

        val previewSurface = Surface(surfaceTexture)
        val targets = mutableListOf(previewSurface)

        if (activeMode == CameraMode.VIDEO) {
            val videoSize = currentVideoConfig.slowMoProfile?.let { Size(it.width, it.height) }
                ?: CameraCapabilitiesProbe.chooseBestVideoSize(lens, currentVideoConfig.resolution)
            // Keep a snapshot JPEG reader for taking photos while recording normal video
            if (currentVideoConfig.slowMoProfile == null) {
                val snapSize = CameraCapabilitiesProbe.chooseBestPhotoSize(lens, AspectRatioOption.RATIO_16_9, false)
                photoImageReader = ImageReader.newInstance(
                    snapSize.width, snapSize.height, ImageFormat.JPEG, 2
                ).apply {
                    setOnImageAvailableListener({ reader ->
                        val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                        handleJpegImage(img, "A36_SNAP")
                    }, imageHandler)
                }
                targets.add(photoImageReader!!.surface)
            }
            createStandardSession(device, targets, isVideo = true, previewSurface = previewSurface, videoSizeHint = videoSize)
        } else {
            // Photo / Pro / HDR / Night / Macro session
            val useRaw = (currentSettings.captureFormat == CaptureFormat.RAW ||
                currentSettings.captureFormat == CaptureFormat.RAW_PLUS_JPG)
            val effectiveRaw = useRaw && lens.supportsRaw && activeMode != CameraMode.HDR && activeMode != CameraMode.NIGHT
            if (useRaw && !lens.supportsRaw) {
                onStatusMessage("${lens.role.shortLabel}: JPG only (Samsung locks RAW on this lens)")
            }

            val wantsHeic = currentSettings.captureFormat == CaptureFormat.HEIC &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && lens.supportsHeic
            val use50 = currentSettings.useFull50Mp && lens.supportsFullHighRes &&
                activeMode != CameraMode.HDR && activeMode != CameraMode.NIGHT

            activePhotoSize = if (wantsHeic) {
                lens.heicSizes.firstOrNull() ?: lens.maxJpegSize
            } else {
                CameraCapabilitiesProbe.chooseBestPhotoSize(lens, currentSettings.aspectRatio, use50)
            }

            val imageFormat = if (wantsHeic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ImageFormat.HEIC
            } else {
                ImageFormat.JPEG
            }
            val maxImages = if (activeMode == CameraMode.HDR || activeMode == CameraMode.NIGHT) 7 else 4
            photoImageReader = ImageReader.newInstance(
                activePhotoSize.width,
                activePhotoSize.height,
                imageFormat,
                maxImages
            ).apply {
                setOnImageAvailableListener({ reader ->
                    val img = reader.acquireNextImage() ?: return@setOnImageAvailableListener
                    if (isBurstCollecting) {
                        handleBurstJpeg(img)
                    } else {
                        val ext = if (imageFormat == ImageFormat.HEIC) "heic" else "jpg"
                        val mime = if (imageFormat == ImageFormat.HEIC) "image/heic" else "image/jpeg"
                        handleStillImage(img, ext, mime, "A36")
                    }
                }, imageHandler)
            }
            targets.add(photoImageReader!!.surface)

            if (effectiveRaw && lens.maxRawSize != null) {
                rawImageReader = ImageReader.newInstance(
                    lens.maxRawSize.width,
                    lens.maxRawSize.height,
                    ImageFormat.RAW_SENSOR,
                    2
                ).apply {
                    setOnImageAvailableListener({ reader ->
                        val img = reader.acquireNextImage() ?: return@setOnImageAvailableListener
                        handleRawImage(img)
                    }, imageHandler)
                }
                targets.add(rawImageReader!!.surface)
            }

            createStandardSession(device, targets, isVideo = false, previewSurface = previewSurface, videoSizeHint = null)
        }
    }

    private fun createStandardSession(
        device: CameraDevice,
        surfaces: List<Surface>,
        isVideo: Boolean,
        previewSurface: Surface,
        videoSizeHint: Size?,
        recordingSurface: Surface? = null
    ) {
        val stateCallback = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (cameraDevice !== device) return
                captureSession = session
                val template = if (isVideo) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW
                try {
                    val builder = device.createCaptureRequest(template)
                    builder.addTarget(previewSurface)
                    if (recordingSurface != null) {
                        builder.addTarget(recordingSurface)
                    }
                    previewRequestBuilder = builder
                    applyRequestParameters(startVideoIfReady = recordingSurface != null)
                } catch (e: Exception) {
                    onStatusMessage("Preview config failed: ${e.localizedMessage}")
                }
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                // Retry once without HLG10 if a Samsung lens rejected 10-bit dynamic range combo
                if (isVideo && isCurrentVideoHdr10 && recordingSurface != null) {
                    isCurrentVideoHdr10 = false
                    onStatusMessage("10-bit HDR rejected on this lens — falling back to 8-bit")
                    createStandardSession(device, surfaces, true, previewSurface, videoSizeHint, recordingSurface)
                } else {
                    onStatusMessage("Camera session failed on lens ${activeLens?.id}")
                }
            }
        }

        try {
            val useHlg10 = isVideo &&
                recordingSurface != null &&
                currentVideoConfig.enableHdr10Hlg &&
                activeLens?.supportsHlg10 == true &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                currentVideoConfig.slowMoProfile == null

            isCurrentVideoHdr10 = useHlg10

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val outputConfigs = surfaces.map { s ->
                    OutputConfiguration(s).also { cfg ->
                        if (useHlg10 && (s === recordingSurface || s === previewSurface)) {
                            cfg.dynamicRangeProfile = DynamicRangeProfiles.HLG10
                        }
                    }
                }
                val sessionConfig = SessionConfiguration(
                    SessionConfiguration.SESSION_REGULAR,
                    outputConfigs,
                    sessionExecutor,
                    stateCallback
                )
                device.createCaptureSession(sessionConfig)
            } else {
                @Suppress("DEPRECATION")
                device.createCaptureSession(surfaces, stateCallback, cameraHandler)
            }
        } catch (e: Exception) {
            onStatusMessage("Session error: ${e.localizedMessage}")
        }
    }

    private fun applyRequestParameters(startVideoIfReady: Boolean = false) {
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        val lens = activeLens ?: return

        applyCommonControls(builder, lens, isStillCapture = false)

        if (activeMode == CameraMode.VIDEO) {
            val targetFps = currentVideoConfig.slowMoProfile?.maxFps ?: currentVideoConfig.fps
            val chosenRange = selectBestFpsRange(lens.fpsRanges, targetFps)
            if (chosenRange != null) {
                builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, chosenRange)
            }
            if (lens.supportsEis && currentVideoConfig.enableEis) {
                val mode = if (lens.supportsPreviewStabilization && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION
                } else {
                    CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON
                }
                builder.set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, mode)
            } else {
                builder.set(
                    CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                    CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF
                )
            }
        } else {
            builder.set(
                CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
                CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF
            )
        }

        try {
            session.setRepeatingRequest(builder.build(), repeatingCallback, cameraHandler)
            if (startVideoIfReady && !isRecording) {
                try {
                    mediaRecorder?.start()
                    isRecording = true
                    isRecordingPaused = false
                    videoRecordStartMs = System.currentTimeMillis()
                    onVideoRecordingChanged(true, false, videoRecordStartMs, isCurrentVideoHdr10)
                    cameraHandler?.post(audioPollRunnable)
                } catch (e: Exception) {
                    onStatusMessage("Recorder start failed: ${e.localizedMessage}")
                    releaseMediaRecorder()
                    recreateSession()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun applyCommonControls(
        builder: CaptureRequest.Builder,
        lens: LensProfile,
        isStillCapture: Boolean
    ) {
        // Max quality ISP flags
        builder.set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
        if (isStillCapture) {
            builder.set(CaptureRequest.EDGE_MODE, CameraMetadata.EDGE_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CameraMetadata.NOISE_REDUCTION_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CameraMetadata.COLOR_CORRECTION_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.TONEMAP_MODE, CameraMetadata.TONEMAP_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.HOT_PIXEL_MODE, CameraMetadata.HOT_PIXEL_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.SHADING_MODE, CameraMetadata.SHADING_MODE_HIGH_QUALITY)
        }

        // Optical Image Stabilization (Sony IMX882 main sensor)
        val wantOis = if (activeMode == CameraMode.VIDEO) currentVideoConfig.enableOis else currentSettings.enableOisPhoto
        if (lens.supportsOis) {
            builder.set(
                CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE,
                if (wantOis) CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON
                else CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF
            )
        }

        // Manual ISO / Shutter (Pro mode when hardware exposes MANUAL_SENSOR)
        val manualExposure = activeMode == CameraMode.PRO &&
            lens.supportsManualSensor &&
            (!currentPro.isoAuto || !currentPro.shutterAuto)

        if (manualExposure) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            val iso = currentPro.isoValue.coerceIn(lens.isoRange.lower, lens.isoRange.upper)
            val expNs = currentPro.shutterNs.coerceIn(lens.exposureTimeRangeNs.lower, lens.exposureTimeRangeNs.upper)
            builder.set(CaptureRequest.SENSOR_SENSITIVITY, iso)
            builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, expNs)
            builder.set(CaptureRequest.FLASH_MODE, CameraMetadata.FLASH_MODE_OFF)
        } else {
            val aeMode = if (lens.supportsFlash && activeMode != CameraMode.VIDEO) {
                when (currentSettings.flashMode) {
                    FlashMode.AUTO -> CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH
                    FlashMode.ON -> CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH
                    FlashMode.OFF, FlashMode.TORCH -> CameraMetadata.CONTROL_AE_MODE_ON
                }
            } else CameraMetadata.CONTROL_AE_MODE_ON
            builder.set(CaptureRequest.CONTROL_AE_MODE, aeMode)
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (lens.supportsFlash && currentSettings.flashMode == FlashMode.TORCH) {
                    CameraMetadata.FLASH_MODE_TORCH
                } else CameraMetadata.FLASH_MODE_OFF
            )
            val clampedEv = currentPro.evStep.coerceIn(lens.aeCompRange.lower, lens.aeCompRange.upper)
            builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, clampedEv)
        }

        // Focus control
        if (lens.supportsAutofocus) {
            if (currentPro.focusMode == FocusModeSetting.MF && lens.supportsManualSensor) {
                builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                val dist = currentPro.focusDistance.coerceIn(0f, lens.minFocusDistance)
                builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, dist)
            } else if (currentPro.focusMode == FocusModeSetting.AFS) {
                builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
            } else {
                builder.set(
                    CaptureRequest.CONTROL_AF_MODE,
                    if (activeMode == CameraMode.VIDEO) CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO
                    else CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            }
        }

        // White Balance (Auto / Presets / Manual Kelvin via RGGB vector)
        if (activeMode == CameraMode.PRO && currentPro.wbPreset != WhiteBalancePreset.AUTO) {
            val kelvin = if (currentPro.wbKelvin > 0) currentPro.wbKelvin else currentPro.wbPreset.kelvin
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_OFF)
            builder.set(
                CaptureRequest.COLOR_CORRECTION_MODE,
                CameraMetadata.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX
            )
            builder.set(CaptureRequest.COLOR_CORRECTION_GAINS, ColorUtils.kelvinToRggb(kelvin))
        } else {
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CameraMetadata.CONTROL_AWB_MODE_AUTO)
        }

        // AE/AWB Lock
        builder.set(CaptureRequest.CONTROL_AE_LOCK, currentPro.aeAfLocked)
        builder.set(CaptureRequest.CONTROL_AWB_LOCK, currentPro.aeAfLocked)

        // Zoom (API 30+ CONTROL_ZOOM_RATIO or legacy SCALER_CROP_REGION)
        val clampedZoom = currentZoom.coerceIn(1f, lens.maxDigitalZoom)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, clampedZoom)
        } else {
            val sensorRect = characteristics?.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            if (sensorRect != null && clampedZoom > 1f) {
                val cropW = (sensorRect.width() / clampedZoom).toInt()
                val cropH = (sensorRect.height() / clampedZoom).toInt()
                val left = (sensorRect.width() - cropW) / 2
                val top = (sensorRect.height() - cropH) / 2
                builder.set(
                    CaptureRequest.SCALER_CROP_REGION,
                    Rect(left, top, left + cropW, top + cropH)
                )
            }
        }
    }

    private val repeatingCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(
            session: CameraCaptureSession,
            request: CaptureRequest,
            result: TotalCaptureResult
        ) {
            val iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: 0
            val exp = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L
            val fd = result.get(CaptureResult.LENS_FOCUS_DISTANCE) ?: 0f
            val af = result.get(CaptureResult.CONTROL_AF_STATE) ?: 0
            val ae = result.get(CaptureResult.CONTROL_AE_STATE) ?: 0
            lastCaptureIso = iso
            lastCaptureExpNs = exp

            val now = System.currentTimeMillis()
            if (now - lastTelemetryMs >= 110L) {
                lastTelemetryMs = now
                onTelemetry(
                    LiveTelemetry(
                        iso = iso,
                        exposureTimeNs = exp,
                        focusDistance = fd,
                        afState = af,
                        aeState = ae,
                        lumaHistogram = latestLumaHist,
                        rHistogram = latestRHist,
                        gHistogram = latestGHist,
                        bHistogram = latestBHist,
                        overexposedPercent = latestOverPct
                    )
                )
            }

            // Throttled live viewfinder analysis (Histogram / Focus Peaking / Zebra)
            val needOverlay = currentSettings.showFocusPeaking || currentSettings.showZebra
            val needAny = currentSettings.showHistogram || needOverlay
            val intervalMs = if (needOverlay) 120L else 220L
            if (needAny && now - lastAnalysisMs >= intervalMs && !isAnalyzing.getAndSet(true)) {
                lastAnalysisMs = now
                val view = textureView
                if (view != null && view.isAvailable) {
                    val sampleW = if (needOverlay) 192 else 96
                    val sampleH = if (needOverlay) 256 else 128
                    val bmp = try {
                        view.getBitmap(sampleW, sampleH)
                    } catch (_: Exception) {
                        null
                    }
                    if (bmp != null) {
                        val isFront = activeLens?.isBackFacing == false
                        scope.launch(Dispatchers.Default) {
                            try {
                                val res = FrameAnalyzer.analyze(
                                    bitmap = bmp,
                                    computeHistogram = currentSettings.showHistogram,
                                    computePeaking = currentSettings.showFocusPeaking,
                                    peakingColorArgb = currentSettings.peakingColor.argb,
                                    computeZebra = currentSettings.showZebra,
                                    isFrontMirrored = isFront && currentSettings.mirrorFrontCamera
                                )
                                latestLumaHist = res.lumaHistogram
                                latestRHist = res.rHistogram
                                latestGHist = res.gHistogram
                                latestBHist = res.bHistogram
                                latestOverPct = res.overexposedPercent
                                onOverlayBitmap(res.overlayBitmap)
                            } finally {
                                bmp.recycle()
                                isAnalyzing.set(false)
                            }
                        }
                    } else {
                        isAnalyzing.set(false)
                    }
                } else {
                    isAnalyzing.set(false)
                }
            }
        }
    }

    fun triggerTapToFocus(normX: Float, normY: Float) {
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        val chars = characteristics ?: return
        val lens = activeLens ?: return
        val sensorRect = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return

        cameraHandler?.post {
            try {
                // Convert portrait screen normalized coords to sensor coords (90° default sensor mount)
                val sx = (normY.coerceIn(0f, 1f) * sensorRect.width()).toInt()
                val sy = ((1f - normX.coerceIn(0f, 1f)) * sensorRect.height()).toInt()
                val halfBox = (minOf(sensorRect.width(), sensorRect.height()) * 0.08f).toInt()
                val region = Rect(
                    (sx - halfBox).coerceIn(0, sensorRect.width() - 1),
                    (sy - halfBox).coerceIn(0, sensorRect.height() - 1),
                    (sx + halfBox).coerceIn(1, sensorRect.width()),
                    (sy + halfBox).coerceIn(1, sensorRect.height())
                )
                val metering = arrayOf(MeteringRectangle(region, MeteringRectangle.METERING_WEIGHT_MAX))

                builder.set(CaptureRequest.CONTROL_AE_REGIONS, metering)
                if (lens.supportsAutofocus && currentPro.focusMode != FocusModeSetting.MF) {
                    builder.set(CaptureRequest.CONTROL_AF_REGIONS, metering)
                    builder.set(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_AUTO)
                    builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
                    session.capture(builder.build(), null, cameraHandler)
                    builder.set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_IDLE)
                }
                session.setRepeatingRequest(builder.build(), repeatingCallback, cameraHandler)
            } catch (_: Exception) {
            }
        }
    }

    fun capturePhoto() {
        cameraHandler?.post {
            val device = cameraDevice ?: return@post
            val session = captureSession ?: return@post
            val lens = activeLens ?: return@post

            if (currentSettings.enableShutterSound) {
                try {
                    actionSound.play(MediaActionSound.SHUTTER_CLICK)
                } catch (_: Exception) {
                }
            }

            if (activeMode == CameraMode.HDR || activeMode == CameraMode.NIGHT) {
                captureMultiFrameBurst(device, session, lens, activeMode)
                return@post
            }

            // If actively recording video, take a non-blocking snapshot
            if (isRecording && photoImageReader != null) {
                try {
                    val snap = device.createCaptureRequest(CameraDevice.TEMPLATE_VIDEO_SNAPSHOT)
                    snap.addTarget(photoImageReader!!.surface)
                    applyCommonControls(snap, lens, isStillCapture = true)
                    snap.set(CaptureRequest.JPEG_QUALITY, 98.toByte())
                    snap.set(CaptureRequest.JPEG_ORIENTATION, computeJpegOrientation(lens))
                    session.capture(snap.build(), null, cameraHandler)
                    onStatusMessage("Snapshot saved")
                } catch (e: Exception) {
                    onStatusMessage("Snapshot failed: ${e.localizedMessage}")
                }
                return@post
            }

            val wantsJpgOrHeic = currentSettings.captureFormat != CaptureFormat.RAW || !lens.supportsRaw
            val wantsRaw = (currentSettings.captureFormat == CaptureFormat.RAW ||
                currentSettings.captureFormat == CaptureFormat.RAW_PLUS_JPG) &&
                lens.supportsRaw && rawImageReader != null

            try {
                val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
                if (wantsJpgOrHeic && photoImageReader != null) {
                    builder.addTarget(photoImageReader!!.surface)
                }
                if (wantsRaw && rawImageReader != null) {
                    builder.addTarget(rawImageReader!!.surface)
                }
                applyCommonControls(builder, lens, isStillCapture = true)
                builder.set(CaptureRequest.JPEG_QUALITY, currentSettings.jpegQuality.coerceIn(75, 100).toByte())
                builder.set(CaptureRequest.JPEG_ORIENTATION, computeJpegOrientation(lens))

                val callback = object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        result: TotalCaptureResult
                    ) {
                        if (wantsRaw) {
                            pendingRawResult = result
                            trySavePendingRaw()
                        }
                    }

                    override fun onCaptureFailed(
                        session: CameraCaptureSession,
                        request: CaptureRequest,
                        failure: CaptureFailure
                    ) {
                        onStatusMessage("Capture failed (reason ${failure.reason})")
                    }
                }
                session.capture(builder.build(), callback, cameraHandler)
            } catch (e: Exception) {
                onStatusMessage("Capture error: ${e.localizedMessage}")
            }
        }
    }

    private fun captureMultiFrameBurst(
        device: CameraDevice,
        session: CameraCaptureSession,
        lens: LensProfile,
        mode: CameraMode
    ) {
        val reader = photoImageReader ?: return
        if (isBurstCollecting) return

        val count = if (mode == CameraMode.HDR) {
            currentSettings.multiFrameHdrCount.coerceIn(3, 5)
        } else {
            currentSettings.multiFrameNightCount.coerceIn(3, 7)
        }

        isBurstCollecting = true
        burstModeTag = mode
        burstTargetCount = count
        synchronized(burstFrames) { burstFrames.clear() }
        onProcessingState(true, if (mode == CameraMode.HDR) "Capturing $count HDR brackets…" else "Hold steady: $count Night frames…")

        val evOffsets: List<Int> = if (mode == CameraMode.HDR) {
            val step = lens.aeCompStep.toFloat().coerceAtLeast(0.16f)
            val twoEv = (2f / step).roundToInt().coerceAtLeast(2)
            val oneEv = (1f / step).roundToInt().coerceAtLeast(1)
            val rawOffsets = if (count >= 5) {
                listOf(-twoEv, -oneEv, 0, oneEv, oneEv)
            } else {
                listOf(-twoEv, 0, oneEv)
            }
            rawOffsets.map { it.coerceIn(lens.aeCompRange.lower, lens.aeCompRange.upper) }
        } else {
            List(count) { 0 }
        }

        try {
            val requests = evOffsets.map { ev ->
                device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(reader.surface)
                    applyCommonControls(this, lens, isStillCapture = true)
                    set(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_ON)
                    set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, ev)
                    set(CaptureRequest.JPEG_QUALITY, 98.toByte())
                    set(CaptureRequest.JPEG_ORIENTATION, computeJpegOrientation(lens))
                }.build()
            }
            session.captureBurst(requests, null, cameraHandler)
        } catch (e: Exception) {
            isBurstCollecting = false
            onProcessingState(false, "")
            onStatusMessage("Burst failed: ${e.localizedMessage}")
        }
    }

    private fun handleBurstJpeg(image: Image) {
        val bytes = try {
            val buf = image.planes[0].buffer
            ByteArray(buf.remaining()).also { buf.get(it) }
        } catch (_: Exception) {
            null
        } finally {
            image.close()
        }
        if (bytes == null) return

        val readyFrames: List<ByteArray>? = synchronized(burstFrames) {
            burstFrames.add(bytes)
            if (burstFrames.size >= burstTargetCount) {
                val copy = burstFrames.toList()
                burstFrames.clear()
                isBurstCollecting = false
                copy
            } else {
                onProcessingState(true, "Captured ${burstFrames.size}/$burstTargetCount frames…")
                null
            }
        }

        if (readyFrames != null) {
            val mode = burstModeTag
            val lens = activeLens
            scope.launch {
                val merged = if (mode == CameraMode.HDR) {
                    MultiFrameProcessor.fuseHdr(readyFrames) { msg -> onProcessingState(true, msg) }
                } else {
                    MultiFrameProcessor.stackNight(readyFrames) { msg -> onProcessingState(true, msg) }
                }
                if (merged != null) {
                    val uri = MediaRepository.saveBitmapJpeg(
                        context = context,
                        bitmap = merged,
                        quality = currentSettings.jpegQuality,
                        prefix = if (mode == CameraMode.HDR) "A36_HDR" else "A36_NIGHT",
                        iso = lastCaptureIso,
                        exposureTimeNs = lastCaptureExpNs,
                        aperture = lens?.aperture,
                        focalLengthMm = lens?.focalLengthMm,
                        location = if (currentSettings.enableGeotag) lastLocation else null,
                        softwareTag = if (mode == CameraMode.HDR) {
                            "A36 ProCam HDR+ (${readyFrames.size}-frame fusion)"
                        } else {
                            "A36 ProCam Night (${readyFrames.size}-frame stack)"
                        }
                    )
                    merged.recycle()
                    onProcessingState(false, "")
                    if (uri != null) {
                        onMediaSaved(uri, false)
                        onStatusMessage(
                            if (mode == CameraMode.HDR) "HDR+ ${readyFrames.size}-frame merged!"
                            else "Night ${readyFrames.size}-frame denoised!"
                        )
                    }
                } else {
                    onProcessingState(false, "")
                    onStatusMessage("Multi-frame merge failed")
                }
            }
        }
    }

    private fun handleJpegImage(image: Image, prefix: String) {
        handleStillImage(image, "jpg", "image/jpeg", prefix)
    }

    private fun handleStillImage(image: Image, ext: String, mime: String, prefix: String) {
        val bytes = try {
            val buf = image.planes[0].buffer
            ByteArray(buf.remaining()).also { buf.get(it) }
        } catch (_: Exception) {
            null
        } finally {
            image.close()
        }
        if (bytes == null) return

        scope.launch {
            val uri = MediaRepository.saveImageBytes(
                context = context,
                bytes = bytes,
                extension = ext,
                mimeType = mime,
                prefix = prefix,
                location = if (currentSettings.enableGeotag) lastLocation else null,
                extraTag = "A36 ProCam (${activeLens?.role?.shortLabel ?: "1x"} Q${currentSettings.jpegQuality})"
            )
            if (uri != null) {
                onMediaSaved(uri, false)
            }
        }
    }

    private fun handleRawImage(image: Image) {
        pendingRawImage?.close()
        pendingRawImage = image
        trySavePendingRaw()
    }

    private fun trySavePendingRaw() {
        val rawImg = pendingRawImage ?: return
        val result = pendingRawResult ?: return
        val chars = characteristics ?: return
        pendingRawImage = null
        pendingRawResult = null

        scope.launch {
            try {
                val uri = MediaRepository.saveWithOutputStream(
                    context = context,
                    extension = "dng",
                    mimeType = "image/x-adobe-dng",
                    prefix = "A36_RAW"
                ) { out ->
                    DngCreator(chars, result).use { creator ->
                        creator.writeImage(out, rawImg)
                    }
                }
                if (uri != null) {
                    onMediaSaved(uri, false)
                    onStatusMessage("RAW DNG saved")
                }
            } catch (e: Exception) {
                onStatusMessage("DNG save error: ${e.localizedMessage}")
            } finally {
                rawImg.close()
            }
        }
    }

    fun startVideoRecording() {
        cameraHandler?.post {
            if (isRecording) return@post
            val device = cameraDevice ?: return@post
            val lens = activeLens ?: return@post
            val view = textureView ?: return@post
            val st = view.surfaceTexture ?: return@post

            val videoSize = currentVideoConfig.slowMoProfile?.let { Size(it.width, it.height) }
                ?: CameraCapabilitiesProbe.chooseBestVideoSize(lens, currentVideoConfig.resolution)
            val targetFps = currentVideoConfig.slowMoProfile?.maxFps ?: currentVideoConfig.fps
            val wantHlg10 = currentVideoConfig.enableHdr10Hlg &&
                lens.supportsHlg10 &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                currentVideoConfig.slowMoProfile == null

            val uri = MediaRepository.createPendingVideoUri(
                context,
                prefix = if (currentVideoConfig.slowMoProfile != null) "A36_SLOWMO" else if (wantHlg10) "A36_HDR10" else "A36_VID"
            )
            if (uri == null) {
                onStatusMessage("Failed to allocate video file")
                return@post
            }
            pendingVideoUri = uri

            try {
                releaseMediaRecorder()
                val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(context)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }
                val pfd = context.contentResolver.openFileDescriptor(uri, "rw")
                    ?: throw IllegalStateException("Cannot open video file descriptor")

                val useAudio = currentVideoConfig.recordAudio && currentVideoConfig.slowMoProfile == null
                if (useAudio) {
                    mr.setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
                }
                mr.setVideoSource(MediaRecorder.VideoSource.SURFACE)
                mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                mr.setOutputFile(pfd.fileDescriptor)
                mr.setVideoEncodingBitRate(currentVideoConfig.bitrateMbps * 1_000_000)
                mr.setVideoFrameRate(targetFps)
                mr.setVideoSize(videoSize.width, videoSize.height)
                if (wantHlg10) {
                    mr.setVideoEncoder(MediaRecorder.VideoEncoder.HEVC)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        mr.setVideoEncodingProfileLevel(
                            MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10,
                            MediaCodecInfo.CodecProfileLevel.HEVCMainTierLevel51
                        )
                    }
                } else {
                    mr.setVideoEncoder(MediaRecorder.VideoEncoder.HEVC)
                }
                if (useAudio) {
                    mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    mr.setAudioEncodingBitRate(256_000)
                    mr.setAudioSamplingRate(48_000)
                }
                mr.setOrientationHint(computeJpegOrientation(lens))
                if (currentSettings.enableGeotag && lastLocation != null) {
                    mr.setLocation(lastLocation!!.latitude.toFloat(), lastLocation!!.longitude.toFloat())
                }
                mr.prepare()
                mediaRecorder = mr

                closeSessionOnly()
                st.setDefaultBufferSize(activePreviewSize.width, activePreviewSize.height)
                val previewSurface = Surface(st)
                val recorderSurface = mr.surface

                val surfaces = mutableListOf(previewSurface, recorderSurface)
                if (currentVideoConfig.slowMoProfile == null) {
                    val snapSize = CameraCapabilitiesProbe.chooseBestPhotoSize(lens, AspectRatioOption.RATIO_16_9, false)
                    photoImageReader = ImageReader.newInstance(snapSize.width, snapSize.height, ImageFormat.JPEG, 2).apply {
                        setOnImageAvailableListener({ r ->
                            val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                            handleJpegImage(img, "A36_SNAP")
                        }, imageHandler)
                    }
                    surfaces.add(photoImageReader!!.surface)
                }

                if (currentVideoConfig.slowMoProfile != null) {
                    createHighSpeedSession(device, lens, previewSurface, recorderSurface, currentVideoConfig.slowMoProfile!!)
                } else {
                    createStandardSession(device, surfaces, true, previewSurface, videoSize, recorderSurface)
                }
            } catch (e: Exception) {
                onStatusMessage("Video setup failed: ${e.localizedMessage}")
                releaseMediaRecorder()
                pendingVideoUri?.let { MediaRepository.deleteUri(context, it.toString()) }
                pendingVideoUri = null
                recreateSession()
            }
        }
    }

    private fun createHighSpeedSession(
        device: CameraDevice,
        lens: LensProfile,
        previewSurface: Surface,
        recorderSurface: Surface,
        hs: HighSpeedProfile
    ) {
        try {
            @Suppress("DEPRECATION")
            device.createConstrainedHighSpeedCaptureSession(
                listOf(previewSurface, recorderSurface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        val hsSession = session as? CameraConstrainedHighSpeedCaptureSession ?: return
                        captureSession = hsSession
                        try {
                            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
                            builder.addTarget(previewSurface)
                            builder.addTarget(recorderSurface)
                            builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(hs.minFps, hs.maxFps))
                            applyCommonControls(builder, lens, isStillCapture = false)
                            val burst = hsSession.createHighSpeedRequestList(builder.build())
                            hsSession.setRepeatingBurst(burst, null, cameraHandler)
                            mediaRecorder?.start()
                            isRecording = true
                            isRecordingPaused = false
                            isCurrentVideoHdr10 = false
                            videoRecordStartMs = System.currentTimeMillis()
                            onVideoRecordingChanged(true, false, videoRecordStartMs, false)
                        } catch (e: Exception) {
                            onStatusMessage("Slow-mo start failed: ${e.localizedMessage}")
                            releaseMediaRecorder()
                            recreateSession()
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        onStatusMessage("Slow-mo ${hs.label} unsupported on this lens")
                        releaseMediaRecorder()
                        recreateSession()
                    }
                },
                cameraHandler
            )
        } catch (e: Exception) {
            onStatusMessage("High-speed error: ${e.localizedMessage}")
        }
    }

    fun togglePauseVideo() {
        cameraHandler?.post {
            if (!isRecording) return@post
            try {
                if (isRecordingPaused) {
                    mediaRecorder?.resume()
                    isRecordingPaused = false
                    onVideoRecordingChanged(true, false, videoRecordStartMs, isCurrentVideoHdr10)
                    cameraHandler?.post(audioPollRunnable)
                } else {
                    mediaRecorder?.pause()
                    isRecordingPaused = true
                    onVideoRecordingChanged(true, true, videoRecordStartMs, isCurrentVideoHdr10)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun stopVideoRecording() {
        cameraHandler?.post {
            if (!isRecording) return@post
            isRecording = false
            isRecordingPaused = false
            cameraHandler?.removeCallbacks(audioPollRunnable)
            onAudioAmplitude(0f)
            onVideoRecordingChanged(false, false, 0L, false)

            try {
                captureSession?.stopRepeating()
            } catch (_: Exception) {
            }
            try {
                mediaRecorder?.stop()
            } catch (e: Exception) {
                onStatusMessage("Video stop warning: ${e.localizedMessage}")
            }
            releaseMediaRecorder()

            val uri = pendingVideoUri
            pendingVideoUri = null
            if (uri != null) {
                MediaRepository.finalizeVideoUri(context, uri)
                onMediaSaved(uri, true)
                onStatusMessage("Video saved to DCIM/A36ProCam")
            }
            recreateSession()
        }
    }

    private fun releaseMediaRecorder() {
        try {
            mediaRecorder?.reset()
        } catch (_: Exception) {
        }
        try {
            mediaRecorder?.release()
        } catch (_: Exception) {
        }
        mediaRecorder = null
    }

    private fun selectBestFpsRange(ranges: List<Range<Int>>, targetFps: Int): Range<Int>? {
        val exact = ranges.firstOrNull { it.lower == targetFps && it.upper == targetFps }
        if (exact != null) return exact
        val cap = ranges.filter { it.upper == targetFps }.maxByOrNull { it.lower }
        if (cap != null) return cap
        return ranges.minByOrNull { kotlin.math.abs(it.upper - targetFps) }
    }

    private fun computeJpegOrientation(lens: LensProfile): Int {
        val sensorOrientation = characteristics?.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        return if (!lens.isBackFacing) {
            (sensorOrientation + currentRotationDeg) % 360
        } else {
            (sensorOrientation - currentRotationDeg + 360) % 360
        }
    }

    private fun configureTextureTransform(view: TextureView, previewSize: Size) {
        val vw = view.width.toFloat()
        val vh = view.height.toFloat()
        if (vw <= 0f || vh <= 0f) return

        // Camera2 preview buffer is rotated 90° relative to portrait display
        val bufW = previewSize.height.toFloat()
        val bufH = previewSize.width.toFloat()
        val scaleX = bufW / vw
        val scaleY = bufH / vh
        val scale = max(scaleX, scaleY)

        val matrix = Matrix()
        val cx = vw / 2f
        val cy = vh / 2f
        val sx = if (activeLens?.isBackFacing == false && currentSettings.mirrorFrontCamera) -scaleX / scale else scaleX / scale
        val sy = scaleY / scale
        matrix.setScale(sx, sy, cx, cy)
        view.post {
            try {
                view.setTransform(matrix)
            } catch (_: Exception) {
            }
        }
    }
}
