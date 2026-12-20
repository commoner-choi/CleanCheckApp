package com.example.cleanchecknative.coverage

import com.example.cleanchecknative.coverage.HandSide.LEFT
import com.example.cleanchecknative.coverage.HandSide.RIGHT
import org.junit.Assert.assertEquals
import org.junit.Test

class TrackAssignerTest {

    private fun p(x: Float, y: Float = 500f) = Point2(x, y)

    /** 테스트의 손은 모두 손바닥 폭 150px로 본다(한쪽 트랙만 최근일 때 225px 안이면 같은 손). */
    private fun TrackAssigner.at(t: Long, wrists: List<Point2>, labels: List<String>) =
        assign(t, wrists, List(wrists.size) { 150f }, labels)

    @Test
    fun `교차해도 최근 트랙이면 거리로 좌우를 유지한다`() {
        val tracker = TrackAssigner(CoverageConfig())
        assertEquals(0, tracker.at(0, listOf(p(300f, 500f), p(700f, 600f)), listOf("Right", "Left"))[RIGHT])
        for (step in 1..10) {
            val t = step * 33L
            val first = p(300f + 50f * step, 500f)
            val second = p(700f - 50f * step, 600f)
            // 라벨을 일부러 반대로 준다. 최근 트랙이 있는 동안에는 라벨을 보지 않아야 한다.
            val assigned = tracker.at(t, listOf(first, second), listOf("Left", "Right"))
            assertEquals("step $step", 0, assigned[RIGHT])
            assertEquals("step $step", 1, assigned[LEFT])
        }
    }

    @Test
    fun `0점5초 안에 돌아오면 거리로 정한다`() {
        val tracker = TrackAssigner(CoverageConfig())
        tracker.at(0, listOf(p(300f), p(700f)), listOf("Right", "Left"))
        val assigned = tracker.at(400, listOf(p(700f), p(300f)), listOf("Right", "Left"))
        assertEquals(1, assigned[RIGHT])
    }

    @Test
    fun `0점5초를 넘겨 돌아오면 라벨로 정한다`() {
        val tracker = TrackAssigner(CoverageConfig())
        tracker.at(0, listOf(p(300f), p(700f)), listOf("Right", "Left"))
        val assigned = tracker.at(600, listOf(p(700f), p(300f)), listOf("Right", "Left"))
        assertEquals(0, assigned[RIGHT])
    }

    @Test
    fun `라벨이 같으면 손목 x가 작은 손이 오른손이다`() {
        val assigned = TrackAssigner(CoverageConfig()).at(0, listOf(p(700f), p(300f)), listOf("Left", "Left"))
        assertEquals(1, assigned[RIGHT])
        assertEquals(0, assigned[LEFT])
    }

    @Test
    fun `라벨 뒤집기 설정을 따른다`() {
        val assigned = TrackAssigner(CoverageConfig(swapHandednessLabel = true)).at(0, listOf(p(500f)), listOf("Right"))
        assertEquals(mapOf(LEFT to 0), assigned)
    }

    @Test
    fun `한 손만 보이면 가까운 최근 트랙에 붙인다`() {
        val tracker = TrackAssigner(CoverageConfig())
        tracker.at(0, listOf(p(300f), p(700f)), listOf("Right", "Left"))
        assertEquals(mapOf(LEFT to 0), tracker.at(100, listOf(p(690f)), listOf("Right")))
    }

    @Test
    fun `한쪽 트랙만 최근일 때 멀리 떨어져 혼자 보인 손은 라벨로 정한다`() {
        val tracker = TrackAssigner(CoverageConfig())
        tracker.at(0, listOf(p(300f), p(700f)), listOf("Right", "Left"))
        // 왼손이 0.5초 넘게 가려지고 오른손만 보인다.
        for (t in 33L..700L step 33) tracker.at(t, listOf(p(300f)), listOf("Right"))
        // 이번에는 오른손이 가려지고 왼손만 보인다. 오른손 트랙에 붙으면 좌우가 뒤바뀐다.
        assertEquals(mapOf(LEFT to 0), tracker.at(733, listOf(p(700f)), listOf("Left")))
        assertEquals(mapOf(RIGHT to 0, LEFT to 1), tracker.at(766, listOf(p(300f), p(700f)), listOf("Right", "Left")))
    }

