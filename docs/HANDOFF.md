# 뛰고보자 핸드오프 로그 (다른 AI가 이어받기용)

마지막 갱신: 2026-11-27 (v1.3 배포됨). **비밀번호·키는 이 문서에 적지 않는다.**

## 서비스 한 줄
부울경(지금은 해운대구만) 러닝 앱 "뛰고보자". 안드로이드 네이티브(Kotlin). 날씨·경사·신호등을 보고 안전하게 달리게 돕고, 길 위에 글·사진 버블을 남기는 SNS.

## 위치 (고정 링크 포함)
| 무엇 | 어디 |
|---|---|
| 앱 소스 (맥북) | `~/Documents/Factory/eudero-gano-app` (로컬 git, 브랜치 main + feature/*) |
| 팀 저장소(서브모듈) | `external/dongnam` = https://github.com/masim991/dongnam-hackathon-server (android/health-connect 모듈, 웹 지도 문서) |
| 다운로드 목록 | https://yumin-server.duckdns.org/files/ (파일 옆 QR 팝업) |
| 최신 APK 고정 링크 | https://yumin-server.duckdns.org/files/eudero-gano.apk |
| 버전별 APK | https://yumin-server.duckdns.org/files/app/뛰고보자-1.x.apk |
| 업데이트 정보 | https://yumin-server.duckdns.org/files/version.json |
| 데이터(도로·글 샘플·이미지) | 서버 `~/hackathon-files/data/` → /files/data/ |
| 이 문서 | 서버 `~/hackathon-files/HANDOFF-뛰고보자.md` (맥북 `docs/HANDOFF.md`) |
| 서버(맥미니) 접속 | yumin-server.duckdns.org, SSH 포트 2223, 사용자 yumin (비밀번호는 유민에게 물어볼 것. 임시 서버, 해커톤 후 폐쇄) |
| Caddy 설정 | 서버 `/opt/homebrew/etc/Caddyfile` (키오스크 사이트 공용! 수정 전 백업, validate 후 reload). 백업 `~/mixy-backups/` |
| QR 목록 템플릿 | 서버 `~/hackathon-files-tpl/browse.html` (Caddy browse 템플릿, CSP nonce 필요) |

## 구조 (모듈)
- `app` : 화면(지도/기록/내 정보), 러닝 서비스, 위젯, 업데이트 확인, 데이터 연결부
- `map-lib` : 독립 지도 모듈 (osmdroid). EudMapView + 코스/도로/핀/레이어 오버레이 + 원형 핑 휠
- `health-connect` : 팀 모듈(서브모듈). 삼성헬스(Health Connect) 읽기 전용
- `tools/` : 데이터 생성 스크립트 (build_data.py = 해운대 도로/샘플, build_profiles.py = 코스 고도 프로파일)
- `server/bubble_server.py` : 버블(글·사진·위치) 저장 서버 (맥미니, sqlite)
- 지도 탭 = "러닝 지도"(앱에서 만든 네이티브, 기본) + "팀 지도"(팀 웹 `/map/` WebView). 팀 지도는 **건드리지 말 것**, 서브모듈 갱신(`git submodule update --remote`)으로만 반영.

## 빌드 / 배포 방법
```
export JAVA_HOME=/opt/homebrew/opt/openjdk@17 PATH=$JAVA_HOME/bin:$PATH ANDROID_HOME=$HOME/Library/Android/sdk
cd ~/Documents/Factory/eudero-gano-app && ./gradlew :app:assembleRelease     # Gradle 8.14.3, AGP 8.11, Kotlin 2.1.20, SDK 36
```
- APK: `app/build/outputs/apk/release/app-release.apk` (디버그 키 서명. 키 바뀌면 업데이트 설치 불가)
- 업로드: `scp -P 2223 파일 yumin@yumin-server.duckdns.org:hackathon-files/app/뛰고보자-<버전>.apk` → 서버에서 같은 파일을 `~/hackathon-files/eudero-gano.apk`로 복사 → `version.json` 갱신 (`versionCode`는 build.gradle.kts와 같게, apkUrl은 퍼센트 인코딩된 app 폴더 주소)
- 에뮬레이터 시험: `./scripts/dev.sh` 한 줄(창 띄우기+빌드+설치+실행), `./scripts/shot.sh` 화면 캡처(.screens/latest.png), `./scripts/log.sh` 로그, `./scripts/geo.sh` 위치. 자세한 건 `CLAUDE.md`. AVD: `~/.android/avd/test34`
- 비밀키: 버블 업로드 키는 맥북 `local.properties`의 `BUBBLE_KEY`(커밋 금지)와 서버 `~/bubble-server/client.key`에 같은 값

## 결정사항
- 이름 "뛰고보자" (패키지명은 com.eudero.gano 유지 → 업데이트 이어짐). 1.0 = 옛 "으데로가노".
- 디자인: 다크 + 형광 연두(#B6FF1A), 네모 격자(트랙 느낌) 배경, 폰트 SUITE.
- 데이터 흐름: 로컬 먼저 → 새로고침 때 서버. 서버에서 받은 정보는 3시간 지나면 캐시 삭제.
- 버블 저장: 맥미니 DB(sqlite)에 HTTP API. 앱은 `BubbleBackend` 인터페이스만 알아서 나중에 DB를 바꿀 수 있음.
- 날씨 안내는 하드코딩(`data/Weather.kt`), 나중에 실제 예보로 교체.
- 경사 그래프는 SRTM 30m 고도(assets/profiles.json). 오차 큼.
- 팀 버그수정 목록은 앱 안(문구·업데이트 안내)에 쓰지 말 것 (유민 지시).

## 라이선스 (대회 규정 표기)
- 글꼴 SUITE © 2023 SUNN (http://sun.fo/suite), SIL OFL 1.1. 파일 수정 없이 사용(`res/font/suite.ttf`), LICENSE는 `assets/licenses/SUITE-OFL.txt`, 앱 안 "안내 · 지도 출처 · 오픈소스 라이선스"에 표기.
- 지도 © OpenStreetMap 기여자, 날씨 Open-Meteo, CARTO 타일은 쓰지 않음(API 키 필요해서 OSM 타일을 어둡게 필터).

## 현재 상태 (v1.3)
- 배포됨: 모든 코스 한꺼번에 표시, 코스 누르면 확대 + 경사/신호·횡단 레이어, 길 안내창(일자 경사 그래프 + 날씨 5일), 원형 핑 휠(글쓰기/사진/신고), 하단 러닝 패널(거리/시간 목표·구간·알림), 기록(경로 PNG 아이콘), 프로필 1개, SUITE 폰트, 전환 애니메이션, 격자(트랙) 배경.
- **미완: 버블 서버 Caddy 경로.** 서버(맥미니 `~/bubble-server`, 127.0.0.1:5301)는 실행 중이고 시드 데이터도 있음. 하지만 Caddy에 `/bubble/*` → 127.0.0.1:5301 경로를 아직 못 넣음(유민 허락 대기). 그 전까지 앱은 글을 폰에 저장해두고 서버가 열리면 자동 업로드. 서버 프로세스는 nohup이라 재부팅하면 꺼짐(`BUBBLE_DIR=~/bubble-server nohup python3 bubble_server.py &`).
- 경사 그래프: 일부 코스는 겹치는 선을 걸러내서 실제 코스 길이보다 짧게 그려짐(assets/profiles.json, tools/build_profiles.py 재실행으로 개선 가능).

## 남은 할 일 / 알려진 한계
- 실기기 검증 부족(에뮬레이터만). 삼성 Now Bar/실시간 알림은 안드로이드 16 기기 필요.
- 팀 웹 지도의 버그수정은 웹 배포가 되어야 반영됨(앱 쪽 수정 불가).
- 구글 로그인 없음(Guest만). 개인정보 처리방침 초안만.
- OSM 타일 상업 이용 조건 확인 필요. 날씨 API(Open-Meteo) 비상업 조건.
