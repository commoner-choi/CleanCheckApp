package com.example.cleanchecknative.coverage

/**
 * 테스트용 손 모양. 손바닥 폭(관절 5–17 거리)이 1이고, 원점은 손목, y는 화면 아래쪽이 양수다.
 * 이 모양을 왼손으로 넣으면 손바닥이 카메라를 향한 것으로 판정된다.
 */
val TEMPLATE: List<Pair<Float, Float>> = listOf(
    0f to 0f,
    -0.35f to -0.15f, -0.6f to -0.35f, -0.8f to -0.55f, -0.95f to -0.75f,
    -0.5f to -0.9f, -0.55f to -1.3f, -0.58f to -1.6f, -0.6f to -1.85f,
    -0.17f to -0.95f, -0.17f to -1.4f, -0.17f to -1.72f, -0.17f to -2.0f,
    0.17f to -0.93f, 0.2f to -1.33f, 0.22f to -1.63f, 0.24f to -1.88f,
    0.5f to -0.9f, 0.58f to -1.2f, 0.63f to -1.42f, 0.67f to -1.6f,
)

/** 손목을 (wristX, wristY) 픽셀에 두고 scalePx만큼 키운 손. mirrored면 좌우를 뒤집는다. */
fun syntheticHand(
    wristX: Float,
    wristY: Float,
    scalePx: Float,
    handedness: String,
    mirrored: Boolean = false,
    width: Int = 1000,
    height: Int = 1000,
): HandObservation {
    val sign = if (mirrored) -1f else 1f
    val landmarks = TEMPLATE.map { (tx, ty) ->
        Point3((wristX + scalePx * tx * sign) / width, (wristY + scalePx * ty) / height, 0f)
    }
    val world = TEMPLATE.map { (tx, ty) -> Point3(tx * sign * 0.08f, ty * 0.08f, 0f) }
    return HandObservation(landmarks, world, handedness, 0.95f)
}

/** 1000x1000 이미지의 한 프레임. */
fun frame(t: Long, vararg hands: HandObservation, action: ActionObservation? = null): FrameObservation =
    FrameObservation(t, 1000, 1000, hands.toList(), action)
