package com.example.cleanchecknative.ui.handwash

import com.example.cleanchecknative.coverage.Region
import com.example.cleanchecknative.coverage.WhoSteps

/** WHO 단계별 화면 이름과 안내 문구. 순서는 동작 분류 라벨(0–5)과 같다. */
data class StepGuide(val name: String, val recommendationText: String)

/**
 * 손씻기 화면의 안내 문구를 정한다.
 * 안드로이드에 의존하지 않으므로 JVM 테스트(WashGuideTest)로 확인한다.
 */
object WashGuide {
    const val WAITING_MESSAGE = "손을 화면에 보여주세요."
    const val START_MESSAGE = "손씻기를 시작합니다!"

    /** 시작 문구를 보여 주는 시간. 짧은 문구를 읽을 만큼만 보여 주고 바로 단계 안내로 넘어간다. */
    const val START_MESSAGE_MS = 1500L

    val STEP_GUIDES = listOf(
        StepGuide("손바닥", "손바닥끼리 문질러 주세요"),
        StepGuide("손등", "손등과 손가락 사이를 문질러 주세요"),
        StepGuide("손가락 사이", "손깍지를 끼고 문질러 주세요"),
        StepGuide("손가락 등", "손가락 등을 반대 손바닥에 문질러 주세요"),
        StepGuide("엄지", "엄지를 돌리며 문질러 주세요"),
        StepGuide("손끝", "손끝을 반대 손바닥에 돌리며 문질러 주세요"),
    )

    /**
     * @param msSinceStart 손씻기를 시작한 손 프레임부터 이번 손 프레임까지의 시간. 시작 전이면 null.
     * @param performedSteps 판정 엔진이 이미 했다고 본 단계. 덜 된 단계가 동점일 때 아직 안 한 단계를 안내한다.
     */
    fun message(msSinceStart: Long?, cleansed: Set<Region>, performedSteps: Set<Int>): String = when {
        msSinceStart == null -> WAITING_MESSAGE
        msSinceStart < START_MESSAGE_MS -> START_MESSAGE
        else -> STEP_GUIDES[WhoSteps.weakestStep(cleansed, performedSteps)].recommendationText
    }
}
