// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import kotlin.math.*
import java.text.Normalizer
import java.util.Locale

// منطق نقي (بلا أندرويد) لاقتباسات سطح المكتب: انجذاب موسع، لوحة أوامر،
// إدخال رقمي ديناميكي، فحص سلامة، تصدير SVG، اختصارات. قابل لاختبارات الوحدة.

// ---------- الانجذاب الموسع ----------
enum class SnapKind(val priority: Int) {
    INTERSECTION(0), END(1), CENTER(2), MID(3), PERP(4), TANGENT(5), GRID(6)
}
data class SnapCandidate(val pt: Pt, val kind: SnapKind)
data class SnapOptions(
    val end: Boolean = true, val mid: Boolean = true, val center: Boolean = true,
    val intersection: Boolean = true, val perp: Boolean = true,
    val tangent: Boolean = true, val grid: Boolean = false)

private fun segmentsOf(e: Ent): List<Pair<Pt, Pt>> = when (e) {
    is FillE -> e.paths.flatMap { loop ->
        loop.indices.map { loop[it] to loop[(it + 1) % loop.size] } }
    is MaskE -> e.pts.indices.map { e.pts[it] to e.pts[(it + 1) % e.pts.size] }
    is LineE -> listOf(e.a to e.b)
    is PolyE -> { val s = ArrayList<Pair<Pt, Pt>>()
        for (i in 1 until e.pts.size) s.add(e.pts[i - 1] to e.pts[i])
        if (e.closed && e.pts.size > 2) s.add(e.pts.last() to e.pts.first()); s }
    else -> emptyList()
}
private fun arcPoint(c: CircleE, deg: Double) =
    Pt(c.c.x + c.r * cos(Math.toRadians(deg)), c.c.y + c.r * sin(Math.toRadians(deg)))
private fun arcSweep(c: CircleE): Double {
    var s = (c.a1 - c.a0) % 360.0; if (s <= 0) s += 360.0; return s }
private fun onArc(c: CircleE, p: Pt): Boolean {
    if (c.a1 - c.a0 >= 359.9) return true
    var rel = (Math.toDegrees(atan2(p.y - c.c.y, p.x - c.c.x)) - c.a0) % 360.0
    if (rel < 0) rel += 360.0
    return rel <= arcSweep(c) + 1e-9
}
fun segmentIntersection(a: Pt, b: Pt, c: Pt, d: Pt): Pt? {
    val r = Pt(b.x - a.x, b.y - a.y); val s = Pt(d.x - c.x, d.y - c.y)
    val den = r.x * s.y - r.y * s.x
    if (abs(den) < 1e-12) return null // متوازيان/منطبقان: لا نقطة وحيدة
    val t = ((c.x - a.x) * s.y - (c.y - a.y) * s.x) / den
    val u = ((c.x - a.x) * r.y - (c.y - a.y) * r.x) / den
    if (t < -1e-9 || t > 1 + 1e-9 || u < -1e-9 || u > 1 + 1e-9) return null
    return Pt(a.x + t.coerceIn(0.0, 1.0) * r.x, a.y + t.coerceIn(0.0, 1.0) * r.y)
}
private fun segmentCircle(a: Pt, b: Pt, c: CircleE): List<Pt> {
    val dx = b.x - a.x; val dy = b.y - a.y; val l2 = dx * dx + dy * dy
    if (l2 == 0.0 || c.r <= 0) return emptyList()
    val t = (((c.c.x - a.x) * dx + (c.c.y - a.y) * dy) / l2).coerceIn(0.0, 1.0)
    val foot = Pt(a.x + t * dx, a.y + t * dy); val d = foot.dist(c.c)
    if (d > c.r + 1e-9) return emptyList()
    val half = sqrt(max(0.0, c.r * c.r - d * d)) / sqrt(l2)
    return listOf(t - half, t + half).filter { it in -1e-9..1 + 1e-9 }
        .map { Pt(a.x + it.coerceIn(0.0, 1.0) * dx, a.y + it.coerceIn(0.0, 1.0) * dy) }
        .filter { onArc(c, it) }
}
private fun circleCircle(a: CircleE, b: CircleE): List<Pt> {
    val d = a.c.dist(b.c)
    if (d == 0.0 || d > a.r + b.r + 1e-9 || d < abs(a.r - b.r) - 1e-9) return emptyList()
    val t = (a.r * a.r - b.r * b.r + d * d) / (2 * d)
    val h = sqrt(max(0.0, a.r * a.r - t * t))
    val ux = (b.c.x - a.c.x) / d; val uy = (b.c.y - a.c.y) / d
    val base = Pt(a.c.x + t * ux, a.c.y + t * uy)
    return listOf(Pt(base.x - h * uy, base.y + h * ux), Pt(base.x + h * uy, base.y - h * ux))
        .filter { onArc(a, it) && onArc(b, it) }
}
/** نقاط مماس من نقطة مرجعية إلى دائرة/قوس (فارغة إن كانت النقطة داخلها). */
fun tangentPoints(from: Pt, c: CircleE): List<Pt> {
    val d = from.dist(c.c)
    if (c.r <= 0 || d <= c.r + 1e-12) return emptyList()
    val baseAng = atan2(from.y - c.c.y, from.x - c.c.x)
    val off = acos((c.r / d).coerceIn(-1.0, 1.0))
    return listOf(baseAng + off, baseAng - off)
        .map { Pt(c.c.x + c.r * cos(it), c.c.y + c.r * sin(it)) }
        .filter { onArc(c, it) }
}
/** مسقط العمودي من نقطة مرجعية على قطعة، إن وقع داخلها. */
fun perpFoot(from: Pt, a: Pt, b: Pt): Pt? {
    val dx = b.x - a.x; val dy = b.y - a.y; val l2 = dx * dx + dy * dy
    if (l2 == 0.0) return null
    val t = ((from.x - a.x) * dx + (from.y - a.y) * dy) / l2
    if (t < 0.0 || t > 1.0) return null
    return Pt(a.x + t * dx, a.y + t * dy)
}
/**
 * مرشحو الانجذاب قرب المؤشر. [from] النقطة المرجعية (آخر نقطة موضوعة) للعمودي/المماسي.
 * تُرشَّح الكيانات بحدودها موسعة بـ[tol] وتُسقَّف عند 160 كيانًا حتى لا ينفجر التقاطع تربيعيًا.
 */
