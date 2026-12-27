// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** أداء وذاكرة 0.9.0: تحليل تدفقي، فتح تقدمي، سقوف رشيقة، فهرس مسطح. */
class Perf090Test {
    private fun mixedDxf(n: Int): String {
        val sb = StringBuilder()
        sb.append("0\nSECTION\n2\nHEADER\n9\n\$INSUNITS\n70\n6\n0\nENDSEC\n")
        sb.append("0\nSECTION\n2\nTABLES\n0\nTABLE\n2\nLAYER\n")
        for (l in 0..7) sb.append("0\nLAYER\n2\nL$l\n62\n${l + 1}\n70\n0\n")
        sb.append("0\nENDTAB\n0\nENDSEC\n0\nSECTION\n2\nENTITIES\n")
        for (i in 0 until n) {
            val x = (i % 1000) * 10.0; val y = (i / 1000) * 10.0; val l = i % 8
            when (i % 10) {
                7 -> { sb.append("0\nLWPOLYLINE\n8\nL$l\n90\n4\n70\n1\n")
                    for (k in 0..3) sb.append("10\n${x + k}\n20\n${y + k % 3}\n") }
                8 -> sb.append("0\nCIRCLE\n8\nL$l\n10\n$x\n20\n$y\n40\n3.0\n")
                9 -> sb.append("0\nTEXT\n8\nL$l\n10\n$x\n20\n$y\n40\n2.5\n1\nRoom $i\n")
                else -> sb.append("0\nLINE\n8\nL$l\n10\n$x\n20\n$y\n11\n${x + 5}\n21\n${y + 5}\n")
            }
        }
        sb.append("0\nENDSEC\n0\nEOF\n")
        return sb.toString()
    }

    @Test fun streamingEqualsStringParse() {
        val dxf = mixedDxf(20_000)
        val a = DxfParser.parse(dxf, "a")
        val b = DxfParser.parse(ByteArrayInputStream(dxf.toByteArray()), "b")
        assertEquals(a.entities.size, b.entities.size)
        assertEquals(a.layers, b.layers)
        assertEquals("m", b.units)
        assertArrayEquals(a.bounds, b.bounds, 1e-9)
        assertNotNull(b.boundsFlat)
        assertEquals(b.entities.size * 4, b.boundsFlat!!.size)
        // طبقات مُداخلة (interned): مرجع واحد لكل اسم طبقة
        val l0 = b.entities.first { it.layer == "L0" }.layer
        val l0b = b.entities.last { it.layer == "L0" }.layer
        assertSame(l0, l0b)
    }

    @Test fun progressiveChunksMonotonic() {
        val dxf = mixedDxf(120_000)
        val sizes = ArrayList<Int>()
        val d = DxfParser.parseProgressive(
            ByteArrayInputStream(dxf.toByteArray()), "p") { sizes.add(it.entities.size) }
        assertEquals(120_000, d.entities.size)
        assertTrue("chunks=$sizes", sizes.isNotEmpty())
        assertTrue(sizes.first() in 20_000..70_000)
        assertEquals(sizes.sorted(), sizes)
        assertTrue(sizes.all { it <= 120_000 })
    }

    @Test fun entityCapDegradesNotFails() {
        // 600k خط: كان يفشل DXF_TOO_BIG/OOM، الآن يفتح مقتطعًا معلنًا
        val sb = StringBuilder("0\nSECTION\n2\nENTITIES\n")
        for (i in 0 until 600_000)
            sb.append("0\nLINE\n8\n0\n10\n${i % 1000}\n20\n${i / 1000}\n11\n${i % 1000 + 1}\n21\n${i / 1000}\n")
        sb.append("0\nENDSEC\n0\nEOF\n")
        val d = DxfParser.parse(ByteArrayInputStream(sb.toString().toByteArray()), "big")
        assertEquals(DxfParser.MAX_ENTITIES, d.entities.size)
        assertTrue(d.truncated)
        assertTrue((d.skipped["LIMIT_ENTITIES"] ?: 0) >= 1)
    }

    @Test fun pointsCapDegrades() {
        // متعدد خطوط واحد بـ 1.2M نقطة يتجاوز سقف الخام: يُسقط معلنًا لا OOM
        val sb = StringBuilder("0\nSECTION\n2\nENTITIES\n0\nLWPOLYLINE\n8\n0\n90\n1200000\n70\n0\n")
        for (i in 0 until 1_200_000) sb.append("10\n${i % 1000}\n20\n${i / 1000}\n")
        sb.append("0\nLINE\n8\n0\n10\n0\n20\n0\n11\n1\n21\n1\n0\nENDSEC\n0\nEOF\n")
        val d = DxfParser.parse(ByteArrayInputStream(sb.toString().toByteArray()), "pts")
        assertEquals(1, d.entities.size)
        assertTrue((d.skipped["LIMIT_POINTS"] ?: 0) >= 1)
    }

