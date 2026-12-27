// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import kotlin.math.*

/** مميزات احترافية محلية أصلية (0.6.0): منطق نقي قابل للاختبار. */

data class MeasureRecord(val kind: String, val value: Double, val text: String,
                         val pts: List<Pt>)

fun measureRecords(overlays: List<Overlay>, calibration: Double = 1.0):
        List<MeasureRecord> = overlays.filter { it.value != 0.0 || it.text.isNotEmpty() }
    .map { MeasureRecord(it.kind, it.value * calibration, it.text, it.pts) }

fun measuresCsv(records: List<MeasureRecord>): String {
    fun esc(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
    val sb = StringBuilder("kind,value,text,points\n")
    for (r in records) sb.append(esc(r.kind)).append(',').append(r.value)
        .append(',').append(esc(r.text)).append(',')
        .append(esc(r.pts.joinToString(";") { "${it.x},${it.y}" })).append('\n')
    return sb.toString()
}

/** معايرة: طول معروف على الشاشة/الرسم -> عامل تصحيح القياسات. */
fun calibrationFactor(measured: Double, known: Double): Double? =
    if (measured > 0 && known > 0 && measured.isFinite() && known.isFinite())
        known / measured else null

fun arcLength(radius: Double, sweepDeg: Double): Double =
    abs(radius) * Math.toRadians(abs(sweepDeg))

fun volumeFromArea(area: Double, depth: Double): Double = abs(area * depth)

/** عدّ كتل وسمات من بيانات الرسم المحفوظة قبل التوسيع. */
fun blockCountSummary(d: Drawing): List<Pair<String, Int>> =
    d.blockCounts.entries.sortedByDescending { it.value }.map { it.key to it.value }

data class DrawingDiff(val added: Int, val removed: Int, val common: Int,
                       val byKindAdded: Map<String, Int>,
                       val byKindRemoved: Map<String, Int>)

private fun diffKey(e: Ent): String = when (e) {
    is LineE -> "L|${e.layer}|${fmt(e.a.x)},${fmt(e.a.y)}|${fmt(e.b.x)},${fmt(e.b.y)}"
    is CircleE -> "C|${e.layer}|${fmt(e.c.x)},${fmt(e.c.y)}|${fmt(e.r)}"
    is PolyE -> "P|${e.layer}|${e.pts.size}|${e.pts.firstOrNull()?.let { fmt(it.x) + "," + fmt(it.y) }}"
    is TextE -> "T|${e.layer}|${e.text}|${fmt(e.p.x)},${fmt(e.p.y)}"
    is PointE -> "N|${e.layer}|${fmt(e.p.x)},${fmt(e.p.y)}"
    is FillE -> "F|${e.layer}|${e.patternName}|${e.paths.size}"
    is MaskE -> "M|${e.layer}|${e.pts.size}"
}

fun compareDrawings(old: Drawing, new: Drawing): DrawingDiff {
    val oldKeys = old.entities.map { diffKey(it) }.groupingBy { it }.eachCount()
    val newKeys = new.entities.map { diffKey(it) }.groupingBy { it }.eachCount()
    var added = 0; var removed = 0; var common = 0
    val addKind = HashMap<String, Int>(); val remKind = HashMap<String, Int>()
    for ((k, n) in newKeys) {
        val o = oldKeys[k] ?: 0; common += min(o, n)
        if (n > o) { added += n - o; addKind[k.substringBefore('|')] =
            (addKind[k.substringBefore('|')] ?: 0) + (n - o) } }
    for ((k, o) in oldKeys) {
        val n = newKeys[k] ?: 0
        if (o > n) { removed += o - n; remKind[k.substringBefore('|')] =
            (remKind[k.substringBefore('|')] ?: 0) + (o - n) } }
    return DrawingDiff(added, removed, common, addKind, remKind)
}

/** قوالب بدء أصلية: شبكة معمارية/إنشائية بطبقات جاهزة. */
fun templateDrawing(kind: String): Drawing {
    val ents = ArrayList<Ent>()
    val layers = linkedMapOf("0" to true, "GRID" to true, "WALLS" to true,
        "DIMS" to true, "TEXT" to true, "HATCH" to true)
    val step = if (kind == "structural") 6.0 else 5.0
    val n = 6
    for (i in 0..n) {
        ents.add(LineE(Pt(i * step, 0.0), Pt(i * step, n * step), "GRID", 8))
        ents.add(LineE(Pt(0.0, i * step), Pt(n * step, i * step), "GRID", 8))
        ents.add(TextE(Pt(i * step, -1.2), "${i + 1}", 0.8, 0.0, "TEXT", 7))
    }
    ents.add(PolyE(listOf(Pt(0.0, 0.0), Pt(n * step, 0.0),
        Pt(n * step, n * step), Pt(0.0, n * step)), true, "WALLS", 7))
    ents.add(FillE(listOf(listOf(Pt(step, step), Pt(2 * step, step),
        Pt(2 * step, 2 * step), Pt(step, 2 * step))), "pattern", "ANSI31",
        45.0, 0.5, listOf(HatchDefLine(45.0, Pt(0.0, 0.0), Pt(0.0, 0.5),
        emptyList())), emptyList(), 0.0, "HATCH", 2))
    return Drawing(ents, layers, emptyMap(), "template-$kind", "m",
        mapOf("GRID" to 8, "WALLS" to 7, "HATCH" to 2))
}

/** إشارة منظر محفوظة (مركز + مقياس). */
data class ViewBookmark(val name: String, val cx: Double, val cy: Double,
                        val scale: Double)
fun encodeBookmarks(list: List<ViewBookmark>): String =
    list.joinToString("\n") { "${it.name.replace("\t", " ")}\t${it.cx}\t${it.cy}\t${it.scale}" }
fun decodeBookmarks(s: String): List<ViewBookmark> =
    if (s.isEmpty()) emptyList() else s.split("\n").mapNotNull { line ->
        val f = line.split("\t"); if (f.size < 4) null else
            ViewBookmark(f[0], f[1].toDoubleOrNull() ?: return@mapNotNull null,
                f[2].toDoubleOrNull() ?: return@mapNotNull null,
                f[3].toDoubleOrNull() ?: return@mapNotNull null) }

/** قص/تمديد خط علامة إلى طول مستهدف من بدايته. */
fun trimExtendLine(o: Overlay, targetLength: Double): Overlay? {
    if (o.pts.size < 2 || targetLength <= 0) return null
    val a = o.pts.first(); val b = o.pts.last()
    val len = a.dist(b); if (len == 0.0) return null
    val nb = Pt(a.x + (b.x - a.x) / len * targetLength,
                a.y + (b.y - a.y) / len * targetLength)
    return o.copy(pts = listOf(a, nb), value = targetLength,
        text = fmt(targetLength))
}

/** سحابة مراجعة: نقاط قوسية حول مستطيل. */
fun revcloudPoints(a: Pt, b: Pt, arc: Double = 0.0): List<Pt> {
    val x0 = min(a.x, b.x); val x1 = max(a.x, b.x)
    val y0 = min(a.y, b.y); val y1 = max(a.y, b.y)
    val step = if (arc > 0) arc else max((x1 - x0), (y1 - y0)) / 12.0
    if (step <= 0) return listOf(a, b)
    val pts = ArrayList<Pt>()
    var x = x0
    while (x < x1) { pts.add(Pt(x, y0)); pts.add(Pt(min(x + step / 2, x1), y0 - step / 3)); x += step }
    var y = y0
    while (y < y1) { pts.add(Pt(x1, y)); pts.add(Pt(x1 + step / 3, min(y + step / 2, y1))); y += step }
    x = x1
    while (x > x0) { pts.add(Pt(x, y1)); pts.add(Pt(max(x - step / 2, x0), y1 + step / 3)); x -= step }
    y = y1
    while (y > y0) { pts.add(Pt(x0, y)); pts.add(Pt(x0 - step / 3, max(y - step / 2, y0))); y -= step }
    return pts
}
