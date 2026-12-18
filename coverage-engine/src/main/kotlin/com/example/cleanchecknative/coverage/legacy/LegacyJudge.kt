// 2026-12-18 commoner-choi 수정: HandwashingViewModel의 예전 판정 로직을 비교용으로 옮김. 시스템 시계 대신 관찰 시각을 쓰고 안드로이드 타입을 엔진 타입으로 바꾼 것 외에는 동작을 그대로 둔다 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.coverage.legacy

import com.example.cleanchecknative.coverage.ActionObservation
import com.example.cleanchecknative.coverage.CoverageJudge
import com.example.cleanchecknative.coverage.CoverageSnapshot
import com.example.cleanchecknative.coverage.FrameObservation
import com.example.cleanchecknative.coverage.HandSide
import com.example.cleanchecknative.coverage.Point2
import com.example.cleanchecknative.coverage.Point3
import com.example.cleanchecknative.coverage.Region
import com.example.cleanchecknative.coverage.Surface

/**
 * 예전 판정(버전 1). 2026-12-18 이전 HandwashingViewModel의 판정 함수들을 같은 동작으로 옮겼다.
 * 녹화본에서 새 판정과 같은 입력으로 돌려 전후 숫자를 내는 데만 쓴다.
 *
 * 녹화본 재현의 한계: 실제 앱은 버려진 카메라 프레임에서도 YOLO가 돌아 카운터가 올랐지만,
 * 여기서는 손 프레임(관찰) 하나마다 YOLO 결과를 한 번만 반영한다.
 */
class LegacyJudge : CoverageJudge {

    companion object {
        const val VERSION = 1

        private const val CONTACT_TIME_THRESHOLD_MS = 50L
        private const val SWIPE_THRESHOLD = 5
        private const val ORIENTATION_CONFIRM_FRAMES = 5
        private const val YOLO_CONSECUTIVE_FRAME_THRESHOLD = 5
        private const val YOLO_CUMULATIVE_FRAME_THRESHOLD = 8
        private const val DEACTIVATION_HOLD_MS = 100L

        /** 예전 단계별 부위 표(키는 "손-면") */
        private val WASH_ZONES: Map<String, Map<String, List<Int>>> = mapOf(
            "STEP_1" to mapOf("Left-palm" to (0..20).toList().minus(setOf(4, 8, 12, 16, 20)), "Right-palm" to (0..20).toList().minus(setOf(4, 8, 12, 16, 20))),
            "STEP_2" to mapOf("Left-back" to (0..20).toList().minus(setOf(2, 3, 4)), "Right-back" to (0..20).toList().minus(setOf(2, 3, 4))),
            "STEP_3" to mapOf("Left-palm" to listOf(5, 9, 13, 17), "Right-palm" to listOf(5, 9, 13, 17), "Left-back" to listOf(7, 8, 11, 12, 15, 16, 19, 20), "Right-back" to listOf(7, 8, 11, 12, 15, 16, 19, 20)),
            "STEP_4" to mapOf("Left-palm" to listOf(6, 7, 8, 10, 11, 12, 14, 15, 16, 18, 19, 20), "Right-palm" to listOf(6, 7, 8, 10, 11, 12, 14, 15, 16, 18, 19, 20)),
            "STEP_5" to mapOf("Left-palm" to (1..4).toList(), "Right-palm" to (1..4).toList(), "Left-back" to (1..4).toList(), "Right-back" to (1..4).toList()),
            "STEP_6" to mapOf("Left-palm" to listOf(8, 12, 16, 20), "Right-palm" to listOf(8, 12, 16, 20)),
        )
        private val HANDS = listOf("Left", "Right")
        private val SIDES = listOf("palm", "back")
    }

    override val version: Int = VERSION