fun snapCandidates(entities: List<Ent>, cursor: Pt, from: Pt?, tol: Double,
                   opts: SnapOptions): List<SnapCandidate> {
    val near = entities.filter { val b = it.bounds()
        cursor.x in b[0] - tol..b[2] + tol && cursor.y in b[1] - tol..b[3] + tol }
        .take(160)
    val out = ArrayList<SnapCandidate>()
    fun add(p: Pt, k: SnapKind) { if (p.dist(cursor) <= tol) out.add(SnapCandidate(p, k)) }
    for (e in near) when (e) {
        is LineE -> { if (opts.end) { add(e.a, SnapKind.END); add(e.b, SnapKind.END) }
            if (opts.mid) add(Pt((e.a.x + e.b.x) / 2, (e.a.y + e.b.y) / 2), SnapKind.MID) }
        is PolyE -> { if (opts.end) e.pts.forEach { add(it, SnapKind.END) }
            if (opts.mid) segmentsOf(e).forEach {
                add(Pt((it.first.x + it.second.x) / 2, (it.first.y + it.second.y) / 2), SnapKind.MID) } }
        is CircleE -> { if (opts.center) add(e.c, SnapKind.CENTER)
            if (e.a1 - e.a0 < 359.9) {
                if (opts.end) { add(arcPoint(e, e.a0), SnapKind.END); add(arcPoint(e, e.a1), SnapKind.END) }
                if (opts.mid) add(arcPoint(e, e.a0 + arcSweep(e) / 2), SnapKind.MID) } }
        is TextE -> if (opts.end) add(e.p, SnapKind.END)
        is PointE -> if (opts.end) add(e.p, SnapKind.END)
        is FillE -> if (opts.end) e.paths.flatten().forEach { add(it, SnapKind.END) }
        is MaskE -> if (opts.end) e.pts.forEach { add(it, SnapKind.END) }
    }
    // قطع قريبة فقط وبسقف، حتى لا ينفجر متعدد خطوط ضخم تربيعيًا
    fun nearSegs(): List<Pair<Pt, Pt>> = near.flatMap { segmentsOf(it) }
        .filter { (a, b) -> cursor.x in min(a.x, b.x) - tol..max(a.x, b.x) + tol &&
            cursor.y in min(a.y, b.y) - tol..max(a.y, b.y) + tol }
        .take(240)
    if (from != null) {
        if (opts.perp) for ((a, b) in nearSegs())
            perpFoot(from, a, b)?.let { add(it, SnapKind.PERP) }
        if (opts.tangent) for (e in near) if (e is CircleE)
            tangentPoints(from, e).forEach { add(it, SnapKind.TANGENT) }
    }
    if (opts.intersection) {
        val segs = nearSegs()
        val circles = near.filterIsInstance<CircleE>()
        for (i in segs.indices) for (j in i + 1 until segs.size)
            segmentIntersection(segs[i].first, segs[i].second, segs[j].first, segs[j].second)
                ?.let { add(it, SnapKind.INTERSECTION) }
        for ((a, b) in segs) for (c in circles)
            segmentCircle(a, b, c).forEach { add(it, SnapKind.INTERSECTION) }
        for (i in circles.indices) for (j in i + 1 until circles.size)
            circleCircle(circles[i], circles[j]).forEach { add(it, SnapKind.INTERSECTION) }
    }
    return out
}
/** مرشح شبكة: أقرب تقاطع خطوط شبكة بخطوة [step] وإزاحة [offset]. */
fun gridCandidate(cursor: Pt, step: Double, offset: Pt): SnapCandidate? {
    if (step <= 0 || !step.isFinite()) return null
    return SnapCandidate(Pt(offset.x + round((cursor.x - offset.x) / step) * step,
        offset.y + round((cursor.y - offset.y) / step) * step), SnapKind.GRID)
}
/** الحسم: أولوية النوع أولًا (تقاطع>طرف>مركز>وسط>عمودي>مماسي>شبكة) ثم الأقرب. */
fun resolveSnap(candidates: List<SnapCandidate>, cursor: Pt, tol: Double): SnapCandidate? =
    candidates.filter { it.pt.dist(cursor) <= tol }
        .minWithOrNull(compareBy<SnapCandidate> { it.kind.priority }.thenBy { it.pt.dist(cursor) })

