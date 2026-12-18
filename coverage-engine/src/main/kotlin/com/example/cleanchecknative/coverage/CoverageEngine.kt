package com.example.cleanchecknative.coverage

import com.example.cleanchecknative.coverage.HandGeometry.contains
import com.example.cleanchecknative.coverage.HandGeometry.isUsable
import com.example.cleanchecknative.coverage.HandGeometry.palmCenter
import com.example.cleanchecknative.coverage.HandGeometry.palmWidth
import com.example.cleanchecknative.coverage.HandGeometry.toPixels
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 새 부위 판정(버전 2, 설계 5.3·5.4).
 *
 * 한 부위는 아래를 모두 만족한 프레임의 시간만 쌓고, 쌓인 시간이 dwellToPaintMs를 넘으면 칠한다.
 * 1. 두 손이 이번 프레임에 실제로 보였다.
 * 2. 그 관절이 상대 손 영역(손바닥 다각형 + 두께 있는 뼈대) 안에 있다.
 * 3. 두 손의 손바닥 폭 비율이 maxPalmWidthRatio 이하다(같은 거리).
 * 4. 그 관절이 상대 손에 대해 최근 motionWindowMs 동안 minRelativeMotion 이상 움직였다.
 * 5. WHO 단계 표(또는 동작 분류가 없을 때 위/아래 손 규칙)가 그 면을 허용한다.
 *
 * 시계는 관찰의 timestampMs만 쓴다. 그래서 녹화본을 다시 돌려도 결과가 같다.
 */
class CoverageEngine(private val config: CoverageConfig = CoverageConfig()) : CoverageJudge {

    companion object {
        const val VERSION = 2

        /**
         * 동작 분류 결과를 이번 손 프레임의 WHO 단계로 쓸 수 있으면 그 단계(0–5), 아니면 null.
         * 신뢰도가 minActionConfidence 이상이고, 분류한 카메라 프레임과의 시간 차가 actionMaxAgeMs 이하여야 한다.
         */
        fun validStep(action: ActionObservation?, timestampMs: Long, config: CoverageConfig): Int? {
            if (action == null) return null
            if (action.classId !in 0 until WhoSteps.STEP_COUNT) return null
            if (action.confidence < config.minActionConfidence) return null
            if (abs(timestampMs - action.frameTimestampMs) > config.actionMaxAgeMs) return null
            return action.classId
        }
    }

    override val version: Int = VERSION

    private class Sample(val timestampMs: Long, val x: Float, val y: Float)

    private val trackAssigner = TrackAssigner(config)
    private val orientation = OrientationEstimator(config.orientationConfirmFrames)
    private val rubbed = mutableMapOf<Region, Long>()
    // 칠해진 부위는 늘기만 하므로, 바뀔 때만 새 집합으로 바꿔 프레임마다 복사하지 않는다.
    private var cleansed: Set<Region> = emptySet()
    private val motionSamples = mutableMapOf<Pair<HandSide, Int>, ArrayDeque<Sample>>()
    private val stepMs = LongArray(WhoSteps.STEP_COUNT)
    private var performedSteps: Set<Int> = emptySet()
    private var lastTimestampMs: Long? = null

    fun rubbedMs(region: Region): Long = rubbed[region] ?: 0L

    override fun onFrame(observation: FrameObservation): CoverageSnapshot {
        val t = observation.timestampMs
        val previous = lastTimestampMs
        val dt = if (previous == null) 0L else (t - previous).coerceIn(0L, config.maxFrameGapMs)
        lastTimestampMs = if (previous == null) t else maxOf(previous, t)

        val usable = observation.hands
            .map { toPixels(it, observation.imageWidth, observation.imageHeight) to it.handedness }
            .filter { (points, _) -> isUsable(points) }
            .take(2)
        val assigned = trackAssigner.assign(
            t,
            usable.map { it.first[0] },
            usable.map { palmWidth(it.first) },
            usable.map { it.second },
        )
        val hands: Map<HandSide, List<Point2>> = assigned.mapValues { (_, index) -> usable[index].first }
        hands.forEach { (side, points) -> orientation.update(side, points) }
        val facing = HandSide.values().associateWith { orientation.current(it) }

        val step = validStep(observation.action, t, config)

        val left = hands[HandSide.LEFT]
        val right = hands[HandSide.RIGHT]
        if (left != null && right != null) {
            accumulate(t, dt, left, right, step, facing)
            if (step != null) countStep(step, dt)
        }

        return CoverageSnapshot(
            cleansed = cleansed,
            facingCamera = facing,
            activeStep = step,
            wristsPx = hands.mapValues { (_, points) -> points[0] },
            performedSteps = performedSteps,
            palmWidthsPx = hands.mapValues { (_, points) -> palmWidth(points) },
        )
    }

