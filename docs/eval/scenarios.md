# 평가 대본과 채점 방법

개발 중에 예전 판정(v1)과 새 판정(v2)을 같은 녹화본으로 비교하는 절차입니다. **병원에서는 쓰지 않습니다.** 병원 태블릿에는 평가 앱을 설치하지 않습니다.

정답의 원본은 [`scenarios.json`](scenarios.json)입니다. 이 문서의 표는 읽기 쉽게 옮긴 것이고, 둘이 다르면 `scenarios.json`이 맞습니다.

## 1. 준비

1. 평가 앱을 설치합니다. 병원 앱과 앱 ID가 달라서(`com.example.cleanchecknative.eval`) 따로 설치되고 DB도 따로 씁니다.

   ```bash
   ./gradlew :app:installEval
   ```

2. 'CleanCheck 평가' 앱에서 테스트 사용자를 한 명 등록합니다.
3. 태블릿은 병원과 비슷한 높이, 거리, 조명에 둡니다.
4. 평가 앱은 손씻기를 끝내도 결과 목록(DB), 메타데이터 txt, 갤러리 영상, 스크린샷을 만들지 않습니다. 대신 아래 두 파일을 남깁니다.
   - `<세션 이름>.jsonl`: 판정 엔진에 넣은 관찰(손 좌표, 동작 분류)을 프레임마다 한 줄씩 기록
   - `<세션 이름>.mp4`: 같은 세션의 영상
   - 세션 이름은 손이 처음 보인 시각입니다(`yyyyMMdd-HHmmss`, 예: `20261220-101500`).

## 2. 수행 규칙

- 한 세션에는 대본 하나만 합니다. 손이 처음 보이면 세션이 시작됩니다.
- 수행자는 표의 부위가 **확실히 닿거나, 확실히 안 닿게** 움직입니다. 애매한 부위는 표에 넣지 않았고 채점하지 않습니다.
- 대본마다 **두 번** 녹화합니다. 첫 번째는 A 묶음(기준값 맞추기), 두 번째는 B 묶음(최종 점수)입니다.
- 앱은 손목이 2초 동안 거의 움직이지 않으면 "움직임이 없어 종료합니다"로 세션을 끝냅니다. S00, S05, S07처럼 가만히 있는 대본은 표의 시간보다 일찍 끝날 수 있습니다. 그래도 끝날 때까지의 기록으로 채점합니다. 새 판정은 1초 이상 문질러야 칠하므로 2초면 잘못 칠하는지 확인하기에 충분합니다.

## 3. 대본

| id | 수행 | 반드시 칠해져야 할 부위 | 칠해지면 안 되는 부위 |
|---|---|---|---|
| S00 | 오른손만 화면에 5초, 문지르지 않음 (좌우 라벨 확인 겸용) | 없음 | 84부위 전부 |
| S01 | WHO 6단계를 단계마다 양손을 번갈아 5초씩 | 84부위 전부 | 없음 |
| S02 | 5단계(엄지)를 빼고 6단계. 엄지는 세워서 다른 손에 닿지 않게 | 양손 손바닥·손등 0, 5–20 | 양손 손바닥·손등 3–4 |
| S03 | 손바닥끼리만 15초 | 양손 손바닥 0, 5, 9, 13, 17 | 양손 손등 전부 |
| S04 | 왼손바닥으로 오른손 손등만 15초 (왼손이 카메라 쪽) | 오른손 손등 0, 5, 9, 13, 17 | 오른손 손바닥 전부, 왼손 손등 전부 |
| S05 | 손바닥을 맞대고 10초 가만히 | 없음 | 84부위 전부 |
| S06 | 한 손을 다른 손 위로 약 10cm 띄워 문지르듯 10초 | 없음 | 84부위 전부 |
| S07 | 손바닥끼리 0.3초쯤 한 번만 스치고, 손을 떼어 5초 | 없음 | 84부위 전부 |
| S08 | 손을 벌려 2초 보인 뒤, 팔을 교차해 S04와 같은 동작 15초 | S04와 같음 | S04와 같음 |
| F01–F03 | 자유롭게 씻기 | 녹화본을 보고 직접 표시 | 녹화본을 보고 직접 표시 |

