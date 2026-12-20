// 2026-12-20 commoner-choi 수정: 얼굴 등록도 인식과 같은 기준으로 검사하고, 검출 결과를 분석 스레드에서 처리함 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.ui.common

import android.content.Context
import android.graphics.Bitmap
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.cleanchecknative.domain.FaceBox
import com.example.cleanchecknative.domain.FaceIssue
import com.example.cleanchecknative.domain.FaceQuality
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

@Composable
fun CameraView(
    modifier: Modifier = Modifier,
    cameraProvider: ProcessCameraProvider,
    // 분석 스레드에서 불린다. issue가 null(등록할 만한 얼굴)일 때만 face와 bitmap이 있다.
    onFrame: (FaceIssue?, FaceBox?, Bitmap?) -> Unit,
    onCameraReady: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply { scaleX = -1f } }

    LaunchedEffect(cameraProvider) {
        val preview = Preview.Builder()
            .setTargetAspectRatio(AspectRatio.RATIO_16_9)
            .build()
            .also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }

        val imageAnalyzer = ImageAnalysis.Builder()
            .setTargetAspectRatio(AspectRatio.RATIO_16_9)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .build()
            .also {
                val analysisExecutor = Executors.newSingleThreadExecutor()
                it.setAnalyzer(analysisExecutor, FaceAnalyzer(analysisExecutor, onFrame))
            }

        val cameraSelector = CameraSelector.Builder()
            .requireLensFacing(CameraSelector.LENS_FACING_FRONT)
            .build()

        try {
            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(
                lifecycleOwner,
                cameraSelector,
                preview,
                imageAnalyzer
            )
            onCameraReady() // Signal that the camera is ready
        } catch (exc: Exception) {
            // Log error
        }
    }

    AndroidView({ previewView }, modifier = modifier)
}

/**
 * 얼굴 등록용 분석기. 예전에는 카운트다운 뒤 처음 보인 가장 큰 얼굴을 각도·위치와 상관없이 넘겼다.
 * 이제 얼굴 인식 화면과 같은 기준(FaceQuality)으로 검사해 결과를 넘기고, 통과한 프레임만 Bitmap으로 바꾼다.
 * 검출 결과는 메인 스레드가 아니라 분석 스레드(listenerExecutor)에서 처리한다.
 */
private class FaceAnalyzer(
    private val listenerExecutor: Executor,
    private val onFrame: (FaceIssue?, FaceBox?, Bitmap?) -> Unit
) : ImageAnalysis.Analyzer {

    private val detector = FaceDetection.getClient()
    private var isProcessing = false

    @androidx.camera.core.ExperimentalGetImage
    override fun analyze(imageProxy: ImageProxy) {
        if (isProcessing) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage != null) {
            val rotation = imageProxy.imageInfo.rotationDegrees
            val image = InputImage.fromMediaImage(mediaImage, rotation)
            // 얼굴 상자는 회전을 적용한 이미지 좌표다. 화면 폭도 같은 좌표로 잰다.
            val imageWidth = if (rotation % 180 == 0) imageProxy.width else imageProxy.height

            isProcessing = true
            detector.process(image)
                .addOnSuccessListener(listenerExecutor) { faces ->
                    val boxes = faces.map { face ->
                        val box = face.boundingBox
                        FaceBox(box.left, box.top, box.right, box.bottom, face.headEulerAngleY, face.headEulerAngleX)
                    }
                    val issue = FaceQuality.check(boxes, imageWidth)
                    val bitmap = if (issue == null) BitmapUtils.toBitmap(imageProxy) else null
                    onFrame(issue, boxes.singleOrNull(), bitmap)
                }
                .addOnFailureListener(listenerExecutor) {
                    onFrame(FaceIssue.NO_FACE, null, null)
                }
                .addOnCompleteListener(listenerExecutor) {
                    isProcessing = false
                    imageProxy.close()
                }
        } else {
            imageProxy.close()
        }
    }
}

private suspend fun Context.getCameraProvider(): ProcessCameraProvider = suspendCoroutine { continuation ->
    ProcessCameraProvider.getInstance(this).also { cameraProviderFuture ->
        cameraProviderFuture.addListener({
            continuation.resume(cameraProviderFuture.get())
        }, ContextCompat.getMainExecutor(this))
    }
}

