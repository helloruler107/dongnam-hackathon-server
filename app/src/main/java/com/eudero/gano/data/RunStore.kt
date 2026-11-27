package com.eudero.gano.data

import android.content.Context
import com.eudero.gano.run.RunState
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SavedRun(val id: Long, val startMs: Long, val durationSec: Long, val distanceM: Double, val avgHr: Int, val pts: List<RunState.Pt>, val title: String = "", val photos: List<String> = emptyList(), val ascentM: Int = 0, val synced: Boolean = false)

/** 로컬 저장(JSON 파일). 나중에 서버 동기화는 이 인터페이스만 바꾸면 된다. */
object RunStore {
    private fun dir(c: Context) = File(c.filesDir, "runs").also { it.mkdirs() }

    fun save(c: Context, r: SavedRun) {
        val o = JSONObject().put("id", r.id).put("startMs", r.startMs).put("durationSec", r.durationSec)
            .put("distanceM", r.distanceM).put("avgHr", r.avgHr).put("title", r.title).put("photos", JSONArray(r.photos)).put("ascentM", r.ascentM).put("synced", r.synced)
        val a = JSONArray()
        r.pts.forEach { a.put(JSONArray().put(it.lat).put(it.lon).put(it.t)) }
        o.put("pts", a)
        File(dir(c), "${r.id}.json").writeText(o.toString())
    }

    fun get(c: Context, id: Long): SavedRun? = list(c).firstOrNull { it.id == id }
    fun addPhoto(c: Context, id: Long, path: String) { get(c, id)?.let { save(c, it.copy(photos = it.photos + path)) } }

    fun list(c: Context): List<SavedRun> = dir(c).listFiles()?.mapNotNull { f ->
        runCatching {
            val o = JSONObject(f.readText()); val a = o.getJSONArray("pts")
            SavedRun(o.getLong("id"), o.getLong("startMs"), o.getLong("durationSec"), o.getDouble("distanceM"), o.optInt("avgHr"),
                (0 until a.length()).map { i -> a.getJSONArray(i).let { p -> RunState.Pt(p.getDouble(0), p.getDouble(1), p.getLong(2)) } },
                o.optString("title"), o.optJSONArray("photos")?.let { pa -> (0 until pa.length()).map { pa.getString(it) } } ?: emptyList(), o.optInt("ascentM"), o.optBoolean("synced"))
        }.getOrNull()
    }?.sortedByDescending { it.startMs } ?: emptyList()
}
