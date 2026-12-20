# 문지름 판정 재설계: Android Studio와 태블릿에서 할 일

계획 문서: [`2026-12-18-rubbing-coverage.md`](2026-12-18-rubbing-coverage.md)

이 브랜치(`feature/rubbing-coverage`)의 코드는 Android SDK가 없는 맥에서 작성했습니다. 판정 엔진(`coverage-engine`)의 테스트 66개와 앱의 안내 문구·무동작 판정·프레임 처리 테스트 14개(`WashGuideTest`, `MovementDetectorTest`, `VideoFrameGateTest`)는 이 맥에서 통과를 확인했습니다. 앱 빌드, DB 마이그레이션 테스트, 태블릿 확인은 아직 아무도 하지 않았습니다. 아래 순서대로 진행합니다.

변경은 `feature/rubbing-coverage` 브랜치에 커밋했고, 아직 push하지 않았습니다(7절).

## 1. 빌드 확인 (Android Studio가 있는 PC)

```bash
./gradlew :coverage-engine:test :app:testDebugUnitTest :app:assembleDebug :app:assembleEval
```

- 기대: `BUILD SUCCESSFUL`. `coverage-engine` 테스트 66개, 앱 단위 테스트 14개(`VideoFrameGateTest` 5개, `WashGuideTest` 5개, `MovementDetectorTest` 4개)가 통과합니다.
- 실패하면 오류 메시지를 그대로 알려 주세요. 앱 쪽 코드(`HandwashingViewModel.kt`, `HandwashingActivity.kt`, `FrameObservationMapper.kt`, `EvalSessionRecorder.kt`)는 컴파일해 보지 못했습니다.

## 2. DB 버전 4 스키마 만들기 (Task 7 Step 1)

마이그레이션 테스트는 지금 병원 태블릿의 DB 구조(버전 4)를 `app/schemas/.../4.json`에서 읽습니다. 이 브랜치는 이미 엔티티를 버전 5로 바꿨으므로, 4.json은 **바꾸기 전 커밋(HEAD)** 에서 만들어야 합니다.

1. HEAD를 별도 폴더로 꺼냅니다(저장소 루트 `android/`에서).

   ```bash
   git worktree add ../cleancheck-v4 HEAD
   ```

2. Android Studio가 만든 `local.properties`(SDK 경로)를 복사합니다.

   ```bash
   cp local.properties ../cleancheck-v4/
   ```

3. `../cleancheck-v4`에서 두 군데를 고칩니다. 이 폴더는 스키마만 만들고 버립니다.
   - `app/src/main/java/com/example/cleanchecknative/data/db/AppDatabase.kt`: `exportSchema = false`를 `exportSchema = true`로
   - `app/build.gradle.kts` 맨 끝에 추가:

     ```kotlin
     ksp {
         arg("room.schemaLocation", "$projectDir/schemas")
     }
     ```

4. 스키마를 만들고 이 브랜치로 복사합니다.

   ```bash
   cd ../cleancheck-v4
   ./gradlew :app:kspDebugKotlin
   cd ../android
   cp -R ../cleancheck-v4/app/schemas app/
   git worktree remove --force ../cleancheck-v4
   ```

   - 기대: `app/schemas/com.example.cleanchecknative.data.db.AppDatabase/4.json`이 생깁니다.

5. 이 브랜치를 한 번 빌드하면 `5.json`도 생깁니다(1번 빌드 확인을 다시 하면 됩니다). `app/schemas/`는 커밋 대상입니다.

## 3. 마이그레이션 테스트 (Task 7)

태블릿이나 에뮬레이터를 연결하고 실행합니다.

```bash
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.cleanchecknative.data.db.MigrationTest
```

- 기대: 테스트 1개 통과. 버전 4에 넣은 손씻기 기록이 버전 5로 올린 뒤에도 남아 있고 `judge_version = 1`입니다.
- `4.json`을 찾을 수 없다는 오류가 나면 2번을 다시 확인합니다.

## 4. 병원 빌드 태블릿 확인 (Task 8)

기존 기록이 있는 태블릿에 **지우지 않고** 업데이트로 설치합니다.

```bash
./gradlew :app:installDebug
```

