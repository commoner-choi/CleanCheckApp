# 문지름 판정 재설계 구현 계획

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 화면에서 겹쳐 보이기만 해도 칠하던 판정을, 실제로 문지른 부위만 칠하는 안드로이드 독립 판정 엔진으로 바꾼다. 같은 녹화본으로 예전 판정과 새 판정을 숫자로 비교할 수 있게 한다.

**Architecture:** 판정은 새 Kotlin/JVM 모듈 `coverage-engine`에 둔다. 이 모듈은 안드로이드에 의존하지 않는다. 앱은 프레임마다 `FrameObservation`을 만들어 엔진에 넣고, 결과를 화면 상태로 옮기기만 한다. 평가용 빌드(`eval`)는 같은 관찰을 JSONL로 남긴다. PC에서는 그 JSONL을 새 엔진과 예전 판정(`LegacyJudge`)에 똑같이 다시 넣어 채점한다.

**Tech Stack:** Kotlin 1.9.10, AGP 8.3.1, Gradle 8.4, MediaPipe tasks-vision 0.10.9, Room 2.6.1, Gson 2.10.1(엔진 모듈), JUnit 4.13.2

**Spec:** `docs/superpowers/specs/2026-12-18-rubbing-coverage-design.md` (작업 전에 반드시 같이 읽는다)

## 시작 전 준비

- 지금 브랜치 `fix/hand-landmarker-video-mode`에는 VIDEO 모드 변경과 설계 문서가 커밋되지 않은 채 있다.
- 사용자가 커밋을 허락한 경우:
  1. VIDEO 모드 변경 네 파일(`ModelLoader.kt`, `HandwashingViewModel.kt`, `domain/VideoFrameGate.kt`, `VideoFrameGateTest.kt`)만 이 브랜치에 커밋한다.
  2. 그 위에서 `git switch -c feature/rubbing-coverage`로 새 브랜치를 만든다.
- 허락하지 않은 경우: 커밋 없이 `git switch -c feature/rubbing-coverage`만 한다. 커밋하지 않은 변경은 새 브랜치로 그대로 따라온다.
- **이 맥에서 엔진 테스트 돌리기:** Android SDK가 없어서 Gradle을 쓸 수 없다. 대신 `/private/tmp/claude-501/s/995908733034/scratchpad/kt-test/run.sh`를 고쳐서 `run-engine.sh`를 만든다.
  - 첫 인자로 테스트 클래스 이름(FQN)을 받는다.
  - 나머지 인자는 소스 파일로 받는다.
  - classpath에 `~/.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/2.14.0/*/gson-2.14.0.jar`를 추가한다.

## Global Constraints

- **버전:** Kotlin 1.9.10을 쓴다. 1.9 이후 문법(when의 guard 조건, 람다 안의 non-local break/continue, `$$` 문자열, context parameters)은 쓰지 않는다. JVM target은 17이다.
- **엔진 모듈 의존성:** `coverage-engine`에서는 `android.*`, MediaPipe, Room을 import하지 않는다. 엔진이 쓰는 시계는 관찰의 `timestampMs`뿐이다. `System.currentTimeMillis`와 `SystemClock`은 쓰지 않는다.
- **좌표 단위:** 엔진 안의 기하 계산은 모두 픽셀 단위다(`x * imageWidth`, `y * imageHeight`). 길이를 비교할 때는 손바닥 폭(관절 5–17 거리)으로 나눈다.
- **부위 번호:** 부위 번호와 WHO 단계별 표는 설계 문서 5.4를 그대로 따른다. YOLO 라벨 번호는 0 Palm to Palm, 1 Back of Hands, 2 Interlaced Fingers, 3 Backs of Fingers, 4 Thumbs, 5 Fingertips and Nails다.
- **변경 고지 (Apache 2.0 4(b)):** 원본에 있던 파일을 고치면 첫 줄에 `// 2026-12-18 commoner-choi 수정: <무엇을> (Apache License 2.0 4(b) 변경 고지)`를 적는다. XML 파일은 `<!-- -->`로 적는다. 이미 고지가 있으면 내용만 고친다. 새로 만든 파일에는 적지 않는다.
- **커밋:** 사용자가 허락했을 때만 한다. 허락이 없으면 각 작업의 커밋 단계에서는 `git status --short`로 바뀐 파일만 보고한다.
- **네트워크와 녹화물:** 새로 만드는 코드는 네트워크를 쓰지 않는다. 평가 녹화물(영상, JSONL)은 저장소에 커밋하지 않는다.
- **테스트:** 이름은 기존 `VideoFrameGateTest`처럼 백틱으로 감싼 한국어로 짓는다. JUnit4를 쓴다. 단, 기기에서 도는 `androidTest`는 메서드 이름에 공백을 쓸 수 없으므로(minSdk 25, DEX 040 미만) 밑줄 이름을 쓴다. (최종 검토 후 추가)
- **테스트 실행 방법:** 아래 `ENGINE_TEST <클래스>`는 환경에 따라 둘 중 하나를 뜻한다.
  - Android Studio 환경: `./gradlew :coverage-engine:test --tests 'com.example.cleanchecknative.coverage.<클래스>'`
  - 이 맥: `run-engine.sh com.example.cleanchecknative.coverage.<클래스> $(find coverage-engine/src -name '*.kt')`
- **화면 문구:** 정확히 아래 문구를 쓴다.
  - 4단계: 이름 "손가락 등", 안내 "손가락 등을 반대 손바닥에 문질러 주세요"
  - 6단계: 이름 "손끝", 안내 "손끝을 반대 손바닥에 돌리며 문질러 주세요"
  - 나머지 단계: 지금 문구를 그대로 둔다.

## Review Focus

1. **기존 태블릿 업데이트:** DB가 버전 4에서 5로 바뀌어도 기존 손씻기 기록이 지워지면 안 된다. 앱이 열려야 하고 기존 기록은 `judge_version = 1`이 된다. → Task 7 `MigrationTest`
2. **불규칙한 프레임 간격:** 태블릿이 느려 간격이 2초까지 벌어지거나, 같은 타임스탬프나 거꾸로 된 타임스탬프가 들어와도 문지름 시간이 부풀면 안 된다. 예외도 나면 안 된다. → Task 4 `프레임 간격` 테스트 2개
3. **손이 사라졌다 돌아올 때:** 0.5초 안에 돌아오면 거리로 좌우를 이어 간다. 0.5초를 넘기면 라벨로 다시 정한다. 어느 경우든 좌우가 뒤바뀌어 반대 손이 칠해지면 안 된다. → Task 2 재획득 테스트
4. **망가진 손 데이터:** 관절이 21개가 아니거나 모든 점이 한 점에 몰린 손(손바닥 폭 0)은 없는 손으로 본다. 0으로 나누거나 NaN이 생기면 안 된다. → Task 1 `isUsable`, Task 4 엔진 테스트
5. **중간에 끊긴 기록 파일:** 녹화 중 앱이 죽어 JSONL 마지막 줄이 잘려도, 그 줄만 버리고 나머지로 채점한다. → Task 6 읽기 테스트

## 계획에서 정한 것 (설계 문서에 없던 판단, 사용자 확인용)

