package com.example.cleanchecknative.ui.handwash

import com.example.cleanchecknative.coverage.RubIssue

/**
 * 판정 엔진이 알려 준 '칠할 수 없는 자세'(RubIssue)를 안내 문구로 보여 줄지 정한다.
 * 같은 문제가 delayMs 이상 이어질 때만 돌려준다. 단계를 바꾸며 잠깐 손을 떼는 정도로는 문구가 바뀌지 않게 하려는 것이다.
 * 문제가 풀리면 바로 null을 돌려준다.
 * 안드로이드에 의존하지 않으므로 JVM 테스트(PostureHintTest)로 확인한다.
 */
class PostureHint(private val delayMs: Long = DELAY_MS) {
    private var current: RubIssue? = null
    private var sinceMs = 0L

    /** frameMs는 손 프레임의 시각(단조 증가). */
    fun update(frameMs: Long, issue: RubIssue?): RubIssue? {
        if (issue != current) {
            current = issue
            sinceMs = frameMs
        }
        return if (issue != null && frameMs - sinceMs >= delayMs) issue else null
    }

    fun reset() {
        current = null
    }

    companion object {
        /** 설계자가 정한 값. 손을 바꿔 잡는 1초 남짓보다 길고, 안내가 늦었다고 느끼지 않을 만큼 짧게 잡았다. */
        const val DELAY_MS = 2000L
    }
}
