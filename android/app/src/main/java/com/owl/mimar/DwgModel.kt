// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlin.math.*

/**
 * محلل نموذج DWG الثنائي «MIM2» (0.4.0): يبثّه الجسر الأصلي
 * (mimar_dwg.c) بقراءة مباشرة من كيانات LibreDWG دون DXF وسيط،
 * ويبني هنا نفس كيانات Dxf.kt. لا حدّ 64MiB لمخرج نصي؛ الحدود
 * المعلنة في الجسر (كيانات/نقاط/نص) وهنا عند التوسّع:
 * كيانات نهائية ≤ 1,000,000، عقد توسّع ≤ 4,000,000، عمق إدراج ≤ 16.
 * بلوغ حدّ يُقتطع بسجل فقدان (LIMIT_*) لا بفشل فتح الملف.
 *
 * مواصفة MIM2 v1 (little-endian بلا حشو، يطابقها mimar_dwg.c):
 *   "MIM2" u16 ver=1 u16 flags u32 warnings u32 warnMask i32 insunits
 *   u32 nLayers u32 nBlocks u32 nSkipped
 *   طبقات[]: str اسم، u8 مرئية، i16 aci
 *   نموذج: u32 n، سجلات[]   ورق: u32 n، سجلات[]
 *   كتل[]: str اسم، f64 baseX، f64 baseY، u8 flags(1=xref فارغ)، u32 n، سجلات[]
 *   فقدان[]: str نوع، u32 عدد
 *   str: u32 طول بايتات + UTF-8
 *   سجل: u8 نوع، u16 فهرس طبقة، i16 لون (0=ByBlock، 256=ByLayer)
 *     1 LINE    f64 x1 y1 x2 y2
 *     2 ARC     f64 cx cy r a0° a1° (0..360 دائرة)
 *     3 POLY    u8 مغلق، u32 n، n×(f64 x y bulge)
 *     4 TEXT    f64 x y h rot°، str
 *     5 POINT   f64 x y
 *     6 ELLIPSE f64 cx cy mx my ratio t0rad t1rad
 *     7 SPLINE  u8 مغلق، u8 درجة، u32 nCtrl، nCtrl×(f64 x y w)، u32 nKnots، nKnots×f64
 *     8 INSERT  u32 فهرس كتلة، f64 x y sx sy rot°، u16 cols، u16 rows، f64 dx dy
 *
 * أنماط مستفادة موثّقة من مشاريع CAD مفتوحة (إعادة تنفيذ لا نسخ):
 * - ezdxf ‏(MIT): توسّع INSERT إلى كيانات افتراضية محوّلة مع وراثة
 *   الطبقة "0"/اللون ByBlock، وDIMENSION عبر كتلتها، وXREF الفارغ.
 * - LibreDWG geom.c bulge_to_arc ‏(GPL-3.0-or-later كمشروعنا):
 *   قوس الانتفاخ الدائري الدقيق؛ الموجب عكس عقارب الساعة.
 * - dxflib ‏(GPL-2.0-or-later، QCAD) وlibdxfrw ‏(GPL-2.0-or-later،
 *   LibreCAD): توزيع الكيانات بنوعها وعدّ غير المدعوم بدل إسقاطه صامتًا.
 * - ACadSharp ‏(MIT): تجوال سجلات الكتل/الطبقات بفهارس لا بأسماء.
 */
object DwgModelParser {
    const val MAX_ENTITIES = 700_000
    private const val MAX_NODES = 2_500_000
    private const val MAX_DEPTH = 16

    private class Cursor(val b: ByteBuffer) {
        private val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        var pos = 0
        val size get() = b.capacity()
        fun need(n: Int) { if (n < 0 || pos + n > size)
            throw IllegalArgumentException("DWG_MODEL_TRUNCATED:pos=$pos") }
        fun u8(): Int { need(1); return b.get(pos++).toInt() and 0xff }
        fun u16(): Int { need(2); val v = b.getShort(pos).toInt() and 0xffff; pos += 2; return v }
        fun i16(): Int = u16().toShort().toInt()
        fun u32(): Long { need(4); val v = b.getInt(pos).toLong() and 0xffffffffL; pos += 4; return v }
        fun i32(): Int = u32().toInt()
        fun f64(): Double { need(8); val v = b.getDouble(pos); pos += 8; return v }
        fun str(skipped: MutableMap<String, Int>): String {
            val n = u32()
            if (n > 1_048_576) throw IllegalArgumentException("DWG_MODEL_STR_TOO_BIG")
            need(n.toInt())
            val slice = b.duplicate(); slice.position(pos); slice.limit(pos + n.toInt())
            pos += n.toInt()
            return try { decoder.reset().decode(slice).toString() }
            catch (e: Exception) {
                skipped["TEXT_ENCODING"] = (skipped["TEXT_ENCODING"] ?: 0) + 1
                val arr = ByteArray(n.toInt()); slice.position(pos - n.toInt()); slice.get(arr)
                String(arr, Charsets.UTF_8) }
        }
    }

