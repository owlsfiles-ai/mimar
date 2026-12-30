// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import kotlin.math.*

// منطق نقي (بلا أندرويد) لتحرير العلامات والقياس والتصدير والبحث/الاستبدال، قابل لاختبارات الوحدة.

/** حد أمان أخير لفتح ملف: 3 GiB. الفتح متدفق إلى ملف مؤقت،
 * فلا تُحمَّل بايتات الملف كاملة في ذاكرة Kotlin أبدًا (0.4.2). */
const val DWG_MAX_BYTES = 3L * 1024 * 1024 * 1024
const val FILE_MAX_BYTES = DWG_MAX_BYTES
/** حد ملف DXF: 1 GiB. المحلل تدفقي سطرًا بسطر والسقف الحاكم صار
 * الكيانات/النقاط (500k/4M) مع اقتطاع معلن، لا بايتات النص في الذاكرة؛
 * يبقى حد بايتات أخير ضد ملف لا ينتهي عمليًا (0.9.0). */
const val DXF_MAX_BYTES = 1024L * 1024 * 1024
/** حد ملفات الشبكيات (OBJ/STL/GLB) التي تُقرأ بايتاتها في الذاكرة: 128 MiB. */
const val MESH_MAX_BYTES = 128L * 1024 * 1024
/** حدّ نص DXF الناتج من تحويل DWG (يطابق حدّ مخرج الجسر 64 MiB). */
const val DWG_OUT_MAX_CHARS = 64 * 1024 * 1024

/** كشف DWG بالامتداد أو ترويسة AC10xx. */
fun isDwg(name: String, head: String): Boolean =
    name.lowercase().endsWith(".dwg") || head.startsWith("AC10")

// ---------- هندسة الكيانات: طول/محيط/مساحة ----------
fun entityLength(e: Ent): Double = when (e) {
    is LineE -> e.a.dist(e.b)
    is CircleE -> { var sweep = (e.a1 - e.a0) % 360.0; if (sweep <= 0) sweep += 360.0
        2 * PI * e.r * sweep / 360.0 }
    is PolyE -> { var l = 0.0; for (i in 1 until e.pts.size) l += e.pts[i].dist(e.pts[i-1])
        if (e.closed && e.pts.size > 2) l += e.pts.last().dist(e.pts.first()); l }
    is TextE -> 0.0
    is PointE -> 0.0
    is FillE -> e.paths.sumOf { polygonArea(it) }
    is MaskE -> polygonArea(e.pts)
}
fun entityArea(e: Ent): Double = when (e) {
    is CircleE -> if (e.a1 - e.a0 >= 359.9) PI * e.r * e.r else 0.0
    is PolyE -> if (e.closed && e.pts.size > 2) polygonArea(e.pts) else 0.0
    else -> 0.0
}
fun polygonArea(pts: List<Pt>): Double {
    var a = 0.0; for (i in pts.indices) { val p = pts[i]; val q = pts[(i+1) % pts.size]
        a += p.x * q.y - q.x * p.y }; return abs(a) / 2 }
fun polygonPerimeter(pts: List<Pt>): Double {
    var p = 0.0; for (i in pts.indices) p += pts[i].dist(pts[(i+1) % pts.size]); return p }

// ---------- تحويلات العلامات ----------
fun overlayCentroid(o: Overlay): Pt =
    if (o.pts.isEmpty()) Pt(0.0, 0.0)
    else Pt(o.pts.map { it.x }.average(), o.pts.map { it.y }.average())

fun transformOverlay(o: Overlay, f: (Pt) -> Pt): Overlay = o.copy(pts = o.pts.map(f))
fun moveOverlay(o: Overlay, dx: Double, dy: Double): Overlay =
    transformOverlay(o) { Pt(it.x + dx, it.y + dy) }
fun rotateOverlay(o: Overlay, deg: Double): Overlay {
    val c = overlayCentroid(o); val r = Math.toRadians(deg)
    return transformOverlay(o) { val x = it.x - c.x; val y = it.y - c.y
        Pt(c.x + x * cos(r) - y * sin(r), c.y + x * sin(r) + y * cos(r)) } }
