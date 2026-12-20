package com.example.cleanchecknative.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ResultSummaryTest {

    private fun cleansedExcept(vararg missed: Int): List<Boolean> = List(21) { it !in missed }

    @Test
    fun `모두 닦았으면 모두 닦음으로 적는다`() {
        assertEquals("21/21 모두 닦음", ResultSummary.surface(cleansedExcept()))
    }

    @Test
    fun `손가락 끝만 놓쳤으면 끝이라고 적는다`() {
        assertEquals("20/21 · 놓친 곳: 검지 끝", ResultSummary.surface(cleansedExcept(8)))
    }

    @Test
    fun `손가락 전체를 놓쳤으면 손가락 이름만, 일부를 놓쳤으면 일부라고 적는다`() {
        assertEquals("16/21 · 놓친 곳: 엄지, 새끼손가락 일부", ResultSummary.surface(cleansedExcept(1, 2, 3, 4, 18)))
    }

    @Test
    fun `손목 쪽을 놓치면 손목이라고 적는다`() {
        assertEquals("20/21 · 놓친 곳: 손목", ResultSummary.surface(cleansedExcept(0)))
    }

    @Test
    fun `저장된 문자열을 읽고 비어 있으면 기록 없음으로 적는다`() {
        val stored = cleansedExcept(12).joinToString(",")
        assertEquals("20/21 · 놓친 곳: 중지 끝", ResultSummary.surface(ResultSummary.parse(stored)))
        assertEquals("기록 없음", ResultSummary.surface(ResultSummary.parse("")))
    }

    @Test
    fun `기록을 지울 때 앱이 만든 미디어 주소만 지운다`() {
        // 평가 빌드의 영상(file://)은 평가 자료 폴더에 남긴다. 평가 기록(frames.jsonl)과 짝이기 때문이다.
        assertEquals(
            listOf("content://media/external/video/media/3", "content://media/external/file/9"),
            ResultSummary.deletableMedia(
                "content://media/external/video/media/3",
                null,
                "content://media/external/file/9",
            ),
        )
        assertEquals(emptyList<String>(), ResultSummary.deletableMedia("file:///data/eval/a.mp4", "", null))
    }
}
