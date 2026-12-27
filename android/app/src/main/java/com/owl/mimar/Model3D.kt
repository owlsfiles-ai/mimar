// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/**
 * ثلاثي الأبعاد فعّال لمِعمار — تكييف أصلي من أفكار مشاريع مفتوحة
 * (Blender/Bonsai: بثق دلالي بالطبقات وتصدير glTF؛ FreeCAD: كتلة معمارية؛
 * ezdxf: قراءة كيانات DXF) دون نسخ كود أي منها. انظر blender/REPORT.
 *
 * المحور: مخطط 2D -> مجسّم كتلة (massing) بقواعد طبقات دلالية ->
 * GLB (glTF 2.0 ثنائي) يعرضه Blender وthree.js وFilament على الهاتف،
 * وOBJ بمجموعات، واستيراد GLB أساسي للعودة.
 */

data class LayerRule(val height: Double, val thickness: Double, val zBase: Double,
                     val r: Double, val g: Double, val b: Double)

/** قواعد افتراضية بأسماء طبقات عربية/إنجليزية/فرنسية شائعة. */
fun layerRule(layer: String): LayerRule? {
    val n = layer.uppercase()
    fun has(vararg keys: String) = keys.any { n.contains(it) }
    return when {
        has("WALL", "MUR", "جدران", "جدار", "حوائط") ->
            LayerRule(3.0, 0.24, 0.0, 0.85, 0.80, 0.72)
        has("COLUMN", "POTEAU", "أعمدة", "عمود") ->
            LayerRule(3.0, 0.40, 0.0, 0.78, 0.74, 0.68)
        has("ROOF", "TOIT", "سقف", "أسطح") ->
            LayerRule(0.25, 0.15, 3.0, 0.62, 0.30, 0.22)
        has("WINDOW", "FENETRE", "FENÊTRE", "نوافذ", "نافذة") ->
            LayerRule(1.4, 0.08, 0.9, 0.35, 0.55, 0.75)
        has("DOOR", "PORTE", "أبواب", "باب") ->
            LayerRule(2.1, 0.08, 0.0, 0.45, 0.30, 0.18)
        has("STAIR", "ESCALIER", "سلالم", "درج") ->
            LayerRule(1.2, 0.18, 0.0, 0.70, 0.62, 0.50)
        has("FOUNDATION", "FONDATION", "أساسات", "قواعد") ->
            LayerRule(0.4, 0.40, -0.4, 0.55, 0.52, 0.48)
        has("SLAB", "DALLE", "بلاطة", "أرضية") ->
            LayerRule(0.2, 0.20, -0.2, 0.78, 0.74, 0.66)
        else -> null
    }
}

data class GroupedMesh(val vertices: List<Pt3>, val faces: List<List<Int>>,
                       val faceGroup: List<String>, val name: String) {
    fun toMesh3D() = Mesh3D(vertices, faces, name)
    fun groups(): List<String> = faceGroup.distinct()
}

/** بثق مقطع خطي إلى صندوق جدار بسماكة وارتفاع. */
private class MeshBuilder {
    val verts = ArrayList<Pt3>()
    val faces = ArrayList<List<Int>>()
    val groups = ArrayList<String>()
    fun box(cx: Double, cy: Double, z0: Double, sx: Double, sy: Double, sz: Double,
            rot: Double, group: String) {
        val c = cos(rot); val s = sin(rot)
        val base = verts.size
        for ((lx, ly, lz) in listOf(
            Triple(-sx/2, -sy/2, 0.0), Triple(sx/2, -sy/2, 0.0),
            Triple(sx/2, sy/2, 0.0), Triple(-sx/2, sy/2, 0.0),
            Triple(-sx/2, -sy/2, sz), Triple(sx/2, -sy/2, sz),
            Triple(sx/2, sy/2, sz), Triple(-sx/2, sy/2, sz)))
            verts.add(Pt3(cx + lx*c - ly*s, cy + lx*s + ly*c, z0 + lz))
        val quads = listOf(
            listOf(0,3,2,1), listOf(4,5,6,7), listOf(0,1,5,4),
            listOf(1,2,6,5), listOf(2,3,7,6), listOf(3,0,4,7))
        for (q in quads) { faces.add(q.map { it + base }); groups.add(group) }
    }
    fun cylinder(cx: Double, cy: Double, z0: Double, r: Double, h: Double,
                 group: String, seg: Int = 16) {
        val base = verts.size
        for (i in 0 until seg) {
            val a = 2*PI*i/seg
            verts.add(Pt3(cx + r*cos(a), cy + r*sin(a), z0))
            verts.add(Pt3(cx + r*cos(a), cy + r*sin(a), z0 + h))
        }
        for (i in 0 until seg) {
            val j = (i+1) % seg
            faces.add(listOf(base+2*i, base+2*j, base+2*j+1, base+2*i+1)); groups.add(group)
        }
        faces.add((0 until seg).map { base + 2*it + 1 }); groups.add(group)
        faces.add((0 until seg).map { base + 2*(seg-1-it) }); groups.add(group)
    }
}

