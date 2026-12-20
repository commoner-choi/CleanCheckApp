package com.example.cleanchecknative.ui.handwash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WashSessionTest {

    /** from부터 to까지 33ms마다 같은 프레임을 넣고, 시작한 프레임의 시각을 돌려준다. */
    private fun feed(session: WashSession, from: Long, to: Long, hands: Int, moved: Boolean = true): Long? {
        var startedAt: Long? = null
        var t = from
        while (t <= to) {
            if (session.onFrame(t, hands, moved)) startedAt = t
            t += 33
        }
        return startedAt
    }

    @Test
    fun `한 손만 잠깐 보여서는 시작하지 않는다`() {
        val session = WashSession()
        assertNull(feed(session, 0, 3000, hands = 1))
        assertFalse(session.isStarted)
    }

    @Test
    fun `두 손이 0점5초 이어 보이면 시작한다`() {
        val session = WashSession()
        // 33ms 간격이라 0.5초를 처음 넘는 프레임은 528ms다.
        assertEquals(528L, feed(session, 0, 1000, hands = 2))
        assertTrue(session.isStarted)
    }

    @Test
    fun `두 손이 한두 프레임 끊겨도 이어 본다`() {
        val session = WashSession()
        assertFalse(session.onFrame(0, 2, true))
        assertFalse(session.onFrame(200, 1, true))
        assertFalse(session.onFrame(250, 2, true))
        assertTrue(session.onFrame(500, 2, true))
    }

    @Test
    fun `두 손이 0점3초 넘게 끊기면 처음부터 다시 잰다`() {
        val session = WashSession()
        session.onFrame(0, 2, true)
        session.onFrame(400, 2, true)
        session.onFrame(750, 2, true)
        // 750ms부터 다시 잰다: 0.5초를 채우기 전에는 시작하지 않는다.
        assertFalse(session.onFrame(800, 2, true))
        assertFalse(session.onFrame(1000, 2, true))
        assertTrue(session.onFrame(1250, 2, true))
    }

    @Test
    fun `시작 전에는 끝나지 않는다`() {
        val session = WashSession()
        feed(session, 0, 1000, hands = 0)
        assertNull(session.idleEnd(60_000))
        assertNull(session.msUntilIdleEnd(60_000))
    }

    @Test
    fun `손이 3초 보이지 않으면 GONE으로 끝난다`() {
        val session = WashSession()
        feed(session, 0, 1000, hands = 2)
        feed(session, 1033, 3900, hands = 0, moved = false)
        assertNull(session.idleEnd(3900))
        assertEquals(WashEndReason.GONE, session.idleEnd(3990))
    }

    @Test
    fun `손이 보이지만 5초 움직이지 않으면 STILL로 끝난다`() {
        val session = WashSession()
        feed(session, 0, 1000, hands = 2)
        feed(session, 1033, 5900, hands = 2, moved = false)
        assertNull(session.idleEnd(5900))
        assertEquals(WashEndReason.STILL, session.idleEnd(5990))
    }

    @Test
    fun `잠깐 멈췄다 다시 움직이면 계속한다`() {
        val session = WashSession()
        feed(session, 0, 1000, hands = 2)
        feed(session, 1033, 4000, hands = 2, moved = false)
        feed(session, 4033, 8000, hands = 2, moved = true)
        assertNull(session.idleEnd(8000))
    }

    @Test
    fun `끝나기 2초 전부터 남은 시간을 알려 준다`() {
        val session = WashSession()
        // 마지막으로 손이 보이고 움직인 프레임은 990ms다. 손이 사라지면 3초 뒤(3990ms)에 끝난다.
        feed(session, 0, 1000, hands = 2)
        assertNull(session.msUntilIdleEnd(1989))
        assertEquals(2000L, session.msUntilIdleEnd(1990))
        assertEquals(500L, session.msUntilIdleEnd(3490))
    }

    @Test
    fun `reset하면 다시 시작 전으로 돌아간다`() {
        val session = WashSession()
        feed(session, 0, 1000, hands = 2)
        session.reset()
        assertFalse(session.isStarted)
        assertNull(session.idleEnd(60_000))
        assertEquals(2528L, feed(session, 2000, 3000, hands = 2))
    }

    @Test
    fun `평가용 설정은 손 하나만 보여도 바로 시작한다`() {
        val session = WashSession.forEvaluation()
        assertTrue(session.onFrame(0, 1, false))
    }
}
