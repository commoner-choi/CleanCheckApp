# 문지름 판정 재설계: Android Studio와 태블릿에서 할 일

계획 문서: [`2026-12-18-rubbing-coverage.md`](2026-12-18-rubbing-coverage.md)

이 브랜치(`improve/accuracy-usability`)의 코드는 Android SDK가 없는 맥에서 작성했습니다. `feature/rubbing-coverage` → `fix/detect-crash` → `improve/accuracy-usability` 순서로 이어진 브랜치라, 마지막 브랜치에 앞의 커밋이 모두 들어 있습니다. 판정 엔진(`coverage-engine`)의 테스트 77개와 앱의 순수 Kotlin 테스트 53개는 이 맥에서 통과를 확인했습니다. 앱 빌드, DB 마이그레이션 테스트, 태블릿 확인은 아직 아무도 하지 않았습니다. 아래 순서대로 진행합니다.

변경은 fork(`origin`)의 `improve/accuracy-usability` 브랜치에만 올립니다. 팀 저장소(`upstream`)에는 PR로만 보냅니다(7절).

## 1. 빌드 확인 (Android Studio가 있는 PC)

```bash
./gradlew :coverage-engine:test :app:testDebugUnitTest :app:assembleDebug :app:assembleEval
```

- 기대: `BUILD SUCCESSFUL`. `coverage-engine` 테스트 77개, 앱 단위 테스트 53개가 통과합니다.
  - 앱 단위 테스트: `WashSessionTest` 11, `WashGuideTest` 10, `ResultSummaryTest` 6, `VideoFrameGateTest` 5, `PostureHintTest` 5, `MovementDetectorTest` 4, `FaceQualityTest` 4, `FallbackTest` 3, `BoxGeometryTest` 3, `OwnedFilesTest` 2.
- 실패하면 오류 메시지를 그대로 알려 주세요. 안드로이드에 의존하는 앱 코드(Activity, ViewModel, 화면, DAO, `Detector.kt`, `ModelLoader.kt`, `BitmapUtils.kt`, `CameraView.kt`, `MediaCleaner.kt`)는 컴파일해 보지 못했습니다.
- DB 구조(버전 5)는 이 브랜치에서 바뀌지 않았습니다. DAO에 조회 쿼리만 더했습니다.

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

1. 기존 결과 목록이 그대로 보입니다. 각 기록에 "부위별 결과"(예: `20/21 · 놓친 곳: 검지 끝`)가 보이고, 상세보기에 `판정 방식: v1`(예전 기록) 또는 `v2`가 보입니다.
2. 손바닥끼리 1–2초 문지르면 양손 손바닥 그림이 칠해집니다.
3. 손바닥을 맞대고 가만히 있으면 칠해지지 않습니다.
4. 시작(설계 5.10)
   - 한 손만 보여 주면 "두 손이 모두 화면에 보이게 해 주세요"가 나오고 시작하지 않습니다.
   - 두 손을 0.5초쯤 보여 주면 "손씻기를 시작합니다!"가 약 1.5초 보이고, 그다음 "손바닥끼리 문질러 주세요"로 바뀝니다.
   - 10초 동안 두 손을 보여 주지 않으면 "두 손이 보이지 않아 처음 화면으로 돌아갑니다." 알림과 함께 얼굴 인식 화면으로 돌아갑니다.
5. 손바닥끼리를 1초 넘게 하고 손등까지 닦은 뒤, 손바닥이 가장 덜 된 상태가 되면 "손깍지를 끼고 문질러 주세요"가 나옵니다. 동작 분류가 손바닥끼리를 알아본 경우에만 그렇습니다.
6. 끝내기(설계 5.10)
   - 손을 화면에 둔 채 가만히 있으면 3초째부터 "계속하려면 손을 움직여 주세요 (2초 뒤 종료)"가 나오고, 5초가 되면 "움직임이 없어 손씻기를 끝냈습니다."로 끝납니다. 중간에 손을 움직이면 이어집니다.
   - 손을 화면 밖으로 빼면 1초 뒤부터 남은 초가 나오고, 3초가 되면 "손이 보이지 않아 손씻기를 끝냈습니다."로 끝납니다.
   - 끝나면 안내 문구 아래에 "저장 중입니다..."가 보인 뒤 얼굴 인식 화면으로 돌아갑니다.
