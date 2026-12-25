package com.a36procam.app.ui

import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.ViewGroup
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.a36procam.app.camera.*
import com.a36procam.app.ui.components.*
import com.a36procam.app.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun CameraScreen(
    viewModel: CameraViewModel,
    onRequestPermissions: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    var flashVisible by remember { mutableStateOf(false) }
    LaunchedEffect(state.shutterFlashTick) {
        if (state.shutterFlashTick > 0) {
            flashVisible = true
            delay(85L)
            flashVisible = false
        }
    }
    val flashAlpha by animateFloatAsState(
        targetValue = if (flashVisible) 0.55f else 0f,
        animationSpec = tween(durationMillis = 80),
        label = "shutterFlash"
    )

    val previewViewHolder = remember { mutableStateOf<PreviewView?>(null) }
    LaunchedEffect(
        state.useVendorExtensionActive,
        state.activeLens?.id,
        state.mode,
        state.hasCameraPermission,
        previewViewHolder.value
    ) {
        if (!state.hasCameraPermission) return@LaunchedEffect
        val lens = state.activeLens ?: return@LaunchedEffect
        if (state.useVendorExtensionActive) {
            viewModel.camera2Engine.closeCamera()
            val pv = previewViewHolder.value ?: return@LaunchedEffect
            viewModel.extensionEngine.bindExtension(
                lifecycleOwner = lifecycleOwner,
                previewView = pv,
                lensFacing = viewModel.activeCameraXFacing(),
                extensionType = viewModel.currentVendorExtensionType(),
                jpegQuality = state.settings.jpegQuality
            )
        } else {
            viewModel.extensionEngine.unbind()
            viewModel.camera2Engine.configureAndOpen(
                lens = lens,
                mode = state.mode,
                settings = state.settings,
                pro = state.pro,
                videoConfig = state.videoConfig
            )
        }
    }

    if (!state.hasCameraPermission) {
        PermissionGate(onRequestPermissions = onRequestPermissions)
        return
    }

    val isVideo = state.mode == CameraMode.VIDEO || state.mode == CameraMode.SLOW_QUICK || state.mode == CameraMode.WEBCAM
    val openGateActive = isVideo && (state.videoConfig.enableOpenGate || state.videoConfig.resolution == VideoResolution.OPEN_GATE_4_3)
    val uwLowNoiseActive = isVideo &&
        state.videoConfig.uwLowNoiseMode &&
        (state.activeLens?.role == LensRole.ULTRAWIDE || state.activeLens?.role == LensRole.MACRO)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .systemBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. Authentic Sony Top EVF Status Strip
            TopControlBar(
                mode = state.mode,
                lens = state.activeLens,
                settings = state.settings,
                videoConfig = state.videoConfig,
                telemetry = state.telemetry,
                isRecording = state.isRecording,
                isHdr10Active = state.isActiveVideoHdr10,
                recordingElapsedMs = state.recordingElapsedMs,
                onToggleOpenGate = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.toggleOpenGate()
                },
                onCycleNr = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.cycleNoiseReduction()
                },
                onCycleVideoRes = {
                    val vals = listOf(VideoResolution.UHD_4K, VideoResolution.FHD_1080P, VideoResolution.HD_720P, VideoResolution.OPEN_GATE_4_3)
                    val next = vals[(vals.indexOf(state.videoConfig.resolution) + 1) % vals.size]
                    viewModel.updateVideoConfig {
                        it.copy(
                            resolution = next,
                            enableOpenGate = next == VideoResolution.OPEN_GATE_4_3,
                            slowMoProfile = null,
                            fps = if (next == VideoResolution.UHD_4K) 30 else it.fps
                        )
                    }
                    viewModel.showToast("Movie: ${next.sonyCode}")
                },
                onCycleVideoFps = {
                    val isUwProtected = state.videoConfig.uwLowNoiseMode &&
                        (state.activeLens?.role == LensRole.ULTRAWIDE || state.activeLens?.role == LensRole.MACRO)
                    val nextFps = when {
                        state.videoConfig.resolution == VideoResolution.UHD_4K -> 30
                        isUwProtected -> 30
                        state.videoConfig.fps == 24 -> 30
                        state.videoConfig.fps == 30 -> 60
                        else -> 24
                    }
                    if (isUwProtected) {
                        viewModel.showToast("UW Low-Noise caps at 30p (disable in Fn for 60p)")
                    } else if (state.videoConfig.resolution == VideoResolution.UHD_4K) {
                        viewModel.showToast("A36 4K max is 30p (use 1080p for 60p)")
                    }
                    viewModel.updateVideoConfig { it.copy(fps = nextFps, slowMoProfile = null) }
                },
                onToggleHdr10 = {
                    val supports = state.activeLens?.supportsHlg10 == true
                    if (!supports) viewModel.showToast("HLG10 unsupported on this lens")
                    else {
                        val next = !state.videoConfig.enableHdr10Hlg
                        viewModel.updateVideoConfig { it.copy(enableHdr10Hlg = next) }
                        viewModel.showToast(if (next) "10-bit HLG HDR ON" else "8-bit HEVC")
                    }
                },
                onCycleDisp = viewModel::cycleDispMode,
                onOpenMenu = { viewModel.setShowSettings(true) }
            )

            // 2. Viewfinder with Sony EVF Frame Marks, Open Gate Guides, Histogram, Peaking/Zebra & Level
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color(0xFF040507))
                    .pointerInput(state.activeLens?.id) {
                        detectTransformGestures { _, _, zoom, _ ->
                            if (zoom != 1f) viewModel.setZoom(state.zoomRatio * zoom)
                        }
                    }
                    .pointerInput(state.activeLens?.id) {
                        detectTapGestures { offset ->
                            if (size.width > 0 && size.height > 0) {
                                viewModel.onTapToFocus(
                                    offset.x / size.width.toFloat(),
                                    offset.y / size.height.toFloat()
                                )
                            }
                        }
                    }
            ) {
                if (state.useVendorExtensionActive) {
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                                previewViewHolder.value = this
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                                        viewModel.camera2Engine.attachTextureView(this@apply)
                                        val lens = viewModel.uiState.value.activeLens ?: return
                                        viewModel.camera2Engine.configureAndOpen(
                                            lens, viewModel.uiState.value.mode,
                                            viewModel.uiState.value.settings,
                                            viewModel.uiState.value.pro,
                                            viewModel.uiState.value.videoConfig
                                        )
                                    }

                                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                                        val lens = viewModel.uiState.value.activeLens ?: return
                                        viewModel.camera2Engine.configureAndOpen(
                                            lens, viewModel.uiState.value.mode,
                                            viewModel.uiState.value.settings,
                                            viewModel.uiState.value.pro,
                                            viewModel.uiState.value.videoConfig
                                        )
                                    }

                                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                        viewModel.camera2Engine.closeCamera()
                                        return true
                                    }

                                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                                }
                            }
                        },
                        update = { tv -> viewModel.camera2Engine.attachTextureView(tv) },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Peaking / Zebra Overlay
                if (!state.useVendorExtensionActive &&
                    (state.settings.showFocusPeaking || state.settings.showZebra)
                ) {
                    AnalysisOverlayImage(bitmap = state.overlayBitmap)
                }

                // Open Gate Crop Frame Guides
                if (openGateActive) {
                    OpenGateGuideOverlay(guide = state.videoConfig.openGateGuide)
                }

                // Composition Grid (hidden in CLEAN DISP mode)
                if (state.settings.dispMode != DispOverlayMode.CLEAN) {
                    CompositionGridOverlay(gridMode = state.settings.gridMode)
                    SonyCornerMarksOverlay()
                }

                // Virtual Horizon Level
                if (state.settings.showLevel && state.settings.dispMode == DispOverlayMode.FULL) {
                    VirtualHorizonOverlay(
                        rollDeg = state.telemetry.levelRollDeg,
                        isAligned = state.telemetry.isLevelAligned
                    )
                }

                // Focus Reticle
                state.focusRingPos?.let { (nx, ny) ->
                    FocusReticleOverlay(normX = nx, normY = ny, isLocked = state.pro.aeAfLocked)
                }

                if (flashAlpha > 0f) {
                    Box(modifier = Modifier.fillMaxSize().alpha(flashAlpha).background(Color.White))
                }

                // Top-left Live RGB Histogram
                if (!state.useVendorExtensionActive &&
                    state.settings.showHistogram &&
                    state.settings.dispMode == DispOverlayMode.FULL
                ) {
                    LiveHistogramBadge(
                        telemetry = state.telemetry,
                        modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                    )
                }

                // Top-right Live Telemetry & Alerts (Open Gate, UW NR, High ISO, Blur Risk, CH1/CH2 Audio)
                Column(
                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (state.useVendorExtensionActive) {
                        Text(
                            text = "SAMSUNG ${viewModel.currentVendorExtensionType().label.uppercase()}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = HdrCyan,
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .border(0.6.dp, HdrCyan, RoundedCornerShape(3.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    } else if (state.settings.dispMode != DispOverlayMode.CLEAN) {
                        TelemetryStatusStack(
                            telemetry = state.telemetry,
                            isVideo = isVideo,
                            openGateActive = openGateActive,
                            openGateGuide = state.videoConfig.openGateGuide,
                            uwLowNoiseActive = uwLowNoiseActive
                        )
                    }
                    if (state.isRecording && state.videoConfig.recordAudio) {
                        AudioMeterBar(amplitude = state.audioAmplitude)
                    }
                }

                // Timer countdown
                if (state.timerCountdown > 0) {
                    Text(
                        text = "${state.timerCountdown}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 82.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = SonyOrange,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                // Computational Merge Banner (HDR+ / Night / Blur Fix Burst)
                if (state.isProcessing) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.88f))
                            .border(1.dp, SonyOrange, RoundedCornerShape(4.dp))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            color = SonyOrange,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = state.processingMessage,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            color = Color.White
                        )
                    }
                }

                // Toast Notification Pill
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.statusToast != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 48.dp)
                ) {
                    Text(
                        text = state.statusToast ?: "",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.Black.copy(alpha = 0.86f))
                            .border(0.7.dp, SonyOrange, RoundedCornerShape(3.dp))
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                // Focal-length prime lens pills (16mm / 25mm / 50mm / MAC)
                LensSelectorBar(
                    lenses = state.lenses,
                    activeLens = state.activeLens,
                    zoomRatio = state.zoomRatio,
                    onSelectLens = { lens ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.selectLens(lens)
                    },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp)
                )
            }

            // 3. USB Tethering Webcam Control Banner (in USB CAM mode)
            if (state.mode == CameraMode.WEBCAM) {
                WebcamControlBanner(
                    config = state.webcamConfig,
                    status = state.webcamStatus,
                    onToggleCodec = {
                        viewModel.updateWebcamConfig(rebuildEncoder = true) { c ->
                            c.copy(codec = if (c.codec == WebcamCodec.H264) WebcamCodec.HEVC else WebcamCodec.H264)
                        }
                    },
                    onCycleBitrate = {
                        val rates = listOf(12, 20, 25, 35, 50, 70)
                        viewModel.updateWebcamConfig(rebuildEncoder = true) { c ->
                            val idx = rates.indexOf(c.bitrateMbps).let { if (it < 0) 2 else it }
                            c.copy(bitrateMbps = rates[(idx + 1) % rates.size])
                        }
                    },
                    onToggleAudio = {
                        viewModel.updateWebcamConfig(rebuildEncoder = false) { c ->
                            c.copy(enableAudio = !c.enableAudio)
                        }
                    },
                    onToggleDimSaver = {
                        viewModel.updateWebcamConfig(rebuildEncoder = false) { c ->
                            c.copy(screenDimSaver = !c.screenDimSaver)
                        }
                    }
                )
                Spacer(Modifier.height(3.dp))
            }

            // 4. Sony Fn (Function) Quick 2×6 Menu (toggled from Fn button)
            if (state.showFnMenu && !state.isRecording) {
                SonyFnMenu(
                    lens = state.activeLens,
                    settings = state.settings,
                    pro = state.pro,
                    videoConfig = state.videoConfig,
                    onToggleOpenGate = viewModel::toggleOpenGate,
                    onCycleGuide = viewModel::cycleOpenGateGuide,
                    onCycleNr = viewModel::cycleNoiseReduction,
                    onCycleBlurFix = viewModel::cycleBlurFix,
                    onCycleLook = viewModel::cycleCreativeLook,
                    onCycleFormat = viewModel::cycleFormat,
                    onCycleFocus = viewModel::cycleFocusMode,
                    onToggleUwLowNoise = {
                        val next = !state.videoConfig.uwLowNoiseMode
                        viewModel.updateVideoConfig { it.copy(uwLowNoiseMode = next) }
                        viewModel.showToast(if (next) "UW Low-Noise Video ON" else "UW Low-Noise OFF")
                    },
                    onToggleHlg10 = {
                        val next = !state.videoConfig.enableHdr10Hlg
                        viewModel.updateVideoConfig { it.copy(enableHdr10Hlg = next) }
                        viewModel.showToast(if (next) "HLG10 HDR ON" else "8-bit HEVC")
                    },
                    onCycleFlash = viewModel::cycleFlash,
                    onCycleTimer = viewModel::cycleTimer,
                    onTogglePeaking = {
                        viewModel.updateSettings { it.copy(showFocusPeaking = !it.showFocusPeaking) }
                    },
                    onToggleZebra = {
                        viewModel.updateSettings { it.copy(showZebra = !it.showZebra) }
                    },
                    onToggle50Mp = {
                        val next = !state.settings.useFull50Mp
                        viewModel.updateSettings { it.copy(useFull50Mp = next) }
                        viewModel.showToast(if (next) "50MP full-res ON" else "12.5MP binned ON")
                    },
                    onClose = viewModel::closeFnMenu
                )
            }

            // 4. Sony Bottom LCD Exposure Strip + Expandable Ruler Wheel
            if (!state.showFnMenu) {
                SonyExposureStripAndDial(
                    lens = state.activeLens,
                    mode = state.mode,
                    pro = state.pro,
                    settings = state.settings,
                    telemetry = state.telemetry,
                    activeDial = state.activeProDial,
                    onToggleDial = { tab ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.toggleProDial(tab)
                    },
                    onUpdatePro = viewModel::updatePro,
                    onSelectLook = { look ->
                        viewModel.updateSettings { it.copy(creativeLook = look) }
                        viewModel.showToast("Look: ${look.code} · ${look.label}")
                    }
                )
            }

            // 5. Sony Mode Dial Strip
            ModeCarouselBar(
                activeMode = state.mode,
                isRecording = state.isRecording,
                onSelectMode = { mode ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.selectMode(mode)
                }
            )

            // 6. Sony Physical Control Deck: PLAY | Fn | Shutter | C1 (Probe) | FLIP
            ShutterDock(
                mode = state.mode,
                isRecording = state.isRecording,
                isRecordingPaused = state.isRecordingPaused,
                isProcessing = state.isProcessing,
                fnOpen = state.showFnMenu,
                latestThumbUri = state.latestThumbUri,
                onOpenGallery = { viewModel.setShowGallery(true) },
                onToggleFn = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.toggleFnMenu()
                },
                onShutterClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.onShutterPressed()
                },
                onOpenProbe = { viewModel.setShowDiagnostics(true) },
                onFlipCamera = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.flipFrontBack()
                },
                onTogglePauseVideo = viewModel::togglePauseVideo,
                onSnapshotVideo = viewModel::onSnapshotWhileRecording
            )
        }

        // OLED Thermal Dim Saver while streaming over USB (tap anywhere to wake)
        if (state.mode == CameraMode.WEBCAM && state.webcamConfig.screenDimSaver) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.96f))
                    .pointerInput(Unit) {
                        detectTapGestures {
                            viewModel.updateWebcamConfig(rebuildEncoder = false) { c ->
                                c.copy(screenDimSaver = false)
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (state.webcamStatus.isVideoClientConnected) "● USB LIVE  ·  OLED SAVER" else "USB STANDBY  ·  OLED SAVER",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.webcamStatus.isVideoClientConnected) HorizonGreen else SonyOrange
                    )
                    Text(
                        text = "Tap screen to wake viewfinder",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = Color(0xFF4B5563)
                    )
                }
            }
        }
    }

    if (state.showSettingsSheet) {
        QuickSettingsSheet(
            lens = state.activeLens,
            settings = state.settings,
            videoConfig = state.videoConfig,
            onUpdateSettings = viewModel::updateSettings,
            onUpdateVideo = viewModel::updateVideoConfig,
            onDismiss = { viewModel.setShowSettings(false) }
        )
    }

    if (state.showDiagnosticsSheet) {
        DiagnosticsSheet(
            diagnostics = state.diagnostics,
            activeLensId = state.activeLens?.id,
            onPickLensDirect = viewModel::selectLens,
            onDismiss = { viewModel.setShowDiagnostics(false) }
        )
    }

    if (state.showGallerySheet) {
        GallerySheet(
            items = state.galleryItems,
            selectedExif = state.selectedExif,
            onRequestExif = viewModel::loadExifFor,
            onDeleteItem = viewModel::deleteMedia,
            onDismiss = { viewModel.setShowGallery(false) }
        )
    }
}

@Composable
private fun PermissionGate(onRequestPermissions: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.CameraAlt,
            contentDescription = null,
            tint = SonyOrange,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = "A36 ProCam  α",
            fontFamily = FontFamily.Monospace,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Sony Alpha-inspired Cinema & Pro Camera built for your Galaxy A36 5G — Open Gate 4:3, Ultra Wide Noise Fix, Blur Fix Burst, Creative Looks, RAW DNG, and 10-bit HLG10 video.",
            fontSize = 13.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onRequestPermissions,
            colors = ButtonDefaults.buttonColors(containerColor = SonyOrange, contentColor = Color.Black),
            shape = RoundedCornerShape(4.dp)
        ) {
            Text(
                text = "ENABLE CAMERA ACCESS",
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}
