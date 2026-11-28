# 뛰고보자 — Claude Code 작업 안내

안드로이드(Kotlin) 러닝 앱. 구조·결정사항·배포는 `docs/HANDOFF.md` 참고. 비밀번호·키는 문서/코드/git에 쓰지 않는다 (`local.properties`는 커밋 금지).

## 같이 디버깅하는 방법 (맥북 에뮬레이터)
유민이 할 일은 한 가지: 터미널에서 `./scripts/dev.sh` 실행 → 에뮬레이터 창이 뜨고 앱이 켜진다. 그 뒤 화면을 같이 보며 요청하면 된다.

AI가 쓰는 명령 (모두 프로젝트 루트에서):
| 하고 싶은 것 | 명령 |
|---|---|
| 빌드+설치+실행 | `./scripts/dev.sh` (`--fresh` 초기화, `--nobuild` 재실행만) |
| 화면 보기 | `./scripts/shot.sh` 후 `.screens/latest.png` 를 Read 로 읽기 |
| 오류 로그 | `./scripts/log.sh` (전체는 `./scripts/log.sh all`) |
| 위치 바꾸기 | `./scripts/geo.sh 35.1587 129.1604` (러닝 기록 시험은 여러 번 호출) |
| 터치/입력 | `source scripts/env.sh; $ADB shell input tap X Y`, `input swipe`, `input text`, `input keyevent KEYCODE_BACK` |
| 길게 누르기(핑 휠) | `./scripts/hold.sh 540 900 3000 &` 하고 1.5초 뒤 `./scripts/shot.sh` |
| 알림창 | `$ADB shell cmd statusbar expand-notifications` |

- 화면 좌표는 캡처 이미지(1080x2400) 기준 그대로 사용.
- 수정 → `./scripts/dev.sh` → `shot.sh` → 확인을 반복. 크래시는 `log.sh`로 먼저 본다.
- 에뮬레이터는 `~/.android/avd/test34` (arm64, API 34, 삼성 아님). Now Bar 같은 삼성/안드로이드 16 기능은 못 본다.
- 앱 코드는 `app/`, 지도 모듈은 `map-lib/`, 팀 모듈은 `external/dongnam`(서브모듈, **수정 금지**).

## 배포 (유민이 시킬 때만)
`./gradlew :app:assembleRelease` → `docs/HANDOFF.md` 의 "빌드 / 배포 방법" 순서대로 맥미니에 업로드. 서버 설정(Caddy 등)은 백업 후 유민 허락을 받고 변경.

## 규칙
기능 단위로 브랜치(`feature/*`)를 나누고 자주 커밋. 앱 문구는 개발 용어 없이 소비자용 쉬운 말. 팀 버그수정 목록은 앱 안에 쓰지 않는다.
