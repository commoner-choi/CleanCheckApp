// 2026-12-18 commoner-choi 수정: 손 인식을 VIDEO 모드로 바꾸고 프레임을 순서대로 하나씩 넣도록 변경; 2026-12-20 손 인식 모델을 GPU로 못 열면 CPU로 열고, 불러왔는지 확인하는 isLoaded 추가; 2026-12-20 모델 불러오기가 겹치지 않게 잠금 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.ui.handwash

import android.content.Context
import android.util.Log
import com.example.cleanchecknative.domain.firstSuccessful
import com.example.cleanchecknative.yolo.Constants
import com.example.cleanchecknative.yolo.Detector
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object ModelLoader {
    @Volatile
    private var handLandmarker: HandLandmarker? = null
    @Volatile
    private var detector: Detector? = null

    @Volatile
    private var modelsLoaded = false

    private const val TAG = "ModelLoader"

    // 로딩 화면이 다시 만들어져 loadModels가 겹쳐 불려도 모델을 두 번 만들지 않게 한다.
    private val loadLock = Mutex()

    /** 손씻기 화면을 열 수 있는지(손 인식 모델을 불러왔는지). 프로세스가 다시 시작되면 false다. */
    val isLoaded: Boolean get() = modelsLoaded && handLandmarker != null

    /**
     * 손 인식 모델과 동작 분류 모델을 불러온다. 손 인식 모델을 열지 못하면 예외를 던진다(손씻기를 할 수 없다).
     * 동작 분류 모델은 열지 못해도 예외를 던지지 않는다. getDetector().isReady로 확인한다.
     */
    suspend fun loadModels(context: Context, detectorListener: Detector.DetectorListener): Unit = loadLock.withLock {
        if (modelsLoaded) return@withLock
        withContext(Dispatchers.IO) {
            // Load Hand Landmarker
            if (handLandmarker == null) {
                // GPU로 열어 보고, 기기가 지원하지 않으면 CPU로 연다. 예전에는 GPU만 써서 실패하면 앱이 꺼졌다.
                handLandmarker = firstSuccessful(
                    listOf(
                        "GPU" to { createHandLandmarker(context, Delegate.GPU) },
                        "CPU" to { createHandLandmarker(context, Delegate.CPU) },
                    ),
                ) { name, e -> Log.w(TAG, "$name(으)로 손 인식 모델을 열지 못함", e) }
            }

            // Load YOLO Detector
            if (detector == null) {
                detector = Detector(context, Constants.MODEL_PATH, Constants.LABELS_PATH, detectorListener)
            }
            modelsLoaded = true
        }
    }

    private fun createHandLandmarker(context: Context, delegate: Delegate): HandLandmarker {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath("hand_landmarker.task")
            .setDelegate(delegate)
            .build()
        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            // VIDEO: 앞 프레임의 손 위치로 다음 프레임을 추적한다. IMAGE는 매 프레임 손을 처음부터 다시 찾는다.
            // 프레임은 HandwashingViewModel의 VideoFrameGate가 순서대로 하나씩 넣는다.
            .setRunningMode(RunningMode.VIDEO)
            .setNumHands(2)
            .build()
        return HandLandmarker.createFromOptions(context, options)
    }

    fun getHandLandmarker(): HandLandmarker {
        return handLandmarker ?: throw IllegalStateException("HandLandmarker not loaded")
    }

    fun getDetector(): Detector {
        return detector ?: throw IllegalStateException("Detector not loaded")
    }
}
