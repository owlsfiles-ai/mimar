// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import kotlin.math.*

// هندسة نقية مستوحاة من أرشيف المشاريع المفتوحة (انظر OSS-ARCHIVE-SOURCES.md):
// إعادة تنفيذ أصلية لأفكار موثقة، بلا نسخ كود من أي مشروع.
//  - فهرس مكاني شبكي: روح STRtree/Quadtree عند JTS/GEOS وفهرس GRASS المكاني.
//  - انجذاب «على كيان» و«ربع دائرة» و«تقسيم ×N»: أنماط QCAD/LibreCAD/gvSIG/QGIS.
//  - ثبات الانجذاب (hysteresis): عتبات المعرّفات عند Hammer.js/OpenLayers Snap.
//  - تبسيط Douglas–Peucker (1973) كما في JTS، ومساحة مستقرة عدديًا (نموذج دقة JTS).

// ---------- أقرب نقطة على قطعة/كيان (انجذاب «على كيان» NEAREST) ----------
/** أقرب نقطة على القطعة [a,b] من [p]، مقيدة داخل القطعة (لا امتدادها). */
fun nearestOnSegment(p: Pt, a: Pt, b: Pt): Pt {
    val dx = b.x - a.x; val dy = b.y - a.y; val l2 = dx * dx + dy * dy
    if (l2 == 0.0 || !l2.isFinite()) return a
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / l2).coerceIn(0.0, 1.0)
    return Pt(a.x + t * dx, a.y + t * dy)
}
fun segmentDistance(p: Pt, a: Pt, b: Pt): Double = p.dist(nearestOnSegment(p, a, b))

private fun arcSweepDeg(c: CircleE): Double {
    var s = (c.a1 - c.a0) % 360.0; if (s <= 0) s += 360.0; return s
}
private fun angleOnArc(c: CircleE, deg: Double): Boolean {
    if (c.a1 - c.a0 >= 359.9) return true
    var rel = (deg - c.a0) % 360.0; if (rel < 0) rel += 360.0
    return rel <= arcSweepDeg(c) + 1e-9
}
private fun arcPt(c: CircleE, deg: Double) =
    Pt(c.c.x + c.r * cos(Math.toRadians(deg)), c.c.y + c.r * sin(Math.toRadians(deg)))

/**
 * أقرب نقطة على محيط الكيان نفسه (لا مركزه ولا حدوده): خط/متعدد خطوط بإسقاط
 * مقيد، دائرة/قوس بإسقاط شعاعي (أو أقرب طرف قوس إن خرج الإسقاط عن القوس).
 * هذا هو مرشح NEAREST الناقص في منظومة الانجذاب الحالية.
 */
fun nearestPointOnEntity(e: Ent, p: Pt): Pt = when (e) {
    is LineE -> nearestOnSegment(p, e.a, e.b)
    is PolyE -> {
        if (e.pts.isEmpty()) p else {
            var best = e.pts[0]; var bd = Double.MAX_VALUE
            for (i in 1 until e.pts.size) {
                val q = nearestOnSegment(p, e.pts[i - 1], e.pts[i])
                val d = p.dist(q); if (d < bd) { bd = d; best = q }
            }
            if (e.closed && e.pts.size > 2) {
                val q = nearestOnSegment(p, e.pts.last(), e.pts.first())
                if (p.dist(q) < bd) best = q
            }
            if (e.pts.size == 1) e.pts[0] else best
        }
    }
    is CircleE -> {
        if (e.r <= 0) e.c else {
            val deg = Math.toDegrees(atan2(p.y - e.c.y, p.x - e.c.x))
            if (angleOnArc(e, deg) && p.dist(e.c) > 0) arcPt(e, deg)
            else listOf(arcPt(e, e.a0), arcPt(e, e.a1)).minByOrNull { it.dist(p) } ?: e.c
        }
    }
    is TextE -> e.p
    is PointE -> e.p
    is FillE -> e.paths.firstOrNull()?.firstOrNull() ?: Pt(0.0,0.0)
    is MaskE -> e.pts.firstOrNull() ?: Pt(0.0,0.0)
}