// ---------- لوحة الأوامر السريعة ----------
data class CmdDef(val id: String, val code: String, val labelKey: String,
                  val english: String, val arabic: String, val icon: String)
val COMMANDS: List<CmdDef> = listOf(
    CmdDef("tool_select", "SE", "select_mark", "Select", "تحديد", "SELECT"),
    CmdDef("tool_dim", "DM", "tool_dim", "Dimension", "بعد قياس", "DIM"),
    CmdDef("tool_dimlin", "DL", "tool_dimlin", "Linear dimension", "بعد خطي", "DIM"),
    CmdDef("tool_dist", "DS", "tool_dist", "Distance", "مسافة", "DIST"),
    CmdDef("tool_angle", "AN", "tool_angle", "Angle", "زاوية", "ANGLE"),
    CmdDef("tool_area", "AR", "tool_area", "Area", "مساحة", "AREA"),
    CmdDef("tool_perimeter", "PE", "tool_perimeter", "Perimeter", "محيط", "PERIMETER"),
    CmdDef("tool_radius", "RA", "tool_radius", "Radius", "نصف قطر", "RADIUS"),
    CmdDef("tool_coord", "CO", "tool_coord", "Coordinate", "إحداثي", "COORD"),
    CmdDef("tool_xy", "XY", "tool_xy", "Go to X/Y", "الذهاب إلى إحداثي", "XY"),
    CmdDef("tool_line", "LI", "tool_line", "Line", "خط", "LINE"),
    CmdDef("tool_circle", "CI", "tool_circle", "Circle", "دائرة", "CIRCLE"),
    CmdDef("tool_rect", "RE", "tool_rect", "Rectangle", "مستطيل", "RECT"),
    CmdDef("tool_free", "FR", "tool_free", "Freehand", "رسم حر", "FREE"),
    CmdDef("tool_text", "TE", "tool_text", "Text", "نص", "TEXT"),
    CmdDef("tool_note", "NO", "tool_note", "Note", "ملاحظة", "NOTE"),
    CmdDef("open", "OP", "open", "Open file", "فتح ملف", "FOLDER"),
    CmdDef("library", "LB", "library", "Library", "المكتبة", "LIBRARY"),
    CmdDef("sample", "SA", "sample", "Sample", "عينة", "SAMPLE"),
    CmdDef("fit", "FT", "fit", "Fit view", "ملاءمة العرض", "FIT"),
    CmdDef("dual", "DU", "dual_off", "Dual view", "عرض مزدوج", "DUAL"),
    CmdDef("undo", "UN", "undo", "Undo", "تراجع", "UNDO"),
    CmdDef("redo", "RD", "redo", "Redo", "إعادة", "REDO"),
    CmdDef("search", "SR", "search", "Search texts", "بحث في النصوص", "SEARCH"),
    CmdDef("layers", "LA", "layers", "Layers", "طبقات", "LAYERS"),
    CmdDef("layouts", "LO", "layouts_word", "Layouts", "تخطيطات", "LAYOUTS"),
    CmdDef("properties", "PR", "properties", "Properties", "خصائص", "PROPS"),
    CmdDef("all_on", "VA", "all_on", "Show all layers", "إظهار كل الطبقات", "EYE"),
    CmdDef("all_off", "VH", "all_off", "Hide all layers", "إخفاء كل الطبقات", "EYE_OFF"),
    CmdDef("move", "MV", "move_word", "Move mark", "نقل علامة", "MOVE"),
    CmdDef("copy", "CP", "copy_word", "Copy mark", "نسخ علامة", "COPY"),
    CmdDef("rotate", "RO", "rotate_word", "Rotate mark", "تدوير علامة", "ROTATE"),
    CmdDef("scale", "SC", "scale_word", "Scale mark", "مقياس علامة", "SCALE"),
    CmdDef("mirror", "MI", "mirror_word", "Mirror mark", "مرآة علامة", "MIRROR"),
    CmdDef("offset", "OF", "offset_word", "Offset mark", "إزاحة علامة", "OFFSET"),
    CmdDef("trim", "TR", "trim_end", "Trim end", "قص طرف", "TRIM"),
    CmdDef("edit_text", "ET", "edit_text", "Edit text", "تحرير نص", "EDIT_TEXT"),
    CmdDef("delete", "DE", "delete_mark", "Delete mark", "حذف علامة", "DELETE"),
    CmdDef("clear", "CL", "clear_marks", "Clear marks", "مسح العلامات", "CLEAR"),
    CmdDef("save_marks", "SV", "save_marks", "Save marks DXF", "حفظ العلامات", "SAVE"),
    CmdDef("export", "EX", "export_word", "Export", "تصدير", "EXPORT"),
    CmdDef("health", "HC", "health_title", "Drawing health check", "فحص سلامة الرسم", "SHIELD"),
    CmdDef("settings", "ST", "settings", "Settings", "الإعدادات", "SETTINGS"),
    CmdDef("help", "HE", "help_word", "Help", "مساعدة", "HELP"),
    CmdDef("language", "LG", "language", "Language", "لغة", "LANGUAGE"),
    CmdDef("formats", "FM", "formats", "Formats", "صيغ", "FORMATS"),
    CmdDef("tool_dimarc", "DA", "tool_dimarc", "Arc dimension", "بعد قوس", "DIM"),
    CmdDef("tool_dimdia", "DI", "tool_dimdia", "Diameter", "قطر", "CIRCLE"),
    CmdDef("tool_dimcoord", "DC", "tool_dimcoord", "Coordinate dimension", "بعد إحداثي", "COORD"),
    CmdDef("tool_leader", "LD", "tool_leader", "Leader", "سهم إشارة", "NOTE"),
    CmdDef("tool_revcloud", "RC", "tool_revcloud", "Revision cloud", "سحابة مراجعة", "FREE"),
    CmdDef("pro", "PT", "pro_tools", "Pro tools", "أدوات احترافية", "PROPS"),
    CmdDef("commands", "CM", "cmd_palette", "Quick commands", "أوامر سريعة", "COMMAND")
)
/** تطبيع بحث: حالة أحرف وتشكيل عربي وهمزات وة/ى وعلامات لاتينية. */
fun normalizeSearch(s: String): String {
    var t = Normalizer.normalize(s, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").replace("ـ", "")
    t = t.replace('إ', 'ا').replace('أ', 'ا').replace('آ', 'ا')
        .replace('ة', 'ه').replace('ى', 'ي').replace('ؤ', 'و').replace('ئ', 'ي')
    return t.lowercase(Locale.ROOT).trim()
}
/**
 * بحث الأوامر بالرمز أو الاسم العربي/الإنجليزي/المترجم.
 * استعلام فارغ: المفضلة ثم الأخيرة ثم الباقي بترتيب السجل، بلا تكرار.
 */
fun searchCommands(query: String, labels: Map<String, String> = emptyMap(),
                   recents: List<String> = emptyList(),
                   favorites: List<String> = emptyList()): List<CmdDef> {
    val byId = COMMANDS.associateBy { it.id }
    val q = normalizeSearch(query)
    if (q.isEmpty()) {
        val seen = LinkedHashSet<String>()
        val out = ArrayList<CmdDef>()
        for (id in favorites + recents) byId[id]?.let { if (seen.add(id)) out.add(it) }
        for (c in COMMANDS) if (seen.add(c.id)) out.add(c)
        return out
    }
    fun score(c: CmdDef): Int {
        val code = c.code.lowercase(Locale.ROOT)
        val fields = listOf(c.english, c.arabic, labels[c.id] ?: "").map { normalizeSearch(it) }
        return when {
            code == q -> 0
            code.startsWith(q) -> 1
            fields.any { it == q } -> 2
            fields.any { it.startsWith(q) } -> 3
            fields.any { f -> f.split(Regex("\\s+")).any { it.startsWith(q) } } -> 4
            fields.any { it.contains(q) } -> 5
            else -> Int.MAX_VALUE
        }
    }
    return COMMANDS.map { it to score(it) }.filter { it.second != Int.MAX_VALUE }
        .sortedWith(compareBy<Pair<CmdDef, Int>> { it.second }
            .thenBy { if (it.first.id in favorites) 0 else 1 }
            .thenBy { recents.indexOf(it.first.id).let { i -> if (i < 0) Int.MAX_VALUE else i } })
        .map { it.first }
}

// ---------- موجّه الخطوة والإدخال الرقمي الديناميكي ----------
/** مفتاح نص الموجّه لخطوة الأداة الحالية، أو null إن لا موجّه. */
fun promptKey(toolName: String, placed: Int): String? = when (toolName) {
    "DIST", "DIM", "DIM_LINEAR", "DRAW_LINE", "DRAW_CIRCLE", "DRAW_RECT" ->
        if (placed == 0) "prompt_first" else "prompt_second"
    "ANGLE" -> when (placed) { 0 -> "prompt_first"; 1 -> "prompt_vertex"; else -> "prompt_third" }
    "AREA" -> "prompt_area"
    "COORD", "DRAW_TEXT", "NOTE" -> "prompt_place"
    "RADIUS", "PERIMETER" -> "prompt_entity"
    "FREEHAND" -> "prompt_free"
    else -> null
}
/**
 * إدخال ديناميكي: «طول» باتجاه المؤشر، «طول<زاوية» قطبي، «@dx,dy» نسبي،
 * «x,y» مطلق، «<زاوية» بطول المؤشر الحالي. يقبل الأرقام العربية المشرقية.
 * يعيد null عند صيغة غير صالحة أو غياب مرجع لازم.
 */
fun parseDynamicInput(raw: String, from: Pt?, dirAngleDeg: Double?,
                      currentDist: Double?): Pt? {
    var s = raw.trim().replace(" ", "").replace("°", "").replace('،', ',')
    s = s.map { ch -> when (ch) {
        in '٠'..'٩' -> ('0' + (ch - '٠'))
        in '۰'..'۹' -> ('0' + (ch - '۰'))
        '٫' -> '.'; else -> ch } }.joinToString("")
    if (s.isEmpty()) return null
    fun num(t: String): Double? = t.toDoubleOrNull()?.takeIf { it.isFinite() }
    val relative = s.startsWith("@")
    if (relative) s = s.drop(1)
    val base = from ?: Pt(0.0, 0.0)
    if ('<' in s) {
        val parts = s.split("<")
        if (parts.size != 2) return null
        val len = if (parts[0].isEmpty()) currentDist?.takeIf { it.isFinite() } else num(parts[0])
        val ang = num(parts[1])
        if (len == null || ang == null) return null
        val r = Math.toRadians(ang)
        return Pt(base.x + len * cos(r), base.y + len * sin(r))
    }
    if (',' in s) {
        val parts = s.split(",")
        if (parts.size != 2) return null
        val x = num(parts[0]); val y = num(parts[1])
        if (x == null || y == null) return null
        return if (relative) Pt(base.x + x, base.y + y) else Pt(x, y)
    }
    if (relative) return null
    val len = num(s) ?: return null
    if (from == null) return null // طول وحده بلا نقطة مرجعية لا معنى له
    val r = Math.toRadians(dirAngleDeg ?: 0.0)
    return Pt(from.x + len * cos(r), from.y + len * sin(r))
}

// ---------- فحص سلامة الرسم قبل التصدير ----------
data class HealthReport(val duplicates: Int, val zeroLength: Int,
                        val emptyLayers: List<String>, val totalEntities: Int) {
    val issues: Int get() = duplicates + zeroLength + emptyLayers.size
}
private fun keyNum(v: Double) = String.format(Locale.ROOT, "%.6f", v + 0.0)
private fun entKey(e: Ent): String = when (e) {
    is LineE -> { val a = "${keyNum(e.a.x)},${keyNum(e.a.y)}"; val b = "${keyNum(e.b.x)},${keyNum(e.b.y)}"
        "L|${e.layer}|" + listOf(a, b).sorted().joinToString("|") }
    is CircleE -> "C|${e.layer}|${keyNum(e.c.x)},${keyNum(e.c.y)}|${keyNum(e.r)}|${keyNum(e.a0)}|${keyNum(e.a1)}"
    is PolyE -> "P|${e.layer}|${e.closed}|" + e.pts.joinToString(";") { "${keyNum(it.x)},${keyNum(it.y)}" }
    is TextE -> "T|${e.layer}|${keyNum(e.p.x)},${keyNum(e.p.y)}|${e.text}"
    is PointE -> "N|${e.layer}|${keyNum(e.p.x)},${keyNum(e.p.y)}"
    is FillE -> "F|${e.layer}|${e.patternName}|${e.paths.size}"
    is MaskE -> "M|${e.layer}|${e.pts.size}"
}
private fun overlayKey(o: Overlay): String =
    "O|${o.kind}|${o.layer}|${o.text}|" + o.pts.joinToString(";") { "${keyNum(it.x)},${keyNum(it.y)}" }
private fun overlayZero(o: Overlay): Boolean = when (o.kind) {
    "circle" -> o.pts.size < 2 || o.pts[0].dist(o.pts[1]) < 1e-9
    "rect" -> o.pts.size < 2 || abs(o.pts[0].x - o.pts[1].x) < 1e-9 || abs(o.pts[0].y - o.pts[1].y) < 1e-9
    "text", "note" -> o.pts.isEmpty()
    else -> o.pts.size < 2 || (1 until o.pts.size).sumOf { o.pts[it].dist(o.pts[it - 1]) } < 1e-9
}
/** مكررات (نسخ زائدة عن الأولى) وصفرية الطول وطبقات فارغة، للكيانات والعلامات معًا. */
fun checkHealth(entities: List<Ent>, layers: Collection<String>,
                overlays: List<Overlay> = emptyList()): HealthReport {
    val seen = HashSet<String>(); var dup = 0
    for (e in entities) if (!seen.add(entKey(e))) dup++
    for (o in overlays) if (!seen.add(overlayKey(o))) dup++
    var zero = 0
    for (e in entities) {
        val z = when (e) {
            is LineE -> e.a.dist(e.b) < 1e-9
            is CircleE -> e.r < 1e-9
            is PolyE -> e.pts.size < 2 || entityLength(e) < 1e-9
            is TextE -> e.text.isBlank()
            is PointE -> false
            is FillE -> e.paths.isEmpty()
            is MaskE -> e.pts.size < 3
        }
        if (z) zero++
    }
    zero += overlays.count { overlayZero(it) }
    val used = HashSet<String>()
    entities.forEach { used.add(it.layer) }; overlays.forEach { used.add(it.layer) }
    val empty = layers.filter { it !in used }.sorted()
    return HealthReport(dup, zero, empty, entities.size + overlays.size)
}

// ---------- تصدير SVG ----------
fun aciHex(n: Int): String = when (n) {
    1 -> "#ff5a5a"; 2 -> "#ffdc5a"; 3 -> "#6eff8c"; 4 -> "#5adcff"
    5 -> "#7896ff"; 6 -> "#ff78dc"; 8 -> "#969696"; 9 -> "#c8c8c8"
    else -> "#ebf0eb"
}
private fun xmlEsc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")
    .replace(">", "&gt;").replace("\"", "&quot;")
private fun svgNum(v: Double) = String.format(Locale.ROOT, "%.4f", v)
/** SVG متجهي بمحور Y مقلوب لمطابقة الرسم؛ الأقواس تُقرَّب بخطوط قصيرة. */
fun drawingSvg(entities: List<Ent>, overlays: List<Overlay>,
               layerColors: Map<String, Int> = emptyMap()): String {
    val allBounds = Drawing.boundsOf(entities)
    var minX = allBounds[0]; var minY = allBounds[1]; var maxX = allBounds[2]; var maxY = allBounds[3]
    for (o in overlays) for (p in o.pts) {
        minX = min(minX, p.x); minY = min(minY, p.y); maxX = max(maxX, p.x); maxY = max(maxY, p.y) }
    val padX = max((maxX - minX) * 0.05, 0.5); val padY = max((maxY - minY) * 0.05, 0.5)
    minX -= padX; maxX += padX; minY -= padY; maxY += padY
    val w = maxX - minX; val h = maxY - minY
    val sw = max(w, h) / 400.0
    val sb = StringBuilder()
    sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
    sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"")
        .append("${svgNum(minX)} ${svgNum(-maxY)} ${svgNum(w)} ${svgNum(h)}\"")
        .append(" width=\"1200\" height=\"${(1200 * h / w).roundToInt().coerceAtLeast(1)}\">\n")
    sb.append("<rect x=\"${svgNum(minX)}\" y=\"${svgNum(-maxY)}\" width=\"${svgNum(w)}\"")
        .append(" height=\"${svgNum(h)}\" fill=\"#081a16\"/>\n")
    sb.append("<g transform=\"scale(1,-1)\" fill=\"none\" stroke-width=\"${svgNum(sw)}\"")
        .append(" stroke-linecap=\"round\" stroke-linejoin=\"round\">\n")
    fun line(a: Pt, b: Pt, color: String) {
        sb.append("<line x1=\"${svgNum(a.x)}\" y1=\"${svgNum(a.y)}\" x2=\"${svgNum(b.x)}\"")
            .append(" y2=\"${svgNum(b.y)}\" stroke=\"$color\"/>\n") }
    fun poly(pts: List<Pt>, closed: Boolean, color: String) {
        if (pts.size < 2) return
        sb.append(if (closed) "<polygon" else "<polyline")
            .append(" points=\"").append(pts.joinToString(" ") { "${svgNum(it.x)},${svgNum(it.y)}" })
            .append("\" stroke=\"$color\"/>\n") }
    fun text(p: Pt, t: String, size: Double, rot: Double, color: String) {
        sb.append("<text transform=\"translate(${svgNum(p.x)} ${svgNum(p.y)}) scale(1,-1)")
            .append(" rotate(${svgNum(-rot)})\" font-size=\"${svgNum(max(size, sw * 4))}\"")
            .append(" fill=\"$color\" stroke=\"none\">${xmlEsc(t)}</text>\n") }
    for (e in entities) {
        val color = aciHex(if (e.color == 256 || e.color == 0) layerColors[e.layer] ?: 7 else e.color)
        when (e) {
            is LineE -> line(e.a, e.b, color)
            is CircleE -> if (e.a1 - e.a0 >= 359.9)
                sb.append("<circle cx=\"${svgNum(e.c.x)}\" cy=\"${svgNum(e.c.y)}\"")
                    .append(" r=\"${svgNum(e.r)}\" stroke=\"$color\"/>\n")
            else { val sweep = arcSweep(e); val steps = max(4, (sweep / 10).roundToInt())
                poly((0..steps).map { arcPoint(e, e.a0 + sweep * it / steps) }, false, color) }
            is PolyE -> poly(e.pts, e.closed, color)
            is TextE -> text(e.p, e.text, e.h, e.rot, color)
            is FillE -> { val d = e.paths.joinToString(" ") { loop ->
                    loop.mapIndexed { i, pt ->
                        (if (i == 0) "M" else "L") + svgNum(pt.x) + " " + svgNum(pt.y)
                    }.joinToString(" ") + " Z" }
                sb.append("<path d=\"$d\" fill=\"$color\" fill-opacity=\"0.55\" fill-rule=\"evenodd\" stroke=\"$color\"/>\n") }
            is MaskE -> poly(e.pts, true, color)
            is PointE -> sb.append("<circle cx=\"${svgNum(e.p.x)}\" cy=\"${svgNum(e.p.y)}\"")
                .append(" r=\"${svgNum(sw * 2)}\" fill=\"$color\" stroke=\"none\"/>\n")
        }
    }
    val mark = "#2dd4a8"
    for (o in overlays) when (o.kind) {
        "line", "dim", "free" -> { poly(o.pts, false, mark)
            if (o.text.isNotEmpty() && o.pts.size >= 2)
                text(o.pts[o.pts.size / 2], o.text, sw * 10, 0.0, mark) }
        "dimlin" -> if (o.pts.size >= 4) {
            line(o.pts[0], o.pts[2], mark); line(o.pts[1], o.pts[3], mark); line(o.pts[2], o.pts[3], mark)
            if (o.text.isNotEmpty()) text(Pt((o.pts[2].x + o.pts[3].x) / 2,
                (o.pts[2].y + o.pts[3].y) / 2), o.text, sw * 10, 0.0, mark) }
        "circle" -> if (o.pts.size >= 2)
            sb.append("<circle cx=\"${svgNum(o.pts[0].x)}\" cy=\"${svgNum(o.pts[0].y)}\"")
                .append(" r=\"${svgNum(o.pts[0].dist(o.pts[1]))}\" stroke=\"$mark\"/>\n")
        "rect" -> if (o.pts.size >= 2) { val a = o.pts[0]; val b = o.pts[1]
            poly(listOf(Pt(a.x, a.y), Pt(b.x, a.y), Pt(b.x, b.y), Pt(a.x, b.y)), true, mark) }
        "text", "note" -> if (o.pts.isNotEmpty()) text(o.pts[0], o.text, sw * 10, 0.0, mark)
    }
    sb.append("</g>\n</svg>\n")
    return sb.toString()
}

