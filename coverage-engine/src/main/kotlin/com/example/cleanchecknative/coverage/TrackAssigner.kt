package com.example.cleanchecknative.coverage

import com.example.cleanchecknative.coverage.HandGeometry.distance
import kotlin.math.abs

/**
 * 프레임마다 감지된 손을 사용자의 왼손/오른손에 짝짓는다(설계 5.2).
 *
 * 최근에 본 트랙이 있으면 직전 손목 위치와의 거리로 짝지어, 손을 교차해도 좌우가 바뀌지 않게 한다.
 * 트랙을 trackReacquireMs보다 오래 놓쳤을 때만 MediaPipe 좌우 라벨을 쓴다.
 * 한쪽 트랙만 최근일 때 혼자 보인 손은, 그 트랙 가까이(trackMaxJumpPalmWidths)에 있을 때만 같은 손으로 본다.
 * 거리로 구분되지 않을 만큼 손들이 붙어 있으면(trackAmbiguityPalmWidths) 라벨을 따른다. 한 손만 보일 때도, 두 손이 함께 보일 때도 그렇다.
 */
class TrackAssigner(private val config: CoverageConfig) {

    private class Track(var wrist: Point2, var lastSeenMs: Long)

    private val tracks = mutableMapOf<HandSide, Track>()

    /**
     * 반환: 사용자 기준 손 → 입력 순번. 입력은 최대 2개만 쓴다.
     * wrists, palmWidths, labels는 같은 순서의 손마다 손목 픽셀 좌표, 손바닥 폭(픽셀), MediaPipe 좌우 라벨이다.
     * hidden은 다른 손 아래에 가려져 있다고 아는 손이다(설계 5.9). 혼자 보인 손을 그 손으로 보지 않는다.
     */
    fun assign(
        timestampMs: Long,
        wrists: List<Point2>,
        palmWidths: List<Float>,
        labels: List<String>,
        hidden: HandSide? = null,
    ): Map<HandSide, Int> {
        val count = minOf(wrists.size, palmWidths.size, labels.size, 2)
        val fresh = tracks.filterValues { timestampMs - it.lastSeenMs <= config.trackReacquireMs }
        val assigned: Map<HandSide, Int> = when (count) {
            0 -> emptyMap()
            1 -> assignOne(wrists[0], palmWidths[0], labels[0], if (hidden == null) fresh else fresh - hidden)
            else -> assignTwo(wrists, (palmWidths[0] + palmWidths[1]) / 2f, labels, fresh)
        }
        assigned.forEach { (side, index) ->
            val track = tracks[side]
            if (track == null) {
                tracks[side] = Track(wrists[index], timestampMs)
            } else {
                track.wrist = wrists[index]
                track.lastSeenMs = timestampMs
            }
        }
        return assigned
    }

    private fun assignOne(wrist: Point2, palmWidth: Float, label: String, fresh: Map<HandSide, Track>): Map<HandSide, Int> {
        if (fresh.size == 2) {
            val (nearest, farther) = fresh.entries.sortedBy { (_, track) -> distance(wrist, track.wrist) }
            val gap = distance(wrist, farther.value.wrist) - distance(wrist, nearest.value.wrist)
            if (gap < config.trackAmbiguityPalmWidths * palmWidth) {
                sideFromLabel(label)?.let { return mapOf(it to 0) }
            }
            return mapOf(nearest.key to 0)
        }
        if (fresh.size == 1) {
            // 다른 손은 trackReacquireMs 넘게 안 보였다. 가까우면 방금까지 보던 손이고,
            // 멀면 가려졌던 다른 손이 돌아온 것일 수 있다. 무조건 붙이면 좌우가 뒤바뀐 채 이어진다.
            val (side, track) = fresh.entries.first()
            if (distance(wrist, track.wrist) <= config.trackMaxJumpPalmWidths * palmWidth) {
                return mapOf(side to 0)
            }
        }
        val side = sideFromLabel(label) ?: return emptyMap()
        return mapOf(side to 0)
    }

    private fun assignTwo(
        wrists: List<Point2>,
        meanPalmWidth: Float,
        labels: List<String>,
        fresh: Map<HandSide, Track>,
    ): Map<HandSide, Int> {
        val byLabel = labelPair(labels)
        // 두 짝짓기의 거리 차가 이보다 작으면 거리로는 어느 쪽인지 알 수 없다(포갠 손바닥 등).
        val tolerance = config.trackAmbiguityPalmWidths * meanPalmWidth
        val left = fresh[HandSide.LEFT]
        val right = fresh[HandSide.RIGHT]
        if (left != null && right != null) {
            val keep = distance(wrists[0], left.wrist) + distance(wrists[1], right.wrist)
            val swap = distance(wrists[0], right.wrist) + distance(wrists[1], left.wrist)
            if (abs(keep - swap) < tolerance && byLabel != null) return byLabel
            return if (keep <= swap) mapOf(HandSide.LEFT to 0, HandSide.RIGHT to 1)
            else mapOf(HandSide.RIGHT to 0, HandSide.LEFT to 1)
        }
        if (fresh.size == 1) {
            val (side, track) = fresh.entries.first()
            val d0 = distance(wrists[0], track.wrist)
            val d1 = distance(wrists[1], track.wrist)
            if (abs(d0 - d1) < tolerance && byLabel != null) return byLabel
            val nearer = if (d0 <= d1) 0 else 1
            return mapOf(side to nearer, side.other to 1 - nearer)
        }
        if (byLabel != null) return byLabel
        // 전면 카메라 이미지는 반전되지 않으므로 사용자의 오른손이 화면 왼쪽(x가 작은 쪽)에 보인다.
        val rightIndex = if (wrists[0].x <= wrists[1].x) 0 else 1
        return mapOf(HandSide.RIGHT to rightIndex, HandSide.LEFT to 1 - rightIndex)
    }

    /** 두 라벨이 모두 읽히고 서로 다르면 그 짝짓기, 아니면 null. */
    private fun labelPair(labels: List<String>): Map<HandSide, Int>? {
        val first = sideFromLabel(labels[0]) ?: return null
        val second = sideFromLabel(labels[1]) ?: return null
        return if (first != second) mapOf(first to 0, second to 1) else null
    }

    private fun sideFromLabel(label: String): HandSide? {
        val side = when (label) {
            "Left" -> HandSide.LEFT
            "Right" -> HandSide.RIGHT
            else -> return null
        }
        return if (config.swapHandednessLabel) side.other else side
    }
}
