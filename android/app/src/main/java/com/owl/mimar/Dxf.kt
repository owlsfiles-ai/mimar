// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import kotlin.math.*


/** OCS من اتجاه البثق 210/220/230 بخوارزمية المحور الاختياري.
 *  (0,0,1) أو الغياب هوية، فلا تتغير الرسومات العادية. */
internal class Ocs(val ax: DoubleArray, val ay: DoubleArray, val az: DoubleArray, val mirror: Boolean, val tilted: Boolean) {
    fun map(x: Double, y: Double, z: Double = 0.0) = Pt(
        x * ax[0] + y * ay[0] + z * az[0],
        x * ax[1] + y * ay[1] + z * az[1])
    fun rot(deg: Double): Double {
        val r = Math.toRadians(deg)
        val dx = cos(r) * ax[0] + sin(r) * ay[0]
        val dy = cos(r) * ax[1] + sin(r) * ay[1]
        return Math.toDegrees(atan2(dy, dx))
    }
}


private fun ocsCirclePts(o: Ocs, c: Pt, r: Double, a0: Double, a1: Double): List<Pt> {
    var sweep = a1 - a0
    while (sweep <= 0) sweep += 360.0
    if (sweep > 360.0) sweep = 360.0
    val n = max(8, min(96, ceil(sweep / 9.0).toInt()))
    val out = ArrayList<Pt>(n + 1)
    for (i in 0..n) {
        val a = Math.toRadians(a0 + sweep * i / n)
        out.add(o.map(c.x + r * cos(a), c.y + r * sin(a)))
    }
    return out
}

internal fun ocsOf(r: DxfParser.Raw): Ocs? {
    if (!r.has(210) && !r.has(220) && !r.has(230)) return null
    var nx = r.d(210, 0.0); var ny = r.d(220, 0.0); var nz = r.d(230, 1.0)
    var len = sqrt(nx * nx + ny * ny + nz * nz)
    if (!len.isFinite() || len < 1e-12) return null
    nx /= len; ny /= len; nz /= len
    if (abs(nx) < 1e-12 && abs(ny) < 1e-12 && nz > 0) return null
    var ax = if (abs(nx) < 1.0 / 64 && abs(ny) < 1.0 / 64)
        doubleArrayOf(nz, 0.0, -nx) else doubleArrayOf(-ny, nx, 0.0)
    var al = sqrt(ax[0] * ax[0] + ax[1] * ax[1] + ax[2] * ax[2])
    if (al < 1e-12) { ax = doubleArrayOf(1.0, 0.0, 0.0); al = 1.0 }
    ax = doubleArrayOf(ax[0] / al, ax[1] / al, ax[2] / al)
    val ay = doubleArrayOf(ny * ax[2] - nz * ax[1], nz * ax[0] - nx * ax[2], nx * ax[1] - ny * ax[0])
    val det = ax[0] * ay[1] - ay[0] * ax[1]
    val tilted = abs(nx) > 1e-9 || abs(ny) > 1e-9
    return Ocs(ax, ay, doubleArrayOf(nx, ny, nz), det < 0, tilted)
}

data class Pt(val x: Double, val y: Double) {
    operator fun plus(o: Pt) = Pt(x + o.x, y + o.y)
    fun dist(o: Pt) = hypot(x - o.x, y - o.y)
}
sealed class Ent { abstract val layer: String; abstract val color: Int; abstract val kind: String
    abstract fun bounds(): DoubleArray; abstract fun snaps(): List<Pt>; abstract fun describe(): String }
data class LineE(val a: Pt, val b: Pt, override val layer: String, override val color: Int) : Ent() {
    override val kind = "خط"; override fun bounds() = doubleArrayOf(min(a.x,b.x),min(a.y,b.y),max(a.x,b.x),max(a.y,b.y))
    override fun snaps() = listOf(a, b, Pt((a.x+b.x)/2,(a.y+b.y)/2))
    override fun describe() = "خط طوله ${fmt(a.dist(b))} من (${fmt(a.x)}, ${fmt(a.y)}) إلى (${fmt(b.x)}, ${fmt(b.y)})" }
data class CircleE(val c: Pt, val r: Double, val a0: Double = 0.0, val a1: Double = 360.0,
    override val layer: String, override val color: Int) : Ent() {
    override val kind = if (a1 - a0 >= 359.9) "دائرة" else "قوس"
    override fun bounds() = doubleArrayOf(c.x-r,c.y-r,c.x+r,c.y+r)
    override fun snaps() = listOf(c) + listOf(a0,a1).map { Pt(c.x+r*cos(Math.toRadians(it)), c.y+r*sin(Math.toRadians(it))) }
    override fun describe() = "$kind نصف قطره ${fmt(r)} ومركزه (${fmt(c.x)}, ${fmt(c.y)})" }
data class PolyE(val pts: List<Pt>, val closed: Boolean, override val layer: String, override val color: Int,
    val srcVerts: List<Pair<Pt, Double>>? = null, val srcSig: String? = null) : Ent() {
    override val kind = "متعدد خطوط"
    override fun bounds(): DoubleArray { var b = doubleArrayOf(1e18,1e18,-1e18,-1e18)
        for (p in pts) { b[0]=min(b[0],p.x); b[1]=min(b[1],p.y); b[2]=max(b[2],p.x); b[3]=max(b[3],p.y) }; return b }
    override fun snaps() = pts
    override fun describe(): String { var L=0.0; for(i in 1 until pts.size) L+=pts[i].dist(pts[i-1])
        if(closed && pts.size>2) L+=pts.last().dist(pts.first()); return "متعدد خطوط ${pts.size} نقطة طوله ${fmt(L)}${if(closed)" مغلق" else ""}" } }
data class TextE(val p: Pt, val text: String, val h: Double, val rot: Double,
    override val layer: String, override val color: Int,
    val widthFactor: Double = 1.0, val obliqueDeg: Double = 0.0,
    val halign: Int = 0, val valign: Int = 0, val rectWidth: Double = 0.0,
    val style: String = "", val font: String = "", val annotative: Boolean = false) : Ent() {
    override val kind = "نص"; override fun bounds() = doubleArrayOf(p.x,p.y,p.x+max(h,0.1)*text.length*0.35,p.y+max(h,0.1))
    override fun snaps() = listOf(p); override fun describe() = "نص: $text" }
/** تعبئة HATCH/MPOLYGON: حدود متعددة بجزر، صلب/نمط بخطوط تعريف/تدرج. */
data class HatchDefLine(val angleDeg: Double, val origin: Pt, val offset: Pt,
                        val dashes: List<Double>)
