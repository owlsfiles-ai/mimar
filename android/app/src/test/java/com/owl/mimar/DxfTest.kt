// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test
class DxfTest {
    @Test fun sampleParses() { val d = DxfParser.parse(TEST_DXF, "s")
        assertTrue(d.entities.size >= 10); assertEquals(3, d.layers.size)
        assertTrue(d.texts().any { it.text.contains("مجلس") }) }
    @Test fun insertExpands() { val d = DxfParser.parse(TEST_DXF, "s")
        assertTrue(d.entities.count { it.layer == "أبواب" } >= 4) }
    @Test fun bounds() { val d = DxfParser.parse(TEST_DXF, "s")
        assertEquals(0.0, d.bounds[0], 0.01); assertEquals(10.0, d.bounds[2], 0.01) }
    @Test fun measureMath() { assertEquals(5.0, Pt(0.0,0.0).dist(Pt(3.0,4.0)), 1e-9) }
    @Test fun dwgHonest() { try { DxfParser.parse("AC1032 binary", "x"); fail("must throw") }
        catch (e: IllegalArgumentException) { assertEquals("DXF_IS_DWG", e.message) } }
    @Test fun binaryDxfHonest() { try { DxfParser.parse("AutoCAD Binary DXF", "x"); fail("must throw") }
        catch (e: IllegalArgumentException) { assertEquals("DXF_BINARY", e.message) } }
    @Test fun mtextClean() { assertEquals("أهلا °", DxfParser.cleanText("{\\fArial;أهلا} %%d")) }
    @Test fun skippedCounted() { val dxf = "0\nSECTION\n2\nENTITIES\n0\nHATCH\n8\n0\n0\nLINE\n8\n0\n10\n0\n20\n0\n11\n1\n21\n1\n0\nENDSEC\n0\nEOF\n"
        val d = DxfParser.parse(dxf, "x"); assertEquals(1, d.skipped["HATCH"]); assertEquals(1, d.entities.size) }
    @Test fun layerOff() { val dxf = "0\nSECTION\n2\nTABLES\n0\nTABLE\n2\nLAYER\n0\nLAYER\n2\nخفية\n62\n-7\n70\n0\n0\nENDTAB\n0\nENDSEC\n0\nSECTION\n2\nENTITIES\n0\nLINE\n8\nخفية\n10\n0\n20\n0\n11\n1\n21\n1\n0\nENDSEC\n0\nEOF\n"
        assertEquals(false, DxfParser.parse(dxf, "x").layers["خفية"]) }
    @Test fun blockBasePoint() { val dxf = "0\nSECTION\n2\nBLOCKS\n0\nBLOCK\n2\nB\n10\n100\n20\n100\n0\nLINE\n8\n0\n10\n100\n20\n100\n11\n101\n21\n100\n0\nENDBLK\n0\nENDSEC\n0\nSECTION\n2\nENTITIES\n0\nINSERT\n8\n0\n2\nB\n10\n0\n20\n0\n0\nENDSEC\n0\nEOF\n"
        val d = DxfParser.parse(dxf, "x"); val l = d.entities.filterIsInstance<LineE>().first()
        assertEquals(0.0, l.a.x, 0.001); assertEquals(1.0, l.b.x, 0.001) }
    @Test fun nanRejected() { val dxf = "0\nSECTION\n2\nENTITIES\n0\nLINE\n8\n0\n10\nNaN\n20\n0\n11\n1\n21\n1\n0\nLINE\n8\n0\n10\n0\n20\n0\n11\n1\n21\n1\n0\nENDSEC\n0\nEOF\n"
        assertEquals(1, DxfParser.parse(dxf, "x").entities.size) }
    @Test fun insertBombBounded() { val sb = StringBuilder("0\nSECTION\n2\nBLOCKS\n")
        for (i in 0..7) { sb.append("0\nBLOCK\n2\nB$i\n10\n0\n20\n0\n")
            repeat(10) { if (i < 7) sb.append("0\nINSERT\n8\n0\n2\nB${i+1}\n10\n0\n20\n0\n")
                else sb.append("0\nLINE\n8\n0\n10\n0\n20\n0\n11\n1\n21\n1\n") }
            sb.append("0\nENDBLK\n") }
        sb.append("0\nENDSEC\n0\nSECTION\n2\nENTITIES\n0\nINSERT\n8\n0\n2\nB0\n10\n0\n20\n0\n0\nENDSEC\n0\nEOF\n")
        val d = DxfParser.parse(sb.toString(), "x")
        assertTrue("entities=${d.entities.size}", d.entities.size <= DxfParser.MAX_ENTITIES) }
    @Test fun arcKind() { val d = DxfParser.parse(TEST_DXF, "s")
        assertTrue(d.entities.any { it.kind == "قوس" }); assertTrue(d.entities.any { it.kind == "دائرة" }) }
    @Test fun overlayExportRoundTrip() { val dxf = overlayDxf(listOf(
        Overlay("dim", listOf(Pt(0.0,0.0), Pt(3.0,4.0)), "5", 5.0),
        Overlay("circle", listOf(Pt(1.0,1.0), Pt(3.0,1.0))),
        Overlay("note", listOf(Pt(2.0,2.0)), "ملاحظة")))
        val d = DxfParser.parse(dxf, "marks")
        assertEquals(4, d.entities.size) // خط البعد + نص قيمته + دائرة + ملاحظة
        assertTrue(d.texts().any { it.text == "ملاحظة" }) }
    @Test fun lwpolylineLastVertexBulge() {
        // R2000 LWPOLYLINE انتفاخه على آخر رأس: [(0,0,0),(20,0,1)] xyb
        // (مناقشة ezdxf ‏#1609). مغلقًا: شكل D ‏20×10 نصف دائرة فوق خط
        // الأساس؛ مفتوحًا: خط مستقيم 20. وإعادة الحفظ تحفظ الشكلين.
        fun dxf(closed: Int) = "0\nSECTION\n2\nHEADER\n9\n\$ACADVER\n1\nAC1015\n9\n\$INSUNITS\n70\n4\n0\nENDSEC\n" +
            "0\nSECTION\n2\nENTITIES\n0\nLWPOLYLINE\n8\n0\n90\n2\n70\n$closed\n" +
            "10\n0.0\n20\n0.0\n10\n20.0\n20\n0.0\n42\n1.0\n0\nENDSEC\n0\nEOF\n"
        val d = DxfParser.parse(dxf(1), "d")
        val p = d.entities.filterIsInstance<PolyE>().first()
        assertTrue(p.closed)
        assertEquals(0.0, p.pts.minOf { it.x }, 1e-9); assertEquals(20.0, p.pts.maxOf { it.x }, 1e-9)
        assertEquals(0.0, p.pts.minOf { it.y }, 1e-9); assertEquals(10.0, p.pts.maxOf { it.y }, 0.05)
        // نقاط القوس على دائرة مركزها (10,0) نصف قطرها 10 فعلًا لا مكافئ
        assertTrue(p.pts.all { kotlin.math.abs(it.dist(Pt(10.0, 0.0)) - 10.0) < 0.05 || it.y == 0.0 })
        val re = DxfParser.parse(drawingDxf(d, emptyList()), "d2")
            .entities.filterIsInstance<PolyE>().first()
        assertTrue(re.closed); assertEquals(10.0, re.pts.maxOf { it.y }, 0.05)
        assertEquals(0.0, re.pts.minOf { it.y }, 1e-9)
        val open = DxfParser.parse(dxf(0), "d").entities.filterIsInstance<PolyE>().first()
        assertEquals(false, open.closed); assertEquals(2, open.pts.size)
        assertTrue(open.pts.all { it.y == 0.0 })
        // bulge=-1 (متابعة ezdxf #1609): نصف الدائرة ينعكس تحت خط الأساس
        val neg = DxfParser.parse(dxf(1).replace("42\n1.0", "42\n-1.0"), "d")
        val np = neg.entities.filterIsInstance<PolyE>().first()
        assertTrue(np.closed)
        assertEquals(-10.0, np.pts.minOf { it.y }, 0.05)
        assertEquals(0.0, np.pts.maxOf { it.y }, 1e-9)
        val nre = DxfParser.parse(drawingDxf(neg, emptyList()), "d3")
            .entities.filterIsInstance<PolyE>().first()
        assertTrue(nre.closed); assertEquals(-10.0, nre.pts.minOf { it.y }, 0.05)
        assertEquals(0.0, nre.pts.maxOf { it.y }, 1e-9) }
    @Test fun oldPolylineLastVertexBulge() {
        // POLYLINE/VERTEX القديمة (R12) بانتفاخ على آخر رأس، نظير حالة
        // LWPOLYLINE في ezdxf #1609: مغلق +1 شكل D فوق الأساس، و-1 تحته.
        fun dxf(closed: Int, bulge: String) =
            "0\nSECTION\n2\nENTITIES\n0\nPOLYLINE\n8\n0\n66\n1\n70\n$closed\n" +
            "0\nVERTEX\n8\n0\n10\n0\n20\n0\n" +
            "0\nVERTEX\n8\n0\n10\n20\n20\n0\n42\n$bulge\n" +
            "0\nSEQEND\n0\nENDSEC\n0\nEOF\n"
        val p = DxfParser.parse(dxf(1, "1"), "p").entities.filterIsInstance<PolyE>().first()
        assertTrue(p.closed)
        assertEquals(0.0, p.pts.minOf { it.y }, 1e-9)
        assertEquals(10.0, p.pts.maxOf { it.y }, 0.05)
        assertEquals(20.0, p.pts.maxOf { it.x }, 1e-9)
        val n = DxfParser.parse(dxf(1, "-1"), "n").entities.filterIsInstance<PolyE>().first()
        assertTrue(n.closed)
        assertEquals(-10.0, n.pts.minOf { it.y }, 0.05)
        assertEquals(0.0, n.pts.maxOf { it.y }, 1e-9)
        val open = DxfParser.parse(dxf(0, "1"), "o").entities.filterIsInstance<PolyE>().first()
        assertFalse(open.closed)
        assertTrue(open.pts.all { it.y == 0.0 })
        // داخل كتلة ثم INSERT: الانتفاخ يبقى
        val blk = "0\nSECTION\n2\nBLOCKS\n0\nBLOCK\n8\n0\n2\nB1\n10\n0\n20\n0\n" +
            "0\nPOLYLINE\n8\n0\n66\n1\n70\n1\n" +
            "0\nVERTEX\n8\n0\n10\n0\n20\n0\n" +
            "0\nVERTEX\n8\n0\n10\n20\n20\n0\n42\n1\n" +
            "0\nSEQEND\n0\nENDBLK\n0\nENDSEC\n" +
            "0\nSECTION\n2\nENTITIES\n0\nINSERT\n8\n0\n2\nB1\n10\n0\n20\n0\n0\nENDSEC\n0\nEOF\n"
        val bp = DxfParser.parse(blk, "b").entities.filterIsInstance<PolyE>().first()
        assertEquals(10.0, bp.pts.maxOf { it.y }, 0.05)
        assertEquals(0.0, bp.pts.minOf { it.y }, 1e-9)
    }
    @Test fun extrusionOcs() {
        fun dxf(ents: String) = "0\nSECTION\n2\nENTITIES\n" + ents + "0\nENDSEC\n0\nEOF\n"
        val normal = DxfParser.parse(dxf("0\nCIRCLE\n8\n0\n10\n5\n20\n0\n40\n2\n210\n0\n220\n0\n230\n1\n"), "n")
            .entities.filterIsInstance<CircleE>().first()
        assertEquals(5.0, normal.c.x, 1e-9)
        val mir = DxfParser.parse(dxf("0\nCIRCLE\n8\n0\n10\n5\n20\n0\n40\n2\n210\n0\n220\n0\n230\n-1\n"), "m")
            .entities.filterIsInstance<CircleE>().first()
        assertEquals(-5.0, mir.c.x, 1e-9); assertEquals(0.0, mir.c.y, 1e-9)
        val arc = DxfParser.parse(dxf("0\nARC\n8\n0\n10\n0\n20\n0\n40\n10\n50\n0\n51\n90\n210\n0\n220\n0\n230\n-1\n"), "a")
            .entities.filterIsInstance<CircleE>().first()
        assertEquals(90.0, arc.a0, 1e-6); assertEquals(180.0, arc.a1, 1e-6)
        val lw = DxfParser.parse(dxf("0\nLWPOLYLINE\n8\n0\n90\n2\n70\n1\n10\n0\n20\n0\n10\n20\n20\n0\n42\n1\n210\n0\n220\n0\n230\n-1\n"), "l")
            .entities.filterIsInstance<PolyE>().first()
        assertEquals(-20.0, lw.pts.minOf { it.x }, 1e-6)
        assertEquals(0.0, lw.pts.maxOf { it.x }, 1e-6)
        assertEquals(10.0, lw.pts.maxOf { it.y }, 0.05)
        val tx = DxfParser.parse(dxf("0\nTEXT\n8\n0\n10\n10\n20\n2\n40\n1\n1\nA\n210\n0\n220\n0\n230\n-1\n"), "t")
            .entities.filterIsInstance<TextE>().first()
        assertEquals(-10.0, tx.p.x, 1e-9); assertEquals(180.0, tx.rot, 1e-6)
        val poly = DxfParser.parse(dxf("0\nPOLYLINE\n8\n0\n66\n1\n70\n0\n210\n0\n220\n0\n230\n-1\n0\nVERTEX\n8\n0\n10\n5\n20\n1\n0\nVERTEX\n8\n0\n10\n8\n20\n1\n0\nSEQEND\n"), "p")
            .entities.filterIsInstance<PolyE>().first()
        assertEquals(-8.0, poly.pts.minOf { it.x }, 1e-9)
        assertEquals(-5.0, poly.pts.maxOf { it.x }, 1e-9)
    }
    @Test fun exportKeepsLwpolylineBulge() {
        fun dxf(b: String) = "0\nSECTION\n2\nENTITIES\n0\nLWPOLYLINE\n8\n0\n90\n2\n70\n1\n10\n0\n20\n0\n10\n20\n20\n0\n42\n$b\n0\nENDSEC\n0\nEOF\n"
        val pos = drawingDxf(DxfParser.parse(dxf("1"), "p"), emptyList())
        assertTrue(pos.contains("\n42\n1"))
        val rp = DxfParser.parse(pos, "rp").entities.filterIsInstance<PolyE>().first()
        assertEquals(10.0, rp.pts.maxOf { it.y }, 0.05)
        val neg = drawingDxf(DxfParser.parse(dxf("-1"), "n"), emptyList())
        assertTrue(neg.contains("\n42\n-1"))
        val rn = DxfParser.parse(neg, "rn").entities.filterIsInstance<PolyE>().first()
        assertEquals(-10.0, rn.pts.minOf { it.y }, 0.05)
        val arc = drawingDxf(DxfParser.parse("0\nSECTION\n2\nENTITIES\n0\nARC\n8\n0\n10\n0\n20\n0\n40\n5\n50\n0\n51\n90\n0\nENDSEC\n0\nEOF\n", "a"), emptyList())
        assertTrue(arc.contains("\nARC\n"))
    }
    @Test fun areaMath() { val pts=listOf(Pt(0.0,0.0),Pt(4.0,0.0),Pt(4.0,3.0),Pt(0.0,3.0))
        var a=0.0; for(i in pts.indices){val p=pts[i];val q=pts[(i+1)%pts.size];a+=p.x*q.y-q.x*p.y}
        assertEquals(12.0, kotlin.math.abs(a)/2, 1e-9) }
}