// ---------- اختصارات لوحة مفاتيح خارجية ----------
enum class Shortcut { UNDO, REDO, SAVE, OPEN, ESCAPE, DELETE, FIT, PALETTE }
/** خريطة مفاتيح نقية: [special] مثل ESCAPE/DELETE، و[key] حرف المفتاح. */
fun shortcutFor(ctrl: Boolean, shift: Boolean, key: Char?, special: String?): Shortcut? {
    when (special) {
        "ESCAPE" -> return Shortcut.ESCAPE
        "DELETE", "FORWARD_DELETE" -> if (!ctrl) return Shortcut.DELETE
    }
    val k = key?.lowercaseChar() ?: return null
    if (ctrl) return when (k) {
        'z' -> if (shift) Shortcut.REDO else Shortcut.UNDO
        'y' -> Shortcut.REDO
        's' -> Shortcut.SAVE
        'o' -> Shortcut.OPEN
        'k' -> Shortcut.PALETTE
        else -> null
    }
    return if (k == 'f') Shortcut.FIT else null
}

// ---------- مشاركة: أسماء وأنواع آمنة ----------
fun shareMimeFor(fileName: String): String =
    when (fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
        "dxf" -> "application/dxf"; "pdf" -> "application/pdf"
        "png" -> "image/png"; "svg" -> "image/svg+xml"
        "glb" -> "model/gltf-binary"; "obj" -> "model/obj"
        else -> "application/octet-stream"
    }