/** نقاط ربع الدائرة/القوس (0°/90°/180°/270°) الواقعة على القوس فعلًا. */
fun quadrantPoints(c: CircleE): List<Pt> =
    if (c.r <= 0) emptyList()
    else listOf(0.0, 90.0, 180.0, 270.0).filter { angleOnArc(c, it) }.map { arcPt(c, it) }

/** نقاط تقسيم القطعة إلى [parts] أجزاء متساوية (الداخلية فقط، بلا الطرفين). */
fun divisionPoints(a: Pt, b: Pt, parts: Int): List<Pt> =
    if (parts < 2) emptyList()
    else (1 until parts).map { i ->
        val t = i.toDouble() / parts
        Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    }

/**
 * ثبات الانجذاب ضد الرفرفة بين مرشحين متقاربين أثناء السحب: يبقى السابق ما دام
 * ضمن سماحية موسعة (tol × releaseFactor) ولم يظهر مرشح أعلى أولوية داخل tol.
 * يعيد null إن لم يوجد مرشح صالح أصلًا (على المستدعي الرجوع لـ resolveSnap).
 */
fun stickySnap(prev: SnapCandidate?, candidates: List<SnapCandidate>, cursor: Pt,
               tol: Double, releaseFactor: Double = 1.3): SnapCandidate? {
    val best = resolveSnap(candidates, cursor, tol)
    if (prev == null || tol <= 0) return best
    val stillThere = candidates.any {
        it.kind == prev.kind && it.pt.dist(prev.pt) <= 1e-9 }
    if (!stillThere) return best
    if (prev.pt.dist(cursor) > tol * max(releaseFactor, 1.0)) return best
    if (best != null && best.kind.priority < prev.kind.priority) return best
    return prev
}

// ---------- فهرس مكاني شبكي لحدود الكيانات ----------
/**
 * فهرس شبكي منتظم فوق حدود مسطحة [minX,minY,maxX,maxY]×n: استعلام مستطيل
 * (نافذة عرض أو مربع انجذاب) يعيد فهارس الكيانات المتقاطعة حدودها معه،
 * بترتيب الرسم الأصلي. الكيانات العملاقة (تغطي خلايا كثيرة) والحدود غير
 * المنتهية تذهب لقائمة فيض تُفحص دائمًا، فلا انفجار ذاكرة ولا فقد صامت.
 *
 * 0.9.0: بنية مسطحة بالكامل (عدّ ثم ملء: cellStart/entries IntArray) بدل
 * HashMap<Long,MutableList<Int>> بمفاتيح مُعلّبة وقوائم لكل خلية، واستعلام
 * يعيد IntArray مرتبًا بفرز بدائي أو يملأ مخزنًا معاد الاستعمال بلا أي
 * تخصيص في الإطار. كان query() يبني ArrayList<Int> مُعلّبة ويفرزها كل
 * إطار: استعلام ملء الشاشة على 300k كيان كلّف مئات المللي ثانية.
 * عدد الخلايا تكيفي (~8 كيانات/خلية) لا ثابتًا يخنق الرسوم الصغيرة أو
 * يفيض بالكبيرة.
 */
class EntityGridIndex(val flatBounds: DoubleArray, cellsPerAxisHint: Int = 0) {
    constructor(boundsList: List<DoubleArray>, cellsPerAxis: Int = 64) :
        this(flatten(boundsList), cellsPerAxis)

    val size: Int = flatBounds.size / 4
    private val cellsX: Int
    private val cellsY: Int
    private var minX = 0.0; private var minY = 0.0
    private var cellW = 1.0; private var cellH = 1.0
    private val cellStart: IntArray
    private val entries: IntArray
    private val overflow: IntArray
    private val stamp = IntArray(size)
    private var queryMark = 0

