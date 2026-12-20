package com.example.cleanchecknative.ui.handwash

import com.example.cleanchecknative.coverage.RubIssue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PostureHintTest {

    @Test
    fun `같은 문제가 2초 이어져야 알려 준다`() {
        val hint = PostureHint()
        assertNull(hint.update(0, RubIssue.ONE_HAND))
        assertNull(hint.update(1999, RubIssue.ONE_HAND))
        assertEquals(RubIssue.ONE_HAND, hint.update(2000, RubIssue.ONE_HAND))
    }

    @Test
    fun `단계를 바꾸며 잠깐 손을 떼면 알려 주지 않는다`() {
        val hint = PostureHint()
        assertNull(hint.update(0, RubIssue.NOT_TOUCHING))
        assertNull(hint.update(1000, null))
        assertNull(hint.update(1033, RubIssue.NOT_TOUCHING))
        assertNull(hint.update(2500, RubIssue.NOT_TOUCHING))
        assertEquals(RubIssue.NOT_TOUCHING, hint.update(3033, RubIssue.NOT_TOUCHING))
    }

    @Test
    fun `문제가 바뀌면 처음부터 다시 잰다`() {
        val hint = PostureHint()
        hint.update(0, RubIssue.NOT_TOUCHING)
        assertNull(hint.update(1500, RubIssue.ONE_HAND))
        assertNull(hint.update(3000, RubIssue.ONE_HAND))
        assertEquals(RubIssue.ONE_HAND, hint.update(3500, RubIssue.ONE_HAND))
    }

    @Test
    fun `문제가 풀리면 바로 알림을 거둔다`() {
        val hint = PostureHint()
        hint.update(0, RubIssue.ONE_HAND)
        assertEquals(RubIssue.ONE_HAND, hint.update(2000, RubIssue.ONE_HAND))
        assertNull(hint.update(2033, null))
    }

    @Test
    fun `reset하면 처음부터 다시 잰다`() {
        val hint = PostureHint()
        hint.update(0, RubIssue.ONE_HAND)
        hint.reset()
        assertNull(hint.update(2000, RubIssue.ONE_HAND))
        assertEquals(RubIssue.ONE_HAND, hint.update(4000, RubIssue.ONE_HAND))
    }
}
