package com.example.cleanchecknative.coverage.eval

import com.example.cleanchecknative.coverage.FrameObservation
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonParseException
import java.io.BufferedReader
import java.io.Closeable
import java.io.Reader
import java.io.Writer

private val gson: Gson = GsonBuilder().serializeSpecialFloatingPointValues().create()

/** 관찰을 한 줄에 하나씩 JSON으로 쓴다(JSONL). 평가용 빌드에서만 쓴다. */
class SessionLogWriter(private val out: Writer) : Closeable {
    fun append(observation: FrameObservation) {
        out.write(gson.toJson(observation))
        out.write("\n")
    }

    override fun close() = out.close()
}

object SessionLogReader {
    /**
     * JSONL을 읽는다. 빈 줄은 건너뛴다.
     * 녹화 중 앱이 죽으면 마지막 줄이 잘릴 수 있으므로, 해석할 수 없는 마지막 줄은 버린다.
     * 중간 줄이 망가졌으면 기록 자체를 믿을 수 없으므로 줄 번호와 함께 실패한다.
     */
    fun read(reader: Reader): List<FrameObservation> {
        val lines = BufferedReader(reader).readLines()
        val lastContentLine = lines.indexOfLast { it.isNotBlank() }
        val result = mutableListOf<FrameObservation>()
        lines.forEachIndexed { index, line ->
            if (line.isBlank()) return@forEachIndexed
            val parsed = parse(line)
            when {
                parsed != null -> result.add(parsed)
                index == lastContentLine -> Unit
                else -> throw IllegalArgumentException("line ${index + 1}: 해석할 수 없는 관찰 기록")
            }
        }
        return result
    }

    @Suppress("SENSELESS_COMPARISON")
    private fun parse(line: String): FrameObservation? {
        val observation = try {
            gson.fromJson(line, FrameObservation::class.java)
        } catch (e: JsonParseException) {
            return null
        } ?: return null
        // Gson은 생성자를 거치지 않으므로 빠진 필드가 null로 들어올 수 있다.
        val complete = observation.hands != null && observation.hands.all { hand ->
            hand.landmarks != null && hand.worldLandmarks != null && hand.handedness != null
        }
        return if (complete) observation else null
    }
}
