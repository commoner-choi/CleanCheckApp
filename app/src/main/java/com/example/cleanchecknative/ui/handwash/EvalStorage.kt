package com.example.cleanchecknative.ui.handwash

import android.content.Context
import java.io.File

/**
 * 평가 녹화물(관찰 JSONL, 영상)을 두는 폴더.
 * 앱 전용 외부 폴더(Android/data/<앱 ID>/files/eval)라 권한 없이 쓰고 adb pull로 바로 꺼낼 수 있다.
 */
object EvalStorage {
    fun dir(context: Context): File {
        val dir = context.getExternalFilesDir("eval") ?: File(context.filesDir, "eval")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }
}