- **엔진을 별도 모듈로 분리:** `coverage-engine`을 별도 Gradle 모듈로 둔다. 안드로이드 의존이 섞이면 컴파일이 막히고, PC에서 `:coverage-engine:run`으로 채점할 수 있다.
- **움직임 판정 방식:** 손 전체의 움직임이 아니라 부위마다 따로 판다. 부위 i가 상대 손 손바닥 중심에 대해 0.3초 동안 얼마나 움직였는지를 본다. 그 위치들을 감싸는 상자의 대각선 길이를 쓴다. 경로 길이를 더하면 떨림까지 쌓이기 때문에 대신 이 방식을 썼다.
- **위 손 판정 여유:** 두 손의 손바닥 폭 차이가 5% 미만이면 어느 손이 위인지 정하지 않는다. 그 프레임에서는 위 손이 필요한 판정(2단계, 동작 분류 없음)으로 칠하지 않는다. 위아래가 흔들리면 반대 면이 칠해질 수 있어서다.
- **역할 동점:** 4–6단계에서 안쪽 손을 정할 때 두 손이 동점이면 그 프레임은 칠하지 않는다.
- **평가용 빌드:** 평가용 녹화는 별도 빌드(`eval`, 앱 ID `com.example.cleanchecknative.eval`)로 한다. 병원 앱과 DB가 따로이므로 기록이 섞일 수 없다. 녹화 파일은 앱 전용 외부 폴더(`Android/data/<앱ID>/files/eval/`)에 둔다. `adb pull`로 바로 꺼낼 수 있는 곳이라서다.
- **칼만 필터:** 앱에서 칼만 필터를 없앤다. 지금도 화면에는 다듬지 않은 원래 좌표를 그리고 있었다. `LegacyJudge` 비교용으로 엔진 모듈에 사본만 둔다.
- **YOLO 실행:** 지금처럼 매 프레임 돌린다. 가장 최근 결과 하나를 `AtomicReference`로 손 인식 쪽에 넘긴다. 손 프레임과의 시간 차는 절댓값 300ms까지 유효하다.
- **예전 판정 재현의 한계:** 녹화본으로 다시 돌릴 때 `LegacyJudge`는 YOLO 카운터를 손 프레임마다 한 번 올린다. 실제 앱은 버려진 프레임에서도 YOLO가 돌았기 때문에 카운터가 조금 더 빨리 올랐다. 이 차이는 결과 문서에 적는다.
- **대본 내용:** 대본 시나리오의 구체적인 내용과 부위 목록(Task 10).

## 파일 구조

```
settings.gradle.kts, build.gradle.kts                       모듈 등록 (수정)
coverage-engine/build.gradle.kts                            JVM 모듈 + application(채점 CLI)
coverage-engine/src/main/kotlin/com/example/cleanchecknative/coverage/
  Observation.kt      관찰 입력 형식 (Point3, HandObservation, ActionObservation, FrameObservation)
  Regions.kt          HandSide, Surface, Region, Regions
  CoverageConfig.kt   기준값 전부
  CoverageJudge.kt    판정 인터페이스, CoverageSnapshot
  HandGeometry.kt     Point2, 픽셀 변환, 손바닥 폭/중심, 손 영역 포함 판정
  TrackAssigner.kt    왼손/오른손 추적
  Orientation.kt      카메라를 향한 면 추정과 안정화
  WhoSteps.kt         WHO 단계 표: 누적 허용 부위, 단계별 목표 부위, 가장 덜 된 단계
  CoverageEngine.kt   새 판정 (버전 2)
  legacy/LegacyJudge.kt, legacy/KalmanFilter2D.kt   예전 판정 (버전 1)
  eval/SessionLog.kt  JSONL 쓰기/읽기
  eval/Scenarios.kt   부위 표기 해석, 대본 파일, sessions.csv
  eval/Scoring.kt     채점, 다시 돌리기
  eval/ScoreMain.kt   채점 CLI
coverage-engine/src/test/kotlin/com/example/cleanchecknative/coverage/  각 파일의 테스트 + SyntheticHands.kt
app/build.gradle.kts                                        엔진 의존, eval 빌드, Room 스키마 내보내기
app/src/eval/res/values/strings.xml                         평가 앱 이름
app/src/main/java/com/example/cleanchecknative/
  data/db/WashResultEntity.kt, AppDatabase.kt, Migrations.kt   judge_version
  ui/handwash/FrameObservationMapper.kt                     MediaPipe 결과 → FrameObservation
  ui/handwash/EvalStorage.kt, EvalSessionRecorder.kt        평가 녹화
  ui/handwash/HandwashingViewModel.kt, HandwashingActivity.kt
app/src/androidTest/java/com/example/cleanchecknative/data/db/MigrationTest.kt
app/schemas/                                                Room 스키마 JSON (생성물, 커밋함)
docs/eval/scenarios.md, docs/eval/scenarios.json, docs/eval/results.md
```

---

### Task 1: 엔진 모듈, 관찰 형식, 손 영역 기하

**Files:**
- Modify: `settings.gradle.kts`: `include(":app", ":coverage-engine")`
- Modify: `build.gradle.kts`: `id("org.jetbrains.kotlin.jvm") version "1.9.10" apply false` 추가
- Create: `coverage-engine/build.gradle.kts`
- Create: `Observation.kt`, `Regions.kt`, `CoverageConfig.kt`, `CoverageJudge.kt`, `HandGeometry.kt` (위치는 위 구조 참고)
- Test: `SyntheticHands.kt`(테스트 도우미), `HandGeometryTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  data class Point3(val x: Float, val y: Float, val z: Float)
  data class HandObservation(val landmarks: List<Point3>, val worldLandmarks: List<Point3>, val handedness: String, val handednessScore: Float)
  data class ActionObservation(val classId: Int, val confidence: Float, val frameTimestampMs: Long)
  data class FrameObservation(val timestampMs: Long, val imageWidth: Int, val imageHeight: Int, val hands: List<HandObservation>, val action: ActionObservation?)

  enum class HandSide(val label: String) { LEFT("Left"), RIGHT("Right"); val other: HandSide get() = ... }
  enum class Surface(val label: String) { PALM("palm"), BACK("back"); val opposite: Surface get() = ... }
  data class Region(val hand: HandSide, val surface: Surface, val index: Int)   // index 0..20
  object Regions { val ALL: Set<Region> /* 84개 */; fun of(hand: HandSide, surface: Surface, indices: Iterable<Int>): Set<Region> }

  data class CoverageSnapshot(val cleansed: Set<Region>, val facingCamera: Map<HandSide, Surface>, val activeStep: Int?, val wristsPx: Map<HandSide, Point2>)
  interface CoverageJudge { val version: Int; fun onFrame(observation: FrameObservation): CoverageSnapshot }

  data class Point2(val x: Float, val y: Float)
  object HandGeometry {
      val PALM_POLYGON: List<Int>            // [0, 1, 5, 9, 13, 17]
      val SEGMENTS: List<Pair<Int, Int>>     // 손바닥 테두리 6개 + 손가락 15개
      fun toPixels(hand: HandObservation, imageWidth: Int, imageHeight: Int): List<Point2>
      fun palmWidth(points: List<Point2>): Float      // |p5 - p17|
      fun palmCenter(points: List<Point2>): Point2    // 0, 5, 9, 13, 17의 평균
      fun isUsable(points: List<Point2>): Boolean     // 점 21개 그리고 palmWidth >= 1px
      fun contains(handPoints: List<Point2>, radiusPx: Float, p: Point2): Boolean
  }
  ```
- `SEGMENTS`:
  - 손바닥 테두리: (0,1), (1,5), (5,9), (9,13), (13,17), (17,0)
  - 엄지: (1,2), (2,3), (3,4)
  - 검지: (5,6), (6,7), (7,8)
  - 중지: (9,10), (10,11), (11,12)
  - 약지: (13,14), (14,15), (15,16)
  - 새끼: (17,18), (18,19), (19,20)
- `contains`는 둘 중 하나면 참이다. 점이 `PALM_POLYGON` 다각형 안에 있거나, 어느 선분과의 거리가 `radiusPx` 이하다.
- `CoverageConfig`(이 값 그대로):
  ```kotlin
  data class CoverageConfig(
      val dwellToPaintMs: Long = 1000, val maxFrameGapMs: Long = 200, val motionWindowMs: Long = 300,
      val minRelativeMotion: Float = 0.10f, val maxPalmWidthRatio: Float = 1.35f, val minTopHandWidthRatio: Float = 1.05f,
      val fingerRadiusRatio: Float = 0.15f, val minActionConfidence: Float = 0.5f, val actionMaxAgeMs: Long = 300,
      val trackReacquireMs: Long = 500, val orientationConfirmFrames: Int = 6, val swapHandednessLabel: Boolean = false,
  )
  ```
- `coverage-engine/build.gradle.kts`:
  - plugins: `org.jetbrains.kotlin.jvm`, `application`
  - Java 17 (`sourceCompatibility`/`targetCompatibility`), Kotlin `jvmTarget = "17"`
  - `implementation("com.google.code.gson:gson:2.10.1")`, `testImplementation("junit:junit:4.13.2")`
  - `application.mainClass = "com.example.cleanchecknative.coverage.eval.ScoreMainKt"`

- [ ] **Step 1: 테스트 도우미와 실패하는 테스트 작성**

