package com.example.cleanchecknative.yolo

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoxGeometryTest {

    @Test
    fun `화면 안의 상자는 그대로 둔다`() {
        assertArrayEquals(floatArrayOf(10f, 20f, 300f, 400f), clampToFrame(10f, 20f, 300f, 400f, 640, 480), 0f)
    }

    @Test
    fun `화면 아래로 걸친 상자는 버리지 않고 화면 안으로 자른다`() {
        // 손이 화면 아래쪽에서 들어오면 상자 아래 끝이 화면 밖으로 나간다.
        assertArrayEquals(floatArrayOf(100f, 300f, 400f, 480f), clampToFrame(100f, 300f, 400f, 560f, 640, 480), 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 200f, 100f), clampToFrame(-30f, -10f, 200f, 100f, 640, 480), 0f)
    }

    @Test
    fun `화면 밖에만 있는 상자는 버린다`() {
        assertNull(clampToFrame(700f, 10f, 800f, 100f, 640, 480))
        assertNull(clampToFrame(10f, 480f, 100f, 600f, 640, 480))
    }
}