    private sealed class Raw(val layer: Int, val color: Int)
    private class RLine(layer: Int, color: Int, val a: Pt, val b: Pt) : Raw(layer, color)
    private class RArc(layer: Int, color: Int, val c: Pt, val r: Double,
                       val a0: Double, val a1: Double) : Raw(layer, color)
    private class RPoly(layer: Int, color: Int, val pts: List<Pt>,
                        val bulges: DoubleArray, val closed: Boolean) : Raw(layer, color)
    private class RText(layer: Int, color: Int, val p: Pt, val h: Double,
                        val rot: Double, val text: String,
                        val widthFactor: Double = 1.0, val oblique: Double = 0.0,
                        val halign: Int = 0, val valign: Int = 0,
                        val rectWidth: Double = 0.0, val style: String = "",
                        val font: String = "", val annotative: Boolean = false) : Raw(layer, color)
    private class RFill(layer: Int, color: Int, val fill: FillE) : Raw(layer, color)
    private class RMask(layer: Int, color: Int, val mask: MaskE) : Raw(layer, color)
    private class RPoint(layer: Int, color: Int, val p: Pt) : Raw(layer, color)
    private class REllipse(layer: Int, color: Int, val c: Pt, val maj: Pt,
                           val ratio: Double, val t0: Double, val t1: Double) : Raw(layer, color)
    private class RSpline(layer: Int, color: Int, val ctrl: List<Pt>,
                          val w: DoubleArray, val knots: DoubleArray,
                          val degree: Int, val closed: Boolean) : Raw(layer, color)
    private class RInsert(layer: Int, color: Int, val block: Long, val p: Pt,
                          val sx: Double, val sy: Double, val rot: Double,
                          val cols: Int, val rows: Int,
                          val dx: Double, val dy: Double) : Raw(layer, color)
    private class Block(val name: String, val base: Pt, val xrefEmpty: Boolean,
                        val ents: List<Raw>)

    /** تحويل أفيني 2D: [a b; c d] + إزاحة — يركّب إدراجات متداخلة بدقة. */
    private class Aff(val a: Double, val b: Double, val c: Double, val d: Double,
                      val tx: Double, val ty: Double) {
        fun apply(p: Pt) = Pt(a * p.x + b * p.y + tx, c * p.x + d * p.y + ty)
        fun compose(o: Aff) = Aff( // this ∘ o
            a * o.a + b * o.c, a * o.b + b * o.d,
            c * o.a + d * o.c, c * o.b + d * o.d,
            a * o.tx + b * o.ty + tx, c * o.tx + d * o.ty + ty)
        val sxMag get() = hypot(a, c)
        val syMag get() = hypot(b, d)
        val rotDeg get() = Math.toDegrees(atan2(c, a))
        val mirrored get() = a * d - b * c < 0
        val isId get() = a == 1.0 && b == 0.0 && c == 0.0 && d == 1.0 && tx == 0.0 && ty == 0.0
        companion object {
            val ID = Aff(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
            /** إدراج: ins + R(rot)·S(sx,sy)·(p − base) */
            fun insert(ins: Pt, base: Pt, sx: Double, sy: Double, rotDeg: Double): Aff {
                val r = Math.toRadians(rotDeg); val co = cos(r); val si = sin(r)
                val m = Aff(co * sx, -si * sy, si * sx, co * sy, 0.0, 0.0)
                val bp = m.apply(base)
                return Aff(m.a, m.b, m.c, m.d, ins.x - bp.x, ins.y - bp.y)
            }
        }
    }

    private class Budget { var nodes = MAX_NODES; var points = 6_000_000; var limitCounted = false }

    fun parse(bytes: ByteArray, name: String, salvage: Boolean = false,
              onChunk: ((Drawing) -> Unit)? = null): Drawing =
        parse(ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN), name, salvage, onChunk)

    /**
     * فك نموذج MIM2 بمرورين على المخزن القابل للبحث (mmap عادة):
     * 1) تخطي سجلات النموذج/الورق بلا تخصيص لبلوغ الكتل وقراءتها،
     * 2) بث سجلات النموذج سجلًا سجلًا إلى كيانات نهائية مباشرة.
     * كان المسار القديم يحتفظ بكل Raw النموذج والورق والكتل ثم يبني
     * Ent فوقها: ذروة ذاكرة مضاعفة على ملف كبير. الآن الذروة ≈ الكيانات
     * النهائية + الكتل فقط. [onChunk] لقطة تقدمية كل 50k كيانًا.
     * salvage: نموذج مرحلي مات عامله أثناء البث؛ مسار إنقاذ يقرأ ما اكتمل.
     */
    fun parse(bytes: ByteBuffer, name: String, salvage: Boolean = false,
              onChunk: ((Drawing) -> Unit)? = null): Drawing {
        if (salvage) return parseLegacy(bytes, name, salvage = true)
        return try { parseTwoPass(bytes, name, onChunk) }
        catch (e: IllegalArgumentException) {
            // أي اختلاف بنيوي غير متوقع: المسار القديم المجرّب بدل فشل الفتح
            try { parseLegacy(bytes, name, salvage = false) } catch (_: Exception) { throw e }
        }
    }

