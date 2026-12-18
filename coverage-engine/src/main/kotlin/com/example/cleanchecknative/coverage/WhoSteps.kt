package com.example.cleanchecknative.coverage

import com.example.cleanchecknative.coverage.Surface.BACK
import com.example.cleanchecknative.coverage.Surface.PALM

/**
 * WHO 손 소독 6단계 표(설계 5.4). 단계 번호는 동작 분류 라벨 번호와 같다.
 * 0 손바닥끼리, 1 손등, 2 깍지, 3 손가락 등, 4 엄지, 5 손끝.
 *
 * 표는 어느 손의 어느 면에 문지른 시간을 쌓을 수 있는지만 정한다.
 * 실제로 어느 부위를 문질렀는지는 좌표(rubbing)가 정한다.
 */
object WhoSteps {
    const val STEP_COUNT = 6

    val FINGERS: Set<Int> = setOf(6, 7, 8, 10, 11, 12, 14, 15, 16, 18, 19, 20)
    val THUMB: Set<Int> = setOf(1, 2, 3, 4)
    val TIPS: Set<Int> = setOf(8, 12, 16, 20)
    val PALM_BODY: Set<Int> = setOf(0, 5, 9, 13, 17)
    private val ALL_INDICES: Set<Int> = (0 until Regions.PER_SURFACE).toSet()

    /**
     * 이번 프레임에 누적을 허용할 부위.
     * contact: 상대 손 영역 안에 있는 관절, rubbing: 그중 움직임 조건까지 만족한 관절.
     * step이 null이면 동작 분류 없이 위/아래 손과 카메라를 향한 면으로 정한다.
     */
    fun creditable(
        step: Int?,
        contact: Map<HandSide, Set<Int>>,
        rubbing: Map<HandSide, Set<Int>>,
        palmWidth: Map<HandSide, Float>,
        facing: Map<HandSide, Surface>,
        config: CoverageConfig,
    ): Set<Region> {
        fun rubbed(side: HandSide) = rubbing[side].orEmpty()
        fun credit(side: HandSide, surfaces: List<Surface>, indices: Set<Int>) =
            surfaces.flatMap { surface -> Regions.of(side, surface, indices) }.toSet()

        return when (step) {
            0, 2 -> HandSide.values().flatMap { credit(it, listOf(PALM), rubbed(it)) }.toSet()
            1 -> {
                val top = topHand(palmWidth, config) ?: return emptySet()
                credit(top, listOf(PALM), rubbed(top)) + credit(top.other, listOf(BACK), rubbed(top.other))
            }
            3, 4, 5 -> {
                val targets = when (step) {
                    3 -> FINGERS
                    4 -> THUMB
                    else -> TIPS
                }
                val inner = innerHand(contact, targets) ?: return emptySet()
                val outer = inner.other
                val innerSurfaces = if (step == 3) listOf(BACK) else listOf(PALM, BACK)
                val outerIndices = if (step == 5) rubbed(outer) intersect PALM_BODY else rubbed(outer)
                credit(inner, innerSurfaces, rubbed(inner) intersect targets) + credit(outer, listOf(PALM), outerIndices)
            }
            else -> {
                val top = topHand(palmWidth, config) ?: return emptySet()
                val bottom = top.other
                credit(top, listOf(facing.getValue(top).opposite), rubbed(top)) +
                    credit(bottom, listOf(facing.getValue(bottom)), rubbed(bottom))
            }
        }
    }

    /** 단계에서 '닦이는 쪽' 부위(양손). 다른 손을 문지르는 도구 역할의 손바닥은 넣지 않는다. */
    fun targetRegions(step: Int): Set<Region> =
        TARGETS.getOrNull(step) ?: throw IllegalArgumentException("step $step")

    // 안내 문구가 프레임마다 가장 덜 된 단계를 찾으므로 단계별 목표 부위는 한 번만 만든다.
    private val TARGETS: List<Set<Region>> = (0 until STEP_COUNT).map { buildTargets(it) }

    private fun buildTargets(step: Int): Set<Region> {
        val (surfaces, indices) = when (step) {
            0, 2 -> listOf(PALM) to ALL_INDICES
            1 -> listOf(BACK) to ALL_INDICES
            3 -> listOf(BACK) to FINGERS
            4 -> listOf(PALM, BACK) to THUMB
            5 -> listOf(PALM, BACK) to TIPS
            else -> throw IllegalArgumentException("step $step")
        }
        return HandSide.values().flatMap { hand -> surfaces.flatMap { Regions.of(hand, it, indices) } }.toSet()
    }

    /**
     * 목표 부위 중 칠해진 비율이 가장 낮은 단계.
     * 동점이면 performedSteps(이미 한 단계)에 없는 단계를, 그래도 동점이면 번호가 작은 단계를 고른다.
     * 1단계(손바닥)와 3단계(손깍지)는 목표 부위가 같아서, 이 규칙이 없으면 손깍지 안내가 나오지 않는다.
     */
    fun weakestStep(cleansed: Set<Region>, performedSteps: Set<Int> = emptySet()): Int =
        (0 until STEP_COUNT).minWithOrNull(
            compareBy<Int>(
                { step -> targetRegions(step).let { targets -> targets.count { it in cleansed }.toFloat() / targets.size } },
                { step -> step in performedSteps },
                { step -> step },
            ),
        )!!

    private fun topHand(palmWidth: Map<HandSide, Float>, config: CoverageConfig): HandSide? {
        val left = palmWidth[HandSide.LEFT] ?: return null
        val right = palmWidth[HandSide.RIGHT] ?: return null
        if (left <= 0f || right <= 0f) return null
        return when {
            left / right >= config.minTopHandWidthRatio -> HandSide.LEFT
            right / left >= config.minTopHandWidthRatio -> HandSide.RIGHT
            else -> null
        }
    }

    private fun innerHand(contact: Map<HandSide, Set<Int>>, targets: Set<Int>): HandSide? {
        val left = contact[HandSide.LEFT].orEmpty().count { it in targets }
        val right = contact[HandSide.RIGHT].orEmpty().count { it in targets }
        return when {
            left > right -> HandSide.LEFT
            right > left -> HandSide.RIGHT
            else -> null
        }
    }
}
