plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.eudero.maplib"
    compileSdk = 36
    defaultConfig { minSdk = 28 }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    api("org.osmdroid:osmdroid-android:6.1.18")
    api("com.kakao.maps.open:android:2.15.2")   // 카카오맵 배경 (앱 키는 local.properties)
    api("org.maplibre.gl:android-sdk:11.5.2")   // 벡터 지도 배경(확대해도 선명). 지도 데이터: OpenFreeMap (키 불필요)
}