fun safeShareFileName(name: String): String {
    val clean = name.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.', '_')
    return if (clean.isEmpty() || clean == "." || clean == "..") "mimar-export" else clean
}

// ---------- إصلاحات 0.3.0: جيل فتح، مشاركة عشوائية، رموز أخطاء، حفظ علامات ----------

/** رمز جيل لفتح الملفات: فتح أحدث يُبطل نتيجة أي فتح أبطأ سابق. */
class LoadGeneration {
    @Volatile private var current = 0
    @Synchronized fun next(): Int = ++current
    fun isCurrent(token: Int): Boolean = token == current
}

/** اسم ملف مشاركة غير قابل للتخمين من عشوائية يمررها المستدعي (SecureRandom). */
fun shareFileName(ext: String, entropy: ByteArray): String {
    val hex = entropy.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    val cleanExt = ext.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
    return "mimar-$hex" + if (cleanExt.isEmpty()) "" else ".$cleanExt"
}

/** يفصل سطر تحذيرات الجسر MIMAR1 عن نص DXF: يعيد (dxf، عدد التحذيرات، رمز القناع). */
fun parseDwgResult(raw: String): Triple<String, Int, String> {
    val nl = raw.indexOf('\n')
    if (nl < 0) return Triple(raw, -1, "")
    val head = raw.substring(0, nl)
    if (!head.startsWith("MIMAR1 ")) return Triple(raw, -1, "")
    val warn = Regex("warnings=(\\d+)").find(head)?.groupValues?.get(1)?.toIntOrNull() ?: -1
    val code = Regex("code=(0x[0-9a-fA-F]+)").find(head)?.groupValues?.get(1) ?: ""
    return Triple(raw.substring(nl + 1), warn, code)
}