    @Test fun blockPolylineSurvives() {
        val dxf = "0\nSECTION\n2\nBLOCKS\n0\nBLOCK\n2\nB\n10\n0\n20\n0\n" +
            "0\nPOLYLINE\n8\n0\n70\n1\n0\nVERTEX\n8\n0\n10\n0\n20\n0\n" +
            "0\nVERTEX\n8\n0\n10\n4\n20\n0\n0\nVERTEX\n8\n0\n10\n4\n20\n3\n0\nSEQEND\n" +
            "0\nENDBLK\n0\nENDSEC\n0\nSECTION\n2\nENTITIES\n" +
            "0\nINSERT\n8\n0\n2\nB\n10\n10\n20\n10\n0\nENDSEC\n0\nEOF\n"
        val d = DxfParser.parse(dxf, "blk")
        val poly = d.entities.filterIsInstance<PolyE>().single()
        assertTrue(poly.closed)
        assertEquals(3, poly.pts.size)
        assertEquals(10.0, poly.pts[0].x, 1e-9)
    }

    @Test fun indexQueryIntoExactAndReusable() {
        val n = 100_000
        val flat = DoubleArray(n * 4)
        for (i in 0 until n) {
            val x = (i % 500) * 20.0; val y = (i / 500) * 20.0
            flat[i*4] = x; flat[i*4+1] = y; flat[i*4+2] = x + 2; flat[i*4+3] = y + 2
        }
        val idx = EntityGridIndex(flat)
        val buf = IntArray(n)
        val cnt = idx.queryInto(buf, 0.0, 0.0, 500.0, 500.0)
        val brute = (0 until n).filter { i ->
            flat[i*4+2] >= 0 && flat[i*4] <= 500 && flat[i*4+3] >= 0 && flat[i*4+1] <= 500 }
        assertEquals(brute, buf.copyOf(cnt).toList())
        // إعادة استعمال المخزن نفسه بلا تخصيص، ونتيجة مرتبة
        val cnt2 = idx.queryInto(buf, 0.0, 0.0, 10_000.0, 4_000.0)
        assertEquals(n, cnt2)
        assertTrue((1 until cnt2).all { buf[it] > buf[it - 1] })
        // مخزن ضيق يعيد -1 بدل اقتطاع صامت
        assertEquals(-1, idx.queryInto(IntArray(3), 0.0, 0.0, 500.0, 500.0))
    }

    @Test fun robustBoundsSampledMatchesExactish() {
        val n = 200_000
        val flat = DoubleArray(n * 4)
        for (i in 0 until n) {
            val x = (i % 1000) * 10.0; val y = (i / 1000) * 10.0
            flat[i*4] = x; flat[i*4+1] = y; flat[i*4+2] = x + 5; flat[i*4+3] = y + 5
        }
        // شاذ بعيد يهيمن على الخام
        flat[0] = 1e7; flat[1] = 1e7; flat[2] = 1e7 + 5; flat[3] = 1e7 + 5
        val rb = robustBoundsFlat(flat, doubleArrayOf(0.0, 0.0, 1e7, 1e7))
        assertTrue("rb=${rb.toList()}", rb[2] < 20_000 && rb[3] < 20_000)
    }

    @Test fun lodStrideOnlyWhileInteracting() {
        assertEquals(1, lodStride(500_000, interacting = false))
        assertEquals(8, lodStride(500_000, interacting = true))
        assertEquals(1, lodStride(70_000, interacting = true))
        assertTrue(gestureBitmapScale(400_000) < gestureBitmapScale(50_000))
    }

    @Test fun mim2TwoPassWithInsertAndProgress() {
        // MIM2 v1: طبقة، نموذج فيه INSERT لكتلة خطين + خط، ورق فارغ، كتلة
        val buf = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("MIM2".toByteArray()); buf.putShort(1); buf.putShort(0)
        buf.putInt(0); buf.putInt(0); buf.putInt(6)
        buf.putInt(1); buf.putInt(1); buf.putInt(0)
        fun str(s: String) { val b = s.toByteArray(); buf.putInt(b.size); buf.put(b) }
        str("0"); buf.put(1); buf.putShort(7)
        fun line(x: Double, y: Double) {
            buf.put(1); buf.putShort(0); buf.putShort(256)
            buf.putDouble(x); buf.putDouble(y); buf.putDouble(x + 5); buf.putDouble(y + 5) }
        buf.putInt(2) // نموذج: INSERT + LINE
        buf.put(8); buf.putShort(0); buf.putShort(256); buf.putInt(0)
        buf.putDouble(100.0); buf.putDouble(50.0)
        buf.putDouble(2.0); buf.putDouble(2.0); buf.putDouble(0.0)
        buf.putShort(1); buf.putShort(1); buf.putDouble(0.0); buf.putDouble(0.0)
        line(0.0, 0.0)
        buf.putInt(0) // ورق
        str("BLK"); buf.putDouble(0.0); buf.putDouble(0.0); buf.put(0)
        buf.putInt(2); line(0.0, 0.0); line(10.0, 0.0)
        val bytes = ByteArray(buf.position()); buf.flip(); buf.get(bytes)
        val d = DwgModelParser.parse(bytes, "two.dwg")
        assertEquals(3, d.entities.size)
        assertEquals(1, d.blockCounts["BLK"])
        assertNotNull(d.boundsFlat)
        assertEquals(12, d.boundsFlat!!.size)
        val first = d.entities.filterIsInstance<LineE>().first()
        assertEquals(100.0, first.a.x, 1e-9)
        assertEquals(110.0, first.b.x, 1e-9)
    }

    @Test fun cleanTextFastPathKeepsContent() {
        assertEquals("Room 101", DxfParser.cleanText("Room  101"))
        assertEquals("أهلا °", DxfParser.cleanText("{\\fArial;أهلا} %%d"))
    }
}
