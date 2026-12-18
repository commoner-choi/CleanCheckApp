// 부위 판정 엔진. 안드로이드에 의존하지 않으므로 태블릿 앱과 PC 채점 도구가 같은 코드를 쓴다.
plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    kotlinOptions.jvmTarget = "17"
}

dependencies {
    implementation("com.google.code.gson:gson:2.10.1")
    testImplementation("junit:junit:4.13.2")
}

application {
    mainClass.set("com.example.cleanchecknative.coverage.eval.ScoreMainKt")
}