/** رمز خطأ الجسر/المحلل -> (مفتاح ترجمة، تفصيل تقني اختياري). */
fun errorKeyFor(code: String): Pair<String, String?> {
    val base = code.substringBefore(':')
    val detail = code.substringAfter(':', "").ifEmpty { null }
    val key = when (base) {
        "DWG_EMPTY" -> "dwg_err_empty"
        "DWG_TOO_BIG" -> "dwg_err_too_big"
        "DWG_BAD_HEADER" -> "dwg_err_header"
        "DWG_MEM", "DWG_BYTES" -> "dwg_err_mem"
        "DWG_READ" -> "dwg_err_read"
        "DWG_WRITE" -> "dwg_err_write"
        "DWG_EMPTY_OUT" -> "dwg_err_empty_out"
        "DWG_OUT_TOO_BIG" -> "dwg_err_out_big"
        "DWG_TIMEOUT" -> "dwg_err_timeout"
        "DWG_NO_LIB" -> "dwg_no_lib"
        "DWG_NO_ENTITIES" -> "dwg_err_empty_out"
        "DWG_WORKER_DIED", "DWG_WORKER_FAILED", "DWG_WORKER_RSS_LIMIT" -> "dwg_worker_died"
        "DWG_WORKER_BIND", "DWG_WORKER_CONNECT_TIMEOUT", "DWG_WORKER_NULL" -> "dwg_worker_bind"
        "DWG_WORKER_TIMEOUT" -> "dwg_worker_timeout"
        "DWG_WORKER_BUSY" -> "dwg_worker_busy"
        "CROSS_USER_FILE" -> "cross_user"
        "DXF_BINARY" -> "dxf_err_binary"
        "DXF_IS_DWG" -> "dxf_err_is_dwg"
        "DXF_EMPTY" -> "dxf_err_empty"
        "DXF_TOO_BIG" -> "dxf_err_too_big"
        "DXF_NO_ENTITIES" -> "dxf_err_no_entities"
        else -> return "dwg_failed" to null // لا خطأ خام للمستخدم أبدًا
    }
    return key to detail
}

