package com.example.cleanchecknative.coverage

/** 사용자 기준 왼손/오른손. label은 앱 화면과 저장 형식이 쓰는 이름이다. */
enum class HandSide(val label: String) {
    LEFT("Left"), RIGHT("Right");

    val other: HandSide get() = if (this == LEFT) RIGHT else LEFT
}

enum class Surface(val label: String) {
    PALM("palm"), BACK("back");

    val opposite: Surface get() = if (this == PALM) BACK else PALM
}

/** 84부위 중 하나. index는 MediaPipe 관절 번호(0..20)이자 손 그림 영역 번호다. */
data class Region(val hand: HandSide, val surface: Surface, val index: Int)

object Regions {
    const val PER_SURFACE = 21

    val ALL: Set<Region> = HandSide.values().flatMap { hand ->
        Surface.values().flatMap { surface -> (0 until PER_SURFACE).map { Region(hand, surface, it) } }
    }.toSet()

    fun of(hand: HandSide, surface: Surface, indices: Iterable<Int>): Set<Region> =
        indices.map { Region(hand, surface, it) }.toSet()
}
