// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class EditTest {
    private fun line() = Overlay("line", listOf(Pt(0.0,0.0), Pt(4.0,0.0)))
    @Test fun moveRotateScaleMirror() {
        assertEquals(Pt(1.0,2.0), moveOverlay(line(),1.0,2.0).pts[0])
        val r = rotateOverlay(line(), 90.0) // حول المركز (2,0)
        assertEquals(2.0, r.pts[0].x, 1e-9); assertEquals(-2.0, r.pts[0].y, 1e-9)
        val s = scaleOverlay(line(), 2.0)
        assertEquals(-2.0, s.pts[0].x, 1e-9); assertEquals(6.0, s.pts[1].x, 1e-9)
        assertEquals(Pt(4.0,0.0), mirrorOverlay(line(), true).pts[0])
        assertEquals(Pt(0.0,0.0), mirrorOverlay(line(), false).pts[0])
    }
    @Test fun offsetLineAndCircleAndRect() {
        val o = offsetOverlay(line(), 1.0)!!
        assertEquals(1.0, o.pts[0].y, 1e-9); assertEquals(1.0, o.pts[1].y, 1e-9)
        val c = offsetOverlay(Overlay("circle", listOf(Pt(0.0,0.0), Pt(2.0,0.0))), 0.5)!!
        assertEquals(2.5, c.pts[0].dist(c.pts[1]), 1e-9)
        assertNull(offsetOverlay(Overlay("circle", listOf(Pt(0.0,0.0), Pt(1.0,0.0))), -2.0))
        val r = offsetOverlay(Overlay("rect", listOf(Pt(0.0,0.0), Pt(4.0,3.0))), 1.0)!!
        assertEquals(Pt(-1.0,-1.0), r.pts[0]); assertEquals(Pt(5.0,4.0), r.pts[1])
        assertNull(offsetOverlay(Overlay("text", listOf(Pt(0.0,0.0)), "x"), 1.0))
    }
    @Test fun offsetPolylineCorner() {
        val pts = offsetPolyline(listOf(Pt(0.0,0.0), Pt(4.0,0.0), Pt(4.0,4.0)), 1.0)
        assertEquals(3, pts.size)
        assertEquals(1.0, pts[0].y, 1e-9)
        assertTrue(pts[1].x < 4.0 && pts[1].y > 0.0) // زاوية داخلية منزاحة
    }
    @Test fun trimEnd() {
        val t = trimOverlayEnd(line(), 1.5)!!
        assertEquals(2.5, t.pts[1].x, 1e-9)
        assertNull(trimOverlayEnd(line(), 4.0))
        assertNull(trimOverlayEnd(line(), 0.0))
        val free = Overlay("free", listOf(Pt(0.0,0.0), Pt(3.0,0.0), Pt(3.0,4.0)))
        val tf = trimOverlayEnd(free, 5.0)!! // يقص الرأسي كله وجزءًا من الأفقي
        assertEquals(2, tf.pts.size); assertEquals(2.0, tf.pts[1].x, 1e-9)
    }
    @Test fun linearDimHorizontalVertical() {
        val h = linearDim(Pt(1.0,1.0), Pt(5.0,2.0))
        assertTrue(h.horizontal); assertEquals(4.0, h.value, 1e-9)
        assertEquals(h.pts[2].y, h.pts[3].y, 1e-9); assertTrue(h.pts[2].y > 2.0)
        val v = linearDim(Pt(1.0,1.0), Pt(2.0,6.0))
        assertFalse(v.horizontal); assertEquals(5.0, v.value, 1e-9)
        assertEquals(v.pts[2].x, v.pts[3].x, 1e-9)
    }
    @Test fun replaceAsMarksKeepsOriginal() {
        val texts = listOf(TextE(Pt(1.0,1.0), "مجلس كبير", 0.4, 0.0, "نصوص", 2),
                           TextE(Pt(2.0,2.0), "مطبخ", 0.4, 0.0, "نصوص", 2))
        val marks = listOf(Overlay("note", listOf(Pt(3.0,3.0)), "مجلس؟"))
        val out = replaceAsMarks(texts, marks, "مجلس", "صالة")
        assertEquals(2, out.size)
        assertEquals("صالة كبير", out[0].text); assertEquals("صالة؟", out[1].text)
        assertEquals("مجلس كبير", texts[0].text) // الأصل لم يُمس
        assertEquals("مجلس؟", marks[0].text)
        assertTrue(replaceAsMarks(texts, marks, "", "x").isEmpty())
        assertTrue(replaceAsMarks(texts, marks, "غير موجود", "x").isEmpty())
    }
    @Test fun entityLengthArea() {
        assertEquals(5.0, entityLength(LineE(Pt(0.0,0.0),Pt(3.0,4.0),"0",7)), 1e-9)
        val sq = PolyE(listOf(Pt(0.0,0.0),Pt(4.0,0.0),Pt(4.0,3.0),Pt(0.0,3.0)), true, "0", 7)
        assertEquals(14.0, entityLength(sq), 1e-9); assertEquals(12.0, entityArea(sq), 1e-9)
        val c = CircleE(Pt(0.0,0.0), 2.0, 0.0, 360.0, "0", 7)
        assertEquals(4*PI, entityLength(c), 1e-9); assertEquals(4*PI, entityArea(c), 1e-9)
        val arc = CircleE(Pt(0.0,0.0), 2.0, 0.0, 90.0, "0", 7)
        assertEquals(PI, entityLength(arc), 1e-9); assertEquals(0.0, entityArea(arc), 1e-9)
    }
    @Test fun paperSpaceLayouts() {
        val dxf = "0\nSECTION\n2\nENTITIES\n" +
            "0\nLINE\n8\n0\n10\n0\n20\n0\n11\n1\n21\n1\n" +
            "0\nLINE\n8\n0\n67\n1\n10\n0\n20\n0\n11\n9\n21\n9\n" +
            "0\nTEXT\n8\n0\n67\n1\n10\n1\n20\n1\n40\n1\n1\nLayoutTitle\n" +
            "0\nENDSEC\n0\nEOF\n"
        val d = DxfParser.parse(dxf, "x")
        assertEquals(1, d.entities.size); assertEquals(2, d.paperEntities.size)
        assertEquals(9.0, d.paperBounds[2], 1e-9)
        val noPaper = DxfParser.parse(TEST_DXF, "s")
        assertTrue(noPaper.paperEntities.isEmpty())
    }
    @Test fun fullDxfExportRoundTrip() {
        val d = DxfParser.parse(TEST_DXF, "s")
        val marks = listOf(Overlay("dimlin", linearDim(Pt(0.0,0.0),Pt(4.0,0.0)).pts, "4", 4.0),
                           Overlay("note", listOf(Pt(1.0,1.0)), "تعليق"))
        val back = DxfParser.parse(drawingDxf(d, marks), "full")
        assertTrue(back.entities.size > d.entities.size)
        assertTrue(back.texts().any { it.text == "تعليق" })
        assertTrue(back.texts().any { it.text == "مجلس" })
    }
    @Test fun dimlinOverlayExport() {
        val ld = linearDim(Pt(0.0,0.0), Pt(3.0,0.0))
        val d = DxfParser.parse(overlayDxf(listOf(Overlay("dimlin", ld.pts, "3", 3.0))), "m")
        assertEquals(3, d.entities.filterIsInstance<LineE>().size)
        assertTrue(d.texts().any { it.text == "3" })
    }
    @Test fun dwgDetection() {
        assertTrue(isDwg("plan.DWG", ""))
        assertTrue(isDwg("plan.bin", "AC1032...."))
        assertTrue(isDwg("plan.dwg", "AC1015"))
        assertFalse(isDwg("plan.dxf", "0\nSECTION"))
        assertEquals(3L*1024*1024*1024, DWG_MAX_BYTES)
    }
    @Test fun fitRectMath() {
        val f = fitRect(100.0, 100.0, 842.0, 595.0)
        assertEquals(f[2], f[3], 1e-9) // مربع يبقى مربعًا
        assertEquals(842.0/2, f[0] + f[2]/2, 1e-9)
        assertTrue(f[1] >= 24.0 - 1e-9)
        val g = fitRect(0.0, 0.0, 842.0, 595.0)
        assertEquals(842.0 - 48, g[2], 1e-9)
    }
    @Test fun libEntryRoundTripAndLegacy() {
        val e = LibEntry("content://x/1", "مخطط.dwg", 2048, 123456789)
        val back = LibEntry.decode(e.encode())!!
        assertEquals(e, back); assertEquals("DWG", back.format)
        val legacy = LibEntry.decode("content://y|old.dxf")!!
        assertEquals("old.dxf", legacy.name); assertEquals(-1L, legacy.size)
        assertEquals("2.0 KB", formatSize(2048)); assertEquals("", formatSize(-1))
    }
}
