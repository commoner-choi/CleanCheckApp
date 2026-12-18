// 2026-12-18 commoner-choi 수정: 판정 엔진 모듈 coverage-engine 추가 (Apache License 2.0 4(b) 변경 고지)
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "CleanCheckNative"
include(":app", ":coverage-engine")