7. 손바닥을 위아래로 포개(위 손은 손바닥이 아래, 아래 손은 손바닥이 위) 2–3초 문지르면, 아래 손 점이 화면에서 사라져도 양손 손바닥 그림이 칠해집니다(설계 5.9). 화면에는 실제로 보인 손의 점만 그립니다. 포갠 손을 함께 떼어 다시 보여 줘도 왼손·오른손 그림이 바뀌지 않습니다.
8. 저장한 메타데이터 txt에 `판정 버전: 2`와 `종료 이유:` 줄이 있습니다.
9. 자세 안내: 손씻기 중 한 손을 2초 넘게 빼면 "두 손이 모두 화면에 보이게 해 주세요", 두 손을 떨어뜨려 2초 넘게 있으면 "두 손을 맞대고 문질러 주세요"가 나옵니다.
10. 손 그림 오른쪽 칸에 지금 안내하는 단계의 그림과 이름(예: "4/6 손가락 등")이 보이고, 안내 문구와 같은 단계입니다. 대기·시작·종료 예고·자세 안내 중에는 비어 있습니다.
11. 손을 옆으로 세우거나 화면 쪽으로 기울여 문질러도 칠해집니다(손 크기 비교, 설계 5.3).
12. 84부위를 모두 칠하면 시간이 남아도 "모든 부위를 닦았습니다!"로 끝납니다.
13. 손씻기 중 태블릿을 만지지 않고 화면 꺼짐 시간보다 오래 두어도 화면이 꺼지지 않습니다. 태블릿을 돌리거나 다크 모드를 바꿔도 손씻기가 처음부터 다시 시작되지 않습니다.
14. 카메라 위 관절 점이 손과 겹쳐 그려집니다. 점이 손과 어긋나거나 기울어 보이면 프레임 변환(`BitmapUtils.toBitmap`)이 기기와 맞지 않는 것이니 알려 주세요.
15. 마이크 권한을 거절해도 손씻기가 시작되고, 영상은 소리 없이 저장됩니다. 권한 창에 답하는 동안에는 두 손 대기 10초가 흐르지 않습니다.
16. 결과 목록에서 기록을 지우면 확인 창이 뜨고, 지운 뒤 갤러리에서 그 영상과 스크린샷이 사라집니다.
17. 사용자를 지우면 확인 창에 기록 수와 함께 영상·사진도 지워진다고 나옵니다. 사용자 상세에서 사진을 다시 찍으면 같은 사용자로 저장되고 기록이 그대로 남습니다. 저장 버튼을 빠르게 두 번 눌러도 사용자가 하나만 생깁니다.
18. 얼굴 등록: 카운트다운 뒤 고개를 돌리거나, 두 사람이 화면에 있거나, 얼굴이 가장자리에 있으면 이유가 화면 아래에 나오고 찍히지 않습니다. 정면을 보면 찍힙니다.
19. 얼굴 인식 화면에서 카메라 화면이 끊기지 않습니다(얼굴 특징값 계산을 메인 스레드 밖으로 옮겼습니다).
20. 모델을 불러오지 못하면 로딩 화면에 이유와 "다시 시도", "처음 화면으로" 버튼이 나옵니다. GPU로 손 인식 모델을 열지 못하면 CPU로 엽니다(logcat `ModelLoader`). 일부러 일으키기 어려우니 logcat에 이 경고가 보이면 알려 주세요.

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

`feature/rubbing-coverage`에 네 커밋으로 나눴습니다. 이 브랜치는 fork에 push했습니다.

