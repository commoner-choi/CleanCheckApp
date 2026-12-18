package com.example.cleanchecknative.ui.handwash

import com.example.cleanchecknative.coverage.HandSide.LEFT
import com.example.cleanchecknative.coverage.HandSide.RIGHT
import com.example.cleanchecknative.coverage.Point2
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class MovementDetectorTest {

    private val width = mapOf(LEFT to 150f, RIGHT to 150f)

    @Test
    fun `처음 보는 손은 움직인 것으로 본다`() {
        assertTrue(MovementDetector().update(mapOf(LEFT to Point2(100f, 100f)), width))
    }

    @Test
    fun `가만히 있는 손의 좌표 떨림은 움직임이 아니다`() {
        val detector = MovementDetector()
        val random = Random(3)
        detector.update(mapOf(LEFT to Point2(300f, 300f)), width)
        repeat(120) {
            val wrist = Point2(300f + random.nextGaussian().toFloat() * 3f, 300f + random.nextGaussian().toFloat() * 3f)
            assertFalse("frame $it", detector.update(mapOf(LEFT to wrist), width))
        }
    }

    @Test
    fun `손바닥 폭의 0점1배를 넘게 움직이면 움직임이고 그 자리가 새 기준이 된다`() {
        val detector = MovementDetector()
        detector.update(mapOf(LEFT to Point2(300f, 300f)), width)
        assertFalse(detector.update(mapOf(LEFT to Point2(314f, 300f)), width))
        assertTrue(detector.update(mapOf(LEFT to Point2(316f, 300f)), width))
        assertFalse(detector.update(mapOf(LEFT to Point2(320f, 300f)), width))
    }

    @Test
    fun `한 손만 움직여도 움직임이다`() {
        val detector = MovementDetector()
        detector.update(mapOf(LEFT to Point2(300f, 300f), RIGHT to Point2(600f, 300f)), width)
        assertTrue(detector.update(mapOf(LEFT to Point2(300f, 300f), RIGHT to Point2(600f, 340f)), width))
    }
}
