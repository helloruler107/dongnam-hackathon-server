# 뛰고보자 핸드오프 로그 (다른 AI가 이어받기용)

마지막 갱신: 2026-11-27 (v1.5.2 배포됨). **비밀번호·키는 이 문서에 적지 않는다.**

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

## 현재 상태 (v1.4)
- 지도 탭 = 하나의 지도(팀 웹 지도 WebView는 제거). 위쪽 "전체 공개 / 친구 공개" 선택. 부울경 범위 밖으로는 못 넘김(타일을 자르진 않음).
- 부울경 달리기 길 25개 표시: 해운대 9개(팀 API, 상세 정보·길찾기 지원) + 나머지 16개(`assets/regional_routes.json`, 손으로 정리한 대략 좌표, 소개 문구만). 겹침은 형광 연두 변주색으로 구분.
- 길을 누르면 이름·소개·거리 카드만. **"이 길로 가기"**(해운대만)를 누르면 그때 오르막·신호등·횡단보도 계산 + 레이어 켜기 + 내 위치에서 가장 가까운 합류길로 진입 + 방향 A/B(`data/GuidePlan.kt`) + 아래 안내창(선형 경사 그래프, 날씨 화살표·06~24시 직접 지정·과거형·볼드·타자 효과, 달리기 시작).
- 날씨는 하드코딩(`data/Weather.kt`). 실제 예보/공기 정보로 바꿀 자리는 이 파일.
- **시험 달리기**: 길 안내 중 알림창을 내리면 "시험" 버튼. 누르면 안내 경로를 따라 자동으로 달리고 기록이 저장됨 (앱 화면엔 버튼 없음, 시연용). `run/GuideNotifier.kt`, `RunService.SIM`.
- 기록: 목록(경로 PNG 아이콘+날짜·km·시간) → 상세(찍은 사진, 사진 추가, 오운완 글자·자르기 1:1/4:5/원본, 공유).
- 샘플: 사람 10명(나 1·친구 4·다른 사람 5) + 사고 사진 5장 + 글 27개 = `assets/samples/` (임시 그림. `person_1~10.png`, `accident_1~5.jpg` 같은 이름으로 덮어쓰기). 재생성: `python3 tools/build_samples.py`.
- 핀 색: 나=흰색, 경고=빨강, 친구·다른 사람=연두. 글래스(반투명+테두리) 스타일 통일 (`ui/Glass.kt`). 팝업은 Android 12+에서 뒤 화면 블러, 구형은 반투명만. 일반 패널은 진짜 뒷배경 블러가 아니라 반투명 유리 표현.
- **버블 서버 연결됨(v1.4.1)**: 맥미니 `~/bubble-server`(127.0.0.1:5301, sqlite) ← Caddy `/bubble/*` (유민 허락 후 추가, 백업 `~/mixy-backups/bubble/Caddyfile.before`). 읽기 `GET /bubble/api/posts?area=haeundae`, 쓰기 `POST`(헤더 X-Client-Key, 키는 로컬 `local.properties`의 BUBBLE_KEY와 서버 `client.key`). 공개 범위(visibility) 칼럼 포함. 서버 프로세스는 nohup이라 재부팅하면 꺼짐(`BUBBLE_DIR=~/bubble-server nohup python3 bubble_server.py &`).
- **삼성 Now Bar/안드로이드 16 실시간 알림은 뺐음**(유민 지시). 알림은 일반 진행 알림(경과·거리·페이스·종료·시험 버튼).
- **지도 타일 법적 정리**: OSM 표준 타일 + 지도 화면 왼쪽 아래 "© OpenStreetMap" 표기(누르면 저작권 페이지) + 안내 화면에 ODbL 표기 + 앱 식별 User-Agent + 동시 다운로드 2개·캐시 사용. CARTO 등 키가 필요한 타일은 쓰지 않음. OSM 공개 타일 서버는 소규모용이라 **대규모/상업 출시 전엔 자체 타일 서버나 유료 타일 제공처로 교체**해야 함.
- 경사 그래프: SRTM 30m 고도. 일부 코스는 겹치는 선을 걸러내서 실제보다 짧음.

