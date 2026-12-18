package com.example.cleanchecknative.ui.handwash

import com.example.cleanchecknative.coverage.HandGeometry
import com.example.cleanchecknative.coverage.HandSide
import com.example.cleanchecknative.coverage.Point2

/**
 * 손씻기 중 손이 움직이는지 본다. 움직임이 2초 동안 없으면 화면이 손씻기를 끝낸다.
 *
 * 손목이 마지막으로 '움직였다'고 본 자리에서 손바닥 폭의 thresholdPalmWidths배를 넘게 벗어나야 움직임으로 본다.
 * 직전 프레임과 비교하면, 가만히 있어도 좌표가 몇 픽셀씩 떨려 매번 움직임으로 잡혀 끝나지 않는다.
 * 손바닥 폭에 비례하게 하여 카메라와의 거리나 화면 해상도가 달라도 같은 기준이 되게 한다.
 * 안드로이드에 의존하지 않으므로 JVM 테스트(MovementDetectorTest)로 확인한다.
 */
class MovementDetector(private val thresholdPalmWidths: Float = 0.1f) {

    private val anchors = mutableMapOf<HandSide, Point2>()

    /** 이번 프레임에 한 손이라도 움직였으면 true. 처음 보는 손은 움직인 것으로 본다. */
    fun update(wrists: Map<HandSide, Point2>, palmWidthsPx: Map<HandSide, Float>): Boolean {
        var moved = false
        wrists.forEach { (side, wrist) ->
            val anchor = anchors[side]
            val limit = thresholdPalmWidths * (palmWidthsPx[side] ?: 0f)
            if (anchor == null || HandGeometry.distance(anchor, wrist) > limit) {
                anchors[side] = wrist
                moved = true
            }
        }
        return moved
    }

    fun reset() = anchors.clear()
}