    private class Header(val ver: Int, val warnings: Int, val warnMask: Long,
                         val insunits: Int, val nLayers: Long, val nBlocks: Long,
                         val nSkipped: Long, val layerNames: ArrayList<String>,
                         val layerVis: LinkedHashMap<String, Boolean>,
                         val layerColors: HashMap<String, Int>,
                         val layerMeta: HashMap<String, String>)

    private fun readHeader(cur: Cursor, skipped: MutableMap<String, Int>): Header {
        cur.need(32)
        val magic = ByteArray(4).also { cur.b.duplicate().get(it) }
            .toString(Charsets.US_ASCII); cur.pos = 4
        if (magic != "MIM2") throw IllegalArgumentException("DWG_MODEL_MAGIC")
        val ver = cur.u16(); cur.u16() // flags
        if (ver != 1 && ver != 2) throw IllegalArgumentException("DWG_MODEL_VERSION:$ver")
        val warnings = cur.u32().toInt()
        val warnMask = cur.u32()
        val insunits = cur.i32()
        val nLayers = cur.u32(); val nBlocks = cur.u32(); val nSkipped = cur.u32()
        if (nLayers > 65_535 || nBlocks > 200_000 || nSkipped > 10_000)
            throw IllegalArgumentException("DWG_MODEL_COUNTS")
        val layerNames = ArrayList<String>(nLayers.toInt())
        val layerVis = LinkedHashMap<String, Boolean>()
        val layerColors = HashMap<String, Int>()
        val layerMeta = HashMap<String, String>()
        repeat(nLayers.toInt()) {
            val lname = cur.str(skipped).ifEmpty { "0" }
            val vis = cur.u8() != 0
            val aci = cur.i16()
            if (ver >= 2) {
                val rgb = cur.u32(); val ltype = cur.str(skipped)
                val linewt = cur.i16(); val flags = cur.u8()
                layerMeta[lname] = "rgb=${rgb.toString(16)} ltype=$ltype " +
                    "lineweight=$linewt locked=${flags and 1 != 0} " +
                    "frozen=${flags and 2 != 0} off=${flags and 4 != 0}"
            }
            layerNames.add(lname); layerVis[lname] = vis; layerColors[lname] = aci
        }
        return Header(ver, warnings, warnMask, insunits, nLayers, nBlocks, nSkipped,
            layerNames, layerVis, layerColors, layerMeta)
    }

    private fun finishDrawing(h: Header, skipped: HashMap<String, Int>,
                              out: DxfParser.EntSink, paper: DxfParser.EntSink,
                              counts: HashMap<String, Int>, name: String): Drawing {
        for (e in out.ents) if (e.layer !in h.layerVis) h.layerVis[e.layer] = true
        for (e in paper.ents) if (e.layer !in h.layerVis) h.layerVis[e.layer] = true
        if (out.ents.isEmpty() && paper.ents.isEmpty())
            throw IllegalArgumentException("DWG_NO_ENTITIES:" +
                skipped.entries.joinToString { "${it.key}×${it.value}" })
        val units = when (h.insunits) { 1 -> "inch"; 2 -> "ft"; 4 -> "mm"
            5 -> "cm"; 6 -> "m"; else -> "" }
        return Drawing(out.ents, h.layerVis, skipped, name, units, h.layerColors,
            paper.ents, "", out.flatTrimmed(), paper.flatTrimmed(),
            out.totalBounds(), paper.totalBounds())
            .also { it.blockCounts = counts; it.layerMeta = h.layerMeta
                it.dwgWarnings = h.warnings
                it.dwgWarningCode = if (h.warnMask != 0L) "0x${h.warnMask.toString(16)}" else ""
            }
    }

