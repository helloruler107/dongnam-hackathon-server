package com.eudero.maplib

class Line(val lat: DoubleArray, val lon: DoubleArray)

/** 추천 산책길. 여러 선(way)으로 이루어질 수 있다. */
class Course(val code: String, val name: String, val tagline: String, val badge: String, val lengthM: Int, val lines: List<Line>,
             val region: String = "부산", val detail: Boolean = false) {
    val minLat = lines.minOf { it.lat.min() }; val maxLat = lines.maxOf { it.lat.max() }
    val minLon = lines.minOf { it.lon.min() }; val maxLon = lines.maxOf { it.lon.max() }
}

class Seg(val aLat: Double, val aLon: Double, val bLat: Double, val bLon: Double, val grade: Int)
class Dot(val lat: Double, val lon: Double, val signal: Boolean)
