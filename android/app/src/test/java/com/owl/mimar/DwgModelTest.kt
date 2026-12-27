// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.abs

/** اختبارات محلل نموذج MIM2 الثنائي (0.4.0) ببنّاء اصطناعي مطابق لمواصفة الجسر. */
class DwgModelTest {
    private class B {
        val out = ByteArrayOutputStream()
        fun u8(v: Int) = apply { out.write(v and 0xff) }
        fun u16(v: Int) = apply { u8(v); u8(v shr 8) }
        fun i16(v: Int) = u16(v)
        fun u32(v: Long) = apply { for (i in 0..3) u8((v shr (8 * i)).toInt()) }
        fun i32(v: Int) = u32(v.toLong())
        fun f64(v: Double) = apply {
            val bits = v.toRawBits(); for (i in 0..7) u8((bits shr (8 * i)).toInt()) }
        fun str(s: String) = apply {
            val b = s.toByteArray(Charsets.UTF_8); u32(b.size.toLong()); out.write(b) }
        fun head(layer: Int, color: Int, type: Int) = apply { u8(type); u16(layer); i16(color) }
        fun bytes() = out.toByteArray()
    }

    /** نموذج: طبقتان، كتلة واحدة، قائمة نموذج وورق وفقدان يمرّرها المستدعي. */
    private fun model(
        warnings: Int = 0, insunits: Int = 6,
        skipped: List<Pair<String, Int>> = emptyList(),
        paperEnts: B.() -> Unit = { u32(0) },
        blockEnts: B.() -> Unit = { u32(0) },
        modelEnts: B.() -> Unit
    ): ByteArray {
        val b = B()
        b.out.write("MIM2".toByteArray(Charsets.US_ASCII))
        b.u16(1); b.u16(0); b.u32(warnings.toLong()); b.u32(0x10); b.i32(insunits)
        b.u32(2); b.u32(1); b.u32(skipped.size.toLong())
        b.str("0"); b.u8(1); b.i16(7)
        b.str("جدران"); b.u8(0); b.i16(1) // طبقة خفية حمراء
        b.modelEnts()
        b.paperEnts()
        b.str("باب"); b.f64(1.0); b.f64(1.0); b.u8(0) // base (1,1)
        b.blockEnts()
        for ((k, v) in skipped) { b.str(k); b.u32(v.toLong()) }
        return b.bytes()
    }

    @Test fun basicEntitiesAndLayers() {
        val bytes = model(warnings = 3, skipped = listOf("HATCH" to 2)) {
            u32(5)
            head(1, 256, 1); f64(0.0); f64(0.0); f64(3.0); f64(4.0) // LINE جدران ByLayer
            head(0, 2, 2); f64(10.0); f64(10.0); f64(5.0); f64(0.0); f64(360.0) // دائرة
            head(0, 3, 2); f64(0.0); f64(0.0); f64(2.0); f64(0.0); f64(90.0) // قوس
            head(0, 7, 4); f64(1.0); f64(2.0); f64(0.5); f64(30.0); str("مجلس") // نص
            head(0, 7, 5); f64(7.0); f64(8.0) // نقطة
        }
        val d = DwgModelParser.parse(bytes, "x.dwg")
        assertEquals(5, d.entities.size)
        assertEquals(3, d.dwgWarnings); assertEquals("0x10", d.dwgWarningCode)
        assertEquals("m", d.units)
        assertEquals(false, d.layers["جدران"]); assertEquals(1, d.layerColors["جدران"])
        assertEquals(2, d.skipped["HATCH"])
        val line = d.entities.filterIsInstance<LineE>().first()
        assertEquals("جدران", line.layer); assertEquals(256, line.color)
        assertEquals(5.0, line.a.dist(line.b), 1e-9)
        assertTrue(d.entities.any { it.kind == "دائرة" })
        assertTrue(d.entities.any { it.kind == "قوس" })
        assertTrue(d.texts().any { it.text == "مجلس" && it.rot == 30.0 })
    }

