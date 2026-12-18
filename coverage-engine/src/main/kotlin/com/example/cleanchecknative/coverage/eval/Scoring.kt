package com.example.cleanchecknative.coverage.eval

import com.example.cleanchecknative.coverage.CoverageConfig
import com.example.cleanchecknative.coverage.CoverageEngine
import com.example.cleanchecknative.coverage.CoverageJudge
import com.example.cleanchecknative.coverage.FrameObservation
import com.example.cleanchecknative.coverage.Region

/** falsePainted: 칠하면 안 되는 부위가 칠해진 수(가장 중요), missed: 칠해져야 할 부위가 빠진 수 */
data class Score(val falsePainted: Int, val missed: Int)

fun score(cleansed: Set<Region>, scenario: Scenario): Score =
    Score(
        falsePainted = (cleansed intersect scenario.mustNotPaint).size,
        missed = (scenario.mustPaint - cleansed).size,
    )

/** 녹화된 관찰을 처음부터 판정에 넣고, 마지막 프레임까지 칠해진 부위를 돌려준다. */
fun replay(judge: CoverageJudge, frames: List<FrameObservation>): Set<Region> {
    var cleansed: Set<Region> = emptySet()
    frames.forEach { cleansed = judge.onFrame(it).cleansed }
    return cleansed
}

/**
 * 두 손이 보인 프레임 중 동작 분류(WHO 단계)가 유효했던 비율. 두 손 프레임이 없으면 null.
 * 이 값이 낮으면 새 판정은 WHO 단계 표 대신 위/아래 손 규칙으로만 칠한 것이다(동작 분류가 느리거나 시각이 어긋난 경우).
 */
fun validStepShare(frames: List<FrameObservation>, config: CoverageConfig = CoverageConfig()): Float? {
    val twoHands = frames.filter { it.hands.size >= 2 }
    if (twoHands.isEmpty()) return null
    return twoHands.count { CoverageEngine.validStep(it.action, it.timestampMs, config) != null }.toFloat() / twoHands.size
}
