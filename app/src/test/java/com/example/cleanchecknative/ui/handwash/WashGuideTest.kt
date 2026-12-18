package com.example.cleanchecknative.ui.handwash

import com.example.cleanchecknative.coverage.HandSide.LEFT
import com.example.cleanchecknative.coverage.HandSide.RIGHT
import com.example.cleanchecknative.coverage.Regions
import com.example.cleanchecknative.coverage.Surface.BACK
import com.example.cleanchecknative.coverage.Surface.PALM
import com.example.cleanchecknative.coverage.WhoSteps
import org.junit.Assert.assertEquals
import org.junit.Test

class WashGuideTest {

    @Test
    fun `시작 전에는 손을 보여 달라고 한다`() {
        assertEquals("손을 화면에 보여주세요.", WashGuide.message(null, emptySet(), emptySet()))
    }

    @Test
    fun `시작하고 1점5초 동안은 시작 문구를 보여 준다`() {
        assertEquals("손씻기를 시작합니다!", WashGuide.message(0, emptySet(), emptySet()))
        assertEquals("손씻기를 시작합니다!", WashGuide.message(1499, emptySet(), emptySet()))
    }

    @Test
    fun `그 뒤에는 가장 덜 된 단계를 안내한다`() {
        assertEquals("손바닥끼리 문질러 주세요", WashGuide.message(1500, emptySet(), emptySet()))
    }

    @Test
    fun `손바닥끼리를 했으면 손깍지를 안내한다`() {
        val tipsAndThumbs = WhoSteps.THUMB + WhoSteps.TIPS
        val cleansed = Regions.of(LEFT, BACK, 0..20) + Regions.of(RIGHT, BACK, 0..20) +
            Regions.of(LEFT, PALM, tipsAndThumbs) + Regions.of(RIGHT, PALM, tipsAndThumbs)
        assertEquals("손깍지를 끼고 문질러 주세요", WashGuide.message(5000, cleansed, setOf(0)))
    }

    @Test
    fun `단계 이름과 안내 문구는 계획에서 정한 그대로다`() {
        assertEquals(6, WashGuide.STEP_GUIDES.size)
        assertEquals(StepGuide("손가락 등", "손가락 등을 반대 손바닥에 문질러 주세요"), WashGuide.STEP_GUIDES[3])
        assertEquals(StepGuide("손끝", "손끝을 반대 손바닥에 돌리며 문질러 주세요"), WashGuide.STEP_GUIDES[5])
    }
}