    private fun parseTwoPass(bytes: ByteBuffer, name: String,
                             onChunk: ((Drawing) -> Unit)?): Drawing {
        val cur = Cursor(bytes)
        val skipped = HashMap<String, Int>()
        val h = readHeader(cur, skipped)
        // مرور التخطي: مواقع القوائم بلا أي تخصيص كيانات
        val modelStart = cur.pos; skipList(cur, h.ver)
        val paperStart = cur.pos; skipList(cur, h.ver)
        val blocks = ArrayList<Block>(min(h.nBlocks, 65_536L).toInt())
        for (bi in 0 until h.nBlocks.toInt()) {
            val bname = cur.str(skipped)
            val base = Pt(cur.f64(), cur.f64())
            val flags = cur.u8()
            blocks.add(Block(bname, base, flags and 1 != 0,
                readList(cur, skipped, h)))
        }
        repeat(h.nSkipped.toInt()) {
            val kind = cur.str(skipped); val count = cur.u32()
            if (count > 0) skipped[kind] = (skipped[kind] ?: 0) + count.toInt()
        }
        val budget = Budget()
        val out = DxfParser.EntSink(); val paper = DxfParser.EntSink()
        val counts = HashMap<String, Int>()
        var nextChunkAt = 50_000
        fun streamList(start: Int, sink: DxfParser.EntSink, isModel: Boolean) {
            cur.pos = start
            val n = cur.u32()
            if (n > 2_000_000) throw IllegalArgumentException("DWG_MODEL_LIST_TOO_BIG")
            for (i in 0 until n.toInt()) {
                val raw = readRaw(cur, skipped, h.nLayers.toInt(), h.ver, h.layerNames)
                if (raw is RInsert) {
                    val bn = blocks.getOrNull(raw.block.toInt())?.name ?: "?"
                    counts[bn] = (counts[bn] ?: 0) + raw.cols * raw.rows
                }
                if (!expandOne(raw, blocks, h.layerNames, Aff.ID, null, 0, 0,
                        budget, skipped, sink)) break
                if (isModel && onChunk != null && sink.ents.size >= nextChunkAt) {
                    nextChunkAt = sink.ents.size + 50_000
                    onChunk(snapshotOf(h, skipped, out, paper, counts, name))
                }
            }
        }
        streamList(modelStart, out, true)
        streamList(paperStart, paper, false)
        return finishDrawing(h, skipped, out, paper, counts, name)
    }

    private fun snapshotOf(h: Header, skipped: HashMap<String, Int>,
                           out: DxfParser.EntSink, paper: DxfParser.EntSink,
                           counts: HashMap<String, Int>, name: String): Drawing {
        val layers = LinkedHashMap(h.layerVis)
        for (e in out.ents) if (e.layer !in layers) layers[e.layer] = true
        val units = when (h.insunits) { 1 -> "inch"; 2 -> "ft"; 4 -> "mm"
            5 -> "cm"; 6 -> "m"; else -> "" }
        return Drawing(ArrayList(out.ents), layers, HashMap(skipped), name, units,
            HashMap(h.layerColors), ArrayList(paper.ents), "",
            out.flatTrimmed(), paper.flatTrimmed(), out.totalBounds(), paper.totalBounds())
            .also { it.blockCounts = HashMap(counts); it.dwgWarnings = h.warnings }
    }

    private fun readList(cur: Cursor, skipped: MutableMap<String, Int>, h: Header): List<Raw> {
        val n = cur.u32()
        if (n > 2_000_000) throw IllegalArgumentException("DWG_MODEL_LIST_TOO_BIG")
        val out = ArrayList<Raw>(min(n, 65_536L).toInt())
        for (i in 0 until n.toInt())
            out.add(readRaw(cur, skipped, h.nLayers.toInt(), h.ver, h.layerNames))
        return out
    }

    /** تخطي قائمة سجلات بلا تخصيص (أطوال الأنواع معروفة من المواصفة). */
    private fun skipList(cur: Cursor, ver: Int) {
        val n = cur.u32()
        if (n > 2_000_000) throw IllegalArgumentException("DWG_MODEL_LIST_TOO_BIG")
        repeat(n.toInt()) { skipRaw(cur, ver) }
    }
    private fun skipRaw(cur: Cursor, ver: Int) {
        val type = cur.u8(); cur.u16(); cur.i16()
        fun skipF64(k: Int) { cur.need(k * 8); cur.pos += k * 8 }
        fun skipStr() { val n = cur.u32()
            if (n > 1_048_576) throw IllegalArgumentException("DWG_MODEL_STR_TOO_BIG")
            cur.need(n.toInt()); cur.pos += n.toInt() }
        when (type) {
            1 -> skipF64(4)
            2 -> skipF64(5)
            3 -> { cur.u8(); val n = cur.u32()
                if (n > 1_000_000) throw IllegalArgumentException("DWG_MODEL_PTS_TOO_BIG")
                skipF64(n.toInt() * 3) }
            4 -> { skipF64(4); skipStr()
                if (ver >= 2) { skipF64(3); cur.i16(); cur.i16(); skipF64(1)
                    skipStr(); skipStr(); cur.u8() } }
            5 -> skipF64(2)
            6 -> skipF64(7)
            7 -> { cur.u8(); cur.u8(); val n = cur.u32()
                if (n > 1_000_000) throw IllegalArgumentException("DWG_MODEL_PTS_TOO_BIG")
                skipF64(n.toInt() * 3)
                val nk = cur.u32()
                if (nk > 1_000_002) throw IllegalArgumentException("DWG_MODEL_PTS_TOO_BIG")
                skipF64(nk.toInt()) }
            8 -> { cur.u32(); skipF64(5); cur.u16(); cur.u16(); skipF64(2) }
            9 -> { cur.u8(); skipStr(); skipF64(2); cur.u8()
                repeat(cur.u16()) { skipF64(5); repeat(cur.u16()) { skipF64(1) } }
                skipF64(1); repeat(cur.u16()) { cur.u32() }
                cur.u32(); cur.u8()
                repeat(cur.u16()) { cur.u8(); val np = cur.u32()
                    if (np > 1_000_000) throw IllegalArgumentException("DWG_MODEL_PTS_TOO_BIG")
                    skipF64(np.toInt() * 2) } }
            10 -> { cur.u8(); val np = cur.u32()
                if (np > 1_000_000) throw IllegalArgumentException("DWG_MODEL_PTS_TOO_BIG")
                skipF64(np.toInt() * 2) }
            else -> throw IllegalArgumentException("DWG_MODEL_BAD_TYPE:$type")
        }
    }

