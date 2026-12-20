package com.example.cleanchecknative.coverage

import com.example.cleanchecknative.coverage.HandSide.LEFT
import com.example.cleanchecknative.coverage.HandSide.RIGHT
import com.example.cleanchecknative.coverage.Surface.PALM
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** 다른 손 아래로 사라진 손을 붙잡아 두는 판정(설계 5.9). */
class OcclusionHoldTest {

    /** 아래 손(왼손). 손바닥을 포갠 채 제자리에 있다. */
    private val bottom = syntheticHand(500f, 600f, 150f, "Left")
    private val palms = Regions.of(LEFT, PALM, 0..20) + Regions.of(RIGHT, PALM, 0..20)
    private val leftPalmCenter = Region(LEFT, PALM, 9)

    /** 위 손(오른손). 2Hz, 폭 ±20px로 좌우로 문지른다. */
    private fun top(t: Long, x: Float = 500f) =
        syntheticHand(x + 20f * sin(2 * PI * 2 * t / 1000.0).toFloat(), 600f, 150f, "Right")

    private fun palmToPalm(t: Long) = ActionObservation(0, 0.9f, t)
    private fun both(t: Long) = frame(t, bottom, top(t), action = palmToPalm(t))
    private fun topOnly(t: Long) = frame(t, top(t), action = palmToPalm(t))

    /** from부터 to까지 33ms마다 프레임을 넣고 마지막 결과를 돌려준다. */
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
    fun `포갠 손바닥에서 아래 손이 사라져도 위 손이 문지르면 양손 손바닥을 칠한다`() {
        val engine = CoverageEngine()
        assertNull(run(engine, 0, 297, ::both).heldSide)
        val snapshot = run(engine, 330, 2000, ::topOnly)
        assertEquals(LEFT, snapshot.heldSide)
        assertEquals(palms, snapshot.cleansed)
        // 붙잡은 동안은 안내 문구가 쓰는 '한 단계'에도 센다.
        assertEquals(setOf(0), snapshot.performedSteps)
    }

    @Test
    fun `떨어져 있다가 사라진 손은 붙잡지 않는다`() {
        val engine = CoverageEngine()
        val apart = syntheticHand(100f, 600f, 150f, "Left")
        run(engine, 0, 297) { t -> frame(t, apart, top(t), action = palmToPalm(t)) }
        // 남은 손이 사라진 손이 있던 자리로 가서 문질러도 칠하지 않는다.
        val snapshot = run(engine, 330, 3000) { t -> frame(t, top(t, x = 100f), action = palmToPalm(t)) }
        assertNull(snapshot.heldSide)
        assertEquals(emptySet<Region>(), snapshot.cleansed)
    }

    @Test
    fun `포갠 채 가만히 있으면 붙잡아도 칠하지 않는다`() {
        val engine = CoverageEngine()
        val still = syntheticHand(500f, 600f, 150f, "Right")
        run(engine, 0, 297) { t -> frame(t, bottom, still, action = palmToPalm(t)) }
        val snapshot = run(engine, 330, 3000) { t -> frame(t, still, action = palmToPalm(t)) }
        assertEquals(LEFT, snapshot.heldSide)
        assertEquals(emptySet<Region>(), snapshot.cleansed)
    }

    @Test
    fun `위 손이 0점5초 넘게 비켜나면 붙잡기를 끝낸다`() {
        val engine = CoverageEngine()
        run(engine, 0, 297, ::both)
        run(engine, 330, 627, ::topOnly)
        val away = run(engine, 660, 1320) { t -> frame(t, top(t, x = 900f), action = palmToPalm(t)) }
        assertNull(away.heldSide)
        // 돌아와 같은 자리를 문질러도 아래 손은 다시 붙잡지 않는다.
        val snapshot = run(engine, 1353, 4000, ::topOnly)
        assertNull(snapshot.heldSide)
        assertEquals(emptySet<Region>(), snapshot.cleansed)
    }

    @Test
    fun `보이는 손도 사라지면 붙잡기를 끝낸다`() {
        val engine = CoverageEngine()
        run(engine, 0, 297, ::both)
        run(engine, 330, 627, ::topOnly)
        assertNull(engine.onFrame(frame(660)).heldSide)
        val snapshot = run(engine, 693, 3000, ::topOnly)
        assertNull(snapshot.heldSide)
        assertEquals(emptySet<Region>(), snapshot.cleansed)
    }

    @Test
    fun `붙잡은 지 5초가 지나면 더 쌓지 않는다`() {
        val engine = CoverageEngine()
        run(engine, 0, 297, ::both)
        val snapshot = run(engine, 330, 8000, ::topOnly)
        assertNull(snapshot.heldSide)
        val rubbed = engine.rubbedMs(leftPalmCenter)
        assertTrue("rubbed=$rubbed", rubbed in 5000L..5400L)
    }
}