    init {
        var x0 = Double.POSITIVE_INFINITY; var y0 = Double.POSITIVE_INFINITY
        var x1 = Double.NEGATIVE_INFINITY; var y1 = Double.NEGATIVE_INFINITY
        for (i in 0 until size) {
            val o = i * 4
            if (flatBounds[o].isFinite() && flatBounds[o+1].isFinite() &&
                flatBounds[o+2].isFinite() && flatBounds[o+3].isFinite()) {
                x0 = min(x0, flatBounds[o]); y0 = min(y0, flatBounds[o+1])
                x1 = max(x1, flatBounds[o+2]); y1 = max(y1, flatBounds[o+3])
            }
        }
        if (!x0.isFinite() || size == 0) {
            cellsX = 1; cellsY = 1
            cellStart = IntArray(2); entries = IntArray(0)
            overflow = IntArray(size) { it }
        } else {
            minX = x0; minY = y0
            val spanX = max(x1 - x0, 1e-12); val spanY = max(y1 - y0, 1e-12)
            // خلايا مربعة تقريبًا: محور أطول خلايا أكثر، و~8 كيانات للخلية
            val target = if (cellsPerAxisHint > 0) cellsPerAxisHint * cellsPerAxisHint
                else (size / 8).coerceIn(64, 65_536)
            val aspect = spanX / spanY
            cellsX = sqrt(target * aspect).toInt().coerceIn(4, 512)
            cellsY = sqrt(target / aspect).toInt().coerceIn(4, 512)
            cellW = spanX / cellsX; cellH = spanY / cellsY
            val counts = IntArray(cellsX * cellsY)
            val over = ArrayList<Int>()
            // تمريرة عدّ: كيان يغطي >256 خلية يذهب للفيض
            for (i in 0 until size) {
                val o = i * 4
                if (!flatBounds[o].isFinite() || !flatBounds[o+2].isFinite()) { over.add(i); continue }
                val cx0 = cellOfX(flatBounds[o]); val cx1 = cellOfX(flatBounds[o+2])
                val cy0 = cellOfY(flatBounds[o+1]); val cy1 = cellOfY(flatBounds[o+3])
                if ((cx1 - cx0 + 1).toLong() * (cy1 - cy0 + 1) > 256L) { over.add(i); continue }
                for (cy in cy0..cy1) for (cx in cx0..cx1) counts[cy * cellsX + cx]++
            }
            cellStart = IntArray(cellsX * cellsY + 1)
            for (c in counts.indices) cellStart[c + 1] = cellStart[c] + counts[c]
            entries = IntArray(cellStart[cellStart.lastIndex])
            val cursor = cellStart.copyOf()
            for (i in 0 until size) {
                val o = i * 4
                if (!flatBounds[o].isFinite() || !flatBounds[o+2].isFinite()) continue
                val cx0 = cellOfX(flatBounds[o]); val cx1 = cellOfX(flatBounds[o+2])
                val cy0 = cellOfY(flatBounds[o+1]); val cy1 = cellOfY(flatBounds[o+3])
                if ((cx1 - cx0 + 1).toLong() * (cy1 - cy0 + 1) > 256L) continue
                for (cy in cy0..cy1) for (cx in cx0..cx1) {
                    val cell = cy * cellsX + cx
                    entries[cursor[cell]++] = i
                }
            }
            overflow = over.toIntArray()
        }
    }

    private fun cellOfX(x: Double): Int =
        ((x - minX) / cellW).toInt().coerceIn(0, cellsX - 1)
    private fun cellOfY(y: Double): Int =
        ((y - minY) / cellH).toInt().coerceIn(0, cellsY - 1)

