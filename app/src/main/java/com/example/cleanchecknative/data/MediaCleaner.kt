package com.example.cleanchecknative.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.cleanchecknative.data.db.WashResultEntity
import com.example.cleanchecknative.domain.ResultSummary
import com.example.cleanchecknative.domain.isOwnedFile
import java.io.File

/**
 * 기록이나 사용자를 지울 때 그에 딸린 파일을 지운다.
 * 예전에는 DB 행만 지워서, 앱에서 지운 손씻기 영상·스크린샷·결과 파일과 얼굴 사진이 기기에 그대로 남았다.
 * 실패해도(앱을 다시 설치해 MediaStore 항목의 주인이 바뀐 경우 등) 기록 삭제는 되돌리지 않고 로그만 남긴다.
 */
object MediaCleaner {
    private const val TAG = "MediaCleaner"

    fun deleteResultMedia(context: Context, result: WashResultEntity) {
        for (path in ResultSummary.deletableMedia(result.videoPath, result.screenshotPath, result.metadataPath)) {
            try {
                context.contentResolver.delete(Uri.parse(path), null, null)
            } catch (e: Exception) {
                Log.w(TAG, "기록 파일을 지우지 못함: $path", e)
            }
        }
    }

    /** 앱 전용 폴더(filesDir, cacheDir) 안의 파일만 지운다. 얼굴 사진에 쓴다. */
    fun deleteOwnedFile(context: Context, path: String?) {
        if (path == null || !isOwnedFile(path, listOf(context.filesDir, context.cacheDir))) return
        if (!File(path).delete()) Log.w(TAG, "파일을 지우지 못함: $path")
    }
}
