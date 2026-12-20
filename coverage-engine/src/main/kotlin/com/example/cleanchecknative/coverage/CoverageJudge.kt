package com.example.cleanchecknative.coverage

/** 한 프레임을 처리한 뒤의 판정 결과. */
data class CoverageSnapshot(
    /** 지금까지 칠해진 부위 */
    val cleansed: Set<Region>,
    /** 손마다 카메라를 향한 면(화면 표시용) */
    val facingCamera: Map<HandSide, Surface>,
    /** 이번 프레임에 쓴 WHO 단계(0..5), 없으면 null */
    val activeStep: Int?,
    /** 이번 프레임에 보인 손의 손목 픽셀 위치 */
    val wristsPx: Map<HandSide, Point2>,
    /** 두 손이 보이는 동안 동작 분류가 dwellToPaintMs 이상 쌓인 WHO 단계(안내 문구용) */
    val performedSteps: Set<Int> = emptySet(),
    /** 이번 프레임에 보인 손의 손바닥 폭(관절 5–17 거리, 픽셀). 화면이 거리와 상관없는 기준을 쓸 때 쓴다. */
    val palmWidthsPx: Map<HandSide, Float> = emptyMap(),
    /** 다른 손 아래로 사라져 마지막 모습을 붙잡아 둔 손(설계 5.9). 없으면 null. */
    val heldSide: HandSide? = null,
)

/** 부위 판정. 새 판정(CoverageEngine)과 예전 판정(LegacyJudge)이 같은 녹화본으로 비교되도록 같은 모양을 쓴다. */
interface CoverageJudge {
    val version: Int
    fun onFrame(observation: FrameObservation): CoverageSnapshot
}