    /** 두 손이 보이는 프레임에서 동작 분류가 가리킨 단계의 시간을 쌓는다. 안내 문구가 아직 안 한 단계를 고를 때 쓴다. */
    private fun countStep(step: Int, dt: Long) {
        stepMs[step] += dt
        if (stepMs[step] >= config.dwellToPaintMs && step !in performedSteps) {
            performedSteps = performedSteps + step
        }
    }

    private fun accumulate(
        t: Long,
        dt: Long,
        left: List<Point2>,
        right: List<Point2>,
        step: Int?,
        facing: Map<HandSide, Surface>,
    ) {
        val points = mapOf(HandSide.LEFT to left, HandSide.RIGHT to right)
        val widths = points.mapValues { (_, p) -> palmWidth(p) }
        val meanWidth = (widths.getValue(HandSide.LEFT) + widths.getValue(HandSide.RIGHT)) / 2f

        val contact = HandSide.values().associateWith { side ->
            val own = points.getValue(side)
            val other = points.getValue(side.other)
            val radius = config.fingerRadiusRatio * widths.getValue(side.other)
            own.indices.filter { contains(other, radius, own[it]) }.toSet()
        }

        val moving = HandSide.values().associateWith { side ->
            val own = points.getValue(side)
            val center = palmCenter(points.getValue(side.other))
            own.indices.filter { i ->
                val samples = motionSamples.getOrPut(side to i) { ArrayDeque() }
                samples.addLast(Sample(t, (own[i].x - center.x) / meanWidth, (own[i].y - center.y) / meanWidth))
                prune(samples, t)
                extent(samples) >= config.minRelativeMotion
            }.toSet()
        }

        val widthRatio = widths.values.max() / widths.values.min()
        if (widthRatio > config.maxPalmWidthRatio) return

        val rubbing = HandSide.values().associateWith { contact.getValue(it) intersect moving.getValue(it) }
        WhoSteps.creditable(step, contact, rubbing, widths, facing, config).forEach { region ->
            val total = (rubbed[region] ?: 0L) + dt
            rubbed[region] = total
            if (total >= config.dwellToPaintMs && region !in cleansed) cleansed = cleansed + region
        }
    }

    /**
     * motionWindowMs보다 오래된 표본을 버린다. 단, 표본이 minMotionSamples개 이하로 줄어들면 더 버리지 않는다.
     * maxMotionWindowMs(motionWindowMs가 더 길면 그 값)보다 오래된 표본은 언제나 버린다.
     */
    private fun prune(samples: ArrayDeque<Sample>, t: Long) {
        val maxAgeMs = maxOf(config.maxMotionWindowMs, config.motionWindowMs)
        while (samples.isNotEmpty()) {
            val age = t - samples.first().timestampMs
            val expired = age > maxAgeMs ||
                (age > config.motionWindowMs && samples.size > config.minMotionSamples)
            if (!expired) break
            samples.removeFirst()
        }
    }

    /**
     * 표본들을 감싸는 상자의 대각선. 표본이 2개 미만이면 0.
     * 표본이 4개 이상이면 축마다 가장 큰 값과 가장 작은 값을 하나씩 뺀 범위를 쓴다(한 프레임만 튄 좌표 무시).
     */
    private fun extent(samples: ArrayDeque<Sample>): Float {
        if (samples.size < 2) return 0f
        val trim = samples.size >= 4
        return hypot(range(samples, trim) { it.x }, range(samples, trim) { it.y })
    }

    private inline fun range(samples: ArrayDeque<Sample>, trim: Boolean, value: (Sample) -> Float): Float {
        var max1 = Float.NEGATIVE_INFINITY
        var max2 = Float.NEGATIVE_INFINITY
        var min1 = Float.POSITIVE_INFINITY
        var min2 = Float.POSITIVE_INFINITY
        for (sample in samples) {
            val v = value(sample)
            if (v > max1) {
                max2 = max1
                max1 = v
            } else if (v > max2) {
                max2 = v
            }
            if (v < min1) {
                min2 = min1
                min1 = v
            } else if (v < min2) {
                min2 = v
            }
        }
        return if (trim) max2 - min2 else max1 - min1
    }
}
