package com.example.cleanchecknative.coverage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** 칠할 수 없는 이유(RubIssue). 안내 문구가 자세를 고쳐 주는 데 쓴다. */
class RubIssueTest {

    private val left = syntheticHand(500f, 600f, 150f, "Left")
    private fun right(t: Long, x: Float = 500f) =
        syntheticHand(x + 20f * sin(2 * PI * 2 * t / 1000.0).toFloat(), 600f, 150f, "Right")
    private fun palmToPalm(t: Long) = ActionObservation(0, 0.9f, t)

    private fun run(engine: CoverageEngine, from: Long, to: Long, frameAt: (Long) -> FrameObservation): CoverageSnapshot {
        var last: CoverageSnapshot? = null
        var t = from
        while (t <= to) {
            last = engine.onFrame(frameAt(t))
            t += 33
        }
        return last!!
    }

    @Test
    fun `손이 보이지 않으면 NO_HANDS`() {
        assertEquals(RubIssue.NO_HANDS, CoverageEngine().onFrame(frame(0)).issue)
    }

    @Test
    fun `한 손만 보이면 ONE_HAND`() {
        assertEquals(RubIssue.ONE_HAND, run(CoverageEngine(), 0, 500) { t -> frame(t, right(t)) }.issue)
    }

    @Test
    fun `두 손이 떨어져 있으면 NOT_TOUCHING`() {
        val apart = syntheticHand(100f, 600f, 150f, "Left")
        assertEquals(RubIssue.NOT_TOUCHING, run(CoverageEngine(), 0, 500) { t -> frame(t, apart, right(t, x = 800f)) }.issue)
    }

    @Test
    fun `한 손이 카메라 쪽으로 떠 있으면 NOT_TOUCHING`() {
        val hovering = { t: Long -> frame(t, left, syntheticHand(500f, 666f, 240f, "Right"), action = palmToPalm(t)) }
        assertEquals(RubIssue.NOT_TOUCHING, run(CoverageEngine(), 0, 500, hovering).issue)
    }

    @Test
    fun `두 손을 맞대고 있으면 문제 없음`() {
        assertNull(run(CoverageEngine(), 0, 500) { t -> frame(t, left, right(t), action = palmToPalm(t)) }.issue)
    }

    @Test
    fun `포갠 아래 손을 붙잡아 둔 동안은 한 손만 보여도 문제 없음`() {
        val engine = CoverageEngine()
        run(engine, 0, 297) { t -> frame(t, left, right(t), action = palmToPalm(t)) }
        val snapshot = run(engine, 330, 1000) { t -> frame(t, right(t), action = palmToPalm(t)) }
        assertEquals(HandSide.LEFT, snapshot.heldSide)
        assertNull(snapshot.issue)
    }
}