data class FillE(val paths: List<List<Pt>>, val fillKind: String, // solid|pattern|gradient
    val patternName: String, val angleDeg: Double, val scale: Double,
    val defLines: List<HatchDefLine>, val gradientRgb: List<Int>,
    val gradientAngleDeg: Double, override val layer: String,
    override val color: Int, val trueColor: Int = 0, val alpha: Int = 255) : Ent() {
    override val kind = "تعبئة"
    override fun bounds(): DoubleArray { var b = doubleArrayOf(1e18,1e18,-1e18,-1e18)
        for (path in paths) for (p in path) { b[0]=min(b[0],p.x); b[1]=min(b[1],p.y)
            b[2]=max(b[2],p.x); b[3]=max(b[3],p.y) }
        return if (b[0] > b[2]) doubleArrayOf(0.0,0.0,0.0,0.0) else b }
    override fun snaps() = paths.flatten()
    override fun describe(): String { val b = bounds()
        return "تعبئة $patternName ${paths.size} حدًا، مساحة حدودها ${fmt(abs((b[2]-b[0])*(b[3]-b[1])))}" } }
/** قناع WIPEOUT/IMAGE: يُرسم بلون الخلفية فيخفي ما تحته كما في CAD. */
data class MaskE(val pts: List<Pt>, val isImage: Boolean,
    override val layer: String, override val color: Int) : Ent() {
    override val kind = if (isImage) "صورة مقصوصة" else "قناع مسح"
    override fun bounds(): DoubleArray { var b = doubleArrayOf(1e18,1e18,-1e18,-1e18)
        for (p in pts) { b[0]=min(b[0],p.x); b[1]=min(b[1],p.y); b[2]=max(b[2],p.x); b[3]=max(b[3],p.y) }
        return if (b[0] > b[2]) doubleArrayOf(0.0,0.0,0.0,0.0) else b }
    override fun snaps() = pts
    override fun describe() = "$kind ${pts.size} نقطة" }
data class PointE(val p: Pt, override val layer: String, override val color: Int) : Ent() {
    override val kind = "نقطة"; override fun bounds() = doubleArrayOf(p.x,p.y,p.x,p.y)
    override fun snaps() = listOf(p); override fun describe() = "نقطة (${fmt(p.x)}, ${fmt(p.y)})" }

fun fmt(v: Double): String = if (abs(v) >= 1000 || (abs(v) < 0.01 && v != 0.0)) "%.3g".format(java.util.Locale.ROOT, v) else "%.3f".format(java.util.Locale.ROOT, v).trimEnd('0').trimEnd('.')

class Drawing(val entities: List<Ent>, val layers: Map<String, Boolean>, val skipped: Map<String, Int>,
              val name: String, val units: String = "", val layerColors: Map<String,Int> = emptyMap(),
              val paperEntities: List<Ent> = emptyList(), var sourceNote: String = "",
              /** حدود كل كيان مسطحة [minX,minY,maxX,maxY]×n بناها المحلل أثناء
               *  التحليل؛ يعيد CadView استعمالها فلا يعيد حساب حدود 500k كيان
               *  ولا يحتفظ بـ DoubleArray منفصلة لكل كيان. null = تُحسب عند الحاجة. */
              val boundsFlat: DoubleArray? = null,
              val paperBoundsFlat: DoubleArray? = null,
              precomputedBounds: DoubleArray? = null,
              precomputedPaperBounds: DoubleArray? = null) {
    /** تحذيرات تحويل DWG من الجسر: -1 = غير معروف (ليس DWG أو جسر قديم). */
    var dwgWarnings: Int = -1
    /** عدّ إدراجات الكتل قبل التوسيع وسماتها (بحث/عدّ احترافي). */
    var blockCounts: Map<String, Int> = emptyMap()
    var layerMeta: Map<String, String> = emptyMap()
    var dwgWarningCode: String = ""
    val paperBounds: DoubleArray = precomputedPaperBounds ?: boundsOf(paperEntities)
    companion object { fun boundsOf(list: List<Ent>): DoubleArray {
        if (list.isEmpty()) return doubleArrayOf(0.0,0.0,100.0,100.0)
        var b = doubleArrayOf(1e18,1e18,-1e18,-1e18)
        for (e in list) { val eb = e.bounds(); b[0]=min(b[0],eb[0]); b[1]=min(b[1],eb[1]); b[2]=max(b[2],eb[2]); b[3]=max(b[3],eb[3]) }
        if (b[2]-b[0] < 1e-9) { b[0]-=1; b[2]+=1 }; if (b[3]-b[1] < 1e-9) { b[1]-=1; b[3]+=1 }; return b }
        /** حدود مسطحة لكل الكيانات دفعة واحدة (لمن لا يملكها من المحلل). */
        fun flatBoundsOf(list: List<Ent>): DoubleArray {
            val flat = DoubleArray(list.size * 4)
            for (i in list.indices) { val eb = list[i].bounds()
                flat[i*4] = eb[0]; flat[i*4+1] = eb[1]; flat[i*4+2] = eb[2]; flat[i*4+3] = eb[3] }
            return flat } }
    val bounds: DoubleArray = precomputedBounds ?: boundsOf(entities)
    /** هل اقتُطع الرسم عند سقف ذاكرة/كيانات؟ (تدهور معلن لا صامت) */
    val truncated: Boolean get() = skipped.keys.any { it.startsWith("LIMIT_") }
    fun texts() = entities.filterIsInstance<TextE>()
}

object DxfParser {
    const val MAX_ENTITIES = 500_000
    /** سقف نقاط متعددات الخطوط/التعبئات الكلي: كيان واحد عملاق لا يقتل الفتح. */
    const val MAX_POINTS = 4_000_000
    /** سقف أزواج رمز/قيمة المخزنة لكتل BLOCKS (وحدها ما يُحتفظ به خامًا). */
    private const val MAX_BLOCK_PAIRS = 3_000_000
    private const val MAX_PENDING_INSERTS = 100_000
    /** ميزانية توسّع لكل عملية تحليل على حدة (لا حالة ساكنة مشتركة بين خيوط). */
    private class Budget {
        var entities = MAX_ENTITIES; var nodes = 2_000_000; var points = MAX_POINTS
        var limitCounted = false
    }

