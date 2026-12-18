package com.example.cleanchecknative.domain

import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 카메라 프레임을 MediaPipe VIDEO 모드에 넣는 규칙.
 *
 * VIDEO 모드는 앞 프레임에서 찾은 손 위치로 다음 프레임을 추적하므로, 프레임이 순서대로 들어가야 한다.
 * - 한 번에 한 프레임만 처리한다. 처리 중에 들어온 프레임은 버린다.
 *   그래서 결과가 프레임 순서대로 나오고, 처리가 카메라보다 느려도 밀린 프레임이 쌓이지 않는다.
 * - 타임스탬프는 직전보다 커야 하므로, 시계 값이 같거나 작으면 직전 값 + 1을 쓴다.
 */
class VideoFrameGate<F, R>(
    private val executor: Executor,
    private val clockMs: () -> Long,
    private val detect: (frame: F, timestampMs: Long) -> R,
    private val onResult: (frame: F, result: R) -> Unit,
) {
    private val inFlight = AtomicBoolean(false)

    // inFlight를 차지한 호출만 읽고 쓴다.
    private var lastTimestampMs = Long.MIN_VALUE

    /** 처리하도록 넘겼으면 true, 이전 프레임을 아직 처리 중이거나 실행기가 거부해 버렸으면 false. */
    fun submit(frame: F): Boolean {
        if (!inFlight.compareAndSet(false, true)) return false
        val timestampMs = nextTimestampMs()
        try {
            executor.execute {
                try {
                    onResult(frame, detect(frame, timestampMs))
                } finally {
                    inFlight.set(false)
                }
            }
        } catch (e: RejectedExecutionException) {
            inFlight.set(false)
            return false
        }
        return true
    }

    private fun nextTimestampMs(): Long {
        val now = clockMs()
        val next = if (now > lastTimestampMs) now else lastTimestampMs + 1
        lastTimestampMs = next
        return next
    }
}
