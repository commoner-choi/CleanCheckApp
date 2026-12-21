# CleanCheck 인수 문서 (2026-12-21)

이 문서를 먼저 끝까지 읽고 일을 시작한다. 여기 적힌 규칙이 기본 동작보다 우선한다.

## 1. 지금 상태

- 프로젝트: 병원용 손 위생 태블릿 앱. 앞 카메라 하나와 손 소독제를 쓰고, UV는 쓰지 않는다. 얼굴 인식 → 모델 로딩 → 손씻기(손 인식 + 동작 분류 + 부위 판정) → 결과 저장 순서로 흐른다.
- 작업 브랜치: `improve/accuracy-usability`. fork(`origin` = `https://github.com/commoner-choi/CleanCheckApp`)에 push되어 있다.
  - 이 브랜치는 `feature/rubbing-coverage` → `fix/detect-crash` → `improve/accuracy-usability` 순서로 이어진다. 앞 브랜치의 커밋이 모두 들어 있다.
- 검증된 것: 판정 엔진(`coverage-engine`) 테스트 77개와 앱의 순수 Kotlin 테스트 53개가 통과한다(3절의 방법으로).
- 검증되지 않은 것:
  - 앱을 한 번도 컴파일하지 못했다. 작업한 맥에 Android SDK가 없었다.
  - 태블릿에서 확인한 적이 없다.
  - 별도 검토에서 컴파일 오류는 찾지 못했지만, 실제 빌드로 확인한 것은 아니다.
- 사용자가 Android Studio가 있는 PC에서 이 브랜치를 빌드할 예정이다. 빌드 오류가 나오면 그것부터 고친다.

이 브랜치에서 바꾼 내용과 태블릿에서 확인할 20가지는 [`docs/superpowers/plans/2026-12-18-rubbing-coverage-device-steps.md`](../superpowers/plans/2026-12-18-rubbing-coverage-device-steps.md)에 있다. 4절은 확인 항목, 7절은 커밋 목록이다. 판정 설계는 `docs/superpowers/specs/2026-12-18-rubbing-coverage-design.md`에 있다.

## 2. 할 일 (위에서부터)

1. **빌드 오류 고치기.** 사용자가 붙여 주는 오류를 고친다. 빌드 명령과 기대 결과는 확인 문서 1절에 있다:
   `./gradlew :coverage-engine:test :app:testDebugUnitTest :app:assembleDebug :app:assembleEval`
   기대 결과는 `BUILD SUCCESSFUL`, 엔진 테스트 77개, 앱 단위 테스트 53개 통과다.
2. **태블릿 확인 결과 반영.** 사용자가 확인 문서 4절의 20가지를 해 보고 알려 주면, 안 되는 항목을 고친다.
3. **DB 스키마와 마이그레이션 테스트.** 확인 문서 2·3절이다. 기기나 에뮬레이터가 필요하다.
4. **평가 빌드 녹화와 채점.** 확인 문서 5·6절과 `docs/eval/scenarios.md`를 따른다. 사용자가 직접 녹화해야 한다.
5. **사용자가 정해야 하는 것.** 정하기 전에는 코드를 바꾸지 않는다.
   - 손씻기 영상을 얼마나 보관할지. 지금은 기록을 지우지 않으면 계속 쌓인다.
   - 소리를 아예 녹음하지 않을지. 녹음하는 이유가 기록에 없다. 지금은 마이크 권한이 있으면 녹음하고, 없으면 소리 없이 녹화한다.
   - 백업 서버(`app/build.gradle.kts`의 `SERVER_URL`, HTTP)를 실제로 썼는지, 계속 쓸지.
   - 얼굴 인식 거리 기준(`RecognizeUserViewModel`의 `RECOGNITION_THRESHOLD = 1.0`)을 바꿀지. 바꾸려면 등록된 사람들로 같은 사람/다른 사람 거리를 먼저 재야 한다.
   - 팀 저장소(upstream)에 PR을 언제 낼지.

## 3. 테스트 실행 방법

**Android SDK가 있는 PC:** 위의 `./gradlew` 명령을 쓴다.