    /** المسار القديم للإنقاذ (salvage) فقط: يقرأ ما اكتمل من نموذج مقطوع. */
    private fun parseLegacy(bytes: ByteBuffer, name: String, salvage: Boolean): Drawing {
        val cur = Cursor(bytes)
        val skipped = HashMap<String, Int>()
        val h = readHeader(cur, skipped)
        val ver = h.ver; val nLayers = h.nLayers; val nBlocks = h.nBlocks
        val nSkipped = h.nSkipped; val layerNames = h.layerNames
        fun readListSalvage(): List<Raw> {
            val n = try { cur.u32() } catch (e: IllegalArgumentException) {
                if (salvage) return emptyList() else throw e }
            if (n > 2_000_000) throw IllegalArgumentException("DWG_MODEL_LIST_TOO_BIG")
            val out = ArrayList<Raw>(min(n, 65_536L).toInt())
            for (i in 0 until n.toInt()) {
                val checkpoint = cur.pos
                try { out.add(readRaw(cur, skipped, nLayers.toInt(), ver, layerNames)) }
                catch (e: IllegalArgumentException) {
                    if (!salvage) throw e
                    cur.pos = checkpoint
                    skipped["WORKER_DIED_PARTIAL"] =
                        (skipped["WORKER_DIED_PARTIAL"] ?: 0) + 1
                    break } }
            return out
        }
        val modelRaw = readListSalvage()
        val paperRaw = if (salvage && skipped.containsKey("WORKER_DIED_PARTIAL"))
            emptyList() else readListSalvage()
        val blocks = ArrayList<Block>(min(nBlocks, 65_536L).toInt())
        for (bi in 0 until nBlocks.toInt()) {
            val checkpoint = cur.pos
            try {
                val bname = cur.str(skipped)
                val base = Pt(cur.f64(), cur.f64())
                val flags = cur.u8()
                blocks.add(Block(bname, base, flags and 1 != 0, readListSalvage()))
            } catch (e: IllegalArgumentException) {
                if (!salvage) throw e
                cur.pos = checkpoint
                skipped["WORKER_DIED_PARTIAL"] =
                    (skipped["WORKER_DIED_PARTIAL"] ?: 0) + 1
                break } }
        if (!salvage) repeat(nSkipped.toInt()) {
            val kind = cur.str(skipped); val count = cur.u32()
            if (count > 0) skipped[kind] = (skipped[kind] ?: 0) + count.toInt()
        }
        val budget = Budget()
        val out = DxfParser.EntSink(); val paper = DxfParser.EntSink()
        expand(modelRaw, blocks, layerNames, Aff.ID, null, 0, 0, budget, skipped, out)
        expand(paperRaw, blocks, layerNames, Aff.ID, null, 0, 0, budget, skipped, paper)
        val counts = HashMap<String, Int>()
        fun countInserts(raws: List<Raw>) { for (r in raws) if (r is RInsert) {
            val bn = blocks.getOrNull(r.block.toInt())?.name ?: "?"
            counts[bn] = (counts[bn] ?: 0) + r.cols * r.rows } }
        countInserts(modelRaw); countInserts(paperRaw)
        return finishDrawing(h, skipped, out, paper, counts, name)
    }