    @Test fun polyBulgeAndClosed() {
        val bytes = model {
            u32(1)
            head(0, 7, 3); u8(1); u32(2)
            f64(0.0); f64(0.0); f64(1.0) // bulge نصف دائرة
            f64(2.0); f64(0.0); f64(0.0)
        }
        val p = DwgModelParser.parse(bytes, "x").entities.filterIsInstance<PolyE>().first()
        assertTrue(p.closed)
        assertTrue("pts=${p.pts.size}", p.pts.size > 4) // توسّع القوس
        // نصف دائرة دقيقة مركزها (1,0) نصف قطرها 1، تنتفخ يمين السير (أسفل)
        assertEquals(-1.0, p.pts.minOf { it.y }, 0.02)
        assertTrue(p.pts.all { abs(it.dist(Pt(1.0, 0.0)) - 1.0) < 0.02 || it.y == 0.0 })
    }

    @Test fun insertTransformInheritance() {
        val bytes = model(
            modelEnts = {
                u32(1)
                // INSERT كتلة 0 عند (10,0) مقياس 2 دوران 90، طبقة جدران لون 5
                head(1, 5, 8); u32(0); f64(10.0); f64(0.0); f64(2.0); f64(2.0)
                f64(90.0); u16(1); u16(1); f64(0.0); f64(0.0)
            },
            blockEnts = {
                u32(2)
                // خط طبقة "0" لون ByBlock من (1,1) إلى (2,1): base الكتلة (1,1)
                head(0, 0, 1); f64(1.0); f64(1.0); f64(2.0); f64(1.0)
                // نص طبقة "0"
                head(0, 0, 4); f64(1.0); f64(2.0); f64(0.5); f64(0.0); str("باب")
            })
        val d = DwgModelParser.parse(bytes, "x")
        val line = d.entities.filterIsInstance<LineE>().first()
        // (1,1)->(10,0) و(2,1)->(10,2) بعد مقياس 2 ودوران 90
        assertEquals(10.0, line.a.x, 1e-9); assertEquals(0.0, line.a.y, 1e-9)
        assertEquals(10.0, line.b.x, 1e-9); assertEquals(2.0, line.b.y, 1e-9)
        assertEquals("جدران", line.layer) // وراثة طبقة الإدراج
        assertEquals(5, line.color) // وراثة لون ByBlock
        val text = d.texts().first()
        assertEquals(90.0, text.rot, 1e-9); assertEquals(1.0, text.h, 1e-9)
    }

    @Test fun minsertGrid() {
        val bytes = model(
            modelEnts = {
                u32(1)
                head(0, 7, 8); u32(0); f64(0.0); f64(0.0); f64(1.0); f64(1.0)
                f64(0.0); u16(3); u16(2); f64(10.0); f64(20.0)
            },
            blockEnts = {
                u32(1); head(0, 7, 5); f64(1.0); f64(1.0) // نقطة عند base
            })
        val d = DwgModelParser.parse(bytes, "x")
        assertEquals(6, d.entities.size)
        val pts = d.entities.filterIsInstance<PointE>().map { it.p }
        assertTrue(pts.any { it.x == 20.0 && it.y == 20.0 })
    }

