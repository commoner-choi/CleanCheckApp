package com.example.cleanchecknative.coverage

/** MediaPipe 랜드마크 한 점. 이미지 좌표면 x, y는 0..1로 정규화된 값이다. */
data class Point3(val x: Float, val y: Float, val z: Float)

/** 한 프레임에서 감지된 손 하나. */
data class HandObservation(
    /** 21개, 이미지 너비/높이로 정규화한 좌표 */
    val landmarks: List<Point3>,
    /** 21개, 손 중심 기준 미터 단위 좌표 */
    val worldLandmarks: List<Point3>,
    /** MediaPipe가 준 좌우 라벨("Left"/"Right") */
    val handedness: String,
    val handednessScore: Float,
)

/** 동작 분류(YOLO) 결과. frameTimestampMs는 이 결과가 나온 프레임의 시각이다. */
data class ActionObservation(val classId: Int, val confidence: Float, val frameTimestampMs: Long)

/** 판정 엔진의 입력 한 건. 엔진은 timestampMs만 시계로 쓴다. */
data class FrameObservation(
    val timestampMs: Long,
    val imageWidth: Int,
    val imageHeight: Int,
    val hands: List<HandObservation>,
    val action: ActionObservation?,
)