    private fun readRaw(cur: Cursor, skipped: MutableMap<String, Int>, nLayers: Int, ver: Int = 1, layerNames: List<String> = emptyList()): Raw {
        val type = cur.u8(); val layer = cur.u16(); val color = cur.i16()
        if (layer >= nLayers) throw IllegalArgumentException("DWG_MODEL_BAD_LAYER")
        fun pt() = Pt(cur.f64(), cur.f64())
        return when (type) {
            1 -> RLine(layer, color, pt(), pt())
            2 -> RArc(layer, color, pt(), cur.f64(), cur.f64(), cur.f64())
            3 -> { val closed = cur.u8() != 0; val n = cur.u32()
                if (n > 1_000_000) throw IllegalArgumentException("DWG_MODEL_PTS_TOO_BIG")
                val pts = ArrayList<Pt>(min(n, 65_536L).toInt())
                val bulges = DoubleArray(n.toInt())
                for (i in 0 until n.toInt()) { pts.add(pt()); bulges[i] = cur.f64() }
                RPoly(layer, color, pts, bulges, closed) }
            4 -> { val p = pt(); val h = cur.f64(); val rot = cur.f64()
                val txt = cur.str(skipped)
                if (ver >= 2) RText(layer, color, p, h, rot, txt,
                    cur.f64(), cur.f64(), cur.i16(), cur.i16(), cur.f64(),
                    cur.str(skipped), cur.str(skipped), cur.u8() != 0)
                else RText(layer, color, p, h, rot, txt) }
            5 -> RPoint(layer, color, pt())
            6 -> REllipse(layer, color, pt(), pt(), cur.f64(), cur.f64(), cur.f64())
            7 -> { val closed = cur.u8() != 0; val degree = cur.u8()
                val n = cur.u32()
                if (n > 1_000_000) throw IllegalArgumentException("DWG_MODEL_PTS_TOO_BIG")
                val ctrl = ArrayList<Pt>(min(n, 65_536L).toInt())
                val w = DoubleArray(n.toInt())
                for (i in 0 until n.toInt()) { ctrl.add(pt()); w[i] = cur.f64() }
                val nk = cur.u32()
                if (nk > 1_000_002) throw IllegalArgumentException("DWG_MODEL_PTS_TOO_BIG")
                val knots = DoubleArray(nk.toInt()) { cur.f64() }
                RSpline(layer, color, ctrl, w, knots, degree, closed) }
            8 -> { val block = cur.u32(); val p = pt()
                RInsert(layer, color, block, p, cur.f64(), cur.f64(), cur.f64(),
                    cur.u16(), cur.u16(), cur.f64(), cur.f64()) }
            9 -> { val kindN = cur.u8(); val pat = cur.str(skipped)
                val ang = cur.f64(); val scale = cur.f64(); cur.u8() // style
                val ndef = cur.u16(); val defs = ArrayList<HatchDefLine>()
                repeat(ndef) { val a = cur.f64(); val o = pt(); val off = pt()
                    val nd = cur.u16(); val dashes = List(nd) { cur.f64() }
                    defs.add(HatchDefLine(a, o, off, dashes)) }
                val gang = cur.f64(); val ng = cur.u16()
                val grad = List(ng) { cur.u32().toInt() }
                val trueColor = cur.u32().toInt(); val alpha = cur.u8()
                val npaths = cur.u16(); val paths = ArrayList<List<Pt>>()
                repeat(npaths) { cur.u8(); val np = cur.u32()
                    if (np > 1_000_000) throw IllegalArgumentException("DWG_MODEL_PTS_TOO_BIG")
                    paths.add(List(np.toInt()) { pt() }) }
                val lname = layerNames.getOrElse(layer) { "0" }
                RFill(layer, color, FillE(paths,
                    when (kindN) { 0 -> "solid"; 2 -> "gradient"; else -> "pattern" },
                    pat, ang, scale, defs, grad, gang, lname, color, trueColor, alpha)) }
            10 -> { val isImage = cur.u8() != 0; val np = cur.u32()
                if (np > 1_000_000) throw IllegalArgumentException("DWG_MODEL_PTS_TOO_BIG")
                val pts = List(np.toInt()) { pt() }
                RMask(layer, color, MaskE(pts, isImage,
                    layerNames.getOrElse(layer) { "0" }, color)) }
            else -> throw IllegalArgumentException("DWG_MODEL_BAD_TYPE:$type")
        }
    }