## v1.4.2 변경 (요약)
- 앱 아이콘/로딩/안내 화면: 새 CC 트랙 로고(`res/drawable-nodpi/logo_cc.png`, `ic_launcher_bg.png`, `splash_logo.png`), 앱 메인 연두색 #B9FA03(로고 색과 통일).
- 글래스 UI 아이콘 29개: `res/drawable-nodpi/ic_g_*.png`(탭, 위치 찾기, 핑 휠, 닫기 등 적용 / 나머지는 필요할 때 사용 가능).
- 샘플: 사람 10명·사고 사진 5장(AI 생성, `assets/samples/`), 코스 사진 7곳(`assets/courses/<코스코드>.jpg`), 해운대 코스 카드엔 그 길 글의 사진 최대 3장. 안내 화면에 "AI로 생성한 가상 이미지" 표기.
- 길: 부울경 46개(해운대 9 상세 + 그 외 37 하드코딩). 해운대 밖은 "이 길로 가기" 대신 "아직 준비 중인 지역이에요" 안내(데이터 불러오지 않음). 길 설명은 조미료 한 줄.
- 이 길로 가기: 다른 길 숨김, 가는 경로 위로 흰색 얇은 화살표가 흐름, 안내 창은 끌어올리는 시트(처음엔 날짜·시간까지), 달리기 버튼 고정, 경사 그래프는 단색·실제 비율.
- 달리기 설정(방향 옆 버튼): 목표 설정(거리/시간/완주 중 하나 + 다이얼) + 페이스 설정(다이얼). 완주는 종점 30m 안에서 자동 종료 + "완주했어요!".
- 달리기 시작하면 내비게이션 모드(내 위치 아래쪽, 진행 방향이 위, 다음 안내 문구, 안내 창은 내려가고 버튼만 남음). 종료하면 원래 지도로.
- 상태바 뒤까지 꽉 채운 화면(edge-to-edge), 오운완 카드(코스 사진+지역·오운완·코스 이름+내 경로 카드), 날씨 칩/새로고침/친구/공개 범위 선택 삭제(모든 글 전체 공개), 샘플 글은 SNS 말투.

## v1.4.3 변경 (요약)
- 지도 배경을 **벡터 타일(MapLibre + OpenFreeMap)** 로 교체 → 확대해도 선명. 스타일은 OpenFreeMap positron을 어둡게 바꾼 `assets/style_dark.json`(`tools/build_dark_style.py`로 재생성). 키 불필요, 상업 이용 가능(출처 표기 필수: © OpenFreeMap © OpenMapTiles © OpenStreetMap, 지도 왼쪽 아래에 표시). osmdroid는 겹쳐 그리는 레이어와 제스처만 담당하고 매 프레임 카메라를 벡터 지도에 맞춘다(DB·길·핀 레이어는 그대로). 상업 출시 시: OpenFreeMap 공개 서버는 무료지만 보증 없음 → 트래픽이 크면 후원/자체 호스팅(Protomaps/PMTiles) 검토.
- 화살표는 가는 방향으로 흘러가고(검정, 선보다 얇게), 레이어 순서는 화살표 > 신호등·횡단보도(길 위의 것만, 작게) > 길. 합류길까지는 흰색, 남은 코스는 연두색.
- GPS 안정화(`map-lib/LocationFilter.kt`, `SmoothLocationProvider.kt`): 정확도 35m 초과 버림, 순간 속도 11m/s 초과 점프 무시(연속 4번이면 새 위치로 인정), 칼만 필터로 부드럽게, 안내 경로가 있으면 22m 안에서 길 위로 살짝 붙임, GPS가 살아 있으면 네트워크 위치 무시. 에뮬레이터에서 5km 점프 점을 넣어 무시되는 것 확인.
- 자물쇠 버튼(시점 고정): 잠금=내 위치를 따라가고 가는 방향이 위, 열림=지도를 자유롭게 움직이고 그대로 유지. 내비게이션 중 내 위치에 앞을 가리키는 화살촉.
- 달리기 끝(종료 버튼·목표 달성·완주)이면 소리·진동 알림 + 결과 팝업(거리·시간·평균 페이스·오르막·날짜·경로 그림). 기록과 경로 PNG는 맥미니(`/bubble/api/runs`, 서버 `bubbles.db`의 `runs` 표, 이미지 `~/bubble-server/runimg/`)에 올림. 실패하면 앱이 다음에 다시 올림. 연결부는 `data/Backend.kt`(`uploadRun`).
- 구조 원칙(유민 계획): 바로 필요한 것(지도·길·날씨)은 API/하드코딩/클라우드플레어, 저장·느린 것(기록·글·사진)은 DB. 지금은 원래 방식 그대로 + 기록만 맥미니에 저장.

## v1.4.4 변경 (요약)
- 내 위치 핀: 흰색 글래스 물방울 + 프로필 안에 "나" 글자(`ui/Avatar.kt`가 실루엣 위에 그림).
- 내가 쓴 글은 작은 흰 점으로만 표시, 줌 16 미만(축소)에서는 안 보임.
- 꾹 눌러 글·사진·신고 쓰기는 내 위치 30m 이내만(달리는 중이면 최근 기록 위치 기준 → 시험 달리기 포함). 멀면 "내 주변 30m 안에서만 쓸 수 있어요".
- 글쓰기 화면에 "운동과 관련 없는 글은 알림 없이 삭제될 수 있어요." 안내.
- 신고하기는 화면·흐름만: 누르면 "신고가 접수됐어요" 안내만 보이고 서버 전송 없음(샘플 사고 글은 지도에 그대로).

## v1.5.2 변경 (요약)
- 확대(+)·축소(−) 버튼 추가(오른쪽 가운데). 시작 배율을 한 단계 넓힘(카카오 14단계, 가로 약 1.6km).

