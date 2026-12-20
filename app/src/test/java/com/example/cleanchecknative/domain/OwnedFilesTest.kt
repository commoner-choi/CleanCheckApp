package com.example.cleanchecknative.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OwnedFilesTest {
    private val files = File("/data/user/0/app/files")
    private val cache = File("/data/user/0/app/cache")

    @Test
    fun `앱 폴더 안의 파일만 지워도 되는 파일로 본다`() {
        assertTrue(isOwnedFile("/data/user/0/app/files/faces/a.jpg", listOf(files, cache)))
        assertTrue(isOwnedFile("/data/user/0/app/cache/b.jpg", listOf(files, cache)))
    }

    @Test
    fun `앱 폴더 밖이나 상위로 빠져나가는 경로는 지우지 않는다`() {
        assertFalse(isOwnedFile("/sdcard/DCIM/a.jpg", listOf(files, cache)))
        assertFalse(isOwnedFile("/data/user/0/app/files/../../other/a.jpg", listOf(files, cache)))
        assertFalse(isOwnedFile("/data/user/0/app/files", listOf(files, cache)))
        assertFalse(isOwnedFile("/data/user/0/app/filesX/a.jpg", listOf(files, cache)))
        assertFalse(isOwnedFile("", listOf(files, cache)))
    }
}