/**
 * بثق رسم 2D إلى مجسّم. طبقات بلا قاعدة دلالية تُبثق بارتفاع افتراضي
 * إن طلب المستخدم (defaultHeight>0) وإلا تُتخطى وتُحصى في التقرير.
 * وحدة الرسم تُفترض مترًا؛ unitScale يحوّل (مم=0.001).
 */
data class ExtrudeReport(val mesh: GroupedMesh, val built: Int,
                         val skippedLayers: Map<String, Int>, val segments: Int)

fun extrudeDrawing(d: Drawing, unitScale: Double = 1.0, defaultHeight: Double = 0.0,
                   maxSegments: Int = 200_000): ExtrudeReport {
    val mb = MeshBuilder()
    val skipped = HashMap<String, Int>()
    var built = 0; var segments = 0
    fun seg(a: Pt, b: Pt, layer: String, rule: LayerRule) {
        if (segments >= maxSegments) return
        val dx = (b.x-a.x)*unitScale; val dy = (b.y-a.y)*unitScale
        val len = hypot(dx, dy); if (len < 0.02) return
        mb.box((a.x+b.x)/2*unitScale, (a.y+b.y)/2*unitScale, rule.zBase,
               len + rule.thickness, rule.thickness, rule.height,
               atan2(dy, dx), layer)
        built++; segments++
    }
    for (e in d.entities) {
        val rule = layerRule(e.layer)
            ?: if (defaultHeight > 0) LayerRule(defaultHeight, 0.15, 0.0, 0.8, 0.8, 0.8) else null
        if (rule == null) { skipped[e.layer] = (skipped[e.layer] ?: 0) + 1; continue }
        when (e) {
            is LineE -> seg(e.a, e.b, e.layer, rule)
            is PolyE -> {
                val pts = if (e.closed && e.pts.size > 2) e.pts + e.pts.first() else e.pts
                for (i in 0 until pts.size-1) seg(pts[i], pts[i+1], e.layer, rule)
            }
            is CircleE -> if (e.a1 - e.a0 >= 359.0) {
                mb.cylinder(e.c.x*unitScale, e.c.y*unitScale, rule.zBase,
                            max(0.05, e.r*unitScale), rule.height, e.layer)
                built++; segments++
            } else {
                val steps = 24
                var prev: Pt? = null
                for (i in 0..steps) {
                    val a = Math.toRadians(e.a0 + (e.a1-e.a0)*i/steps)
                    val p = Pt(e.c.x + e.r*cos(a), e.c.y + e.r*sin(a))
                    prev?.let { seg(it, p, e.layer, rule) }
                    prev = p
                }
            }
            else -> skipped[e.layer] = (skipped[e.layer] ?: 0) + 1
        }
    }
    return ExtrudeReport(GroupedMesh(mb.verts, mb.faces, mb.groups, d.name),
                         built, skipped, segments)
}

// ---------- GLB (glTF 2.0) كتابة ----------
private fun jsonEscape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")

/** GLB مفهرس: رؤوس مشتركة ونواظم رأسية مرجحة بالمساحة — أصغر بنحو 4x
 *  من التثليث المسطح المكرر الرؤوس (قياس في Model3DTest). */