`SyntheticHands.kt`: 손 하나의 모양을 정한다. 손바닥 폭(5–17 거리)은 1이고, 원점은 손목이며, y는 화면 아래쪽이 양수다. 이 모양을 왼손으로 넣으면 손바닥이 카메라를 향한 것으로 판정된다.

```kotlin
val TEMPLATE = listOf(
    0f to 0f,
    -0.35f to -0.15f, -0.6f to -0.35f, -0.8f to -0.55f, -0.95f to -0.75f,
    -0.5f to -0.9f, -0.55f to -1.3f, -0.58f to -1.6f, -0.6f to -1.85f,
    -0.17f to -0.95f, -0.17f to -1.4f, -0.17f to -1.72f, -0.17f to -2.0f,
    0.17f to -0.93f, 0.2f to -1.33f, 0.22f to -1.63f, 0.24f to -1.88f,
    0.5f to -0.9f, 0.58f to -1.2f, 0.63f to -1.42f, 0.67f to -1.6f,
)
// 픽셀 = (wristX + scalePx * tx * (mirrored ? -1 : 1), wristY + scalePx * ty)
// landmarks는 이 픽셀을 width/height로 나눈 값이다. z = 0.
// worldLandmarks = TEMPLATE * 0.08 (단위 m, z = 0)
fun syntheticHand(wristX: Float, wristY: Float, scalePx: Float, handedness: String,
                  mirrored: Boolean = false, width: Int = 1000, height: Int = 1000): HandObservation
fun frame(t: Long, vararg hands: HandObservation, action: ActionObservation? = null): FrameObservation  // 1000x1000
```

`HandGeometryTest.kt` (`hand = syntheticHand(500f, 600f, 150f, "Left")`, `pts = toPixels(hand, 1000, 1000)`, `r = 0.15f * 150f`):

```kotlin
@Test fun `toPixels는 가로와 세로를 따로 곱한다`() =
    assertEquals(Point2(128f, 144f),
        toPixels(HandObservation(List(21) { Point3(0.1f, 0.2f, 0f) }, emptyList(), "Left", 1f), 1280, 720)[0])
@Test fun `손바닥 폭은 5번과 17번 사이 거리다`() = assertEquals(150f, palmWidth(pts), 0.5f)
@Test fun `손바닥 중심은 영역 안이다`() = assertTrue(contains(pts, r, palmCenter(pts)))
@Test fun `손가락 선분 두께 안은 영역 안이다`() = assertTrue(contains(pts, r, Point2(500f - 0.17f*150 + 0.1f*150, 600f - 1.56f*150)))
@Test fun `벌린 손가락 사이는 영역 밖이다`() =   // 볼록 껍질이었다면 안쪽으로 판정됐을 점
    assertFalse(contains(pts, r, Point2(500f - 0.375f*150, 600f - 1.66f*150)))
@Test fun `관절이 21개가 아니거나 한 점에 몰린 손은 쓰지 않는다`() {
    assertFalse(isUsable(pts.take(20))); assertFalse(isUsable(List(21) { Point2(5f, 5f) })); assertTrue(isUsable(pts))
}
```

- [ ] **Step 2: `ENGINE_TEST HandGeometryTest`를 실행해 실패를 확인한다**
  - 예상 결과: 컴파일 실패 (`HandGeometry`를 찾을 수 없음)
- [ ] **Step 3: 위 Interfaces대로 모듈과 파일을 만든다**
  - `contains`의 다각형 판정은 짝홀 광선 검사로 한다.
  - 선분 거리는 점과 선분 사이의 최단 거리로 잰다.
- [ ] **Step 4: `ENGINE_TEST HandGeometryTest`를 다시 실행해 통과를 확인한다** (6개)
- [ ] **Step 5: 커밋**
  - 대상: `settings.gradle.kts build.gradle.kts coverage-engine/`
  - 메시지: `판정 엔진 모듈과 손 영역 기하 추가`

### Task 2: 왼손/오른손 추적

**Files:** Create `TrackAssigner.kt` / Test `TrackAssignerTest.kt`

**Interfaces:**
- Consumes: `CoverageConfig`, `HandSide`, `Point2`
- Produces: `class TrackAssigner(config: CoverageConfig) { fun assign(timestampMs: Long, wrists: List<Point2>, labels: List<String>): Map<HandSide, Int> }`
  - 반환값은 사용자 기준 손 → 입력 순번이다.
  - 입력은 최대 2개다.

**규칙** (이 순서대로 적용):
- **최근 트랙:** 마지막으로 본 지 `trackReacquireMs` 이내인 트랙을 '최근 트랙'이라 한다.
- **라벨 해석:** `"Left"` → LEFT, `"Right"` → RIGHT로 읽는다. `swapHandednessLabel`이면 반대로 읽는다. 그 밖의 라벨은 알 수 없음으로 본다.
- **손 1개:**
  - 최근 트랙이 있으면 손목이 가장 가까운 최근 트랙에 붙인다.
  - 없으면 라벨대로 붙인다.
  - 라벨을 알 수 없으면 짝짓지 않는다.
- **손 2개, 최근 트랙 2개:** 두 가지 짝 중 손목 거리 합이 작은 쪽을 고른다.
- **손 2개, 최근 트랙 1개(S):** S의 손목에 더 가까운 손이 S, 다른 손이 반대쪽이다.
- **손 2개, 최근 트랙 없음:**
  - 두 라벨이 서로 다르면 라벨대로 붙인다.
  - 같거나 알 수 없으면 x 순서로 정한다. 손목 x가 작은 손이 RIGHT다. 전면 카메라 이미지는 반전되지 않으므로 사용자의 오른손이 화면 왼쪽에 보인다.
- **트랙 갱신:** 짝지은 손으로 트랙의 손목 위치와 마지막으로 본 시각을 갱신한다.

- [ ] **Step 1: 실패하는 테스트 작성**

```kotlin
@Test fun `교차해도 최근 트랙이면 거리로 좌우를 유지한다`()
// 첫 프레임: t=0, [(300, 500) "Right", (700, 600) "Left"]
// 이후: 33ms마다 첫 손 x += 50, 둘째 손 x -= 50을 t=330까지 반복한다. y는 그대로 둔다(x가 같아지는 순간에도 거리로 가를 수 있게).
//       이 동안 라벨을 일부러 반대로 준다.
// 기대: 매 프레임 assign(...)[RIGHT] == 0
@Test fun `0점5초 안에 돌아오면 거리로 정한다`()
// (이하 y는 모두 500) t=0에 [300 "Right", 700 "Left"]
// t=400에 [700 "Right", 300 "Left"] → 기대: RIGHT = 1번 손 (x=300)
@Test fun `0점5초를 넘겨 돌아오면 라벨로 정한다`()
// 위와 같은 입력을 t=600에 넣는다 → 기대: RIGHT = 0번 손 (라벨 "Right")
@Test fun `라벨이 같으면 손목 x가 작은 손이 오른손이다`()
// 트랙 없음, [700 "Left", 300 "Left"] → 기대: RIGHT = 1
@Test fun `라벨 뒤집기 설정을 따른다`()
// swapHandednessLabel = true, 트랙 없음, 손 1개 "Right" → 기대: mapOf(LEFT to 0)
@Test fun `한 손만 보이면 가까운 최근 트랙에 붙인다`()
// t=0에 [300 "Right", 700 "Left"]
// t=100에 [690 "Right"] → 기대: mapOf(LEFT to 0)
```

- [ ] **Step 2: `ENGINE_TEST TrackAssignerTest`를 실행해 실패를 확인한다** (컴파일 실패)
- [ ] **Step 3: 위 규칙대로 `TrackAssigner`를 구현한다**
- [ ] **Step 4: `ENGINE_TEST TrackAssignerTest`를 다시 실행해 통과를 확인한다** (6개)
- [ ] **Step 5: 커밋** (메시지: `손목 거리로 좌우 손 추적`)

### Task 3: 면 판정과 WHO 단계 표

**Files:** Create `Orientation.kt`, `WhoSteps.kt` / Test `OrientationTest.kt`, `WhoStepsTest.kt`

