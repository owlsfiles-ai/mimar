// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import android.graphics.*
import android.view.*
import kotlin.math.*

enum class Tool { NONE, DIST, ANGLE, AREA, PERIMETER, RADIUS, COORD, DIM, DIM_LINEAR,
    DRAW_LINE, DRAW_CIRCLE, DRAW_RECT, DRAW_TEXT, FREEHAND, NOTE,
    LEADER, REVCLOUD, DIM_ARC, DIM_DIAMETER, DIM_COORD }
data class Overlay(val kind: String, val pts: List<Pt>, val text: String = "", val value: Double = 0.0,
                   val layer: String = "MIMAR")

// أنماط تفاعل مُكيَّفة بتنفيذ أصلي (لا كود منسوخ): مرساة قرص/عجلة وقصور وأزرار
// تكبير كما في Leaflet وOpenLayers (BSD-2-Clause)، تسامح انجذاب بالبكسل وأيقونات
// نوعه وشريط مطاطي كما في QGIS (GPL-2.0-or-later)، أوضاع انجذاب وتقييد اتجاه كما
// في LibreCAD (GPL-2.0)، وخط مطاطي وانجذاب طرف كما في Sketchpad لسذرلاند 1963.
// ---------- منطق نقي للتحويل والقياس (قابل لاختبارات الوحدة بلا أندرويد) ----------
/** تحويل عالم↔شاشة: screenX = ox + x*scale ، screenY = oy - y*scale. */
data class ViewTransform(val scale: Double, val ox: Double, val oy: Double,
                         val originX: Double = 0.0, val originY: Double = 0.0) {
    // أصل محلي (مركز حدود الرسم): الطرح قبل الضرب يحفظ دقة float عند
    // إحداثيات عالمية كبيرة (مخططات مساحية) وعند تكبير شديد، فلا اهتزاز.
    fun screenX(x: Double) = ox + (x - originX) * scale
    fun screenY(y: Double) = oy - (y - originY) * scale
    fun worldX(px: Double) = originX + (px - ox) / scale
    fun worldY(py: Double) = originY + (oy - py) / scale
    fun panned(dx: Double, dy: Double) = ViewTransform(scale, ox + dx, oy + dy, originX, originY)
    /** تكبير حول نقطة شاشة ثابتة: النقطة العالمية تحت الإصبع لا تتحرك. */
    fun zoomAt(fx: Double, fy: Double, factor: Double, minScale: Double, maxScale: Double): ViewTransform {
        if (!factor.isFinite() || factor <= 0 || scale <= 0) return this
        val ns = (scale * factor).coerceIn(minScale, maxScale)
        val f = ns / scale
        return ViewTransform(ns, fx - (fx - ox) * f, fy - (fy - oy) * f, originX, originY)
    }
}
/** مقياس ملاءمة حدود الرسم في نافذة، بهامش؛ يعيد 1 عند مدخلات غير صالحة. */
fun fitScale(bounds: DoubleArray, w: Int, h: Int, pad: Double = 0.92): Double {
    val bw = bounds[2] - bounds[0]; val bh = bounds[3] - bounds[1]
    if (w <= 0 || h <= 0 || bw <= 0 || bh <= 0 || !bw.isFinite() || !bh.isFinite()) return 1.0
    val f = min(w / bw, h / bh) * pad
    return if (f.isFinite() && f > 0) f.coerceAtMost(5e8) else 1.0
}
/** ملليمترات وحدة الرسم الواحدة إن عُرفت الوحدة، وإلا null. */
fun unitMillimetres(units: String): Double? = when (units.lowercase()) {
    "mm" -> 1.0; "cm" -> 10.0; "m" -> 1000.0
    "inch", "in" -> 25.4; "ft", "feet" -> 304.8; else -> null }
/**
 * حدود مقياس واسعة جدًا محسوبة من الملاءمة والامتداد والوحدات (0.4.2):
 * كان الحد 5000× الملاءمة فيقف التكبير قبل تفاصيل المخطط حين يهيمن
 * امتداد كبير/شواذ على الملاءمة. الآن الأقصى أكبر ثلاث قيم: 200000×
 * الملاءمة، ومقياس يُظهر 0.05mm في 24px إن عُرفت الوحدة، ومقياس يجعل
 * عرض النافذة جزءًا من مليوني امتداد الرسم؛ بسقف أمان 5e8 px/وحدة.
 */
fun scaleLimits(fit: Double, extent: Double = 0.0, units: String = ""): Pair<Double, Double> {
    val f = if (fit.isFinite() && fit > 0) fit else 1.0
    val byFit = f * 200_000.0
    val byDetail = unitMillimetres(units)?.let { 24.0 / (0.05 / it) } ?: 0.0
    val byExtent = if (extent.isFinite() && extent > 0) f * 2_000_000.0 else 0.0
    val hi = max(byFit, max(byDetail, byExtent)).coerceAtMost(5e8)
    val lo = (f / 20.0).coerceAtLeast(1e-12)
    return lo to max(hi, max(f, lo))
}
fun clampScale(scale: Double, fit: Double, extent: Double = 0.0, units: String = ""): Double {
    val (lo, hi) = scaleLimits(fit, extent, units)
    return if (scale.isFinite() && scale > 0) scale.coerceIn(lo, hi) else fit
}
/**
 * حدود ملاءمة متينة: إن هيمنت كيانات شاذة بعيدة على الامتداد الخام
 * (أكبر 4× من امتداد مراكز 99.9% من الكيانات) تُستخدم المتينة للملاءمة
 * وحدود التكبير فقط؛ الرسم والتحريك يبقيان على الخام فلا يختفي شيء.
 */
fun robustBounds(boundsListIn: List<DoubleArray>, raw: DoubleArray): DoubleArray =
    robustBoundsFlat(EntityGridIndex.flatten(boundsListIn), raw)
/**
 * حدود ملاءمة متينة من حدود مسطحة وبعينة بدائية: كانت تبني قائمتين
 * مُعلّبتين بمراكز كل الكيانات وتفرزهما على خيط الواجهة عند فتح الملف
 * (300k كيان = عشرات MB وفرز كامل قبل أول إطار). عينة حتى 20k مركز
 * تكفي إحصائيًا لقص 2.5%، بمصفوفات DoubleArray وفرز بدائي.
 */
fun robustBoundsFlat(flat: DoubleArray, raw: DoubleArray): DoubleArray {
    val n = flat.size / 4
    // نقاط صفرية عند الأصل (بقايا إدراج/مراجع) لا توسّع الملاءمة
    var count = 0
    for (i in 0 until n) { val o = i * 4
        if (!(flat[o] == 0.0 && flat[o+1] == 0.0 && flat[o+2] == 0.0 && flat[o+3] == 0.0)) count++ }
    if (count < 100) return raw
    val stride = max(1, count / 20_000)
    val cap = count / stride + 1
    val cx = DoubleArray(cap); val cy = DoubleArray(cap)
    var m = 0; var seen = 0
    for (i in 0 until n) { val o = i * 4
        if (flat[o] == 0.0 && flat[o+1] == 0.0 && flat[o+2] == 0.0 && flat[o+3] == 0.0) continue
        if (seen++ % stride != 0) continue
        if (m < cap) { cx[m] = (flat[o] + flat[o+2]) / 2; cy[m] = (flat[o+1] + flat[o+3]) / 2; m++ } }
    java.util.Arrays.sort(cx, 0, m); java.util.Arrays.sort(cy, 0, m)
    val trim = max(1, (m * 0.025).toInt())
    val rb = doubleArrayOf(cx[trim], cy[trim], cx[m - 1 - trim], cy[m - 1 - trim])
    val rawSpan = max(raw[2] - raw[0], raw[3] - raw[1])
    val robSpan = max(rb[2] - rb[0], rb[3] - rb[1])
    if (robSpan <= 0 || rawSpan <= robSpan * 1.5) return raw
    val padX = (rb[2] - rb[0]) * 0.02 + robSpan * 0.01
    val padY = (rb[3] - rb[1]) * 0.02 + robSpan * 0.01
    return doubleArrayOf(rb[0] - padX, rb[1] - padY, rb[2] + padX, rb[3] + padY)
}
/**
 * خطوة LOD للإطار: أثناء الإيماءة/التحريك سقف بدائيات مرسومة، وعند
 * الاستقرار رسم كامل دائمًا (لا فقد تفاصيل صامت في العرض الثابت).
 * التخطي منتظم حتمي فيبقى توزيع المشهد ممثلًا لا مقصوصًا من طرف.
 */
fun lodStride(visibleCount: Int, interacting: Boolean, cap: Int = 70_000): Int =
    if (interacting && visibleCount > cap) (visibleCount + cap - 1) / cap else 1
/** مقياس لقطة الإيماءة: مشهد ضخم يُلتقط أصغر قليلًا توفيرًا للذاكرة والرسم. */
fun gestureBitmapScale(entityCount: Int): Float = when {
    entityCount > 300_000 -> 0.6f
    entityCount > 100_000 -> 0.75f
    else -> 1.0f
}
enum class DoubleTapAction { ZOOM_IN, FIT }
/** نقر مزدوج: تكبير، وإن كنا مكبّرين كثيرًا عن الملاءمة فعودة للملاءمة. */
fun doubleTapAction(scale: Double, fit: Double, maxScale: Double = fit * 200_000.0): DoubleTapAction =
    // لا عودة للملاءمة عند 4× كما قبل (كانت تقطع التكبير قبل التفاصيل)؛
    // النقر المزدوج يكبّر دائمًا ولا يلائم إلا قرب الحد الأقصى فعلًا.
    if (maxScale > 0 && scale >= maxScale * 0.98) DoubleTapAction.FIT else DoubleTapAction.ZOOM_IN
/** منع فقدان الرسم بالتحريك: يبقى جزء من حدوده داخل النافذة موسّعة بهامش. */
fun clampPan(t: ViewTransform, bounds: DoubleArray, w: Int, h: Int): ViewTransform {
    if (w <= 0 || h <= 0 || t.scale <= 0) return t
    val mx = w * 0.25; val my = h * 0.25
    val x0 = t.screenX(bounds[0]); val x1 = t.screenX(bounds[2])
    val yTop = t.screenY(bounds[3]); val yBot = t.screenY(bounds[1])
    var ox = t.ox; var oy = t.oy
    if (x1 < -mx) ox += -mx - x1 else if (x0 > w + mx) ox -= x0 - (w + mx)
    if (yBot < -my) oy += -my - yBot else if (yTop > h + my) oy -= yTop - (h + my)
    return ViewTransform(t.scale, ox, oy, t.originX, t.originY)
}
fun angleDeg(a: Pt, vertex: Pt, b: Pt): Double {
    val v1x = a.x - vertex.x; val v1y = a.y - vertex.y
    val v2x = b.x - vertex.x; val v2y = b.y - vertex.y
    if ((v1x == 0.0 && v1y == 0.0) || (v2x == 0.0 && v2y == 0.0)) return 0.0
    return Math.toDegrees(atan2(abs(v1x * v2y - v1y * v2x), v1x * v2x + v1y * v2y))
}
/** معاينة قياس/رسم حية: قطع ونقاط وقيمة قبل إتمام النقطة التالية. */
data class MeasurePreview(val segments: List<Pair<Pt, Pt>> = emptyList(),
    val points: List<Pt> = emptyList(), val value: Double? = null,
    val prefix: String = "=", val polygon: List<Pt> = emptyList(),
    val circleCenter: Pt? = null, val circleRadius: Double = 0.0,
    val angleVertex: Pt? = null)
fun measurePreview(tool: Tool, pts: List<Pt>, cursor: Pt?): MeasurePreview? {
    if (cursor == null) return null
    return when (tool) {
        Tool.DIST, Tool.DIM, Tool.DRAW_LINE ->
            if (pts.isEmpty()) MeasurePreview(points = listOf(cursor))
            else MeasurePreview(listOf(pts[0] to cursor), listOf(pts[0], cursor), pts[0].dist(cursor))
        Tool.DIM_LINEAR ->
            if (pts.isEmpty()) MeasurePreview(points = listOf(cursor))
            else { val ld = linearDim(pts[0], cursor)
                MeasurePreview(listOf(pts[0] to cursor), listOf(pts[0], cursor), ld.value,
                    if (ld.horizontal) "ΔX=" else "ΔY=") }
        Tool.DRAW_CIRCLE ->
            if (pts.isEmpty()) MeasurePreview(points = listOf(cursor))
            else MeasurePreview(listOf(pts[0] to cursor), listOf(pts[0], cursor),
                pts[0].dist(cursor), "R=", circleCenter = pts[0], circleRadius = pts[0].dist(cursor))
        Tool.DRAW_RECT ->
            if (pts.isEmpty()) MeasurePreview(points = listOf(cursor))
            else { val a = pts[0]
                val corners = listOf(a, Pt(cursor.x, a.y), cursor, Pt(a.x, cursor.y))
                MeasurePreview(corners.indices.map { corners[it] to corners[(it + 1) % 4] },
                    corners, null, "", polygon = corners) }
        Tool.ANGLE -> when (pts.size) {
            0 -> MeasurePreview(points = listOf(cursor))
            1 -> MeasurePreview(listOf(pts[0] to cursor), listOf(pts[0], cursor))
            else -> MeasurePreview(listOf(pts[1] to pts[0], pts[1] to cursor),
                listOf(pts[0], pts[1], cursor), angleDeg(pts[0], pts[1], cursor), "∠",
                angleVertex = pts[1])
        }
        Tool.AREA -> {
            val poly = pts + cursor
            val segs = ArrayList<Pair<Pt, Pt>>()
            for (i in 1 until poly.size) segs.add(poly[i - 1] to poly[i])
            if (poly.size >= 3) segs.add(cursor to poly[0])
            MeasurePreview(segs, poly,
                if (poly.size >= 3) polygonArea(poly) else null, "A=",
                polygon = if (poly.size >= 3) poly else emptyList())
        }
        Tool.COORD, Tool.DRAW_TEXT, Tool.NOTE, Tool.RADIUS, Tool.PERIMETER ->
            MeasurePreview(points = listOf(cursor))
        else -> null
    }
}
/** تبسيط نقاط شاشة: إسقاط ما قرب من آخر نقطة محفوظة (رسم حر/متعدد خطوط بعيد). */
fun decimateScreenPoints(pts: List<Pt>, minDistPx: Double): List<Pt> {
    if (pts.size <= 2 || minDistPx <= 0) return pts
    val out = ArrayList<Pt>(pts.size); out.add(pts.first())
    for (i in 1 until pts.lastIndex)
        if (pts[i].dist(out.last()) >= minDistPx) out.add(pts[i])
    if (out.last() != pts.last()) out.add(pts.last())
    return out
}