    private fun expand(raws: List<Raw>, blocks: List<Block>, layerNames: List<String>,
                       aff: Aff, inheritLayer: String?, inheritColor: Int,
                       depth: Int, budget: Budget,
                       skipped: MutableMap<String, Int>, out: DxfParser.EntSink) {
        for (r in raws) if (!expandOne(r, blocks, layerNames, aff, inheritLayer,
                inheritColor, depth, budget, skipped, out)) return
    }
    /** يعيد false عند نفاد الميزانية (توقف كلي معلن بسجل LIMIT_*). */
    private fun expandOne(r: Raw, blocks: List<Block>, layerNames: List<String>,
                       aff: Aff, inheritLayer: String?, inheritColor: Int,
                       depth: Int, budget: Budget,
                       skipped: MutableMap<String, Int>, out: DxfParser.EntSink): Boolean {
            if (--budget.nodes < 0 || out.ents.size >= MAX_ENTITIES) {
                if (!budget.limitCounted) {
                    skipped["LIMIT_EXPANSION"] = (skipped["LIMIT_EXPANSION"] ?: 0) + 1
                    budget.limitCounted = true
                }
                return false
            }
            val rPts = when (r) { is RPoly -> r.pts.size; is RSpline -> 512
                is REllipse -> 256
                is RFill -> r.fill.paths.sumOf { it.size }
                is RMask -> r.mask.pts.size
                else -> 1 }
            budget.points -= rPts
            if (budget.points < 0) {
                if (!budget.limitCounted) { skipped["LIMIT_POINTS"] =
                    (skipped["LIMIT_POINTS"] ?: 0) + 1; budget.limitCounted = true }
                return false }
            val layerName = layerNames[r.layer]
            val layer = if (layerName == "0" && inheritLayer != null) inheritLayer else layerName
            val color = if (r.color == 0 && inheritColor != 0) inheritColor else r.color
            when (r) {
                is RLine -> out.add(LineE(aff.apply(r.a), aff.apply(r.b), layer, color))
                is RPoint -> out.add(PointE(aff.apply(r.p), layer, color))
                is RArc -> {
                    val sx = aff.sxMag; val sy = aff.syMag
                    if (abs(sx - sy) <= 1e-6 * max(sx, sy)) {
                        var a0 = r.a0 + aff.rotDeg; var a1 = r.a1 + aff.rotDeg
                        if (aff.mirrored) { val t = 2 * aff.rotDeg - r.a0
                            a0 = 2 * aff.rotDeg - r.a1; a1 = t }
                        out.add(CircleE(aff.apply(r.c), r.r * sx, a0, a1, layer, color))
                    } else { // مقياس غير منتظم: قوس يصبح إهليجيًا يُقرَّب
                        val pts = arcPoints(r.c, r.r, r.a0, r.a1).map { aff.apply(it) }
                        out.add(PolyE(pts, r.a1 - r.a0 >= 359.9, layer, color))
                    }
                }
                is RPoly -> out.add(PolyE(
                    if (aff.isId) bulgePoints(r.pts, r.bulges, r.closed)
                    else bulgePoints(r.pts, r.bulges, r.closed).map { aff.apply(it) },
                    r.closed, layer, color))
                is RText -> {
                    val text = DxfParser.cleanText(r.text)
                    // نص تنسيقي فارغ ليس فقدًا مرئيًا
                    if (text.isNotEmpty()) out.add(TextE(aff.apply(r.p), text,
                        r.h * aff.syMag, r.rot + aff.rotDeg, layer, color,
                        r.widthFactor, r.oblique, r.halign, r.valign,
                        r.rectWidth * aff.sxMag, r.style, r.font, r.annotative))
                }
                is RFill -> out.add(
                    if (aff.isId && r.fill.layer == layer && r.fill.color == color) r.fill
                    else r.fill.copy(
                        paths = if (aff.isId) r.fill.paths
                            else r.fill.paths.map { path -> path.map { aff.apply(it) } },
                        layer = layer, color = color))
                is RMask -> out.add(
                    if (aff.isId && r.mask.layer == layer) r.mask
                    else r.mask.copy(
                        pts = if (aff.isId) r.mask.pts else r.mask.pts.map { aff.apply(it) },
                        layer = layer))
                is REllipse -> {
                    val a = hypot(r.maj.x, r.maj.y); val ang = atan2(r.maj.y, r.maj.x)
                    var t1 = r.t1; if (t1 <= r.t0) t1 += 2 * PI
                    val segs = ceil((t1 - r.t0) / (PI / 32)).toInt().coerceIn(16, 256)
                    val pts = (0..segs).map { i ->
                        val t = r.t0 + i * (t1 - r.t0) / segs
                        val lx = a * cos(t); val ly = a * r.ratio * sin(t)
                        aff.apply(Pt(r.c.x + lx * cos(ang) - ly * sin(ang),
                                     r.c.y + lx * sin(ang) + ly * cos(ang))) }
                    out.add(PolyE(pts, t1 - r.t0 >= 2 * PI - 0.01, layer, color))
                }
                is RSpline -> {
                    val rawPts = splinePoints(r)
                    val pts = if (aff.isId) rawPts else rawPts.map { aff.apply(it) }
                    if (pts.size >= 2) out.add(PolyE(pts, r.closed, layer, color))
                    else skipped["SPLINE"] = (skipped["SPLINE"] ?: 0) + 1
                }
                is RInsert -> {
                    val blk = blocks.getOrNull(r.block.toInt())
                    when {
                        blk == null -> skipped["INSERT"] = (skipped["INSERT"] ?: 0) + 1
                        depth >= MAX_DEPTH ->
                            skipped["LIMIT_EXPANSION"] = (skipped["LIMIT_EXPANSION"] ?: 0) + 1
                        blk.xrefEmpty && blk.ents.isEmpty() ->
                            skipped["XREF"] = (skipped["XREF"] ?: 0) + 1
                        else -> {
                            val rotRad = Math.toRadians(r.rot)
                            for (cx in 0 until r.cols) for (ry in 0 until r.rows) {
                                if (--budget.nodes < 0) {
                                    if (!budget.limitCounted) {
                                        skipped["LIMIT_EXPANSION"] =
                                            (skipped["LIMIT_EXPANSION"] ?: 0) + 1
                                        budget.limitCounted = true
                                    }
                                    return false
                                }
                                val off = Pt(cx * r.dx, ry * r.dy)
                                val ins = Pt(r.p.x + off.x * cos(rotRad) - off.y * sin(rotRad),
                                             r.p.y + off.x * sin(rotRad) + off.y * cos(rotRad))
                                val child = aff.compose(
                                    Aff.insert(ins, blk.base, r.sx, r.sy, r.rot))
                                expand(blk.ents, blocks, layerNames, child,
                                    layer, color, depth + 1, budget, skipped, out)
                            }
                        }
                    }
                }
            }
            return true
    }