    /**
     * يملأ [out] بفهارس المتقاطعة مرتبة تصاعديًا ويعيد عددها؛ إن ضاق
     * [out] يُعاد تخصيصه عبر [grow]... عمليًا: مرّر مخزنًا بسعة size
     * مرة واحدة وأعد استعماله كل إطار فلا تخصيص ولا فرز مُعلّب.
     * يعيد -1 إن كانت سعة [out] أقل من النتائج (وسّع وأعد).
     */
    fun queryInto(out: IntArray, qMinX: Double, qMinY: Double,
                  qMaxX: Double, qMaxY: Double): Int {
        if (size == 0) return 0
        val loX = min(qMinX, qMaxX); val hiX = max(qMinX, qMaxX)
        val loY = min(qMinY, qMaxY); val hiY = max(qMinY, qMaxY)
        queryMark++
        if (queryMark == Int.MAX_VALUE) { stamp.fill(0); queryMark = 1 }
        var n = 0
        fun consider(i: Int): Boolean {
            if (stamp[i] == queryMark) return true
            stamp[i] = queryMark
            val o = i * 4
            val hit = !flatBounds[o].isFinite() ||
                (flatBounds[o+2] >= loX && flatBounds[o] <= hiX &&
                 flatBounds[o+3] >= loY && flatBounds[o+1] <= hiY)
            if (!hit) return true
            if (n >= out.size) return false
            out[n++] = i; return true
        }
        val cx0 = cellOfX(loX); val cx1 = cellOfX(hiX)
        val cy0 = cellOfY(loY); val cy1 = cellOfY(hiY)
        val cellSpan = (cx1 - cx0 + 1).toLong() * (cy1 - cy0 + 1)
        if (cellSpan > cellsX.toLong() * cellsY / 2) {
            // استعلام يغطي معظم الشبكة: مسح مباشر مرتب أصلًا بلا فرز
            for (i in 0 until size) if (!consider(i)) return -1
            return n
        }
        for (cy in cy0..cy1) for (cx in cx0..cx1) {
            val cell = cy * cellsX + cx
            for (e in cellStart[cell] until cellStart[cell + 1])
                if (!consider(entries[e])) return -1
        }
        for (i in overflow) if (!consider(i)) return -1
        java.util.Arrays.sort(out, 0, n)
        return n
    }

    /** فهارس المتقاطعة مرتبة تصاعديًا في IntArray جديد. */
    fun queryArray(qMinX: Double, qMinY: Double, qMaxX: Double, qMaxY: Double): IntArray {
        val buf = IntArray(size)
        val n = queryInto(buf, qMinX, qMinY, qMaxX, qMaxY)
        return if (n < 0) IntArray(0) else buf.copyOf(n)
    }

    /** توافق خلفي: قائمة مُعلّبة (للاختبارات والمستدعين القدامى). */
    fun query(qMinX: Double, qMinY: Double, qMaxX: Double, qMaxY: Double): List<Int> =
        queryArray(qMinX, qMinY, qMaxX, qMaxY).toList()

    companion object {
        fun flatten(boundsList: List<DoubleArray>): DoubleArray {
            val flat = DoubleArray(boundsList.size * 4)
            for (i in boundsList.indices) {
                val b = boundsList[i]
                flat[i*4] = b[0]; flat[i*4+1] = b[1]; flat[i*4+2] = b[2]; flat[i*4+3] = b[3]
            }
            return flat
        }
    }
}

internal fun ArrayList<Int>.toIntArray(): IntArray {
    val a = IntArray(size); for (i in indices) a[i] = this[i]; return a
}

// ---------- تبسيط Douglas–Peucker (رسم حر/متعدد خطوط بعيد) ----------
/**
 * تبسيط يحفظ الشكل: يحذف النقاط التي لا تبتعد عن الوتر بأكثر من [tol]
 * (بوحدات النقاط نفسها؛ للشاشة مرّر نقاط شاشة وسماحية بكسل).
 * تكراري بمكدس صريح فلا فيض استدعاء على آلاف النقاط. tol<=0 يعيد الأصل.
 * تنبيه JTS الموثق: قد يخلق تقاطعات ذاتية في المضلعات عند سماحية كبيرة؛
 * للقياس/المساحة لا يُستخدم، للعرض والرسم الحر فقط.
 */