**Android SDK가 없는 맥:** `./gradlew`가 `:app` 설정 단계에서 실패하므로, Gradle 캐시에 있는 Kotlin 컴파일러로 직접 컴파일해 JUnit 4로 돌렸다.
- 이 방법은 Gradle 9.8.0 배포본(Kotlin 2.4.10 컴파일러 포함)과 junit 4.13.2, hamcrest-core 1.3, gson 2.14.0이 `~/.gradle`에 있어야 쓸 수 있다.
- 이 컴파일러는 프로젝트(Kotlin 1.9.10)보다 새것이라, 1.9에 없는 문법을 써도 여기서는 통과한다. 새 문법은 쓰지 않는다.

```zsh
#!/bin/zsh
# 저장소 루트에서 실행: zsh run-jvm-tests.sh
G=$(ls -d ~/.gradle/wrapper/dists/gradle-9.8.0-bin/*/gradle-9.8.0 | head -1)/lib
C=~/.gradle/caches/modules-2/files-2.1
STDLIB=$G/kotlin-stdlib-2.4.10.jar
LIBS=$(ls $C/junit/junit/4.13.2/*/junit-4.13.2.jar):$(ls $C/org.hamcrest/hamcrest-core/1.3/*/hamcrest-core-1.3.jar):$(ls $C/com.google.code.gson/gson/2.14.0/*/gson-2.14.0.jar)
CP=$G/kotlin-compiler-embeddable-2.4.10.jar:$STDLIB:$G/kotlin-script-runtime-2.4.10.jar:$G/kotlin-reflect-2.4.10.jar:$G/kotlin-daemon-embeddable-2.4.10.jar:$G/annotations-24.0.1.jar:$G/kotlinx-coroutines-core-jvm-1.10.2.jar
run() { # run <테스트 클래스들(쉼표)> <소스 파일들>
  local classes=${1//,/ }; shift; local out=$(mktemp -d)
  java -cp $CP org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath $STDLIB:$LIBS -d $out "$@" 2>&1 | grep -v '^warning:'
  java -cp $out:$STDLIB:$LIBS org.junit.runner.JUnitCore ${=classes}
}
# 엔진
run $(find coverage-engine/src/test -name '*Test.kt' | sed 's#coverage-engine/src/test/kotlin/##; s#\.kt$##; s#/#.#g' | paste -sd, -) $(find coverage-engine/src -name '*.kt')
# 앱 순수 테스트: 안드로이드에 의존하지 않는 앱 파일만 함께 컴파일한다. 새 순수 파일을 만들면 여기에 더한다.
A=app/src/main/java/com/example/cleanchecknative
run $(find app/src/test -name '*Test.kt' | sed 's#app/src/test/java/##; s#\.kt$##; s#/#.#g' | paste -sd, -) \
  $(find coverage-engine/src/main -name '*.kt') \
  $A/ui/handwash/{WashGuide,MovementDetector,PostureHint,WashSession}.kt \
  $A/domain/{VideoFrameGate,Fallback,ResultSummary,OwnedFiles,FaceQuality}.kt $A/yolo/BoxGeometry.kt \
  $(find app/src/test -name '*.kt')
```

기대 결과는 엔진 `OK (77 tests)`, 앱 `OK (53 tests)`다.

## 4. 지킬 규칙

**말과 기록**
- 사용자에게는 한국어로만 말한다. 진행 알림, 질문, 요약도 모두 한국어로 한다.
- 숫자를 지어내지 않는다. 잰 적 없는 효과는 "재 보지 않았다"고 쓴다.
- 어떤 선택의 이유가 기록에 없으면 지어내지 말고 사용자에게 묻는다.

**git**
- push는 fork(`origin`)에만 한다. 팀 저장소(`upstream` = `Programbins/CleanCheckApp`)에는 push하지 않는다. PR은 사용자가 시킬 때만 낸다.
- git 설정(`git config`)은 바꾸지 않는다. 커밋 작성자는 명령마다 지정한다:
  `GIT_COMMITTER_NAME='최민서' GIT_COMMITTER_EMAIL='112850083+commoner-choi@users.noreply.github.com' git commit --author='최민서 <112850083+commoner-choi@users.noreply.github.com>' ...`