/** مخطط اختبار صغير مضمّن (ليس عيّنة التطبيق؛ تلك في samples/mimar-sample.dxf). */
val TEST_DXF = """
0
SECTION
2
TABLES
0
TABLE
2
LAYER
0
LAYER
2
جدران
62
7
70
0
0
LAYER
2
أبواب
62
4
70
0
0
LAYER
2
نصوص
62
2
70
0
0
ENDTAB
0
ENDSEC
0
SECTION
2
BLOCKS
0
BLOCK
2
باب
0
LINE
8
أبواب
10
0.0
20
0.0
11
0.9
21
0.0
0
ARC
8
أبواب
10
0.0
20
0.0
40
0.9
50
0.0
51
90.0
0
ENDBLK
0
ENDSEC
0
SECTION
2
ENTITIES
0
LWPOLYLINE
8
جدران
70
1
10
0.0
20
0.0
10
10.0
20
0.0
10
10.0
20
7.0
10
0.0
20
7.0
0
LINE
8
جدران
10
6.0
20
0.0
11
6.0
21
7.0
0
LINE
8
جدران
10
0.0
20
4.0
11
6.0
21
4.0
0
CIRCLE
8
جدران
62
3
10
8.0
20
3.5
40
1.2
0
INSERT
8
أبواب
2
باب
10
2.0
20
0.0
0
INSERT
8
أبواب
2
باب
10
6.0
20
5.0
50
90.0
0
TEXT
8
نصوص
10
1.0
20
5.5
40
0.45
1
مجلس
0
TEXT
8
نصوص
10
6.8
20
5.8
40
0.45
1
مطبخ
0
ENDSEC
0
EOF
""".trimIndent()
