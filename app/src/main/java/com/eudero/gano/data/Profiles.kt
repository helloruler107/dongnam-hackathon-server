package com.eudero.gano.data

import android.content.Context
import org.json.JSONObject

/** 코스 한 점: 시작부터 거리(m), 고도(m), 위치. (assets/profiles.json = 코스를 40m 간격으로 이은 순서 있는 선) */
class PP(val d: Int, val e: Float, val lat: Double, val lon: Double)

object Profiles {
    private var json: JSONObject? = null
    fun get(c: Context, code: String): List<PP> {
        val j = json ?: JSONObject(c.assets.open("profiles.json").bufferedReader().use { it.readText() }).also { json = it }
        val a = j.optJSONObject(code)?.optJSONArray("pts") ?: return emptyList()
        return (0 until a.length()).map { val p = a.getJSONArray(it); PP(p.getInt(0), p.getDouble(1).toFloat(), p.optDouble(2, 0.0), p.optDouble(3, 0.0)) }
    }
}
