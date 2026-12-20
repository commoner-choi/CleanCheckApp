// 2026-12-20 commoner-choi 수정: 손씻기 흐름 동안 화면이 꺼지지 않게 함 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.ui.handwash

import android.view.WindowManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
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
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("손씻기 모델을 불러오는 중입니다...")
                    }
                }
            }
        }

        lifecycleScope.launch {
            // We need a dummy listener for the model loader, as the real one is in the ViewModel.
            // The listener will be replaced when the ViewModel gets the detector instance.
            val dummyListener = object : com.example.cleanchecknative.yolo.Detector.DetectorListener {
                override fun onEmptyDetect() {}
                override fun onDetect(boundingBoxes: List<com.example.cleanchecknative.yolo.BoundingBox>, inferenceTime: Long) {}
            }
            ModelLoader.loadModels(applicationContext, dummyListener)

            val intent = Intent(this@HandwashLoadingActivity, HandwashingActivity::class.java).apply {
                putExtra("USER_ID_EXTRA", userId)
            }
            startActivity(intent)
            finish()
        }
    }
}
