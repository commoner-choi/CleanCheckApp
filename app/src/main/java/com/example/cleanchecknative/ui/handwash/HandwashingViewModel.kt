// 2026-12-18 commoner-choi 수정: 손 인식을 VIDEO 모드로 바꾸고 부위 판정을 coverage-engine으로 옮김, 평가용 빌드의 관찰 기록 추가, 안내 문구와 무동작 판정을 WashGuide·MovementDetector로 분리; 2026-12-20 손 인식·동작 분류 예외로 앱이 꺼지지 않게 함 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.ui.handwash

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.*
import com.example.cleanchecknative.BuildConfig
import com.example.cleanchecknative.coverage.ActionObservation
import com.example.cleanchecknative.coverage.CoverageEngine
import com.example.cleanchecknative.coverage.CoverageSnapshot
import com.example.cleanchecknative.coverage.FrameObservation
import com.example.cleanchecknative.coverage.HandSide
import com.example.cleanchecknative.coverage.Region
import com.example.cleanchecknative.coverage.Regions
import com.example.cleanchecknative.coverage.Surface
import com.example.cleanchecknative.data.db.AppDatabase
import com.example.cleanchecknative.data.db.UserEntity
import com.example.cleanchecknative.data.db.WashResultEntity
import com.example.cleanchecknative.domain.VideoFrameGate
import com.example.cleanchecknative.ui.common.BitmapUtils
import com.example.cleanchecknative.yolo.BoundingBox
import com.example.cleanchecknative.yolo.Detector
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.framework.image.BitmapImageBuilder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class HandwashingViewModel(application: Application) : AndroidViewModel(application), Detector.DetectorListener {

    // --- UI State Flows ---
    val handLandmarkerResult = MutableStateFlow<Pair<List<List<NormalizedLandmark>>, Map<String, String>>?>(null)
    val detectedActionName = MutableStateFlow("탐지 중...")
    val totalTime = MutableStateFlow(180)
    val totalProgress = MutableStateFlow(0f)
    val palmProgress = MutableStateFlow(0f)
    val backProgress = MutableStateFlow(0f)
    val feedbackMessage = MutableStateFlow(WashGuide.WAITING_MESSAGE)
    val cleansedState = MutableStateFlow<Map<String, Map<String, List<Boolean>>>>(emptyMap())
    val activeScenario = MutableStateFlow(0)
    private val _user = MutableStateFlow<UserEntity?>(null)
    val user = _user.asStateFlow()

    // --- Control State Flows for Activity ---
    private val _isWashingStarted = MutableStateFlow(false)
    val isWashingStarted = _isWashingStarted.asStateFlow()
    private val _initialHandNotDetected = MutableStateFlow(false)
    val initialHandNotDetected = _initialHandNotDetected.asStateFlow()
    private val _analysisFinished = MutableStateFlow(false)
    val analysisFinished = _analysisFinished.asStateFlow()

    // --- Models and Processors ---
    private var handLandmarker: HandLandmarker
    private var detector: Detector

    /** 손 프레임 하나: 엔진에 넣을 관찰과, 화면에 넘길 MediaPipe 좌표 */
    private class HandFrame(val observation: FrameObservation, val landmarks: List<List<NormalizedLandmark>>)

    // 동작 분류(YOLO)의 가장 최근 결과. 카메라 분석 스레드에서 쓰고 손 인식 스레드에서 읽는다.
    private val latestAction = AtomicReference<ActionObservation?>(null)

    // 카메라 프레임을 받은 시각. 동작 분류와 손 인식이 같은 프레임에 같은 시각을 쓰게 해서,
    // 엔진이 보는 두 결과의 시간 차가 동작 분류의 추론 시간이 아니라 실제 프레임 차이가 되게 한다.
    // 둘 다 카메라 분석 스레드에서만 쓴다(detect는 리스너를, submit은 clockMs를 같은 스레드에서 부른다).
    private var cameraFrameTimestampMs = 0L
    private var yoloFrameTimestampMs = 0L

    // 손 인식은 전용 스레드 하나에서 한 프레임씩 순서대로 돌린다(VIDEO 모드 추적이 이어지도록).
    // 결과는 메인 스레드에 넣은 순서대로 넘겨 판정 엔진이 프레임 순서대로 갱신되게 한다.
    private val handExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val handFrameGate = VideoFrameGate<Bitmap, HandFrame>(
        executor = handExecutor,
        clockMs = { cameraFrameTimestampMs },
        detect = { bitmap, timestampMs ->
            val result = handLandmarker.detectForVideo(BitmapImageBuilder(bitmap).build(), timestampMs)
            HandFrame(
                observation = toFrameObservation(result, timestampMs, bitmap.width, bitmap.height, latestAction.get()),
                landmarks = result?.landmarks() ?: emptyList(),
            )
        },
        onResult = { _, frame ->
            viewModelScope.launch(Dispatchers.Main) { onHandFrame(frame) }
        },
        // 손 인식이 한 프레임에서 실패해도 앱을 끄지 않고 그 프레임만 건너뛴다. 그 프레임은 판정 엔진에 들어가지 않는다.
        onError = { _, error -> Log.w(TAG, "손 인식 실패, 이 프레임은 건너뜀", error) },
    )
    private val userDao = AppDatabase.getDatabase(application).userDao()
    private val washResultDao = AppDatabase.getDatabase(application).washResultDao()

    // --- 부위 판정 (메인 스레드에서만 쓴다) ---
    private var engine = CoverageEngine()
    private var lastCleansed: Set<Region> = emptySet()

    // 손씻기를 시작한 손 프레임의 시각(관찰 timestampMs). 시작 전이면 null. 안내 문구에 쓴다.
    private var washStartFrameMs: Long? = null

    /**
     * 이번 손씻기의 이름(yyyyMMdd-HHmmss). 손씻기를 시작할 때 정한다.
     * 평가용 빌드에서 관찰 기록과 영상 파일 이름으로 쓴다. 화면이 녹화를 시작할 때 읽으므로
     * isWashingStarted가 true가 되기 전에 정해져 있어야 한다.
     */
    var sessionId: String? = null
        private set

    // 평가용 빌드에서만 연다. 메인 스레드에서만 쓴다.
    private var evalRecorder: EvalSessionRecorder? = null

    private val _yoloDetectedClassId = MutableStateFlow(-1)
    val yoloDetectedClassId = _yoloDetectedClassId.asStateFlow()
    private var frameCounter = 0

    // --- Timer Jobs ---
    private var initialDetectionJob: Job? = null
    private var mainWashingJob: Job? = null
    private var inactivityJob: Job? = null
    private val _lastHandDetectedTime = MutableStateFlow(0L)
    private val _lastMovementDetectedTime = MutableStateFlow(0L)

    // --- Internal State for Movement Detection ---
    private val movementDetector = MovementDetector()

    companion object {
        private const val TAG = "HandwashingViewModel"
        private const val TOTAL_TIME_SECONDS = 180
        private const val INITIAL_DETECTION_TIMEOUT_MS = 10000L
        private const val NO_ACTIVITY_TIMEOUT_MS = 2000L
        private const val YOLO_INFERENCE_INTERVAL = 1
    }

    init {
        handLandmarker = ModelLoader.getHandLandmarker()
        detector = ModelLoader.getDetector()
        detector.setDetectorListener(this)
        resetWashStatus()
    }

    fun loadUser(userId: String) {
        viewModelScope.launch {
            _user.value = userDao.getUserById(userId)
        }
    }

    private fun finishAnalysis(message: String) {
        if (_analysisFinished.value) return
        feedbackMessage.value = message
        _analysisFinished.value = true
        closeEvalRecorder()
        mainWashingJob?.cancel()
        inactivityJob?.cancel()
    }

    fun startInitialDetection() {
        resetWashStatus()
        initialDetectionJob?.cancel()
        initialDetectionJob = viewModelScope.launch {
            delay(INITIAL_DETECTION_TIMEOUT_MS)
            if (!_isWashingStarted.value) {
                _initialHandNotDetected.value = true
            }
        }
    }

    private fun startWashingTimers() {
        initialDetectionJob?.cancel()
        mainWashingJob?.cancel()
        inactivityJob?.cancel()

        totalTime.value = TOTAL_TIME_SECONDS
        val now = System.currentTimeMillis()
        _lastHandDetectedTime.value = now
        _lastMovementDetectedTime.value = now

        mainWashingJob = viewModelScope.launch {
            while (totalTime.value > 0 && isActive) {
                delay(1000)
                if (_isWashingStarted.value) {
                    totalTime.value--
                }
            }
            if (isActive) {
                finishAnalysis("손씻기 완료!")
            }
        }

        inactivityJob = viewModelScope.launch {
            while (isActive) {
                delay(500)
                if (_isWashingStarted.value && System.currentTimeMillis() - _lastMovementDetectedTime.value > NO_ACTIVITY_TIMEOUT_MS) {
                    finishAnalysis("움직임이 없어 종료합니다.")
                    break
                }
            }
        }
    }

    private fun resetWashStatus() {
        closeEvalRecorder()
        sessionId = null
        engine = CoverageEngine()
        lastCleansed = emptySet()
        cleansedState.value = toCleansedState(emptySet())
        movementDetector.reset()
        latestAction.set(null)
        totalTime.value = TOTAL_TIME_SECONDS
        totalProgress.value = 0f
        palmProgress.value = 0f
        backProgress.value = 0f
        feedbackMessage.value = WashGuide.WAITING_MESSAGE
        washStartFrameMs = null
        activeScenario.value = 0
        _yoloDetectedClassId.value = -1
        frameCounter = 0

        _isWashingStarted.value = false
        _initialHandNotDetected.value = false
        _analysisFinished.value = false

        initialDetectionJob?.cancel()
        mainWashingJob?.cancel()
        inactivityJob?.cancel()
    }

    fun processBitmap(bitmap: Bitmap) {
        if (_analysisFinished.value) return

        cameraFrameTimestampMs = SystemClock.uptimeMillis()
        if (frameCounter % YOLO_INFERENCE_INTERVAL == 0) {
            yoloFrameTimestampMs = cameraFrameTimestampMs
            // 동작 분류가 실패해도 손 인식은 이어 간다. 이전 분류 결과는 actionMaxAgeMs가 지나면 판정에 쓰이지 않는다.
            try {
                detector.detect(bitmap)
            } catch (e: Exception) {
                Log.w(TAG, "동작 분류 실패, 이 프레임은 건너뜀", e)
            }
        }
        frameCounter++

        handFrameGate.submit(bitmap)
    }

    private fun onHandFrame(frame: HandFrame) {
        // 끝난 뒤에 도착한 프레임은 판정에 넣지 않는다. 저장되는 결과가 마지막 화면과 같아야 한다.
        if (_analysisFinished.value) return

        val observation = frame.observation
        val handsDetected = observation.hands.isNotEmpty()
        if (handsDetected) {
            _lastHandDetectedTime.value = System.currentTimeMillis()

            if (!_isWashingStarted.value) {
                val id = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                sessionId = id
                if (BuildConfig.EVAL_MODE) {
                    evalRecorder = EvalSessionRecorder(EvalStorage.dir(getApplication<Application>()), id)
                }
                washStartFrameMs = observation.timestampMs
                _isWashingStarted.value = true
                startWashingTimers()
            }
        }

        evalRecorder?.append(observation)
        val snapshot = engine.onFrame(observation)

        if (movementDetector.update(snapshot.wristsPx, snapshot.palmWidthsPx)) {
            _lastMovementDetectedTime.value = System.currentTimeMillis()
        }

        if (snapshot.cleansed != lastCleansed) {
            lastCleansed = snapshot.cleansed
            cleansedState.value = toCleansedState(snapshot.cleansed)
        }
        activeScenario.value = (snapshot.activeStep ?: -1) + 1
        updateProgressAndFeedback(snapshot, observation.timestampMs)

        if (handsDetected) {
            val facing = snapshot.facingCamera.entries.associate { (side, surface) -> side.label to surface.label }
            handLandmarkerResult.value = Pair(frame.landmarks, facing)
        }
    }

    override fun onEmptyDetect() {
        latestAction.set(null)
        _yoloDetectedClassId.value = -1
        detectedActionName.value = "탐지 중..."
    }

    override fun onDetect(boundingBoxes: List<BoundingBox>, inferenceTime: Long) {
        val bestBox = boundingBoxes.maxByOrNull { it.cnf }
        latestAction.set(bestBox?.let { ActionObservation(it.cls, it.cnf, yoloFrameTimestampMs) })
        _yoloDetectedClassId.value = bestBox?.cls ?: -1
        detectedActionName.value = bestBox?.clsName ?: "탐지 중..."
    }

    private fun closeEvalRecorder() {
        evalRecorder?.close()
        evalRecorder = null
    }

    /** 화면과 저장 형식: "Left"/"Right" → "palm"/"back" → 관절 21개의 칠함 여부 */
    private fun toCleansedState(cleansed: Set<Region>): Map<String, Map<String, List<Boolean>>> =
        HandSide.values().associate { hand ->
            hand.label to Surface.values().associate { surface ->
                surface.label to List(Regions.PER_SURFACE) { index -> Region(hand, surface, index) in cleansed }
            }
        }

    private fun updateProgressAndFeedback(snapshot: CoverageSnapshot, timestampMs: Long) {
        val cleansed = snapshot.cleansed
        val pointsPerSurface = Regions.PER_SURFACE * HandSide.values().size
        palmProgress.value = cleansed.count { it.surface == Surface.PALM }.toFloat() / pointsPerSurface
        backProgress.value = cleansed.count { it.surface == Surface.BACK }.toFloat() / pointsPerSurface
        totalProgress.value = cleansed.size.toFloat() / Regions.ALL.size

        feedbackMessage.value = WashGuide.message(
            msSinceStart = washStartFrameMs?.let { timestampMs - it },
            cleansed = cleansed,
            performedSteps = snapshot.performedSteps,
        )
    }

    override fun onCleared() {
        super.onCleared()
        closeEvalRecorder()
        handExecutor.shutdown()
        // Do not close the models here as they are managed by ModelLoader singleton
        // handLandmarker.close()
        // detector.close()
    }

    fun saveWashResult(
        context: Context,
        videoPath: String?,
        screenshotPath: String?
    ) {
        // 평가용 빌드는 병원 기록(DB, 메타데이터 txt)을 만들지 않는다. 관찰 기록과 영상만 남긴다.
        if (BuildConfig.EVAL_MODE) {
            closeEvalRecorder()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val currentUser = _user.value ?: return@launch
            val currentCleansedState = cleansedState.value

            val sdf = SimpleDateFormat("yyyy년 MM월 dd일 HH:mm:ss", Locale.getDefault())
            val dateString = sdf.format(Date(System.currentTimeMillis()))
            val elapsedTime = TOTAL_TIME_SECONDS - totalTime.value
            val progress = totalProgress.value * 100

            val textContent = buildString {
                appendLine("--- 손씻기 분석 결과 ---")
                appendLine("사용자: ${currentUser.name} (${currentUser.age}세)")
                appendLine("분석 시간: $dateString")
                appendLine("판정 버전: ${CoverageEngine.VERSION}")
                appendLine("--------------------")
                appendLine("진행 시간: $elapsedTime 초")
                appendLine("전체 진행률: ${progress.toInt()}%")
                appendLine()
                appendLine("--- 세척된 키포인트 ---")
                appendLine("왼손 손바닥: ${getCleansedIndices(currentCleansedState["Left"]?.get("palm"))}")
                appendLine("오른손 손바닥: ${getCleansedIndices(currentCleansedState["Right"]?.get("palm"))}")
                appendLine("왼손 손등: ${getCleansedIndices(currentCleansedState["Left"]?.get("back"))}")
                appendLine("오른손 손등: ${getCleansedIndices(currentCleansedState["Right"]?.get("back"))}")
                appendLine()
                appendLine("--- 파일 경로 (내부 URI) ---")
                appendLine("영상: $videoPath")
                appendLine("스크린샷: $screenshotPath")
            }

            val metadataPath = BitmapUtils.saveWashResultAsText(context, textContent)

            val cleansedLeftPalm = currentCleansedState["Left"]?.get("palm")?.joinToString(",") ?: ""
            val cleansedRightPalm = currentCleansedState["Right"]?.get("palm")?.joinToString(",") ?: ""
            val cleansedLeftBack = currentCleansedState["Left"]?.get("back")?.joinToString(",") ?: ""
            val cleansedRightBack = currentCleansedState["Right"]?.get("back")?.joinToString(",") ?: ""

            val result = WashResultEntity(
                userId = currentUser.id,
                userName = currentUser.name,
                userAge = currentUser.age,
                elapsedTime = elapsedTime,
                totalProgress = totalProgress.value,
                cleansedLeftPalm = cleansedLeftPalm,
                cleansedRightPalm = cleansedRightPalm,
                cleansedLeftBack = cleansedLeftBack,
                cleansedRightBack = cleansedRightBack,
                videoPath = videoPath,
                screenshotPath = screenshotPath,
                metadataPath = metadataPath,
                judgeVersion = CoverageEngine.VERSION,
            )
            val newResultId = washResultDao.insertWashResult(result)
        }
    }

    private fun getCleansedIndices(data: List<Boolean>?): String {
        if (data == null) return "없음"
        val indices = data.mapIndexedNotNull { index, cleansed -> if (cleansed) index else null }
        return if (indices.isNotEmpty()) indices.joinToString(", ") else "없음"
    }
}