    private fun arcPoints(c: Pt, r: Double, a0: Double, a1: Double): List<Pt> {
        var sweep = a1 - a0
        while (sweep <= 0) sweep += 360.0
        val n = max(8, (sweep / 5).toInt())
        return (0..n).map { i ->
            val a = Math.toRadians(a0 + sweep * i / n)
            Pt(c.x + r * cos(a), c.y + r * sin(a)) }
    }

    /**
     * توسّع انتفاخات الأقواس بقوس دائري دقيق (لا تقريب مكافئي):
     * bulge = tan(زاوية القوس/4)، الموجب عكس عقارب الساعة من نقطة
     * البداية إلى النهاية فينتفخ يمين اتجاه السير. صيغة المركز كما
     * في LibreDWG geom.c bulge_to_arc (GPL-3.0-or-later) معاد تنفيذها.
     * عدد القطع تكيفي بزاوية القوس (≤ 11.25° للقطعة).
     */
    private fun bulgePoints(verts: List<Pt>, bulges: DoubleArray, closed: Boolean): List<Pt> {
        if (verts.size < 2) return verts
        if (bulges.all { it == 0.0 }) return verts // لا نسخ لقائمة النقاط أصلًا
        val pts = ArrayList<Pt>(verts.size)
        val n = if (closed) verts.size else verts.size - 1
        for (vi in 0 until n) {
            val a = verts[vi]; val b = verts[(vi + 1) % verts.size]
            val bulge = if (vi < bulges.size) bulges[vi] else 0.0
            pts.add(a)
            val chord = a.dist(b)
            if (abs(bulge) > 1e-12 && chord > 1e-12 && bulge.isFinite()) {
                val dx = b.x - a.x; val dy = b.y - a.y
                val h = (1.0 - bulge * bulge) / (4.0 * bulge)
                val cx = (a.x + b.x) / 2 - h * dy
                val cy = (a.y + b.y) / 2 + h * dx
                val r = chord * (1.0 + bulge * bulge) / (4.0 * abs(bulge))
                val a0 = atan2(a.y - cy, a.x - cx)
                val sweep = 4.0 * atan(bulge)
                val segs = ceil(abs(sweep) / (PI / 16)).toInt().coerceIn(2, 64)
                for (k in 1 until segs) {
                    val ang = a0 + sweep * k / segs
                    pts.add(Pt(cx + r * cos(ang), cy + r * sin(ang)))
                }
            }
        }
        if (!closed) pts.add(verts.last())
        return pts
    }

    /** تقييم B-spline عقلاني (de Boor)؛ احتياطي: نقاط التحكم نفسها. */
    private fun splinePoints(r: RSpline): List<Pt> {
        val n = r.ctrl.size; val deg = r.degree
        if (n < 2 || deg < 1 || deg >= n || r.knots.size < n + deg + 1)
            return r.ctrl
        val t0 = r.knots[deg]; val t1 = r.knots[n]
        if (!(t1 > t0)) return r.ctrl
        val samples = (n * 8).coerceIn(32, 512)
        val out = ArrayList<Pt>(samples + 1)
        for (s in 0..samples) {
            val u = t0 + (t1 - t0) * s / samples
            out.add(deBoor(r, u.coerceAtMost(t1 - 1e-12)))
        }
        if (r.closed && out.size > 1) out[out.lastIndex] = out.first()
        return out
    }

    private fun deBoor(r: RSpline, u: Double): Pt {
        val deg = r.degree; val knots = r.knots
        var k = deg
        while (k < r.ctrl.size - 1 && u >= knots[k + 1]) k++
        // نقاط متجانسة (x·w, y·w, w)
        val dx = DoubleArray(deg + 1); val dy = DoubleArray(deg + 1)
        val dw = DoubleArray(deg + 1)
        for (j in 0..deg) {
            val i = k - deg + j
            val w = if (r.w[i] > 0 && r.w[i].isFinite()) r.w[i] else 1.0
            dx[j] = r.ctrl[i].x * w; dy[j] = r.ctrl[i].y * w; dw[j] = w
        }
        for (level in 1..deg) {
            for (j in deg downTo level) {
                val i = k - deg + j
                val denom = knots[i + deg - level + 1] - knots[i]
                val alpha = if (denom > 0) (u - knots[i]) / denom else 0.0
                dx[j] = (1 - alpha) * dx[j - 1] + alpha * dx[j]
                dy[j] = (1 - alpha) * dy[j - 1] + alpha * dy[j]
                dw[j] = (1 - alpha) * dw[j - 1] + alpha * dw[j]
            }
        }
        return if (dw[deg] != 0.0) Pt(dx[deg] / dw[deg], dy[deg] / dw[deg])
               else r.ctrl[k]
    }
}