1. 기존 결과 목록이 그대로 보입니다.
2. 손바닥끼리 1–2초 문지르면 양손 손바닥 그림이 칠해집니다.
3. 손바닥을 맞대고 가만히 있으면 칠해지지 않습니다.
4. 손을 처음 보여 주면 "손씻기를 시작합니다!"가 약 1.5초 보이고, 그다음 "손바닥끼리 문질러 주세요"로 바뀝니다.
5. 손바닥끼리를 1초 넘게 하고 손등까지 닦은 뒤, 손바닥이 가장 덜 된 상태가 되면 "손깍지를 끼고 문질러 주세요"가 나옵니다. 동작 분류가 손바닥끼리를 알아본 경우에만 그렇습니다.
6. 손을 화면에 둔 채 가만히 2초 있으면 손씻기가 끝납니다. 끝나지 않으면 알려 주세요(설계 5.8 무동작 종료).
7. 손바닥을 위아래로 포개(위 손은 손바닥이 아래, 아래 손은 손바닥이 위) 2–3초 문지르면, 아래 손 점이 화면에서 사라져도 양손 손바닥 그림이 칠해집니다(설계 5.9). 화면에는 실제로 보인 손의 점만 그립니다.
8. 저장한 메타데이터 txt에 `판정 버전: 2` 줄이 있습니다.

## 5. 평가 빌드 확인 (Task 9)

1. 평가 앱을 설치합니다. 'CleanCheck 평가'라는 앱이 병원 앱과 따로 생깁니다.

   ```bash
   ./gradlew :app:installEval
   ```

2. 평가 앱에서 테스트 사용자를 등록하고, 대본 S00(오른손만 화면에 5초)을 합니다.
3. 파일을 꺼냅니다.

   ```bash
   mkdir -p ~/cleancheck-eval
   adb pull /sdcard/Android/data/com.example.cleanchecknative.eval/files/eval ~/cleancheck-eval/
   ```

4. 기대:
   - `~/cleancheck-eval/eval/`에 같은 이름의 `.jsonl`과 `.mp4`가 있습니다.
   - 평가 앱의 결과 목록은 비어 있습니다.
   - 갤러리에 새 영상과 스크린샷이 없습니다.
5. 좌우 라벨을 확인합니다(설계 5.2).

   ```bash
   grep -o '"handedness":"[A-Za-z]*"' ~/cleancheck-eval/eval/<S00 세션 이름>.jsonl | sort | uniq -c
   ```

   - `Right`가 대부분이면 그대로 둡니다.
   - `Left`가 대부분이면 `coverage-engine/.../CoverageConfig.kt`의 `swapHandednessLabel` 기본값을 `true`로 바꾸고 다시 확인합니다.
   - 결과를 설계 문서 5.2에 한 줄로 적습니다.
6. 동작 분류 시각을 확인합니다. S01(WHO 6단계)을 한 번 녹화해 채점하면 표 마지막 열에 '동작 분류 유효' 비율이 나옵니다. 단계를 따라 했는데도 이 값이 거의 0%면 동작 분류 결과가 손 프레임과 시각이 맞지 않는 것이니 알려 주세요. 최종 검토에서 이 시각을 카메라 프레임 하나에 맞추도록 고쳤지만 기기에서 확인하지 못했습니다.

## 6. 녹화와 채점 (Task 10)

[`docs/eval/scenarios.md`](../../eval/scenarios.md)를 따릅니다. 요약하면 다음과 같습니다.

1. 대본 S00–S10과 자유 세션 F01–F03을 각각 두 번 녹화합니다(첫 번째 A, 두 번째 B). S09·S10은 가려진 손 붙잡기를 잽니다.
2. `sessions.csv`를 씁니다.
3. A 묶음으로 기준값을 맞추고, 바꾼 값과 이유를 `docs/eval/results.md`에 적습니다.
4. B 묶음은 한 번만 채점하고 표를 그대로 `results.md`에 붙입니다.

## 7. 커밋

`feature/rubbing-coverage`에 네 커밋으로 나눴습니다. 아직 push하지 않았습니다.

1. `935a1b0` 판정 엔진 모듈(`coverage-engine/`, `settings.gradle.kts`, `build.gradle.kts`, `docs/eval/`). 엔진 테스트가 `docs/eval/scenarios.json`을 읽으므로 함께 넣었습니다. 이 맥에서 테스트를 통과한 커밋입니다.
2. `251e5d9` 앱(VIDEO 모드, 엔진 연결, DB 4→5, 평가 빌드, 안내 문구와 무동작 판정). 계획에서는 다섯 단위로 나누려 했지만 `HandwashingViewModel.kt`와 `app/build.gradle.kts`가 여러 단위에 걸쳐 있고, 이 맥에서는 앱을 빌드할 수 없어 단위마다 빌드되는지 확인할 수 없으므로 하나로 묶었습니다.
3. 설계, 계획, 이 문서.
4. 가려진 손 붙잡기(설계 5.9). 엔진(`CoverageEngine.kt`, `TrackAssigner.kt`, `CoverageConfig.kt`)과 테스트, 녹화 대본 S09·S10, 설계와 이 문서의 해당 부분. 이 맥에서 엔진 테스트 66개를 통과한 커밋입니다.

1절의 빌드가 실패하면 고친 내용을 새 커밋으로 올립니다.
