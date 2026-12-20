// 2026-12-20 commoner-choi 수정: 카메라 프레임 변환을 CameraX ImageProxy.toBitmap()으로 바꿔 행 간격·픽셀 간격이 다른 기기에서도 맞게 함 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.ui.common

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.Window
import android.widget.Toast
import androidx.camera.core.ImageProxy
import java.io.OutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

object BitmapUtils {

    /**
     * 카메라 프레임을 화면 방향으로 돌린 Bitmap으로 바꾼다.
     * 예전에는 YUV 평면들을 그대로 이어 붙여 NV21로 보고 JPEG(품질 100)로 압축했다 다시 풀었다. 이 방법은 행 간격(rowStride)이
     * 이미지 폭과 같고 색 평면이 VU 교차(pixelStride 2)인 기기에서만 맞고, 다른 기기에서는 이미지가 기울거나 색이 틀렸다.
     * CameraX의 ImageProxy.toBitmap()은 YUV_420_888의 행 간격과 픽셀 간격을 처리하고, JPEG 압축을 거치지 않아 더 빠르다.
     */
    fun toBitmap(imageProxy: ImageProxy): Bitmap? {
        var bitmap = imageProxy.toBitmap()

        // Rotate the bitmap if needed
        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
        if (rotationDegrees != 0) {
            val matrix = Matrix()
            matrix.postRotate(rotationDegrees.toFloat())
            bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
        return bitmap
    }

    fun cropBitmapWithPadding(bitmap: Bitmap, rect: Rect, paddingFactor: Float): Bitmap {
        val newWidth = (rect.width() * paddingFactor).toInt()
        val newHeight = (rect.height() * paddingFactor).toInt()

        val widthPadding = (newWidth - rect.width()) / 2
        val heightPadding = (newHeight - rect.height()) / 2

        val newLeft = rect.left - widthPadding
        val newTop = rect.top - heightPadding

        val finalRect = Rect(
            maxOf(0, newLeft),
            maxOf(0, newTop),
            minOf(bitmap.width, newLeft + newWidth),
            minOf(bitmap.height, newTop + newHeight)
        )

        return Bitmap.createBitmap(
            bitmap,
            finalRect.left,
            finalRect.top,
            finalRect.width(),
            finalRect.height()
        )
    }

    suspend fun captureWindow(window: Window): Bitmap {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            throw IllegalStateException("PixelCopy is not supported on this API level.")
        }

        return suspendCancellableCoroutine { continuation ->
            val view = window.decorView.rootView
            if (view.width == 0 || view.height == 0) {
                continuation.resumeWithException(IllegalStateException("View dimensions are zero, cannot create bitmap."))
                return@suspendCancellableCoroutine
            }
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)

            val locationOfViewInWindow = IntArray(2)
            view.getLocationInWindow(locationOfViewInWindow)

            val x = locationOfViewInWindow[0]
            val y = locationOfViewInWindow[1]
            val scope = Rect(x, y, x + view.width, y + view.height)

            PixelCopy.request(window, scope, bitmap, { copyResult ->
                if (copyResult == PixelCopy.SUCCESS) {
                    continuation.resume(bitmap)
                } else {
                    continuation.resumeWithException(RuntimeException("PixelCopy failed with result: $copyResult"))
                }
            }, Handler(Looper.getMainLooper()))
        }
    }

    fun saveBitmapAsImage(bitmap: Bitmap, activity: Activity): String? {
        val name = "CleanCheck-SCR-${System.currentTimeMillis()}.jpg"
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/CleanCheck")
            }
        }

        val resolver = activity.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)

        uri?.let {
            try {
                resolver.openOutputStream(it)?.use { stream ->
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream)) {
                        activity.runOnUiThread {
                            Toast.makeText(activity, "스크린샷 압축에 실패했습니다.", Toast.LENGTH_LONG).show()
                        }
                        return null
                    }
                }
                return it.toString() // Success, return URI string
            } catch (e: Exception) {
                e.printStackTrace()
                activity.runOnUiThread {
                    Toast.makeText(activity, "스크린샷 저장에 실패했습니다: ${e.message}", Toast.LENGTH_LONG).show()
                }
                return null
            }
        }
        activity.runOnUiThread {
            Toast.makeText(activity, "스크린샷 저장 경로를 만들지 못했습니다.", Toast.LENGTH_LONG).show()
        }
        return null
    }

    fun saveWashResultAsText(context: Context, resultData: String): String? {
        val name = "CleanCheck-Result-${System.currentTimeMillis()}.txt"
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Documents/CleanCheck")
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Files.getContentUri("external"), contentValues)

        uri?.let {
            try {
                resolver.openOutputStream(it)?.use { stream ->
                    stream.write(resultData.toByteArray())
                }
                return it.toString()
            } catch (e: Exception) {
                e.printStackTrace()
                (context as? Activity)?.runOnUiThread {
                    Toast.makeText(context, "결과 파일 저장에 실패했습니다: ${e.message}", Toast.LENGTH_LONG).show()
                }
                return null
            }
        }
        (context as? Activity)?.runOnUiThread {
            Toast.makeText(context, "결과 파일 저장 경로를 만들지 못했습니다.", Toast.LENGTH_LONG).show()
        }
        return null
    }
}