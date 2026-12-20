package com.example.cleanchecknative.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class FallbackTest {

    @Test
    fun `앞의 방법이 되면 그 결과를 쓰고 뒤는 부르지 않는다`() {
        var cpuCalled = false
        val result = firstSuccessful(listOf("GPU" to { "gpu" }, "CPU" to { cpuCalled = true; "cpu" }))
        assertEquals("gpu", result)
        assertEquals(false, cpuCalled)
    }

    @Test
    fun `앞의 방법이 실패하면 다음 방법을 쓰고 실패를 알린다`() {
        val failures = mutableListOf<String>()
        val result = firstSuccessful(
            listOf("GPU" to { throw IllegalStateException("no gpu") }, "CPU" to { "cpu" }),
        ) { name, _ -> failures += name }
        assertEquals("cpu", result)
        assertEquals(listOf("GPU"), failures)
    }

    @Test
    fun `모두 실패하면 마지막 예외를 던진다`() {
        val last = IllegalArgumentException("cpu failed")
        try {
            firstSuccessful(listOf("GPU" to { throw IllegalStateException("gpu failed") }, "CPU" to { throw last }))
            throw AssertionError("예외가 나야 한다")
        } catch (e: IllegalArgumentException) {
            assertSame(last, e)
        }
    }
}
