package com.example.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.example.model.CameraState
import com.example.model.RobocoreError
import com.example.model.VisionCapture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

private const val TAG = "CameraVisionManager"

class CameraVisionManager(private val context: Context) {

    private var cameraProvider: ProcessCameraProvider? = null
    private var imageCapture: ImageCapture? = null

    private val _cameraState = MutableStateFlow(CameraState.CLOSED)
    val cameraState: StateFlow<CameraState> = _cameraState.asStateFlow()

    private val _useFrontCamera = MutableStateFlow(false)
    val useFrontCamera: StateFlow<Boolean> = _useFrontCamera.asStateFlow()

    private val _capturedBitmap = MutableStateFlow<Bitmap?>(null)
    val capturedBitmap: StateFlow<Bitmap?> = _capturedBitmap.asStateFlow()

    private val _lastCaptureInfo = MutableStateFlow<VisionCapture?>(null)
    val lastCaptureInfo: StateFlow<VisionCapture?> = _lastCaptureInfo.asStateFlow()

    fun bindPreview(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        onError: (RobocoreError) -> Unit
    ) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                val selector = if (_useFrontCamera.value &&
                    provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                ) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                imageCapture = capture

                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                _cameraState.value = if (_capturedBitmap.value != null) {
                    CameraState.CAPTURED
                } else {
                    CameraState.ACTIVE_PREVIEW
                }
            } catch (e: Exception) {
                Log.e(TAG, "Camera bind failed", e)
                _cameraState.value = CameraState.ERROR
                onError(RobocoreError.CameraInitFailure(e.localizedMessage ?: "Camera unavailable"))
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun toggleLens(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        onError: (RobocoreError) -> Unit
    ) {
        _useFrontCamera.value = !_useFrontCamera.value
        bindPreview(lifecycleOwner, previewView, onError)
    }

    fun capturePhoto(onCaptured: (Bitmap) -> Unit, onError: (RobocoreError) -> Unit) {
        val capture = imageCapture
        if (capture == null) {
            onError(RobocoreError.CameraInitFailure("Camera preview is not active yet."))
            return
        }
        capture.takePicture(
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val rawBitmap = image.toBitmap()
                        val rotation = image.imageInfo.rotationDegrees
                        val preScaled = downscale(rawBitmap, 1280)
                        if (preScaled !== rawBitmap && !rawBitmap.isRecycled) {
                            rawBitmap.recycle()
                        }
                        val finalBitmap = if (rotation != 0) {
                            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                            val rotated = Bitmap.createBitmap(
                                preScaled, 0, 0, preScaled.width, preScaled.height, matrix, true
                            )
                            if (rotated !== preScaled && !preScaled.isRecycled) {
                                preScaled.recycle()
                            }
                            rotated
                        } else {
                            preScaled
                        }
                        _capturedBitmap.value = finalBitmap
                        _lastCaptureInfo.value = VisionCapture(
                            id = UUID.randomUUID().toString().take(8),
                            width = finalBitmap.width,
                            height = finalBitmap.height,
                            timestampMs = System.currentTimeMillis(),
                            lensFacingLabel = if (_useFrontCamera.value) "Front Camera" else "Rear Camera"
                        )
                        _cameraState.value = CameraState.CAPTURED
                        onCaptured(finalBitmap)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed converting captured image", e)
                        onError(RobocoreError.CameraInitFailure(e.localizedMessage ?: "Image decode failed"))
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e(TAG, "Capture failed", exception)
                    _cameraState.value = CameraState.ERROR
                    onError(RobocoreError.CameraInitFailure(exception.localizedMessage ?: "Capture failed"))
                }
            }
        )
    }

    fun updateAnalysis(text: String) {
        _lastCaptureInfo.value = _lastCaptureInfo.value?.copy(analysisText = text)
    }

    fun clearCapture() {
        _capturedBitmap.value = null
        _lastCaptureInfo.value = null
        if (cameraProvider != null) {
            _cameraState.value = CameraState.ACTIVE_PREVIEW
        }
    }

    fun releaseCamera() {
        try {
            cameraProvider?.unbindAll()
        } catch (_: Exception) {
        }
        imageCapture = null
        _cameraState.value = CameraState.CLOSED
    }

    private fun downscale(bmp: Bitmap, maxDim: Int): Bitmap {
        val w = bmp.width
        val h = bmp.height
        if (w <= maxDim && h <= maxDim) return bmp
        val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(bmp, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
    }
}