    /** مصدر أزواج رمز/قيمة متدفق: سطر بسطر، لا قائمة أزواج ولا نسخ نص كامل.
     *  كان التحليل القديم يبني split لكل الأسطر + ArrayList<Pair> لكل الأزواج
     *  + Raw بـ HashMap لكل كيان قبل أي تحويل: ملف 31MB/500k كيان مات OOM
     *  في كومة 512MB عند بناء الأزواج، و1M كيان تجاوز سقف 4M زوج ففشل كليًا. */
    private interface PairSource {
        var code: Int; var value: String
        fun next(): Boolean
    }
    private class ReaderSource(private val reader: java.io.BufferedReader) : PairSource {
        override var code = 0; override var value = ""
        private var pushed: String? = null
        fun pushLine(s: String) { pushed = s }
        private fun line(): String? { val p = pushed; pushed = null; return p ?: reader.readLine() }
        override fun next(): Boolean {
            while (true) {
                val codeLine = line() ?: return false
                code = codeLine.trim().toIntOrNull() ?: continue
                value = line() ?: return false
                return true
            }
        }
    }
    private class StringSource(private val text: String) : PairSource {
        override var code = 0; override var value = ""
        private var pos = 0
        private fun line(): String? {
            if (pos >= text.length) return null
            val nl = text.indexOf('\n', pos)
            val end = if (nl < 0) text.length else nl
            var s = text.substring(pos, end)
            if (s.endsWith('\r')) s = s.dropLast(1)
            pos = if (nl < 0) text.length else nl + 1
            return s
        }
        override fun next(): Boolean {
            while (true) {
                val codeLine = line() ?: return false
                code = codeLine.trim().toIntOrNull() ?: continue
                value = line() ?: return false
                return true
            }
        }
    }

    fun parse(rawText: String, name: String): Drawing {
        val text = rawText.removePrefix("\uFEFF")
        if (text.startsWith("AutoCAD Binary DXF")) throw IllegalArgumentException("DXF_BINARY")
        if (text.startsWith("AC10") || text.startsWith("AC1.")) throw IllegalArgumentException("DXF_IS_DWG")
        if (text.length < 8) throw IllegalArgumentException("DXF_EMPTY")
        return parsePairs(StringSource(text), name, MAX_ENTITIES, null)
    }

    /** تحليل تدفقي من تيار (ملف على القرص): ذاكرة الذروة ≈ الكيانات الناتجة
     *  وحدها + كتل BLOCKS، لا نسخ من النص. [charset] لملفات windows-1256 مثلًا. */
    fun parse(input: java.io.InputStream, name: String,
              charset: java.nio.charset.Charset = Charsets.UTF_8,
              maxEntities: Int = MAX_ENTITIES): Drawing =
        parseProgressive(input, name, charset, maxEntities, null)

    /**
     * فتح تقدمي: [onChunk] يستلم لقطة Drawing قابلة للعرض بعد أول
     * [firstChunkEntities] كيانًا ثم كل [chunkEntities]، والنهائية هي المعادة.
     * اللقطات تحمل حدودًا مسطحة وحدودًا كلية محسوبة تدريجيًا فلا إعادة مسح.
     * بلوغ سقف الكيانات/النقاط يقتطع بسجل LIMIT_* ويعيد ما اكتمل، لا يفشل.
     */
    fun parseProgressive(input: java.io.InputStream, name: String,
                         charset: java.nio.charset.Charset = Charsets.UTF_8,
                         maxEntities: Int = MAX_ENTITIES,
                         onChunk: ((Drawing) -> Unit)?): Drawing {
        val reader = java.io.BufferedReader(
            java.io.InputStreamReader(input, charset), 1 shl 16)
        val first = reader.readLine() ?: throw IllegalArgumentException("DXF_EMPTY")
        val head = first.removePrefix("\uFEFF")
        if (head.startsWith("AutoCAD Binary DXF")) throw IllegalArgumentException("DXF_BINARY")
        if (head.startsWith("AC10") || head.startsWith("AC1.")) throw IllegalArgumentException("DXF_IS_DWG")
        val src = ReaderSource(reader); src.pushLine(head)
        return parsePairs(src, name, maxEntities, onChunk)
    }

    /** مجمّع كيانات بحدود مسطحة وكلية متزايدة (لا مسح لاحق). */
    internal class EntSink {
        val ents = ArrayList<Ent>()
        var flat = DoubleArray(4096)
        val total = doubleArrayOf(1e18, 1e18, -1e18, -1e18)
        fun add(e: Ent) {
            val eb = e.bounds()
            if (ents.size * 4 + 4 > flat.size) flat = flat.copyOf(max(flat.size * 2, 4096))
            val o = ents.size * 4
            flat[o] = eb[0]; flat[o+1] = eb[1]; flat[o+2] = eb[2]; flat[o+3] = eb[3]
            if (eb[0] < total[0]) total[0] = eb[0]; if (eb[1] < total[1]) total[1] = eb[1]
            if (eb[2] > total[2]) total[2] = eb[2]; if (eb[3] > total[3]) total[3] = eb[3]
            ents.add(e)
        }
        fun addAll(list: List<Ent>) { for (e in list) add(e) }
        fun flatTrimmed(): DoubleArray = flat.copyOf(ents.size * 4)
        fun totalBounds(): DoubleArray {
            if (ents.isEmpty()) return doubleArrayOf(0.0, 0.0, 100.0, 100.0)
            val b = total.copyOf()
            if (b[2] - b[0] < 1e-9) { b[0] -= 1; b[2] += 1 }
            if (b[3] - b[1] < 1e-9) { b[1] -= 1; b[3] += 1 }
            return b
        }
    }