fun scaleOverlay(o: Overlay, factor: Double): Overlay {
    val c = overlayCentroid(o)
    return transformOverlay(o) { Pt(c.x + (it.x - c.x) * factor, c.y + (it.y - c.y) * factor) } }
/** مرآة حول محور عمودي (vertical=true) أو أفقي يمر بمركز العلامة. */
fun mirrorOverlay(o: Overlay, vertical: Boolean): Overlay {
    val c = overlayCentroid(o)
    return transformOverlay(o) { if (vertical) Pt(2 * c.x - it.x, it.y) else Pt(it.x, 2 * c.y - it.y) } }

/** إزاحة موازية (offset): خط/متعدد/حر يُزاح بعمودي، دائرة يتغير نصف قطرها، مستطيل يتوسع/ينكمش. */
fun offsetOverlay(o: Overlay, dist: Double): Overlay? = when (o.kind) {
    "circle" -> if (o.pts.size >= 2) { val r = o.pts[0].dist(o.pts[1]) + dist
        if (r <= 0) null else o.copy(pts = listOf(o.pts[0], Pt(o.pts[0].x + r, o.pts[0].y))) } else null
    "rect" -> if (o.pts.size >= 2) { val a = o.pts[0]; val b = o.pts[1]
        val x0 = min(a.x, b.x) - dist; val x1 = max(a.x, b.x) + dist
        val y0 = min(a.y, b.y) - dist; val y1 = max(a.y, b.y) + dist
        if (x1 <= x0 || y1 <= y0) null else o.copy(pts = listOf(Pt(x0, y0), Pt(x1, y1))) } else null
    "line", "dim", "free", "dimlin" -> {
        val pts = if (o.kind == "dimlin" && o.pts.size >= 2) o.pts.take(2) else o.pts
        if (pts.size < 2) null else o.copy(kind = "line", text = "", pts = offsetPolyline(pts, dist)) }
    else -> null
}
fun offsetPolyline(pts: List<Pt>, dist: Double): List<Pt> {
    fun normal(a: Pt, b: Pt): Pt { val dx = b.x - a.x; val dy = b.y - a.y; val l = hypot(dx, dy)
        return if (l == 0.0) Pt(0.0, 0.0) else Pt(-dy / l, dx / l) }
    return pts.mapIndexed { i, p ->
        val n = when {
            i == 0 -> normal(pts[0], pts[1])
            i == pts.lastIndex -> normal(pts[i-1], pts[i])
            else -> { val n1 = normal(pts[i-1], pts[i]); val n2 = normal(pts[i], pts[i+1])
                val mx = n1.x + n2.x; val my = n1.y + n2.y; val l = hypot(mx, my)
                if (l < 1e-9) n1 else { // ميتَر مُقيَّد حتى لا ينفجر عند الزوايا الحادة
                    val cosHalf = (mx / l) * n1.x + (my / l) * n1.y
                    val k = if (abs(cosHalf) < 0.2) 5.0 else 1.0 / cosHalf
                    Pt(mx / l * k, my / l * k) } }
        }
        Pt(p.x + n.x * dist, p.y + n.y * dist) }
}

/** قصّ طرف العلامة الخطية بمقدار طول من نهايتها؛ يعيد null إن ابتلع القص العلامة كلها. */
fun trimOverlayEnd(o: Overlay, length: Double): Overlay? {
    if (o.kind !in listOf("line", "dim", "free") || o.pts.size < 2 || length <= 0) return null
    val pts = o.pts.toMutableList(); var remain = length
    while (pts.size >= 2) {
        val a = pts[pts.size - 2]; val b = pts.last(); val seg = a.dist(b)
        if (seg > remain) { val t = (seg - remain) / seg
            pts[pts.lastIndex] = Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
            return o.copy(pts = pts) }
        remain -= seg; pts.removeAt(pts.lastIndex)
        if (remain <= 0.0) break
    }
    return if (pts.size >= 2) o.copy(pts = pts) else null
}

