package com.example.cleanchecknative.coverage.eval

import com.example.cleanchecknative.coverage.HandSide.LEFT
import com.example.cleanchecknative.coverage.Regions
import com.example.cleanchecknative.coverage.Surface.PALM
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ScenariosTest {

    @Test
    fun `부위 표기를 해석한다`() {
        assertEquals(21, RegionSpec.parse("Right-back:*").size)
        assertEquals(Regions.of(LEFT, PALM, listOf(1, 2, 3, 4, 8)), RegionSpec.parse("Left-palm:1-4,8"))
        assertThrows(IllegalArgumentException::class.java) { RegionSpec.parse("Left-palm:21") }
        assertThrows(IllegalArgumentException::class.java) { RegionSpec.parse("Middle-palm:1") }
    }

    @Test
    fun `금지와 필수가 겹치는 대본은 거부한다`() {
        val json = """[{"id":"X","title":"겹침","mustPaint":["Left-palm:1-4"],"mustNotPaint":["Left-palm:4"]}]"""
        assertThrows(IllegalArgumentException::class.java) { ScenarioFile.parse(json) }
    }

    @Test
    fun `sessions csv를 읽는다`() {
        assertEquals(
            listOf(SessionLabel("20261220-101500", "S03", "A")),
            parseSessionsCsv("session_id,scenario_id,set\n20261220-101500,S03,A\n"),
        )
    }
}
