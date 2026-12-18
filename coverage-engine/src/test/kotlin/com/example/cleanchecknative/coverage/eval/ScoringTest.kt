package com.example.cleanchecknative.coverage.eval

import com.example.cleanchecknative.coverage.ActionObservation
import com.example.cleanchecknative.coverage.CoverageJudge
import com.example.cleanchecknative.coverage.CoverageSnapshot
import com.example.cleanchecknative.coverage.FrameObservation
import com.example.cleanchecknative.coverage.HandSide.LEFT
import com.example.cleanchecknative.coverage.HandSide.RIGHT
import com.example.cleanchecknative.coverage.Region
import com.example.cleanchecknative.coverage.Regions
import com.example.cleanchecknative.coverage.Surface.BACK
import com.example.cleanchecknative.coverage.Surface.PALM
import com.example.cleanchecknative.coverage.frame
import com.example.cleanchecknative.coverage.syntheticHand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScoringTest {

    @Test
    fun `금지 칠함과 누락을 센다`() {
        val scenario = Scenario("S", "테스트", Regions.of(LEFT, PALM, 0..4), Regions.of(RIGHT, BACK, 0..1))
        val cleansed = setOf(Region(LEFT, PALM, 0), Region(LEFT, PALM, 1), Region(RIGHT, BACK, 0))
        assertEquals(Score(falsePainted = 1, missed = 3), score(cleansed, scenario))
    }

    @Test
    fun `다시 돌리면 마지막 결과를 쓴다`() {
        val painted = setOf(Region(LEFT, PALM, 7))
        val judge = object : CoverageJudge {
            override val version = 0
            var frames = 0
            override fun onFrame(observation: FrameObservation): CoverageSnapshot {
                frames++
                val cleansed = if (frames >= 2) painted else emptySet()
                return CoverageSnapshot(cleansed, emptyMap(), null, emptyMap())
            }
        }
        assertEquals(painted, replay(judge, listOf(frame(0), frame(33))))
        assertEquals(emptySet<Region>(), replay(judge, emptyList()))
    }

    @Test
    fun `두 손 프레임 중 동작 분류가 유효했던 비율을 센다`() {
        val a = syntheticHand(400f, 600f, 150f, "Left")
        val b = syntheticHand(600f, 600f, 150f, "Right")
        val frames = listOf(
            frame(1000, a, b, action = ActionObservation(0, 0.9f, 1000)),
            frame(1033, a, b, action = ActionObservation(1, 0.9f, 933)),
            frame(1066, a, b, action = ActionObservation(1, 0.9f, 666)), // 400ms 전 결과: 무효
            frame(1099, a, b, action = ActionObservation(1, 0.3f, 1099)), // 신뢰도 부족: 무효
            frame(1132, a, action = ActionObservation(0, 0.9f, 1132)), // 한 손 프레임은 세지 않는다
        )
        assertEquals(0.5f, validStepShare(frames)!!, 1e-6f)
        assertNull(validStepShare(listOf(frame(0, a))))
    }
}