fun meshToGlb(mesh: GroupedMesh): ByteArray {
    val groups = mesh.groups().ifEmpty { listOf("default") }
    val bin = ByteArrayOutputStream()
    val bufferViews = StringBuilder(); val accessors = StringBuilder()
    val primitives = StringBuilder(); val materials = StringBuilder()
    var viewIdx = 0; var accIdx = 0; var primCount = 0
    fun pad4() { while (bin.size() % 4 != 0) bin.write(0) }
    // نواظم رأسية مرجحة
    val nrm = Array(mesh.vertices.size) { DoubleArray(3) }
    for (f in mesh.faces) {
        if (f.size < 3) continue
        val a = mesh.vertices[f[0]]
        for (k in 1 until f.size-1) {
            val b = mesh.vertices[f[k]]; val c = mesh.vertices[f[k+1]]
            val ux=b.x-a.x; val uy=b.y-a.y; val uz=b.z-a.z
            val vx=c.x-a.x; val vy=c.y-a.y; val vz=c.z-a.z
            val nx=uy*vz-uz*vy; val ny=uz*vx-ux*vz; val nz=ux*vy-uy*vx
            for (vi in listOf(f[0], f[k], f[k+1])) {
                nrm[vi][0]+=nx; nrm[vi][1]+=ny; nrm[vi][2]+=nz }
        }
    }
    for (g in groups) {
        val used = sortedSetOf<Int>()
        val tris = ArrayList<IntArray>()
        for (fi in mesh.faces.indices) {
            if (mesh.faceGroup.getOrElse(fi) { "default" } != g) continue
            val f = mesh.faces[fi]; if (f.size < 3) continue
            for (k in 1 until f.size-1) {
                tris.add(intArrayOf(f[0], f[k], f[k+1]))
                used.add(f[0]); used.add(f[k]); used.add(f[k+1])
            }
        }
        if (tris.isEmpty()) continue
        val remap = HashMap<Int, Int>()
        val pos = ArrayList<Float>(); val nor = ArrayList<Float>()
        var mn = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE)
        var mx = doubleArrayOf(-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
        for (vi in used) {
            remap[vi] = remap.size
            val v = mesh.vertices[vi]
            val gx=v.x; val gy=v.z; val gz=-v.y   // CAD z-up -> glTF y-up
            pos.add(gx.toFloat()); pos.add(gy.toFloat()); pos.add(gz.toFloat())
            var nx=nrm[vi][0]; var ny=nrm[vi][1]; var nz=nrm[vi][2]
            val nl=sqrt(nx*nx+ny*ny+nz*nz); if (nl>0) { nx/=nl; ny/=nl; nz/=nl }
            nor.add(nx.toFloat()); nor.add(nz.toFloat()); nor.add((-ny).toFloat())
            mn=doubleArrayOf(min(mn[0],gx),min(mn[1],gy),min(mn[2],gz))
            mx=doubleArrayOf(max(mx[0],gx),max(mx[1],gy),max(mx[2],gz))
        }
        val idx = ArrayList<Int>()
        for (t in tris) for (vi in t) idx.add(remap[vi]!!)
        pad4(); val posOff = bin.size()
        val pb = ByteBuffer.allocate(pos.size*4).order(ByteOrder.LITTLE_ENDIAN)
        pos.forEach { pb.putFloat(it) }; bin.write(pb.array())
        pad4(); val norOff = bin.size()
        val nb = ByteBuffer.allocate(nor.size*4).order(ByteOrder.LITTLE_ENDIAN)
        nor.forEach { nb.putFloat(it) }; bin.write(nb.array())
        pad4(); val idxOff = bin.size()
        val ib = ByteBuffer.allocate(idx.size*4).order(ByteOrder.LITTLE_ENDIAN)
        idx.forEach { ib.putInt(it) }; bin.write(ib.array())
        if (primCount > 0) { bufferViews.append(","); accessors.append(","); primitives.append(","); materials.append(",") }
        bufferViews.append(
            """{"buffer":0,"byteOffset":$posOff,"byteLength":${pos.size*4},"target":34962},""" +
            """{"buffer":0,"byteOffset":$norOff,"byteLength":${nor.size*4},"target":34962},""" +
            """{"buffer":0,"byteOffset":$idxOff,"byteLength":${idx.size*4},"target":34963}""")
        accessors.append(
            """{"bufferView":$viewIdx,"componentType":5126,"count":${used.size},"type":"VEC3","min":[${mn[0]},${mn[1]},${mn[2]}],"max":[${mx[0]},${mx[1]},${mx[2]}]},""" +
            """{"bufferView":${viewIdx+1},"componentType":5126,"count":${used.size},"type":"VEC3"},""" +
            """{"bufferView":${viewIdx+2},"componentType":5125,"count":${idx.size},"type":"SCALAR"}""")
        val rule = layerRule(g)
        val (r, gg, b) = if (rule != null) Triple(rule.r, rule.g, rule.b) else Triple(0.8, 0.8, 0.8)
        materials.append(
            """{"name":"${jsonEscape(g)}","pbrMetallicRoughness":{"baseColorFactor":[$r,$gg,$b,1.0],"metallicFactor":0.0,"roughnessFactor":0.85},"doubleSided":true}""")
        primitives.append(
            """{"attributes":{"POSITION":$accIdx,"NORMAL":${accIdx+1}},"indices":${accIdx+2},"material":$primCount,"mode":4}""")
        viewIdx += 3; accIdx += 3; primCount++
    }
    pad4()
    val binBytes = bin.toByteArray()
    val json = """{"asset":{"version":"2.0","generator":"Mimar CAD"},""" +
        """"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0,"name":"${jsonEscape(mesh.name)}"}],""" +
        """"meshes":[{"name":"${jsonEscape(mesh.name)}","primitives":[$primitives]}],""" +
        """"materials":[$materials],"accessors":[$accessors],"bufferViews":[$bufferViews],""" +
        """"buffers":[{"byteLength":${binBytes.size}}]}"""
    val jsonBytes = json.toByteArray(Charsets.UTF_8)
    val jsonPad = (4 - jsonBytes.size % 4) % 4
    val total = 12 + 8 + jsonBytes.size + jsonPad + 8 + binBytes.size
    val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
    out.putInt(0x46546C67); out.putInt(2); out.putInt(total)
    out.putInt(jsonBytes.size + jsonPad); out.putInt(0x4E4F534A)
    out.put(jsonBytes); repeat(jsonPad) { out.put(0x20) }
    out.putInt(binBytes.size); out.putInt(0x004E4942)
    out.put(binBytes)
    return out.array()
}

