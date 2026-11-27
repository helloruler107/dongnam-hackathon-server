package com.eudero.gano.data

import android.content.Context
import android.util.JsonReader
import com.eudero.maplib.*
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.hypot

/** 추천 산책길 9개 + 경사/신호등/횡단보도(해운대) + 오늘의 러닝 점수. 전부 불러온 뒤에 한꺼번에 보여준다. */
object CourseRepo {
    private const val API = "https://dongnam-hackathon.magabus.workers.dev"
    @Volatile var courses: List<Course> = emptyList()
    @Volatile var regional: List<Course> = emptyList()
    val all: List<Course> get() = courses + regional
    @Volatile var segs: List<Seg> = emptyList()
    @Volatile var dots: List<Dot> = emptyList()
    @Volatile var weatherScore = -1
    @Volatile var weatherLabel = ""

    private fun dir(c: Context) = File(c.filesDir, "cache/team").apply { mkdirs() }

    private fun fetch(url: String, to: File, force: Boolean): String? {
        if (!force && to.exists()) return to.readText()
        return try {
            val con = URL(url).openConnection() as HttpURLConnection
            con.connectTimeout = 8000; con.readTimeout = 25000; con.setRequestProperty("User-Agent", "ddwigobo/1.3")
            val t = con.inputStream.bufferedReader().use { it.readText() }; to.writeText(t); t
        } catch (e: Exception) { if (to.exists()) to.readText() else null }
    }

    /** @param step 끝난 단계 수 콜백 (최대 total). 백그라운드 스레드에서 호출. */
    fun loadAll(c: Context, force: Boolean, total: Int, step: (Int) -> Unit): Boolean {
        val done = AtomicInteger(0); val ok = AtomicInteger(0)
        fun fin(good: Boolean) { if (good) ok.incrementAndGet(); step(done.incrementAndGet()) }
        val ts = listOf(
            thread { fin(runCatching { Repo.refreshOrLoad(c, force) }.getOrDefault(false)) },
            thread {
                fin(runCatching {
                    val list = fetch("$API/api/courses", File(dir(c), "courses.json"), force) ?: error("no courses")
                    val arr = JSONObject(list).getJSONArray("courses")
                    val out = arrayOfNulls<Course>(arr.length())
                    val th = (0 until arr.length()).map { i -> thread {
                        runCatching {
                        val o = arr.getJSONObject(i); val code = o.getString("code")
                        val g = fetch("$API/api/courses/$code/geojson", File(dir(c), "course_$code.json"), force) ?: return@runCatching
                        val info = CourseInfo.of(code, o.getString("name"))
                        val lines = parseLines(g)
                        if (lines.isNotEmpty()) out[i] = Course(code, info.name, info.tagline, info.badge, o.optInt("length_m"), lines, "부산", true)
                        }
                    } }
                    th.forEach { it.join() }
                    courses = out.filterNotNull(); courses.isNotEmpty()
                }.getOrDefault(false))
            },
            thread {
                fin(runCatching {
                    val t = fetch("$API/data/haeundae/trail-context.json", File(dir(c), "context.json"), force) ?: error("no ctx")
                    parseContext(t); true
                }.getOrDefault(false))
            },
            thread {
                fin(runCatching {
                    val t = URL("$API/api/weather").openConnection().apply { connectTimeout = 6000; readTimeout = 10000 }.getInputStream().bufferedReader().use { it.readText() }
                    val s = JSONObject(t).getJSONObject("summary").getJSONObject("해운대")
                    weatherScore = s.optInt("score", -1); weatherLabel = s.optString("label"); true
                }.getOrDefault(false))
            }
        )
        ts.forEach { it.join() }
        regional = runCatching { loadRegional(c) }.getOrDefault(emptyList())
        return courses.isNotEmpty()
    }

    /** 부울경 해운대 외 대표 길 (기기에 넣어둔 데이터). 길 표시·소개만 사용. */
    private fun loadRegional(c: Context): List<Course> {
        val a = org.json.JSONArray(c.assets.open("regional_routes.json").bufferedReader().use { it.readText() })
        return (0 until a.length()).map {
            val o = a.getJSONObject(it); val p = o.getJSONArray("pts")
            val la = DoubleArray(p.length()) { k -> p.getJSONArray(k).getDouble(0) }; val lo = DoubleArray(p.length()) { k -> p.getJSONArray(k).getDouble(1) }
            Course(o.getString("code"), o.getString("name"), o.getString("tagline"), o.getString("badge"), o.getInt("lengthM"), listOf(Line(la, lo)), o.getString("region"), false)
        }
    }

    private fun parseLines(json: String): List<Line> {
        val feats = JSONObject(json).getJSONArray("features"); val out = ArrayList<Line>()
        for (i in 0 until feats.length()) {
            val f = feats.getJSONObject(i); if (f.optJSONObject("properties")?.optString("layer", "course") != "course") continue
            val g = f.optJSONObject("geometry") ?: continue; val gt = g.optString("type"); if (gt != "LineString" && gt != "MultiLineString") continue; val co = g.getJSONArray("coordinates")
            val parts = if (gt == "MultiLineString") (0 until co.length()).map { co.getJSONArray(it) } else listOf(co)
            for (p in parts) if (p.length() >= 2) {
                val la = DoubleArray(p.length()); val lo = DoubleArray(p.length())
                for (k in 0 until p.length()) { val q = p.getJSONArray(k); lo[k] = q.getDouble(0); la[k] = q.getDouble(1) }
                out.add(Line(la, lo))
            }
        }
        return chain(out)
    }