## v1.5.1 변경 (요약)
- 카카오 기준으로 구조 정리: osmdroid(숨은 지도 층) 완전 제거. 위치는 자체 제공자(SmoothLocationProvider, GPS 위주+필터), 좌표는 자체 GeoPoint, 지도 터치는 카카오가 직접 받음. 길·핀·내 위치·선은 카카오 지도 안 요소(RouteLine/Label). 옛 도로/흐름/겹침 오버레이 클래스 삭제, CourseOverlay·PinOverlay·LayerOverlay는 표시 상태 데이터만 담음.

## v1.5.0 변경 (요약)
- 지도 카메라를 카카오 하나로 통일(예전 osmdroid 카메라 동기화 제거) → 지도 클릭 시 튀는 현상 원인 제거.
- 시작: 로딩 중 내 위치(마지막 위치 포함)를 받아 지도를 먼저 맞추고(반경 약 400m, 카카오 15단계) 화면을 보여줌. 못 잡으면 4초 뒤 기본 위치, 위치가 잡히면 부드럽게 이동. 내 위치 버튼은 바로 이동하고 위치를 모르면 찾는 대로 이동.
- 길 선 굵게(9), 터치 인식 24dp(가장 가까운 길 선택). 지도 위 반투명 검정 덮개(카카오 지도 안 면, 길·핀·글자는 그 위). 끄려면 `-PmapDim=0` 으로 빌드.
- 흐르는 화살표: 카카오 선 무늬(패턴) 프레임을 80ms마다 바꿔 흐르게 함. 무늬는 그림의 아래쪽이 진행 방향으로 보이는 것으로 추정해 V 쐐기로 그림(폰에서 방향 확인 필요).
- 카카오 선은 기본 레이어에서만 보임(별도 레이어는 안 그려짐) → zOrder로 겹침 처리.

## v1.4.9 변경 (요약)
- 카카오 밝은 지도 유지(공식 다크 스타일 없음). 밝은 배경에서 잘 보이도록 연두 선 두께·어두운 외곽선 강화, 안내선·경사 선도 굵게.

## v1.4.8 변경 (요약)
- 지도는 카카오맵만 사용(기존 MapLibre/OpenFreeMap 제거; 이전 방식은 v1.4.7 이전 커밋에 있음). 키는 local.properties의 KAKAO_APP_KEY(소스에 넣지 않음).
- 길(코스·경사·안내선·기록선)·핀·내 위치를 카카오 지도 "안" 요소(RouteLine/Label)로 그림 → 지도와 항상 함께 움직임. 흐르는 화살표는 선 위 화살표 패턴(고정)으로 대체.
- 손가락 제스처는 카카오 지도가 직접 받음. 코드로 움직일 때(내 위치, 길 전체 보기)는 osmdroid 카메라 모델(투명)을 카카오에 전달.
- 알려진 한계: 카카오는 확대가 정수 단계라 코드 확대는 단계 이동. 에뮬레이터에서는 카카오 타일·선이 안 그려져 폰에서만 확인 가능.

## v1.4.7 변경 (요약)
- 카카오맵 시험판(`-PmapBackend=kakao`, 키는 local.properties KAKAO_APP_KEY): 제스처는 카카오 지도가 직접 받고 길·핀 층이 매 프레임 카카오 카메라를 읽어 따라감. 코드로 움직일 때는 층→카카오. 기본 빌드는 기존 지도(MapLibre).

## v1.4.6 변경 (요약)
- 횡단보도는 점 없이 길 위 개수만 표시, 신호등은 받지도 보여주지도 않음. 길을 누르면 그 길만 보이고 닫기(X)로 복귀. 조각난 길은 한 줄로 이어 그림. 내 핀은 'me'+프로필 사진.

## v1.4.5 변경 (요약)
- 샘플 사진을 새 30장으로 교체: 프로필 10장 → 사람 아바타(`assets/samples/person_1~10.png`), 오운완 20장 → 샘플 글 사진(`photo_11~30.jpg`, 글 문구도 사진에 맞춘 SNS 말투), 코스와 장소가 맞는 17곳은 코스 사진(`assets/courses/<코스코드>.jpg`, 해운대는 해변 산책로·송정). 해운대 코스 카드엔 그 길 사진 3장. 사고 사진 5장은 이전 것 유지(이번 zip엔 없음).
- **서버로 올리는 동작은 전부 로컬 처리로 변경**: `Backend.current = LocalBackend`(data/Backend.kt). 글·사진·달리기 기록·경로 PNG는 앱 안에만 남고(내 정보 "내가 쓴 버블", 기록 탭, 지도에 보임) 맥미니로 업로드하지 않음. 서버 저장으로 되돌리려면 `Backend.current = MacMiniBackend` 한 줄(서버 `bubble-server`는 그대로 떠 있음).
- 앱 화면 문구에서 저장 위치/개발 느낌(서버, 저장 등) 표현 제거.

## 남은 할 일 / 알려진 한계
- 실기기 검증 부족(에뮬레이터만).
- 팀 웹 지도의 버그수정은 웹 배포가 되어야 반영됨(앱 쪽 수정 불가).
- 구글 로그인 없음(Guest만). 개인정보 처리방침 초안만.
- OSM 타일 상업 이용 조건 확인 필요. 날씨 API(Open-Meteo) 비상업 조건.
