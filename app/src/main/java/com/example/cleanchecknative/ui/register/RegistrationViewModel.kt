// 2026-12-20 commoner-choi 수정: 얼굴 사진을 캐시가 아닌 앱 파일 폴더에 저장, 얼굴 등록에 인식과 같은 기준을 쓰고 안내를 보여 주며, 특징값 계산을 메인 스레드 밖으로 옮김, 쓰지 않은 얼굴 모델은 닫으려고 만들지 않음 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.ui.register

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Rect
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleanchecknative.domain.FaceBox
import com.example.cleanchecknative.domain.FaceIssue
import com.example.cleanchecknative.domain.FaceNet
import com.example.cleanchecknative.ui.common.BitmapUtils
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.io.File
import java.io.FileOutputStream

class RegistrationViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<RegistrationState>(RegistrationState.Idle)
    val uiState = _uiState.asStateFlow()

    // 얼굴을 찾는 동안 화면에 보여 줄 안내. 등록할 만한 얼굴이면 null.
    private val _hint = MutableStateFlow<String?>(null)
    val hint = _hint.asStateFlow()

    private val faceNetLazy = lazy { FaceNet(getApplication()) }
    private val faceNet: FaceNet by faceNetLazy
    // 얼굴 특징값 계산과 사진 저장은 메인 스레드 밖의 이 스레드에서 한다. 모델도 같은 스레드에서 닫는다.
    private val faceNetExecutor = Executors.newSingleThreadExecutor()
    private val faceNetDispatcher = faceNetExecutor.asCoroutineDispatcher()

    fun startRegistrationProcess() {
        if (_uiState.value !is RegistrationState.Idle) return

        viewModelScope.launch {
            for (i in 3 downTo 1) {
                _uiState.value = RegistrationState.Countdown(i)
                delay(1000)
            }
            _uiState.value = RegistrationState.Detecting
        }
    }

    /**
     * 카메라 한 프레임의 얼굴 검사 결과를 받는다(분석 스레드). 카운트다운이 끝난 뒤 인식 화면과 같은 기준을
     * 통과한 첫 얼굴을 등록한다. 통과하지 못하면 이유를 안내하고 다음 프레임을 기다린다.
     */
    fun onFrame(issue: FaceIssue?, face: FaceBox?, bitmap: Bitmap?) {
        if (_uiState.value !is RegistrationState.Detecting) return
        _hint.value = issue?.message
        if (issue != null || face == null || bitmap == null) return
        // 분석 스레드에서 불리므로, 두 프레임이 함께 등록되지 않게 상태를 한 번에 바꾼다.
        if (!_uiState.compareAndSet(RegistrationState.Detecting, RegistrationState.Processing)) return
        val faceBoundingBox = Rect(face.left, face.top, face.right, face.bottom)

        viewModelScope.launch {
            try {
                val (imagePath, embedding) = withContext(faceNetDispatcher) {
                    val croppedBitmap = BitmapUtils.cropBitmapWithPadding(bitmap, faceBoundingBox, 1.8f)
                    val embedding = faceNet.getFaceEmbedding(croppedBitmap)
                    saveImageToFile(croppedBitmap) to embedding
                }
                _hint.value = null
                _uiState.value = RegistrationState.Success(imagePath, embedding)
            } catch (e: Exception) {
                _uiState.value = RegistrationState.Error("캡처에 실패했습니다. 다시 시도해주세요.")
            }
        }
    }

    fun resetState() {
        _uiState.value = RegistrationState.Idle
        _hint.value = null
    }

    // 얼굴 사진은 사용자 목록과 상세 화면에서 계속 쓰므로, 시스템이 지울 수 있는 캐시 폴더가 아니라 앱 파일 폴더에 둔다.
    private fun saveImageToFile(bitmap: Bitmap): String {
        val dir = File(getApplication<Application>().filesDir, "faces").apply { mkdirs() }
        val file = File(dir, "face_${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it)
        }
        return file.absolutePath
    }

    override fun onCleared() {
        super.onCleared()
        // 얼굴을 찍기 전에 나가면 모델을 만든 적이 없으니, 닫으려고 새로 만들지 않는다.
        if (faceNetLazy.isInitialized()) faceNetExecutor.execute { faceNet.close() }
        faceNetExecutor.shutdown()
    }
}

sealed class RegistrationState {
    object Idle : RegistrationState()
    data class Countdown(val seconds: Int) : RegistrationState()
    object Detecting : RegistrationState()
    object Processing : RegistrationState()
    data class Success(val imagePath: String, val embedding: FloatArray) : RegistrationState()
    data class Error(val message: String) : RegistrationState()
}