    /** 합류 때문에 조각난 길을 눈에 보이는 한 줄로 이어 붙인다(끝점이 120m 안이면 이음). */
    private fun chain(src: List<Line>): List<Line> {
        fun d(la1: Double, lo1: Double, la2: Double, lo2: Double): Double { val k = 111320.0; return Math.hypot((la1 - la2) * k, (lo1 - lo2) * k * Math.cos(Math.toRadians(la1))) }
        val rest = ArrayList(src.sortedByDescending { it.lat.size }); val out = ArrayList<Line>()
        while (rest.isNotEmpty()) {
            val first = rest.removeAt(0)
            var la = first.lat.toMutableList(); var lo = first.lon.toMutableList()
            while (true) {
                var bi = -1; var bd = 120.0; var atEnd = true; var rev = false
                rest.forEachIndexed { i, l ->
                    val e = d(la.last(), lo.last(), l.lat.first(), l.lon.first()); val e2 = d(la.last(), lo.last(), l.lat.last(), l.lon.last())
                    val s1 = d(la.first(), lo.first(), l.lat.last(), l.lon.last()); val s2 = d(la.first(), lo.first(), l.lat.first(), l.lon.first())
                    if (e < bd) { bd = e; bi = i; atEnd = true; rev = false }
                    if (e2 < bd) { bd = e2; bi = i; atEnd = true; rev = true }
                    if (s1 < bd) { bd = s1; bi = i; atEnd = false; rev = false }
                    if (s2 < bd) { bd = s2; bi = i; atEnd = false; rev = true }
                }
                if (bi < 0) break
                val l = rest.removeAt(bi); var nl = l.lat.toList(); var no = l.lon.toList(); if (rev) { nl = nl.reversed(); no = no.reversed() }
                if (atEnd) { la.addAll(nl); lo.addAll(no) } else { la = (nl + la).toMutableList(); lo = (no + lo).toMutableList() }
            }
            out.add(Line(la.toDoubleArray(), lo.toDoubleArray()))
        }
        return out
    }

    private fun parseContext(t: String) {
        val o = JSONObject(t)
        val sl = o.getJSONArray("slope"); val sg = ArrayList<Seg>(sl.length())
        for (i in 0 until sl.length()) {
            val e = sl.getJSONObject(i); val a = e.getJSONArray("a"); val b = e.getJSONArray("b")
            sg.add(Seg(a.getDouble(1), a.getDouble(0), b.getDouble(1), b.getDouble(0), e.getInt("grade")))
        }
        val ds = ArrayList<Dot>()
        o.getJSONArray("crosswalks").let { for (i in 0 until it.length()) it.getJSONObject(i).let { e -> ds.add(Dot(e.getDouble("lat"), e.getDouble("lon"), false)) } }
        o.optJSONArray("signals")?.let { for (i in 0 until it.length()) it.getJSONObject(i).let { e -> ds.add(Dot(e.getDouble("lat"), e.getDouble("lon"), true)) } }   // 미리보기에서만 보여줌
        segs = sg; dots = ds
    }

    /** 가는 길(점들)에서 m 미터 안에 있는 점인지. */
    private fun nearPath(pts: List<com.eudero.maplib.GeoPoint>, lat: Double, lon: Double, m: Double): Boolean {
        val k = 111000.0; val kx = k * cos(Math.toRadians(lat))
        for (p in pts) if (hypot((p.latitude - lat) * k, (p.longitude - lon) * kx) <= m) return true
        return false
    }
    /** 미리보기용: 가는 길 주변 신호등. */
    fun signalsNear(route: List<com.eudero.maplib.GeoPoint>, m: Double = 50.0) = dots.filter { it.signal && nearPath(route, it.lat, it.lon, m) }
    /** 미리보기용: 가는 길 위의 오르막 구간만. */
    fun uphillOn(route: List<com.eudero.maplib.GeoPoint>, m: Double = 14.0) = segs.filter { nearPath(route, (it.aLat + it.bLat) / 2, (it.aLon + it.bLon) / 2, m) }

    /** 코스에서 반경 m 안에 있는 점인지. */
    private fun near(c: Course, lat: Double, lon: Double, m: Double): Boolean {
        val pad = m / 111000.0 * 1.5
        if (lat < c.minLat - pad || lat > c.maxLat + pad || lon < c.minLon - pad * 1.3 || lon > c.maxLon + pad * 1.3) return false
        val k = 111000.0; val kx = k * cos(Math.toRadians(lat))
        for (l in c.lines) for (i in l.lat.indices step 2) if (hypot((l.lat[i] - lat) * k, (l.lon[i] - lon) * kx) <= m) return true
        return false
    }

    class Layers(val segs: List<Seg>, val dots: List<Dot>)
    fun layersFor(c: Course, m: Double = 200.0, dotsM: Double = 14.0) = Layers(segs.filter { near(c, it.aLat, it.aLon, m) }, dots.filter { near(c, it.lat, it.lon, dotsM) })   // 신호등·횡단보도는 길 위에 있는 것만
}
