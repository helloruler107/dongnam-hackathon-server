package com.eudero.gano.data

import android.content.Context
import org.json.JSONObject

/** 코스별 고도 프로파일 (assets/profiles.json): [거리 m, 고도 m] 목록. */
object Profiles {
    private var json: JSONObject? = null
    fun get(c: Context, code: String): List<Pair<Int, Float>> {
        val j = json ?: JSONObject(c.assets.open("profiles.json").bufferedReader().use { it.readText() }).also { json = it }
        val a = j.optJSONObject(code)?.optJSONArray("pts") ?: return emptyList()
        return (0 until a.length()).map { val p = a.getJSONArray(it); p.getInt(0) to p.getDouble(1).toFloat() }
    }
}