    @Test
    fun `시작할 때 두 손이 하나씩 따로 보여도 좌우가 바뀌지 않는다`() {
        val tracker = TrackAssigner(CoverageConfig())
        assertEquals(mapOf(LEFT to 0), tracker.at(0, listOf(p(700f)), listOf("Left")))
        assertEquals(mapOf(RIGHT to 0), tracker.at(100, listOf(p(300f)), listOf("Right")))
    }

    @Test
    fun `한쪽 트랙만 최근이어도 가까이 있는 손은 라벨과 상관없이 그 트랙이다`() {
        val tracker = TrackAssigner(CoverageConfig())
        tracker.at(0, listOf(p(300f), p(700f)), listOf("Right", "Left"))
        for (t in 33L..700L step 33) tracker.at(t, listOf(p(300f)), listOf("Right"))
        assertEquals(mapOf(RIGHT to 0), tracker.at(733, listOf(p(320f)), listOf("Left")))
    }

    @Test
    fun `한쪽 트랙만 최근이고 멀리 있는 손의 라벨을 모르면 짝짓지 않는다`() {
        val tracker = TrackAssigner(CoverageConfig())
        tracker.at(0, listOf(p(300f), p(700f)), listOf("Right", "Left"))
        for (t in 33L..700L step 33) tracker.at(t, listOf(p(300f)), listOf("Right"))
        assertEquals(emptyMap<HandSide, Int>(), tracker.at(733, listOf(p(700f)), listOf("")))
    }

    @Test
    fun `붙잡아 둔 손의 트랙에는 혼자 보인 손을 붙이지 않는다`() {
        val tracker = TrackAssigner(CoverageConfig())
        tracker.at(0, listOf(p(500f), p(600f)), listOf("Left", "Right"))
        // 왼손이 오른손 아래로 사라져 붙잡혀 있다. 혼자 보인 손은 왼손 자리에 더 가깝고 라벨도 Left지만 오른손이다.
        assertEquals(mapOf(RIGHT to 0), tracker.assign(33, listOf(p(505f)), listOf(150f), listOf("Left"), hidden = LEFT))
    }

    @Test
    fun `두 트랙이 거리로 구분되지 않으면 혼자 보인 손은 좌우 라벨을 따른다`() {
        val tracker = TrackAssigner(CoverageConfig())
        // 손바닥을 포개면 두 손목이 거의 같은 자리에 있다.
        tracker.at(0, listOf(p(500f), p(520f)), listOf("Left", "Right"))
        assertEquals(mapOf(RIGHT to 0), tracker.at(33, listOf(p(505f)), listOf("Right")))
    }

    @Test
    fun `포갠 두 손이 함께 다시 보일 때 거리로 구분되지 않으면 좌우 라벨을 따른다`() {
        val tracker = TrackAssigner(CoverageConfig())
        tracker.at(0, listOf(p(500f), p(520f)), listOf("Left", "Right"))
        // 거리 합으로는 그대로(10px)가 바꿔 짝짓기(30px)보다 짧지만, 차이가 손바닥 폭의 0.5배보다 작다.
        assertEquals(mapOf(RIGHT to 0, LEFT to 1), tracker.at(33, listOf(p(505f), p(515f)), listOf("Right", "Left")))
    }

    @Test
    fun `가려졌던 손이 오래 뒤 나타날 때 두 손이 붙어 있으면 좌우 라벨을 따른다`() {
        val tracker = TrackAssigner(CoverageConfig())
        tracker.at(0, listOf(p(500f), p(520f)), listOf("Left", "Right"))
        // 왼손이 오른손 아래로 사라져 1초 동안 오른손만 보였다.
        for (t in 33L..1000L step 33) tracker.assign(t, listOf(p(500f)), listOf(150f), listOf("Right"), hidden = LEFT)
        // 다시 나온 왼손이 오른손 트랙에 더 가깝지만, 두 손 거리 차가 작아 라벨로 정한다.
        assertEquals(mapOf(LEFT to 0, RIGHT to 1), tracker.at(1033, listOf(p(502f), p(510f)), listOf("Left", "Right")))
    }

    @Test
    fun `두 손이 떨어져 있으면 라벨이 틀려도 거리로 좌우를 유지한다`() {
        val tracker = TrackAssigner(CoverageConfig())
        tracker.at(0, listOf(p(300f), p(700f)), listOf("Right", "Left"))
        assertEquals(mapOf(RIGHT to 0, LEFT to 1), tracker.at(33, listOf(p(310f), p(690f)), listOf("Left", "Right")))
    }
}