1. `935a1b0` 판정 엔진 모듈(`coverage-engine/`, `settings.gradle.kts`, `build.gradle.kts`, `docs/eval/`). 엔진 테스트가 `docs/eval/scenarios.json`을 읽으므로 함께 넣었습니다. 이 맥에서 테스트를 통과한 커밋입니다.
2. `251e5d9` 앱(VIDEO 모드, 엔진 연결, DB 4→5, 평가 빌드, 안내 문구와 무동작 판정). 계획에서는 다섯 단위로 나누려 했지만 `HandwashingViewModel.kt`와 `app/build.gradle.kts`가 여러 단위에 걸쳐 있고, 이 맥에서는 앱을 빌드할 수 없어 단위마다 빌드되는지 확인할 수 없으므로 하나로 묶었습니다.
3. 설계, 계획, 이 문서.
4. 가려진 손 붙잡기(설계 5.9). 엔진(`CoverageEngine.kt`, `TrackAssigner.kt`, `CoverageConfig.kt`)과 테스트, 녹화 대본 S09·S10, 설계와 이 문서의 해당 부분. 이 맥에서 엔진 테스트 66개를 통과한 커밋입니다.

`fix/detect-crash`(`6444dd5`): 손 인식이나 동작 분류가 예외를 던져도 앱이 꺼지지 않게 했습니다.

`improve/accuracy-usability`: 정확도와 사용 편의를 고친 커밋입니다. 커밋마다 이 맥에서 엔진·앱 순수 테스트를 통과했습니다.

1. `09cf8b5` 포갠 손이 함께 다시 보일 때 좌우를 MediaPipe 라벨로 정합니다(설계 5.9).
2. `9639ee3` 같은 거리 판단을 손바닥 폭 대신 손 크기(손바닥 폭과 길이 중 큰 값)로 합니다(설계 5.3).
3. `bd4aedb` README의 부위 판정 설명과 개인정보 보호 절을 코드에 맞춥니다.
4. `54ca7ca` 칠할 수 없는 자세의 이유(`RubIssue`)를 프레임마다 알려 줍니다.
5. `a303823` 두 손이 보여야 시작하고, 끝나기 전에 남은 초를 알리고, 왜 안 칠해지는지 안내합니다(설계 5.10).
6. `b281327` 화면 꺼짐, 화면 다시 만들기, 녹화 오류로 손씻기가 끊기지 않게 합니다.
7. `cca09ad` 사용자 저장 유실, 다시 찍은 얼굴이 새 사용자가 되는 문제, 말 없는 기록 삭제를 고칩니다.
8. `7982120` 프레임 변환, 동작 분류 스레드, 화면에 걸친 상자, 모델 불러오기 실패를 고칩니다.
9. `04b3d1d` 결과 목록에 놓친 부위를 적고, 지우기 전에 묻고, 지운 기록의 파일을 지웁니다.
10. `527f9cb` 얼굴 등록도 인식과 같은 기준을 쓰고, 얼굴 처리를 메인 스레드 밖으로 옮깁니다.
11. `f4431de` 마이크 권한 없이도 손씻기를 시작합니다.
12. `653db20` 손씻기 화면의 빈 칸에 지금 안내하는 WHO 단계 그림을 보여 줍니다.
13. `965307b`, `c862bc4` 이 문서와 README 개인정보 보호 절을 고칩니다.
14. `be48b54` 동작 분류 입력의 남는 칸을 YOLOv8 학습 때와 같은 회색(114)으로 채웁니다.
15. `306fe20` 브랜치 전체 검토에서 찾은 실행 중 문제 7가지(프레임 닫기, 오류 난 녹화의 영상 연결, 저장하지 않은 얼굴 사진, 권한 창 뒤 타이머, 모델 중복 생성, 사용자 중복 저장, 얼굴 모델 불필요 생성)를 고칩니다.

1절의 빌드가 실패하면 고친 내용을 새 커밋으로 올립니다.
