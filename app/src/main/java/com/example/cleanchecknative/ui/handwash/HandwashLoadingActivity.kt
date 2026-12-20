// 2026-12-20 commoner-choi 수정: 손씻기 흐름 동안 화면이 꺼지지 않게 함, 모델을 불러오지 못하면 앱을 끄지 않고 이유와 다시 시도 버튼을 보여 줌 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.ui.handwash

import android.view.WindowManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import android.util.Log
import android.widget.Toast
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.cleanchecknative.ui.recognize.RecognizeUserActivity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.example.cleanchecknative.ui.theme.CleanCheckNativeTheme
import kotlinx.coroutines.launch

class HandwashLoadingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 손을 씻는 동안에는 화면을 만지지 않으므로, 화면이 꺼지지 않게 한다(꺼지면 카메라가 멈춰 손씻기가 끊긴다).
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val insetsController = WindowInsetsControllerCompat(window, window.decorView)
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        val userId = intent.getStringExtra("USER_ID_EXTRA")
        if (userId == null) {
            finish()
            return
        }

        setContent {
            CleanCheckNativeTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) {
                    val error = loadError
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (error == null) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(16.dp))
                            Text("손씻기 모델을 불러오는 중입니다...")
                        } else {
                            Text(error)
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Button(onClick = { loadAndStart(userId) }) { Text("다시 시도") }
                                OutlinedButton(onClick = { goToRecognize() }) { Text("처음 화면으로") }
                            }
                        }
                    }
                }
            }
        }

        loadAndStart(userId)
    }

    // 모델을 불러오지 못했을 때 보여 줄 문구. null이면 불러오는 중이다.
    private var loadError by mutableStateOf<String?>(null)

    /**
     * 모델을 불러온 뒤 손씻기 화면을 연다. 예전에는 불러오다 예외가 나면 앱이 꺼졌다.
     * 이제는 이유를 보여 주고 다시 시도하거나 처음 화면으로 돌아갈 수 있게 한다.
     */
    private fun loadAndStart(userId: String) {
        loadError = null
        lifecycleScope.launch {
            // We need a dummy listener for the model loader, as the real one is in the ViewModel.
            // The listener will be replaced when the ViewModel gets the detector instance.
            val dummyListener = object : com.example.cleanchecknative.yolo.Detector.DetectorListener {
                override fun onEmptyDetect() {}
                override fun onDetect(boundingBoxes: List<com.example.cleanchecknative.yolo.BoundingBox>, inferenceTime: Long) {}
            }
            try {
                ModelLoader.loadModels(applicationContext, dummyListener)
            } catch (e: Exception) {
                Log.e("HandwashLoading", "모델을 불러오지 못함", e)
                loadError = "손 인식 모델을 불러오지 못했습니다."
                return@launch
            }
            if (!ModelLoader.getDetector().isReady) {
                // 손 인식은 되므로 손씻기는 할 수 있다. 판정 엔진은 단계 없이 손 모양만으로 판정한다.
                Toast.makeText(this@HandwashLoadingActivity, "동작 분류 모델을 불러오지 못해 단계 안내가 정확하지 않을 수 있습니다.", Toast.LENGTH_LONG).show()
            }

            val intent = Intent(this@HandwashLoadingActivity, HandwashingActivity::class.java).apply {
                putExtra("USER_ID_EXTRA", userId)
            }
            startActivity(intent)
            finish()
        }
    }

    private fun goToRecognize() {
        val intent = Intent(this, RecognizeUserActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        startActivity(intent)
        finish()
    }
}
