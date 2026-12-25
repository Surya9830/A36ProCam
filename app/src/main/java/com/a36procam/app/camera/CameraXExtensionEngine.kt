package com.a36procam.app.camera

import android.content.Context
import android.net.Uri
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.concurrent.futures.await
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.a36procam.app.data.MediaRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

/**
 * Integrates Samsung vendor ISP extensions via CameraX ExtensionsManager
 * (BOKEH Portrait, NIGHT Nightography, HDR, FACE_RETOUCH) while releasing cleanly
 * whenever the user switches back to our ProCamera2Engine.
 */
class CameraXExtensionEngine(
    private val context: Context,
    private val onStatusMessage: (String) -> Unit,
    private val onMediaSaved: (Uri, Boolean) -> Unit
) {

    private var provider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var imageCapture: ImageCapture? = null
    private var camera: Camera? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun bindExtension(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        lensFacing: Int,
        extensionType: VendorExtensionType,
        jpegQuality: Int
    ): Boolean {
        return try {
            val prov = provider ?: ProcessCameraProvider.getInstance(context).await().also { provider = it }
            val extMgr = extensionsManager ?: ExtensionsManager.getInstanceAsync(context, prov).await().also { extensionsManager = it }

            prov.unbindAll()

            val baseSelector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
            val modeInt = when (extensionType) {
                VendorExtensionType.BOKEH -> ExtensionMode.BOKEH
                VendorExtensionType.NIGHT -> ExtensionMode.NIGHT
                VendorExtensionType.HDR -> ExtensionMode.HDR
                VendorExtensionType.FACE_RETOUCH -> ExtensionMode.FACE_RETOUCH
                VendorExtensionType.AUTO -> ExtensionMode.AUTO
                VendorExtensionType.NONE -> ExtensionMode.NONE
            }

            val selector = if (modeInt != ExtensionMode.NONE && extMgr.isExtensionAvailable(baseSelector, modeInt)) {
                extMgr.getExtensionEnabledCameraSelector(baseSelector, modeInt)
            } else {
                onStatusMessage("${extensionType.label} unavailable on this lens — using standard ISP")
                baseSelector
            }

            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

            imageCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .setJpegQuality(jpegQuality.coerceIn(75, 100))
                .setTargetRotation(previewView.display?.rotation ?: Surface.ROTATION_0)
                .build()

            camera = prov.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
            true
        } catch (e: Exception) {
            onStatusMessage("Vendor extension bind error: ${e.localizedMessage}")
            false
        }
    }

    fun setZoomRatio(zoom: Float) {
        camera?.cameraControl?.setZoomRatio(zoom.coerceAtLeast(1f))
    }

    fun setTorch(enabled: Boolean) {
        camera?.cameraControl?.enableTorch(enabled)
    }

    fun capturePhoto(tag: String) {
        val cap = imageCapture ?: return
        val out = ByteArrayOutputStream()
        val outputOptions = ImageCapture.OutputFileOptions.Builder(out).build()
        cap.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    val bytes = out.toByteArray()
                    scope.launch {
                        val uri = MediaRepository.saveImageBytes(
                            context = context,
                            bytes = bytes,
                            extension = "jpg",
                            mimeType = "image/jpeg",
                            prefix = "A36_$tag",
                            extraTag = "A36 ProCam Samsung Vendor $tag"
                        )
                        if (uri != null) {
                            onMediaSaved(uri, false)
                            onStatusMessage("$tag photo saved!")
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onStatusMessage("Capture failed: ${exception.localizedMessage}")
                }
            }
        )
    }

    fun unbind() {
        try {
            provider?.unbindAll()
            camera = null
            imageCapture = null
        } catch (_: Exception) {
        }
    }
}
