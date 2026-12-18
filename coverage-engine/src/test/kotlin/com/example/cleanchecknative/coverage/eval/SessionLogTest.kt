package com.example.cleanchecknative.coverage.eval

import com.example.cleanchecknative.coverage.ActionObservation
import com.example.cleanchecknative.coverage.frame
import com.example.cleanchecknative.coverage.syntheticHand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader
import java.io.StringWriter

class SessionLogTest {

    private val frames = (0 until 3).map { i ->
        val t = i * 33L
        frame(t, syntheticHand(500f, 600f, 150f, "Left"), syntheticHand(520f, 600f, 150f, "Right"), action = ActionObservation(0, 0.9f, t))
    }

    private fun written(): String {
        val out = StringWriter()
        SessionLogWriter(out).use { writer -> frames.forEach { writer.append(it) } }
        return out.toString()
    }

    @Test
    fun `기록을 쓰고 읽으면 같다`() {
        assertEquals(frames, SessionLogReader.read(StringReader(written())))
    }

    @Test
    fun `잘린 마지막 줄은 버린다`() {
        val lines = written().trimEnd().lines()
        val text = lines.take(2).joinToString("\n") + "\n" + lines[2].take(30)
        assertEquals(frames.take(2), SessionLogReader.read(StringReader(text)))
    }

    @Test
    fun `중간의 망가진 줄은 줄 번호와 함께 실패한다`() {
        val lines = written().trimEnd().lines()
        val text = listOf(lines[0], lines[1].take(30), lines[2]).joinToString("\n")
        val error = assertThrows(IllegalArgumentException::class.java) { SessionLogReader.read(StringReader(text)) }
        assertTrue(error.message!!.contains("line 2"))
    }
}