/** مفتاح ترجمة لمدخل متجاوزات داخلي، أو null إن كان اسم نوع كيان عالميًا (DIMENSION…). */
fun skippedKeyFor(entry: String): String? = when (entry) {
    "LIMIT_ENTITIES" -> "skip_limit_entities"
    "LIMIT_EXPANSION" -> "skip_limit_expansion"
    "LIMIT_POINTS" -> "skip_limit_points"
    "LIMIT_BLOCKS" -> "skip_limit_blocks"
    else -> null
}

/** مفتاح ترجمة لرمز وحدة INSUNITS. */
fun unitKeyFor(code: String): String? = when (code) {
    "inch" -> "unit_inch"; "ft" -> "unit_ft"; "mm" -> "unit_mm"
    "cm" -> "unit_cm"; "m" -> "unit_m"; else -> null
}

// حفظ تلقائي للعلامات: ترميز نصي بسيط قابل للاختبار (سطر لكل علامة، حقول بتبويب)
private fun escField(s: String): String =
    s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")
private fun unescField(s: String): String {
    val sb = StringBuilder(); var i = 0
    while (i < s.length) {
        if (s[i] == '\\' && i + 1 < s.length) {
            sb.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; 'r' -> '\r'; else -> s[i + 1] })
            i += 2
        } else { sb.append(s[i]); i++ }
    }
    return sb.toString()
}
fun encodeOverlays(list: List<Overlay>): String = list.joinToString("\n") { o ->
    listOf(escField(o.kind), escField(o.layer), escField(o.text), o.value.toString(),
        o.pts.joinToString(";") { "${it.x},${it.y}" }).joinToString("\t")
}
fun decodeOverlays(s: String): List<Overlay> {
    if (s.isEmpty()) return emptyList()
    return s.split("\n").mapNotNull { line ->
        val f = line.split("\t")
        if (f.size < 5) return@mapNotNull null
        val pts = if (f[4].isEmpty()) emptyList() else f[4].split(";").mapNotNull { xy ->
            val p = xy.split(",")
            val x = p.getOrNull(0)?.toDoubleOrNull(); val y = p.getOrNull(1)?.toDoubleOrNull()
            if (x != null && y != null && x.isFinite() && y.isFinite()) Pt(x, y) else null
        }
        Overlay(unescField(f[0]), pts, unescField(f[2]),
            f[3].toDoubleOrNull() ?: 0.0, unescField(f[1]))
    }
}
