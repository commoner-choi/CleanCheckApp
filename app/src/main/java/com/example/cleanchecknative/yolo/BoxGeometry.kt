package com.example.cleanchecknative.yolo

/**
 * 원본 이미지 좌표의 상자(x1, y1, x2, y2)를 화면 [0, width] x [0, height] 안으로 자른다.
 * 잘린 상자의 넓이가 0이면(화면 밖에만 있으면) null.
 *
 * 예전에는 한 모서리라도 화면 밖이면 상자를 버려서, 손이 화면 아래쪽에서 들어올 때처럼 상자가 화면에 걸치면
 * 동작 분류 결과가 사라지거나 더 약한 다른 단계가 뽑혔다.
 * 안드로이드에 의존하지 않으므로 JVM 테스트(BoxGeometryTest)로 확인한다.
 */
fun clampToFrame(x1: Float, y1: Float, x2: Float, y2: Float, width: Int, height: Int): FloatArray? {
    val left = x1.coerceIn(0f, width.toFloat())
    val top = y1.coerceIn(0f, height.toFloat())
    val right = x2.coerceIn(0f, width.toFloat())
    val bottom = y2.coerceIn(0f, height.toFloat())
    if (right <= left || bottom <= top) return null
    return floatArrayOf(left, top, right, bottom)
}
