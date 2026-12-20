// 2026-12-20 commoner-choi 수정: 얼굴 특징값 계산을 메인 스레드 밖으로 옮기고, 얼굴 검사 기준을 등록 화면과 함께 쓰는 FaceQuality로 옮김, 확인 창이 떠 있는 동안 늦게 온 프레임은 무시함 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.ui.recognize

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleanchecknative.data.db.AppDatabase
import com.example.cleanchecknative.data.db.UserEntity
import com.example.cleanchecknative.domain.FaceBox
import com.example.cleanchecknative.domain.FaceIssue
import com.example.cleanchecknative.domain.FaceNet
import com.example.cleanchecknative.ui.common.BitmapUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

class RecognizeUserViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<RecognitionState>(RecognitionState.Idle)
    val uiState = _uiState.asStateFlow()

    private val _countdown = MutableStateFlow<Int?>(null)
    val countdown = _countdown.asStateFlow()

    private val _shouldDimScreen = MutableStateFlow(true)
    val shouldDimScreen = _shouldDimScreen.asStateFlow()

    private val _feedbackMessage = MutableStateFlow("얼굴이 인식되면 시작됩니다")
    val feedbackMessage = _feedbackMessage.asStateFlow()

    private val faceNet = FaceNet(application)
    // 얼굴 특징값 계산(TFLite)은 메인 스레드가 아니라 이 스레드 하나에서 한다. 예전에는 메인 스레드에서 돌아 화면이 끊겼다.
    // onCleared에서 모델을 같은 스레드에서 닫아, 계산 중에 닫히지 않게 한다.
    private val faceNetExecutor = Executors.newSingleThreadExecutor()
    private val faceNetDispatcher = faceNetExecutor.asCoroutineDispatcher()
    private val userDao = AppDatabase.getDatabase(application).userDao()

    private var trackedUserId: String? = null
    private var trackingStartTime: Long = 0L
    private var recognitionJob: Job? = null

    companion object {
        private const val RECOGNITION_THRESHOLD = 1.0f
        private const val TRACKING_DURATION_MS = 1000L // 1초 검증 시간은 유지
        // 얼굴 크기·위치·각도 기준은 등록 화면과 함께 쓰도록 FaceQuality로 옮겼다.
        private const val IDLE_MESSAGE = "얼굴이 인식되면 시작됩니다"
    }

    /**
     * 카메라 한 프레임의 얼굴 검사 결과를 받는다(메인 스레드). issue는 FaceQuality.check의 결과이고,
     * 문제가 없을 때만 face와 bitmap이 있다.
     */
    fun processFrame(issue: FaceIssue?, face: FaceBox?, bitmap: Bitmap?) {
        // 확인 창이 떠 있는 동안(Found)에는 카메라를 떼어 내므로, 그 뒤 늦게 온 프레임은 무시한다.
        if (_uiState.value is RecognitionState.Success || _uiState.value is RecognitionState.Found) return

        if (issue != null) {
            resetTracking()
            _feedbackMessage.value = if (issue == FaceIssue.NO_FACE) IDLE_MESSAGE else issue.message
            return
        }
        if (face == null || bitmap == null) return

        _feedbackMessage.value = "잠시 유지해주세요..."
        recognizeFace(bitmap, Rect(face.left, face.top, face.right, face.bottom))
    }

    private fun recognizeFace(bitmap: Bitmap, faceBoundingBox: Rect) {
        if (recognitionJob?.isActive == true) return

        recognitionJob = viewModelScope.launch {
            try {
                val embedding = withContext(faceNetDispatcher) {
                    val croppedBitmap = BitmapUtils.cropBitmapWithPadding(bitmap, faceBoundingBox, 1.8f)
                    faceNet.getFaceEmbedding(croppedBitmap)
                }
                val bestMatch = findBestMatch(embedding)

                if (bestMatch != null) {
                    if (bestMatch.id == trackedUserId) {
                        val elapsedTime = System.currentTimeMillis() - trackingStartTime
                        if (elapsedTime >= TRACKING_DURATION_MS) {
                            _uiState.value = RecognitionState.Found(bestMatch)
                        }
                    } else {
                        resetTracking()
                        trackedUserId = bestMatch.id
                        trackingStartTime = System.currentTimeMillis()
                    }
                } else {
                    resetTracking()
                }
            } catch (e: Exception) {
                Log.e("RecognizeUserVM", "Error during face recognition", e)
                resetTracking()
            }
        }
    }

    private suspend fun findBestMatch(embedding: FloatArray): UserEntity? {
        val allUsers = userDao.getAllUsers()
        if (allUsers.isEmpty()) {
            _uiState.value = RecognitionState.Error("등록된 사용자가 없습니다.")
            delay(2000)
            return null
        }

        var bestMatch: UserEntity? = null
        var bestDistance = Float.MAX_VALUE

        for (user in allUsers) {
            val distance = faceNet.getDistance(embedding, user.embedding)
            if (distance < bestDistance) {
                bestDistance = distance
                bestMatch = user
            }
        }

        return if (bestDistance < RECOGNITION_THRESHOLD) {
            bestMatch
        } else {
            null
        }
    }

    private fun resetTracking() {
        if (trackedUserId != null) {
            trackedUserId = null
            trackingStartTime = 0L
        }
    }

    fun resetState() {
        _uiState.value = RecognitionState.Idle
        _feedbackMessage.value = IDLE_MESSAGE
        resetTracking()
    }

    override fun onCleared() {
        super.onCleared()
        faceNetExecutor.execute { faceNet.close() }
        faceNetExecutor.shutdown()
    }
}

sealed class RecognitionState {
    object Idle : RecognitionState()
    object Processing : RecognitionState()
    data class Found(val user: UserEntity) : RecognitionState()
    data class Success(val user: UserEntity) : RecognitionState() // Kept for compatibility, but Found is now used
    data class Error(val message: String) : RecognitionState()
}