    @Test fun ellipseAndSpline() {
        val bytes = model {
            u32(2)
            // ELLIPSE مركز (0,0) محور رئيسي (4,0) نسبة 0.5 كامل
            head(0, 7, 6); f64(0.0); f64(0.0); f64(4.0); f64(0.0); f64(0.5)
            f64(0.0); f64(2 * PI)
            // SPLINE تكعيبي: عقد مكررة، نقاط تحكم على خط مستقيم
            head(0, 7, 7); u8(0); u8(3); u32(4)
            for (i in 0..3) { f64(i.toDouble()); f64(0.0); f64(1.0) }
            u32(8); for (k in listOf(0.0, 0.0, 0.0, 0.0, 1.0, 1.0, 1.0, 1.0)) f64(k)
        }
        val d = DwgModelParser.parse(bytes, "x")
        val polys = d.entities.filterIsInstance<PolyE>()
        assertEquals(2, polys.size)
        val ell = polys[0]
        assertTrue(ell.closed)
        assertEquals(4.0, ell.pts.maxOf { it.x }, 0.01)
        assertEquals(2.0, ell.pts.maxOf { it.y }, 0.01)
        val spl = polys[1]
        assertEquals(0.0, spl.pts.first().x, 1e-9)
        assertEquals(3.0, spl.pts.last().x, 1e-6)
        assertTrue(spl.pts.all { abs(it.y) < 1e-9 })
        assertTrue(spl.pts.zipWithNext().all { (a, b) -> b.x >= a.x - 1e-9 })
    }

    @Test fun paperSpaceSeparate() {
        val bytes = model(
            modelEnts = { u32(1); head(0, 7, 1); f64(0.0); f64(0.0); f64(1.0); f64(1.0) },
            paperEnts = { u32(1); head(0, 7, 5); f64(5.0); f64(5.0) })
        val d = DwgModelParser.parse(bytes, "x")
        assertEquals(1, d.entities.size); assertEquals(1, d.paperEntities.size)
    }

    @Test fun corruptRejected() {
        try { DwgModelParser.parse(ByteArray(40), "x"); fail("must throw") }
        catch (e: IllegalArgumentException) { assertEquals("DWG_MODEL_MAGIC", e.message) }
        val good = model { u32(1); head(0, 7, 1); f64(0.0); f64(0.0); f64(1.0); f64(1.0) }
        try { DwgModelParser.parse(good.copyOf(good.size - 10), "x"); fail("must throw") }
        catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.startsWith("DWG_MODEL_TRUNCATED")) }
        // فهرس طبقة خارج النطاق
        val bad = model { u32(1); head(9, 7, 5); f64(0.0); f64(0.0) }
        try { DwgModelParser.parse(bad, "x"); fail("must throw") }
        catch (e: IllegalArgumentException) { assertEquals("DWG_MODEL_BAD_LAYER", e.message) }
    }

    @Test fun emptyModelHonest() {
        val bytes = model(skipped = listOf("HATCH" to 4)) { u32(0) }
        try { DwgModelParser.parse(bytes, "x"); fail("must throw") }
        catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.startsWith("DWG_NO_ENTITIES"))
            assertTrue(e.message!!.contains("HATCH×4")) }
    }

    @Test fun insertCycleBounded() {
        // كتلة تُدرج نفسها: العمق يحدّها بسجل فقدان لا بانهيار
        val bytes = model(
            modelEnts = {
                u32(1)
                head(0, 7, 8); u32(0); f64(0.0); f64(0.0); f64(1.0); f64(1.0)
                f64(0.0); u16(1); u16(1); f64(0.0); f64(0.0)
            },
            blockEnts = {
                u32(2)
                head(0, 7, 1); f64(1.0); f64(1.0); f64(2.0); f64(1.0)
                head(0, 7, 8); u32(0); f64(0.0); f64(0.0); f64(1.0); f64(1.0)
                f64(0.0); u16(1); u16(1); f64(0.0); f64(0.0)
            })
        val d = DwgModelParser.parse(bytes, "x")
        assertTrue(d.entities.size in 1..20)
        assertTrue((d.skipped["LIMIT_EXPANSION"] ?: 0) >= 1)
    }

    @Test fun mtextCleaned() {
        val bytes = model {
            u32(1)
            head(0, 7, 4); f64(0.0); f64(0.0); f64(1.0); f64(0.0)
            str("{\\fArial;أهلا} %%d")
        }
        assertEquals("أهلا °", DwgModelParser.parse(bytes, "x").texts().first().text)
    }
}
