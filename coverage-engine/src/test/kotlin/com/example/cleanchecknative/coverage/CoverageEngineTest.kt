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

class CoverageEngineTest {

    private val a = syntheticHand(500f, 600f, 150f, "Left")
    private val palms = Regions.of(LEFT, PALM, 0..20) + Regions.of(RIGHT, PALM, 0..20)

    /** 2Hz, 폭 ±20px로 좌우로 움직이는 손 */
    private fun shift(t: Long): Float = 20f * sin(2 * PI * 2 * t / 1000.0).toFloat()
    private fun b(t: Long) = syntheticHand(500f + shift(t), 600f, 150f, "Right")
    private fun palmToPalm(t: Long) = ActionObservation(0, 0.9f, t)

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

    private fun rubbingFrame(t: Long) = frame(t, a, b(t), action = palmToPalm(t))

    @Test
    fun `손바닥끼리 문지르면 1초쯤 뒤에 칠한다`() {
        val engine = CoverageEngine()
        assertEquals(emptySet<Region>(), run(engine, 0, 800, ::rubbingFrame).cleansed)
        assertEquals(palms, run(engine, 825, 1300, ::rubbingFrame).cleansed)
    }

    @Test
    fun `겹쳐 두기만 하면 칠하지 않는다`() {
        val still = syntheticHand(500f, 600f, 150f, "Right")
        val snapshot = run(CoverageEngine(), 0, 3000) { t -> frame(t, a, still, action = palmToPalm(t)) }
        assertEquals(emptySet<Region>(), snapshot.cleansed)
    }

    @Test
    fun `한 손이 떠 있으면 칠하지 않는다`() {
        // 손바닥 중심은 A와 같고 손바닥 폭은 1.6배(카메라에 더 가까움)
        val hovering = { t: Long -> frame(t, a, syntheticHand(500f + shift(t), 666f, 240f, "Right"), action = palmToPalm(t)) }
        assertEquals(emptySet<Region>(), run(CoverageEngine(), 0, 3000, hovering).cleansed)
        // 같은 입력에 겹침과 움직임은 있다는 확인: 거리 조건만 풀면 칠해진다.
        assertTrue(run(CoverageEngine(CoverageConfig(maxHandSizeRatio = 2.0f)), 0, 3000, hovering).cleansed.isNotEmpty())
    }

    @Test
    fun `가려져도 문지른 시간은 이어진다`() {
        val engine = CoverageEngine()
        val frameAt = { t: Long ->
            if (t < 700 || t >= 1700) rubbingFrame(t) else frame(t, a, action = palmToPalm(t))
        }
        assertEquals(emptySet<Region>(), run(engine, 0, 1699, frameAt).cleansed)
        assertTrue(engine.rubbedMs(Region(LEFT, PALM, 9)) > 0)
        // 가려지기 전 시간이 이어지므로, 가려진 뒤부터 새로 시작한 엔진보다 먼저 칠한다.
        val restarted = run(CoverageEngine(), 1716, 2700, frameAt)
        assertEquals(palms, run(engine, 1716, 2700, frameAt).cleansed)
        assertEquals(emptySet<Region>(), restarted.cleansed)
    }

    @Test
    fun `프레임 간격이 벌어져도 한 번에 0점2초까지만 더한다`() {
        val engine = CoverageEngine(CoverageConfig(motionWindowMs = 10_000))
        fun gapFrame(t: Long): FrameObservation {
            val dx = if ((t / 2000) % 2 == 0L) 20f else -20f
            return frame(t, a, syntheticHand(500f + dx, 600f, 150f, "Right"), action = palmToPalm(t))
        }
        var last: CoverageSnapshot? = null
        for (t in 0L..8000L step 2000) last = engine.onFrame(gapFrame(t))
        assertEquals(emptySet<Region>(), requireNotNull(last).cleansed)
        for (t in 10_000L..12_000L step 2000) last = engine.onFrame(gapFrame(t))
        assertEquals(palms, requireNotNull(last).cleansed)
    }

    @Test
    fun `같거나 거꾸로 된 타임스탬프는 시간을 더하지 않는다`() {
        val engine = CoverageEngine()
        val region = Region(LEFT, PALM, 9)
        run(engine, 0, 495, ::rubbingFrame)
        val before = engine.rubbedMs(region)
        assertTrue(before > 0)
        repeat(3) { engine.onFrame(rubbingFrame(495)) }
        engine.onFrame(rubbingFrame(395))
        assertEquals(before, engine.rubbedMs(region))
        // 거꾸로 된 프레임 뒤에도 다음 간격은 실제 간격(33ms)을 넘지 않는다.
        engine.onFrame(rubbingFrame(528))
        assertTrue(engine.rubbedMs(region) <= before + 33)
    }