fun douglasPeucker(pts: List<Pt>, tol: Double): List<Pt> {
    if (pts.size <= 2 || tol <= 0 || !tol.isFinite()) return pts
    val keep = BooleanArray(pts.size)
    keep[0] = true; keep[pts.lastIndex] = true
    val stack = ArrayDeque<Pair<Int, Int>>()
    stack.addLast(0 to pts.lastIndex)
    while (stack.isNotEmpty()) {
        val (i0, i1) = stack.removeLast()
        if (i1 <= i0 + 1) continue
        var far = -1; var farD = tol
        val ax = pts[i0].x; val ay = pts[i0].y
        val dx = pts[i1].x - ax; val dy = pts[i1].y - ay
        val l2 = dx * dx + dy * dy
        for (i in i0 + 1 until i1) {
            // مسافة نقطة-قطعة مضمّنة: بلا Pt وسيطة لكل نقطة
            val px = pts[i].x; val py = pts[i].y
            val t = if (l2 == 0.0) 0.0 else
                (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0.0, 1.0)
            val ex = px - (ax + t * dx); val ey = py - (ay + t * dy)
            val d = sqrt(ex * ex + ey * ey)
            if (d > farD) { farD = d; far = i }
        }
        if (far >= 0) {
            keep[far] = true
            stack.addLast(i0 to far); stack.addLast(far to i1)
        }
    }
    return pts.filterIndexed { i, _ -> keep[i] }
}

// ---------- مساحة/مركز مستقران عدديًا ونقطة داخل مضلع ----------
/**
 * مساحة موقعة (موجبة = عكس عقارب الساعة) بإزاحة الأصل لأول نقطة قبل الجمع:
 * يمنع الإلغاء الكارثي عند إحداثيات كبيرة (UTM مثلًا 500000/3000000) حيث
 * صيغة الحذاء الخام تفقد أرقامًا معنوية. الفكرة من نموذج دقة JTS/GEOS.
 */
fun signedPolygonArea(pts: List<Pt>): Double {
    if (pts.size < 3) return 0.0
    val ox = pts[0].x; val oy = pts[0].y
    var a = 0.0
    for (i in pts.indices) {
        val p = pts[i]; val q = pts[(i + 1) % pts.size]
        a += (p.x - ox) * (q.y - oy) - (q.x - ox) * (p.y - oy)
    }
    return a / 2.0
}

/** مركز ثقل مضلع مرجح بالمساحة (لا متوسط رؤوس)؛ عند مساحة صفرية: متوسط الرؤوس. */
fun polygonCentroid(pts: List<Pt>): Pt {
    if (pts.isEmpty()) return Pt(0.0, 0.0)
    if (pts.size < 3) return Pt(pts.map { it.x }.average(), pts.map { it.y }.average())
    val ox = pts[0].x; val oy = pts[0].y
    var a2 = 0.0; var cx = 0.0; var cy = 0.0
    for (i in pts.indices) {
        val p = pts[i]; val q = pts[(i + 1) % pts.size]
        val px = p.x - ox; val py = p.y - oy; val qx = q.x - ox; val qy = q.y - oy
        val cross = px * qy - qx * py
        a2 += cross; cx += (px + qx) * cross; cy += (py + qy) * cross
    }
    if (abs(a2) < 1e-15)
        return Pt(pts.map { it.x }.average(), pts.map { it.y }.average())
    return Pt(ox + cx / (3.0 * a2), oy + cy / (3.0 * a2))
}

/** نقطة داخل مضلع (شعاع متقاطع)؛ على الحد ضمن [boundaryTol] تُعد داخله. */
fun pointInPolygon(p: Pt, pts: List<Pt>, boundaryTol: Double = 1e-9): Boolean {
    if (pts.size < 3) return false
    for (i in pts.indices)
        if (segmentDistance(p, pts[i], pts[(i + 1) % pts.size]) <= boundaryTol) return true
    var inside = false
    var j = pts.lastIndex
    for (i in pts.indices) {
        val a = pts[i]; val b = pts[j]
        if ((a.y > p.y) != (b.y > p.y)) {
            val xAtY = a.x + (p.y - a.y) * (b.x - a.x) / (b.y - a.y)
            if (p.x < xAtY) inside = !inside
        }
        j = i
    }
    return inside
}
