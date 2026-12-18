package com.example.cleanchecknative.coverage

import com.example.cleanchecknative.coverage.HandSide.LEFT
import com.example.cleanchecknative.coverage.HandSide.RIGHT
import com.example.cleanchecknative.coverage.Surface.BACK
import com.example.cleanchecknative.coverage.Surface.PALM
import com.example.cleanchecknative.coverage.WhoSteps.creditable
import com.example.cleanchecknative.coverage.WhoSteps.targetRegions
import com.example.cleanchecknative.coverage.WhoSteps.weakestStep
import org.junit.Assert.assertEquals
import org.junit.Test

class WhoStepsTest {

    private val config = CoverageConfig()
    private val facingPalm = mapOf(LEFT to PALM, RIGHT to PALM)
    private fun w(left: Float, right: Float) = mapOf(LEFT to left, RIGHT to right)
    private fun sides(left: Set<Int>, right: Set<Int>) = mapOf(LEFT to left, RIGHT to right)
    private fun r(hand: HandSide, surface: Surface, vararg indices: Int) = Regions.of(hand, surface, indices.toList())

    @Test
    fun `손등 단계는 위 손 손바닥과 아래 손 손등만 쌓는다`() {
        val rubbing = sides(setOf(0, 5), setOf(0, 9))
        val result = creditable(1, rubbing, rubbing, w(160f, 150f), facingPalm, config)
        assertEquals(r(LEFT, PALM, 0, 5) + r(RIGHT, BACK, 0, 9), result)
    }

    @Test
    fun `위 손을 가를 수 없으면 손등 단계도 쌓지 않는다`() {
        val rubbing = sides(setOf(0, 5), setOf(0, 9))
        assertEquals(emptySet<Region>(), creditable(1, rubbing, rubbing, w(152f, 150f), facingPalm, config))
    }

    @Test
    fun `손가락 등 단계는 안쪽 손의 손가락 손등만 쌓는다`() {
        val contact = sides(setOf(0, 6, 7, 8, 10, 11), setOf(0, 5, 6, 7))
        val rubbing = sides(setOf(0, 6, 7, 8), setOf(0, 5))
        val result = creditable(3, contact, rubbing, w(150f, 150f), facingPalm, config)
        assertEquals(r(LEFT, BACK, 6, 7, 8) + r(RIGHT, PALM, 0, 5), result)
    }

    @Test
    fun `손끝 단계의 바깥 손은 손바닥 몸통만 쌓는다`() {
        val contact = sides(WhoSteps.TIPS, setOf(0, 5, 8, 9))
        val rubbing = sides(emptySet(), setOf(0, 5, 8, 9))
        val result = creditable(5, contact, rubbing, w(150f, 150f), facingPalm, config)
        assertEquals(r(RIGHT, PALM, 0, 5, 9), result)
    }

    @Test
    fun `안쪽 손이 동점이면 쌓지 않는다`() {
        val contact = sides(setOf(1, 2), setOf(3, 4))
        assertEquals(emptySet<Region>(), creditable(4, contact, contact, w(150f, 150f), facingPalm, config))
    }

    @Test
    fun `동작 분류가 없으면 위 손은 카메라 반대 면, 아래 손은 카메라 쪽 면이다`() {
        val rubbing = sides(setOf(5), setOf(5))
        val facing = mapOf(LEFT to BACK, RIGHT to PALM)
        val result = creditable(null, rubbing, rubbing, w(160f, 150f), facing, config)
        assertEquals(r(LEFT, PALM, 5) + r(RIGHT, PALM, 5), result)
    }

    @Test
    fun `단계별 목표 부위 수`() {
        assertEquals(listOf(42, 42, 42, 24, 16, 16), (0..5).map { targetRegions(it).size })
        assertEquals(targetRegions(0), targetRegions(2))
    }

    @Test
    fun `가장 덜 된 단계`() {
        assertEquals(1, weakestStep(targetRegions(0)))
        assertEquals(0, weakestStep(emptySet()))
    }

    @Test
    fun `덜 된 단계가 동점이면 아직 하지 않은 단계를 고른다`() {
        // 손등, 엄지, 손끝은 다 칠해지고 손바닥은 일부만 칠해져 1단계(손바닥)와 3단계(손깍지)가 동점이다.
        val tipsAndThumbs = WhoSteps.THUMB + WhoSteps.TIPS
        val cleansed = Regions.of(LEFT, BACK, 0..20) + Regions.of(RIGHT, BACK, 0..20) +
            Regions.of(LEFT, PALM, tipsAndThumbs) + Regions.of(RIGHT, PALM, tipsAndThumbs)
        assertEquals(0, weakestStep(cleansed))
        assertEquals(2, weakestStep(cleansed, performedSteps = setOf(0)))
        assertEquals(0, weakestStep(cleansed, performedSteps = setOf(0, 2)))
    }
}
