package com.example.cleanchecknative.coverage

/**
 * 손바닥(PALM)과 손등(BACK) 중 카메라를 향한 면을 이번 프레임 좌표만으로 추정한다.
 * 손목→검지 뿌리, 손목→새끼 뿌리 벡터의 외적 부호를 본다. 예전 estimatePalmDirection과 같은 규칙이다.
 */
fun rawFacing(side: HandSide, points: List<Point2>): Surface {
    val wrist = points[0]
    val v1x = points[5].x - wrist.x
    val v1y = points[5].y - wrist.y
    val v2x = points[17].x - wrist.x
    val v2y = points[17].y - wrist.y
    val normalZ = v1x * v2y - v1y * v2x
    val isPalm = if (side == HandSide.LEFT) normalZ > 0 else normalZ < 0
    return if (isPalm) Surface.PALM else Surface.BACK
}

/** 손마다 카메라를 향한 면을 안정화한다. 반대 판정이 confirmFrames번 연속 나와야 바꾼다. */
class OrientationEstimator(private val confirmFrames: Int) {

    private val stable = mutableMapOf(HandSide.LEFT to Surface.PALM, HandSide.RIGHT to Surface.PALM)
    private val disagreeing = mutableMapOf(HandSide.LEFT to 0, HandSide.RIGHT to 0)

    fun update(side: HandSide, points: List<Point2>): Surface {
        val raw = rawFacing(side, points)
        if (raw == stable.getValue(side)) {
            disagreeing[side] = 0
        } else {
            val count = disagreeing.getValue(side) + 1
            if (count >= confirmFrames) {
                stable[side] = raw
                disagreeing[side] = 0
            } else {
                disagreeing[side] = count
            }
        }
        return stable.getValue(side)
    }

    fun current(side: HandSide): Surface = stable.getValue(side)
}
