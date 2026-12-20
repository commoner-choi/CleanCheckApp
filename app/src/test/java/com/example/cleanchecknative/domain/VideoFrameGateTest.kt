package com.example.cleanchecknative.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executor

class VideoFrameGateTest {

    /** 받은 작업을 바로 실행하지 않고 쌓아 둔다. 테스트에서 '아직 처리 중'인 순간을 붙잡기 위해 쓴다. */
    private class ManualExecutor : Executor {
        private val tasks = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) {
            tasks.addLast(command)
        }
        fun runNext() = tasks.removeFirst().run()
    }

    private val runNow = Executor { it.run() }

    @Test
    fun `이전 프레임을 처리하는 동안 들어온 프레임은 버리고 결과는 들어온 순서대로 전달한다`() {
        val executor = ManualExecutor()
        val detected = mutableListOf<String>()
        val delivered = mutableListOf<Pair<String, String>>()
        val gate = VideoFrameGate<String, String>(
            executor = executor,
            clockMs = { 0L },
            detect = { frame, _ -> detected += frame; "result-$frame" },
            onResult = { frame, result -> delivered += frame to result },
            onError = { _, error -> throw error },
        )

        assertTrue(gate.submit("f1"))
        assertFalse("f1을 처리하는 중이므로 f2는 버린다", gate.submit("f2"))
        executor.runNext()
        assertTrue(gate.submit("f3"))
        executor.runNext()

        assertEquals(listOf("f1", "f3"), detected)
        assertEquals(listOf("f1" to "result-f1", "f3" to "result-f3"), delivered)
    }

    @Test
    fun `시계가 멈추거나 거꾸로 가도 타임스탬프는 항상 직전보다 크다`() {
        val clock = ArrayDeque(listOf(100L, 100L, 90L, 150L))
        val timestamps = mutableListOf<Long>()
        val gate = VideoFrameGate<Int, Unit>(
            executor = runNow,
            clockMs = { clock.removeFirst() },
            detect = { _, timestampMs -> timestamps += timestampMs },
            onResult = { _, _ -> },
            onError = { _, error -> throw error },
        )

        repeat(4) { gate.submit(it) }

        assertEquals(listOf(100L, 101L, 102L, 150L), timestamps)
    }

    @Test
    fun `처리 중 예외가 나도 다음 프레임은 다시 받는다`() {
        val swallowErrors = Executor { task ->
            try {
                task.run()
            } catch (_: IllegalStateException) {
            }
        }
        val gate = VideoFrameGate<Int, Int>(
            executor = swallowErrors,
            clockMs = { 0L },
            detect = { frame, _ -> if (frame == 1) error("detect failed") else frame },
            onResult = { _, _ -> },
            onError = { _, error -> throw error },
        )

        gate.submit(1)

        assertTrue(gate.submit(2))
    }

    @Test
    fun `실행기가 종료돼 작업을 거부하면 프레임을 버리고 다음 프레임은 다시 시도한다`() {
        var accepting = false
        val executor = Executor { task ->
            if (!accepting) throw java.util.concurrent.RejectedExecutionException("shut down")
            task.run()
        }
        val gate = VideoFrameGate<Int, Int>(
            executor = executor,
            clockMs = { 0L },
            detect = { frame, _ -> frame },
            onResult = { _, _ -> },
            onError = { _, error -> throw error },
        )

        assertFalse(gate.submit(1))
        accepting = true
        assertTrue(gate.submit(2))
    }

    @Test
    fun `detect가 예외를 던지면 그 프레임만 건너뛰고 다음 프레임을 처리한다`() {
        // 바로 실행하는 실행기라서, 예외가 작업 밖으로 새면 submit이 그 예외를 던진다.
        // 실제 앱의 손 인식 스레드에서는 이 예외가 스레드 밖으로 새어 앱이 꺼진다.
        val errors = mutableListOf<Pair<String, String?>>()
        val delivered = mutableListOf<String>()
        val gate = VideoFrameGate<String, String>(
            executor = runNow,
            clockMs = { 0L },
            detect = { frame, _ -> if (frame == "bad") throw IllegalStateException("MediaPipe 오류") else "result-$frame" },
            onResult = { _, result -> delivered += result },
            onError = { frame, error -> errors += frame to error.message },
        )

        assertTrue(gate.submit("bad"))
        assertTrue("예외가 난 뒤에도 다음 프레임을 받는다", gate.submit("good"))

        assertEquals(listOf("bad" to "MediaPipe 오류"), errors)
        assertEquals(listOf("result-good"), delivered)
    }
}