**Interfaces:**
- Consumes: `Region`, `Regions`, `HandSide`, `Surface`, `Point2`, `CoverageConfig`
- Produces:
  ```kotlin
  fun rawFacing(side: HandSide, points: List<Point2>): Surface
  // n = (p5-p0).x*(p17-p0).y - (p5-p0).y*(p17-p0).x
  // LEFT: n > 0이면 PALM, RIGHT: n < 0이면 PALM. 지금 코드의 estimatePalmDirection과 같은 규칙이다.
  class OrientationEstimator(confirmFrames: Int) {
      fun update(side: HandSide, points: List<Point2>): Surface   // 처음 값은 PALM. 반대 값이 confirmFrames번 연속 나오면 바꾼다.
      fun current(side: HandSide): Surface
  }
  object WhoSteps {
      const val STEP_COUNT = 6
      val FINGERS = setOf(6,7,8,10,11,12,14,15,16,18,19,20); val THUMB = setOf(1,2,3,4)
      val TIPS = setOf(8,12,16,20); val PALM_BODY = setOf(0,5,9,13,17)
      fun creditable(step: Int?, contact: Map<HandSide, Set<Int>>, rubbing: Map<HandSide, Set<Int>>,
                     palmWidth: Map<HandSide, Float>, facing: Map<HandSide, Surface>, config: CoverageConfig): Set<Region>
      fun targetRegions(step: Int): Set<Region>
      fun weakestStep(cleansed: Set<Region>): Int
  }
  ```

**`creditable` 규칙**
- 입력:
  - `contact`: 상대 손 영역 안에 있는 관절이다.
  - `rubbing`: `contact` 가운데 움직임 조건까지 만족한 관절이다.
- 결과는 `rubbing`에 들어 있는 관절로만 만든다.
- **위 손:** 손바닥 폭 비율(큰 쪽 ÷ 작은 쪽)이 `minTopHandWidthRatio` 이상일 때만 정한다. 큰 쪽이 위 손이다.
- **안쪽 손:** 그 단계의 대상 관절 집합(3단계 `FINGERS`, 4단계 `THUMB`, 5단계 `TIPS`)과 `contact`가 더 많이 겹치는 손이다. 동점이면 정하지 않는다.
- 단계별 규칙:

| `step` | 칠할 수 있는 부위 |
|---|---|
| 0, 2 | 양손 PALM, 그 손의 `rubbing` 전부 |
| 1 | 위 손 PALM(`rubbing` 전부), 아래 손 BACK(`rubbing` 전부). 위 손이 없으면 없음 |
| 3 | 안쪽 손 BACK(`rubbing ∩ FINGERS`), 바깥 손 PALM(`rubbing` 전부). 안쪽 손이 없으면 없음 |
| 4 | 안쪽 손 PALM·BACK(`rubbing ∩ THUMB`), 바깥 손 PALM(`rubbing` 전부). 안쪽 손이 없으면 없음 |
| 5 | 안쪽 손 PALM·BACK(`rubbing ∩ TIPS`), 바깥 손 PALM(`rubbing ∩ PALM_BODY`). 안쪽 손이 없으면 없음 |
| null | 위 손은 `facing[위].opposite`, 아래 손은 `facing[아래]` 면, 각각 `rubbing` 전부. 위 손이 없으면 없음 |

**`targetRegions` (양손 모두)**

| 단계 | 목표 부위 | 개수 |
|---|---|---|
| 0, 2 | PALM 전부 | 42 |
| 1 | BACK 전부 | 42 |
| 3 | BACK ∩ `FINGERS` | 24 |
| 4 | PALM·BACK ∩ `THUMB` | 16 |
| 5 | PALM·BACK ∩ `TIPS` | 16 |

- 목표 부위는 그 단계에서 '닦이는 쪽'이다. 다른 손을 문지르는 도구 역할의 손바닥은 넣지 않는다.

**`weakestStep`:** 목표 부위 중 칠해진 비율이 가장 낮은 단계를 고른다. 동점이면 번호가 작은 단계를 고른다.

- [ ] **Step 1: 실패하는 테스트 작성**

```kotlin
// OrientationTest
@Test fun `템플릿을 왼손으로 넣으면 손바닥이 카메라를 향한다`()
// 기대: rawFacing(LEFT, 템플릿 픽셀) == PALM
@Test fun `반전한 템플릿을 오른손으로 넣으면 손바닥이 카메라를 향한다`()
// 기대: rawFacing(RIGHT, 반전 템플릿 픽셀) == PALM
@Test fun `반대 판정이 6번 연속 나와야 바뀐다`()
// 왼손으로 반전 템플릿을 넣는다 (raw = BACK)
// 기대: update 결과가 5번째까지 PALM, 6번째에 BACK

// WhoStepsTest. w(a, b) = mapOf(LEFT to a, RIGHT to b)
@Test fun `손등 단계는 위 손 손바닥과 아래 손 손등만 쌓는다`()
// step=1, w(160, 150), rubbing L={0,5}, R={0,9}
// 기대: {L-PALM-0, L-PALM-5, R-BACK-0, R-BACK-9}
@Test fun `위 손을 가를 수 없으면 손등 단계도 쌓지 않는다`()
// step=1, w(152, 150) → 기대: emptySet()
@Test fun `손가락 등 단계는 안쪽 손의 손가락 손등만 쌓는다`()
// step=3, contact L={0,6,7,8,10,11}, R={0,5,6,7} → FINGERS와 겹치는 수 5 대 2, LEFT가 안쪽 손
// rubbing L={0,6,7,8}, R={0,5}
// 기대: {L-BACK-6, L-BACK-7, L-BACK-8, R-PALM-0, R-PALM-5}
@Test fun `손끝 단계의 바깥 손은 손바닥 몸통만 쌓는다`()
// step=5, contact L=TIPS, R={0,5,8,9} → L이 안쪽 손, rubbing R={0,5,8,9}
// 기대: R 쪽은 PALM {0,5,9}만
@Test fun `안쪽 손이 동점이면 쌓지 않는다`()
// step=4, contact L={1,2}, R={3,4} → 기대: emptySet()
@Test fun `동작 분류가 없으면 위 손은 카메라 반대 면, 아래 손은 카메라 쪽 면이다`()
// step=null, w(160, 150), facing L=BACK, R=PALM, rubbing L={5}, R={5}
// 기대: {L-PALM-5, R-PALM-5}
@Test fun `단계별 목표 부위 수`()
// 기대: listOf(42, 42, 42, 24, 16, 16) == (0..5).map { targetRegions(it).size }
// 그리고 targetRegions(2) == targetRegions(0)
@Test fun `가장 덜 된 단계`()
// 기대: weakestStep(targetRegions(0)) == 1, weakestStep(emptySet()) == 0
```

- [ ] **Step 2: `ENGINE_TEST OrientationTest`와 `ENGINE_TEST WhoStepsTest`를 실행해 실패를 확인한다** (컴파일 실패)
- [ ] **Step 3: 위 Interfaces와 규칙 표대로 `Orientation.kt`와 `WhoSteps.kt`를 구현한다**
- [ ] **Step 4: 두 테스트를 다시 실행해 통과를 확인한다** (3개 + 8개)
- [ ] **Step 5: 커밋** (메시지: `WHO 단계 표와 면 판정`)

### Task 4: 새 판정 엔진

**Files:** Create `CoverageEngine.kt` / Test `CoverageEngineTest.kt`

**Interfaces:**
- Consumes: Task 1–3의 모든 것
- Produces: `class CoverageEngine(config: CoverageConfig = CoverageConfig()) : CoverageJudge`
  - `companion object { const val VERSION = 2 }`
  - `fun rubbedMs(region: Region): Long`

**프레임마다 처리하는 순서** (설계 5.3·5.4)
1. **시간 간격:** `dt = (t - 이전 t).coerceIn(0, maxFrameGapMs)`로 정한다. 첫 프레임은 0이다. 이전 t는 손이 있든 없든 매 프레임 `max(이전 t, t)`로 갱신한다. 그래야 거꾸로 된 타임스탬프 다음 프레임의 간격이 부풀지 않는다.
2. **쓸 손 고르기:** `isUsable`인 손만 앞에서부터 최대 2개 쓴다. `TrackAssigner`로 좌우를 정하고, 보인 손마다 `OrientationEstimator.update`를 부른다.
3. **동작 분류 유효성:** 아래를 모두 만족해야 `step = classId`다. 아니면 `null`이다.
   - `action != null`
   - `classId`가 0..5 안
   - `confidence >= minActionConfidence`
   - `|t - frameTimestampMs| <= actionMaxAgeMs`
