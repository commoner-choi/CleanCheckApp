// 2026-12-18 commoner-choi 수정: 손 인식을 VIDEO 모드로 바꾸고 프레임을 순서대로 하나씩 넣도록 변경 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.ui.handwash

import android.content.Context
import com.example.cleanchecknative.yolo.Constants
import com.example.cleanchecknative.yolo.Detector
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ModelLoader {
    @Volatile
    private var handLandmarker: HandLandmarker? = null
    @Volatile
    private var detector: Detector? = null

    private var modelsLoaded = false

    suspend fun loadModels(context: Context, detectorListener: Detector.DetectorListener) {
        if (modelsLoaded) return
        withContext(Dispatchers.IO) {
            // Load Hand Landmarker
            if (handLandmarker == null) {
                val baseOptions = BaseOptions.builder()
                    .setModelAssetPath("hand_landmarker.task")
                    .setDelegate(Delegate.GPU)
                    .build()
                val options = HandLandmarker.HandLandmarkerOptions.builder()
                    .setBaseOptions(baseOptions)
                    // VIDEO: 앞 프레임의 손 위치로 다음 프레임을 추적한다. IMAGE는 매 프레임 손을 처음부터 다시 찾는다.
                    // 프레임은 HandwashingViewModel의 VideoFrameGate가 순서대로 하나씩 넣는다.
                    .setRunningMode(RunningMode.VIDEO)
                    .setNumHands(2)
                    .build()
                handLandmarker = HandLandmarker.createFromOptions(context, options)
            }

            // Load YOLO Detector
            if (detector == null) {
                detector = Detector(context, Constants.MODEL_PATH, Constants.LABELS_PATH, detectorListener)
            }
            modelsLoaded = true
        }
    }

    fun getHandLandmarker(): HandLandmarker {
        return handLandmarker ?: throw IllegalStateException("HandLandmarker not loaded")
    }

    fun getDetector(): Detector {
        return detector ?: throw IllegalStateException("Detector not loaded")
    }
}
