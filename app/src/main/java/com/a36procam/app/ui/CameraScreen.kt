package com.a36procam.app.ui

import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.ViewGroup
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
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

    // Shutter visual flash animation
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

    // Seamlessly switch between ProCamera2Engine and CameraX Vendor Extensions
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .systemBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Control Bar
            TopControlBar(
                mode = state.mode,
                lens = state.activeLens,
                settings = state.settings,
                videoConfig = state.videoConfig,
                isRecording = state.isRecording,
                isHdr10Active = state.isActiveVideoHdr10,
                recordingElapsedMs = state.recordingElapsedMs,
                onCycleFlash = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.cycleFlash()
                },
                onCycleTimer = viewModel::cycleTimer,
                onCycleAspect = viewModel::cycleAspectRatio,
                onCycleFormat = viewModel::cycleFormat,
                onToggle50Mp = {
                    val next = !state.settings.useFull50Mp
                    viewModel.updateSettings { it.copy(useFull50Mp = next) }
                    viewModel.showToast(if (next) "50MP full-res enabled (Main)" else "12.5MP quad-binned enabled")
                },
                onCycleVideoRes = {
                    val vals = VideoResolution.entries
                    val next = vals[(vals.indexOf(state.videoConfig.resolution) + 1) % vals.size]
                    viewModel.updateVideoConfig {
                        it.copy(
                            resolution = next,
                            slowMoProfile = null,
                            fps = if (next == VideoResolution.UHD_4K) 30 else it.fps
                        )
                    }
                    viewModel.showToast("Video: ${next.label}")
                },
                onCycleVideoFps = {
                    val nextFps = if (state.videoConfig.resolution == VideoResolution.UHD_4K) {
                        30 // Galaxy A36 caps 4K at 30fps on hardware
                    } else if (state.videoConfig.fps == 30) 60 else 30
                    if (state.videoConfig.resolution == VideoResolution.UHD_4K) {
                        viewModel.showToast("Galaxy A36 4K max is 30fps (use 1080p for 60fps)")
                    }
                    viewModel.updateVideoConfig { it.copy(fps = nextFps, slowMoProfile = null) }
                },
                onToggleHdr10 = {
                    val supports = state.activeLens?.supportsHlg10 == true
                    if (!supports) {
                        viewModel.showToast("HLG10 HDR not exposed on this lens")
                    } else {
                        val next = !state.videoConfig.enableHdr10Hlg
                        viewModel.updateVideoConfig { it.copy(enableHdr10Hlg = next) }
                        viewModel.showToast(if (next) "10-bit HLG HDR enabled" else "8-bit video")
                    }
                },
                onOpenDiagnostics = { viewModel.setShowDiagnostics(true) },
                onOpenSettings = { viewModel.setShowSettings(true) }
            )

            // Viewfinder Area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 4.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF060709))
                    .pointerInput(state.activeLens?.id) {
                        detectTransformGestures { _, _, zoom, _ ->
                            if (zoom != 1f) {
                                viewModel.setZoom(state.zoomRatio * zoom)
                            }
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
                                    override fun onSurfaceTextureAvailable(
                                        surface: SurfaceTexture,
                                        width: Int,
                                        height: Int
                                    ) {
                                        viewModel.camera2Engine.attachTextureView(this@apply)
                                        val lens = viewModel.uiState.value.activeLens ?: return
                                        viewModel.camera2Engine.configureAndOpen(
                                            lens = lens,
                                            mode = viewModel.uiState.value.mode,
                                            settings = viewModel.uiState.value.settings,
                                            pro = viewModel.uiState.value.pro,
                                            videoConfig = viewModel.uiState.value.videoConfig
                                        )
                                    }

                                    override fun onSurfaceTextureSizeChanged(
                                        surface: SurfaceTexture,
                                        width: Int,
                                        height: Int
                                    ) {
                                        val lens = viewModel.uiState.value.activeLens ?: return
                                        viewModel.camera2Engine.configureAndOpen(
                                            lens = lens,
                                            mode = viewModel.uiState.value.mode,
                                            settings = viewModel.uiState.value.settings,
                                            pro = viewModel.uiState.value.pro,
                                            videoConfig = viewModel.uiState.value.videoConfig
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
                        update = { tv ->
                            viewModel.camera2Engine.attachTextureView(tv)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Focus Peaking & Zebra Overlay
                if (!state.useVendorExtensionActive &&
                    (state.settings.showFocusPeaking || state.settings.showZebra)
                ) {
                    AnalysisOverlayImage(bitmap = state.overlayBitmap)
                }

                // Composition Grid
                CompositionGridOverlay(gridMode = state.settings.gridMode)

                // Virtual Horizon Level
                if (state.settings.showLevel) {
                    VirtualHorizonOverlay(
                        rollDeg = state.telemetry.levelRollDeg,
                        isAligned = state.telemetry.isLevelAligned
                    )
                }

                // Focus Reticle
                state.focusRingPos?.let { (nx, ny) ->
                    FocusReticleOverlay(
                        normX = nx,
                        normY = ny,
                        isLocked = state.pro.aeAfLocked
                    )
                }

                // Shutter flash pulse
                if (flashAlpha > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .alpha(flashAlpha)
                            .background(Color.White)
                    )
                }

                // Top-left Live Histogram & Top-right Telemetry / Vendor badge
                if (!state.useVendorExtensionActive && state.settings.showHistogram) {
                    LiveHistogramBadge(
                        telemetry = state.telemetry,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (state.useVendorExtensionActive) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(HdrCyan.copy(alpha = 0.25f))
                                .border(0.6.dp, HdrCyan, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "SAMSUNG ${viewModel.currentVendorExtensionType().label.uppercase()}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = HdrCyan
                            )
                        }
                    } else {
                        TelemetryChipBar(
                            iso = state.telemetry.iso,
                            exposureNs = state.telemetry.exposureTimeNs,
                            rollDeg = state.telemetry.levelRollDeg,
                            is50MpActive = state.settings.useFull50Mp &&
                                state.activeLens?.supportsFullHighRes == true &&
                                state.mode != CameraMode.VIDEO,
                            isRawActive = state.activeLens?.supportsRaw == true &&
                                (state.settings.captureFormat == CaptureFormat.RAW ||
                                    state.settings.captureFormat == CaptureFormat.RAW_PLUS_JPG) &&
                                state.mode != CameraMode.VIDEO
                        )
                    }

                    if (state.isRecording && state.videoConfig.recordAudio) {
                        AudioMeterBar(amplitude = state.audioAmplitude)
                    }
                }

                // Self-timer Countdown
                if (state.timerCountdown > 0) {
                    Text(
                        text = "${state.timerCountdown}",
                        fontSize = 84.sp,
                        fontWeight = FontWeight.Bold,
                        color = CinemaGold,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                // Computational HDR+ / Night stacking overlay
                if (state.isProcessing) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.82f))
                            .border(1.dp, CinemaGold.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            color = CinemaGold,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = state.processingMessage,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = Color.White
                        )
                    }
                }

                // Status toast pill
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.statusToast != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 58.dp)
                ) {
                    Text(
                        text = state.statusToast ?: "",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.78f))
                            .border(0.6.dp, CinemaGold.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }

                // Lens selector floating at bottom of viewfinder
                LensSelectorBar(
                    lenses = state.lenses,
                    activeLens = state.activeLens,
                    zoomRatio = state.zoomRatio,
                    onSelectLens = { lens ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.selectLens(lens)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp)
                )
            }

            Spacer(Modifier.height(6.dp))

            // Pro Manual Controls Drawer (only in PRO mode)
            if (state.mode == CameraMode.PRO && !state.isRecording) {
                ProControlsPanel(
                    lens = state.activeLens,
                    pro = state.pro,
                    activeDial = state.activeProDial,
                    onSelectDial = viewModel::setActiveProDial,
                    onUpdatePro = viewModel::updatePro
                )
                Spacer(Modifier.height(4.dp))
            }

            // Camera Mode Carousel
            ModeCarouselBar(
                activeMode = state.mode,
                isRecording = state.isRecording,
                onSelectMode = { mode ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.selectMode(mode)
                }
            )

            // Bottom Shutter Dock
            ShutterDock(
                mode = state.mode,
                isRecording = state.isRecording,
                isRecordingPaused = state.isRecordingPaused,
                isProcessing = state.isProcessing,
                latestThumbUri = state.latestThumbUri,
                onOpenGallery = { viewModel.setShowGallery(true) },
                onShutterClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.onShutterPressed()
                },
                onFlipCamera = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.flipFrontBack()
                },
                onTogglePauseVideo = viewModel::togglePauseVideo,
                onSnapshotVideo = viewModel::onSnapshotWhileRecording
            )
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
            tint = CinemaGold,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = "A36 ProCam",
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Grant Camera & Microphone access to unlock your Galaxy A36's 50MP IMX882 sensor, RAW DNG, 10-bit HLG video, Ultra Wide, Macro, HDR+ & Night multi-frame engines.",
            fontSize = 13.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onRequestPermissions,
            colors = ButtonDefaults.buttonColors(
                containerColor = CinemaGold,
                contentColor = Color.Black
            ),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(
                text = "Enable Camera Access",
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}