    private val kalmanFiltersLeft = mutableMapOf<Int, KalmanFilter2D>()
    private val kalmanFiltersRight = mutableMapOf<Int, KalmanFilter2D>()
    private val cleansedState = HANDS.associateWith { SIDES.associateWith { MutableList(21) { false } } }
    private val contactTimers = HANDS.associateWith { SIDES.associateWith { MutableList(21) { 0L } } }
    private val swipeCounters = HANDS.associateWith { SIDES.associateWith { MutableList(21) { 0 } } }
    private val lastContactState = HANDS.associateWith { SIDES.associateWith { MutableList(21) { false } } }
    private val stableOrientations = mutableMapOf("Left" to "palm", "Right" to "palm")
    private val orientationCounters = mutableMapOf("Left" to 0, "Right" to 0)
    private val lastKnownSmoothedLandmarks = mutableMapOf<String, List<Point2>>()

    private var yoloDetectedClassId = -1
    private var currentYoloClass = -1
    private var yoloClassCounter = 0
    private val yoloCumulativeCounters = mutableMapOf<String, Int>()
    private var lastYoloDetectionTime = 0L
    private var lastDetectedYoloClass = -1
    private var lastEffectiveYoloId = -1

    override fun onFrame(observation: FrameObservation): CoverageSnapshot {
        val now = observation.timestampMs
        val action = observation.action
        if (action != null) onDetect(action, now) else onEmptyDetect()

        val detectedHands = mutableMapOf<String, List<Point3>>()
        val hands = observation.hands
        when (hands.size) {
            1 -> detectedHands[hands[0].handedness] = hands[0].landmarks
            2 -> {
                val hand1 = hands[0].landmarks
                val hand2 = hands[1].landmarks
                if (hand1[0].x < hand2[0].x) {
                    detectedHands["Right"] = hand1
                    detectedHands["Left"] = hand2
                } else {
                    detectedHands["Right"] = hand2
                    detectedHands["Left"] = hand1
                }
            }
        }

        val width = observation.imageWidth
        val height = observation.imageHeight
        val smoothedLeft = detectedHands["Left"]?.let { updateKalmanFilters(kalmanFiltersLeft, it, width, height) }
        val smoothedRight = detectedHands["Right"]?.let { updateKalmanFilters(kalmanFiltersRight, it, width, height) }
        if (smoothedLeft != null) lastKnownSmoothedLandmarks["Left"] = smoothedLeft
        if (smoothedRight != null) lastKnownSmoothedLandmarks["Right"] = smoothedRight

        updateHybridCleansedStatus(
            lastKnownSmoothedLandmarks["Left"],
            lastKnownSmoothedLandmarks["Right"],
            detectedHands["Left"],
            detectedHands["Right"],
            now,
        )

        val wrists = mutableMapOf<HandSide, Point2>()
        smoothedLeft?.getOrNull(0)?.let { wrists[HandSide.LEFT] = it }
        smoothedRight?.getOrNull(0)?.let { wrists[HandSide.RIGHT] = it }
        return CoverageSnapshot(
            cleansed = cleansedRegions(),
            facingCamera = mapOf(
                HandSide.LEFT to surfaceOf(stableOrientations.getValue("Left")),
                HandSide.RIGHT to surfaceOf(stableOrientations.getValue("Right")),
            ),
            activeStep = lastEffectiveYoloId.takeIf { it in 0..5 },
            wristsPx = wrists,
        )
    }

    private fun onEmptyDetect() {
        yoloDetectedClassId = -1
    }

    private fun onDetect(action: ActionObservation, now: Long) {
        val detectedClass = action.classId
        yoloDetectedClassId = detectedClass
        if (detectedClass != -1) {
            lastYoloDetectionTime = now
            lastDetectedYoloClass = detectedClass
        }
        if (detectedClass == currentYoloClass) {
            yoloClassCounter++
        } else {
            currentYoloClass = detectedClass
            yoloClassCounter = 1
        }
    }

