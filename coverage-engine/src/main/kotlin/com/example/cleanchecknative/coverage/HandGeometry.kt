package com.example.cleanchecknative.coverage

import kotlin.math.hypot

data class Point2(val x: Float, val y: Float)

/**
 * 손 영역 기하. 손 영역은 볼록 껍질이 아니라 손바닥 다각형과 두께 있는 뼈대 선분으로 그린다.
 * 볼록 껍질은 벌린 손가락 사이의 빈 공간까지 손으로 보기 때문이다(설계 5.3).
 */
object HandGeometry {
    val PALM_POLYGON: List<Int> = listOf(0, 1, 5, 9, 13, 17)

    val SEGMENTS: List<Pair<Int, Int>> = listOf(
        0 to 1, 1 to 5, 5 to 9, 9 to 13, 13 to 17, 17 to 0,
        1 to 2, 2 to 3, 3 to 4,
        5 to 6, 6 to 7, 7 to 8,
        9 to 10, 10 to 11, 11 to 12,
        13 to 14, 14 to 15, 15 to 16,
        17 to 18, 18 to 19, 19 to 20,
    )

    private val PALM_CENTER_POINTS = listOf(0, 5, 9, 13, 17)
    private const val MIN_PALM_WIDTH_PX = 1f

    fun toPixels(hand: HandObservation, imageWidth: Int, imageHeight: Int): List<Point2> =
        hand.landmarks.map { Point2(it.x * imageWidth, it.y * imageHeight) }

    fun palmWidth(points: List<Point2>): Float = distance(points[5], points[17])

    /**
     * 카메라와의 거리를 비교할 때 쓰는 손 크기: 손바닥 폭(5–17)과 손바닥 길이(손목 0–중지 뿌리 9) 중 큰 값.
     * 손을 옆으로 세우면 폭만, 손가락을 카메라 쪽으로 향하면 길이만 화면에서 짧아지므로, 큰 쪽은 손을 돌려도 덜 변한다.
     * 손 전체가 카메라에 가까워지면 두 값이 함께 커진다.
     */
    fun handSize(points: List<Point2>): Float = maxOf(palmWidth(points), distance(points[0], points[9]))

    fun palmCenter(points: List<Point2>): Point2 =
        Point2(
            PALM_CENTER_POINTS.map { points[it].x }.average().toFloat(),
            PALM_CENTER_POINTS.map { points[it].y }.average().toFloat(),
        )

    fun isUsable(points: List<Point2>): Boolean =
        points.size == Regions.PER_SURFACE && palmWidth(points) >= MIN_PALM_WIDTH_PX

    fun contains(handPoints: List<Point2>, radiusPx: Float, p: Point2): Boolean {
        if (isInsidePolygon(p, PALM_POLYGON.map { handPoints[it] })) return true
        return SEGMENTS.any { (a, b) -> distanceToSegment(p, handPoints[a], handPoints[b]) <= radiusPx }
    }

    fun distance(a: Point2, b: Point2): Float = hypot(a.x - b.x, a.y - b.y)

    private fun isInsidePolygon(p: Point2, polygon: List<Point2>): Boolean {
        var inside = false
        var j = polygon.size - 1
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[j]
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    private fun distanceToSegment(p: Point2, a: Point2, b: Point2): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lengthSq = dx * dx + dy * dy
        if (lengthSq == 0f) return distance(p, a)
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lengthSq).coerceIn(0f, 1f)
        return distance(p, Point2(a.x + t * dx, a.y + t * dy))
    }
}
