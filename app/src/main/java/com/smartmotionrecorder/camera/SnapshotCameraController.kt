package com.smartmotionrecorder.camera

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.smartmotionrecorder.util.SnapshotRepository
import com.smartmotionrecorder.util.SnapshotUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class SnapshotCameraController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner
) {
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var cameraProvider: ProcessCameraProvider? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var bound = false
    private var lastUseBack = true
    private var lastSnapshotMs: Long = 0L

    suspend fun start(useBackCamera: Boolean) {
        if (bound && lastUseBack == useBackCamera) return
        lastUseBack = useBackCamera
        val provider = getCameraProvider()
        withContext(Dispatchers.Main) {
            cameraProvider = provider
            imageAnalysis?.let {
                try {
                    provider.unbind(it)
                } catch (_: Exception) {
                }
            }
            val selector = if (useBackCamera) {
                CameraSelector.DEFAULT_BACK_CAMERA
            } else {
                CameraSelector.DEFAULT_FRONT_CAMERA
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build().also { created ->
                    created.setAnalyzer(analysisExecutor) { image ->
                        analyze(image)
                    }
                }
            imageAnalysis = analysis
            provider.bindToLifecycle(lifecycleOwner, selector, analysis)
            bound = true
        }
    }

    fun stop() {
        val releaseAction = {
            imageAnalysis?.let { analysis ->
                analysis.clearAnalyzer()
                try {
                    cameraProvider?.unbind(analysis)
                } catch (_: Exception) {
                }
            }
            imageAnalysis = null
            bound = false
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            releaseAction()
        } else {
            mainHandler.post(releaseAction)
        }
    }

    private fun analyze(image: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (now - lastSnapshotMs < SNAPSHOT_INTERVAL_MS) return
            val jpeg = SnapshotUtil.imageToJpeg(image, quality = 65) ?: return
            SnapshotRepository.update(jpeg)
            lastSnapshotMs = now
        } finally {
            image.close()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun getCameraProvider(): ProcessCameraProvider =
        suspendCancellableCoroutine { cont ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                try {
                    cont.resume(future.get()) {}
                } catch (ex: Exception) {
                    cont.cancel(ex)
                }
            }, ContextCompat.getMainExecutor(context))
        }

    companion object {
        private const val SNAPSHOT_INTERVAL_MS = 400L
    }
}