    private fun updateKalmanFilters(filters: MutableMap<Int, KalmanFilter2D>, landmarks: List<Point3>, width: Int, height: Int): List<Point2> =
        landmarks.mapIndexed { index, landmark ->
            val px = landmark.x * width
            val py = landmark.y * height
            val kf = filters.getOrPut(index) { KalmanFilter2D(px, py) }
            kf.predict()
            kf.update(floatArrayOf(px, py))
            val (smoothedX, smoothedY) = kf.getPosition()
            Point2(smoothedX, smoothedY)
        }

    private fun getZoneKeyForYoloId(yoloId: Int): String? = when (yoloId) {
        0 -> "STEP_1"
        1 -> "STEP_2"
        2 -> "STEP_3"
        3 -> "STEP_4"
        4 -> "STEP_5"
        5 -> "STEP_6"
        else -> null
    }

    private fun updateHybridCleansedStatus(
        leftSmoothed: List<Point2>?,
        rightSmoothed: List<Point2>?,
        leftOriginal: List<Point3>?,
        rightOriginal: List<Point3>?,
        now: Long,
    ) {
        val yoloId = yoloDetectedClassId
        val isHoldActive = now - lastYoloDetectionTime < DEACTIVATION_HOLD_MS
        val effectiveYoloId = if (yoloId != -1) yoloId else if (isHoldActive) lastDetectedYoloClass else -1
        lastEffectiveYoloId = effectiveYoloId

        val topHand = getTopHand(leftOriginal, rightOriginal)
        val cumulativeKey = when (effectiveYoloId) {
            1, 5 -> topHand?.let { "$effectiveYoloId-$it" }
            -1 -> null
            else -> effectiveYoloId.toString()
        }
        if (cumulativeKey != null) {
            yoloCumulativeCounters[cumulativeKey] = (yoloCumulativeCounters[cumulativeKey] ?: 0) + 1
        }

        processYoloBasedCleansing(effectiveYoloId, cumulativeKey, leftOriginal, rightOriginal)

        if (leftSmoothed == null || rightSmoothed == null || leftOriginal == null || rightOriginal == null) {
            resetAllContactStates()
            return
        }

        val leftHull = getConvexHull(leftSmoothed)
        val rightHull = getConvexHull(rightSmoothed)
        if (leftHull.isEmpty() || rightHull.isEmpty()) {
            resetAllContactStates()
            return
        }

        val activeWashZone = getZoneKeyForYoloId(effectiveYoloId)?.let { WASH_ZONES[it] }
        if (activeWashZone != null) {
            checkContactForScenario("Left", leftSmoothed, rightHull, now, "palm", activeWashZone["Left-palm"])
            checkContactForScenario("Right", rightSmoothed, leftHull, now, "palm", activeWashZone["Right-palm"])
            checkContactForScenario("Left", leftSmoothed, rightHull, now, "back", activeWashZone["Left-back"])
            checkContactForScenario("Right", rightSmoothed, leftHull, now, "back", activeWashZone["Right-back"])
        } else {
            val leftIsPalm = estimateAndStabilizeOrientation(leftOriginal, "Left")
            val rightIsPalm = estimateAndStabilizeOrientation(rightOriginal, "Right")
            when {
                (leftIsPalm && !rightIsPalm) || (!leftIsPalm && rightIsPalm) -> {
                    checkContactForScenario("Left", leftSmoothed, rightHull, now, "palm", null)
                    checkContactForScenario("Right", rightSmoothed, leftHull, now, "palm", null)
                }
                !leftIsPalm && !rightIsPalm -> {
                    if (yoloId != 0 && yoloId != 2) {
                        checkContactForScenario("Left", leftSmoothed, rightHull, now, "back", null)
                        checkContactForScenario("Right", rightSmoothed, leftHull, now, "back", null)
                    }
                }
                else -> {
                    checkContactForScenario("Left", leftSmoothed, rightHull, now, "palm", null)
                    checkContactForScenario("Right", rightSmoothed, leftHull, now, "palm", null)
                }
            }
        }
    }

