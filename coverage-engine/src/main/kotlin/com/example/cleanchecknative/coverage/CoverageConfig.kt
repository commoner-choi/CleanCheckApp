package com.example.cleanchecknative.coverage

/**
 * 판정 기준값을 한곳에 모은다(설계 5.7). 값은 초기값이며 평가 녹화 A 묶음으로 맞춘다.
 * 길이 비율은 모두 손바닥 폭(관절 5–17 거리) 단위다.
 */
data class CoverageConfig(
    /** 부위를 칠하는 누적 문지름 시간 */
    val dwellToPaintMs: Long = 1000,
    /** 한 프레임에서 더하는 시간 간격의 상한 */
    val maxFrameGapMs: Long = 200,
    /** 움직임을 보는 구간 길이 */
    val motionWindowMs: Long = 300,
    /**
     * 구간이 이보다 적은 표본만 담으면 더 오래된 표본까지 쓴다(maxMotionWindowMs까지).
     * 손 인식이 느린 태블릿(초당 약 3프레임 미만)에서도 움직임을 볼 수 있게 하려는 것이다.
     */
    val minMotionSamples: Int = 3,
    /** 움직임을 볼 때 쓰는 가장 오래된 표본의 나이 상한 */
    val maxMotionWindowMs: Long = 1000,
    /**
     * 구간 안 상대 위치를 감싸는 상자의 대각선 최소값.
     * 표본이 4개 이상이면 축마다 가장 큰 값과 가장 작은 값을 하나씩 빼고 상자를 만든다. 한 프레임만 튄 좌표로 움직였다고 보지 않기 위해서다.
     */
    val minRelativeMotion: Float = 0.10f,
    /** 두 손이 같은 거리에 있다고 보는 손 크기(HandGeometry.handSize) 비율의 최대값 */
    val maxHandSizeRatio: Float = 1.35f,
    /** 큰 손을 '위 손'(카메라에 가까운 손)으로 정하는 손 크기 비율의 최소값 */
    val minTopHandSizeRatio: Float = 1.05f,
    /** 손가락 선분 두께(반지름) */
    val fingerRadiusRatio: Float = 0.15f,
    /** 동작 분류 결과를 쓰는 최소 신뢰도 */
    val minActionConfidence: Float = 0.5f,
    /** 동작 분류 결과와 손 프레임의 최대 시간 차 */
    val actionMaxAgeMs: Long = 300,
    /** 트랙을 이만큼 놓치면 MediaPipe 라벨로 다시 정한다 */
    val trackReacquireMs: Long = 500,
    /**
     * 한쪽 손 트랙만 최근일 때, 혼자 보인 손이 그 트랙의 마지막 손목에서 손바닥 폭의 이 배수 안에 있어야 같은 손으로 본다.
     * 더 멀면 오래 안 보이던 다른 손이 돌아온 것일 수 있으므로 MediaPipe 라벨로 정한다.
     */
    val trackMaxJumpPalmWidths: Float = 1.5f,
    /**
     * 짝짓기 후보들의 거리 차가 손바닥 폭의 이 배수보다 작으면 거리로 정하지 않고 MediaPipe 라벨을 따른다.
     * 혼자 보인 손을 두 트랙 중 어디에 붙일지, 함께 보인 두 손을 그대로 짝지을지 바꿔 짝지을지 정할 때 쓴다.
     * 손바닥을 포개면 두 손목이 거의 같은 자리에 있어 거리만으로는 어느 손인지 알 수 없다.
     */
    val trackAmbiguityPalmWidths: Float = 0.5f,
    /** 손바닥/손등 방향은 반대 판정이 이만큼 연속돼야 바꾼다 */
    val orientationConfirmFrames: Int = 6,
    /** MediaPipe 좌우 라벨을 뒤집어 읽을지. 태블릿에서 확인해 정한다(설계 5.2) */
    val swapHandednessLabel: Boolean = false,
    /** 사라지기 직전 프레임에 다른 손 영역 안에 있던 관절이 이만큼 이상이어야 그 손을 붙잡아 둔다(설계 5.9) */
    val occlusionHoldMinContactPoints: Int = 5,
    /** 보이는 손이 붙잡은 손과 이보다 오래 겹치지 않으면 붙잡기를 끝낸다 */
    val occlusionReleaseMs: Long = 500,
    /** 한 번 붙잡아 둘 수 있는 최대 시간. 손이 실제로 빠졌을 때 잘못 쌓일 수 있는 시간의 상한이다 */
    val occlusionMaxHoldMs: Long = 5000,
)
