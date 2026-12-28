package com.aiautosolver.camera

import android.content.Context
import android.util.Log
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.aiautosolver.domain.model.FrameAnalysisResult
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Manages CameraX preview and continuous automatic frame analysis.
 * Processes frames off the main thread on a single background executor.
 */
class CameraController(
    private val context: Context,
    private val detector: DocumentStabilityDetector,
    private val isAutoModeEnabled: () -> Boolean,
    private val canCaptureNow: () -> Boolean,
    private val onAnalysisUpdate: (FrameAnalysisResult) -> Unit,
    private val onFrameCaptured: (jpegBytes: ByteArray, dHash: Long) -> Unit,
    private val onCameraError: (String) -> Unit
) {
    private val analyzerExecutor = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var lastFrameTimestampMs = 0L

    fun startCamera(lifecycleOwner: LifecycleOwner, previewView: PreviewView) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                cameraProvider = provider

                val preview = Preview.Builder()
                    .build()
                    .also { it.setSurfaceProvider(previewView.surfaceProvider) }

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 960),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                val imageAnalysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()
                    .also { analysis ->
                        analysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                            processImageProxy(imageProxy)
                        }
                    }

                provider.unbindAll()
                camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to bind CameraX use cases", e)
                onCameraError("Camera error: ${e.localizedMessage ?: "Unable to start camera"}")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun processImageProxy(image: ImageProxy) {
        try {
            if (!isAutoModeEnabled()) {
                return
            }

            // Throttle analysis to ~5 FPS to save battery and CPU
            val now = System.currentTimeMillis()
            if (now - lastFrameTimestampMs < 190L) {
                return
            }
            lastFrameTimestampMs = now

            val yPlane = image.planes[0]
            val yData = FramePreprocessor.copyYPlane(image)
            val result = detector.analyzeFrame(
                luma = yData,
                width = image.width,
                height = image.height,
                rowStride = yPlane.rowStride,
                pixelStride = yPlane.pixelStride,
                timestampMs = now,
                canCaptureNow = canCaptureNow()
            )
            onAnalysisUpdate(result)

            if (result.shouldCapture) {
                val jpegBytes = FramePreprocessor.imageProxyToJpegBytes(image)
                onFrameCaptured(jpegBytes, result.dHash)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Frame processing failed", e)
        } finally {
            image.close()
        }
    }

    fun setZoomRatio(ratio: Float) {
        val activeCamera = camera ?: return
        val zoomState = activeCamera.cameraInfo.zoomState.value ?: return
        val clamped = ratio.coerceIn(zoomState.minZoomRatio, zoomState.maxZoomRatio)
        activeCamera.cameraControl.setZoomRatio(clamped)
    }

    fun focusAt(previewView: PreviewView, x: Float, y: Float) {
        val activeCamera = camera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        activeCamera.cameraControl.startFocusAndMetering(action)
    }

    fun stopCamera() {
        camera = null
        cameraProvider?.unbindAll()
    }

    fun release() {
        stopCamera()
        analyzerExecutor.shutdown()
    }

    companion object {
        private const val TAG = "CameraController"
    }
}
