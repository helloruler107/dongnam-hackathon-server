package com.eudero.maplib

import android.content.Context
import android.graphics.*
import com.kakao.vectormap.KakaoMap
import com.kakao.vectormap.LatLng
import com.kakao.vectormap.label.*
import com.kakao.vectormap.route.*
import kotlin.math.hypot

/**
 * 카카오 지도 "안"에 길·핀·내 위치를 그린다(지도와 함께 움직이므로 어긋남이 없다).
 * 데이터는 기존 CourseOverlay·PinOverlay·LayerOverlay 객체를 그대로 읽는다.
 */
class KakaoOverlays(private val k: KakaoMap, ctx: Context, private val d: Float,
                    private val courseOv: CourseOverlay, private val pinOv: PinOverlay, private val layerOv: LayerOverlay) {
    private val rl = k.routeLineManager!!
    private val lm = k.labelManager!!
    private val routeLayer = rl.layer!!   // 기본 레이어만 화면에 그려진다(별도 레이어는 안 보임). 겹침은 선마다 zOrder로.
    private val courseLabels = lm.addLayer(LabelLayerOptions.from("courseLabels").setZOrder(10050).setCompetitionType(CompetitionType.None).setClickable(true))!!
    private val pinLayer = lm.addLayer(LabelLayerOptions.from("pins").setZOrder(10060).setCompetitionType(CompetitionType.None).setClickable(true))!!
    private val meLayer = lm.addLayer(LabelLayerOptions.from("me").setZOrder(10070).setCompetitionType(CompetitionType.None).setClickable(true))!!

    var onPinTap: ((Pin) -> Unit)? = null
    var onCourseTap: ((Course) -> Unit)? = null
    var onMeTap: (() -> Unit)? = null
    var onMapTap: ((Double, Double) -> Unit)? = null
    var onBubbleTap: ((Double, Double) -> Unit)? = null

    private fun ll(lat: Double, lon: Double) = LatLng.from(lat, lon)

    // ---------- 길 선 ----------
    private fun lineStyle(w: Float, color: Int, sw: Float, sc: Int) = RouteLineStyle.from(w, color, sw, sc)
    private fun addLine(layer: RouteLineLayer, pts: List<LatLng>, styles: RouteLineStyle, z: Int = 0): RouteLine? {
        if (pts.size < 2) return null
        val seg = RouteLineSegment.from(pts, styles)
        return runCatching { layer.addRouteLine(RouteLineOptions.from(seg).setZOrder(z)) }.getOrNull()
    }

    // ---------- 코스 ----------
    private class CL(val course: Course, val lines: List<RouteLine>, val label: Label?)
    private var cls: List<CL> = emptyList()
    private var coursesRef: List<Course>? = null
    private var courseState = ""
    private val shades = intArrayOf(0xFF7C3AED.toInt(), 0xFF6D28D9.toInt(), 0xFF8B5CF6.toInt(), 0xFF7E22CE.toInt(), 0xFF6D4AFF.toInt(), 0xFF9333EA.toInt())   // 밝은 지도에서 잘 보이는 보라 계열

    private fun pill(text: String, selected: Boolean): Bitmap {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f * d; typeface = MapFonts.bold; textAlign = Paint.Align.CENTER }
        val tw = p.measureText(text); val w = (tw + 18 * d).toInt(); val h = (22 * d).toInt()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (selected) 0xFFB9FA03.toInt() else 0xEE0D0F13.toInt() }
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 11 * d, 11 * d, bg)
        p.color = if (selected) 0xFF0D0F13.toInt() else Color.WHITE
        c.drawText(text, w / 2f, h / 2f + 4.5f * d, p); return b
    }
    private fun labelStyles(b: Bitmap, ax: Float = 0.5f, ay: Float = 1f, minLevel: Int = 0) =
        LabelStyles.from(LabelStyle.from(b).setAnchorPoint(ax, ay).setApplyDpScale(false).setZoomLevel(minLevel))

    private fun syncCourses() {
        val list = courseOv.courses
        if (list !== coursesRef) {
            cls.forEach { c -> c.lines.forEach { runCatching { it.remove() } }; c.label?.let { runCatching { courseLabels.remove(it) } } }
            coursesRef = list; courseState = ""
            cls = list.map { course ->
                val h = course.code.hashCode() and 0x7fffffff
                val lines = course.lines.mapNotNull { l ->
                    addLine(routeLayer, l.lat.indices.map { ll(l.lat[it], l.lon[it]) }, lineStyle(9f, shades[h % shades.size], 3.5f, 0xFF14171C.toInt()), 2)
                }
                val l = course.lines.maxByOrNull { it.lat.size }!!; val m = l.lat.size / 2
                val lab = runCatching { courseLabels.addLabel(LabelOptions.from(ll(l.lat[m], l.lon[m])).setStyles(labelStyles(pill(course.badge + " " + course.name, false), 0.5f, 1.4f, 12)).setClickable(true).setTag(course)) }.getOrNull()
                CL(course, lines, lab)
            }
        }
        val st = "${courseOv.visible}|${courseOv.onlySelected}|${courseOv.selected?.code}"
        if (st == courseState) return; courseState = st
        for (c in cls) {
            val sel = c.course === courseOv.selected
            val show = courseOv.visible && (!courseOv.onlySelected || sel)
            val h = c.course.code.hashCode() and 0x7fffffff
            for (ln in c.lines) {
                if (show) { ln.show(); ln.changeStyle(lineStyle(if (sel) 11f else 9f, shades[h % shades.size], if (sel) 5f else 3.5f, 0xFF14171C.toInt())) } else ln.hide()
            }
            c.label?.let { lb ->
                if (show) { lb.show(false); lb.setStyles(labelStyles(pill(c.course.badge + " " + c.course.name, sel), 0.5f, 1.4f, 12)) } else lb.hide()
            }
        }
    }

    // ---------- 경사 구간 ----------
    private var segsRef: List<Seg>? = null; private var segsOn = false
    private var slopeLines: List<RouteLine> = emptyList()
    private fun syncSlope() {
        val segs = layerOv.segs; val on = layerOv.showSlope
        if (segs === segsRef && on == segsOn) return; segsRef = segs; segsOn = on
        slopeLines.forEach { runCatching { it.remove() } }; slopeLines = emptyList()
        if (!on || segs.isEmpty()) return
        val out = ArrayList<RouteLine>(); var cur = ArrayList<LatLng>(); var g = -1
        fun flush() { if (cur.size >= 2) addLine(routeLayer, cur, lineStyle(14f, gradeColor(g), 0f, 0), 1)?.let { out.add(it) }; cur = ArrayList() }
        var pLat = 0.0; var pLon = 0.0
        for (s in segs) {
            val joined = cur.isNotEmpty() && s.grade == g && hypot(s.aLat - pLat, s.aLon - pLon) < 2e-6
            if (!joined) { flush(); g = s.grade; cur.add(ll(s.aLat, s.aLon)) }
            cur.add(ll(s.bLat, s.bLon)); pLat = s.bLat; pLon = s.bLon
        }
        flush(); slopeLines = out
    }
    private fun gradeColor(g: Int) = when { g >= 20 -> 0xFFFF1744.toInt(); g >= 15 -> 0xFFFF7043.toInt(); else -> 0xFFFFC107.toInt() }

    // ---------- 안내 선 (흰색 접근 / 연두 코스 / 달린 기록) + 흐르는 화살표 ----------
    private val named = HashMap<String, RouteLine>()
    fun setLine(key: String, pts: List<LatLng>, color: Int, width: Float) {
        val old = named[key]
        if (pts.size < 2 || width <= 0f) { if (old != null) { runCatching { old.hide() } } ; return }
        val st = lineStyle(width * 0.6f, color, 3.5f, 0xFF14171C.toInt())
        if (old != null) {   // 지웠다 다시 만들면 화면에 안 뜨는 경우가 있어서, 같은 선의 좌표만 바꿔 끼운다
            runCatching { old.changeSegments(RouteLineSegment.from(pts, st)); old.show() }
        } else addLine(routeLayer, pts, st, 3)?.let { named[key] = it }
    }
    private var flowLine: RouteLine? = null
    private var flowFrames: List<RouteLineStyle> = emptyList()
    private var flowIdx = 0
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val flowTick = object : Runnable {
        override fun run() {
            val fl = flowLine ?: return
            if (flowFrames.isNotEmpty()) { flowIdx = (flowIdx + 1) % flowFrames.size; runCatching { fl.changeStyle(flowFrames[flowIdx]) } }
            handler.postDelayed(this, 140)
        }
    }
    /** 가는 방향으로 흘러가는 화살표: 화살표 위치를 조금씩 옮긴 그림 여러 장을 돌려 가며 보여준다. */
    private fun arrowFrame(phase: Float, size: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = size * 0.13f; color = 0xFF14171C.toInt(); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val white = Paint(ink).apply { strokeWidth = size * 0.055f; color = Color.WHITE }
        for (k in -1..1) {
            val y = -phase * size + k * size      // 그림의 위쪽으로 옮겨 가며 흐른다
            val pth = Path().apply { moveTo(size * 0.25f, y + size * 0.36f); lineTo(size * 0.5f, y + size * 0.1f); lineTo(size * 0.75f, y + size * 0.36f) }   // 위쪽(진행 방향)을 가리키는 쐐기
            c.drawPath(pth, ink); c.drawPath(pth, white)
        }
        return b
    }
    fun setFlow(pts: List<LatLng>) {
        handler.removeCallbacks(flowTick)
        if (pts.size < 2) { flowLine?.let { runCatching { it.hide() } }; flowFrames = emptyList(); return }
        val sp = (34 * d).toInt()
        val frames = (0 until 8).map { i ->
            val pat = RouteLinePattern.from(arrowFrame(i / 8f, sp), 34f)
            RouteLineStyle.from(12f, Color.TRANSPARENT, pat)
        }
        flowFrames = frames; flowIdx = 0
        val fl = flowLine
        if (fl != null) runCatching { fl.changeSegments(RouteLineSegment.from(pts, frames[0])); fl.show() } else flowLine = addLine(routeLayer, pts, frames[0], 4)
        handler.postDelayed(flowTick, 140)
    }

    // ---------- 핀 ----------
    private var pinsRef: List<Pin>? = null
    private var pinLabels: List<Label> = emptyList()
    private val accent = { kind: Int -> when (kind) { 3 -> 0xFFFF4D4D.toInt(); 2 -> 0xFFFFFFFF.toInt(); else -> 0xFFB9FA03.toInt() } }
    private fun pinBitmap(p: Pin): Bitmap {
        val r = 14f * d; val w = (r * 2 + 8 * d).toInt(); val h = (r * 2 + 18 * d).toInt()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val col = accent(p.kind); val cx = w / 2f; val cy = r + 4 * d
        val fill = Paint(Paint.ANTI_ALIAS_FLAG); val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val tail = Path().apply { moveTo(cx, h - 1f); lineTo(cx - 7 * d, cy + r * 0.6f); lineTo(cx + 7 * d, cy + r * 0.6f); close() }
        fill.color = 0xCC1A1E25.toInt(); c.drawPath(tail, fill); ring.color = col; ring.strokeWidth = 2f * d; c.drawPath(tail, ring)
        fill.shader = LinearGradient(0f, cy - r, 0f, cy + r, 0xCC3A4250.toInt(), 0xCC12151A.toInt(), Shader.TileMode.CLAMP); c.drawCircle(cx, cy, r, fill); fill.shader = null
        ring.color = col; ring.strokeWidth = 2.4f * d; c.drawCircle(cx, cy, r, ring)
        val ic = p.icon
        if (ic != null && !p.warn) {
            val clip = Path().apply { addCircle(cx, cy, r - 3.2f * d, Path.Direction.CW) }
            c.save(); c.clipPath(clip); c.drawBitmap(ic, null, RectF(cx - r, cy - r, cx + r, cy + r), Paint(Paint.FILTER_BITMAP_FLAG)); c.restore()
        } else {
            val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col; textAlign = Paint.Align.CENTER; typeface = MapFonts.bold; textSize = 16f * d }
            c.drawText(if (p.warn) "!" else "♥", cx, cy + 5.8f * d, t)
        }
        return b
    }
    private fun dotBitmap(color: Int, rr: Float, outline: Boolean): Bitmap {
        val s = (rr * 2 * d + 4 * d).toInt(); val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.drawCircle(s / 2f, s / 2f, rr * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        if (outline) c.drawCircle(s / 2f, s / 2f, rr * d, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; this.color = 0x66000000; strokeWidth = 1.2f * d })
        return b
    }
    private fun syncPins() {
        val pins = pinOv.pins
        if (pins === pinsRef) return; pinsRef = pins
        pinLabels.forEach { runCatching { pinLayer.remove(it) } }
        pinLabels = pins.mapNotNull { p ->
            val styles = if (p.kind == 2) // 내가 쓴 글: 확대했을 때만 작은 흰 점
                LabelStyles.from(LabelStyle.from(dotBitmap(Color.WHITE, 5f, true)).setApplyDpScale(false).setZoomLevel(15))
            else LabelStyles.from(
                LabelStyle.from(dotBitmap(accent(p.kind), 4f, false)).setApplyDpScale(false).setZoomLevel(0),
                LabelStyle.from(pinBitmap(p)).setAnchorPoint(0.5f, 1f).setApplyDpScale(false).setZoomLevel(14))
            runCatching { pinLayer.addLabel(LabelOptions.from(ll(p.lat, p.lon)).setStyles(styles).setClickable(p.kind != 2).setTag(p)) }.getOrNull()
        }
    }

    // ---------- 내 위치 ----------
    private var me: Label? = null; private var meArrow: Label? = null
    private var meBmpRef: Bitmap? = null
    fun updateMe(lat: Double, lon: Double, bmp: Bitmap?, nav: Boolean, bearing: Float) {
        if (bmp != null && bmp !== meBmpRef) {
            meBmpRef = bmp; me?.let { runCatching { meLayer.remove(it) } }; me = null
        }
        val b = meBmpRef ?: return
        val pos = ll(lat, lon)
        if (me == null) me = runCatching { meLayer.addLabel(LabelOptions.from(pos).setStyles(labelStyles(b, 0.5f, 1f)).setClickable(true).setTag("me")) }.getOrNull() else me!!.moveTo(pos)
        if (nav) {
            if (meArrow == null) meArrow = runCatching {
                val a = Bitmap.createBitmap((34 * d).toInt(), (44 * d).toInt(), Bitmap.Config.ARGB_8888)
                val c = Canvas(a); val cx = a.width / 2f; val top = 2 * d
                val tri = Path().apply { moveTo(cx, top); lineTo(cx + 12 * d, top + 26 * d); lineTo(cx, top + 20 * d); lineTo(cx - 12 * d, top + 26 * d); close() }
                val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF7C3AED.toInt() }; c.drawPath(tri, fp)
                fp.style = Paint.Style.STROKE; fp.strokeWidth = 2f * d; fp.color = Color.WHITE; c.drawPath(tri, fp)
                meLayer.addLabel(LabelOptions.from(pos).setStyles(labelStyles(a, 0.5f, 0.5f)))
            }.getOrNull() else meArrow!!.moveTo(pos)
            meArrow?.rotateTo(Math.toRadians(bearing.toDouble()).toFloat()); meArrow?.show(false)
            me?.changePixelOffset(0f, 0f)
        } else meArrow?.hide()
    }

    // ---------- 어둡게 덮기(지도 안 반투명 검정 면) ----------
    private var dim: com.kakao.vectormap.shape.Polygon? = null
    private var dimLayer: com.kakao.vectormap.shape.ShapeLayer? = null
    fun setDim(on: Boolean, color: Int) {
        dim?.let { runCatching { dimLayer?.remove(it) } }; dim = null
        if (!on) return
        val pts = listOf(ll(33.0, 126.0), ll(33.0, 131.5), ll(38.7, 131.5), ll(38.7, 126.0))
        if (dimLayer == null) dimLayer = runCatching { k.shapeManager!!.addLayer(com.kakao.vectormap.shape.ShapeLayerOptions.from("dim", 100, com.kakao.vectormap.shape.ShapeLayerPass.Default)) }.getOrNull()
        dim = runCatching { dimLayer!!.addPolygon(com.kakao.vectormap.shape.PolygonOptions.from(com.kakao.vectormap.shape.MapPoints.fromLatLng(pts), com.kakao.vectormap.shape.PolygonStyles.from(color)).setZOrder(0)) }.getOrNull()
    }

    // ---------- 버블 놓기(+) ----------
    private var bubble: Label? = null
    fun setBubble(lat: Double?, lon: Double?) {
        bubble?.let { runCatching { pinLayer.remove(it) } }; bubble = null
        if (lat == null || lon == null) return
        val r = 14f * d; val w = (r * 2 + 10 * d).toInt(); val h = (r * 2 + 20 * d).toInt()
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val cx = w / 2f; val cy = r + 5 * d
        val tail = Path().apply { moveTo(cx, h - 1f); lineTo(cx - 8 * d, cy + r * 0.6f); lineTo(cx + 8 * d, cy + r * 0.6f); close() }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt() }
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.4f * d; color = 0xFF7C3AED.toInt(); strokeJoin = Paint.Join.ROUND }
        c.drawPath(tail, fill); c.drawCircle(cx, cy, r, fill); c.drawPath(tail, ring); c.drawCircle(cx, cy, r, ring)
        c.drawRect(cx - 8 * d, cy - 8 * d, cx + 8 * d, cy + 8 * d, Paint().apply { color = 0xF2FFFFFF.toInt() })
        val plus = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3.4f * d; strokeCap = Paint.Cap.ROUND; color = 0xFF7C3AED.toInt() }
        c.drawLine(cx - 6 * d, cy, cx + 6 * d, cy, plus); c.drawLine(cx, cy - 6 * d, cx, cy + 6 * d, plus)
        bubble = runCatching { pinLayer.addLabel(LabelOptions.from(ll(lat, lon)).setStyles(labelStyles(b, 0.5f, 1f)).setClickable(true).setTag("bubble")) }.getOrNull()
    }

    // ---------- 음파: 내 위치에서 30m 까지 퍼지다 옅어지는 파란 원 ----------
    private var sonarLayer: com.kakao.vectormap.shape.ShapeLayer? = null
    private var sonarRing: com.kakao.vectormap.shape.Polygon? = null
    private val pulses = arrayOfNulls<com.kakao.vectormap.shape.Polygon>(2)
    private var sonarKey = ""
    private fun circle(lat: Double, lon: Double, rM: Double): com.kakao.vectormap.shape.MapPoints {
        val pts = (0 until 48).map { i -> val a = 2 * Math.PI * i / 48
            ll(lat + rM * Math.cos(a) / 111320.0, lon + rM * Math.sin(a) / (111320.0 * Math.cos(Math.toRadians(lat)))) }
        return com.kakao.vectormap.shape.MapPoints.fromLatLng(pts)
    }
    private fun styles(fill: Int, sw: Float, sc: Int) = com.kakao.vectormap.shape.PolygonStylesSet.from(com.kakao.vectormap.shape.PolygonStyles.from(fill, sw, sc))
    /** 매 프레임 호출(가벼움). 약 2.4초에 한 번씩 퍼진다. */
    fun tickSonar(lat: Double, lon: Double, radiusM: Double = 30.0) {
        val sm = k.shapeManager ?: return
        if (sonarLayer == null) sonarLayer = runCatching { sm.addLayer(com.kakao.vectormap.shape.ShapeLayerOptions.from("sonar", 200, com.kakao.vectormap.shape.ShapeLayerPass.Default)) }.getOrNull()
        val layer = sonarLayer ?: return
        val blue = 0x1E88FF
        val key = "%.6f,%.6f".format(lat, lon)
        if (sonarRing == null || key != sonarKey) {
            sonarKey = key
            val mp = circle(lat, lon, radiusM)
            if (sonarRing == null) sonarRing = runCatching { layer.addPolygon(com.kakao.vectormap.shape.PolygonOptions.from(mp, styles(0x141E88FF, 2f, 0x991E88FF.toInt()))) }.getOrNull()
            else runCatching { sonarRing!!.changeMapPoints(listOf(mp)) }
        }
        val phase = (android.os.SystemClock.uptimeMillis() % 2600) / 2600f
        for (i in 0..1) {
            val p = (phase + i * 0.5f) % 1f
            val r = (radiusM * p).coerceAtLeast(1.5); val a = ((1f - p) * (1f - p) * 0.42f * 255).toInt().coerceIn(0, 255)
            val mp = circle(lat, lon, r); val st = styles((a shl 24) or blue, 0f, 0)
            val pol = pulses[i]
            if (pol == null) pulses[i] = runCatching { layer.addPolygon(com.kakao.vectormap.shape.PolygonOptions.from(mp, st)) }.getOrNull()
            else runCatching { pol.changeStylesAndMapPoints(st, listOf(mp)) }
        }
    }

    // ---------- 탭 ----------
    init {
        k.setOnLabelClickListener { _, _, label ->
            when (val t = label.tag) {
                is Pin -> { onPinTap?.invoke(t); true }
                is Course -> { courseOv.selected = t; onCourseTap?.invoke(t); true }
                "me" -> { onMeTap?.invoke(); true }
                "bubble" -> { onBubbleTap?.invoke(label.position.latitude, label.position.longitude); true }
                else -> false
            }
        }
        k.setOnMapClickListener { _, pos, point, _ -> if (!tapMap(point.x, point.y)) onMapTap?.invoke(pos.latitude, pos.longitude) }
    }
    /** 길을 눌렀으면 true(그 길 선택), 아니면 false. */
    private fun tapMap(x: Float, y: Float): Boolean {
        if (!courseOv.visible) return false
        var best: Course? = null; var bd = 24f * d
        for (c in cls) {
            if (courseOv.onlySelected && c.course !== courseOv.selected) continue
            for (l in c.course.lines) {
                var ax = 0f; var ay = 0f
                for (i in l.lat.indices) {
                    val p = k.toScreenPoint(ll(l.lat[i], l.lon[i])) ?: continue
                    if (i > 0) { val dist = seg(x, y, ax, ay, p.x.toFloat(), p.y.toFloat()); if (dist < bd) { bd = dist; best = c.course } }
                    ax = p.x.toFloat(); ay = p.y.toFloat()
                }
            }
        }
        val c = best ?: return false
        courseOv.selected = c; onCourseTap?.invoke(c); return true
    }
    private fun seg(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax; val dy = by - ay; val l2 = dx * dx + dy * dy
        val t = if (l2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    /** 매 프레임(가벼움): 데이터가 바뀌었을 때만 지도 안 요소를 다시 만든다. */
    fun sync() { syncCourses(); syncSlope(); syncPins() }
}
