// 2026-12-18 commoner-choi 수정: 손 인식을 VIDEO 모드로 바꾸고 부위 판정을 coverage-engine으로 옮김, 평가용 빌드의 관찰 기록 추가, 안내 문구와 무동작 판정을 WashGuide·MovementDetector로 분리; 2026-12-20 손 인식·동작 분류 예외로 앱이 꺼지지 않게 함; 2026-12-20 두 손이 보여야 시작하고 손이 없거나 멈추면 알린 뒤 끝냄, 자세 안내, 저장이 끝난 뒤 화면 닫기, 동작 분류를 전용 스레드로 옮겨 손 인식 프레임을 줄이지 않게 함, 안내 중인 단계 번호를 화면에 알림 (Apache License 2.0 4(b) 변경 고지)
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
import com.example.cleanchecknative.coverage.RubIssue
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    // 안내 문구가 단계 안내일 때 그 단계 번호(0~5). 화면 오른쪽에 그 단계의 그림을 보여 준다.
    val guidedStep = MutableStateFlow<Int?>(null)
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

    // 동작 분류(YOLO)의 가장 최근 결과. 동작 분류 스레드에서 쓰고 손 인식 스레드에서 읽는다.
    private val latestAction = AtomicReference<ActionObservation?>(null)

    // 카메라 프레임을 받은 시각. 동작 분류와 손 인식이 같은 프레임에 같은 시각을 쓰게 해서,
    // 엔진이 보는 두 결과의 시간 차가 동작 분류의 추론 시간이 아니라 실제 프레임 차이가 되게 한다.
    // 카메라 분석 스레드에서만 쓰고 읽는다(두 게이트의 submit이 같은 스레드에서 clockMs를 부른다).
    private var cameraFrameTimestampMs = 0L
    // 동작 분류가 처리 중인 프레임의 시각. 동작 분류 스레드에서만 쓴다(detect가 같은 스레드에서 리스너를 부른다).
    @Volatile
    private var yoloFrameTimestampMs = 0L

    // 동작 분류도 전용 스레드 하나에서 한 프레임씩 돌린다. 예전에는 카메라 분석 스레드에서 손 인식보다 먼저 돌아,
    // 동작 분류가 느리면 손 인식이 받는 프레임도 그만큼 줄었다(판정 엔진은 프레임 간격을 0.2초까지만 센다).
    // 이제 카메라 스레드는 두 게이트에 프레임을 넘기기만 하고, 각자 처리 중이면 그 프레임을 건너뛴다.
    private val actionExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val actionFrameGate = VideoFrameGate<Bitmap, Unit>(
        executor = actionExecutor,
        clockMs = { cameraFrameTimestampMs },
        detect = { bitmap, timestampMs ->
            yoloFrameTimestampMs = timestampMs
            detector.detect(bitmap)
        },
        onResult = { _, _ -> },
        // 동작 분류가 실패해도 손 인식은 이어 간다. 이전 분류 결과는 actionMaxAgeMs가 지나면 판정에 쓰이지 않는다.
        onError = { _, error -> Log.w(TAG, "동작 분류 실패, 이 프레임은 건너뜀", error) },
    )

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

    // --- Timer Jobs ---
    private var initialDetectionJob: Job? = null
    private var mainWashingJob: Job? = null
    private var inactivityJob: Job? = null

    // --- 시작과 끝, 안내 (메인 스레드에서만 쓴다) ---
    private val movementDetector = MovementDetector()
    private val washSession = if (BuildConfig.EVAL_MODE) WashSession.forEvaluation() else WashSession()
    private val postureHint = PostureHint()
    // 손씻기가 끝난 이유. 결과 텍스트에 남긴다.
    private var endReason: WashEndReason? = null

    companion object {
        private const val TAG = "HandwashingViewModel"
        private const val TOTAL_TIME_SECONDS = 180
        private const val INITIAL_DETECTION_TIMEOUT_MS = 10000L
        private const val IDLE_CHECK_INTERVAL_MS = 250L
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

    private fun finishAnalysis(reason: WashEndReason) {
        if (_analysisFinished.value) return
        endReason = reason
        feedbackMessage.value = reason.message
        guidedStep.value = null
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

        mainWashingJob = viewModelScope.launch {
            while (totalTime.value > 0 && isActive) {
                delay(1000)
                if (_isWashingStarted.value) {
                    totalTime.value--
                }
            }
            if (isActive) {
                finishAnalysis(WashEndReason.TIME_UP)
            }
        }

        // 손 프레임이 끊겨도(카메라 멈춤 등) 끝날 수 있도록, 손 프레임과 같은 시계로 따로 확인한다.
        inactivityJob = viewModelScope.launch {
            while (isActive) {
                delay(IDLE_CHECK_INTERVAL_MS)
                val reason = washSession.idleEnd(SystemClock.uptimeMillis())
                if (reason != null) {
                    finishAnalysis(reason)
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
        washSession.reset()
        postureHint.reset()
        endReason = null
        latestAction.set(null)
        totalTime.value = TOTAL_TIME_SECONDS
        totalProgress.value = 0f
        palmProgress.value = 0f
        backProgress.value = 0f
        feedbackMessage.value = WashGuide.WAITING_MESSAGE
        guidedStep.value = null
        washStartFrameMs = null
        activeScenario.value = 0
        _yoloDetectedClassId.value = -1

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
        // 두 모델은 같은 Bitmap을 읽기만 한다.
        handFrameGate.submit(bitmap)
        actionFrameGate.submit(bitmap)
    }

    private fun onHandFrame(frame: HandFrame) {
        // 끝난 뒤에 도착한 프레임은 판정에 넣지 않는다. 저장되는 결과가 마지막 화면과 같아야 한다.
        if (_analysisFinished.value) return

        val observation = frame.observation
        val handCount = observation.hands.size
        if (!_isWashingStarted.value) {
            // 두 손이 잠깐 이어 보여야 시작한다(WashSession). 시작 전 프레임은 판정 엔진과 관찰 기록에 넣지 않아,
            // 평가용 빌드의 관찰 기록을 다시 돌리면 화면과 같은 결과가 나온다.
            if (!washSession.onFrame(observation.timestampMs, handCount, moved = false)) {
                feedbackMessage.value = WashGuide.message(null, emptySet(), emptySet(), hint = if (handCount == 1) RubIssue.ONE_HAND else null)
                // 손 모양 그림은 시작 전에는 흐리게 둔다(손 라벨 없음). 카메라 위 관절 표시는 그대로 그린다.
                handLandmarkerResult.value = Pair(frame.landmarks, emptyMap())
                return
            }
            startWashing(observation.timestampMs)
        }

        evalRecorder?.append(observation)
        val snapshot = engine.onFrame(observation)
        val moved = movementDetector.update(snapshot.wristsPx, snapshot.palmWidthsPx)
        washSession.onFrame(observation.timestampMs, handCount, moved)

        if (snapshot.cleansed != lastCleansed) {
            lastCleansed = snapshot.cleansed
            cleansedState.value = toCleansedState(snapshot.cleansed)
        }
        activeScenario.value = (snapshot.activeStep ?: -1) + 1
        updateProgressAndFeedback(snapshot, observation.timestampMs)

        if (handCount > 0) {
            val facing = snapshot.facingCamera.entries.associate { (side, surface) -> side.label to surface.label }
            handLandmarkerResult.value = Pair(frame.landmarks, facing)
        }

        if (snapshot.cleansed.size == Regions.ALL.size) finishAnalysis(WashEndReason.COMPLETE)
    }

    private fun startWashing(frameMs: Long) {
        val id = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        sessionId = id
        if (BuildConfig.EVAL_MODE) {
            evalRecorder = EvalSessionRecorder(EvalStorage.dir(getApplication<Application>()), id)
        }
        washStartFrameMs = frameMs
        _isWashingStarted.value = true
        startWashingTimers()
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

        val guide = WashGuide.guide(
            msSinceStart = washStartFrameMs?.let { timestampMs - it },
            cleansed = cleansed,
            performedSteps = snapshot.performedSteps,
            hint = postureHint.update(timestampMs, snapshot.issue),
            endInMs = washSession.msUntilIdleEnd(timestampMs),
        )
        feedbackMessage.value = guide.message
        guidedStep.value = guide.step
    }

    override fun onCleared() {
        super.onCleared()
        closeEvalRecorder()
        handExecutor.shutdown()
        actionExecutor.shutdown()
        // Do not close the models here as they are managed by ModelLoader singleton
        // handLandmarker.close()
        // detector.close()
    }

    /**
     * 결과를 파일과 DB에 저장하고, 저장이 끝난 뒤에 돌아온다. 화면은 이 함수가 끝난 뒤에 닫아야 한다.
     * 예전에는 viewModelScope에서 띄워 두고 바로 화면을 닫아, 화면과 함께 scope가 취소되면 DB 저장이 빠질 수 있었다.
     * 한번 시작한 저장은 부른 쪽이 취소돼도 끝까지 한다(NonCancellable).
     */
    suspend fun saveWashResult(
        context: Context,
        videoPath: String?,
        screenshotPath: String?
    ) {
        // 평가용 빌드는 병원 기록(DB, 메타데이터 txt)을 만들지 않는다. 관찰 기록과 영상만 남긴다.
        if (BuildConfig.EVAL_MODE) {
            closeEvalRecorder()
            return
        }
        val reason = endReason
        withContext(Dispatchers.IO + NonCancellable) {
            val currentUser = _user.value ?: return@withContext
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
                appendLine("종료 이유: ${reason?.message ?: "-"}")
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
            washResultDao.insertWashResult(result)
        }
    }

    private fun getCleansedIndices(data: List<Boolean>?): String {
        if (data == null) return "없음"
        val indices = data.mapIndexedNotNull { index, cleansed -> if (cleansed) index else null }
        return if (indices.isNotEmpty()) indices.joinToString(", ") else "없음"
    }
}