class CadView(ctx: android.content.Context, val onStatus: (String) -> Unit) : View(ctx) {
    var drawing: Drawing? = null; private set
    private val visible = HashMap<String, Boolean>()
    private val frozen = HashSet<String>()
    private val locked = HashSet<String>()
    private val colorOverride = HashMap<String, Int>()
    var paperSpace = false; private set
    var activeMarkLayer = "MIMAR"
    var tool: Tool = Tool.NONE
        set(v) { if (field != v) { field = v; pts.clear(); lastSnap = null; previewSnap = null
                cursorPt = null; lastMeasure = null
                tapInterceptor = null } // اختيار أداة أخرى يلغي «نقل علامة» معلقًا
            onPromptChanged?.invoke(); invalidate()
            if (v == Tool.NONE) scheduleGestureCapture() }
    var snapOn = true; var polarOn = true; var precision = 3
    /** أنواع الانجذاب المفعلة (طرف/وسط/مركز/تقاطع/عمودي/مماسي/شبكة). */
    var snapOpts = SnapOptions()
    /** آخر انجذاب حُسم عند اللمس/المعاينة، لنوعه في الموجّه والعدسة. */
    var lastSnap: SnapCandidate? = null; private set
    private var previewSnap: SnapCandidate? = null
    private var touchScreenX = 0f; private var touchScreenY = 0f
    /** يُستدعى عند تغيّر خطوة الأداة أو نوع الانجذاب لتحديث شريط الموجّه. */
    var onPromptChanged: (() -> Unit)? = null
    /** تسمية محلية لنوع الانجذاب تُرسم في العدسة. */
    var snapLabelFor: ((SnapKind) -> String)? = null
    fun pointsPlaced(): Int = pts.size
    fun lastPlacedPoint(): Pt? = pts.lastOrNull()
    var bgColor = Color.rgb(8, 24, 21)
        set(v) { if (field != v) { field = v; dropGesture(); scheduleGestureCapture() } }
    var magnifierOn = false
    var strongLight = false
        set(v) { if (field != v) { field = v; dropGesture(); scheduleGestureCapture() } }
    var gridOn = true
    var lineWidthFactor = 1f
        set(v) { if (field != v) { field = v; dropGesture(); scheduleGestureCapture() } }
    var snapTolPx = 30.0; var autoFit = true
    var pendingText = ""
    /** يُستدعى عند تغيّر تاريخ العلامات لتحديث حالة التراجع/الإعادة في الواجهة. */
    var onHistoryChanged: (() -> Unit)? = null
    /** يُستدعى بعد كل تغيير فعلي في العلامات (للحفظ التلقائي). */
    var onMarksChanged: (() -> Unit)? = null
    /** قيمة القياس الحية أثناء التصويب للنقطة التالية (null عند انتهائها). */
    var onLiveValue: ((String?) -> Unit)? = null
    /** تغيّر التحديد (علامة/كيان) لتحديث تفعيل أزرار التحرير. */
    var onSelectionChanged: (() -> Unit)? = null
    /** تغيّر المقياس/الرسم لتحديث حالة أزرار +/−/ملاءمة. */
    var onViewChanged: (() -> Unit)? = null
    /** آخر نتيجة قياس مكتملة تُرسم بخط ونقاط وقيمة حتى قياس/أداة جديدة. */
    private var lastMeasure: MeasurePreview? = null
    private var lastMeasureText: String = ""
    /** نقطة التصويب الحالية (بعد الانجذاب) أثناء لمس/تحويم بأداة نشطة. */
    private var cursorPt: Pt? = null
    /** وصف كيان بلغة الواجهة؛ الافتراضي وصف المحلل العربي. */
    var describeEnt: ((Ent) -> String)? = null
    private fun describeOf(e: Ent): String = describeEnt?.invoke(e) ?: e.describe()
    /** يعترض اللمسة التالية (نقل علامة إلى موضع)؛ يعيد true إن استهلكها. */
    var tapInterceptor: ((Pt) -> Boolean)? = null
    var selectedEnt: Ent? = null; private set
    var selectedOverlay: Int = -1; private set
    private var scale = 1.0; private var ox = 0.0; private var oy = 0.0
    private var originX = 0.0; private var originY = 0.0
    private var fitScaleCached = 1.0
    private var hasFitted = false
    private fun transform() = ViewTransform(scale, ox, oy, originX, originY)
    private fun applyTransform(t: ViewTransform) {
        scale = t.scale; ox = t.ox; oy = t.oy; originX = t.originX; originY = t.originY
        invalidate(); onViewChanged?.invoke() }
    private fun extent(): Double { val b = currentBounds()
        return max(b[2] - b[0], b[3] - b[1]) }
    private fun limits(): Pair<Double, Double> {
        val (lo, hi) = scaleLimits(fitScaleCached, extent(), drawing?.units ?: "")
        // حد تصغير يتيح رؤية الكل بما فيه الشواذ (ملاءمة الخام/20)
        val rawFit = if (width > 0 && height > 0)
            fitScale(currentBounds(), width, height) else fitScaleCached
        return min(lo, rawFit / 20.0).coerceAtLeast(1e-12) to hi }
    fun canZoomIn(): Boolean = drawing != null && scale < limits().second * 0.999
    fun canZoomOut(): Boolean = drawing != null && scale > limits().first * 1.001
    // ---- تجهيز خلفي للمشهد (0.9.0) ----
    // كان أول إطار بعد فتح ملف كبير يبني على خيط الواجهة: حدود كل كيان
    // (DoubleArray لكل كيان) + فهرس + ألوان + فرز مراكز للملاءمة، ثم
    // لقطة الإيماءة تُرسم كاملة متزامنة عند أول لمس. الآن: المحلل يسلّم
    // حدودًا مسطحة، والتجهيز (فهرس/نصوص/ملاءمة متينة) على خيط خلفي،
    // ولقطة الإيماءة تُلتقط خلفيًا بعد الاستقرار بهامش حول النافذة.
    private class Prep(val ents: List<Ent>, val flat: DoubleArray,
                       val index: EntityGridIndex, val fitBounds: DoubleArray,
                       val textLines: Array<Array<String>?>,
                       val textWidths: Array<FloatArray?>,
                       val textFace: ByteArray)
    @Volatile private var prep: Prep? = null
    @Volatile private var prepPaper: Prep? = null
    // فشل التجهيز الخلفي (OOM مثلًا) لا يترك رسمًا كبيرًا فارغًا للأبد:
    // تُحسب الحدود المسطحة مرة وتُخزّن، والرسم يستمر بلا فهرس
    @Volatile private var prepFailed = false
    private var cachedFlat: DoubleArray? = null
    private var cachedFlatFor: List<Ent>? = null
    private var prepGen = 0
    private var userMovedView = false
    private fun prepFor(paper: Boolean): Prep? =
        (if (paper) prepPaper else prep)?.takeIf { it.ents === currentEntities() }
    private fun buildPrep(ents: List<Ent>, flatIn: DoubleArray?,
                          rawBounds: DoubleArray): Prep {
        val flat = if (flatIn != null && flatIn.size == ents.size * 4) flatIn
            else Drawing.flatBoundsOf(ents)
        val index = EntityGridIndex(flat)
        val fitB = robustBoundsFlat(flat, rawBounds)
        val lines = arrayOfNulls<Array<String>>(ents.size)
        val widths = arrayOfNulls<FloatArray>(ents.size)
        val face = ByteArray(ents.size)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG); tp.textSize = 100f
        for (i in ents.indices) {
            val e = ents[i]
            if (e is TextE) {
                val ls = e.text.split("\n").toTypedArray()
                lines[i] = ls
                widths[i] = FloatArray(ls.size) { tp.measureText(ls[it]) }
                face[i] = when {
                    e.font.contains("bold", true) || e.style.contains("bold", true) -> 1
                    e.font.contains("mono", true) -> 2
                    e.font.contains("serif", true) -> 3
                    else -> 0 }
            }
        }
        return Prep(ents, flat, index, fitB, lines, widths, face)
    }
    /** يبدأ تجهيز الفضاءين خلفيًا؛ الصغير (<20k) متزامنًا بلا خيوط. */
    private fun startPrep() {
        val d = drawing ?: return
        val gen = ++prepGen
        prep = null; prepPaper = null; prepFailed = false
        cachedFlat = null; cachedFlatFor = null
        dropGesture()
        val model = d.entities; val paper = d.paperEntities
        if (model.size + paper.size < 20_000) {
            prep = buildPrep(model, d.boundsFlat, d.bounds)
            if (paper.isNotEmpty()) prepPaper = buildPrep(paper, d.paperBoundsFlat, d.paperBounds)
            rebuildFlagsAndColors()
            return
        }
        Thread {
            try {
                val pm = buildPrep(model, d.boundsFlat, d.bounds)
                val pp = if (paper.isNotEmpty())
                    buildPrep(paper, d.paperBoundsFlat, d.paperBounds) else null
                post {
                    if (gen != prepGen || drawing !== d) return@post
                    prep = pm; prepPaper = pp
                    rebuildFlagsAndColors()
                    if (autoFit && !userMovedView) fit(false)
                    scheduleGestureCapture()
                    invalidate()
                }
            } catch (_: Throwable) {
                post { if (gen == prepGen && drawing === d) {
                    prepFailed = true; invalidate() } }
            }
        }.apply { isDaemon = true; name = "mimar-prep"; start() }
    }
    // أعلام ظهور وألوان لكل كيان: تُبنى عند تغيّر الطبقات فقط، لا بحث
    // HashSet<String> ولا حل لون لكل كيان في كل إطار.
    @Volatile private var shownFlags = BooleanArray(0)
    @Volatile private var shownFlagsFor: List<Ent>? = null
    @Volatile private var colorArr = IntArray(0)
    @Volatile private var colorArrFor: List<Ent>? = null
    private fun rebuildFlagsAndColors() {
        val ents = currentEntities()
        val flags = BooleanArray(ents.size)
        val colors = IntArray(ents.size)
        val shown = shownLayers()
        for (i in ents.indices) {
            val e = ents[i]
            flags[i] = if (e.layer in visible) e.layer in shown else e.layer !in frozen
            colors[i] = aci(if (e.color == 256 || e.color == 0)
                layerColorAci(e.layer) else e.color)
        }
        shownFlags = flags; shownFlagsFor = ents
        colorArr = colors; colorArrFor = ents
    }
    private var shownCache: Set<String>? = null
    @Volatile var interacting = false; private set
    /** مجموعة مسارات مجمعة لكل لون بسقف قطع/مسار ضد قتل RenderThread. */
    private class BatchSet {
        val paths = HashMap<Int, Path>()
        private val counts = HashMap<Int, Int>()
        val colors = HashMap<Int, Int>()
        val tmpRect = RectF()
        val tmpPath = Path()
        fun reset() { paths.values.forEach { it.reset() }; counts.clear() }
        fun path(color: Int, segments: Int = 1): Path {
            val n = (counts[color] ?: 0) + segments; counts[color] = n
            val key = color xor ((n / 8000) * 0x9E3779B1.toInt())
            colors[key] = color
            return paths.getOrPut(key) { Path() }
        }
        fun flush(c: Canvas, paint: Paint, strokeWidth: Float) {
            paint.strokeWidth = strokeWidth; paint.pathEffect = null
            paint.style = Paint.Style.STROKE
            for ((key, path) in paths) if (!path.isEmpty) {
                paint.color = colors[key] ?: Color.WHITE; c.drawPath(path, paint) }
        }
    }
    private val uiBatch = BatchSet()
    private var queryBuf = IntArray(0)
    // لقطة إيماءة خلفية بهامش 30% حول النافذة: القرص/التحريك يحوّلان
    // Bitmap جاهزة بدل إعادة بناء مسارات 500k كيان كل إطار، والالتقاط
    // لا يحدث متزامنًا عند اللمس (كان تجميدًا عند بدء كل إيماءة).
    @Volatile private var gestureBmp: Bitmap? = null
    @Volatile private var gestureT: ViewTransform? = null
    @Volatile private var gestureScaleF = 1f
    @Volatile private var gestureMarginX = 0f
    @Volatile private var gestureMarginY = 0f
    private var gestureGen = 0
    private var gestureDisabled = false
    private fun dropGesture() {
        gestureGen++
        gestureBmp?.recycle(); gestureBmp = null; gestureT = null
    }
    private val captureRunnable = Runnable { captureGestureAsync() }
    private fun scheduleGestureCapture() {
        removeCallbacks(captureRunnable)
        if (gestureDisabled || currentEntities().size < 20_000) return
        postDelayed(captureRunnable, 220)
    }
    private fun captureGestureAsync() {
        if (tool != Tool.NONE) return
        if (interacting || width <= 0 || height <= 0) {
            scheduleGestureCapture(); return }
        val p = prepFor(paperSpace) ?: return
        val ents = currentEntities()
        if (ents.size < 20_000) return
        val gen = gestureGen
        val t = transform(); val w = width; val h = height
        val flags = shownFlags; val colors = colorArr
        if (flags.size != ents.size || colors.size != ents.size) return
        val gs = gestureBitmapScale(ents.size)
        val mx = w * 0.3f; val my = h * 0.3f
        val bw = ((w + 2 * mx) * gs).toInt().coerceAtLeast(1)
        val bh = ((h + 2 * my) * gs).toInt().coerceAtLeast(1)
        val bg = bgColor; val strong = strongLight; val lwf = lineWidthFactor
        val hl = highlight
        Thread {
            var bmp: Bitmap? = null
            try {
                bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.scale(gs, gs); canvas.translate(mx, my)
                if (strong) canvas.drawColor(Color.WHITE) else canvas.drawColor(bg)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
                drawEntities(canvas, t, p, flags, colors, hl, strong, bg, lwf,
                    lod = false, paint, tp, BatchSet(), IntArray(ents.size),
                    -mx.toDouble(), -my.toDouble(), w + mx.toDouble(), h + my.toDouble())
                val done = bmp; bmp = null
                post {
                    if (gen == gestureGen && !interacting) {
                        gestureBmp?.recycle()
                        gestureBmp = done; gestureT = t; gestureScaleF = gs
                        gestureMarginX = mx; gestureMarginY = my
                    } else done.recycle()
                }
            } catch (_: Throwable) {
                bmp?.recycle()
                post { gestureDisabled = true }
            }
        }.apply { isDaemon = true; name = "mimar-capture"; start() }
    }
    private fun settleSoon() {
        postDelayed({
            interacting = false; invalidate(); scheduleGestureCapture()
        }, 120)
    }
    private fun shownLayers(): Set<String> = shownCache ?: run {
        val set = HashSet<String>()
        for ((n, v) in visible) if (v && n !in frozen) set.add(n)
        shownCache = set; set }
    private fun layerShownCached(n: String): Boolean =
        if (n in visible) n in shownLayers() else n !in frozen
    /** حدود مسطحة جاهزة (من المحلل أو التجهيز)؛ حساب متزامن للصغير فقط. */
    private fun flatBounds(): DoubleArray {
        prepFor(paperSpace)?.let { return it.flat }
        val d = drawing
        val fromParser = if (paperSpace) d?.paperBoundsFlat else d?.boundsFlat
        if (fromParser != null && fromParser.size == currentEntities().size * 4)
            return fromParser
        return Drawing.flatBoundsOf(currentEntities())
    }
    private var highlight: Ent? = null
    private val pts = ArrayList<Pt>()
    val overlays = ArrayList<Overlay>()
    private val undoStack = ArrayList<List<Overlay>>()
    private val redoStack = ArrayList<List<Overlay>>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val tmpRect = RectF(); private val tmpPath = Path()
    private var lastX = 0f; private var lastY = 0f; private var downX = 0f; private var downY = 0f
    private var downTime = 0L; private var moved = false
    private var touchPt: Pt? = null; private var inLens = false
    private var activePointerId = -1
    private var multiTouch = false; private var panOnlyUntilUp = false
    private var lastTapTime = 0L; private var lastTapX = 0f; private var lastTapY = 0f
    private val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private var velocityTracker: VelocityTracker? = null
    private var flingVx = 0.0; private var flingVy = 0.0; private var flingLastNs = 0L
    private val flingRunnable = object : Runnable { override fun run() {
        val now = System.nanoTime(); val dt = (now - flingLastNs) / 1e9; flingLastNs = now
        if (dt <= 0 || dt > 0.1) { postOnAnimation(this); return }
        val decay = exp(-dt / 0.28)
        flingVx *= decay; flingVy *= decay
        if (hypot(flingVx, flingVy) < 24.0) { interacting = false; invalidate()
            scheduleGestureCapture(); return }
        interacting = true
        updateFitScale()
        applyTransform(clampPan(transform().panned(flingVx * dt, flingVy * dt),
            currentBounds(), width, height))
        postOnAnimation(this) } }
    private fun stopFling() { removeCallbacks(flingRunnable); flingVx = 0.0; flingVy = 0.0 }
    private var prevFocusX = 0f; private var prevFocusY = 0f
    private var prevCentroidX: Float? = null; private var prevCentroidY: Float? = null
    private val scaleDetector = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean {
            cancelAnimation(); stopFling(); multiTouch = true; moved = true
            userMovedView = true
            prevFocusX = d.focusX; prevFocusY = d.focusY; return true }
        override fun onScale(d: ScaleGestureDetector): Boolean {
            updateFitScale(); val (lo, hi) = limits()
            val t = transform().zoomAt(d.focusX.toDouble(), d.focusY.toDouble(),
                d.scaleFactor.toDouble().coerceIn(0.8, 1.25), lo, hi)
            prevFocusX = d.focusX; prevFocusY = d.focusY
            applyTransform(clampPan(t, currentBounds(), width, height)); return true } })
        .apply { isQuickScaleEnabled = true }
    fun fmtP(v: Double) = Numerals.apply("%.${precision}f".format(java.util.Locale.ROOT, v))
    fun currentEntities(): List<Ent> { val d = drawing ?: return emptyList()
        return if (paperSpace) d.paperEntities else d.entities }
    fun currentBounds(): DoubleArray { val d = drawing ?: return doubleArrayOf(0.0,0.0,100.0,100.0)
        return if (paperSpace) d.paperBounds else d.bounds }
    /** حدود الملاءمة المتينة ضد الشواذ (من التجهيز الخلفي إن جاهز). */
    fun fitBounds(): DoubleArray =
        prepFor(paperSpace)?.fitBounds ?: currentBounds()
    private fun resetOrigin() { val b = fitBounds()
        originX = b[0] + (b[2] - b[0]) / 2; originY = b[1] + (b[3] - b[1]) / 2 }
    fun hasLayouts(): Boolean = (drawing?.paperEntities?.isNotEmpty() == true)
    fun setSpace(paper: Boolean) { paperSpace = paper; resetOrigin(); highlight = null; selectedEnt = null
        pts.clear(); lastSnap = null; previewSnap = null; cursorPt = null; lastMeasure = null
        dropGesture(); rebuildFlagsAndColors(); fit(false)
        onPromptChanged?.invoke(); onSelectionChanged?.invoke(); scheduleGestureCapture() }
    fun setDrawing(d: Drawing) { drawing = d; visible.clear(); visible.putAll(d.layers)
        frozen.clear(); locked.clear(); colorOverride.clear()
        paperSpace = d.entities.isEmpty() && d.paperEntities.isNotEmpty()
        gestureDisabled = false; userMovedView = false
        resetOrigin()
        highlight = null; selectedEnt = null; selectedOverlay = -1
        pts.clear(); lastSnap = null; previewSnap = null; cursorPt = null; lastMeasure = null
        shownCache = null; hasFitted = false
        overlays.clear(); undoStack.clear(); redoStack.clear()
        startPrep()
        onHistoryChanged?.invoke(); onSelectionChanged?.invoke(); onViewChanged?.invoke()
        if (autoFit) post { fit(false) } else { updateFitScale(); invalidate() } }
    /**
     * لقطة تقدمية من محلل متدفق: الأولى كـ setDrawing، والتالية تستبدل
     * الكيانات فقط محافظة على العرض والطبقات والعلامات والتحديد، فلا
     * يقفز المشهد أثناء اكتمال الفتح. التجهيز الثقيل ينتظر اللقطة النهائية
     * (final=true) وما قبلها يُرسم بمسح مقيّد LOD من الحدود المسطحة.
     */
    fun setDrawingProgressive(d: Drawing, first: Boolean, final: Boolean) {
        if (first) { setDrawing(d); return }
        val keepVisible = HashMap(visible)
        drawing = d
        for ((n, v) in d.layers) if (n !in keepVisible) visible[n] = v
        shownCache = null
        if (final) startPrep() else { prepGen++; dropGesture() }
        if (autoFit && !userMovedView) post { fit(false) } else invalidate()
        onViewChanged?.invoke()
    }
    private fun updateFitScale() {
        if (width > 0 && height > 0) fitScaleCached = fitScale(fitBounds(), width, height) }
    // ---- طبقات: إظهار/تجميد/قفل/عزل/لون ----
    fun setLayerVisible(n: String, v: Boolean) { visible[n] = v; shownCache = null; dropGesture(); rebuildFlagsAndColors(); invalidate(); scheduleGestureCapture() }
    fun isLayerVisible(n: String) = visible[n] != false
    fun isFrozen(n: String) = n in frozen
    fun setFrozen(n: String, v: Boolean) { if (v) frozen.add(n) else frozen.remove(n); shownCache = null; dropGesture(); rebuildFlagsAndColors(); invalidate(); scheduleGestureCapture() }
    fun isLocked(n: String) = n in locked
    fun setLocked(n: String, v: Boolean) { if (v) locked.add(n) else locked.remove(n); invalidate() }
    /** طبقة ظاهرة فعلًا: غير مخفية وغير مجمدة (المجمدة تُستبعد من القياس والانجذاب والتحديد). */
    fun isShown(n: String) = visible[n] != false && n !in frozen
    fun allLayers(v: Boolean) { visible.keys.forEach { visible[it] = v }
        if (v) frozen.clear(); shownCache = null; dropGesture(); rebuildFlagsAndColors(); invalidate(); scheduleGestureCapture() }
    fun isolateLayer(n: String) { visible.keys.forEach { visible[it] = it == n }
        frozen.remove(n); shownCache = null; dropGesture(); rebuildFlagsAndColors(); invalidate(); scheduleGestureCapture() }
    fun layerColorAci(n: String): Int = colorOverride[n] ?: drawing?.layerColors?.get(n) ?: 7
    fun cycleLayerColor(n: String): Int { val palette = listOf(1,2,3,4,5,6,8,9,7)
        val next = palette[(palette.indexOf(layerColorAci(n)) + 1).mod(palette.size)]
        colorOverride[n] = next; dropGesture(); rebuildFlagsAndColors(); invalidate(); scheduleGestureCapture(); return next }
    fun aciColor(n: Int): Int = aci(n)
    // ---- تاريخ العلامات: لقطات كاملة (تراجع/إعادة لكل تحرير) ----
    private fun pushHistory() { undoStack.add(overlays.map { it.copy(pts = ArrayList(it.pts)) })
        if (undoStack.size > 50) undoStack.removeAt(0); redoStack.clear()
        onHistoryChanged?.invoke() }
    fun undo() { if (undoStack.isNotEmpty()) {
        redoStack.add(overlays.map { it.copy(pts = ArrayList(it.pts)) })
        overlays.clear(); overlays.addAll(undoStack.removeAt(undoStack.lastIndex))
        selectedOverlay = -1; invalidate(); onHistoryChanged?.invoke(); onMarksChanged?.invoke()
        onSelectionChanged?.invoke() } }
    fun redo() { if (redoStack.isNotEmpty()) {
        undoStack.add(overlays.map { it.copy(pts = ArrayList(it.pts)) })
        overlays.clear(); overlays.addAll(redoStack.removeAt(redoStack.lastIndex))
        selectedOverlay = -1; invalidate(); onHistoryChanged?.invoke(); onMarksChanged?.invoke()
        onSelectionChanged?.invoke() } }
    fun canUndo() = undoStack.isNotEmpty(); fun canRedo() = redoStack.isNotEmpty()
    fun clearOverlays() { if (overlays.isEmpty()) return; pushHistory()
        overlays.clear(); selectedOverlay = -1; pts.clear(); lastMeasure = null
        invalidate(); onMarksChanged?.invoke(); onSelectionChanged?.invoke() }
    fun addOverlay(o: Overlay) { pushHistory(); overlays.add(o)
        selectedOverlay = overlays.lastIndex; invalidate(); onMarksChanged?.invoke()
        onSelectionChanged?.invoke() }
    /** استعادة علامات محفوظة تلقائيًا دون إدخالها في تاريخ التراجع. */
    fun restoreOverlays(list: List<Overlay>) { overlays.clear(); overlays.addAll(list)
        selectedOverlay = -1; invalidate(); onSelectionChanged?.invoke() }
    fun addOverlaysBatch(list: List<Overlay>) { if (list.isEmpty()) return; pushHistory()
        overlays.addAll(list); selectedOverlay = overlays.lastIndex; invalidate()
        onMarksChanged?.invoke(); onSelectionChanged?.invoke() }
    fun selectedMark(): Overlay? = overlays.getOrNull(selectedOverlay)
    /** استبدال العلامة المحددة بنسخة محولة (قابل للتراجع). */
    fun replaceSelected(o: Overlay) { if (selectedOverlay !in overlays.indices) return
        pushHistory(); overlays[selectedOverlay] = o; invalidate(); onMarksChanged?.invoke()
        onSelectionChanged?.invoke() }
    fun deleteSelected() { if (selectedOverlay !in overlays.indices) return
        pushHistory(); overlays.removeAt(selectedOverlay); selectedOverlay = -1; invalidate()
        onMarksChanged?.invoke(); onSelectionChanged?.invoke() }
    fun selectOverlay(i: Int) { selectedOverlay = i; invalidate(); onSelectionChanged?.invoke() }
    /** ملاءمة مرئية ذكية افتراضيًا؛ all=true ملاءمة كل الكيانات بما فيها الشواذ. */
    fun fit(animate: Boolean = true, all: Boolean = false) {
        if (drawing == null || width == 0 || height == 0) return
        val b = if (all) currentBounds() else fitBounds()
        val ns = clampScale(fitScale(b, width, height), fitScale(b, width, height),
            extent(), drawing?.units ?: ""); fitScaleCached = ns
        val target = ViewTransform(ns, width / 2.0 - ((b[0] + b[2]) / 2 - originX) * ns,
            height / 2.0 + ((b[1] + b[3]) / 2 - originY) * ns, originX, originY)
        val wasFitted = hasFitted; hasFitted = true
        if (animate && wasFitted) animateTo(target) else applyTransform(target) }
    /** تكبير/تصغير بزر حول مركز الشاشة (أو نقطة معطاة)، بحدود المقياس. */
    fun zoomBy(factor: Double, fx: Double = width / 2.0, fy: Double = height / 2.0) {
        if (drawing == null || width == 0) return
        userMovedView = true
        updateFitScale(); val (lo, hi) = limits()
        animateTo(transform().zoomAt(fx, fy, factor, lo, hi), 180L) }
    // تحريك سلس للتحويل يُلغى بأي لمس جديد؛ أثناءه LOD/لقطة كالإيماءة
    private var animFrom: ViewTransform? = null; private var animTo: ViewTransform? = null
    private var animStart = 0L; private var animDur = 220L
    private val animRunnable = object : Runnable { override fun run() {
        val from = animFrom; val to = animTo; if (from == null || to == null) return
        val t = ((System.nanoTime() / 1_000_000 - animStart).toDouble() / animDur).coerceIn(0.0, 1.0)
        val e = 1 - (1 - t).pow(3)
        val ns = exp(ln(from.scale) + (ln(to.scale) - ln(from.scale)) * e)
        interacting = t < 1.0
        applyTransform(ViewTransform(ns, from.ox + (to.ox - from.ox) * e,
            from.oy + (to.oy - from.oy) * e, to.originX, to.originY))
        if (t < 1.0) postOnAnimation(this) else {
            animFrom = null; animTo = null; interacting = false
            invalidate(); scheduleGestureCapture() } } }
    private fun animateTo(target: ViewTransform, dur: Long = 240L) {
        if (width == 0 || transform() == target) { applyTransform(target); return }
        removeCallbacks(animRunnable)
        animFrom = transform(); animTo = target; animDur = dur
        animStart = System.nanoTime() / 1_000_000; postOnAnimation(animRunnable) }
    private fun cancelAnimation() { removeCallbacks(animRunnable); animFrom = null; animTo = null }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        dropGesture()
        if (drawing != null && oldw > 0 && oldh > 0 && hasFitted) {
            val cx = wx(oldw / 2f); val cy = wy(oldh / 2f)
            updateFitScale()
            val ns = clampScale(scale, fitScaleCached, extent(), drawing?.units ?: "")
            applyTransform(ViewTransform(ns,
                w / 2.0 - (cx - originX) * ns, h / 2.0 + (cy - originY) * ns, originX, originY))
        } else if (drawing != null && autoFit && !hasFitted) post { fit(false) }
        else updateFitScale()
        scheduleGestureCapture()
        onViewChanged?.invoke() }
    fun focusOn(e: Ent) { highlight = e; selectedEnt = e; selectedOverlay = -1; val b = e.bounds()
        updateFitScale()
        val span = max(b[2] - b[0], b[3] - b[1])
        val want = if (span > 0) min(width, height) / span * 0.5 else scale
        val ns = clampScale(max(scale, want), fitScaleCached, extent(), drawing?.units ?: "")
        animateTo(ViewTransform(ns, width / 2.0 - ((b[0] + b[2]) / 2 - originX) * ns,
            height / 2.0 + ((b[1] + b[3]) / 2 - originY) * ns, originX, originY))
        onStatus(describeOf(e) + " — " + e.layer); onSelectionChanged?.invoke() }
    fun viewCenterScale(): Triple<Double, Double, Double> =
        Triple(wx(width / 2f), wy(height / 2f), scale)
    /** إشارة عرض محفوظة: تحويل واحد متحرك للمركز والمقياس معًا.
     *  قبل 0.10.0 كان gotoXY يبدأ تحريكًا بالمقياس القديم ثم يُكتب
     *  المقياس المحفوظ مباشرة فيدهسه إطار التحريك التالي — ضاع المقياس. */
    fun gotoView(cx: Double, cy: Double, targetScale: Double) {
        if (width == 0 || height == 0 || !cx.isFinite() || !cy.isFinite()) return
        updateFitScale()
        val want = if (targetScale > 0 && targetScale.isFinite()) targetScale else scale
        val ns = clampScale(want, fitScaleCached, extent(), drawing?.units ?: "")
        userMovedView = true
        animateTo(ViewTransform(ns, width / 2.0 - (cx - originX) * ns,
            height / 2.0 + (cy - originY) * ns, originX, originY)) }
    /** ملاءمة حدود معطاة (طبقة/بحث) دون لمس مقياس الملاءمة العام. */
    fun fitToBounds(b: DoubleArray) {
        if (drawing == null || width == 0 || height == 0) return
        if (!b.all { it.isFinite() }) return
        updateFitScale()
        val ns = clampScale(fitScale(b, width, height, 0.9),
            fitScaleCached, extent(), drawing?.units ?: "")
        userMovedView = true
        animateTo(ViewTransform(ns, width / 2.0 - ((b[0] + b[2]) / 2 - originX) * ns,
            height / 2.0 + ((b[1] + b[3]) / 2 - originY) * ns, originX, originY)) }
    fun gotoXY(x: Double, y: Double) { updateFitScale()
        val ns = clampScale(scale, fitScaleCached, extent(), drawing?.units ?: "")
        animateTo(ViewTransform(ns, width / 2.0 - (x - originX) * ns, height / 2.0 + (y - originY) * ns, originX, originY))
        pts.clear(); lastMeasure = MeasurePreview(points = listOf(Pt(x, y)))
        lastMeasureText = "X=${fmtP(x)}  Y=${fmtP(y)}"
        onStatus(lastMeasureText); onPromptChanged?.invoke() }
    private fun sx(x: Double) = (ox + (x - originX) * scale).toFloat()
    private fun sy(y: Double) = (oy - (y - originY) * scale).toFloat()
    private fun wx(px: Float) = originX + (px - ox) / scale
    private fun wy(py: Float) = originY + (oy - py) / scale
    /** رسم المشهد الحالي على لوحة خارجية (PNG/PDF) بمقياس ملاءمة. */
    fun renderTo(c: Canvas, w: Int, h: Int) {
        if (width == 0 || height == 0) { onDraw(c); return }
        c.save(); c.scale(w.toFloat() / width, h.toFloat() / height); onDraw(c); c.restore() }
    /**
     * رسم الكيانات فقط (بلا شبكة/علامات/عدسة) بتحويل ومخازن معطاة:
     * يخدم onDraw على خيط الواجهة والتقاط لقطة الإيماءة على خيط خلفي
     * بالكود نفسه فلا اختلاف بصري. كل البدائيات الشائعة مجمعة بمسارات
     * لكل لون (خطوط/متعددات/دوائر/أقواس/نقاط)، والنصوص من ذاكرة
     * التجهيز (أسطر وعروض وخط) لا split/measureText/contains كل إطار.
     */
    private fun drawEntities(c: Canvas, t: ViewTransform, p: Prep?,
                             flags: BooleanArray, colors: IntArray,
                             hlEnt: Ent?, strong: Boolean, bg: Int, lwf: Float,
                             lod: Boolean, paint: Paint, textPaint: Paint,
                             batch: BatchSet, qbuf: IntArray,
                             vxPx0: Double, vyPx0: Double,
                             vxPx1: Double, vyPx1: Double) {
        val ents = p?.ents ?: currentEntities()
        val flat = p?.flat ?: run {
            val d = drawing
            val fromParser = if (paperSpace) d?.paperBoundsFlat else d?.boundsFlat
            when {
                fromParser != null && fromParser.size == ents.size * 4 -> fromParser
                cachedFlatFor === ents -> cachedFlat!!
                ents.size < 20_000 || prepFailed ->
                    Drawing.flatBoundsOf(ents).also {
                        cachedFlat = it; cachedFlatFor = ents }
                else -> return // تجهيز جارٍ: شبكة فقط حتى لا يتجمد أول إطار
            } }
        val vx0 = t.worldX(vxPx0); val vx1 = t.worldX(vxPx1)
        val vy0 = t.worldY(vyPx1); val vy1 = t.worldY(vyPx0)
        fun sx(x: Double) = (t.ox + (x - t.originX) * t.scale).toFloat()
        fun sy(y: Double) = (t.oy - (y - t.originY) * t.scale).toFloat()
        val useFlags = flags.size == ents.size
        val useColors = colors.size == ents.size
        var count: Int
        var buf = qbuf
        if (p != null && ents.size > 4000) {
            if (buf.size < ents.size) buf = IntArray(ents.size)
            count = p.index.queryInto(buf, vx0, vy0, vx1, vy1)
            if (count < 0) count = 0
        } else {
            if (buf.size < ents.size) buf = IntArray(ents.size)
            count = ents.size
            for (i in 0 until count) buf[i] = i
        }
        // بلا تجهيز بعد (فتح تقدمي/تجهيز جارٍ): سقف صارم حتى لا يتجمد أول إطار
        val stride = lodStride(count, lod || p == null)
        batch.reset()
        var drawPos = 0
        for (vi in 0 until count) {
            val idx = buf[vi]
            if (stride > 1 && (drawPos++ % stride) != 0 && ents[idx] !== hlEnt) continue
            val e = ents[idx]
            if (useFlags) { if (!flags[idx]) continue }
            else if (!layerShownCached(e.layer)) continue
            val o = idx * 4
            if (o + 3 >= flat.size) continue
            if (flat[o+2] < vx0 || flat[o] > vx1 || flat[o+3] < vy0 || flat[o+1] > vy1) continue
            // تقليم مرئي: كيان أصغر من نصف بكسل لا يُرى؛ تخطيه يسرّع الملاءمة
            if (e !== hlEnt && (flat[o+2] - flat[o]) * t.scale < 0.5 &&
                (flat[o+3] - flat[o+1]) * t.scale < 0.5 && e !is PointE) continue
            val hl = e === hlEnt
            paint.color = when { hl -> Color.rgb(255, 180, 0); strong -> Color.BLACK
                useColors -> colors[idx]
                else -> aci(if (e.color == 256 || e.color == 0) layerColorAci(e.layer) else e.color) }
            paint.strokeWidth = (if (hl) 4f else 2f) * lwf
            paint.style = Paint.Style.STROKE; paint.pathEffect = null; paint.shader = null
            textPaint.color = paint.color
            val batched = !hl && !strong
            when (e) {
                is LineE -> if (batched) batch.path(paint.color).apply {
                        moveTo(sx(e.a.x), sy(e.a.y)); lineTo(sx(e.b.x), sy(e.b.y)) }
                    else c.drawLine(sx(e.a.x), sy(e.a.y), sx(e.b.x), sy(e.b.y), paint)
                is CircleE -> { val r = (e.r * t.scale).toFloat()
                    val cx = sx(e.c.x); val cy = sy(e.c.y)
                    when {
                        r < 0.9f && !hl -> if (batched)
                            batch.path(paint.color).addCircle(cx, cy, 1.6f, Path.Direction.CW)
                            else c.drawCircle(cx, cy, 1.6f, paint)
                        e.kind == "دائرة" -> if (batched)
                            batch.path(paint.color, 8).addCircle(cx, cy, r, Path.Direction.CW)
                            else c.drawCircle(cx, cy, r, paint)
                        else -> { var sweep = (e.a1 - e.a0) % 360.0
                            if (sweep <= 0) sweep += 360.0
                            if (batched) { batch.tmpRect.set(cx - r, cy - r, cx + r, cy + r)
                                batch.path(paint.color, 8)
                                    .addArc(batch.tmpRect, -e.a0.toFloat(), -sweep.toFloat()) }
                            else { batch.tmpRect.set(cx - r, cy - r, cx + r, cy + r)
                                c.drawArc(batch.tmpRect, -e.a0.toFloat(), -sweep.toFloat(), false, paint) } }
                    } }
                is PolyE -> {
                    // بناء مباشر في مسار التجميع: لا tmpPath وسيطة ولا addPath ناسخة
                    val path = if (batched) batch.path(paint.color, max(1, e.pts.size / 8))
                        else { batch.tmpPath.reset(); batch.tmpPath }
                    var lastX = Float.NaN; var lastY = Float.NaN; var started = false
                    // تبسيط عند البعد: نقاط شاشة أقرب من 2px لا تغيّر الشكل المرئي
                    val decimate = e.pts.size > 64
                    for (pt in e.pts) { val px = sx(pt.x); val py = sy(pt.y)
                        if (!started) { path.moveTo(px, py); started = true; lastX = px; lastY = py }
                        else if (!decimate ||
                            (px - lastX) * (px - lastX) + (py - lastY) * (py - lastY) >= 4f) {
                            path.lineTo(px, py); lastX = px; lastY = py } }
                    if (e.pts.isNotEmpty()) {
                        val px = sx(e.pts.last().x); val py = sy(e.pts.last().y)
                        if (hypot(px - lastX, py - lastY) >= 0.5f) path.lineTo(px, py)
                        if (e.closed) path.close() }
                    if (!batched) c.drawPath(path, paint) }
                is FillE -> drawFill(c, e, hl, flat, o, t, paint, lwf, lod, strong, batch)
                is MaskE -> { batch.tmpPath.reset()
                    e.pts.forEachIndexed { i, pt -> if (i == 0) batch.tmpPath.moveTo(sx(pt.x), sy(pt.y))
                        else batch.tmpPath.lineTo(sx(pt.x), sy(pt.y)) }
                    batch.tmpPath.close()
                    paint.style = Paint.Style.FILL
                    paint.color = if (strong) Color.WHITE else bg
                    c.drawPath(batch.tmpPath, paint); paint.style = Paint.Style.STROKE }
                is TextE -> { val th = (e.h * t.scale).toFloat()
                    if ((th >= 7f && !lod) || hl) {
                        val textSize = th.coerceIn(10f, 400f)
                        textPaint.textSize = textSize
                        textPaint.textScaleX = e.widthFactor.toFloat().coerceIn(0.2f, 5f)
                        textPaint.textSkewX = -tan(Math.toRadians(e.obliqueDeg)).toFloat()
                        textPaint.typeface = when (p?.textFace?.get(idx)?.toInt() ?: -1) {
                            1 -> Typeface.DEFAULT_BOLD; 2 -> Typeface.MONOSPACE
                            3 -> Typeface.SERIF; 0 -> Typeface.DEFAULT
                            else -> when {
                                e.font.contains("bold", true) || e.style.contains("bold", true) ->
                                    Typeface.DEFAULT_BOLD
                                e.font.contains("mono", true) -> Typeface.MONOSPACE
                                e.font.contains("serif", true) -> Typeface.SERIF
                                else -> Typeface.DEFAULT } }
                        val lines = p?.textLines?.get(idx) ?: e.text.split("\n").toTypedArray()
                        val widths = p?.textWidths?.get(idx)
                        c.save(); c.rotate(-e.rot.toFloat(), sx(e.p.x), sy(e.p.y))
                        for (li in lines.indices) {
                            val line = lines[li]
                            // العرض مخزن عند 100px ويتناسب خطيًا مع الحجم
                            val tw = if (widths != null && li < widths.size)
                                widths[li] * textSize / 100f else textPaint.measureText(line)
                            val dx = when (e.halign) { 1, 4 -> -tw / 2; 2 -> -tw; else -> 0f }
                            val dy = when (e.valign) { 3 -> th; 2 -> th / 2; else -> 0f }
                            c.drawText(line, sx(e.p.x) + dx,
                                sy(e.p.y) + dy + li * th * 1.2f, textPaint) }
                        c.restore()
                        textPaint.textScaleX = 1f; textPaint.textSkewX = 0f
                        textPaint.typeface = Typeface.DEFAULT } }
                is PointE -> if (batched)
                    batch.path(paint.color).addCircle(sx(e.p.x), sy(e.p.y), 4f, Path.Direction.CW)
                    else c.drawCircle(sx(e.p.x), sy(e.p.y), 4f, paint)
            }
        }
        batch.flush(c, paint, 2f * lwf)
    }
    private fun drawGrid(c: Canvas) {
        val minor = if (strongLight) Color.argb(26,0,0,0) else Color.argb(20,120,210,185)
        val major = if (strongLight) Color.argb(52,0,0,0) else Color.argb(44,120,210,185)
        paint.strokeWidth = 1f; paint.pathEffect = null; paint.shader = null
        paint.style = Paint.Style.STROKE
        var i = 0; var gx = (ox % 320).toFloat() - 320
        while (gx < width) { paint.color = if (i % 5 == 0) major else minor
            c.drawLine(gx,0f,gx,height.toFloat(),paint); gx += 64; i++ }
        i = 0; var gy = (oy % 320).toFloat() - 320
        while (gy < height) { paint.color = if (i % 5 == 0) major else minor
            c.drawLine(0f,gy,width.toFloat(),gy,paint); gy += 64; i++ }
        if (!strongLight) {
            paint.color = Color.argb(70, 232, 197, 110); paint.strokeWidth = 1.2f
            val ax = sx(0.0); val ay = sy(0.0)
            if (ax in 0f..width.toFloat()) c.drawLine(ax, 0f, ax, height.toFloat(), paint)
            if (ay in 0f..height.toFloat()) c.drawLine(0f, ay, width.toFloat(), ay, paint) }
    }
    private var bgShader: LinearGradient? = null; private var bgShaderH = 0
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val bmpMatrix = Matrix()
    override fun onDraw(c: Canvas) {
        if (strongLight) c.drawColor(Color.WHITE)
        else if (bgColor == Color.rgb(8, 26, 22)) {
            if (bgShader == null || bgShaderH != height) { bgShaderH = height
                bgShader = LinearGradient(0f, 0f, 0f, height.toFloat(),
                    Color.rgb(10, 34, 29), Color.rgb(6, 20, 17), Shader.TileMode.CLAMP) }
            paint.shader = bgShader; paint.style = Paint.Style.FILL
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = null; paint.style = Paint.Style.STROKE
        } else c.drawColor(bgColor)
        val gb = gestureBmp; val gt = gestureT
        if (gb != null && gt != null && interacting && tool == Tool.NONE && !inLens) {
            val f = (scale / gt.scale).toFloat()
            bmpMatrix.setScale(f / gestureScaleF, f / gestureScaleF)
            bmpMatrix.postTranslate(
                (ox - gt.ox * f).toFloat() - f * gestureMarginX,
                (oy - gt.oy * f).toFloat() - f * gestureMarginY)
            c.drawBitmap(gb, bmpMatrix, bmpPaint)
            if (gridOn) drawGrid(c)
            drawOverlaysAndMeasure(c)
            return
        }
        if (gridOn) drawGrid(c)
        drawing ?: return
        if (queryBuf.size < currentEntities().size)
            queryBuf = IntArray(currentEntities().size)
        drawEntities(c, transform(), prepFor(paperSpace), shownFlags, colorArr,
            highlight, strongLight, bgColor, lineWidthFactor, interacting,
            paint, textPaint, uiBatch, queryBuf,
            0.0, 0.0, width.toDouble(), height.toDouble())
        drawOverlaysAndMeasure(c)
    }
    private fun drawOverlaysAndMeasure(c: Canvas) {
        for ((i, o) in overlays.withIndex()) drawOverlay(c, o, i == selectedOverlay)
        // نتيجة قياس مكتملة باقية: خط ونقاط وقيمة (لا تختفي بعد النقطة الثانية)
        lastMeasure?.let { drawMeasure(c, it, lastMeasureText, dashed = false) }
        // معاينة حية أثناء التصويب: خط مطاطي من آخر نقطة إلى المؤشر مع القيمة
        val preview = if (inLens) null else measurePreview(tool, pts, cursorPt)
        if (preview != null && (pts.isNotEmpty() || tool == Tool.AREA))
            drawMeasure(c, preview, liveLabel(preview), dashed = true)
        paint.color = Color.rgb(255,201,92); paint.strokeWidth = 3f * lineWidthFactor
        paint.pathEffect = null
        textPaint.color = paint.color; textPaint.textSize = 34f
        for (p in pts) { c.drawCircle(sx(p.x), sy(p.y), 11f, paint)
            textPaint.style = Paint.Style.FILL
            c.drawCircle(sx(p.x), sy(p.y), 4f, textPaint) }
        if (pts.size >= 2 && tool != Tool.FREEHAND) for (i in 1 until pts.size)
            c.drawLine(sx(pts[i-1].x), sy(pts[i-1].y), sx(pts[i].x), sy(pts[i].y), paint)
        if (tool == Tool.FREEHAND && pts.size >= 2) {
            tmpPath.reset(); pts.forEachIndexed { i, p ->
                if (i == 0) tmpPath.moveTo(sx(p.x), sy(p.y)) else tmpPath.lineTo(sx(p.x), sy(p.y)) }
            c.drawPath(tmpPath, paint) }
        // خط إرشاد قطبي عند قفل الاتجاه على مضاعفات 15° (تقييد اتجاه CAD)
        if (polarOn && pts.isNotEmpty() && cursorPt != null && previewSnap == null && !inLens) {
            val a = pts.last(); val cp = cursorPt!!
            if (a.dist(cp) > 0) {
                val ang = atan2(cp.y - a.y, cp.x - a.x); val step = PI / 12
                if (abs(ang - (ang / step).roundToInt() * step) < 1e-6) {
                    paint.color = Color.argb(110, 45, 212, 168); paint.strokeWidth = 1.6f
                    paint.pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
                    val len = max(width, height).toFloat()
                    val dx = cos(ang).toFloat() * len; val dy = -sin(ang).toFloat() * len
                    c.drawLine(sx(a.x) - dx, sy(a.y) - dy, sx(a.x) + dx, sy(a.y) + dy, paint)
                    paint.pathEffect = null } } }
        // مؤشر تصويب + علامة انجذاب مرئية عند نقطة الانجذاب نفسها
        cursorPt?.let { cp ->
            if (tool != Tool.NONE && tool != Tool.FREEHAND && !inLens) {
                paint.color = Color.rgb(255,201,92); paint.strokeWidth = 2.5f
                val cxp = sx(cp.x); val cyp = sy(cp.y)
                c.drawCircle(cxp, cyp, 13f, paint)
                c.drawLine(cxp - 20f, cyp, cxp - 6f, cyp, paint)
                c.drawLine(cxp + 6f, cyp, cxp + 20f, cyp, paint)
                c.drawLine(cxp, cyp - 20f, cxp, cyp - 6f, paint)
                c.drawLine(cxp, cyp + 6f, cxp, cyp + 20f, paint) } }
        (previewSnap ?: lastSnap)?.let { cand ->
            val nearCursor = cursorPt?.let { cand.pt.dist(it) <= (snapTolPx + 24) / scale } ?: false
            if ((nearCursor || inLens) && tool != Tool.NONE) drawSnapMarker(c, cand) }
        if (magnifierOn && touchPt != null && !inLens &&
            tool != Tool.NONE && tool != Tool.FREEHAND) {
            // عدسة إزاحة فوق الإصبع: مركزها فوق اللمس ومصدر تكبيرها نقطة التصويب
            val src = cursorPt ?: previewSnap?.pt ?: touchPt!!
            val srcX = sx(src.x); val srcY = sy(src.y); val r = 150f
            val cx = touchScreenX.coerceIn(r, max(r, width - r))
            var cy = touchScreenY - r - 36f
            if (cy - r < 0) cy = touchScreenY + r + 36f
            cy = cy.coerceIn(r, max(r, height - r))
            c.save(); val clip = Path(); clip.addCircle(cx, cy, r, Path.Direction.CW); c.clipPath(clip)
            c.translate(cx, cy); c.scale(2.2f, 2.2f); c.translate(-srcX, -srcY)
            inLens = true; onDraw(c); inLens = false; c.restore()
            paint.color = Color.rgb(232,197,110); paint.strokeWidth = 4f
            c.drawCircle(cx, cy, r, paint)
            // علامة النوع في مركز العدسة + تسميته تحتها
            previewSnap?.let { drawSnapMarkerAt(c, cx, cy, it.kind, 17f)
                val label = snapLabelFor?.invoke(it.kind) ?: ""
                if (label.isNotEmpty()) {
                    textPaint.textSize = 34f; textPaint.color = Color.rgb(232,197,110)
                    val tw = textPaint.measureText(label)
                    paint.style = Paint.Style.FILL; paint.color = Color.argb(210, 8, 42, 36)
                    c.drawRoundRect(RectF(cx - tw/2 - 18, cy + r - 6, cx + tw/2 + 18, cy + r + 48),
                        24f, 24f, paint)
                    paint.style = Paint.Style.STROKE
                    c.drawText(label, cx - tw/2, cy + r + 32, textPaint) } }
        }
    }
    /** نص القيمة الحية للمعاينة (يُرسم على اللوحة ويُرسل لشريط الحالة). */
    private fun liveLabel(pv: MeasurePreview): String = when {
        pv.value != null && tool == Tool.ANGLE -> "∠ ${fmtP(pv.value)}°"
        pv.value != null && tool == Tool.AREA && cursorPt != null && pts.size >= 2 ->
            "A=${fmtP(pv.value)}  P=${fmtP(polygonPerimeter(pts + cursorPt!!))}"
        pv.value != null -> pv.prefix + " " + fmtP(pv.value)
        tool == Tool.DRAW_RECT && pts.isNotEmpty() && cursorPt != null ->
            "${fmtP(abs(cursorPt!!.x - pts[0].x))} × ${fmtP(abs(cursorPt!!.y - pts[0].y))}"
        else -> ""
    }
    /** رسم قياس (معاينة متقطعة أو نتيجة ثابتة): خط ونقاط وقيمة في حبة مقروءة. */
    private fun drawMeasure(c: Canvas, pv: MeasurePreview, label: String, dashed: Boolean) {
        val col = if (dashed) Color.rgb(255, 201, 92) else Color.rgb(45, 212, 168)
        if (pv.polygon.size >= 3) {
            tmpPath.reset(); pv.polygon.forEachIndexed { i, p ->
                if (i == 0) tmpPath.moveTo(sx(p.x), sy(p.y)) else tmpPath.lineTo(sx(p.x), sy(p.y)) }
            tmpPath.close()
            paint.style = Paint.Style.FILL; paint.color = Color.argb(38, 255, 201, 92)
            c.drawPath(tmpPath, paint); paint.style = Paint.Style.STROKE }
        paint.color = col; paint.strokeWidth = 3.5f * lineWidthFactor
        paint.pathEffect = if (dashed) DashPathEffect(floatArrayOf(14f, 10f), 0f) else null
        for ((a, b) in pv.segments) c.drawLine(sx(a.x), sy(a.y), sx(b.x), sy(b.y), paint)
        pv.circleCenter?.let { c.drawCircle(sx(it.x), sy(it.y),
            (pv.circleRadius * scale).toFloat(), paint) }
        paint.pathEffect = null
        // قوس الزاوية عند الرأس
        pv.angleVertex?.let { v ->
            if (pv.points.size >= 3) {
                val a = pv.points[0]; val b = pv.points[2]; val r = 52f
                val start = Math.toDegrees(atan2(-(a.y - v.y), a.x - v.x)).toFloat()
                var sweep = (Math.toDegrees(atan2(-(b.y - v.y), b.x - v.x)).toFloat() - start) % 360f
                if (sweep > 180f) sweep -= 360f; if (sweep < -180f) sweep += 360f
                tmpRect.set(sx(v.x) - r, sy(v.y) - r, sx(v.x) + r, sy(v.y) + r)
                c.drawArc(tmpRect, start, sweep, false, paint) } }
        for (p in pv.points) { c.drawCircle(sx(p.x), sy(p.y), 10f, paint)
            textPaint.style = Paint.Style.FILL; textPaint.color = col
            c.drawCircle(sx(p.x), sy(p.y), 3.5f, textPaint) }
        if (label.isNotEmpty() && pv.points.isNotEmpty() && !inLens) {
            // موضع الحبة: منتصف أطول قطعة أو مركز النقاط، مزاحة عن الخط
            val anchorPt = if (pv.segments.isNotEmpty())
                pv.segments.maxByOrNull { it.first.dist(it.second) }!!
                    .let { Pt((it.first.x + it.second.x) / 2, (it.first.y + it.second.y) / 2) }
                else Pt(pv.points.map { it.x }.average(), pv.points.map { it.y }.average())
            textPaint.textSize = 36f; textPaint.color = Color.rgb(255, 224, 150)
            val tw = textPaint.measureText(label)
            val lx = (sx(anchorPt.x) - tw / 2).coerceIn(8f, max(8f, width - tw - 8f))
            val ly = (sy(anchorPt.y) - 26f).coerceIn(52f, max(52f, height - 14f))
            paint.style = Paint.Style.FILL; paint.color = Color.argb(225, 8, 42, 36)
            c.drawRoundRect(RectF(lx - 16f, ly - 40f, lx + tw + 16f, ly + 12f), 24f, 24f, paint)
            paint.style = Paint.Style.STROKE
            c.drawText(label, lx, ly, textPaint) }
    }
    /** رمز شكل مختلف لكل نوع انجذاب عند نقطة الانجذاب. */
    private fun drawSnapMarker(c: Canvas, cand: SnapCandidate) =
        drawSnapMarkerAt(c, sx(cand.pt.x), sy(cand.pt.y), cand.kind, 15f)
    private fun drawSnapMarkerAt(c: Canvas, x: Float, y: Float, kind: SnapKind, h: Float) {
        paint.color = Color.rgb(45,212,168); paint.strokeWidth = 3.5f
        textPaint.color = paint.color
        when (kind) {
            SnapKind.END -> c.drawRect(x-h, y-h, x+h, y+h, paint)
            SnapKind.MID -> { val p = Path(); p.moveTo(x, y-h); p.lineTo(x+h, y+h)
                p.lineTo(x-h, y+h); p.close(); c.drawPath(p, paint) }
            SnapKind.CENTER -> { c.drawCircle(x, y, h, paint)
                textPaint.style = Paint.Style.FILL; c.drawCircle(x, y, 4f, textPaint) }
            SnapKind.INTERSECTION -> { c.drawLine(x-h, y-h, x+h, y+h, paint)
                c.drawLine(x-h, y+h, x+h, y-h, paint) }
            SnapKind.PERP -> { c.drawLine(x-h, y+h, x-h, y-h, paint)
                c.drawLine(x-h, y-h, x+h, y-h, paint)
                c.drawRect(x-h, y-h, x-h*0.35f, y-h*0.35f, paint) }
            SnapKind.TANGENT -> { c.drawCircle(x, y+h*0.35f, h*0.75f, paint)
                c.drawLine(x-h, y-h*0.4f, x+h, y-h*0.4f, paint) }
            SnapKind.GRID -> { c.drawLine(x-h, y, x+h, y, paint)
                c.drawLine(x, y-h, x, y+h, paint) }
        }
    }
    /** تعبئة HATCH (صلب/تدرج/نمط مقصوص بالحدود والجزر): حدود من flat الجاهزة (لا e.bounds() كل إطار)، وخطوط
     *  نمط بسقف مرئي: تباعد فعّال لا يرسم أكثر من ~240 خطًا للتعريف،
     *  وأثناء الإيماءة تعبئة خفيفة بلا تدرج/نمط حتى الاستقرار. */
    private fun drawFill(c: Canvas, e: FillE, hl: Boolean, flat: DoubleArray, o: Int,
                         t: ViewTransform, paint: Paint, lwf: Float, lod: Boolean,
                         strong: Boolean, batch: BatchSet) {
        fun sx(x: Double) = (t.ox + (x - t.originX) * t.scale).toFloat()
        fun sy(y: Double) = (t.oy - (y - t.originY) * t.scale).toFloat()
        val path = batch.tmpPath; path.reset(); path.fillType = Path.FillType.EVEN_ODD
        for (loop in e.paths) {
            loop.forEachIndexed { i, pt ->
                if (i == 0) path.moveTo(sx(pt.x), sy(pt.y))
                else path.lineTo(sx(pt.x), sy(pt.y)) }
            path.close() }
        val base = if (e.trueColor != 0) Color.rgb(
            (e.trueColor shr 16) and 255, (e.trueColor shr 8) and 255,
            e.trueColor and 255) else paint.color
        val b0 = flat[o]; val b1 = flat[o+1]; val b2 = flat[o+2]; val b3 = flat[o+3]
        paint.style = Paint.Style.FILL
        when {
            lod -> { paint.color = Color.argb(40, Color.red(base), Color.green(base),
                    Color.blue(base)); c.drawPath(path, paint) }
            e.fillKind == "gradient" -> {
                val cols = if (e.gradientRgb.size >= 2) e.gradientRgb.map {
                    Color.rgb((it shr 16) and 255, (it shr 8) and 255, it and 255)
                }.toIntArray() else intArrayOf(base, Color.WHITE)
                val a = Math.toRadians(e.gradientAngleDeg)
                paint.shader = LinearGradient(sx(b0), sy(b1),
                    sx(b0 + cos(a) * (b2 - b0)), sy(b1 + sin(a) * (b3 - b1)),
                    cols, null, Shader.TileMode.CLAMP)
                c.drawPath(path, paint); paint.shader = null }
            e.fillKind == "pattern" -> {
                paint.color = Color.argb(28, Color.red(base), Color.green(base),
                    Color.blue(base))
                c.drawPath(path, paint)
                c.save(); c.clipPath(path)
                paint.style = Paint.Style.STROKE; paint.color = base
                paint.strokeWidth = 1.4f * lwf
                val defs = e.defLines.ifEmpty { listOf(
                    HatchDefLine(e.angleDeg, Pt(0.0, 0.0),
                        Pt(0.0, max(e.scale, 0.001)), emptyList())) }
                val diag = hypot(b2 - b0, b3 - b1)
                for (dl in defs) {
                    var spacing = hypot(dl.offset.x, dl.offset.y)
                        .let { if (it > 0) it else max(e.scale, 0.001) }
                    if (spacing * t.scale < 3.0) continue
                    // سقف خطوط: نمط أكثف يُرسم بتباعد مضاعف لا آلاف الخطوط
                    val rawK = (diag / spacing).toInt() + 1
                    if (rawK > 240) spacing *= (rawK + 239) / 240
                    val a = Math.toRadians(dl.angleDeg)
                    val dx = cos(a); val dy = sin(a)
                    val nx = -dy; val ny = dx
                    val cx = (b0 + b2) / 2; val cy = (b1 + b3) / 2
                    var k = -((diag / spacing).toInt() + 1)
                    val kmax = (diag / spacing).toInt() + 1
                    while (k <= kmax) {
                        val ox = cx + nx * k * spacing
                        val oy = cy + ny * k * spacing
                        c.drawLine(sx(ox - dx * diag), sy(oy - dy * diag),
                            sx(ox + dx * diag), sy(oy + dy * diag), paint)
                        k++ } }
                c.restore() }
            else -> { paint.color = Color.argb(e.alpha.coerceIn(0, 255),
                    Color.red(base), Color.green(base), Color.blue(base))
                c.drawPath(path, paint) }
        }
        path.fillType = Path.FillType.WINDING
        paint.style = Paint.Style.STROKE
        if (hl) { paint.color = Color.rgb(255, 180, 0); c.drawPath(path, paint) }
    }
    private fun drawOverlay(c: Canvas, o: Overlay, selected: Boolean = false) {
        paint.color = if (selected) Color.rgb(255,201,92) else Color.rgb(45,212,168)
        paint.strokeWidth = (if (selected) 5f else 3f) * lineWidthFactor
        textPaint.color = paint.color; textPaint.textSize = 36f
        when (o.kind) {
            "line","dim","free","leader","revcloud","dimarc","dimdia","dimcoord" -> { for (i in 1 until o.pts.size)
                    c.drawLine(sx(o.pts[i-1].x), sy(o.pts[i-1].y), sx(o.pts[i].x), sy(o.pts[i].y), paint)
                if (o.text.isNotEmpty() && o.pts.size >= 2) {
                    val a = o.pts.first(); val b = o.pts.last()
                    c.drawText(o.text, sx((a.x+b.x)/2)+8, sy((a.y+b.y)/2)-8, textPaint) } }
            "dimlin" -> if (o.pts.size >= 4) {
                c.drawLine(sx(o.pts[0].x), sy(o.pts[0].y), sx(o.pts[2].x), sy(o.pts[2].y), paint)
                c.drawLine(sx(o.pts[1].x), sy(o.pts[1].y), sx(o.pts[3].x), sy(o.pts[3].y), paint)
                c.drawLine(sx(o.pts[2].x), sy(o.pts[2].y), sx(o.pts[3].x), sy(o.pts[3].y), paint)
                for (p in listOf(o.pts[2], o.pts[3])) c.drawCircle(sx(p.x), sy(p.y), 6f, paint)
                val mx = (sx(o.pts[2].x) + sx(o.pts[3].x)) / 2; val my = (sy(o.pts[2].y) + sy(o.pts[3].y)) / 2
                c.drawText(o.text, mx + 8, my - 8, textPaint) }
            "circle" -> if (o.pts.size >= 2) c.drawCircle(sx(o.pts[0].x), sy(o.pts[0].y),
                (o.pts[0].dist(o.pts[1]) * scale).toFloat(), paint)
            "rect" -> if (o.pts.size >= 2) c.drawRect(min(sx(o.pts[0].x),sx(o.pts[1].x)), min(sy(o.pts[0].y),sy(o.pts[1].y)),
                max(sx(o.pts[0].x),sx(o.pts[1].x)), max(sy(o.pts[0].y),sy(o.pts[1].y)), paint)
            "leader","arrow" -> { for (i in 1 until o.pts.size)
                    c.drawLine(sx(o.pts[i-1].x), sy(o.pts[i-1].y), sx(o.pts[i].x), sy(o.pts[i].y), paint)
                if (o.pts.size >= 2) { val a = o.pts[0]; val b = o.pts[1]
                    val ang = atan2(sy(b.y) - sy(a.y), sx(b.x) - sx(a.x))
                    for (da in listOf(2.7, -2.7))
                        c.drawLine(sx(a.x), sy(a.y),
                            sx(a.x) + 26f * cos(ang + da).toFloat(),
                            sy(a.y) + 26f * sin(ang + da).toFloat(), paint) }
                if (o.text.isNotEmpty() && o.pts.isNotEmpty())
                    c.drawText(o.text, sx(o.pts.last().x) + 10, sy(o.pts.last().y), textPaint) }
            "revcloud" -> { tmpPath.reset()
                o.pts.forEachIndexed { i, pt -> if (i == 0) tmpPath.moveTo(sx(pt.x), sy(pt.y))
                    else tmpPath.lineTo(sx(pt.x), sy(pt.y)) }
                tmpPath.close(); c.drawPath(tmpPath, paint) }
            "dimarc","dimdia","dimcoord" -> { for (i in 1 until o.pts.size)
                    c.drawLine(sx(o.pts[i-1].x), sy(o.pts[i-1].y), sx(o.pts[i].x), sy(o.pts[i].y), paint)
                if (o.text.isNotEmpty() && o.pts.isNotEmpty())
                    c.drawText(o.text, sx(o.pts.last().x) + 10, sy(o.pts.last().y) - 10, textPaint) }
            "text","note" -> if (o.pts.isNotEmpty()) { c.drawCircle(sx(o.pts[0].x), sy(o.pts[0].y), 7f, paint)
                c.drawText(o.text, sx(o.pts[0].x)+12, sy(o.pts[0].y), textPaint) }
        }
        if (selected) { paint.strokeWidth = 3f
            for (p in o.pts) c.drawRect(sx(p.x)-9, sy(p.y)-9, sx(p.x)+9, sy(p.y)+9, paint) }
    }
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                interacting = true; userMovedView = true
                cancelAnimation(); stopFling()
                activePointerId = ev.getPointerId(0)
                lastX = ev.x; lastY = ev.y; downX = ev.x; downY = ev.y
                downTime = System.currentTimeMillis(); moved = false
                multiTouch = false; panOnlyUntilUp = false
                touchScreenX = ev.x; touchScreenY = ev.y
                touchPt = Pt(wx(ev.x), wy(ev.y))
                velocityTracker?.recycle()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(ev) }
                if (tool == Tool.FREEHAND) { pts.clear(); pts.add(snapPt(touchPt!!)) }
                else if (tool != Tool.NONE) updateAim(ev.x, ev.y, force = true)
                invalidate() }
            MotionEvent.ACTION_POINTER_DOWN -> {
                interacting = true; userMovedView = true
                // إصبع ثانٍ = قرص/تحريك: لا نقر ولا وضع نقطة عند الرفع
                multiTouch = true; moved = true; cursorPt = null; previewSnap = null
                var cx = 0f; var cy = 0f
                for (i in 0 until ev.pointerCount) { cx += ev.getX(i); cy += ev.getY(i) }
                prevCentroidX = cx / ev.pointerCount; prevCentroidY = cy / ev.pointerCount
                onLiveValue?.invoke(null)
                if (tool == Tool.FREEHAND) finishFreehand()
                invalidate() }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                val idx = ev.findPointerIndex(activePointerId)
                if (idx < 0) return true
                val x = ev.getX(idx); val y = ev.getY(idx)
                touchScreenX = x; touchScreenY = y
                if (hypot(x - downX, y - downY) > touchSlop) moved = true
                when {
                    scaleDetector.isInProgress && ev.pointerCount == 1 -> { /* تكبير سريع بيد واحدة */ }
                    ev.pointerCount > 1 -> {
                        // تحريك بإصبعين بمركز ثقلهما حتى لو لم تتغير المسافة بينهما
                        var cx = 0f; var cy = 0f
                        for (i in 0 until ev.pointerCount) { cx += ev.getX(i); cy += ev.getY(i) }
                        cx /= ev.pointerCount; cy /= ev.pointerCount
                        val pcx = prevCentroidX; val pcy = prevCentroidY
                        if (pcx != null && pcy != null) {
                            updateFitScale()
                            applyTransform(clampPan(transform().panned(
                                (cx - pcx).toDouble(), (cy - pcy).toDouble()),
                                currentBounds(), width, height)) }
                        prevCentroidX = cx; prevCentroidY = cy }
                    tool == Tool.FREEHAND -> {
                        touchPt = Pt(wx(x), wy(y))
                        val last = pts.lastOrNull()
                        // نقطة كل 3px شاشة على الأقل وسقف نقاط: خط سلس بلا انفجار
                        if (last == null || hypot(sx(last.x) - x, sy(last.y) - y) >= 3f) {
                            if (pts.size < 6000) pts.add(touchPt!!) }
                        invalidate() }
                    tool != Tool.NONE && !panOnlyUntilUp -> {
                        // أثناء أداة: السحب تصويب (خط مطاطي حي) لا تحريك عرض؛
                        // التحريك بإصبعين أو أزرار التكبير، والرفع يضع النقطة
                        touchPt = Pt(wx(x), wy(y)); updateAim(x, y); invalidate() }
                    else -> {
                        // وضع التحديد (أو بقية إصبع بعد قرص): سحب = تحريك بحدود
                        if (moved) {
                            updateFitScale()
                            applyTransform(clampPan(
                                transform().panned((x - lastX).toDouble(), (y - lastY).toDouble()),
                                currentBounds(), width, height)) }
                        touchPt = Pt(wx(x), wy(y)); updatePreview() }
                }
                lastX = x; lastY = y }
            MotionEvent.ACTION_POINTER_UP -> {
                // بقي إصبع بعد قرص: أكمل تحريكًا منه بلا قفزة وبلا نقر عند الرفع
                panOnlyUntilUp = true; moved = true
                prevCentroidX = null; prevCentroidY = null
                val upId = ev.getPointerId(ev.actionIndex)
                if (upId == activePointerId) {
                    val remain = if (ev.actionIndex == 0) 1 else 0
                    if (remain < ev.pointerCount) {
                        activePointerId = ev.getPointerId(remain)
                        lastX = ev.getX(remain); lastY = ev.getY(remain) } } }
            MotionEvent.ACTION_UP -> {
                settleSoon()
                val wasMulti = multiTouch || panOnlyUntilUp
                touchPt = null; previewSnap = null; cursorPt = null
                onLiveValue?.invoke(null)
                velocityTracker?.addMovement(ev)
                when {
                    tool == Tool.FREEHAND && !wasMulti -> finishFreehand()
                    wasMulti -> { /* نهاية قرص/تحريك بإصبعين: لا وضع نقطة */ }
                    tool != Tool.NONE -> tap(ev.x, ev.y) // تصويب بالسحب والرفع يضع، أو نقر
                    !moved && System.currentTimeMillis() - downTime < 600 -> {
                        // نقر مزدوج في وضع التحديد: تكبير حول النقر أو ملاءمة
                        val now = System.currentTimeMillis()
                        if (now - lastTapTime < 320 &&
                            hypot(ev.x - lastTapX, ev.y - lastTapY) < 64f && drawing != null) {
                            lastTapTime = 0L; updateFitScale()
                            if (doubleTapAction(scale, fitScaleCached, limits().second) == DoubleTapAction.FIT) fit()
                            else zoomBy(3.0, ev.x.toDouble(), ev.y.toDouble())
                        } else { lastTapTime = now; lastTapX = ev.x; lastTapY = ev.y
                            tap(ev.x, ev.y) } }
                    moved -> { // قصور بعد سحب سريع
                        velocityTracker?.computeCurrentVelocity(1000)
                        val vx = velocityTracker?.xVelocity?.toDouble() ?: 0.0
                        val vy = velocityTracker?.yVelocity?.toDouble() ?: 0.0
                        val speed = hypot(vx, vy)
                        if (speed > 320.0) {
                            val cap = min(1.0, 4000.0 / speed) // سقف سرعة قصور
                            flingVx = vx * cap; flingVy = vy * cap
                            flingLastNs = System.nanoTime()
                            postOnAnimation(flingRunnable) } }
                }
                velocityTracker?.recycle(); velocityTracker = null
                activePointerId = -1; multiTouch = false; panOnlyUntilUp = false
                invalidate() }
            MotionEvent.ACTION_CANCEL -> {
                interacting = false
                touchPt = null; previewSnap = null; cursorPt = null
                if (tool == Tool.FREEHAND) pts.clear()
                onLiveValue?.invoke(null)
                velocityTracker?.recycle(); velocityTracker = null
                activePointerId = -1; multiTouch = false; panOnlyUntilUp = false
                invalidate() }
        }
        return true
    }
    private fun finishFreehand() {
        if (pts.size > 2) {
            val screen = pts.map { Pt(sx(it.x).toDouble(), sy(it.y).toDouble()) }
            val keep = decimateScreenPoints(screen, 2.0)
            val simplified = if (keep.size == pts.size) ArrayList(pts)
                else keep.map { Pt(wx(it.x.toFloat()), wy(it.y.toFloat())) }
            if (!isLocked(activeMarkLayer))
                addOverlay(Overlay("free", simplified, layer = activeMarkLayer)) }
        pts.clear(); onPromptChanged?.invoke() }
    /** تحويم قلم/فأرة: معاينة حية بلا لمس؛ عجلة فأرة: تكبير حول المؤشر. */
    override fun onHoverEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_HOVER_ENTER ->
                if (tool != Tool.NONE && tool != Tool.FREEHAND) {
                    touchScreenX = ev.x; touchScreenY = ev.y
                    touchPt = Pt(wx(ev.x), wy(ev.y)); updateAim(ev.x, ev.y); invalidate() }
            MotionEvent.ACTION_HOVER_EXIT -> {
                cursorPt = null; previewSnap = null; touchPt = null
                onLiveValue?.invoke(null); invalidate() }
        }
        return super.onHoverEvent(ev)
    }
    override fun onGenericMotionEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_SCROLL && drawing != null) {
            val axis = ev.getAxisValue(MotionEvent.AXIS_VSCROLL)
            if (axis != 0f) { cancelAnimation()
                updateFitScale(); val (lo, hi) = limits()
                applyTransform(transform().zoomAt(ev.x.toDouble(), ev.y.toDouble(),
                    exp(-axis.toDouble() * 0.18), lo, hi)); return true } }
        return super.onGenericMotionEvent(ev)
    }
    /** تحديث نقطة التصويب: انجذاب مخنوق زمنيًا + قيمة حية لشريط الحالة. */
    private fun updateAim(px: Float, py: Float, force: Boolean = false) {
        val raw = Pt(wx(px), wy(py)); touchPt = raw
        if (force) lastPreviewMs = 0L
        updatePreview()
        val snap = previewSnap
        cursorPt = if (snap != null && snap.pt.dist(raw) <= snapTolPx / scale) snap.pt
            else polarAdjust(raw)
        val pv = measurePreview(tool, pts, cursorPt)
        val label = pv?.let { liveLabel(it) } ?: ""
        onLiveValue?.invoke(label.ifEmpty { null })
    }
    private fun polarAdjust(p: Pt): Pt {
        if (!polarOn || pts.isEmpty()) return p
        val a = pts.last(); val ang = atan2(p.y - a.y, p.x - a.x)
        val step = PI / 12; val snapped = (ang / step).roundToInt() * step
        if (abs(ang - snapped) >= 0.06) return p
        val len = a.dist(p); return Pt(a.x + len * cos(snapped), a.y + len * sin(snapped))
    }
    /** فهارس كيانات قرب نقطة عبر الفهرس المكاني؛ مسح حدود مسطحة احتياطيًا
     *  قبل جاهزية التجهيز. كان الانجذاب/التحديد يمسحان كل كيانات الرسم
     *  (500k) عند كل حركة إصبع مخنوقة وكل نقرة. */
    private fun nearbyIndices(w: Pt, tol: Double): IntArray {
        val ents = currentEntities()
        val p = prepFor(paperSpace)
        if (p != null) {
            if (queryBuf.size < ents.size) queryBuf = IntArray(ents.size)
            val n = p.index.queryInto(queryBuf, w.x - tol, w.y - tol, w.x + tol, w.y + tol)
            return if (n < 0) IntArray(0) else queryBuf.copyOf(n)
        }
        val flat = flatBounds()
        val out = ArrayList<Int>()
        for (i in ents.indices) { val o = i * 4
            if (o + 3 < flat.size && w.x >= flat[o] - tol && w.x <= flat[o+2] + tol &&
                w.y >= flat[o+1] - tol && w.y <= flat[o+3] + tol) out.add(i) }
        return out.toIntArray()
    }
    private fun resolveAt(w: Pt): SnapCandidate? {
        if (drawing == null || !snapOn) return null
        val tol = snapTolPx / scale
        // ترشيح مسبق بحدود مخزنة: لا مسح كيانات الرسم كله عند كل حركة إصبع
        val ents = currentEntities()
        val shown = ArrayList<Ent>()
        for (i in nearbyIndices(w, tol))
            if (layerShownCached(ents[i].layer)) shown.add(ents[i])
        val cands = snapCandidates(shown, w, pts.lastOrNull(), tol, snapOpts).toMutableList()
        if (snapOpts.grid && gridOn) {
            val step = 64.0 / scale
            val offset = Pt(originX - (ox - ox % 64) / scale, originY + (oy - oy % 64) / scale)
            gridCandidate(w, step, offset)?.let { cands.add(it) }
        }
        return resolveSnap(cands, w, tol)
    }
    private var lastPreviewMs = 0L
    private fun updatePreview() {
        val tp = touchPt ?: run { previewSnap = null; return }
        val now = System.currentTimeMillis()
        if (now - lastPreviewMs < 40) return // خنق: لا حل انجذاب لكل حدث حركة
        lastPreviewMs = now
        val cand = if (tool == Tool.NONE || tool == Tool.FREEHAND) null else resolveAt(tp)
        val kindChanged = cand?.kind != previewSnap?.kind
        previewSnap = cand
        lastSnap = cand
        if (kindChanged) onPromptChanged?.invoke()
    }
    private fun snapPt(w: Pt): Pt {
        val cand = resolveAt(w)
        lastSnap = cand; previewSnap = cand
        return cand?.pt ?: polarAdjust(w)
    }
    /** إدخال رقمي ديناميكي أثناء الأداة: طول أو طول<زاوية أو @dx,dy أو x,y. */
    fun submitDynamic(text: String): Boolean {
        if (drawing == null || tool == Tool.NONE || tool == Tool.FREEHAND) return false
        val from = pts.lastOrNull()
        val cur = touchPt ?: previewSnap?.pt
        val dir = if (from != null && cur != null && cur.dist(from) > 1e-12)
            Math.toDegrees(atan2(cur.y - from.y, cur.x - from.x)) else null
        val dist = if (from != null && cur != null) from.dist(cur) else null
        val p = parseDynamicInput(text, from, dir, dist) ?: return false
        lastSnap = null
        tapWorld(p)
        return true
    }
    /** Esc: يلغي اعتراضًا/خطوة جارية ثم الأداة؛ يعيد true إن استهلك شيئًا. */
    fun cancelStep(): Boolean {
        when {
            tapInterceptor != null -> tapInterceptor = null
            pts.isNotEmpty() -> pts.clear()
            lastMeasure != null -> lastMeasure = null
            tool != Tool.NONE -> tool = Tool.NONE
            else -> return false
        }
        lastSnap = null; previewSnap = null; cursorPt = null
        onLiveValue?.invoke(null); invalidate(); onPromptChanged?.invoke()
        return true
    }
    /** إنهاء قياس مساحة بالنقاط الحالية (زر إتمام ظاهر بدل لمس النقطة الأولى فقط). */
    fun finishArea(): Boolean {
        if (tool != Tool.AREA || pts.size < 3) return false
        val poly = ArrayList(pts)
        lastMeasure = MeasurePreview(points = poly, polygon = poly,
            segments = poly.indices.map { poly[it] to poly[(it + 1) % poly.size] })
        lastMeasureText = "A=${fmtP(polygonArea(poly))}  P=${fmtP(polygonPerimeter(poly))}"
        onStatus(lastMeasureText); pts.clear(); cursorPt = null
        invalidate(); onPromptChanged?.invoke(); return true }
    fun canFinishArea(): Boolean = tool == Tool.AREA && pts.size >= 3
    fun deselect() { selectedOverlay = -1; highlight = null; selectedEnt = null
        invalidate(); onSelectionChanged?.invoke() }
    private fun nearestEnt(w: Pt): Ent? { var best: Ent?=null; var bd=snapTolPx/scale
        val ents = currentEntities()
        for (i in nearbyIndices(w, bd)) { val e = ents[i]
            if (!layerShownCached(e.layer)) continue
            val dd=distTo(e,w); if (dd<bd){bd=dd;best=e} }
        return best }
    private fun nearestOverlay(w: Pt): Int { var best=-1; var bd=snapTolPx/scale
        for ((i,o) in overlays.withIndex()) { val dd = overlayDist(o,w)
            if (dd<bd){bd=dd;best=i} }
        return best }
    private fun overlayDist(o: Overlay, w: Pt): Double = when (o.kind) {
        "circle" -> if (o.pts.size>=2) abs(w.dist(o.pts[0]) - o.pts[0].dist(o.pts[1])) else 1e18
        "rect" -> if (o.pts.size>=2) { val a=o.pts[0]; val b=o.pts[1]
            listOf(Pt(a.x,a.y) to Pt(b.x,a.y), Pt(b.x,a.y) to Pt(b.x,b.y),
                   Pt(b.x,b.y) to Pt(a.x,b.y), Pt(a.x,b.y) to Pt(a.x,a.y))
                .minOf { segDist(w,it.first,it.second) } } else 1e18
        "text","note" -> if (o.pts.isNotEmpty()) w.dist(o.pts[0]) else 1e18
        else -> if (o.pts.size>=2) (1 until o.pts.size).minOf { segDist(w,o.pts[it-1],o.pts[it]) }
                else if (o.pts.isNotEmpty()) w.dist(o.pts[0]) else 1e18 }
    private fun tap(px: Float, py: Float) {
        if (drawing == null) return
        tapWorld(snapPt(Pt(wx(px), wy(py))))
    }
    /** تنفيذ خطوة الأداة عند نقطة عالمية (لمس منجذب أو إدخال رقمي). */
    fun tapWorld(w: Pt) {
        if (drawing == null) return
        tapInterceptor?.let { if (it(w)) { tapInterceptor = null; invalidate(); return }
            tapInterceptor = null }
        when (tool) {
            Tool.NONE -> { val oi = nearestOverlay(w); val e = nearestEnt(w)
                if (oi >= 0 && (e == null || overlayDist(overlays[oi], w) <= distTo(e, w))) {
                    selectedOverlay = oi; highlight = null; selectedEnt = null
                    val o = overlays[oi]
                    onStatus("${o.kind} ${o.text} — ${o.layer}")
                } else { selectedOverlay = -1; highlight = e; selectedEnt = e
                    onStatus(e?.let{describeOf(it)+" — "+it.layer} ?: "—") }
                invalidate(); onSelectionChanged?.invoke() }
            Tool.COORD -> { pts.clear(); lastMeasure = MeasurePreview(points = listOf(w))
                lastMeasureText = "X=${fmtP(w.x)}  Y=${fmtP(w.y)}"
                onStatus(lastMeasureText); invalidate() }
            Tool.RADIUS -> { val tol=max(snapTolPx, 40.0)/scale
                val ents = currentEntities()
                var c: CircleE? = null; var bestD = tol
                for (i in nearbyIndices(w, tol)) { val e = ents[i]; if (e !is CircleE) continue
                    if (!layerShownCached(e.layer)) continue
                    val dd = abs(w.dist(e.c) - e.r); if (dd < bestD) { bestD = dd; c = e } }
                val circ = c
                if (circ != null) { pts.clear(); selectedEnt = circ; highlight = circ
                    val rim = Pt(circ.c.x + circ.r, circ.c.y)
                    lastMeasure = MeasurePreview(listOf(circ.c to rim), listOf(circ.c, rim),
                        circleCenter = circ.c, circleRadius = circ.r)
                    lastMeasureText = "R=${fmtP(circ.r)}  ⌀=${fmtP(circ.r*2)}"
                    onStatus(lastMeasureText); onSelectionChanged?.invoke()
                } else onStatus("—"); invalidate() }
            Tool.PERIMETER -> { val e = nearestEnt(w)
                if (e == null) onStatus("—") else { selectedEnt = e; highlight = e
                    val a = entityArea(e); val b = e.bounds()
                    lastMeasureText = "P=${fmtP(entityLength(e))}" +
                        if (a > 0) "  A=${fmtP(a)}" else ""
                    lastMeasure = MeasurePreview(points =
                        listOf(Pt((b[0]+b[2])/2, (b[1]+b[3])/2)))
                    onStatus(lastMeasureText); onSelectionChanged?.invoke() }
                invalidate() }
            Tool.DIST, Tool.DIM, Tool.DIM_LINEAR, Tool.DRAW_LINE, Tool.DRAW_CIRCLE, Tool.DRAW_RECT -> {
                pts.add(w)
                if (pts.size==1) { lastMeasure = null
                    onStatus("X=${fmtP(w.x)}  Y=${fmtP(w.y)}") }
                else { val a=pts[0]; val b=pts[1]; val dist=a.dist(b)
                    val markTools = tool in listOf(Tool.DIM, Tool.DIM_LINEAR, Tool.DRAW_LINE, Tool.DRAW_CIRCLE, Tool.DRAW_RECT)
                    if (markTools && isLocked(activeMarkLayer)) onStatus(activeMarkLayer)
                    else when (tool) { Tool.DIST -> {
                            lastMeasure = MeasurePreview(listOf(a to b), listOf(a, b), dist)
                            lastMeasureText = "= ${fmtP(dist)}"; onStatus(lastMeasureText) }
                        Tool.DIM -> { addOverlay(Overlay("dim",listOf(a,b),fmtP(dist),dist,activeMarkLayer)); onStatus("= ${fmtP(dist)}") }
                        Tool.DIM_LINEAR -> { val ld = linearDim(a,b)
                            addOverlay(Overlay("dimlin",ld.pts,fmtP(ld.value),ld.value,activeMarkLayer))
                            onStatus((if (ld.horizontal) "ΔX=" else "ΔY=") + fmtP(ld.value)) }
                        Tool.DRAW_LINE -> addOverlay(Overlay("line",listOf(a,b),layer=activeMarkLayer))
                        Tool.DRAW_CIRCLE -> addOverlay(Overlay("circle",listOf(a,b),layer=activeMarkLayer))
                        else -> addOverlay(Overlay("rect",listOf(a,b),layer=activeMarkLayer)) }
                    pts.clear() }
                invalidate() }
            Tool.ANGLE -> { pts.add(w)
                if (pts.size==1) lastMeasure = null
                if (pts.size==3) { val a=pts[0]; val v=pts[1]; val b=pts[2]
                    val ang = angleDeg(a, v, b)
                    lastMeasure = MeasurePreview(listOf(v to a, v to b), listOf(a, v, b),
                        ang, "∠", angleVertex = v)
                    lastMeasureText = "∠ ${fmtP(ang)}°"
                    onStatus(lastMeasureText); pts.clear()
                } else onStatus("X=${fmtP(w.x)}  Y=${fmtP(w.y)}")
                invalidate() }
            Tool.AREA -> { val e = if (pts.isEmpty()) nearestEnt(w) else null
                if (e != null && entityArea(e) > 0) { selectedEnt=e; highlight=e
                    val b = e.bounds()
                    lastMeasureText = "A=${fmtP(entityArea(e))}  P=${fmtP(entityLength(e))}"
                    lastMeasure = MeasurePreview(points =
                        listOf(Pt((b[0]+b[2])/2, (b[1]+b[3])/2)))
                    onStatus(lastMeasureText); onSelectionChanged?.invoke() }
                else if (pts.size>=3 && w.dist(pts.first()) < snapTolPx/scale) {
                    finishArea()
                } else { if (pts.isEmpty()) lastMeasure = null
                    pts.add(w); onStatus("X=${fmtP(w.x)}  Y=${fmtP(w.y)}") }
                invalidate() }
            Tool.DRAW_TEXT, Tool.NOTE -> { if (pendingText.isNotEmpty()) {
                    if (isLocked(activeMarkLayer)) onStatus(activeMarkLayer)
                    else addOverlay(Overlay(if (tool==Tool.NOTE) "note" else "text", listOf(w), pendingText, layer=activeMarkLayer)) }
                invalidate() }
            Tool.LEADER -> { pts.add(w)
                if (pts.size == 3) { addOverlay(Overlay("leader", ArrayList(pts),
                    pendingText, layer = activeMarkLayer)); pts.clear() }
                invalidate() }
            Tool.REVCLOUD -> { pts.add(w)
                if (pts.size == 2) { addOverlay(Overlay("revcloud",
                    revcloudPoints(pts[0], pts[1]), pendingText,
                    layer = activeMarkLayer)); pts.clear() }
                invalidate() }
            Tool.DIM_COORD -> { addOverlay(Overlay("dimcoord", listOf(w),
                "X=${fmtP(w.x)} Y=${fmtP(w.y)}", layer = activeMarkLayer))
                onStatus("X=${fmtP(w.x)}  Y=${fmtP(w.y)}"); invalidate() }
            Tool.DIM_ARC, Tool.DIM_DIAMETER -> { pts.add(w)
                if (pts.size == 2) { val r = pts[0].dist(pts[1])
                    val v = if (tool == Tool.DIM_DIAMETER) r * 2 else arcLength(r, 90.0)
                    val label = (if (tool == Tool.DIM_DIAMETER) "⌀" else "⌒") + fmtP(v)
                    addOverlay(Overlay(if (tool == Tool.DIM_DIAMETER) "dimdia" else "dimarc",
                        ArrayList(pts), label, v, activeMarkLayer))
                    onStatus(label); pts.clear() }
                invalidate() }
            Tool.FREEHAND -> {}
        }
        onPromptChanged?.invoke()
    }
    private fun distTo(e: Ent, w: Pt): Double = when (e) {
        is LineE -> segDist(w,e.a,e.b); is CircleE -> abs(w.dist(e.c)-e.r)
        is PolyE -> { var m=(1 until e.pts.size).minOfOrNull{segDist(w,e.pts[it-1],e.pts[it])} ?: 1e18
            if (e.closed && e.pts.size>2) m=min(m,segDist(w,e.pts.last(),e.pts.first())); m }
        is TextE -> w.dist(e.p); is PointE -> w.dist(e.p)
        is FillE -> e.paths.flatten().minOfOrNull { w.dist(it) } ?: 1e18
        is MaskE -> e.pts.minOfOrNull { w.dist(it) } ?: 1e18 }
    private fun segDist(p: Pt, a: Pt, b: Pt): Double {
        val dx=b.x-a.x; val dy=b.y-a.y; val l2=dx*dx+dy*dy
        if (l2==0.0) return p.dist(a)
        val t=(((p.x-a.x)*dx+(p.y-a.y)*dy)/l2).coerceIn(0.0,1.0)
        return p.dist(Pt(a.x+t*dx,a.y+t*dy)) }
    private fun aci(n: Int): Int = when (n) {
        1->Color.rgb(255,90,90); 2->Color.rgb(255,220,90); 3->Color.rgb(110,255,140)
        4->Color.rgb(90,220,255); 5->Color.rgb(120,150,255); 6->Color.rgb(255,120,220)
        8->Color.rgb(150,150,150); 9->Color.rgb(200,200,200); else->Color.rgb(235,240,235) }
    fun exportOverlayDxf(): String = overlayDxf(overlays)
}
fun overlayDxf(overlays: List<Overlay>): String {
        val sb=StringBuilder("0\nSECTION\n2\nENTITIES\n")
        for (o in overlays) when (o.kind) {
            "line","dim","free","leader","revcloud","dimarc","dimdia","dimcoord" -> { for (i in 1 until o.pts.size)
                sb.append("0\nLINE\n8\n${o.layer}\n10\n${o.pts[i-1].x}\n20\n${o.pts[i-1].y}\n11\n${o.pts[i].x}\n21\n${o.pts[i].y}\n")
                if (o.kind=="dim" && o.text.isNotEmpty() && o.pts.size>=2) { val m=o.pts[o.pts.size/2]
                    sb.append("0\nTEXT\n8\n${o.layer}\n10\n${m.x}\n20\n${m.y}\n40\n1.0\n1\n${o.text.replace("\n"," ")}\n") } }
            "dimlin" -> if (o.pts.size>=4) {
                for ((a,b) in listOf(o.pts[0] to o.pts[2], o.pts[1] to o.pts[3], o.pts[2] to o.pts[3]))
                    sb.append("0\nLINE\n8\n${o.layer}\n10\n${a.x}\n20\n${a.y}\n11\n${b.x}\n21\n${b.y}\n")
                val mx=(o.pts[2].x+o.pts[3].x)/2; val my=(o.pts[2].y+o.pts[3].y)/2
                sb.append("0\nTEXT\n8\n${o.layer}\n10\n$mx\n20\n$my\n40\n1.0\n1\n${o.text.replace("\n"," ")}\n") }
            "circle" -> if (o.pts.size>=2) sb.append("0\nCIRCLE\n8\n${o.layer}\n10\n${o.pts[0].x}\n20\n${o.pts[0].y}\n40\n${o.pts[0].dist(o.pts[1])}\n")
            "text","note" -> if (o.pts.isNotEmpty()) sb.append("0\nTEXT\n8\n${o.layer}\n10\n${o.pts[0].x}\n20\n${o.pts[0].y}\n40\n1.0\n1\n${o.text.replace("\n"," ")}\n")
            "rect" -> if (o.pts.size>=2) { val a=o.pts[0]; val b=o.pts[1]
                sb.append("0\nLWPOLYLINE\n8\n${o.layer}\n90\n4\n70\n1\n10\n${a.x}\n20\n${a.y}\n10\n${b.x}\n20\n${a.y}\n10\n${b.x}\n20\n${b.y}\n10\n${a.x}\n20\n${b.y}\n") }
        }
        sb.append("0\nENDSEC\n0\nEOF\n"); return sb.toString() }
