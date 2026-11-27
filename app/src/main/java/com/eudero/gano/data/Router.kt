package com.eudero.gano.data

import com.eudero.maplib.Road
import org.osmdroid.util.GeoPoint
import java.util.PriorityQueue
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToLong

/** 길 데이터로 만든 간단한 그래프에서 내 위치 -> 목표 지점 최단 경로 (다익스트라). */
object Router {
    private var builtFor: List<Road>? = null
    private val index = HashMap<Long, Int>()
    private val lat = ArrayList<Double>(); private val lon = ArrayList<Double>()
    private val adj = ArrayList<ArrayList<IntArray>>() // [to, mm]

    private fun key(la: Double, lo: Double) = (la * 1e5).roundToLong() * 100_000_000L + (lo * 1e5).roundToLong()
    private fun dist(a: Int, b: Int): Double {
        val dy = (lat[a] - lat[b]) * 111000; val dx = (lon[a] - lon[b]) * 111000 * cos(Math.toRadians(lat[a])); return hypot(dx, dy)
    }
    private fun node(la: Double, lo: Double): Int = index.getOrPut(key(la, lo)) { lat.add(la); lon.add(lo); adj.add(ArrayList()); lat.size - 1 }

    private fun build(roads: List<Road>) {
        if (builtFor === roads) return
        index.clear(); lat.clear(); lon.clear(); adj.clear()
        for (r in roads) {
            var prev = node(r.lat[0], r.lon[0])
            for (i in 1 until r.lat.size) {
                val n = node(r.lat[i], r.lon[i]); if (n == prev) continue
                val d = dist(prev, n).toInt().coerceAtLeast(1)
                adj[prev].add(intArrayOf(n, d)); adj[n].add(intArrayOf(prev, d)); prev = n
            }
        }
        builtFor = roads
    }

    private fun nearest(p: GeoPoint): Int {
        var best = 0; var bd = Double.MAX_VALUE
        for (i in lat.indices) {
            val dy = lat[i] - p.latitude; val dx = (lon[i] - p.longitude) * cos(Math.toRadians(p.latitude)); val d = dy * dy + dx * dx
            if (d < bd) { bd = d; best = i }
        }
        return best
    }

    /** 그 길에서 내 위치와 가장 가까운 점. */
    fun closestOn(road: Road, me: GeoPoint): GeoPoint {
        var bi = 0; var bd = Double.MAX_VALUE
        for (i in road.lat.indices) {
            val dy = road.lat[i] - me.latitude; val dx = (road.lon[i] - me.longitude) * cos(Math.toRadians(me.latitude)); val d = dy * dy + dx * dx
            if (d < bd) { bd = d; bi = i }
        }
        return GeoPoint(road.lat[bi], road.lon[bi])
    }

    fun route(roads: List<Road>, from: GeoPoint, to: GeoPoint): List<GeoPoint> {
        if (roads.isEmpty()) return listOf(from, to)
        build(roads)
        val s = nearest(from); val t = nearest(to)
        val dist = IntArray(lat.size) { Int.MAX_VALUE }; val prev = IntArray(lat.size) { -1 }
        val pq = PriorityQueue<IntArray>(compareBy { it[1] }); dist[s] = 0; pq.add(intArrayOf(s, 0))
        while (pq.isNotEmpty()) {
            val (u, du) = pq.poll()
            if (du > dist[u]) continue
            if (u == t) break
            for (e in adj[u]) { val nd = du + e[1]; if (nd < dist[e[0]]) { dist[e[0]] = nd; prev[e[0]] = u; pq.add(intArrayOf(e[0], nd)) } }
        }
        if (dist[t] == Int.MAX_VALUE) return listOf(from, to) // 연결이 끊겨 있으면 직선
        val path = ArrayList<GeoPoint>(); var c = t
        while (c != -1) { path.add(GeoPoint(lat[c], lon[c])); c = prev[c] }
        path.reverse()
        return listOf(from) + path + listOf(to)
    }
}
