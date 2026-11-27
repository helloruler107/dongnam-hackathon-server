package com.eudero.gano.data

import android.content.Context
import com.eudero.maplib.Course
import com.eudero.maplib.Line
import org.osmdroid.util.GeoPoint
import kotlin.math.cos
import kotlin.math.hypot

/** 길 안내 계획: 내 위치에서 가장 가까운 합류점으로 들어가서, 방향 A/B 중 골라 종점까지. 해운대만. */
class Dir(val label: String, val approach: List<GeoPoint>, val segment: List<PP>) {
    val path: List<GeoPoint> get() = approach + segment.map { GeoPoint(it.lat, it.lon) }
    val courseM: Int get() = if (segment.size < 2) 0 else kotlin.math.abs(segment.last().d - segment.first().d)
    val ascentM: Int get() = segment.zipWithNext().sumOf { (a, b) -> maxOf(0f, b.e - a.e).toDouble() }.toInt()
    val chart: List<Pair<Int, Float>> get() = segment.map { kotlin.math.abs(it.d - segment.first().d) to it.e }
}

class Plan(val course: Course, val approachM: Int, val dirs: List<Dir>, val layers: CourseRepo.Layers) {
    val signals get() = layers.dots.count { it.signal }
    val crosswalks get() = layers.dots.count { !it.signal }
}

object GuidePlanner {
    fun plan(c: Context, course: Course, me: GeoPoint): Plan? {
        val pp = Profiles.get(c, course.code).filter { it.lat != 0.0 }
        if (pp.size < 2) return null
        val k = 111000.0; val kx = k * cos(Math.toRadians(me.latitude))
        var bi = 0; var bd = Double.MAX_VALUE
        pp.forEachIndexed { i, p -> val d = hypot((p.lat - me.latitude) * k, (p.lon - me.longitude) * kx); if (d < bd) { bd = d; bi = i } }
        val entry = GeoPoint(pp[bi].lat, pp[bi].lon)
        val approach = Router.route(Repo.roads, me, entry)
        var approachM = 0.0; for (i in 1 until approach.size) approachM += approach[i - 1].distanceToAsDouble(approach[i])
        val fwd = pp.subList(bi, pp.size); val back = pp.subList(0, bi + 1).reversed()
        val dirs = ArrayList<Dir>()
        val atStart = bi <= 1; val atEnd = bi >= pp.size - 2
        when {
            atStart -> dirs.add(Dir("방향 A", approach, fwd))
            atEnd -> dirs.add(Dir("방향 A", approach, back))
            else -> { dirs.add(Dir("방향 A", approach, fwd)); dirs.add(Dir("방향 B", approach, back)) }
        }
        // 이 길로 가기를 눌렀을 때만 계산하는 레이어/정보
        val whole = Course(course.code, course.name, course.tagline, course.badge, course.lengthM, listOf(Line(DoubleArray(pp.size) { pp[it].lat }, DoubleArray(pp.size) { pp[it].lon })), course.region, true)
        return Plan(course, approachM.toInt(), dirs, CourseRepo.layersFor(whole))
    }
}