    private fun processYoloBasedCleansing(
        yoloId: Int,
        cumulativeKey: String?,
        leftOriginal: List<Point3>?,
        rightOriginal: List<Point3>?,
    ) {
        val consecutiveThreshold = if (yoloId == 5) 3 else YOLO_CONSECUTIVE_FRAME_THRESHOLD
        val cumulativeThreshold = if (yoloId == 5) 4 else YOLO_CUMULATIVE_FRAME_THRESHOLD

        val consecutiveMet = yoloClassCounter >= consecutiveThreshold && yoloId == currentYoloClass
        val cumulativeMet = cumulativeKey != null && (yoloCumulativeCounters[cumulativeKey] ?: 0) >= cumulativeThreshold

        if (consecutiveMet || cumulativeMet) {
            when (yoloId) {
                0 -> markZoneAsCleansed("STEP_1")
                2 -> markZoneAsCleansed("STEP_3")
                3 -> markZoneAsCleansed("STEP_4")
                1 -> {
                    val topHand = getTopHand(leftOriginal, rightOriginal)
                    val bottomHand = if (topHand == "Left") "Right" else "Left"
                    WASH_ZONES.getValue("STEP_2").forEach { (key, points) ->
                        val (hand, surface) = key.split('-')
                        if (hand == bottomHand && surface == "back") markSpecificPointsAsCleansed(hand, surface, points)
                    }
                }
                5 -> {
                    val topHand = getTopHand(leftOriginal, rightOriginal)
                    topHand?.let {
                        WASH_ZONES.getValue("STEP_6").forEach { (key, points) ->
                            val (hand, surface) = key.split('-')
                            if (hand == it && surface == "palm") markSpecificPointsAsCleansed(hand, surface, points)
                        }
                    }
                }
                4 -> markZoneAsCleansed("STEP_5")
            }
            yoloClassCounter = 0
            if (cumulativeKey != null) yoloCumulativeCounters[cumulativeKey] = 0
        }
    }

    private fun getTopHand(left: List<Point3>?, right: List<Point3>?): String? {
        if (left.isNullOrEmpty() || right.isNullOrEmpty()) return null
        val leftAvgZ = left.map { it.z }.average()
        val rightAvgZ = right.map { it.z }.average()
        return if (leftAvgZ < rightAvgZ) "Left" else "Right"
    }

    private fun markZoneAsCleansed(zoneKey: String) {
        WASH_ZONES.getValue(zoneKey).forEach { (sideKey, points) ->
            val (hand, surface) = sideKey.split('-')
            markSpecificPointsAsCleansed(hand, surface, points)
        }
    }

    private fun markSpecificPointsAsCleansed(hand: String, surface: String, pointsToCleanse: List<Int>) {
        val state = cleansedState.getValue(hand).getValue(surface)
        pointsToCleanse.forEach { if (it < state.size) state[it] = true }
    }

    private fun checkContactForScenario(
        handLabel: String,
        points: List<Point2>,
        hull: List<Point2>,
        now: Long,
        targetSide: String,
        allowedKeypoints: List<Int>?,
    ) {
        if (allowedKeypoints != null && allowedKeypoints.isEmpty()) return

        val cleansedSide = cleansedState.getValue(handLabel).getValue(targetSide)
        val swipes = swipeCounters.getValue(handLabel).getValue(targetSide)
        val lastContact = lastContactState.getValue(handLabel).getValue(targetSide)
        val timers = contactTimers.getValue(handLabel).getValue(targetSide)

        points.forEachIndexed { i, point ->
            if (cleansedSide[i]) {
                lastContact[i] = isPointInPolygon(point, hull)
                return@forEachIndexed
            }

            val isInContact = isPointInPolygon(point, hull)
            val wasInContact = lastContact[i]

            var cleansedByTime = false
            if (isInContact) {
                if (timers[i] == 0L) timers[i] = now
                if (now - timers[i] > CONTACT_TIME_THRESHOLD_MS) cleansedByTime = true
            } else {
                timers[i] = 0L
            }

            if (isInContact && !wasInContact) swipes[i]++
            val cleansedBySwipe = swipes[i] >= SWIPE_THRESHOLD

            if ((cleansedByTime || cleansedBySwipe) && (allowedKeypoints == null || i in allowedKeypoints)) {
                cleansedSide[i] = true
            }
            lastContact[i] = isInContact
        }
    }

