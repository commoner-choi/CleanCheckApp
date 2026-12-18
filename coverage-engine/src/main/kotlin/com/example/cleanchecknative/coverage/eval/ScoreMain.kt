package com.example.cleanchecknative.coverage.eval

import com.example.cleanchecknative.coverage.CoverageEngine
import com.example.cleanchecknative.coverage.legacy.LegacyJudge
import java.io.File
import kotlin.math.roundToInt
import kotlin.system.exitProcess

/**
 * 평가 녹화본 채점.
 * 사용: --recordings <폴더> --scenarios <scenarios.json> --set <A|B>
 * 녹화 폴더에는 sessions.csv와 <session_id>.jsonl 파일들이 있어야 한다.
 * 같은 녹화본을 예전 판정(v1)과 새 판정(v2)에 넣어 마크다운 표로 출력한다.
 * '동작 분류 유효'는 두 손 프레임 중 WHO 단계를 쓸 수 있었던 비율이다(validStepShare).
 */
fun main(args: Array<String>) {
    val options = args.toList().chunked(2).filter { it.size == 2 }.associate { (key, value) -> key to value }
    val recordings = options["--recordings"]?.let(::File)
    val scenariosFile = options["--scenarios"]?.let(::File)
    val set = options["--set"]
    if (recordings == null || scenariosFile == null || (set != "A" && set != "B")) {
        System.err.println("사용: --recordings <폴더> --scenarios <scenarios.json> --set <A|B>")
        exitProcess(2)
    }

    val scenarios = ScenarioFile.parse(scenariosFile.readText()).associateBy { it.id }
    val labels = parseSessionsCsv(File(recordings, "sessions.csv").readText()).filter { it.set == set }

    println("| 세션 | 대본 | v1 금지 칠함 | v1 누락 | v2 금지 칠함 | v2 누락 | 동작 분류 유효 |")
    println("|---|---|---|---|---|---|---|")
    var totalV1 = Score(0, 0)
    var totalV2 = Score(0, 0)
    var scored = 0
    for (label in labels) {
        val scenario = scenarios[label.scenarioId]
            ?: throw IllegalArgumentException("${label.sessionId}: 대본 ${label.scenarioId}이 scenarios.json에 없음")
        val log = File(recordings, "${label.sessionId}.jsonl")
        if (!log.exists()) {
            System.err.println("경고: ${log.name} 파일이 없어 건너뜀")
            continue
        }
        val frames = log.reader().use { SessionLogReader.read(it) }
        val v1 = score(replay(LegacyJudge(), frames), scenario)
        val v2 = score(replay(CoverageEngine(), frames), scenario)
        scored++
        totalV1 = Score(totalV1.falsePainted + v1.falsePainted, totalV1.missed + v1.missed)
        totalV2 = Score(totalV2.falsePainted + v2.falsePainted, totalV2.missed + v2.missed)
        val stepShare = validStepShare(frames)?.let { "${(it * 100).roundToInt()}%" } ?: "-"
        println("| ${label.sessionId} | ${scenario.id} | ${v1.falsePainted} | ${v1.missed} | ${v2.falsePainted} | ${v2.missed} | $stepShare |")
    }
    println("| 합계 | $set 묶음 ${scored}개 | ${totalV1.falsePainted} | ${totalV1.missed} | ${totalV2.falsePainted} | ${totalV2.missed} | - |")
}
