package com.example.cleanchecknative.domain

/**
 * 저장된 손씻기 결과를 사람이 읽는 문장으로 바꾼다.
 *
 * 결과 목록은 예전에 "닦은 키포인트 번호: 0, 1, 5, 6..."처럼 MediaPipe 관절 번호를 그대로 보여 줘서,
 * 어디를 놓쳤는지 알려면 번호표를 따로 봐야 했다. 이제 손 한 면(21부위)마다 닦은 수와 놓친 손가락을 적는다.
 * 부위 번호는 MediaPipe 관절 번호다: 0 손목, 1~4 엄지, 5~8 검지, 9~12 중지, 13~16 약지, 17~20 새끼손가락(각 끝이 마지막 번호).
 * 안드로이드에 의존하지 않으므로 JVM 테스트(ResultSummaryTest)로 확인한다.
 */
object ResultSummary {
    private const val PER_SURFACE = 21

    private class Part(val name: String, val indices: IntRange) {
        val tip: Int get() = indices.last
    }

    private val WRIST = 0
    private val FINGERS = listOf(
        Part("엄지", 1..4),
        Part("검지", 5..8),
        Part("중지", 9..12),
        Part("약지", 13..16),
        Part("새끼손가락", 17..20),
    )

    /** WashResultEntity에 "true,false,..."로 저장한 문자열을 읽는다. 비어 있으면 빈 목록. */
    fun parse(stored: String): List<Boolean> =
        if (stored.isBlank()) emptyList() else stored.split(',').map { it.trim().toBoolean() }

    /** 손 한 면의 요약. 예: "20/21 · 놓친 곳: 검지 끝". 21부위가 아니면(옛 기록이나 빈 값) "기록 없음". */
    fun surface(cleansed: List<Boolean>): String {
        if (cleansed.size != PER_SURFACE) return "기록 없음"
        val count = cleansed.count { it }
        val missed = missedParts(cleansed)
        return if (missed.isEmpty()) "$count/$PER_SURFACE 모두 닦음"
        else "$count/$PER_SURFACE · 놓친 곳: ${missed.joinToString(", ")}"
    }

    private fun missedParts(cleansed: List<Boolean>): List<String> {
        val parts = mutableListOf<String>()
        if (!cleansed[WRIST]) parts += "손목"
        for (finger in FINGERS) {
            val missed = finger.indices.filter { !cleansed[it] }
            when {
                missed.isEmpty() -> Unit
                missed.size == finger.indices.count() -> parts += finger.name
                missed == listOf(finger.tip) -> parts += "${finger.name} 끝"
                else -> parts += "${finger.name} 일부"
            }
        }
        return parts
    }

    /**
     * 기록을 지울 때 함께 지울 파일 주소. 앱이 MediaStore에 만든 것(content://)만 고른다.
     * 평가 빌드의 영상(file://)은 평가 자료 폴더의 frames.jsonl과 짝이라 남긴다.
     */
    fun deletableMedia(vararg paths: String?): List<String> =
        paths.filterNotNull().filter { it.startsWith("content://") }
}