// ---------- OBJ بمجموعات ----------
fun meshToObj(mesh: GroupedMesh): String {
    val sb = StringBuilder("# Mimar CAD\n")
    for (v in mesh.vertices) sb.append("v ${v.x} ${v.y} ${v.z}\n")
    var cur = ""
    for (fi in mesh.faces.indices) {
        val g = mesh.faceGroup.getOrElse(fi) { "default" }
        if (g != cur) { sb.append("g ${g.replace(' ', '_')}\n"); cur = g }
        sb.append("f ").append(mesh.faces[fi].joinToString(" ") { (it+1).toString() }).append("\n")
    }
    return sb.toString()
}

// ---------- GLB استيراد أساسي (مواضع وفهارس) ----------
fun parseGlb(bytes: ByteArray, name: String): Mesh3D {
    require(bytes.size >= 20) { "GLB_SHORT" }
    val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    require(buf.getInt(0) == 0x46546C67) { "GLB_MAGIC" }
    val jsonLen = buf.getInt(12)
    val json = String(bytes, 20, jsonLen, Charsets.UTF_8)
    val binOff = 20 + jsonLen + 8
    fun ints(key: String): List<Int> =
        Regex(""""$key"\s*:\s*(\d+)""").findAll(json).map { it.groupValues[1].toInt() }.toList()
    // bufferViews offsets/lengths بالترتيب
    val viewOff = Regex(""""byteOffset"\s*:\s*(\d+)""").findAll(json).map { it.groupValues[1].toInt() }.toList()
    // accessors: bufferView, componentType, count
    val accRe = Regex(""""bufferView"\s*:\s*(\d+),"componentType"\s*:\s*(\d+),"count"\s*:\s*(\d+)""")
    val accs = accRe.findAll(json).map {
        Triple(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt())
    }.toList()
    val primRe = Regex(""""POSITION"\s*:\s*(\d+)(?:,"NORMAL"\s*:\s*\d+)?\},"indices"\s*:\s*(\d+)""")
    val verts = ArrayList<Pt3>(); val faces = ArrayList<List<Int>>()
    for (m in primRe.findAll(json)) {
        val (pv, _, pc) = accs[m.groupValues[1].toInt()]
        val (iv, ict, ic) = accs[m.groupValues[2].toInt()]
        val base = verts.size
        var o = binOff + viewOff.getOrElse(pv) { 0 }
        repeat(pc) {
            val gx = buf.getFloat(o); val gy = buf.getFloat(o+4); val gz = buf.getFloat(o+8)
            o += 12
            verts.add(Pt3(gx.toDouble(), -gz.toDouble(), gy.toDouble())) // glTF -> CAD
        }
        var io = binOff + viewOff.getOrElse(iv) { 0 }
        val idx = ArrayList<Int>()
        repeat(ic) {
            idx.add(base + when (ict) {
                5125 -> buf.getInt(io).also { io += 4 }
                5123 -> (buf.getShort(io).toInt() and 0xFFFF).also { io += 2 }
                else -> (bytes[io].toInt() and 0xFF).also { io += 1 }
            })
        }
        for (i in idx.indices step 3)
            if (i+2 < idx.size) faces.add(listOf(idx[i], idx[i+1], idx[i+2]))
    }
    require(verts.isNotEmpty() && faces.isNotEmpty()) { "GLB_EMPTY" }
    return Mesh3D(verts, faces, name)
}

/** تصدير فعّال: دلالي أولًا (جدران/أعمدة/نوافذ...)، وإن لم توجد طبقة
 *  دلالية واحدة فارتفاع افتراضي حتى لا يخرج ملف فارغ. */
fun extrudeForExport(d: Drawing): ExtrudeReport {
    val semantic = extrudeDrawing(d)
    return if (semantic.built > 0) semantic else extrudeDrawing(d, defaultHeight = 3.0)
}