    private fun parsePairs(src: PairSource, name: String, maxEntities: Int,
                           onChunk: ((Drawing) -> Unit)?): Drawing {
        var section = ""
        val layerVis = LinkedHashMap<String, Boolean>()
        val layerColors = HashMap<String, Int>()
        var units = ""
        var wantInsunits = false
        val blocks = HashMap<String, MutableList<Raw>>()
        val blockBase = HashMap<String, Pt>()
        var curBlock: String? = null
        var blockPairs = 0
        val skipped = HashMap<String, Int>()
        val out = EntSink(); val paper = EntSink()
        val budget = Budget().also { it.entities = maxEntities }
        val intern = HashMap<String, String>()
        fun intern(s: String): String = intern.getOrPut(s) { s }
        val blockCounts = HashMap<String, Int>()
        val pendingInserts = ArrayList<Raw>()
        var pairCount = 0L
        var capped = false
        var nextChunkAt = 20_000

        fun snapshot(): Drawing {
            val layers = LinkedHashMap(layerVis)
            for (e in out.ents) if (e.layer !in layers) layers[e.layer] = true
            return Drawing(ArrayList(out.ents), layers, HashMap(skipped), name, units,
                HashMap(layerColors), ArrayList(paper.ents), "",
                out.flatTrimmed(), paper.flatTrimmed(),
                out.totalBounds(), paper.totalBounds())
                .also { it.blockCounts = HashMap(blockCounts) }
        }
        fun maybeChunk() {
            if (onChunk != null && out.ents.size >= nextChunkAt) {
                nextChunkAt = out.ents.size + 50_000
                onChunk(snapshot())
            }
        }
        fun emit(raw: Raw) {
            if (raw.type == "INSERT") {
                val bn = raw.s(2) ?: "?"
                blockCounts[bn] = (blockCounts[bn] ?: 0) + 1
                // كتلة لم تُعرّف بعد (ترتيب أقسام غير قياسي): أجّل لنهاية الملف
                if (bn !in blocks && pendingInserts.size < MAX_PENDING_INSERTS) {
                    pendingInserts.add(raw); return
                }
            }
            if (out.ents.size + paper.ents.size >= maxEntities) {
                if (!capped) { skipped["LIMIT_ENTITIES"] =
                    (skipped["LIMIT_ENTITIES"] ?: 0) + 1; capped = true }
                return
            }
            val sink = if (raw.int(67) == 1) paper else out
            convert(raw, blocks, blockBase, 0, skipped, budget, ::intern)
                ?.let { sink.addAll(it) }
            maybeChunk()
        }

        var cur: Raw? = null
        var polyRaw: Raw? = null
        var polyInBlock: String? = null
        val polyPts = ArrayList<Pt>()
        val polyBulges = ArrayList<Double>()
        fun addPolyVertex(c: Raw) {
            val pt = c.pt(10, 20) ?: return
            if (polyPts.size >= 1_000_000) return
            polyPts.add(pt)
            polyBulges.add(c.d(42, 0.0))
        }
        fun flushPoly() {
            val r = polyRaw ?: return; polyRaw = null
            val inBlock = polyInBlock; polyInBlock = null
            // انتفاخ رؤوس POLYLINE القديمة (رمز 42) كان يُسقط فيُرسم القوس
            // وترًا مستقيمًا. نحوّلها إلى LWPOLYLINE مكافئة فتمر بمسار القوس
            // الدقيق نفسه. شبكات المضلعات وpolyface (70: 16/64) بلا أقواس.
            val flags = r.int(70)
            val mesh = (flags and 16) != 0 || (flags and 64) != 0
            val hasBulge = !mesh && polyBulges.any { it != 0.0 && it.isFinite() }
            if (inBlock != null || hasBulge) {
                // POLYLINE داخل كتلة: تُخزن LWPOLYLINE مكافئة (كانت تُسقط سابقًا)
                if (polyPts.size >= 2) {
                    val lw = Raw("LWPOLYLINE")
                    lw.add(8, r.layer()); if (r.has(62)) lw.add(62, r.int(62).toString())
                    if (r.has(67)) lw.add(67, r.int(67).toString())
                    if (r.has(210)) lw.add(210, r.d(210).toString())
                    if (r.has(220)) lw.add(220, r.d(220).toString())
                    if (r.has(230)) lw.add(230, r.d(230).toString())
                    lw.add(70, if ((flags and 1) == 1) "1" else "0")
                    for (i in polyPts.indices) {
                        val pt = polyPts[i]
                        lw.add(10, pt.x.toString()); lw.add(20, pt.y.toString())
                        val b = if (i < polyBulges.size) polyBulges[i] else 0.0
                        if (!mesh && b != 0.0 && b.isFinite()) lw.add(42, b.toString())
                    }
                    if (inBlock != null) {
                        if (blockPairs + lw.size <= MAX_BLOCK_PAIRS) {
                            blockPairs += lw.size
                            blocks.getOrPut(inBlock) { ArrayList() }.add(lw)
                        } else skipped["LIMIT_BLOCKS"] = (skipped["LIMIT_BLOCKS"] ?: 0) + 1
                    } else {
                        emit(lw)
                    }
                }
                polyPts.clear(); polyBulges.clear(); return
            }
            if (polyPts.size >= 2) {
                if (budget.points - polyPts.size < 0) {
                    skipped["LIMIT_POINTS"] = (skipped["LIMIT_POINTS"] ?: 0) + 1
                } else {
                    budget.points -= polyPts.size
                    val sink = if (r.int(67) == 1) paper else out
                    val o = if ((r.int(70) and 8) != 0) null else ocsOf(r)
                    val mapped = if (o == null) ArrayList(polyPts) else polyPts.map { o.map(it.x, it.y) }
                    sink.add(PolyE(mapped, (r.int(70) and 1) == 1,
                        intern(r.layer()), r.color()))
                    maybeChunk()
                }
            }
            polyPts.clear(); polyBulges.clear()
        }
        // جدول الطبقات أثناء TABLES
        var lname: String? = null; var lcolor = 7; var lflags = 0
        fun commitLayer() {
            val n = lname ?: return
            val key = intern(n)
            layerVis[key] = lcolor >= 0 && (lflags and 1) == 0
            layerColors[key] = abs(lcolor)
            lname = null; lcolor = 7; lflags = 0
        }
        fun flush() {
            val c = cur ?: return; cur = null
            if (c.overflow) {
                skipped["LIMIT_POINTS"] = (skipped["LIMIT_POINTS"] ?: 0) + 1
                if (c.type == "POLYLINE") { polyRaw = null; polyPts.clear(); polyBulges.clear() }
                return
            }
            when {
                c.type == "BLOCK" && curBlock != null ->
                    blockBase[curBlock!!] = c.pt(10, 20) ?: Pt(0.0, 0.0)
                section == "BLOCKS" && curBlock != null && c.type == "POLYLINE" -> {
                    flushPoly(); polyRaw = c; polyInBlock = curBlock }
                section == "BLOCKS" && c.type == "VERTEX" && polyRaw != null ->
                    addPolyVertex(c)
                section == "BLOCKS" && c.type == "SEQEND" -> flushPoly()
                section == "BLOCKS" && curBlock != null &&
                    c.type != "BLOCK" && c.type != "ENDBLK" -> {
                    if (blockPairs + c.size <= MAX_BLOCK_PAIRS) {
                        blockPairs += c.size
                        blocks.getOrPut(curBlock!!) { ArrayList() }.add(c)
                    } else if (!budget.limitCounted) {
                        skipped["LIMIT_BLOCKS"] = (skipped["LIMIT_BLOCKS"] ?: 0) + 1
                        budget.limitCounted = true
                    }
                }
                section == "ENTITIES" -> {
                    if (c.type == "POLYLINE") { flushPoly(); polyRaw = c }
                    else if (c.type == "VERTEX" && polyRaw != null) {
                        addPolyVertex(c)
                    } else if (c.type == "SEQEND") flushPoly()
                    else { flushPoly(); emit(c) }
                }
            }
        }

        var pendingCode = -1; var pendingValue: String? = null
        while (true) {
            val code: Int; val value: String
            if (pendingValue != null) { code = pendingCode; value = pendingValue!!; pendingValue = null }
            else { if (!src.next()) break; code = src.code; value = src.value }
            pairCount++
            if (code == 0) {
                flush(); commitLayer()
                when (val v = value.trim()) {
                    "SECTION" -> {
                        if (src.next()) {
                            if (src.code == 2) { section = src.value.trim(); pairCount++ }
                            else { pendingCode = src.code; pendingValue = src.value }
                        }
                    }
                    "ENDSEC" -> { flushPoly(); section = ""; curBlock = null }
                    "EOF" -> break
                    "ENDBLK" -> { curBlock = null; cur = Raw(v) }
                    else -> if (section == "ENTITIES" || section == "BLOCKS" ||
                        section == "TABLES") cur = Raw(v)
                }
                if (out.ents.size >= maxEntities && section == "ENTITIES" &&
                    value.trim() !in setOf("ENDSEC", "EOF", "SEQEND")) {
                    // سقف معلن: نعرض ما اكتمل بدل رفض الملف كله
                    skipped["LIMIT_ENTITIES"] = (skipped["LIMIT_ENTITIES"] ?: 0) + 1
                    capped = true; break
                }
            } else {
                if (section == "HEADER") {
                    if (code == 9 && value.trim() == "\$INSUNITS") wantInsunits = true
                    else if (wantInsunits && code == 70) {
                        units = when (value.trim().toIntOrNull()) {
                            1 -> "inch"; 2 -> "ft"; 4 -> "mm"; 5 -> "cm"; 6 -> "m"; else -> "" }
                        wantInsunits = false
                    }
                }
                val c = cur
                if (c != null) {
                    c.add(code, value)
                    if (c.type == "BLOCK" && code == 2) curBlock = intern(value.trim())
                    if (c.type == "LAYER" && section == "TABLES") when (code) {
                        2 -> lname = value.trim()
                        62 -> lcolor = value.trim().toIntOrNull() ?: 7
                        70 -> lflags = value.trim().toIntOrNull() ?: 0
                    }
                }
            }
        }
        flush(); flushPoly(); commitLayer()
        if (pairCount < 2) throw IllegalArgumentException("DXF_EMPTY")
        // إدراجات مؤجلة عُرّفت كتلها لاحقًا (أو بقيت غائبة فتُعلَّم XREF)
        for (raw in pendingInserts) {
            if (out.ents.size >= maxEntities) {
                skipped["LIMIT_ENTITIES"] = (skipped["LIMIT_ENTITIES"] ?: 0) + 1; break
            }
            val sink = if (raw.int(67) == 1) paper else out
            convert(raw, blocks, blockBase, 0, skipped, budget, ::intern)
                ?.let { sink.addAll(it) }
        }
        for (e in out.ents) if (e.layer !in layerVis) layerVis[e.layer] = true
        for (e in paper.ents) if (e.layer !in layerVis) layerVis[e.layer] = true
        if (out.ents.isEmpty() && paper.ents.isEmpty())
            throw IllegalArgumentException("DXF_NO_ENTITIES:" +
                skipped.entries.joinToString { "${it.key}×${it.value}" })
        return Drawing(out.ents, layerVis, skipped, name, units, layerColors,
            paper.ents, "", out.flatTrimmed(), paper.flatTrimmed(),
            out.totalBounds(), paper.totalBounds())
            .also { it.blockCounts = blockCounts }
    }
    /** كيان خام مدمج: مصفوفتا رموز/قيم متناميتان بدل HashMap+قائمة أزواج
     *  لكل كيان (كانا أكبر مستهلك ذاكرة في التحليل القديم). البحث خطي صغير. */
    class Raw(val type: String) {
        private var codes = IntArray(8)
        private var vals = arrayOfNulls<String>(8)
        var size = 0; private set
        var overflow = false; private set
        fun add(c: Int, v: String) {
            // كيان واحد عملاق (ملايين النقاط) لا يبتلع الذاكرة قبل التحويل
            if (size >= 2_000_000) { overflow = true; return }
            if (size == codes.size) { codes = codes.copyOf(size * 2); vals = vals.copyOf(size * 2) }
            codes[size] = c; vals[size] = v; size++
        }
        fun s(c: Int): String? { for (i in 0 until size) if (codes[i] == c) return vals[i]?.trim(); return null }
        fun has(c: Int): Boolean { for (i in 0 until size) if (codes[i] == c) return true; return false }
        fun d(c: Int, def: Double = 0.0) = s(c)?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: def
        fun int(c: Int) = s(c)?.toIntOrNull() ?: 0
        fun pt(cx: Int, cy: Int): Pt? { val x = s(cx)?.toDoubleOrNull(); val y = s(cy)?.toDoubleOrNull()
            return if (x != null && y != null && x.isFinite() && y.isFinite() && abs(x) < 1e12 && abs(y) < 1e12) Pt(x, y) else null }
        fun layer() = s(8) ?: "0"; fun color() = if (has(62)) int(62) else 7
        /** تجوال مرتب بلا تخزين أزواج. */
        val order: Iterable<Pair<Int, String>> get() = Iterable {
            object : Iterator<Pair<Int, String>> {
                private var i = 0
                override fun hasNext() = i < size
                override fun next(): Pair<Int, String> { val r = codes[i] to (vals[i] ?: ""); i++; return r }
            }
        }
    }
    private fun convert(r: Raw, blocks: Map<String,List<Raw>>, blockBase: Map<String,Pt>, depth: Int, skipped: MutableMap<String,Int>, budget: Budget, intern: (String) -> String = { it }): List<Ent>? {
        val layer = intern(r.layer())
        fun chargePts(n: Int): Boolean {
            if (budget.points - n < 0) {
                skipped["LIMIT_POINTS"] = (skipped["LIMIT_POINTS"] ?: 0) + 1; return false }
            budget.points -= n; return true }
        if (--budget.nodes < 0 || (r.type != "INSERT" && --budget.entities < 0)) {
            if (!budget.limitCounted) {
                skipped["LIMIT_EXPANSION"] = (skipped["LIMIT_EXPANSION"] ?: 0) + 1
                budget.limitCounted = true }
            return null }
        fun skip(): List<Ent>? { skipped[r.type] = (skipped[r.type] ?: 0) + 1; return null }
        return when (r.type) {
            "LINE" -> { val a = r.pt(10,20); val b = r.pt(11,21)
                if (a != null && b != null) listOf(LineE(a,b,layer,r.color())) else skip() }
            "CIRCLE" -> r.pt(10,20)?.let { c0 ->
                val o = ocsOf(r); val rad = abs(r.d(40))
                if (o == null) listOf(CircleE(c0, rad, 0.0, 360.0, layer, r.color()))
                else if (!o.tilted) listOf(CircleE(o.map(c0.x, c0.y), rad, 0.0, 360.0, layer, r.color()))
                else listOf(PolyE(ocsCirclePts(o, c0, rad, 0.0, 360.0), true, layer, r.color()))
            } ?: skip()
            "ARC" -> r.pt(10,20)?.let { c0 ->
                val o = ocsOf(r); val rad = abs(r.d(40)); var a0 = r.d(50); var a1 = r.d(51)
                if (o == null) listOf(CircleE(c0, rad, a0, a1, layer, r.color()))
                else if (!o.tilted) {
                    if (o.mirror) { val t = 180.0 - a0; a0 = 180.0 - a1; a1 = t }
                    listOf(CircleE(o.map(c0.x, c0.y), rad, a0, a1, layer, r.color()))
                } else listOf(PolyE(ocsCirclePts(o, c0, rad, a0, a1), false, layer, r.color()))
            } ?: skip()
            "POINT" -> r.pt(10,20)?.let { p -> val o = ocsOf(r); listOf(PointE(if (o == null) p else o.map(p.x, p.y), layer, r.color())) } ?: skip()
            "TEXT", "ATTRIB", "ATTDEF" -> { val t = cleanText(r.s(1) ?: "")
                if (t.isEmpty()) skip() else {
                    val o = ocsOf(r); val p0 = r.pt(10,20) ?: Pt(0.0,0.0)
                    listOf(TextE(if (o == null) p0 else o.map(p0.x, p0.y), t, r.d(40, 1.0), if (o == null) r.d(50) else o.rot(r.d(50)), layer, r.color()))
                } }
            "MTEXT" -> { val sb = StringBuilder(); for ((c,v) in r.order) if (c == 3) sb.append(v)
                sb.append(r.s(1) ?: ""); val t = cleanText(sb.toString())
                if (t.isEmpty()) skip() else {
                    val o = ocsOf(r); val p0 = r.pt(10,20) ?: Pt(0.0,0.0)
                    listOf(TextE(if (o == null) p0 else o.map(p0.x, p0.y), t, r.d(40, 1.0), if (o == null) r.d(50) else o.rot(r.d(50)), layer, r.color()))
                } }
            "LWPOLYLINE" -> { val verts = ArrayList<Pair<Pt,Double>>(); var x: Double? = null; var lastY: Double? = null
                for ((c,v) in r.order) { when (c) {
                    10 -> x = v.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
                    20 -> { val y = v.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
                        if (x != null && y != null) { verts.add(Pt(x!!, y) to 0.0); lastY = y }; x = null }
                    42 -> if (verts.isNotEmpty()) verts[verts.lastIndex] =
                        verts.last().first to (v.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0) } }
                if (verts.size < 2) skip() else {
                    val closed = (r.int(70) and 1) == 1; val pts = ArrayList<Pt>()
                    val n = if (closed) verts.size else verts.size - 1
                    for (vi in 0 until n) { val (a, bulge) = verts[vi]; val b = verts[(vi+1) % verts.size].first
                        pts.add(a)
                        val chord = a.dist(b)
                        if (abs(bulge) > 1e-12 && chord > 1e-12 && bulge.isFinite()) {
                            // قوس دائري دقيق لا تقريب مكافئي (كما في DwgModel.bulgePoints):
                            // bulge = tan(زاوية القوس/4)، الموجب عكس عقارب الساعة
                            // من a إلى b فينتفخ يمين اتجاه السير.
                            val dx = b.x - a.x; val dy = b.y - a.y
                            val h = (1.0 - bulge * bulge) / (4.0 * bulge)
                            val cx = (a.x + b.x) / 2 - h * dy
                            val cy = (a.y + b.y) / 2 + h * dx
                            val r = chord * (1.0 + bulge * bulge) / (4.0 * abs(bulge))
                            val a0 = atan2(a.y - cy, a.x - cx)
                            val sweep = 4.0 * atan(bulge)
                            val segs = ceil(abs(sweep) / (PI / 16)).toInt().coerceIn(2, 64)
                            for (k in 1 until segs) { val ang = a0 + sweep * k / segs
                                pts.add(Pt(cx + r * cos(ang), cy + r * sin(ang))) } } }
                    if (!closed) pts.add(verts.last().first)
                    if (!chargePts(pts.size)) skip()
                    else {
                        val o = ocsOf(r)
                        val mapped = if (o == null) pts else pts.map { o.map(it.x, it.y, r.d(38, 0.0)) }
                        // احفظ الانتفاخ الأصلي للتصدير فقط إن لم يُحوَّل OCS:
                        // srcVerts بإحداثيات OCS، والتصدير يكتبها كما هي.
                        val keep = o == null && verts.any { it.second != 0.0 && it.second.isFinite() }
                        listOf(PolyE(mapped, closed, layer, r.color(),
                            if (keep) verts.map { it.first to it.second } else null,
                            if (keep) polySig(mapped) else null))
                    } } }
            "ELLIPSE" -> { val c = r.pt(10,20); val maj = r.pt(11,21)
                if (c == null || maj == null) skip() else {
                    val ratio = r.d(40, 1.0); val a = hypot(maj.x, maj.y); val ang = atan2(maj.y, maj.x)
                    val t0 = r.d(41); var t1 = r.d(42, 2*PI); if (t1 <= t0) t1 += 2*PI
                    val pts = (0..48).map { val t = t0 + it * (t1-t0) / 48
                        val lx = a * cos(t); val ly = a * ratio * sin(t)
                        Pt(c.x + lx*cos(ang) - ly*sin(ang), c.y + lx*sin(ang) + ly*cos(ang)) }
                    listOf(PolyE(pts, t1-t0 >= 2*PI-0.01, layer, r.color())) } }
            "SPLINE" -> { val pts = ArrayList<Pt>(); var x: Double? = null
                for ((c,v) in r.order) { if (c == 10) x = v.trim().toDoubleOrNull()
                    else if (c == 20 && x != null) { v.trim().toDoubleOrNull()?.let { pts.add(Pt(x!!, it)) }; x = null } }
                if (pts.size >= 2 && chargePts(pts.size)) listOf(PolyE(pts, false, layer, r.color())) else skip() }
            "INSERT" -> { val name = r.s(2); val blk = if (name != null) blocks[name] else null
                if (blk == null) { // XREF/كتلة غائبة: إطار ونص باسمها بدل فقد صامت
                    skipped["XREF_MISSING"] = (skipped["XREF_MISSING"] ?: 0) + 1
                    val ins = r.pt(10,20) ?: Pt(0.0,0.0); val sc = max(abs(r.d(41,1.0)),0.001)
                    listOf(PolyE(listOf(ins, Pt(ins.x+10*sc,ins.y), Pt(ins.x+10*sc,ins.y+3*sc), Pt(ins.x,ins.y+3*sc)), true, layer, 1),
                        TextE(Pt(ins.x+0.3*sc,ins.y+sc), "XREF: " + (name ?: "?"), sc, r.d(50), layer, 1))
                } else if (depth > 8) skip() else {
                    val oIns = ocsOf(r)
                    val ins0 = r.pt(10,20) ?: Pt(0.0,0.0)
                    val ins = if (oIns == null) ins0 else oIns.map(ins0.x, ins0.y)
                    val bp = blockBase[name] ?: Pt(0.0,0.0)
                    val sx = r.d(41,1.0); var sy = r.d(42,1.0)
                    var rotDeg = r.d(50)
                    if (oIns != null) {
                        rotDeg = oIns.rot(rotDeg)
                        if (oIns.mirror) sy = -sy
                    }
                    val rot = Math.toRadians(rotDeg)
                    // ins + R*S*(p-bp): تدوير نقطة الأساس أيضًا
                    val base = Pt(ins.x - (bp.x*sx*cos(rot)-bp.y*sy*sin(rot)),
                                  ins.y - (bp.x*sx*sin(rot)+bp.y*sy*cos(rot)))
                    val inner = ArrayList<Ent>()
                    for (br in blk) convert(br, blocks, blockBase, depth+1, skipped, budget, intern)?.let { inner.addAll(it) }
                    val cols = r.int(70).coerceIn(1,100); val rows = r.int(71).coerceIn(1,100)
                    val dx = r.d(44); val dy = r.d(45); val res = ArrayList<Ent>()
                    // مصفوفة إدراج ضخمة: اقتطع الخلايا عند الميزانية بدل OOM
                    val perCell = max(inner.size, 1)
                    // الخلية الأولى حُسبت كياناتها أثناء تحويل الكتلة؛
                    // تُحسب الخلايا الإضافية فقط حتى لا يُخصم مرتين
                    var cellsLeft = min(cols * rows,
                        1 + max(budget.entities, 0) / perCell)
                    if (cellsLeft < cols * rows)
                        skipped["LIMIT_EXPANSION"] = (skipped["LIMIT_EXPANSION"] ?: 0) + 1
                    budget.entities -= (cellsLeft - 1) * perCell
                    outer@ for (cx in 0 until cols) for (ry in 0 until rows) {
                        if (cellsLeft-- <= 0) break@outer
                        val ox = cx*dx; val oy = ry*dy
                        val b2 = Pt(base.x + ox*cos(rot)-oy*sin(rot), base.y + ox*sin(rot)+oy*cos(rot))
                        res.addAll(inner.map { transform(it, b2, sx, sy, rot, layer) }) }
                    res } }
            "HATCH", "MPOLYGON" -> {
                // حدود DXF: 91 عدد المسارات، 92 نوع، 93 عدد النقاط/القطع، 10/20 نقاط
                val pts = ArrayList<Pt>(); var x: Double? = null
                for ((c, v) in r.order) when (c) {
                    10 -> x = v.trim().toDoubleOrNull()
                    20 -> { val y = v.trim().toDoubleOrNull()
                        if (x != null && y != null) pts.add(Pt(x!!, y)); x = null } }
                if (pts.size < 3) skip() else listOf(FillE(listOf(pts),
                    if (r.int(70) == 1) "solid" else "pattern",
                    r.s(2) ?: "HATCH", r.d(52), r.d(41, 1.0),
                    listOf(HatchDefLine(r.d(52), Pt(0.0, 0.0),
                        Pt(0.0, max(r.d(41, 1.0), 0.001)), emptyList())),
                    emptyList(), 0.0, layer, r.color())) }
            "WIPEOUT", "IMAGE" -> {
                val pts = ArrayList<Pt>(); var x: Double? = null
                for ((c, v) in r.order) when (c) {
                    14, 10 -> x = v.trim().toDoubleOrNull()
                    24, 20 -> { val y = v.trim().toDoubleOrNull()
                        if (x != null && y != null) pts.add(Pt(x!!, y)); x = null } }
                if (pts.size < 2) skip() else {
                    val frame = if (pts.size == 2) listOf(pts[0], Pt(pts[1].x, pts[0].y),
                        pts[1], Pt(pts[0].x, pts[1].y)) else pts
                    if (r.type == "IMAGE") listOf(PolyE(frame, true, layer, r.color()),
                        TextE(frame[0], "IMAGE", 1.0, 0.0, layer, r.color()))
                    else listOf(MaskE(frame, false, layer, r.color())) } }
            "MULTILEADER", "LEADER" -> {
                val pts = ArrayList<Pt>(); var x: Double? = null
                for ((c, v) in r.order) when (c) {
                    10 -> x = v.trim().toDoubleOrNull()
                    20 -> { val y = v.trim().toDoubleOrNull()
                        if (x != null && y != null) pts.add(Pt(x!!, y)); x = null } }
                val out = ArrayList<Ent>()
                if (pts.size >= 2) out.add(PolyE(pts, false, layer, r.color()))
                val t = cleanText(r.s(1) ?: "")
                if (t.isNotEmpty() && pts.isNotEmpty())
                    out.add(TextE(pts.last(), t, r.d(40, 1.0), 0.0, layer, r.color()))
                if (out.isEmpty()) skip() else out }
            "SOLID", "3DFACE", "REGION" -> {
                val pts = ArrayList<Pt>()
                for (c in listOf(10,11,12,13)) r.pt(c,c+10)?.let { pts.add(it) }
                // SOLID ترتيب زواياه 1,2,4,3
                val ordered = if (r.type=="SOLID" && pts.size==4) listOf(pts[0],pts[1],pts[3],pts[2]) else pts
                if (ordered.size>=3) listOf(FillE(listOf(ordered),"solid",r.type,0.0,1.0,
                    emptyList(),emptyList(),0.0,layer,r.color())) else skip() }
            "RAY", "XLINE" -> { val a=r.pt(10,20); val dir=r.pt(11,21)
                if(a==null||dir==null) skip() else {
                    val len=hypot(dir.x,dir.y); if(len==0.0) skip() else {
                    val ext=1000.0; val ux=dir.x/len; val uy=dir.y/len
                    val start=if(r.type=="XLINE") Pt(a.x-ux*ext,a.y-uy*ext) else a
                    listOf(LineE(start,Pt(a.x+ux*ext,a.y+uy*ext),layer,r.color())) } } }
            "MLINE" -> { val pts=ArrayList<Pt>(); var x:Double?=null
                for((c,v) in r.order) when(c){11->x=v.trim().toDoubleOrNull()
                    21->{val y=v.trim().toDoubleOrNull(); if(x!=null&&y!=null)pts.add(Pt(x!!,y)); x=null}}
                if(pts.size>=2) listOf(PolyE(pts,false,layer,r.color())) else skip() }
            "ACAD_TABLE", "TABLE" -> {
                val out=ArrayList<Ent>(); val base=r.pt(10,20)?:Pt(0.0,0.0)
                val texts=r.order.filter{it.first==1||it.first==300}.map{cleanText(it.second)}.filter{it.isNotEmpty()}
                texts.forEachIndexed{i,t->out.add(TextE(Pt(base.x,base.y-i*max(r.d(40,1.0),0.1)*1.4),t,max(r.d(40,1.0),0.1),0.0,layer,r.color()))}
                if(out.isEmpty()) skip() else out }
            "DIMENSION" -> { val t=cleanText(r.s(1)?:""); val p=r.pt(11,21)?:r.pt(10,20)
                val out=ArrayList<Ent>()
                if(t.isNotEmpty()&&p!=null) out.add(TextE(p,t,max(r.d(40,1.0),0.1),r.d(50),layer,r.color()))
                if(out.isEmpty()) skip() else out }
            "VERTEX", "SEQEND", "ENDBLK", "BLOCK" -> null
            else -> skip()
        }
    }
    private fun transform(e: Ent, base: Pt, sx: Double, sy: Double, rot: Double, layer: String): Ent {
        fun t(p: Pt): Pt { val x = p.x * sx; val y = p.y * sy
            return Pt(base.x + x*cos(rot) - y*sin(rot), base.y + x*sin(rot) + y*cos(rot)) }
        val lay = if (e.layer == "0") layer else e.layer
        return when (e) {
            is LineE -> LineE(t(e.a), t(e.b), lay, e.color)
            is CircleE -> CircleE(t(e.c), e.r * abs(sx), e.a0 + Math.toDegrees(rot), e.a1 + Math.toDegrees(rot), lay, e.color)
            is PolyE -> PolyE(e.pts.map { t(it) }, e.closed, lay, e.color)
            is TextE -> TextE(t(e.p), e.text, e.h * abs(sy), e.rot + Math.toDegrees(rot), lay, e.color)
            is PointE -> PointE(t(e.p), lay, e.color)
            is FillE -> e.copy(paths = e.paths.map { path -> path.map { t(it) } },
                layer = lay)
            is MaskE -> e.copy(pts = e.pts.map { t(it) }, layer = lay)
        }
    }
    /** تنظيف MTEXT مع إبقاء المحتوى: كسور وحقول ورموز لا تُسقط النص كله. */
    private val reUnicode = Regex("\\\\U\\+([0-9A-Fa-f]{4})")
    private val reStack = Regex("\\\\S([^;]*);")
    private val reField = Regex("%<[^>]*>")
    private val reFormat = Regex("\\\\[A-Za-z][^;\\\\]*;")
    private val reSpaces = Regex("[ \t]+")
    private val rePctCode = Regex("%%[0-9]{3}")
    fun cleanText(sIn: String): String {
        val s = if (sIn.length > 65_536) sIn.substring(0, 65_536) else sIn
        // مسار سريع: أغلب النصوص بلا رموز تنسيق؛ كانت تُبنى 6 Regex لكل نص
        if (s.none { it == '\\' || it == '%' || it == '{' || it == '}' })
            return s.replace(reSpaces, " ").trim()
        var t = s
        t = t.replace(reUnicode) {
            it.groupValues[1].toInt(16).toChar().toString() }
        t = t.replace("\\P", "\n").replace("\\~", " ")
            .replace(reStack) { m ->
                m.groupValues[1].replace("#", "/").replace("^", "/") }
            .replace(reField, "") // حقل ديناميكي بلا قيمة مخزنة
            .replace(reFormat, "")
            .replace("{", "").replace("}", "")
            .replace("%%d", "°").replace("%%c", "⌀").replace("%%p", "±")
            .replace("%%%", "%").replace(rePctCode) { m ->
                m.value.drop(2).toIntOrNull()?.toChar()?.toString() ?: "" }
            .replace(reSpaces, " ")
        return t.trim()
    }
}

