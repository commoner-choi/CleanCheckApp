package com.example.cleanchecknative.domain

import kotlin.math.abs

/** ML Kit 얼굴 하나의 상자(회전을 적용한 이미지 좌표)와 고개 각도. yaw는 좌우(headEulerAngleY), pitch는 상하(headEulerAngleX). */
data class FaceBox(val left: Int, val top: Int, val right: Int, val bottom: Int, val yaw: Float, val pitch: Float) {
    val width: Int get() = right - left
    val centerX: Float get() = (left + right) / 2f
}

enum class FaceIssue(val message: String) {
    NO_FACE("얼굴을 화면에 보여 주세요"),
    MANY_FACES("한 명만 화면에 나와야 합니다"),
    TOO_SMALL("조금 더 가까이 다가와 주세요"),
    OFF_CENTER("얼굴을 중앙으로 이동시켜주세요"),
    NOT_FRONTAL("얼굴을 정면으로 향하게 해주세요"),
}

/**
 * 얼굴을 등록하거나 알아볼 때 쓸 만한 프레임인지 판단한다.
 *
 * 기준값은 얼굴 인식 화면(RecognizeUserViewModel)에 있던 값을 그대로 옮겼다. 예전에는 인식만 이 기준을 썼고,
 * 등록은 카운트다운 뒤 처음 보인 가장 큰 얼굴을 각도나 위치와 상관없이 저장했다. 고개를 돌린 사진으로 등록하면
 * 정면을 요구하는 인식에서 거리가 멀어져 잘 알아보지 못했다. 이제 등록과 인식이 같은 기준을 쓴다.
 * 안드로이드에 의존하지 않으므로 JVM 테스트(FaceQualityTest)로 확인한다.
 */
object FaceQuality {
    const val MIN_FACE_SIZE_RATIO = 0.05f // 얼굴 폭이 화면 폭의 5% 이상
    const val CENTER_THRESHOLD = 0.2f // 얼굴 가운데가 화면 가운데에서 폭의 20% 이내
    const val MAX_YAW_DEGREES = 10f
    const val MAX_PITCH_DEGREES = 10f

    /** 문제가 없으면 null. 여러 문제가 있으면 먼저 고쳐야 할 것 하나(얼굴 수, 크기, 위치, 각도 순). */
    fun check(faces: List<FaceBox>, imageWidth: Int): FaceIssue? {
        if (faces.isEmpty()) return FaceIssue.NO_FACE
        if (faces.size > 1) return FaceIssue.MANY_FACES
        val face = faces.single()
        if (face.width.toFloat() / imageWidth < MIN_FACE_SIZE_RATIO) return FaceIssue.TOO_SMALL
        if (abs(face.centerX - imageWidth / 2f) / imageWidth >= CENTER_THRESHOLD) return FaceIssue.OFF_CENTER
        if (abs(face.yaw) > MAX_YAW_DEGREES || abs(face.pitch) > MAX_PITCH_DEGREES) return FaceIssue.NOT_FRONTAL
        return null
    }
}
