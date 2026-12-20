package com.example.cleanchecknative.coverage

import com.example.cleanchecknative.coverage.HandGeometry.contains
import com.example.cleanchecknative.coverage.HandGeometry.isUsable
import com.example.cleanchecknative.coverage.HandGeometry.palmCenter
import com.example.cleanchecknative.coverage.HandGeometry.palmWidth
import com.example.cleanchecknative.coverage.HandGeometry.toPixels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandGeometryTest {

    private val hand = syntheticHand(500f, 600f, 150f, "Left")
    private val pts = toPixels(hand, 1000, 1000)
    private val r = 0.15f * 150f

    @Test
    fun `toPixels는 가로와 세로를 따로 곱한다`() {
        val h = HandObservation(List(21) { Point3(0.1f, 0.2f, 0f) }, emptyList(), "Left", 1f)
        assertEquals(Point2(128f, 144f), toPixels(h, 1280, 720)[0])
    }

    @Test
    fun `손바닥 폭은 5번과 17번 사이 거리다`() {
        assertEquals(150f, palmWidth(pts), 0.5f)
    }

    @Test
    fun `손바닥 중심은 영역 안이다`() {
        assertTrue(contains(pts, r, palmCenter(pts)))
    }

    @Test
    fun `손가락 선분 두께 안은 영역 안이다`() {
        // 중지 10–11 선분(x = -0.17)에서 손바닥 폭의 0.1만큼 옆
        assertTrue(contains(pts, r, Point2(500f - 0.17f * 150 + 0.1f * 150, 600f - 1.56f * 150)))
    }

    @Test
    fun `벌린 손가락 사이는 영역 밖이다`() {
        // 검지와 중지 사이. 볼록 껍질이었다면 안쪽으로 판정됐을 점이다.
        assertFalse(contains(pts, r, Point2(500f - 0.375f * 150, 600f - 1.66f * 150)))
    }

    @Test
    fun `관절이 21개가 아니거나 한 점에 몰린 손은 쓰지 않는다`() {
        assertFalse(isUsable(pts.take(20)))
        assertFalse(isUsable(List(21) { Point2(5f, 5f) }))
        assertTrue(isUsable(pts))
    }

    @Test
    fun `손 크기는 손바닥 폭과 길이 중 큰 값이라 손을 옆으로 세워도 크게 줄지 않는다`() {
        val flat = toPixels(syntheticHand(500f, 600f, 150f, "Left"), 1000, 1000)
        val turned = flat.map { Point2(500f + (it.x - 500f) * 0.6f, it.y) }
        assertEquals(90f, HandGeometry.palmWidth(turned), 0.1f)
        assertTrue(HandGeometry.handSize(turned) / HandGeometry.handSize(flat) > 0.9f)
    }
}