/** وصف كيان مترجم عبر مفاتيح نصية: [t] يترجم (مفتاح، وسائط) بلغة الواجهة. */
fun Ent.describeWith(t: (String, Array<out Any>) -> String): String = when (this) {
    is LineE -> t("desc_line", arrayOf(fmt(a.dist(b)), fmt(a.x), fmt(a.y), fmt(b.x), fmt(b.y)))
    is CircleE -> t(if (a1 - a0 >= 359.9) "desc_circle" else "desc_arc",
        arrayOf(fmt(r), fmt(c.x), fmt(c.y)))
    is PolyE -> { var l = 0.0; for (i in 1 until pts.size) l += pts[i].dist(pts[i-1])
        if (closed && pts.size > 2) l += pts.last().dist(pts.first())
        t(if (closed) "desc_poly_closed" else "desc_poly", arrayOf(pts.size, fmt(l))) }
    is TextE -> t("desc_text", arrayOf(text))
    is PointE -> t("desc_point", arrayOf(fmt(p.x), fmt(p.y)))
    is FillE -> t("desc_poly", arrayOf(paths.sumOf { it.size }, patternName))
    is MaskE -> t("desc_poly", arrayOf(pts.size, kind))
}

internal fun polySig(pts: List<Pt>): String {
    val sb = StringBuilder()
    sb.append(pts.size).append(':')
    for (p in pts) sb.append(String.format(java.util.Locale.ROOT, "%.6f,%.6f,", p.x, p.y))
    return sb.toString()
}
