// 2026-12-18 commoner-choi 수정: 판정 엔진용 Kotlin JVM 플러그인 추가 (Apache License 2.0 4(b) 변경 고지)
// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    id("com.android.application") version "8.3.1" apply false
    id("org.jetbrains.kotlin.android") version "1.9.10" apply false
    id("org.jetbrains.kotlin.jvm") version "1.9.10" apply false
    id("com.google.devtools.ksp") version "1.9.10-1.0.13" apply false
}
