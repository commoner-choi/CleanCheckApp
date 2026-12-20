package com.example.cleanchecknative.ui.handwash

import com.example.cleanchecknative.coverage.Region
import com.example.cleanchecknative.coverage.RubIssue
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
    const val ONE_HAND_MESSAGE = "두 손이 모두 화면에 보이게 해 주세요"
    const val NOT_TOUCHING_MESSAGE = "두 손을 맞대고 문질러 주세요"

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
     *   시작 전에는 두 손이 보여야 시작하므로, 한 손만 보이면(hint == ONE_HAND) 바로 두 손을 보여 달라고 한다.
     * @param performedSteps 판정 엔진이 이미 했다고 본 단계. 덜 된 단계가 동점일 때 아직 안 한 단계를 안내한다.
     * @param hint 한동안 이어진 '칠할 수 없는 자세'(PostureHint가 거른 값). 있으면 단계 안내 대신 자세를 고쳐 준다.
     * @param endInMs 손이 끊기거나 움직임이 없어 끝나기까지 남은 시간(WashSession.msUntilIdleEnd). 있으면 무엇보다 먼저 알린다.
     */
    fun message(msSinceStart: Long?, cleansed: Set<Region>, performedSteps: Set<Int>, hint: RubIssue? = null, endInMs: Long? = null): String =
        guide(msSinceStart, cleansed, performedSteps, hint, endInMs).message

    /** message와 같은 규칙. 단계를 안내할 때는 그 단계 번호(0~5, STEP_GUIDES 순서)도 돌려준다. 화면이 단계 그림을 보여 주는 데 쓴다. */
    fun guide(msSinceStart: Long?, cleansed: Set<Region>, performedSteps: Set<Int>, hint: RubIssue? = null, endInMs: Long? = null): Guide = when {
        msSinceStart == null -> Guide(if (hint == RubIssue.ONE_HAND) ONE_HAND_MESSAGE else WAITING_MESSAGE)
        msSinceStart < START_MESSAGE_MS -> Guide(START_MESSAGE)
        endInMs != null -> Guide("계속하려면 손을 움직여 주세요 (${secondsLeft(endInMs)}초 뒤 종료)")
        hint == RubIssue.NO_HANDS -> Guide(WAITING_MESSAGE)
        hint == RubIssue.ONE_HAND -> Guide(ONE_HAND_MESSAGE)
        hint == RubIssue.NOT_TOUCHING -> Guide(NOT_TOUCHING_MESSAGE)
        else -> WhoSteps.weakestStep(cleansed, performedSteps).let { Guide(STEP_GUIDES[it].recommendationText, it) }
    }

    /** 화면에 보여 줄 안내 문구와, 단계를 안내할 때 그 단계 번호. */
    data class Guide(val message: String, val step: Int? = null)

    /** 남은 시간을 올림한 초. 0이 되기 전까지 '0초'를 보여 주지 않는다. */
    private fun secondsLeft(ms: Long): Long = maxOf(1L, (ms + 999) / 1000)
}
