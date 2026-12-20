package com.example.cleanchecknative.domain

/**
 * attempts를 차례로 해 보고 처음으로 예외 없이 끝난 결과를 돌려준다. 실패한 방법은 onFailure로 알린다.
 * 모두 실패하면 마지막 예외를 던진다. 모델을 GPU·NNAPI로 열다가 기기가 지원하지 않으면 CPU로 여는 데 쓴다.
 * 안드로이드에 의존하지 않으므로 JVM 테스트(FallbackTest)로 확인한다.
 */
fun <T> firstSuccessful(attempts: List<Pair<String, () -> T>>, onFailure: (String, Exception) -> Unit = { _, _ -> }): T {
    require(attempts.isNotEmpty()) { "attempts가 비어 있다" }
    var lastError: Exception? = null
    for ((name, attempt) in attempts) {
        try {
            return attempt()
        } catch (e: Exception) {
            onFailure(name, e)
            lastError = e
        }
    }
    throw lastError!!
}
