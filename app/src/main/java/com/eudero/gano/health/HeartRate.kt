package com.eudero.gano.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import kotlin.math.sin

/**
 * 심박수: Health Connect(삼성 헬스가 여기로 동기화)의 최근 10분 내 최신 값.
 * 권한/데이터가 없으면 목업 값으로 대체(시연용). 폰만으로는 실시간 스트리밍 불가(워치 필요).
 */
object HeartRate {
    val permission = HealthPermission.getReadPermission(HeartRateRecord::class)

    fun status(c: Context) = HealthConnectClient.getSdkStatus(c)

    suspend fun latest(c: Context): Pair<Int, String> {
        try {
            if (status(c) == HealthConnectClient.SDK_AVAILABLE) {
                val client = HealthConnectClient.getOrCreate(c)
                if (permission in client.permissionController.getGrantedPermissions()) {
                    val now = Instant.now()
                    val resp = client.readRecords(
                        ReadRecordsRequest(HeartRateRecord::class, TimeRangeFilter.between(now.minusSeconds(600), now), pageSize = 20)
                    )
                    val s = resp.records.flatMap { it.samples }.maxByOrNull { it.time }
                    if (s != null) return s.beatsPerMinute.toInt() to "Health Connect"
                }
            }
        } catch (_: Throwable) { }
        val t = System.currentTimeMillis() / 1000.0
        return (125 + 25 * sin(t / 40.0) + (0..4).random()).toInt() to "목업"
    }
}
