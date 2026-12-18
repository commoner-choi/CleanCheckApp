package com.example.cleanchecknative.coverage.eval

import com.example.cleanchecknative.coverage.HandSide
import com.example.cleanchecknative.coverage.Region
import com.example.cleanchecknative.coverage.Regions
import com.example.cleanchecknative.coverage.Surface
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken

/**
 * 부위 표기: `<Left|Right>-<palm|back>:<목록>`.
 * 목록은 `*`(21부위 전부) 또는 쉼표로 나눈 `n`, `n-m`(0 ≤ n ≤ m ≤ 20).
 */
object RegionSpec {
    private val PATTERN = Regex("""^(Left|Right)-(palm|back):(.+)$""")

    fun parse(spec: String): Set<Region> {
        val match = PATTERN.matchEntire(spec.trim()) ?: throw IllegalArgumentException("부위 표기 형식이 아님: $spec")
        val (handLabel, surfaceLabel, list) = match.destructured
        val hand = HandSide.values().first { it.label == handLabel }
        val surface = Surface.values().first { it.label == surfaceLabel }
        val indices = if (list == "*") (0 until Regions.PER_SURFACE).toList() else list.split(",").flatMap { parseItem(it.trim(), spec) }
        return Regions.of(hand, surface, indices)
    }

    private fun parseItem(item: String, spec: String): List<Int> {
        val parts = item.split("-")
        val numbers = parts.map { it.toIntOrNull() ?: throw IllegalArgumentException("부위 번호가 아님: $spec") }
        val (from, to) = when (numbers.size) {
            1 -> numbers[0] to numbers[0]
            2 -> numbers[0] to numbers[1]
            else -> throw IllegalArgumentException("부위 범위 형식이 아님: $spec")
        }
        require(from in 0 until Regions.PER_SURFACE && to in from until Regions.PER_SURFACE) { "부위 번호 범위 밖: $spec" }
        return (from..to).toList()
    }
}

/** 대본 하나. 표에 없는 부위는 채점하지 않는다. */
data class Scenario(val id: String, val title: String, val mustPaint: Set<Region>, val mustNotPaint: Set<Region>)

object ScenarioFile {
    private class ScenarioJson(val id: String?, val title: String?, val mustPaint: List<String>?, val mustNotPaint: List<String>?)

    fun parse(json: String): List<Scenario> {
        val raw: List<ScenarioJson> = try {
            Gson().fromJson(json, object : TypeToken<List<ScenarioJson>>() {}.type)
        } catch (e: JsonParseException) {
            throw IllegalArgumentException("대본 파일을 해석할 수 없음: ${e.message}", e)
        } ?: throw IllegalArgumentException("대본 파일이 비어 있음")
        val scenarios = raw.map { item ->
            val id = requireNotNull(item.id) { "id가 없는 대본이 있음" }
            val mustPaint = item.mustPaint.orEmpty().flatMap { RegionSpec.parse(it) }.toSet()
            val mustNotPaint = item.mustNotPaint.orEmpty().flatMap { RegionSpec.parse(it) }.toSet()
            val overlap = mustPaint intersect mustNotPaint
            require(overlap.isEmpty()) { "$id: 필수와 금지가 겹침 $overlap" }
            Scenario(id, item.title.orEmpty(), mustPaint, mustNotPaint)
        }
        val duplicated = scenarios.groupBy { it.id }.filterValues { it.size > 1 }.keys
        require(duplicated.isEmpty()) { "대본 id 중복: $duplicated" }
        return scenarios
    }
}

/** 녹화 세션 하나가 어느 대본이고 어느 묶음(A: 기준값 조정, B: 최종 채점)인지. */
data class SessionLabel(val sessionId: String, val scenarioId: String, val set: String)

private const val SESSIONS_HEADER = "session_id,scenario_id,set"

fun parseSessionsCsv(text: String): List<SessionLabel> {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    require(lines.firstOrNull() == SESSIONS_HEADER) { "sessions.csv 첫 줄은 $SESSIONS_HEADER 이어야 함" }
    return lines.drop(1).mapIndexed { index, line ->
        val fields = line.split(",").map { it.trim() }
        require(fields.size == 3) { "sessions.csv ${index + 2}번째 줄: 열이 3개가 아님" }
        require(fields[2] == "A" || fields[2] == "B") { "sessions.csv ${index + 2}번째 줄: set은 A 또는 B" }
        SessionLabel(fields[0], fields[1], fields[2])
    }
}
