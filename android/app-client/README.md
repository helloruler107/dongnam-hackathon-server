# 뛰고보자 Android

이 폴더에는 Android 앱과 카카오 지도 표시 모듈이 들어 있습니다. Health Connect는 상위 Android 폴더의 `health-connect` 모듈을 연결합니다.

JDK 17과 Android SDK 36을 설치한 뒤 이 폴더에서 빌드합니다.

```sh
./gradlew :app:assembleDebug
```

지도와 버블 서버를 사용하는 빌드에는 각 환경에서 발급한 `KAKAO_APP_KEY`와 `BUBBLE_KEY`를 `local.properties`에 입력합니다. 이 파일은 Git에 포함하지 않습니다.

[APK 다운로드와 버전별 패치 내역](https://yumin-server.duckdns.org/files/)