    private fun resetAllContactStates() {
        for (hand in HANDS) {
            for (side in SIDES) {
                for (i in 0..20) {
                    contactTimers.getValue(hand).getValue(side)[i] = 0L
                    swipeCounters.getValue(hand).getValue(side)[i] = 0
                    lastContactState.getValue(hand).getValue(side)[i] = false
                }
            }
        }
    }

    private fun estimateAndStabilizeOrientation(landmarks: List<Point3>, label: String): Boolean {
        val rawIsPalm = estimatePalmDirection(landmarks, label)
        if (rawIsPalm == (stableOrientations[label] == "palm")) {
            orientationCounters[label] = 0
        } else {
            orientationCounters[label] = (orientationCounters[label] ?: 0) + 1
        }
        if ((orientationCounters[label] ?: 0) > ORIENTATION_CONFIRM_FRAMES) {
            stableOrientations[label] = if (rawIsPalm) "palm" else "back"
            orientationCounters[label] = 0
        }
        return stableOrientations[label] == "palm"
    }

    private fun estimatePalmDirection(landmarks: List<Point3>, label: String): Boolean {
        if (landmarks.size < 21) return true
        val wrist = landmarks[0]
        val indexMcp = landmarks[5]
        val pinkyMcp = landmarks[17]
        val v1x = indexMcp.x - wrist.x
        val v1y = indexMcp.y - wrist.y
        val v2x = pinkyMcp.x - wrist.x
        val v2y = pinkyMcp.y - wrist.y
        val normalZ = v1x * v2y - v1y * v2x
        return if (label == "Left") normalZ > 0 else normalZ < 0
    }

    private fun getConvexHull(points: List<Point2>): List<Point2> {
        if (points.size < 3) return emptyList()
        val sortedPoints = points.sortedWith(compareBy({ it.x }, { it.y }))
        val upper = mutableListOf<Point2>()
        val lower = mutableListOf<Point2>()
        for (point in sortedPoints) {
            while (lower.size >= 2 && crossProduct(lower[lower.size - 2], lower.last(), point) <= 0) lower.removeAt(lower.size - 1)
            lower.add(point)
        }
        for (point in sortedPoints.reversed()) {
            while (upper.size >= 2 && crossProduct(upper[upper.size - 2], upper.last(), point) <= 0) upper.removeAt(upper.size - 1)
            upper.add(point)
        }
        return lower.dropLast(1) + upper.dropLast(1)
    }

    private fun crossProduct(a: Point2, b: Point2, c: Point2): Float = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)

    private fun isPointInPolygon(point: Point2, polygon: List<Point2>): Boolean {
        if (polygon.isEmpty()) return false
        var isInside = false
        var i = 0
        var j = polygon.size - 1
        while (i < polygon.size) {
            if ((polygon[i].y > point.y) != (polygon[j].y > point.y) &&
                (point.x < (polygon[j].x - polygon[i].x) * (point.y - polygon[i].y) / (polygon[j].y - polygon[i].y) + polygon[i].x)
            ) {
                isInside = !isInside
            }
            j = i++
        }
        return isInside
    }

    private fun cleansedRegions(): Set<Region> {
        val result = mutableSetOf<Region>()
        cleansedState.forEach { (hand, sides) ->
            val handSide = if (hand == "Left") HandSide.LEFT else HandSide.RIGHT
            sides.forEach { (side, flags) ->
                flags.forEachIndexed { index, cleansed -> if (cleansed) result.add(Region(handSide, surfaceOf(side), index)) }
            }
        }
        return result
    }

    private fun surfaceOf(label: String): Surface = if (label == "palm") Surface.PALM else Surface.BACK
}
