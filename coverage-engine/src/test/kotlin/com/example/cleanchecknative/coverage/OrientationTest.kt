package com.example.cleanchecknative.coverage

import com.example.cleanchecknative.coverage.HandGeometry.toPixels
import com.example.cleanchecknative.coverage.HandSide.LEFT
import com.example.cleanchecknative.coverage.HandSide.RIGHT
import com.example.cleanchecknative.coverage.Surface.BACK
import com.example.cleanchecknative.coverage.Surface.PALM
import org.junit.Assert.assertEquals
import org.junit.Test

class OrientationTest {

    private val template = toPixels(syntheticHand(500f, 600f, 150f, "Left"), 1000, 1000)
    private val mirrored = toPixels(syntheticHand(500f, 600f, 150f, "Left", mirrored = true), 1000, 1000)

    @Test
    fun `템플릿을 왼손으로 넣으면 손바닥이 카메라를 향한다`() {
        assertEquals(PALM, rawFacing(LEFT, template))
    }

    @Test
    fun `반전한 템플릿을 오른손으로 넣으면 손바닥이 카메라를 향한다`() {
        assertEquals(PALM, rawFacing(RIGHT, mirrored))
    }

    @Test
    fun `반대 판정이 6번 연속 나와야 바뀐다`() {
        val estimator = OrientationEstimator(confirmFrames = 6)
        val results = (1..6).map { estimator.update(LEFT, mirrored) }
        assertEquals(listOf(PALM, PALM, PALM, PALM, PALM, BACK), results)
        assertEquals(BACK, estimator.current(LEFT))
        assertEquals(PALM, estimator.current(RIGHT))
    }
}