// ---------- بُعد خطي (أفقي/عمودي) ----------
data class LinearDim(val pts: List<Pt>, val value: Double, val horizontal: Boolean)
/** pts = [أصل1, أصل2, طرف خط البعد1, طرف خط البعد2] والخط مزاح عن النقطتين. */
fun linearDim(a: Pt, b: Pt): LinearDim {
    val dx = abs(b.x - a.x); val dy = abs(b.y - a.y)
    val off = max(dx, dy) * 0.15 + 0.5
    return if (dx >= dy) {
        val y = max(a.y, b.y) + off
        LinearDim(listOf(a, b, Pt(a.x, y), Pt(b.x, y)), dx, true)
    } else {
        val x = max(a.x, b.x) + off
        LinearDim(listOf(a, b, Pt(x, a.y), Pt(x, b.y)), dy, false)
    }
}

// ---------- بحث واستبدال: نسخ علامات لا تمس الأصل ----------
/** يبني علامات نصية جديدة بالنص المستبدل عند مواضع النصوص المطابقة؛ الأصل لا يتغير أبدًا. */
fun replaceAsMarks(texts: List<TextE>, marks: List<Overlay>, query: String, replacement: String,
                   layer: String = "MIMAR"): List<Overlay> {
    if (query.isEmpty()) return emptyList()
    val out = ArrayList<Overlay>()
    for (t in texts) if (t.text.contains(query, ignoreCase = true))
        out.add(Overlay("text", listOf(t.p), t.text.replace(query, replacement, ignoreCase = true), 0.0, layer))
    for (m in marks) if ((m.kind == "text" || m.kind == "note") && m.text.contains(query, ignoreCase = true)
            && m.pts.isNotEmpty())
        out.add(Overlay(m.kind, m.pts, m.text.replace(query, replacement, ignoreCase = true), 0.0, layer))
    return out
}

// ---------- تصدير DXF كامل (كيانات + علامات) ----------
fun drawingDxf(d: Drawing, overlays: List<Overlay>, paper: Boolean = false): String {
    val unitCode = when(d.units.lowercase()){"inch","in"->1;"ft"->2;"mm"->4;"cm"->5;"m"->6;else->0}
    val sb = StringBuilder()
    sb.append("0\nSECTION\n2\nHEADER\n9\n\$ACADVER\n1\nAC1015\n9\n\$INSUNITS\n70\n$unitCode\n0\nENDSEC\n")
    sb.append("0\nSECTION\n2\nTABLES\n0\nTABLE\n2\nLAYER\n70\n${d.layers.size}\n")
    for((name,vis) in d.layers) sb.append("0\nLAYER\n2\n$name\n70\n0\n62\n${(if(vis)1 else -1)*(d.layerColors[name]?:7)}\n6\nContinuous\n")
    sb.append("0\nENDTAB\n0\nENDSEC\n0\nSECTION\n2\nENTITIES\n")
    fun line(layer: String, a: Pt, b: Pt) =
        sb.append("0\nLINE\n8\n$layer\n10\n${a.x}\n20\n${a.y}\n11\n${b.x}\n21\n${b.y}\n")
    for (e in if (paper) d.paperEntities else d.entities) when (e) {
        is LineE -> line(e.layer, e.a, e.b)
        is CircleE -> if (e.a1 - e.a0 >= 359.9)
            sb.append("0\nCIRCLE\n8\n${e.layer}\n10\n${e.c.x}\n20\n${e.c.y}\n40\n${e.r}\n")
            else sb.append("0\nARC\n8\n${e.layer}\n10\n${e.c.x}\n20\n${e.c.y}\n40\n${e.r}\n50\n${e.a0}\n51\n${e.a1}\n")
        is PolyE -> {
            val src = e.srcVerts
            if (src != null && e.srcSig != null && e.srcSig == polySig(e.pts)) {
                sb.append("0\nLWPOLYLINE\n8\n${e.layer.replace("\n"," ")}\n62\n${e.color}\n90\n${src.size}\n70\n${if (e.closed) 1 else 0}\n")
                for ((p, b) in src) {
                    sb.append("10\n${p.x}\n20\n${p.y}\n")
                    if (b != 0.0 && b.isFinite()) sb.append("42\n${b}\n")
                }
            } else {
                sb.append("0\nLWPOLYLINE\n8\n${e.layer.replace("\n"," ")}\n62\n${e.color}\n90\n${e.pts.size}\n70\n${if (e.closed) 1 else 0}\n")
                for (p in e.pts) sb.append("10\n${p.x}\n20\n${p.y}\n")
            }
        }
        is TextE -> sb.append("0\nTEXT\n8\n${e.layer}\n10\n${e.p.x}\n20\n${e.p.y}\n40\n${e.h}\n50\n${e.rot}\n1\n${e.text.replace("\n", " ")}\n")
        is PointE -> sb.append("0\nPOINT\n8\n${e.layer}\n10\n${e.p.x}\n20\n${e.p.y}\n")
        is FillE -> { sb.append("0\nHATCH\n8\n${e.layer}\n2\n${e.patternName}\n70\n${if (e.fillKind=="solid") 1 else 0}\n91\n${e.paths.size}\n")
            for (loop in e.paths) { sb.append("92\n3\n93\n${loop.size}\n")
                for (pt in loop) sb.append("10\n${pt.x}\n20\n${pt.y}\n") }
            sb.append("75\n0\n98\n0\n") }
        is MaskE -> { sb.append("0\nWIPEOUT\n8\n${e.layer}\n90\n${e.pts.size}\n")
            for (pt in e.pts) sb.append("14\n${pt.x}\n24\n${pt.y}\n") }
    }
    // العلامات تُدمج دون ترويسة قسم ثانية: نستخرج جسم overlayDxf
    val body = overlayDxf(overlays).removePrefix("0\nSECTION\n2\nENTITIES\n")
        .removeSuffix("0\nENDSEC\n0\nEOF\n")
    sb.append(body)
    sb.append("0\nENDSEC\n0\nEOF\n")
    return sb.toString()
}

