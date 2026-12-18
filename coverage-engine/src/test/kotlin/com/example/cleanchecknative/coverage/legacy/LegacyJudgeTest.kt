package com.example.cleanchecknative.coverage.legacy

import com.example.cleanchecknative.coverage.ActionObservation
import com.example.cleanchecknative.coverage.HandSide.LEFT
import com.example.cleanchecknative.coverage.Region
import com.example.cleanchecknative.coverage.Regions
import com.example.cleanchecknative.coverage.Surface.PALM
import com.example.cleanchecknative.coverage.frame
import com.example.cleanchecknative.coverage.syntheticHand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 예전 판정이 느슨했다는 것을 고정하는 특성 테스트. 새 엔진은 같은 입력에서 칠하지 않는다(CoverageEngineTest). */
class LegacyJudgeTest {

    @Test
    fun `예전 판정은 겹쳐 두기만 해도 0점05초 뒤에 칠한다`() {
        val a = syntheticHand(500f, 600f, 150f, "Left")
        val b = syntheticHand(500f, 666f, 240f, "Right")
        val judge = LegacyJudge()
        val last = listOf(0L, 33L, 66L, 99L).map { judge.onFrame(frame(it, a, b)) }.last()
        assertTrue(last.cleansed.isNotEmpty())
    }

    @Test
    fun `예전 판정은 손이 없어도 동작 분류만으로 손바닥을 칠한다`() {
        val judge = LegacyJudge()
        val snapshots = (0 until 5).map { i -> judge.onFrame(frame(i * 33L, action = ActionObservation(0, 0.9f, i * 33L))) }
        assertEquals(emptySet<Region>(), snapshots[3].cleansed)
        assertTrue(snapshots[4].cleansed.containsAll(Regions.of(LEFT, PALM, (0..20) - setOf(4, 8, 12, 16, 20))))
    }

    @Test
    fun `예전 판정의 버전은 1이다`() {
        assertEquals(1, LegacyJudge().version)
    }
}