4. **두 손이 모두 보일 때:**
   1. 각 손의 손바닥 폭 `w`를 구한다.
   2. `contact[s]`: s 손의 관절 i가 상대 손 영역 안에 있으면 넣는다. `contains(상대 점들, fingerRadiusRatio * w[상대], p_i)`로 판정한다.
   3. 움직임 표본을 쌓는다. 관절마다 `(p_i - palmCenter(상대)) / ((wL + wR) / 2)`를 `(t, 값)`으로 저장한다. `t - motionWindowMs`보다 오래된 표본은 버린다.
   4. `moving[s]`: 남은 표본이 2개 이상이고, 표본을 감싸는 상자의 대각선이 `minRelativeMotion` 이상인 관절이다.
   5. `rubbing[s] = contact[s] ∩ moving[s]`
   6. `max(w) / min(w) <= maxPalmWidthRatio`이면 `WhoSteps.creditable(...)`이 돌려준 부위마다 `rubbedMs += dt`를 더한다. `dwellToPaintMs` 이상이 된 부위는 칠한다. 한 번 칠한 부위는 지우지 않는다.
5. **두 손이 다 보이지 않을 때:** 아무것도 더하지 않고 지우지도 않는다.
6. **결과:** `CoverageSnapshot(칠해진 부위, 양손 facingCamera, step, 이번 프레임에 보인 손의 손목 픽셀)`를 돌려준다.

- [ ] **Step 1: 실패하는 테스트 작성**

테스트 공통 설정은 다음과 같다.
- A = `syntheticHand(500f, 600f, 150f, "Left")`
- B(t) = `syntheticHand(500f + 20f * sin(2π·2·t/1000), 600f, 150f, "Right")`
- 33ms마다 한 프레임을 넣는다.
- 동작 분류는 `palmToPalm(t) = ActionObservation(0, 0.9f, t)`이다.
- `PALMS = Regions.of(LEFT, PALM, 0..20) + Regions.of(RIGHT, PALM, 0..20)`

```kotlin
@Test fun `손바닥끼리 문지르면 1초쯤 뒤에 칠한다`()
// 800ms까지: cleansed가 비어 있다
// 1300ms까지: cleansed == PALMS
@Test fun `겹쳐 두기만 하면 칠하지 않는다`()
// B를 움직이지 않고(600, 고정) 3000ms → 기대: cleansed 비어 있음
@Test fun `한 손이 떠 있으면 칠하지 않는다`()
// B = syntheticHand(500f + 진동, 666f, 240f, "Right"): 손바닥 중심이 A와 같고 폭은 1.6배
// 3000ms → 기대: 기본 설정은 비어 있음
//          maxPalmWidthRatio = 2.0f 설정은 비어 있지 않음 (같은 입력에 겹침과 움직임은 있다는 확인)
@Test fun `가려져도 문지른 시간은 이어진다`()
// 0–700ms 문지름 → 700–1700ms A만 보임 → 1700–2300ms 다시 문지름
// 기대: 1700ms에는 비어 있음, 2300ms에는 PALMS
@Test fun `프레임 간격이 벌어져도 한 번에 0점2초까지만 더한다`()
// 설정: motionWindowMs = 10_000
// t = 0, 2000, 4000, 6000, 8000에 B를 ±20px 번갈아 준다
// 기대: 8000ms에도 비어 있음 (4 × 200 = 800), 12000ms에는 칠해짐
@Test fun `같거나 거꾸로 된 타임스탬프는 시간을 더하지 않는다`()
// 문지름 중에 같은 t를 3번, 그다음 t - 100을 1번 넣는다
// 기대: 예외 없음, rubbedMs(LEFT-PALM-9) 변화 없음
@Test fun `동작 분류는 신뢰도와 300ms 안의 결과만 쓴다`()
// action(1, 0.9f, t - 100)  → 기대 activeStep == 1
// action(1, 0.9f, t + 100)  → 기대 activeStep == 1
// action(1, 0.9f, t - 400)  → 기대 activeStep == null
// action(1, 0.4f, t)        → 기대 activeStep == null
@Test fun `망가진 손은 없는 손으로 본다`()
// A + 관절 20개짜리 손, 그리고 A + 21점이 모두 (5, 5)인 손
// 기대: wristsPx.keys == setOf(LEFT), 예외 없음
```

- [ ] **Step 2: `ENGINE_TEST CoverageEngineTest`를 실행해 실패를 확인한다** (컴파일 실패)
- [ ] **Step 3: 위 처리 순서대로 `CoverageEngine`을 구현한다**
  - 움직임 표본은 `(HandSide, 관절 번호)`마다 `ArrayDeque`에 담는다.
- [ ] **Step 4: `ENGINE_TEST CoverageEngineTest`를 다시 실행해 통과를 확인한다** (8개)
  - Task 1–3 테스트도 다시 돌려 모두 통과하는지 본다.
- [ ] **Step 5: 커밋** (메시지: `문지름 시간 누적 판정 엔진`)

### Task 5: 예전 판정 옮기기 (LegacyJudge)

**Files:**
- Create: `legacy/KalmanFilter2D.kt`
  - `app/.../domain/KalmanFilter2D.kt`를 복사하고 `package`만 바꾼다. 첫 줄에 변경 고지를 적는다.
  - 앱 쪽 원본은 Task 8에서 지운다.
- Create: `legacy/LegacyJudge.kt` / Test `legacy/LegacyJudgeTest.kt`

**Interfaces:**
- Produces: `class LegacyJudge : CoverageJudge`, `companion object { const val VERSION = 1 }`

**옮기는 원칙**
- 지금 `HandwashingViewModel.kt`의 판정 함수를 동작이 같게 옮긴다.
- 옮길 함수는 다음과 같다.
  - `onDetect`, `onEmptyDetect`, 손 배정(`when (result.landmarks().size)`)
  - `updateKalmanFilters`, `updateHybridCleansedStatus`, `processYoloBasedCleansing`
  - `getTopHand`, `markZoneAsCleansed`, `markSpecificPointsAsCleansed`, `checkContactForScenario`, `resetAllContactStates`
  - `estimateAndStabilizeOrientation`, `estimatePalmDirection`
  - `getConvexHull`, `isPointInPolygon`
  - 예전 `WASH_ZONES` 표
- 바꾸는 것은 아래뿐이다.
  - `System.currentTimeMillis()` 대신 `observation.timestampMs`를 쓴다.
  - `PointF` 대신 `Point2`를 쓴다.
  - `NormalizedLandmark` 대신 `Point3`을 쓴다.
  - 칼만 필터는 `x * imageWidth`, `y * imageHeight` 픽셀 좌표로 갱신한다.
- `onFrame`에서는 YOLO 처리를 먼저 한다.
  - `action`이 있으면 `onDetect(classId)`, 없으면 `onEmptyDetect()`를 부른다. 신뢰도는 보지 않는다.
  - 그다음 손 배정, 칼만 갱신, `updateHybridCleansedStatus` 순서로 처리한다.
- 손이 1개면 MediaPipe 라벨을 그대로 쓴다(뒤집기 설정 없음). 손이 2개면 손목 x가 작은 손이 Right다.
- 결과 값은 이렇게 만든다.
  - `facingCamera`는 `stableOrientations`에서 가져온다.
  - `activeStep`은 실제로 쓴 YOLO id가 0..5일 때만 넣는다.
  - `wristsPx`는 이번 프레임에 다듬은 손목 좌표다.

- [ ] **Step 1: 실패하는 테스트 작성** (예전 판정이 느슨했다는 것을 고정하는 특성 테스트)

```kotlin
@Test fun `예전 판정은 겹쳐 두기만 해도 0점05초 뒤에 칠한다`()
// A = syntheticHand(500f, 600f, 150f, "Left"), B = syntheticHand(500f, 666f, 240f, "Right"), 둘 다 고정
// t = 0, 33, 66, 99에 넣고 동작 분류 없음 → 기대: 마지막 cleansed가 비어 있지 않음
@Test fun `예전 판정은 손이 없어도 동작 분류만으로 손바닥을 칠한다`()
// 손 없이 action(0, 0.9f, t)를 33ms마다 넣는다
// 기대: 4번째 프레임까지 비어 있음
//       5번째 프레임에 Regions.of(LEFT, PALM, (0..20) - setOf(4,8,12,16,20))를 포함
@Test fun `예전 판정의 버전은 1이다`()
// 기대: assertEquals(1, LegacyJudge().version)
```