// ---------- ملاءمة صفحة PDF/صورة ----------
/** يعيد [x, y, width, height] لاحتواء مصدر داخل صفحة مع الحفاظ على النسبة وتوسيطه. */
fun fitRect(srcW: Double, srcH: Double, pageW: Double, pageH: Double, margin: Double = 24.0): DoubleArray {
    if (srcW <= 0 || srcH <= 0) return doubleArrayOf(margin, margin, pageW - 2 * margin, pageH - 2 * margin)
    val s = min((pageW - 2 * margin) / srcW, (pageH - 2 * margin) / srcH)
    val w = srcW * s; val h = srcH * s
    return doubleArrayOf((pageW - w) / 2, (pageH - h) / 2, w, h)
}

// ---------- مكتبة الملفات: سجل محفوظ ----------
fun escLib(s: String): String = s.replace("%", "%25")
    .replace("\t", "%09").replace("\n", "%0A").replace("\r", "%0D")
fun unescLib(s: String): String = s.replace("%09", "\t")
    .replace("%0A", "\n").replace("%0D", "\r").replace("%25", "%")
data class LibEntry(val uri: String, val name: String, val size: Long = -1, val date: Long = -1) {
    val format: String get() = name.substringAfterLast('.', "").uppercase()
        .ifEmpty { if (uri.contains("dwg", true)) "DWG" else "DXF" }
    // هروب % للفواصل حتى لا يكسر اسم/uri فيه tab أو سطر جديد الترميز
    // المرتب بسطر لكل مدخل (0.10.0)؛ فكّه متوافق مع القديم غير المهروب.
    fun encode(): String = listOf(escLib(uri), escLib(name),
        size.toString(), date.toString()).joinToString("\t")
    companion object {
        fun decode(s: String): LibEntry? {
            if (s.contains("\t")) { val p = s.split("\t")
                return LibEntry(unescLib(p[0]), unescLib(p.getOrElse(1) { "file" }),
                    p.getOrNull(2)?.toLongOrNull() ?: -1, p.getOrNull(3)?.toLongOrNull() ?: -1) }
            val i = s.indexOf('|') // صيغة قديمة uri|name
            return if (i > 0) LibEntry(s.substring(0, i), s.substring(i + 1)) else null
        }
    }
}
fun formatSize(bytes: Long): String = when {
    bytes < 0 -> ""
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(java.util.Locale.ROOT, bytes / 1024.0)
    else -> "%.2f MB".format(java.util.Locale.ROOT, bytes / 1048576.0)
}
