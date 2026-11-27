package com.eudero.gano.data

/** 코스 이름·한 줄 소개·배지. 부산 느낌으로 지은 이름. 코스가 늘면 여기에 추가. */
object CourseInfo {
    class Info(val name: String, val tagline: String, val badge: String)
    private val table = mapOf(
        "HD-BEACHPROM" to Info("파도결 산책길", "해운대 바다를 옆에 두고 걷는 1km", "🌊"),
        "HD-BEACHPROM-EXT" to Info("미포 노을길", "철길 옆 미포까지, 해 질 녘이 제일 좋아요", "🌅"),
        "HD-BEACHROAD" to Info("네온 해변로", "밤에도 환한 해변로 러닝. 신호등이 많아요", "🌃"),
        "HD-DALMAJI" to Info("달맞이 고갯길", "오르막 하나 넘으면 바다가 활짝 열려요", "⛰"),
        "HD-DONGBAEK" to Info("동백섬 한 바퀴", "누리마루를 보며 도는 1.6km 순환 코스", "🌺"),
        "HD-GALMAET" to Info("갈맷길 해운대", "갈매기 따라 부산을 걷는 대표 길", "🕊"),
        "HD-MOONTAN" to Info("문탠로드", "달빛 아래 숲길, 달맞이 언덕 위 산책", "🌙"),
        "HD-SONGJEONG" to Info("송정 파도길", "서퍼들 곁을 달리는 송정 해안", "🏄"),
        "HD-SUYEONG" to Info("수영강 바람길", "강바람 맞으며 평평하게 달리는 긴 코스", "🌬"),
    )
    fun of(code: String, fallbackName: String) = table[code] ?: Info(fallbackName.substringBefore("(").trim(), "부산에서 달리기 좋은 길", "🏃")
}
