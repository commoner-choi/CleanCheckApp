package com.example.cleanchecknative.ui.handwash

import com.example.cleanchecknative.coverage.ActionObservation
import com.example.cleanchecknative.coverage.FrameObservation
import com.example.cleanchecknative.coverage.HandObservation
import com.example.cleanchecknative.coverage.Point3
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult

/**
 * MediaPipe 손 인식 결과를 판정 엔진의 입력 형식으로 바꾼다.
 * 엔진은 안드로이드와 MediaPipe를 모르므로, 그 경계는 이 함수 하나뿐이다.
 */
fun toFrameObservation(
    result: HandLandmarkerResult?,
    timestampMs: Long,
    imageWidth: Int,
    imageHeight: Int,
    action: ActionObservation?,
): FrameObservation {
    val hands = if (result == null) {
        emptyList()
    } else {
        result.landmarks().indices.map { i ->
            val category = result.handedness().getOrNull(i)?.firstOrNull()
            HandObservation(
                landmarks = result.landmarks()[i].map { Point3(it.x(), it.y(), it.z()) },
                worldLandmarks = result.worldLandmarks().getOrNull(i)?.map { Point3(it.x(), it.y(), it.z()) } ?: emptyList(),
                handedness = category?.let { it.displayName().ifBlank { it.categoryName() } } ?: "",
                handednessScore = category?.score() ?: 0f,
            )
        }
    }
    return FrameObservation(timestampMs, imageWidth, imageHeight, hands, action)
}
