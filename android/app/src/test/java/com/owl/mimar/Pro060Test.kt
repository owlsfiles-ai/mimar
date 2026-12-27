// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class Pro060Test {
    @Test fun mtextCleanKeepsContent() {
        assertTrue(DxfParser.cleanText("""{\fArial|b1;ملاحظة:} نص\Pثانٍ %%d""")
            .contains("ملاحظة"))
        assertEquals("", DxfParser.cleanText("""{\fArial;}"""))
        assertTrue(DxfParser.cleanText("""\S1#2;""").contains("1/2"))
    }
    @Test fun proLogic() {
        assertEquals(2.0, calibrationFactor(5.0, 10.0)!!, 1e-9)
        assertTrue(measuresCsv(measureRecords(listOf(
            Overlay("dim", listOf(Pt(0.0,0.0), Pt(3.0,4.0)), "5", 5.0))))
            .contains("5.0"))
        val a = templateDrawing("arch"); val b = templateDrawing("structural")
        val diff = compareDrawings(a, b)
        assertTrue(diff.common > 0)
        assertTrue(revcloudPoints(Pt(0.0,0.0), Pt(10.0,6.0)).size > 10)
        val trimmed = trimExtendLine(
            Overlay("line", listOf(Pt(0.0,0.0), Pt(3.0,4.0))), 10.0)!!
        assertEquals(10.0, trimmed.pts[0].dist(trimmed.pts[1]), 1e-9)
        val bm = decodeBookmarks(encodeBookmarks(
            listOf(ViewBookmark("A", 1.0, 2.0, 3.0))))
        assertEquals(1, bm.size); assertEquals(3.0, bm[0].scale, 1e-9)
    }
    @Test fun fillAreaAndSvg() {
        val fill = FillE(listOf(listOf(Pt(0.0,0.0), Pt(4.0,0.0),
            Pt(4.0,3.0), Pt(0.0,3.0))), "pattern", "ANSI31", 45.0, 0.5,
            emptyList(), emptyList(), 0.0, "H", 2)
        assertEquals(12.0, entityLength(fill), 1e-9)
        assertTrue(drawingSvg(listOf(fill), emptyList()).contains("evenodd"))
    }
}
