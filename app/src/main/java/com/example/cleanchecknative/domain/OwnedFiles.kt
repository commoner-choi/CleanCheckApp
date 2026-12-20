package com.example.cleanchecknative.domain

import java.io.File

/**
 * path가 roots(앱 전용 폴더) 중 하나의 안에 있는 파일인지. 사용자를 지울 때 얼굴 사진을 지워도 되는지 확인하는 데 쓴다.
 * 경로를 정규화해서 "../"로 폴더 밖을 가리키는 경로나 이름만 비슷한 옆 폴더는 걸러 낸다.
 * 안드로이드에 의존하지 않으므로 JVM 테스트(OwnedFilesTest)로 확인한다.
 */
fun isOwnedFile(path: String, roots: List<File>): Boolean {
    if (path.isBlank()) return false
    val target = File(path).normalize().absolutePath
    return roots.any { root -> target.startsWith(root.normalize().absolutePath + File.separator) }
}
