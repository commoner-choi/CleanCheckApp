package com.example.cleanchecknative.ui.handwash

/** 손씻기가 끝난 이유. message는 끝난 뒤 화면에 남기는 문구다. */
enum class WashEndReason(val message: String) {
    /** 84개 부위를 모두 칠했다. */
    COMPLETE("모든 부위를 닦았습니다!"),
    /** 제한 시간이 다 됐다. */
    TIME_UP("손씻기 완료!"),
    /** 손은 보이지만 움직이지 않았다. */
    STILL("움직임이 없어 손씻기를 끝냈습니다."),
    /** 손이 보이지 않았다. */
    GONE("손이 보이지 않아 손씻기를 끝냈습니다."),
}

/**
 * 손씻기 화면의 시작과 끝(움직임이나 손이 끊겨 끝나는 경우)을 정한다.
 * 시각은 모두 같은 시계(손 프레임 시각, SystemClock.uptimeMillis)를 쓴다.
 * 안드로이드에 의존하지 않으므로 JVM 테스트(WashSessionTest)로 확인한다.
 *
 * - 시작: 두 손(minStartHands)이 startAfterMs 동안 이어 보여야 한다. 한 손이 잠깐 지나가는 것으로는 시작하지 않는다.
 *   두 손이 startGapMs 넘게 끊기면 처음부터 다시 잰다(한두 프레임 끊기는 것은 이어 본다).
 * - 끝: 손이 goneEndMs 동안 보이지 않거나(GONE), 손은 보이지만 stillEndMs 동안 움직이지 않으면(STILL) 끝낸다.
 *   손을 내리면 끝내는 것이 자연스러우므로 GONE을 더 짧게 둔다.
 *
 * 값은 설계자가 정한 값이다. 예전 규칙(손 하나로 시작, 손이 없거나 멈추고 2초면 끝)은 소독제를 더 짜러
 * 고개를 돌리거나 화면을 읽느라 잠깐 멈춰도 끝나 버려, 거의 0%인 기록이 그대로 저장됐다.
 */
class WashSession(
    private val minStartHands: Int = 2,
    private val startAfterMs: Long = 500,
    private val startGapMs: Long = 300,
    private val stillEndMs: Long = 5000,
    private val goneEndMs: Long = 3000,
    private val warnMs: Long = 2000,
) {
    private var startedAtMs: Long? = null
    private var bothSinceMs: Long? = null
    private var lastBothMs = 0L
    private var lastHandMs = 0L
    private var lastMoveMs = 0L

    val isStarted: Boolean get() = startedAtMs != null

    /**
     * 손 프레임마다 부른다. handCount는 이번 프레임에 보인 손의 수, moved는 무동작 판정(MovementDetector) 결과.
     * 이번 프레임에 손씻기를 시작해야 하면 true를 한 번 돌려준다.
     */
    fun onFrame(nowMs: Long, handCount: Int, moved: Boolean): Boolean {
        if (startedAtMs != null) {
            if (handCount > 0) lastHandMs = nowMs
            if (moved) lastMoveMs = nowMs
            return false
        }
        if (handCount < minStartHands) return false
        val since = bothSinceMs
        if (since == null || nowMs - lastBothMs > startGapMs) bothSinceMs = nowMs
        lastBothMs = nowMs
        if (nowMs - bothSinceMs!! < startAfterMs) return false
        startedAtMs = nowMs
        lastHandMs = nowMs
        lastMoveMs = nowMs
        return true
    }

    /** 손이 끊기거나 움직임이 없어 끝내야 하면 그 이유. 시작 전이거나 계속하면 null. */
    fun idleEnd(nowMs: Long): WashEndReason? {
        if (startedAtMs == null) return null
        return when {
            nowMs - lastHandMs >= goneEndMs -> WashEndReason.GONE
            nowMs - lastMoveMs >= stillEndMs -> WashEndReason.STILL
            else -> null
        }
    }

    /** idleEnd로 끝나기까지 남은 시간이 warnMs 이하이면 그 시간, 아니면 null. 안내 문구의 카운트다운에 쓴다. */
    fun msUntilIdleEnd(nowMs: Long): Long? {
        if (startedAtMs == null) return null
        val left = minOf(goneEndMs - (nowMs - lastHandMs), stillEndMs - (nowMs - lastMoveMs))
        return left.coerceAtLeast(0).takeIf { it <= warnMs }
    }

    fun reset() {
        startedAtMs = null
        bothSinceMs = null
    }

    companion object {
        /**
         * 평가용 빌드: 손이 처음 보이는 프레임에 시작한다. 녹화 대본에는 한 손만 보이는 S00이 있고,
         * 대본마다 세션 하나를 녹화하므로 시작이 늦어지면 관찰 기록 앞부분이 빠진다(docs/eval/scenarios.md).
         */
        fun forEvaluation(): WashSession = WashSession(minStartHands = 1, startAfterMs = 0)
    }
}