부위 번호는 MediaPipe 손 관절 번호(0 손목, 1–4 엄지, 5–8 검지, 9–12 중지, 13–16 약지, 17–20 새끼)입니다. `scenarios.json`의 표기는 `<Left|Right>-<palm|back>:<목록>`이고, 목록은 `*`(21부위 전부) 또는 `0,5-20`처럼 씁니다.

좌우는 **수행자 본인의 손** 기준입니다. 좌우가 뒤바뀌어 판정되면 S00, S04, S08에서 반대 손이 칠해져 '칠해지면 안 되는 부위' 수로 드러납니다.

### F01–F03 정답 채우기

자유 세션은 녹화 후 영상을 보고, 확실히 문지른 부위는 `mustPaint`에, 확실히 안 닿은 부위는 `mustNotPaint`에 넣습니다. 애매하면 넣지 않습니다. 고친 뒤 아래 명령으로 파일이 맞는지 확인합니다.

```bash
./gradlew :coverage-engine:test --tests 'com.example.cleanchecknative.coverage.eval.RepoScenariosTest'
```

## 4. 꺼내기

```bash
mkdir -p ~/cleancheck-eval
adb pull /sdcard/Android/data/com.example.cleanchecknative.eval/files/eval ~/cleancheck-eval/
```

파일은 `~/cleancheck-eval/eval/` 아래에 생깁니다. `~/cleancheck-eval` 폴더가 없는 채로 받으면 `eval/` 없이 바로 그 안에 생기므로 먼저 만듭니다. `~/cleancheck-eval/eval/`을 `--recordings`로 씁니다.

녹화물(영상, JSONL)은 저장소에 커밋하지 않습니다. 세션 하나가 최대 약 15MB(30fps × 180초)이고 앱이 자동으로 지우지 않으므로, 꺼낸 뒤 태블릿에서 지웁니다.

```bash
adb shell rm -r /sdcard/Android/data/com.example.cleanchecknative.eval/files/eval/*
```

## 5. 좌우 라벨 확인 (처음 한 번)

S00(오른손만)을 녹화한 뒤 라벨을 셉니다.

```bash
grep -o '"handedness":"[A-Za-z]*"' ~/cleancheck-eval/eval/<S00 세션 이름>.jsonl | sort | uniq -c
```

- `Right`가 대부분이면 그대로 둡니다.
- `Left`가 대부분이면 `CoverageConfig.swapHandednessLabel`의 기본값을 `true`로 바꾸고 다시 확인합니다.
- 결과를 설계 문서 5.2에 한 줄로 적습니다.

## 6. sessions.csv

녹화 폴더(`--recordings`)에 `sessions.csv`를 만들어 세션마다 대본과 묶음을 적습니다. 첫 줄은 반드시 아래 머리글입니다.

```csv
session_id,scenario_id,set
20261220-101500,S00,A
20261220-101720,S00,B
```

## 7. 채점

A 묶음으로 기준값을 맞춥니다. 'v2 금지 칠함'을 먼저 줄이고, 그다음 'v2 누락'을 줄입니다(설계 5.7). `CoverageConfig` 기본값을 바꿀 때마다 바꾼 값과 이유를 [`results.md`](results.md)에 적습니다.

```bash
./gradlew :coverage-engine:run --args="--recordings $HOME/cleancheck-eval/eval --scenarios $PWD/docs/eval/scenarios.json --set A"
```

기준값을 다 맞춘 뒤 B 묶음은 **한 번만** 돌리고, 출력된 표를 그대로 `results.md`에 붙입니다. B 결과를 보고 기준값을 다시 바꾸면 B 점수는 더 이상 공정한 점수가 아닙니다.

```bash
./gradlew :coverage-engine:run --args="--recordings $HOME/cleancheck-eval/eval --scenarios $PWD/docs/eval/scenarios.json --set B"
```

`sessions.csv`에 적었지만 `.jsonl`이 없는 세션은 경고를 내고 건너뜁니다. 합계 줄의 세션 수는 실제로 채점한 수입니다.

표의 마지막 열 '동작 분류 유효'는 두 손이 보인 프레임 중 동작 분류(WHO 단계) 결과를 쓸 수 있었던 비율입니다. S01처럼 단계를 따라 하는 대본에서 이 값이 아주 낮으면, 동작 분류가 너무 느리거나 손 인식과 시각이 어긋난 것입니다. 이때 새 판정은 단계 표 대신 위/아래 손 규칙으로만 칠합니다.