    @Test
    fun `동작 분류는 신뢰도와 300ms 안의 결과만 쓴다`() {
        val engine = CoverageEngine()
        assertEquals(1, engine.onFrame(frame(1000, a, b(1000), action = ActionObservation(1, 0.9f, 900))).activeStep)
        assertEquals(1, engine.onFrame(frame(1033, a, b(1033), action = ActionObservation(1, 0.9f, 1133))).activeStep)
        assertNull(engine.onFrame(frame(1066, a, b(1066), action = ActionObservation(1, 0.9f, 666))).activeStep)
        assertNull(engine.onFrame(frame(1099, a, b(1099), action = ActionObservation(1, 0.4f, 1099))).activeStep)
    }

    @Test
    fun `망가진 손은 없는 손으로 본다`() {
        val twentyPoints = HandObservation(a.landmarks.take(20), a.worldLandmarks.take(20), "Right", 0.9f)
        val collapsed = HandObservation(List(21) { Point3(0.005f, 0.005f, 0f) }, a.worldLandmarks, "Right", 0.9f)
        val engine = CoverageEngine()
        assertEquals(setOf(LEFT), engine.onFrame(frame(0, a, twentyPoints)).wristsPx.keys)
        assertEquals(setOf(LEFT), engine.onFrame(frame(33, a, collapsed)).wristsPx.keys)
    }

    @Test
    fun `한 프레임만 튄 좌표는 움직임으로 보지 않는다`() {
        val engine = CoverageEngine()
        val still = syntheticHand(500f, 600f, 150f, "Right")
        val glitch = syntheticHand(530f, 600f, 150f, "Right")
        run(engine, 0, 3000) { t -> frame(t, a, if (t == 1485L) glitch else still, action = palmToPalm(t)) }
        assertEquals(0L, Regions.ALL.sumOf { engine.rubbedMs(it) })
    }

    @Test
    fun `가만히 있는 손의 좌표 떨림은 칠하지 않는다`() {
        val random = java.util.Random(7)
        // 1000px 화면에서 관절마다 표준편차 JITTER_PX인 떨림
        fun jittered(hand: HandObservation) = hand.copy(
            landmarks = hand.landmarks.map {
                Point3(it.x + random.nextGaussian().toFloat() * JITTER_PX / 1000f, it.y + random.nextGaussian().toFloat() * JITTER_PX / 1000f, it.z)
            },
        )
        val still = syntheticHand(500f, 600f, 150f, "Right")
        val snapshot = run(CoverageEngine(), 0, 10_000) { t -> frame(t, jittered(a), jittered(still), action = palmToPalm(t)) }
        assertEquals(emptySet<Region>(), snapshot.cleansed)
    }

    @Test
    fun `손 인식이 초당 2프레임이어도 문지르면 칠한다`() {
        val engine = CoverageEngine()
        var last: CoverageSnapshot? = null
        for (t in 0L..6000L step 500) {
            val dx = if ((t / 500) % 2 == 0L) 20f else -20f
            last = engine.onFrame(frame(t, a, syntheticHand(500f + dx, 600f, 150f, "Right"), action = palmToPalm(t)))
        }
        assertEquals(palms, last!!.cleansed)
    }

    @Test
    fun `보이는 손마다 손바닥 폭을 알려 준다`() {
        val snapshot = CoverageEngine().onFrame(frame(0, a))
        assertEquals(setOf(LEFT), snapshot.palmWidthsPx.keys)
        assertEquals(150f, snapshot.palmWidthsPx.getValue(LEFT), 0.01f)
    }

    @Test
    fun `같은 거리에서 손을 옆으로 세워 손바닥 폭이 좁아 보여도 문지르면 칠한다`() {
        // 손을 손목–중지 축으로 돌리면 화면에서 손바닥 폭(5–17)만 좁아지고 길이(0–9)는 그대로다.
        fun turned(hand: HandObservation): HandObservation {
            val wristX = hand.landmarks[0].x
            return hand.copy(landmarks = hand.landmarks.map { Point3(wristX + (it.x - wristX) * 0.6f, it.y, it.z) })
        }
        val snapshot = run(CoverageEngine(), 0, 3000) { t -> frame(t, a, turned(b(t)), action = palmToPalm(t)) }
        assertTrue(snapshot.cleansed.isNotEmpty())
    }

    private companion object {
        const val JITTER_PX = 2.5f
    }

    @Test
    fun `두 손이 보이는 동안 동작 분류가 1초 쌓이면 그 단계를 한 것으로 본다`() {
        val engine = CoverageEngine()
        val interlaced = { t: Long -> frame(t, a, b(t), action = ActionObservation(2, 0.9f, t)) }
        assertEquals(emptySet<Int>(), run(engine, 0, 800, interlaced).performedSteps)
        // 두 손이 다 사라졌다가 한 손만 돌아오면(붙잡기 없음, 설계 5.9) 세지 않는다.
        assertEquals(emptySet<Int>(), engine.onFrame(frame(825)).performedSteps)
        assertEquals(emptySet<Int>(), run(engine, 858, 2000) { t -> frame(t, a, action = ActionObservation(2, 0.9f, t)) }.performedSteps)
        assertEquals(setOf(2), run(engine, 2025, 2400, interlaced).performedSteps)
    }
}
