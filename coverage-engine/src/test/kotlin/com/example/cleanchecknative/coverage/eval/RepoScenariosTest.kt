package com.example.cleanchecknative.coverage.eval

import com.example.cleanchecknative.coverage.Regions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 저장소에 있는 대본 파일(docs/eval/scenarios.json)이 채점기에서 그대로 쓰일 수 있는지 확인한다. */
class RepoScenariosTest {

    // Gradle은 모듈 폴더에서, 이 맥의 실행기는 저장소 루트에서 테스트를 돌린다.
    private fun scenariosFile(): File =
        listOf(File("../docs/eval/scenarios.json"), File("docs/eval/scenarios.json")).firstOrNull { it.exists() }
            ?: throw AssertionError("docs/eval/scenarios.json을 찾을 수 없음")

    private val scenarios by lazy { ScenarioFile.parse(scenariosFile().readText()).associateBy { it.id } }

    @Test
    fun `대본 목록은 계획의 표와 같다`() {
        val expected = (0..9).map { "S0$it" } + listOf("S10", "F01", "F02", "F03")
        assertEquals(expected, ScenarioFile.parse(scenariosFile().readText()).map { it.id })
    }

    @Test
    fun `칠하면 안 되는 대본은 84부위 전부를 금지한다`() {
        for (id in listOf("S00", "S05", "S06", "S07", "S10")) {
            assertEquals(id, Regions.ALL.toSet(), scenarios.getValue(id).mustNotPaint)
            assertTrue(id, scenarios.getValue(id).mustPaint.isEmpty())
        }
    }

    @Test
    fun `WHO 6단계 전체 대본은 84부위 전부를 요구한다`() {
        assertEquals(Regions.ALL.toSet(), scenarios.getValue("S01").mustPaint)
    }

    @Test
    fun `팔을 교차한 대본은 한쪽 손등 대본과 정답이 같다`() {
        assertEquals(scenarios.getValue("S04").mustPaint, scenarios.getValue("S08").mustPaint)
        assertEquals(scenarios.getValue("S04").mustNotPaint, scenarios.getValue("S08").mustNotPaint)
    }

    @Test
    fun `포갠 손바닥 대본은 손바닥끼리 대본과 정답이 같다`() {
        assertEquals(scenarios.getValue("S03").mustPaint, scenarios.getValue("S09").mustPaint)
        assertEquals(scenarios.getValue("S03").mustNotPaint, scenarios.getValue("S09").mustNotPaint)
    }
}