- 이 주소 말고 다른 이메일을 작성자로 쓰지 않는다. 기존 커밋 중 다른 주소로 된 것은 팀원의 기여다.
- 개선 하나에 커밋 하나. 커밋 메시지는 한국어로, 무엇을 왜 바꿨는지와 검증한 것·못 한 것을 적는다.

**코드**
- Kotlin 1.9.10 문법만 쓴다. 대상 환경: AGP 8.3.1, JVM 17, minSdk 25, targetSdk 34, CameraX 1.4.0, MediaPipe tasks-vision 0.10.9, Room 2.6.1, Coil 2.4.0.
- 동작을 바꾸면 실패하는 테스트를 먼저 만들고, 실패를 확인한 뒤 고친다. 판단 로직은 안드로이드에 의존하지 않는 파일(`domain/`, `coverage-engine`)로 빼서 JVM 테스트로 확인한다.
- 테스트 이름은 백틱 안의 한국어 문장으로 쓴다(예: `` `두 손이 보여야 시작한다` ``). androidTest는 밑줄 이름을 쓴다.
- 판정 엔진 `CoverageEngine.VERSION`은 2로 둔다. v2는 아직 배포하지 않았으므로, 배포 전 변경은 v2에 포함한다.
- 원래 있던 파일(팀이 만든 파일)을 고치면 1행에 Apache 2.0 4(b) 변경 고지를 단다. 새로 만든 파일에는 달지 않는다.
  - 형식: `// 2026-12-21 commoner-choi 수정: <바꾼 내용> (Apache License 2.0 4(b) 변경 고지)`
  - 이미 고지가 있으면 ` (Apache...` 앞에 `; 2026-12-21 <바꾼 내용>`을 덧붙인다. 같은 날짜면 `, <바꾼 내용>`만 덧붙인다.
  - XML은 `<?xml?>` 다음 2행에 주석으로, README는 1행 HTML 주석으로 단다.

**건드리지 않는 것**
- `/Users/choi/code/AJT*` 폴더.
- 다른 저장소.

## 5. 코드 지도

- `coverage-engine/`: 부위 판정 엔진(순수 Kotlin). `CoverageEngine`, `TrackAssigner`(좌우 추적과 가려진 손 붙잡기), `WhoSteps`(WHO 단계와 부위 표), `HandGeometry`, `CoverageConfig`(기준값), `RubIssue`(칠할 수 없는 이유).
- `app/.../ui/handwash/`
  - `HandwashingViewModel`, `HandwashingActivity`: 손씻기 화면.
  - `WashSession`: 시작은 두 손 0.5초, 끝은 5초 무동작 또는 3초 손 없음.
  - `PostureHint`: 2초 이어진 자세 문제만 안내한다.
  - `WashGuide`: 안내 문구와 단계 번호.
  - `ModelLoader`: GPU → CPU로 대체하며 모델을 불러온다.
  - `HandwashLoadingActivity`: 모델 로딩 화면.
- `app/.../domain/`
  - `VideoFrameGate`: 한 번에 한 프레임씩 넘긴다.
  - `Fallback`: `firstSuccessful`.
  - `ResultSummary`: 결과 문장과 지울 파일.
  - `OwnedFiles`: 앱 폴더 안의 파일인지 확인한다.
  - `FaceQuality`: 등록과 인식이 함께 쓰는 얼굴 기준.
  - `FaceNet`: 얼굴 특징값.
- `app/.../yolo/`: `Detector`(동작 분류, NNAPI → CPU), `BoxGeometry`(상자를 화면 안으로 자른다).
- `app/.../ui/recognize/`, `ui/register/`, `ui/user/`, `ui/userlist/`, `ui/results/`: 얼굴 인식, 등록, 사용자, 결과 목록 화면.
- `app/.../data/MediaCleaner.kt`: 기록이나 사용자를 지울 때 영상, 캡처, 얼굴 사진을 지운다.
- 평가 빌드(`eval` flavor): 관찰 기록(`frames.jsonl`)과 영상을 앱 전용 폴더에 남긴다. 시작 규칙은 한 손부터(`WashSession.forEvaluation()`)다.