- [ ] **Step 2: `ENGINE_TEST legacy.LegacyJudgeTest`를 실행해 실패를 확인한다** (컴파일 실패)
- [ ] **Step 3: 위 원칙대로 `LegacyJudge`를 옮긴다**
- [ ] **Step 4: `ENGINE_TEST legacy.LegacyJudgeTest`를 다시 실행해 통과를 확인한다** (3개)
  - 새 엔진에서 같은 두 입력을 넣으면 칠하지 않는다는 것은 Task 4 테스트가 보여 준다.
- [ ] **Step 5: 커밋** (메시지: `예전 판정을 LegacyJudge로 옮겨 비교 기준 마련`)

### Task 6: 기록 형식과 채점 도구

**Files:** Create `eval/SessionLog.kt`, `eval/Scenarios.kt`, `eval/Scoring.kt`, `eval/ScoreMain.kt` / Test `eval/SessionLogTest.kt`, `eval/ScenariosTest.kt`, `eval/ScoringTest.kt`

**Interfaces:**
- Produces:
  ```kotlin
  class SessionLogWriter(out: java.io.Writer) : java.io.Closeable { fun append(observation: FrameObservation); override fun close() }
  object SessionLogReader { fun read(reader: java.io.Reader): List<FrameObservation> }
  object RegionSpec { fun parse(spec: String): Set<Region> }
  data class Scenario(val id: String, val title: String, val mustPaint: Set<Region>, val mustNotPaint: Set<Region>)
  object ScenarioFile { fun parse(json: String): List<Scenario> }
  data class SessionLabel(val sessionId: String, val scenarioId: String, val set: String)
  fun parseSessionsCsv(text: String): List<SessionLabel>
  data class Score(val falsePainted: Int, val missed: Int)
  fun score(cleansed: Set<Region>, scenario: Scenario): Score   // (cleansed ∩ mustNot).size, (mustPaint - cleansed).size
  fun replay(judge: CoverageJudge, frames: List<FrameObservation>): Set<Region>  // 마지막 프레임의 cleansed, 프레임이 없으면 빈 집합
  ```

**형식**
- **JSONL:** 한 줄에 `FrameObservation` 하나를 Gson으로 쓴다(`GsonBuilder().serializeSpecialFloatingPointValues()`).
  - 비어 있는 줄은 건너뛴다.
  - 해석할 수 없는 줄이 마지막 줄이면 버린다.
  - 해석할 수 없는 줄이 중간에 있으면 `IllegalArgumentException("line N")`을 던진다.
- **부위 표기:** `<Left|Right>-<palm|back>:<목록>` 꼴이다.
  - 목록은 `*`이거나, 쉼표로 나눈 `n` 또는 `n-m`이다(0 ≤ n ≤ m ≤ 20).
  - 형식이 틀리면 `IllegalArgumentException`을 던진다.
- **대본 파일:** `[{ "id", "title", "mustPaint": [부위 표기...], "mustNotPaint": [...] }]`
  - `mustPaint`와 `mustNotPaint`가 겹치면 `IllegalArgumentException`을 던진다.
- **sessions.csv:** 첫 줄은 `session_id,scenario_id,set`이고, `set`은 `A` 또는 `B`다.
- **CLI:** `ScoreMain --recordings <폴더> --scenarios <파일> --set <A|B>`
  - 녹화 폴더 안의 `sessions.csv`에서 해당 `set` 행만 고른다.
  - 각 행마다 `<session_id>.jsonl`을 읽어 새 `LegacyJudge`와 새 `CoverageEngine`으로 다시 돌린다.
  - 결과는 마크다운 표로 출력한다. 열은 `| 세션 | 대본 | v1 금지 칠함 | v1 누락 | v2 금지 칠함 | v2 누락 |`이고, 마지막에 합계 행을 붙인다.
  - JSONL 파일이 없는 세션은 경고 한 줄을 출력하고 건너뛴다.

- [ ] **Step 1: 실패하는 테스트 작성**

```kotlin
@Test fun `기록을 쓰고 읽으면 같다`()
// 손 2개와 action이 있는 프레임 3개를 StringWriter에 쓰고 다시 읽는다 → 기대: 원래 리스트와 같음
@Test fun `잘린 마지막 줄은 버린다`()
// 정상 2줄 뒤에 앞의 30글자만 남은 줄을 붙인다 → 기대: 2개
@Test fun `중간의 망가진 줄은 줄 번호와 함께 실패한다`()
// 2번째 줄이 망가짐 → 기대: IllegalArgumentException, 메시지에 "line 2"
@Test fun `부위 표기를 해석한다`()
// parse("Right-back:*").size == 21
// parse("Left-palm:1-4,8") == Regions.of(LEFT, PALM, listOf(1,2,3,4,8))
// parse("Left-palm:21")은 예외
@Test fun `금지와 필수가 겹치는 대본은 거부한다`()
@Test fun `sessions csv를 읽는다`()
// "session_id,scenario_id,set\n20261220-101500,S03,A\n" → 기대: [SessionLabel("20261220-101500","S03","A")]
@Test fun `금지 칠함과 누락을 센다`()
// mustPaint = L-PALM 0..4, mustNot = R-BACK 0..1, cleansed = {L-PALM-0, L-PALM-1, R-BACK-0}
// 기대: Score(falsePainted = 1, missed = 3)
@Test fun `다시 돌리면 마지막 결과를 쓴다`()
// 고정 부위를 칠하는 가짜 judge로 replay → 기대: 그 부위. 프레임이 없으면 emptySet()
```

- [ ] **Step 2: 세 테스트 클래스를 `ENGINE_TEST`로 실행해 실패를 확인한다** (컴파일 실패)
- [ ] **Step 3: 위 Interfaces와 형식대로 구현한다**
- [ ] **Step 4: 세 테스트를 다시 실행해 통과를 확인한다** (8개)
- [ ] **Step 5: 커밋** (메시지: `평가 기록 형식과 채점 도구`)

### Task 7: 판정 버전 저장 (DB 4 → 5)

**Files:**
- Modify (모두 변경 고지):
  - `app/build.gradle.kts`
    - `ksp { arg("room.schemaLocation", "$projectDir/schemas") }`
    - `android.sourceSets["androidTest"].assets.srcDir("$projectDir/schemas")`
    - `androidTestImplementation("androidx.room:room-testing:2.6.1")`
  - `AppDatabase.kt`, `WashResultEntity.kt`
- Create:
  - `data/db/Migrations.kt`
  - `app/src/androidTest/java/com/example/cleanchecknative/data/db/MigrationTest.kt`
  - `app/schemas/com.example.cleanchecknative.data.db.AppDatabase/4.json`, `5.json` (빌드가 만든다)

**Interfaces:**
- Produces:
  - `WashResultEntity`에 `@ColumnInfo(name = "judge_version", defaultValue = "1") val judgeVersion: Int = 1`을 추가한다.
  - `Migrations.kt`에 `val MIGRATION_4_5`를 만든다. 실행할 SQL은 `ALTER TABLE wash_results ADD COLUMN judge_version INTEGER NOT NULL DEFAULT 1`이다.
  - `AppDatabase`는 `version = 5`, `exportSchema = true`로 바꾸고, 빌더에 `.addMigrations(MIGRATION_4_5)`를 추가한다. `fallbackToDestructiveMigration()`은 그대로 둔다.

**Android Studio와 태블릿이 필요한 작업이다.** 이 맥에서는 할 수 없으므로 사용자에게 넘긴다.

- [ ] **Step 1: 버전 4 스키마 내보내기**
  - 엔티티를 바꾸기 전에 할 일이다. `exportSchema = true`와 위 Gradle 설정만 넣는다.
  - `./gradlew :app:kspDebugKotlin`을 실행한다.
  - 예상 결과: `app/schemas/.../4.json`이 생긴다. 이 파일이 지금 병원 태블릿의 스키마다.
