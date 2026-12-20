package com.example.cleanchecknative.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FaceQualityTest {
    private val width = 1000

    // 화면 가운데의 정면 얼굴(폭 20%)
    private fun face(left: Int = 400, right: Int = 600, yaw: Float = 0f, pitch: Float = 0f) =
        FaceBox(left = left, top = 300, right = right, bottom = 550, yaw = yaw, pitch = pitch)

    @Test
    fun `가운데의 정면 얼굴 하나면 통과한다`() {
        assertNull(FaceQuality.check(listOf(face()), width))
    }

    @Test
    fun `얼굴이 없거나 둘 이상이면 그 이유를 알린다`() {
        assertEquals(FaceIssue.NO_FACE, FaceQuality.check(emptyList(), width))
        assertEquals(FaceIssue.MANY_FACES, FaceQuality.check(listOf(face(), face(left = 100, right = 250)), width))
    }

    @Test
    fun `얼굴이 작거나 옆으로 치우치면 그 이유를 알린다`() {
        assertEquals(FaceIssue.TOO_SMALL, FaceQuality.check(listOf(face(left = 490, right = 530)), width))
        // 얼굴 가운데가 화면 가운데에서 폭의 20% 넘게 벗어남
        assertEquals(FaceIssue.OFF_CENTER, FaceQuality.check(listOf(face(left = 650, right = 850)), width))
    }

    @Test
    fun `고개를 10도 넘게 돌리거나 숙이면 정면을 보라고 알린다`() {
        assertEquals(FaceIssue.NOT_FRONTAL, FaceQuality.check(listOf(face(yaw = 12f)), width))
        assertEquals(FaceIssue.NOT_FRONTAL, FaceQuality.check(listOf(face(pitch = -11f)), width))
        assertNull(FaceQuality.check(listOf(face(yaw = 9f, pitch = -9f)), width))
    }
}
