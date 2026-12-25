package com.a36procam.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.location.Location
import android.net.Uri
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.a36procam.app.camera.*
import com.a36procam.app.data.CameraPreferences
import com.a36procam.app.data.ExifMetadata
import com.a36procam.app.data.MediaRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

enum class ProDialTab(val label: String) {
    SHUTTER("SS"),
    ISO("ISO"),
    EV("EV"),
    FOCUS("MF"),
    WB("WB"),
    LOOK("LOOK")
}

data class CameraUiState(
    val isInitialized: Boolean = false,
    val hasCameraPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val diagnostics: DeviceDiagnostics? = null,
    val lenses: List<LensProfile> = emptyList(),
    val activeLens: LensProfile? = null,
    val mode: CameraMode = CameraMode.PHOTO,
    val settings: CameraSettings = CameraSettings(),
    val pro: ProManualState = ProManualState(),
    val videoConfig: VideoConfig = VideoConfig(),
    val webcamConfig: WebcamConfig = WebcamConfig(),
    val webcamStatus: WebcamStatus = WebcamStatus(),
    val zoomRatio: Float = 1f,
    val telemetry: LiveTelemetry = LiveTelemetry(),
    val overlayBitmap: Bitmap? = null,
    val focusRingPos: Pair<Float, Float>? = null,
    val statusToast: String? = null,
    val isProcessing: Boolean = false,
    val processingMessage: String = "",
    val shutterFlashTick: Int = 0,
    val timerCountdown: Int = 0,
    val isRecording: Boolean = false,
    val isRecordingPaused: Boolean = false,
    val recordingElapsedMs: Long = 0L,
    val isActiveVideoHdr10: Boolean = false,
    val audioAmplitude: Float = 0f,
    val useVendorExtensionActive: Boolean = false,
    val latestThumbUri: String? = null,
    val galleryItems: List<MediaItem> = emptyList(),
    val selectedExif: ExifMetadata? = null,
    val showSettingsSheet: Boolean = false,
    val showDiagnosticsSheet: Boolean = false,
    val showGallerySheet: Boolean = false,
    val showFnMenu: Boolean = false,
    val activeProDial: ProDialTab? = null
)

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = CameraPreferences(application)
    private val _uiState = MutableStateFlow(
        CameraUiState(
            settings = prefs.loadSettings(),
            videoConfig = prefs.loadVideoConfig()
        )
    )
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    private var toastJob: Job? = null
    private var timerJob: Job? = null
    private var focusRingJob: Job? = null
    private var recordingTickJob: Job? = null
    private var recordingStartMs: Long = 0L
    private var lastRemoteStatePushMs: Long = 0L

    private val levelMonitor = SensorLevelMonitor(application) { roll, pitch, aligned ->
        _uiState.update {
            it.copy(
                telemetry = it.telemetry.copy(
                    levelRollDeg = roll,
                    levelPitchDeg = pitch,
                    isLevelAligned = aligned
                )
            )
        }
    }

    val webcamServer = WebcamStreamServer(
        context = application,
        onRemoteCommand = { cmd -> viewModelScope.launch { handleRemoteCommand(cmd) } },
        onStatusChanged = { st -> _uiState.update { it.copy(webcamStatus = st) } },
        onProvideSnapshotJson = { buildRemoteStateJson(includeCapabilities = true) },
        onRequestKeyframeError = { msg -> showToast(msg) }
    )

    val camera2Engine = ProCamera2Engine(
        context = application,
        onTelemetry = { t ->
            _uiState.update {
                it.copy(
                    telemetry = t.copy(
                        levelRollDeg = it.telemetry.levelRollDeg,
                        levelPitchDeg = it.telemetry.levelPitchDeg,
                        isLevelAligned = it.telemetry.isLevelAligned
                    )
                )
            }
            val now = System.currentTimeMillis()
            if (_uiState.value.mode == CameraMode.WEBCAM && now - lastRemoteStatePushMs >= 500L) {
                lastRemoteStatePushMs = now
                webcamServer.broadcastStateJson(buildRemoteStateJson(includeCapabilities = false))
            }
        },
        onOverlayBitmap = { bmp -> _uiState.update { it.copy(overlayBitmap = bmp) } },
        onStatusMessage = { msg -> showToast(msg) },
        onProcessingState = { busy, msg ->
            _uiState.update { it.copy(isProcessing = busy, processingMessage = msg) }
        },
        onMediaSaved = { uri, _ -> onSavedMedia(uri) },
        onVideoRecordingChanged = { recording, paused, startMs, isHdr10 ->
            handleVideoState(recording, paused, startMs, isHdr10)
        },
        onAudioAmplitude = { amp -> _uiState.update { it.copy(audioAmplitude = amp) } }
    ).also { engine ->
        engine.webcamSurfaceProvider = { size: Size, fps: Int ->
            webcamServer.prepareVideoEncoder(size, fps, _uiState.value.webcamConfig)
        }
    }

    val extensionEngine = CameraXExtensionEngine(
        context = application,
        onStatusMessage = { msg -> showToast(msg) },
        onMediaSaved = { uri, _ -> onSavedMedia(uri) }
    )

    fun startSensors() = levelMonitor.start()
    fun stopSensors() = levelMonitor.stop()

    fun onPermissionsUpdated(cameraGranted: Boolean, audioGranted: Boolean) {
        _uiState.update { it.copy(hasCameraPermission = cameraGranted, hasAudioPermission = audioGranted) }
        if (cameraGranted && !_uiState.value.isInitialized) initializeCapabilities()
    }

    fun initializeCapabilities() {
        viewModelScope.launch {
            val diag = CameraCapabilitiesProbe.probeAll(getApplication())
            val primaryBack = diag.lenses.firstOrNull { it.role == LensRole.MAIN }
                ?: diag.lenses.firstOrNull { it.isBackFacing }
                ?: diag.lenses.firstOrNull()

            _uiState.update { state ->
                val defaultIso = primaryBack?.isoRange?.let { r -> 100.coerceIn(r.lower, r.upper) } ?: 100
                state.copy(
                    isInitialized = true,
                    diagnostics = diag,
                    lenses = diag.lenses,
                    activeLens = primaryBack,
                    pro = state.pro.copy(isoValue = defaultIso)
                )
            }
            refreshGallery()
        }
    }

    private fun isVideoMode(mode: CameraMode): Boolean =
        mode == CameraMode.VIDEO || mode == CameraMode.SLOW_QUICK || mode == CameraMode.WEBCAM

    fun shouldUseVendorExtension(mode: CameraMode, lens: LensProfile?, settings: CameraSettings): Boolean {
        if (lens == null) return false
        if (lens.isZoomCropVirtual || lens.role == LensRole.MACRO || lens.role == LensRole.AUX) return false
        return when (mode) {
            CameraMode.PORTRAIT -> lens.availableExtensions.contains(VendorExtensionType.BOKEH) ||
                lens.availableExtensions.contains(VendorExtensionType.FACE_RETOUCH)
            CameraMode.HDR -> settings.preferVendorExtensions &&
                lens.availableExtensions.contains(VendorExtensionType.HDR) &&
                settings.captureFormat == CaptureFormat.JPG
            CameraMode.NIGHT -> settings.preferVendorExtensions &&
                lens.availableExtensions.contains(VendorExtensionType.NIGHT) &&
                settings.captureFormat == CaptureFormat.JPG
            else -> false
        }
    }

    fun currentVendorExtensionType(): VendorExtensionType {
        val state = _uiState.value
        val lens = state.activeLens ?: return VendorExtensionType.NONE
        return when (state.mode) {
            CameraMode.PORTRAIT -> if (lens.availableExtensions.contains(VendorExtensionType.BOKEH)) {
                VendorExtensionType.BOKEH
            } else VendorExtensionType.FACE_RETOUCH
            CameraMode.HDR -> VendorExtensionType.HDR
            CameraMode.NIGHT -> VendorExtensionType.NIGHT
            else -> VendorExtensionType.NONE
        }
    }

    fun selectLens(lens: LensProfile) {
        if (_uiState.value.isRecording) return
        val newZoom = lens.virtualZoomRatio.coerceIn(1f, lens.maxDigitalZoom)
        _uiState.update { state ->
            val clampedIso = state.pro.isoValue.coerceIn(lens.isoRange.lower, lens.isoRange.upper)
            val clampedExp = state.pro.shutterNs.coerceIn(lens.exposureTimeRangeNs.lower, lens.exposureTimeRangeNs.upper)
            val clampedEv = state.pro.evStep.coerceIn(lens.aeCompRange.lower, lens.aeCompRange.upper)
            val useExt = shouldUseVendorExtension(state.mode, lens, state.settings)
            state.copy(
                activeLens = lens,
                zoomRatio = newZoom,
                useVendorExtensionActive = useExt,
                pro = state.pro.copy(
                    isoValue = clampedIso,
                    shutterNs = clampedExp,
                    evStep = clampedEv,
                    focusDistance = if (lens.supportsAutofocus) {
                        state.pro.focusDistance.coerceIn(0f, lens.minFocusDistance)
                    } else 0f
                )
            )
        }
        if (isVideoMode(_uiState.value.mode) && lens.role == LensRole.ULTRAWIDE && _uiState.value.videoConfig.uwLowNoiseMode) {
            showToast("UW Low-Noise active (HQ NR + 30p shutter budget)")
        } else if (!lens.supportsRaw && (
                _uiState.value.settings.captureFormat == CaptureFormat.RAW ||
                    _uiState.value.settings.captureFormat == CaptureFormat.RAW_PLUS_JPG
                ) && _uiState.value.mode != CameraMode.WEBCAM
        ) {
            showToast("${lens.role.shortLabel}: JPG only (Samsung locks RAW on this lens)")
        }
        pushEngineState()
        if (_uiState.value.mode == CameraMode.WEBCAM) {
            webcamServer.broadcastStateJson(buildRemoteStateJson(includeCapabilities = false))
        }
    }

    fun flipFrontBack() {
        val state = _uiState.value
        if (state.isRecording) return
        val current = state.activeLens ?: return
        val target = if (current.isBackFacing) {
            state.lenses.firstOrNull { it.role == LensRole.FRONT }
                ?: state.lenses.firstOrNull { !it.isBackFacing }
        } else {
            state.lenses.firstOrNull { it.role == LensRole.MAIN }
                ?: state.lenses.firstOrNull { it.isBackFacing }
        }
        target?.let { selectLens(it) }
    }

    fun selectMode(mode: CameraMode) {
        if (_uiState.value.isRecording) return
        val prevMode = _uiState.value.mode
        _uiState.update { state ->
            var targetLens = state.activeLens
            if (mode == CameraMode.MACRO) {
                targetLens = state.lenses.firstOrNull { it.role == LensRole.MACRO } ?: targetLens
                if (targetLens?.role != LensRole.MACRO) {
                    showToast("No dedicated Macro ID exposed — focusing close on 1x")
                }
            }
            val useExt = shouldUseVendorExtension(mode, targetLens, state.settings)
            val defaultDial = if (mode == CameraMode.PRO) ProDialTab.SHUTTER else null
            state.copy(
                mode = mode,
                activeLens = targetLens,
                useVendorExtensionActive = useExt,
                zoomRatio = targetLens?.virtualZoomRatio ?: 1f,
                activeProDial = defaultDial,
                showFnMenu = false
            )
        }
        if (mode == CameraMode.WEBCAM && prevMode != CameraMode.WEBCAM) {
            webcamServer.start(_uiState.value.webcamConfig)
            showToast("USB CAM server started — open A36 Studio on PC")
        } else if (mode != CameraMode.WEBCAM && prevMode == CameraMode.WEBCAM) {
            webcamServer.stop()
        }
        pushEngineState()
    }

    fun updateWebcamConfig(rebuildEncoder: Boolean = false, transform: (WebcamConfig) -> WebcamConfig) {
        _uiState.update { state ->
            val updated = transform(state.webcamConfig)
            webcamServer.updateConfig(updated)
            state.copy(webcamConfig = updated)
        }
        if (rebuildEncoder && _uiState.value.mode == CameraMode.WEBCAM) {
            camera2Engine.forceRebuildSession()
        }
        webcamServer.broadcastStateJson(buildRemoteStateJson(includeCapabilities = false))
    }

    fun updateSettings(transform: (CameraSettings) -> CameraSettings) {
        _uiState.update { state ->
            val updated = transform(state.settings)
            prefs.saveSettings(updated)
            val useExt = shouldUseVendorExtension(state.mode, state.activeLens, updated)
            state.copy(settings = updated, useVendorExtensionActive = useExt)
        }
        pushEngineState()
    }

    fun updatePro(transform: (ProManualState) -> ProManualState) {
        _uiState.update { state -> state.copy(pro = transform(state.pro)) }
        pushEngineState()
    }

    fun updateVideoConfig(transform: (VideoConfig) -> VideoConfig) {
        _uiState.update { state ->
            val updated = transform(state.videoConfig)
            prefs.saveVideoConfig(updated)
            state.copy(videoConfig = updated)
        }
        pushEngineState()
    }

    fun setZoom(ratio: Float) {
        val lens = _uiState.value.activeLens ?: return
        val clamped = ratio.coerceIn(1f, lens.maxDigitalZoom)
        _uiState.update { it.copy(zoomRatio = clamped) }
        if (_uiState.value.useVendorExtensionActive) {
            extensionEngine.setZoomRatio(clamped)
        } else {
            camera2Engine.setZoom(clamped)
        }
    }

    fun toggleProDial(tab: ProDialTab) {
        _uiState.update { state ->
            state.copy(
                activeProDial = if (state.activeProDial == tab) null else tab,
                showFnMenu = false
            )
        }
    }

    fun toggleFnMenu() {
        _uiState.update { it.copy(showFnMenu = !it.showFnMenu, activeProDial = null) }
    }

    fun closeFnMenu() {
        _uiState.update { it.copy(showFnMenu = false) }
    }

    fun cycleDispMode() {
        updateSettings { s ->
            val vals = DispOverlayMode.entries
            s.copy(dispMode = vals[(vals.indexOf(s.dispMode) + 1) % vals.size])
        }
        showToast("DISP: ${_uiState.value.settings.dispMode.label}")
    }

    fun toggleOpenGate() {
        val lens = _uiState.value.activeLens
        val next = !_uiState.value.videoConfig.enableOpenGate
        updateVideoConfig { v ->
            v.copy(
                enableOpenGate = next,
                resolution = if (next) VideoResolution.OPEN_GATE_4_3 else VideoResolution.UHD_4K,
                slowMoProfile = null
            )
        }
        val sizeStr = lens?.let {
            if (next) "${CameraCapabilitiesProbe.chooseBestOpenGateSize(it).width}×${CameraCapabilitiesProbe.chooseBestOpenGateSize(it).height}"
            else "16:9"
        } ?: ""
        showToast(if (next) "OPEN GATE 4:3 ON ($sizeStr)" else "Open Gate OFF (16:9)")
    }

    fun cycleNoiseReduction() {
        updateSettings { s ->
            val vals = NoiseReductionPreset.entries
            s.copy(noiseReduction = vals[(vals.indexOf(s.noiseReduction) + 1) % vals.size])
        }
        val nr = _uiState.value.settings.noiseReduction
        showToast("Noise Fix: ${nr.label} (${nr.shortCode})")
    }

    fun cycleBlurFix() {
        updateSettings { s ->
            val vals = BlurFixMode.entries
            s.copy(blurFix = vals[(vals.indexOf(s.blurFix) + 1) % vals.size])
        }
        val bf = _uiState.value.settings.blurFix
        showToast("Blur Fix: ${bf.label} (${bf.shortCode})")
    }

    fun cycleCreativeLook() {
        updateSettings { s ->
            val vals = CreativeLook.entries
            s.copy(creativeLook = vals[(vals.indexOf(s.creativeLook) + 1) % vals.size])
        }
        val lk = _uiState.value.settings.creativeLook
        showToast("Look: ${lk.code} · ${lk.label}")
    }

    fun cycleFocusMode() {
        updatePro { p ->
            val next = when (p.focusMode) {
                FocusModeSetting.AFC -> FocusModeSetting.AFS
                FocusModeSetting.AFS -> FocusModeSetting.MF
                FocusModeSetting.MF -> FocusModeSetting.AFC
            }
            p.copy(focusMode = next)
        }
        showToast("Focus: ${_uiState.value.pro.focusMode.label}")
    }

    fun cycleOpenGateGuide() {
        updateVideoConfig { v ->
            val vals = FrameGuideOption.entries
            v.copy(openGateGuide = vals[(vals.indexOf(v.openGateGuide) + 1) % vals.size])
        }
        showToast("Guide: ${_uiState.value.videoConfig.openGateGuide.label}")
    }

    fun onTapToFocus(normX: Float, normY: Float) {
        _uiState.update { it.copy(focusRingPos = normX to normY, showFnMenu = false) }
        camera2Engine.triggerTapToFocus(normX, normY)
        focusRingJob?.cancel()
        focusRingJob = viewModelScope.launch {
            delay(1800L)
            _uiState.update { it.copy(focusRingPos = null) }
        }
    }

    fun cycleFlash() {
        updateSettings { s ->
            val next = when (s.flashMode) {
                FlashMode.OFF -> FlashMode.AUTO
                FlashMode.AUTO -> FlashMode.ON
                FlashMode.ON -> FlashMode.TORCH
                FlashMode.TORCH -> FlashMode.OFF
            }
            s.copy(flashMode = next)
        }
        if (_uiState.value.useVendorExtensionActive) {
            extensionEngine.setTorch(_uiState.value.settings.flashMode == FlashMode.TORCH)
        }
    }

    fun cycleTimer() {
        updateSettings { s ->
            val next = when (s.timerSeconds) {
                0 -> 3
                3 -> 10
                else -> 0
            }
            s.copy(timerSeconds = next)
        }
    }

    fun cycleAspectRatio() {
        updateSettings { s ->
            val vals = AspectRatioOption.entries
            s.copy(aspectRatio = vals[(vals.indexOf(s.aspectRatio) + 1) % vals.size])
        }
    }

    fun cycleFormat() {
        updateSettings { s ->
            val lens = _uiState.value.activeLens
            val options = mutableListOf(CaptureFormat.JPG)
            if (lens?.supportsHeic == true) options.add(CaptureFormat.HEIC)
            if (lens?.supportsRaw == true) {
                options.add(CaptureFormat.RAW)
                options.add(CaptureFormat.RAW_PLUS_JPG)
            }
            val idx = options.indexOf(s.captureFormat).let { if (it < 0) 0 else it }
            s.copy(captureFormat = options[(idx + 1) % options.size])
        }
        showToast("Format: ${_uiState.value.settings.captureFormat.label}")
    }

    fun onShutterPressed() {
        val state = _uiState.value
        if (state.isProcessing) return
        _uiState.update { it.copy(showFnMenu = false) }

        if (state.mode == CameraMode.WEBCAM) {
            webcamServer.requestSyncFrame()
            showToast("Sync keyframe sent to PC")
            return
        }

        if (isVideoMode(state.mode)) {
            if (state.isRecording) camera2Engine.stopVideoRecording()
            else camera2Engine.startVideoRecording()
            return
        }

        if (timerJob?.isActive == true) {
            timerJob?.cancel()
            _uiState.update { it.copy(timerCountdown = 0) }
            return
        }

        val delaySec = state.settings.timerSeconds
        if (delaySec > 0) {
            timerJob = viewModelScope.launch {
                for (i in delaySec downTo 1) {
                    _uiState.update { it.copy(timerCountdown = i) }
                    delay(1000L)
                }
                _uiState.update { it.copy(timerCountdown = 0) }
                executePhotoCapture()
            }
        } else {
            executePhotoCapture()
        }
    }

    private fun executePhotoCapture() {
        _uiState.update { it.copy(shutterFlashTick = it.shutterFlashTick + 1) }
        val state = _uiState.value
        if (state.useVendorExtensionActive) {
            extensionEngine.capturePhoto(state.mode.name)
        } else {
            camera2Engine.capturePhoto()
        }
    }

    fun onSnapshotWhileRecording() {
        if (_uiState.value.isRecording || _uiState.value.mode == CameraMode.WEBCAM) {
            _uiState.update { it.copy(shutterFlashTick = it.shutterFlashTick + 1) }
            camera2Engine.capturePhoto()
        }
    }

    fun togglePauseVideo() = camera2Engine.togglePauseVideo()
    fun updateDeviceOrientation(deg: Int) = camera2Engine.updateDeviceOrientation(deg)
    fun updateLocation(location: Location?) = camera2Engine.updateLocation(location)
    fun setShowSettings(show: Boolean) { _uiState.update { it.copy(showSettingsSheet = show, showFnMenu = false) } }
    fun setShowDiagnostics(show: Boolean) { _uiState.update { it.copy(showDiagnosticsSheet = show, showFnMenu = false) } }
    fun setShowGallery(show: Boolean) {
        _uiState.update { it.copy(showGallerySheet = show, showFnMenu = false) }
        if (show) refreshGallery()
    }

    fun refreshGallery() {
        viewModelScope.launch {
            val items = MediaRepository.loadGalleryItems(getApplication())
            _uiState.update { it.copy(galleryItems = items, latestThumbUri = items.firstOrNull()?.uriString) }
        }
    }

    fun loadExifFor(item: MediaItem) {
        viewModelScope.launch {
            val exif = MediaRepository.readExif(getApplication(), item.uriString)
            _uiState.update { it.copy(selectedExif = exif) }
        }
    }

    fun deleteMedia(item: MediaItem) {
        viewModelScope.launch {
            MediaRepository.deleteUri(getApplication(), item.uriString)
            refreshGallery()
            showToast("Deleted ${item.displayName}")
        }
    }

    private fun handleRemoteCommand(json: JSONObject) {
        val cmd = json.optString("cmd", "")
        when (cmd) {
            "get_state" -> webcamServer.broadcastStateJson(buildRemoteStateJson(includeCapabilities = true))
            "set_lens" -> {
                val id = json.optString("id", "")
                val roleName = json.optString("role", "")
                val match = _uiState.value.lenses.firstOrNull {
                    (roleName.isNotEmpty() && it.role.name == roleName) || (id.isNotEmpty() && it.id == id && !it.isZoomCropVirtual)
                }
                match?.let { selectLens(it) }
            }
            "set_resolution" -> {
                val res = runCatching { VideoResolution.valueOf(json.optString("value")) }.getOrNull() ?: return
                updateVideoConfig {
                    it.copy(
                        resolution = res,
                        enableOpenGate = res == VideoResolution.OPEN_GATE_4_3,
                        fps = if (res == VideoResolution.UHD_4K) 30 else it.fps
                    )
                }
            }
            "set_open_gate" -> {
                val enabled = json.optBoolean("enabled", false)
                updateVideoConfig {
                    it.copy(
                        enableOpenGate = enabled,
                        resolution = if (enabled) VideoResolution.OPEN_GATE_4_3 else VideoResolution.UHD_4K
                    )
                }
            }
            "set_fps" -> {
                val fps = json.optInt("value", 30).coerceIn(24, 60)
                updateVideoConfig { it.copy(fps = fps) }
            }
            "set_bitrate" -> {
                val mbps = json.optInt("mbps", 25).coerceIn(4, 100)
                updateWebcamConfig(rebuildEncoder = true) { it.copy(bitrateMbps = mbps) }
            }
            "set_codec" -> {
                val codec = if (json.optString("value").equals("HEVC", true)) WebcamCodec.HEVC else WebcamCodec.H264
                updateWebcamConfig(rebuildEncoder = true) { it.copy(codec = codec) }
            }
            "set_iso" -> {
                val auto = json.optBoolean("auto", true)
                val iso = json.optInt("value", _uiState.value.pro.isoValue)
                updatePro { it.copy(isoAuto = auto, isoValue = iso) }
            }
            "set_shutter" -> {
                val auto = json.optBoolean("auto", true)
                val ns = json.optLong("ns", _uiState.value.pro.shutterNs)
                updatePro { it.copy(shutterAuto = auto, shutterNs = ns) }
            }
            "set_ev" -> {
                val step = json.optInt("step", 0)
                updatePro { it.copy(evStep = step) }
            }
            "set_focus_mode" -> {
                val fm = runCatching { FocusModeSetting.valueOf(json.optString("value")) }.getOrNull() ?: return
                updatePro { it.copy(focusMode = fm) }
            }
            "set_focus_distance" -> {
                val d = json.optDouble("value", 0.0).toFloat()
                updatePro { it.copy(focusMode = FocusModeSetting.MF, focusDistance = d) }
            }
            "tap_focus" -> {
                val x = json.optDouble("x", 0.5).toFloat()
                val y = json.optDouble("y", 0.5).toFloat()
                onTapToFocus(x, y)
            }
            "set_wb" -> {
                val preset = runCatching { WhiteBalancePreset.valueOf(json.optString("preset")) }.getOrNull() ?: WhiteBalancePreset.AUTO
                val kelvin = json.optInt("kelvin", 5500).coerceIn(2200, 9500)
                updatePro { it.copy(wbPreset = preset, wbKelvin = kelvin) }
            }
            "set_lock" -> {
                val locked = json.optBoolean("locked", false)
                updatePro { it.copy(aeAfLocked = locked) }
            }
            "set_nr" -> {
                val nr = runCatching { NoiseReductionPreset.valueOf(json.optString("value")) }.getOrNull() ?: return
                updateSettings { it.copy(noiseReduction = nr) }
            }
            "set_uw_low_noise" -> {
                val on = json.optBoolean("enabled", true)
                updateVideoConfig { it.copy(uwLowNoiseMode = on) }
            }
            "set_antibanding" -> {
                val ab = runCatching { AntiBandingMode.valueOf(json.optString("value")) }.getOrNull() ?: return
                updateSettings { it.copy(antiBanding = ab) }
            }
            "set_look" -> {
                val look = runCatching { CreativeLook.valueOf(json.optString("value")) }.getOrNull() ?: return
                updateSettings { it.copy(creativeLook = look) }
            }
            "set_flash" -> {
                val torch = json.optBoolean("torch", false)
                updateSettings { it.copy(flashMode = if (torch) FlashMode.TORCH else FlashMode.OFF) }
            }
            "set_zoom" -> {
                setZoom(json.optDouble("ratio", 1.0).toFloat())
            }
            "set_ois" -> {
                updateVideoConfig { it.copy(enableOis = json.optBoolean("enabled", true)) }
            }
            "set_eis" -> {
                updateVideoConfig { it.copy(enableEis = json.optBoolean("enabled", true)) }
            }
            "set_audio" -> {
                updateWebcamConfig(rebuildEncoder = false) { it.copy(enableAudio = json.optBoolean("enabled", true)) }
            }
            "set_dim" -> {
                updateWebcamConfig(rebuildEncoder = false) { it.copy(screenDimSaver = json.optBoolean("enabled", false)) }
            }
            "request_keyframe" -> webcamServer.requestSyncFrame()
        }
        webcamServer.broadcastStateJson(buildRemoteStateJson(includeCapabilities = false))
    }

    private fun buildRemoteStateJson(includeCapabilities: Boolean): JSONObject {
        val s = _uiState.value
        val lens = s.activeLens
        return JSONObject().apply {
            put("type", if (includeCapabilities) "hello" else "state")
            put("model", s.diagnostics?.model ?: "Galaxy A36")
            put("activeLensId", lens?.id ?: "0")
            put("activeLensRole", lens?.role?.name ?: "MAIN")
            put("resolution", s.videoConfig.resolution.name)
            put("openGate", s.videoConfig.enableOpenGate)
            put("fps", s.videoConfig.fps)
            put("codec", s.webcamConfig.codec.name)
            put("bitrateMbps", s.webcamConfig.bitrateMbps)
            put("enableAudio", s.webcamConfig.enableAudio)
            put("dimSaver", s.webcamConfig.screenDimSaver)
            put("zoom", s.zoomRatio.toDouble())
            put("isoAuto", s.pro.isoAuto)
            put("isoValue", s.pro.isoValue)
            put("liveIso", s.telemetry.iso)
            put("shutterAuto", s.pro.shutterAuto)
            put("shutterNs", s.pro.shutterNs)
            put("liveShutterNs", s.telemetry.exposureTimeNs)
            put("evStep", s.pro.evStep)
            put("focusMode", s.pro.focusMode.name)
            put("focusDistance", s.pro.focusDistance.toDouble())
            put("wbPreset", s.pro.wbPreset.name)
            put("wbKelvin", s.pro.wbKelvin)
            put("aeAfLocked", s.pro.aeAfLocked)
            put("nr", s.settings.noiseReduction.name)
            put("uwLowNoise", s.videoConfig.uwLowNoiseMode)
            put("antiBanding", s.settings.antiBanding.name)
            put("look", s.settings.creativeLook.name)
            put("ois", s.videoConfig.enableOis)
            put("eis", s.videoConfig.enableEis)
            put("torch", s.settings.flashMode == FlashMode.TORCH)
            put("streamLabel", s.webcamStatus.activeStreamLabel)
            put("encodedKbps", s.webcamStatus.encodedKbps)
            put("isNoiseAlert", s.telemetry.isNoiseAlert)
            put("isBlurRisk", s.telemetry.isBlurRisk)

            if (includeCapabilities) {
                val lensArr = JSONArray()
                s.lenses.forEach { l ->
                    lensArr.put(JSONObject().apply {
                        put("id", l.id)
                        put("role", l.role.name)
                        put("label", "${l.role.focalBadge} · ${l.role.friendlyName}")
                        put("aperture", l.aperture.toDouble())
                        put("minIso", l.isoRange.lower)
                        put("maxIso", l.isoRange.upper)
                        put("minExpNs", l.exposureTimeRangeNs.lower)
                        put("maxExpNs", l.exposureTimeRangeNs.upper)
                        put("minEv", l.aeCompRange.lower)
                        put("maxEv", l.aeCompRange.upper)
                        put("evStep", l.aeCompStep.toDouble())
                        put("minFocusDist", l.minFocusDistance.toDouble())
                        put("maxZoom", l.maxDigitalZoom.toDouble())
                        put("supportsManual", l.supportsManualSensor)
                        put("supportsOis", l.supportsOis)
                        put("supportsEis", l.supportsEis)
                        put("supportsAf", l.supportsAutofocus)
                        put("supportsFlash", l.supportsFlash)
                        put("openGateLabel", l.openGateLabel)
                    })
                }
                put("lenses", lensArr)
            }
        }
    }

    private fun handleVideoState(recording: Boolean, paused: Boolean, startMs: Long, isHdr10: Boolean) {
        recordingStartMs = startMs
        _uiState.update {
            it.copy(
                isRecording = recording,
                isRecordingPaused = paused,
                isActiveVideoHdr10 = isHdr10,
                recordingElapsedMs = if (recording) System.currentTimeMillis() - startMs else 0L
            )
        }
        recordingTickJob?.cancel()
        if (recording && !paused) {
            recordingTickJob = viewModelScope.launch {
                while (true) {
                    delay(250L)
                    _uiState.update {
                        if (it.isRecording && !it.isRecordingPaused) {
                            it.copy(recordingElapsedMs = System.currentTimeMillis() - recordingStartMs)
                        } else it
                    }
                }
            }
        }
    }

    private fun onSavedMedia(uri: Uri) {
        _uiState.update { it.copy(latestThumbUri = uri.toString()) }
        refreshGallery()
    }

    private fun pushEngineState() {
        val state = _uiState.value
        val lens = state.activeLens ?: return
        if (!state.useVendorExtensionActive) {
            camera2Engine.configureAndOpen(lens, state.mode, state.settings, state.pro, state.videoConfig)
            camera2Engine.updateLiveControls(state.settings, state.pro, state.videoConfig, state.zoomRatio)
        }
    }

    fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(statusToast = message) }
        toastJob = viewModelScope.launch {
            delay(2400L)
            _uiState.update { it.copy(statusToast = null) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        webcamServer.stop()
        levelMonitor.stop()
        camera2Engine.stopThreads()
        extensionEngine.unbind()
    }

    fun activeCameraXFacing(): Int =
        if (_uiState.value.activeLens?.isBackFacing == false) CameraSelector.LENS_FACING_FRONT
        else CameraSelector.LENS_FACING_BACK
}