- [ ] **Step 2: 실패하는 테스트 작성** (`MigrationTest`, Room 2.6 API인 `@get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)` 사용. 지금 공식 문서는 Room 3 API를 보여 주니 헷갈리지 않는다.)
  1. `createDatabase("migration-test", 4)`로 버전 4 DB를 만든다.
  2. 사용자 행을 넣는다: `INSERT INTO users (id,name,age,gender,photo_path,embedding) VALUES ('u1','테스트',30,'F','/x','0.1,0.2')`
  3. 손씻기 기록 행을 넣는다. NOT NULL 열을 모두 채운다(`is_uploaded = 0`).
  4. DB를 닫는다.
  5. `runMigrationsAndValidate("migration-test", 5, true, MIGRATION_4_5)`를 실행한다.
  6. 기대: `SELECT judge_version, user_name FROM wash_results`가 `1, ...`이고 행 수는 1이다.
- [ ] **Step 3: 실패 확인**
  - 실행: `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.cleanchecknative.data.db.MigrationTest`
  - 예상 결과: 컴파일 실패 (`MIGRATION_4_5` 없음)
- [ ] **Step 4: 엔티티 열, 마이그레이션, `version = 5`를 넣는다**
  - 빌드하면 `5.json`이 생긴다.
- [ ] **Step 5: 같은 명령을 다시 실행해 통과를 확인한다** (1개)
- [ ] **Step 6: 커밋**
  - 대상: 바꾼 파일 + `app/schemas/`
  - 메시지: `손씻기 기록에 판정 버전 열 추가 (DB 4→5 마이그레이션)`

### Task 8: 앱을 새 엔진에 연결

**Files:**
- Modify: `app/build.gradle.kts`: `implementation(project(":coverage-engine"))`
- Modify: `ui/handwash/HandwashingViewModel.kt` (첫 줄 고지를 "손 인식을 VIDEO 모드로 바꾸고 부위 판정을 coverage-engine으로 옮김"으로 고친다)
- Create: `ui/handwash/FrameObservationMapper.kt`
- Delete: `domain/KalmanFilter2D.kt`

**Interfaces:**
- Consumes: `CoverageEngine`, `CoverageSnapshot`, `WhoSteps`, `ActionObservation`, `FrameObservation`, `Region`, `HandSide`, `Surface`, `Point2`
- Produces:
  - `fun toFrameObservation(result: HandLandmarkerResult?, timestampMs: Long, imageWidth: Int, imageHeight: Int, action: ActionObservation?): FrameObservation`
    - 손 i마다 `landmarks()[i]`, `worldLandmarks()[i]`, `handedness()[i].first()`의 `displayName()`과 `score()`를 쓴다.
  - ViewModel의 공개 `StateFlow`는 이름과 타입을 그대로 둔다. 화면 코드는 바꾸지 않는다.

**ViewModel 변경**
- **YOLO 결과 전달:**
  - `processBitmap`은 먼저 `yoloFrameTimestampMs = SystemClock.uptimeMillis()`를 적는다. 이 필드는 카메라 분석 스레드에서만 쓴다.
  - 그다음 `detector.detect(bitmap)`를 부른다. `detect`는 리스너를 같은 스레드에서 바로 부른다.
  - `onDetect`는 신뢰도가 가장 높은 상자로 `latestAction.set(ActionObservation(cls, cnf, yoloFrameTimestampMs))`를 한다. `onEmptyDetect`는 `latestAction.set(null)`을 한다.
  - `_yoloDetectedClassId`와 `detectedActionName`은 지금처럼 갱신한다.
- **손 인식 게이트:**
  - `VideoFrameGate<Bitmap, HandFrame>`으로 바꾼다. `private data class HandFrame(val observation: FrameObservation, val landmarks: List<List<NormalizedLandmark>>)`
  - `detect`는 `detectForVideo`를 부른 뒤 `toFrameObservation(r, ts, bitmap.width, bitmap.height, latestAction.get())`로 결과를 만든다.
  - `onResult`는 메인 스레드에서 `onHandFrame`을 부른다.
- **`onHandFrame` 순서:**
  1. 손이 있으면 시작 처리(지금 코드와 같음)를 한다.
  2. `snapshot = engine.onFrame(observation)`
  3. `snapshot.wristsPx`로 움직임을 감지한다. 기존 `hasMoved`의 5px 기준을 그대로 쓴다.
  4. `cleansedState`를 갱신한다. 칠해진 부위가 바뀐 경우에만 `"Left"/"Right" → "palm"/"back" → 21개 Boolean` 지도로 바꿔 넣는다.
  5. `activeScenario = (snapshot.activeStep ?: -1) + 1`
  6. 진행률과 안내 문구를 갱신한다.
  7. 손이 있으면 `handLandmarkerResult = Pair(landmarks, facingCamera를 "Left"/"Right" → "palm"/"back"으로 바꾼 지도)`
- **진행률과 안내:**
  - 진행률: `palmProgress = 칠해진 PALM 수 / 42`, `backProgress = 칠해진 BACK 수 / 42`, `totalProgress = 칠해진 수 / 84`
  - 안내 문구: 시작 전이면 "손을 화면에 보여주세요."를 보여 준다. 시작 후에는 `STEP_GUIDES[WhoSteps.weakestStep(cleansed)].recommendationText`를 보여 준다.
- **단계 안내 표:** `WashZone`과 `WASH_ZONES`를 다음으로 바꾼다.
  - `data class StepGuide(val name: String, val recommendationText: String)`
  - `STEP_GUIDES`(6개):
    1. 손바닥 / 손바닥끼리 문질러 주세요
    2. 손등 / 손등과 손가락 사이를 문질러 주세요
    3. 손가락 사이 / 손깍지를 끼고 문질러 주세요
    4. 손가락 등 / 손가락 등을 반대 손바닥에 문질러 주세요
    5. 엄지 / 엄지를 돌리며 문질러 주세요
    6. 손끝 / 손끝을 반대 손바닥에 돌리며 문질러 주세요
- **초기화:** `resetWashStatus`에서 `engine = CoverageEngine()`으로 새로 만든다.
- **저장:**
  - `WashResultEntity(..., judgeVersion = CoverageEngine.VERSION)`
  - 메타데이터에서 "분석 시간" 다음 줄에 `판정 버전: 2`를 적는다(`CoverageEngine.VERSION`으로).
- **지울 것:**
  - 칼만 필터 상태
  - 접촉 타이머, 스와이프 카운터, `lastContactState`, 안정화 방향 상태
  - YOLO 카운터 다섯 개
  - 판정 상수(`CONTACT_TIME_THRESHOLD_MS`, `SWIPE_THRESHOLD`, `ORIENTATION_CONFIRM_FRAMES`, `YOLO_*_THRESHOLD`, `DEACTIVATION_HOLD_MS`)
  - Task 5 목록에 있는 판정 함수 전부
  - `PointF` 사용

- [ ] **Step 1: 엔진 테스트 전체를 다시 실행한다**
  - 이 작업의 판정 로직은 Task 1–4에서 이미 테스트했다. 이 작업은 연결만 한다.
- [ ] **Step 2: 위 설명대로 ViewModel을 바꾸고, 매퍼를 만들고, 칼만 파일을 지운다**
- [ ] **Step 3: 빌드 확인 (사용자 Android Studio)**
  - 실행: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
  - 예상 결과: BUILD SUCCESSFUL. `VideoFrameGateTest`도 통과한다.
- [ ] **Step 4: 태블릿 확인 (사용자)**
  1. 업데이트 설치 후 기존 결과 목록이 그대로 보인다.
  2. 손바닥끼리 1–2초 문지르면 양손 손바닥 그림이 칠해진다.
  3. 손바닥을 맞대고 가만히 있으면 칠해지지 않는다.
  4. 저장한 메타데이터 txt에 `판정 버전: 2`가 있다.
- [ ] **Step 5: 커밋** (메시지: `손씻기 화면을 coverage-engine 판정으로 교체`)

### Task 9: 평가용 빌드와 녹화

**Files:**
- Modify: `app/build.gradle.kts`
  - `defaultConfig`에 `buildConfigField("boolean", "EVAL_MODE", "false")`를 넣는다.
  - `buildTypes`에 `create("eval") { initWith(getByName("debug")); applicationIdSuffix = ".eval"; versionNameSuffix = "-eval"; buildConfigField("boolean", "EVAL_MODE", "true"); matchingFallbacks += listOf("debug") }`를 추가한다.
- Create:
  - `app/src/eval/res/values/strings.xml`: `<string name="app_name">CleanCheck 평가</string>`
  - `ui/handwash/EvalStorage.kt`
  - `ui/handwash/EvalSessionRecorder.kt`
- Modify (변경 고지): `HandwashingViewModel.kt`, `HandwashingActivity.kt`

**Interfaces:**
- Consumes: `SessionLogWriter`, `FrameObservation`
- Produces:
  - `object EvalStorage { fun dir(context: Context): File }`
    - `getExternalFilesDir("eval")`를 쓰고, null이면 `File(filesDir, "eval")`을 쓴다. 폴더가 없으면 만든다.
  - `class EvalSessionRecorder(dir: File, sessionId: String) : Closeable { fun append(observation: FrameObservation); override fun close() }`
    - 전용 스레드 하나에서 `<sessionId>.jsonl`에 이어 쓴다.
  - ViewModel의 `val sessionId: String?`
    - 손씻기를 시작할 때 `yyyyMMdd-HHmmss`(Locale.US) 형식으로 정한다.
    - `_isWashingStarted = true`보다 **먼저** 정한다. 화면이 녹화를 시작할 때 이 값을 읽기 때문이다.

**동작**
- **평가 모드일 때 (`BuildConfig.EVAL_MODE`):**
  - 시작할 때 녹화기를 연다.
  - `onHandFrame`에서 엔진에 넣는 관찰을 모두 `append`한다.
  - `finishAnalysis`, `resetWashStatus`, `onCleared`에서 녹화기를 닫는다.
  - `saveWashResult`는 녹화기를 닫기만 하고 바로 돌아간다. DB 기록과 메타데이터 txt를 만들지 않는다.
  - 기록 파일은 세션당 최대 약 15MB다(30fps × 180초). 자동으로 지우지 않는다. 꺼낸 뒤 `adb shell rm -r /sdcard/Android/data/com.example.cleanchecknative.eval/files/eval/*`로 지운다. 이 방법을 `scenarios.md`에 적는다.
- **화면:**
  - 평가 모드면 `FileOutputOptions`로 영상을 `File(EvalStorage.dir(context), "$sessionId.mp4")`에 녹화한다. `HandwashingScreen`에 `sessionId: String?` 매개변수를 추가해 넘긴다.
  - 평가 모드에서는 스크린샷을 찍지 않고 `onSaveAndFinish(videoPath, null)`을 부른다.
  - 평가 모드가 아니면 지금과 같다.

- [ ] **Step 1: 위 설명대로 구현한다**
- [ ] **Step 2: 빌드 확인 (사용자)**
  - 실행: `./gradlew :app:assembleDebug :app:assembleEval`
  - 예상 결과: 둘 다 BUILD SUCCESSFUL
- [ ] **Step 3: 태블릿 확인 (사용자)**
  1. `./gradlew :app:installEval`로 설치한다. 'CleanCheck 평가' 앱이 병원 앱과 따로 생긴다.
  2. 평가 앱에서 테스트 사용자를 등록한다.
  3. 대본 S00("오른손만 5초")을 한다. S00은 Task 10의 대본 목록에 있다.
  4. `adb pull /sdcard/Android/data/com.example.cleanchecknative.eval/files/eval ~/cleancheck-eval/`로 파일을 꺼낸다.
  5. 기대: 같은 이름의 `.jsonl`과 `.mp4`가 있다. 평가 앱의 결과 목록은 비어 있다. 갤러리에 새 영상과 스크린샷이 없다.
- [ ] **Step 4: 좌우 라벨 확인 (설계 5.2)**
  - 실행: `grep -o '"handedness":"[A-Za-z]*"' ~/cleancheck-eval/<S00>.jsonl | sort | uniq -c`
  - `Right`가 대부분이면 그대로 둔다.
  - `Left`가 대부분이면 `CoverageConfig.swapHandednessLabel`의 기본값을 `true`로 바꾸고 다시 확인한다.
  - 결과는 설계 문서 5.2에 한 줄로 적는다.
- [ ] **Step 5: 커밋** (메시지: `평가용 빌드와 관찰 기록`)

### Task 10: 평가 대본과 전후 측정

**Files:**
- Create: `docs/eval/scenarios.md`
  - 각 대본의 수행 방법, 녹화 자리, 꺼내기, `sessions.csv` 작성, 채점 명령을 적는다.
- Create: `docs/eval/scenarios.json`
- Create: `docs/eval/results.md`
- Test: `eval/RepoScenariosTest.kt`
  - `scenarios.json`을 `ScenarioFile.parse`로 읽어 겹침 없이 해석되는지 확인한다.
  - 파일은 `../docs/eval/scenarios.json`(Gradle은 모듈 폴더에서 실행)과 `docs/eval/scenarios.json`(이 맥의 실행기는 저장소 루트에서 실행)을 차례로 찾는다.
  - 대본 id가 아래 표와 같은지 확인한다.

**대본** (부위 표기는 Task 6 형식. 수행자는 그 부위가 확실히 닿거나 확실히 안 닿게 행동한다. 표에 없는 부위는 채점하지 않는다.)

| id | 수행 | mustPaint | mustNotPaint |
|---|---|---|---|
| S00 | 오른손만 화면에 5초, 문지르지 않음 (좌우 라벨 확인용 겸용) | — | 84부위 전부 |
| S01 | WHO 6단계를 단계마다 양손을 번갈아 5초씩 | 84부위 전부 | — |
| S02 | 5단계(엄지)를 빼고 6단계. 엄지는 세워서 다른 손에 닿지 않게 | 양손 palm 0,5-20, 양손 back 0,5-20 | 양손 palm 3-4, 양손 back 3-4 |
| S03 | 손바닥끼리만 15초 | 양손 palm 0,5,9,13,17 | 양손 back * |
| S04 | 왼손바닥으로 오른손 손등만 15초 (왼손이 카메라 쪽) | Right-back 0,5,9,13,17 | Right-palm *, Left-back * |
| S05 | 손바닥을 맞대고 10초 가만히 | — | 84부위 전부 |
| S06 | 한 손을 다른 손 위로 약 10cm 띄워 문지르듯 10초 | — | 84부위 전부 |
| S07 | 손바닥끼리 0.3초쯤 한 번만 스치고, 손을 떼어 5초 | — | 84부위 전부 |
| S08 | 손을 벌려 2초 보인 뒤, 팔을 교차해 S04와 같은 동작 15초 | Right-back 0,5,9,13,17 | Right-palm *, Left-back * |
| F01–F03 | 자유롭게 씻기 | 녹화본을 보고 사용자가 직접 표시 | 녹화본을 보고 사용자가 직접 표시 |

- [ ] **Step 1: `RepoScenariosTest`를 쓰고 실행해 실패를 확인한다** (파일 없음)
- [ ] **Step 2: 표대로 `scenarios.json`과 `scenarios.md`를 쓴다**
  - `RepoScenariosTest`를 다시 실행해 통과를 확인한다.
  - F01–F03은 녹화 후에 채운다. 그 전까지는 빈 목록으로 둔다.
- [ ] **Step 3: 녹화 (사용자)**
  - 병원과 비슷한 자리에서 태블릿으로 각 대본을 두 번씩 녹화한다.
  - 첫 번째는 A, 두 번째는 B로 `sessions.csv`에 적는다.
- [ ] **Step 4: A 묶음으로 기준값 맞추기**
  - 실행: `./gradlew :coverage-engine:run --args="--recordings $HOME/cleancheck-eval --scenarios $PWD/docs/eval/scenarios.json --set A"`
  - 'v2 금지 칠함'부터 줄이고, 그다음 'v2 누락'을 줄인다. 설계 5.7 순서다.
  - `CoverageConfig` 기본값을 바꿀 때마다 바꾼 값과 이유를 `results.md`에 적는다.
  - B 묶음은 이 단계에서 돌리지 않는다.
- [ ] **Step 5: B 묶음 최종 채점**
  - 같은 명령을 `--set B`로 **한 번만** 실행한다.
  - 출력된 표를 그대로 `results.md`에 붙인다. 날짜, 기기 모델, 최종 `CoverageConfig` 값, 예전 판정 재현의 한계(위 '계획에서 정한 것')도 함께 적는다.
  - 숫자는 실제 실행 결과만 적는다.
- [ ] **Step 6: 커밋**
  - 대상: `docs/eval/`, 바꾼 `CoverageConfig.kt`
  - 메시지: `평가 대본과 전후 측정 결과`
