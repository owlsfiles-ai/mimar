// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test

/** اختبارات إصلاحات خبراء الخطوة الثالثة (0.3.0). */
class FixesTest {
    @Test fun generationInvalidatesOlder() {
        val g = LoadGeneration()
        val first = g.next(); val second = g.next()
        assertFalse(g.isCurrent(first)); assertTrue(g.isCurrent(second))
    }
    @Test fun shareNameUnguessableFromEntropy() {
        val a = shareFileName("dxf", ByteArray(16) { it.toByte() })
        val b = shareFileName("dxf", ByteArray(16) { (it + 1).toByte() })
        assertNotEquals(a, b)
        assertTrue(a.matches(Regex("mimar-[0-9a-f]{32}\\.dxf")))
        assertEquals(a, safeShareFileName(a))
    }
    @Test fun dwgResultWarningsParsed() {
        val (dxf, warn, code) = parseDwgResult("MIMAR1 warnings=743 code=0x10\n0\nSECTION\n")
        assertEquals(743, warn); assertEquals("0x10", code)
        assertTrue(dxf.startsWith("0\nSECTION"))
        val (plain, unknown, _) = parseDwgResult("0\nSECTION\n")
        assertEquals(-1, unknown); assertTrue(plain.startsWith("0"))
    }
    @Test fun errorCodesMapToKeys() {
        assertEquals("dwg_err_too_big", errorKeyFor("DWG_TOO_BIG").first)
        assertEquals("dwg_err_read" to "0x800", errorKeyFor("DWG_READ:0x800"))
        assertEquals("dxf_err_binary", errorKeyFor("DXF_BINARY").first)
        assertEquals("skip_limit_entities", skippedKeyFor("LIMIT_ENTITIES"))
        assertNull(skippedKeyFor("DIMENSION"))
        assertEquals("unit_mm", unitKeyFor("mm")); assertNull(unitKeyFor(""))
    }
    @Test fun overlayCodecRoundTrip() {
        val marks = listOf(
            Overlay("text", listOf(Pt(1.5, -2.25)), "نص\tفيه\nسطر\\جديد", 0.0, "طبقة|أ"),
            Overlay("dim", listOf(Pt(0.0, 0.0), Pt(3.0, 4.0)), "5", 5.0, "MIMAR"),
            Overlay("note", emptyList(), "", 0.0, "MIMAR"))
        assertEquals(marks, decodeOverlays(encodeOverlays(marks)))
        assertEquals(emptyList<Overlay>(), decodeOverlays(""))
        assertEquals(emptyList<Overlay>(), decodeOverlays("سطر فاسد"))
    }
    @Test fun parserErrorCodesNotArabic() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            DxfParser.parse("AutoCAD Binary DXF....", "x") }
        assertEquals("DXF_BINARY", e.message)
        val e2 = assertThrows(IllegalArgumentException::class.java) {
            DxfParser.parse("0\nSECTION\n2\nENTITIES\n0\nHATCH\n8\n0\n0\nENDSEC\n0\nEOF\n", "x") }
        assertTrue(e2.message!!.startsWith("DXF_NO_ENTITIES:HATCH"))
    }
    @Test fun describeUsesKeys() {
        val seen = ArrayList<String>()
        val txt = LineE(Pt(0.0, 0.0), Pt(3.0, 4.0), "0", 7)
            .describeWith { k, a -> seen.add(k); "$k:${a.joinToString(",")}" }
        assertEquals(listOf("desc_line"), seen)
        assertTrue(txt.startsWith("desc_line:5,0,0,3,4"))
    }
    @Test fun concurrentParsesDoNotShareBudget() {
        // توسع INSERT متداخل في خيطين: ميزانية كل تحليل مستقلة فلا يفشل أحدهما
        val dxf = buildString {
            append("0\nSECTION\n2\nBLOCKS\n0\nBLOCK\n8\n0\n2\nB\n10\n0\n20\n0\n")
            repeat(50) { append("0\nLINE\n8\n0\n10\n0\n20\n0\n11\n1\n21\n1\n") }
            append("0\nENDBLK\n0\nENDSEC\n0\nSECTION\n2\nENTITIES\n")
            repeat(20) { append("0\nINSERT\n8\n0\n2\nB\n10\n0\n20\n0\n") }
            append("0\nENDSEC\n0\nEOF\n")
        }
        val results = java.util.Collections.synchronizedList(ArrayList<Int>())
        val threads = (1..4).map { Thread {
            results.add(DxfParser.parse(dxf, "x").entities.size) } }
        threads.forEach { it.start() }; threads.forEach { it.join() }
        assertEquals(listOf(1000, 1000, 1000, 1000), results.sorted())
    }
    // ---- 0.4.0: تحويل العرض والقياس الحي ----
    @Test fun zoomAtKeepsWorldPointUnderFinger() {
        val t = ViewTransform(2.0, 100.0, 300.0)
        val wx = t.worldX(250.0); val wy = t.worldY(180.0)
        val z = t.zoomAt(250.0, 180.0, 3.0, 0.01, 1000.0)
        assertEquals(6.0, z.scale, 1e-9)
        assertEquals(wx, z.worldX(250.0), 1e-9)
        assertEquals(wy, z.worldY(180.0), 1e-9)
        // عامل غير صالح لا يغيّر شيئًا
        assertEquals(t, t.zoomAt(0.0, 0.0, Double.NaN, 0.01, 1000.0))
        assertEquals(t, t.zoomAt(0.0, 0.0, -2.0, 0.01, 1000.0))
    }
    @Test fun scaleClampedRelativeToFit() {
        val fit = fitScale(doubleArrayOf(0.0, 0.0, 100.0, 50.0), 1000, 1000)
        assertEquals(9.2, fit, 1e-9)
        val (lo, hi) = scaleLimits(fit)
        assertEquals(fit / 20, lo, 1e-12); assertEquals(fit * 200_000, hi, 1e-3)
        assertEquals(hi, clampScale(1e12, fit), 1e-6)
        assertEquals(lo, clampScale(1e-12, fit), 1e-12)
        assertEquals(fit, clampScale(Double.NaN, fit), 1e-12)
        // قرص عنيف لا يتجاوز الحد
        val z = ViewTransform(fit, 0.0, 0.0).zoomAt(500.0, 500.0, 1e9, lo, hi)
        assertEquals(hi, z.scale, 1e-6)
    }
    @Test fun doubleTapZoomThenFit() {
        // 0.4.2: لا ملاءمة عند 4×؛ تكبير حتى قرب الحد الأقصى
        assertEquals(DoubleTapAction.ZOOM_IN, doubleTapAction(10.0, 10.0))
        assertEquals(DoubleTapAction.ZOOM_IN, doubleTapAction(40.0, 10.0))
        assertEquals(DoubleTapAction.ZOOM_IN, doubleTapAction(4000.0, 10.0))
        val hi = scaleLimits(10.0).second
        assertEquals(DoubleTapAction.FIT, doubleTapAction(hi, 10.0, hi))
    }
    @Test fun zoomLimitsByUnitsAndExtent() {
        // مخطط متري امتداده 500م على شاشة 1000px: ملاءمة ~1.84
        val fit = fitScale(doubleArrayOf(0.0, 0.0, 500.0, 300.0), 1000, 1000)
        val hiM = scaleLimits(fit, 500.0, "m").second
        // 0.05mm في 24px على الأقل: 480000 px/m
        assertTrue(hiM >= 480_000.0)
        // بلا وحدة معروفة: امتداد/2e6 عرض نافذة عند الحد
        val hiU = scaleLimits(fit, 500.0, "").second
        assertTrue(hiU >= fit * 2_000_000.0 - 1)
        // وحدة مم: 0.05mm في 24px = 480 px/mm
        assertTrue(scaleLimits(0.01, 100_000.0, "mm").second >= 480.0)
        // سقف أمان
        assertTrue(scaleLimits(1e6, 1e9, "m").second <= 5e8)
        assertEquals(hiM, clampScale(1e12, fit, 500.0, "m"), 1.0)
    }
    @Test fun zoomAnchorAtDeepZoomLargeCoords() {
        // إحداثيات مساحية كبيرة + تكبير عميق: نقطة الإصبع ثابتة بدقة
        val t = ViewTransform(100_000.0, 500.0, 400.0, 512_345.0, 3_987_654.0)
        val wx = t.worldX(250.0); val wy = t.worldY(180.0)
        val z = t.zoomAt(250.0, 180.0, 3.0, 0.001, 5e8)
        assertEquals(wx, z.worldX(250.0), 1e-9)
        assertEquals(wy, z.worldY(180.0), 1e-9)
        // فرق 1mm على الشاشة عند هذا المقياس واضح لا يبتلعه float
        val d = z.screenX(wx + 0.001) - z.screenX(wx)
        assertEquals(300.0, d, 1e-3)
    }
    @Test fun robustBoundsIgnoresFarOutliers() {
        val ents = (1..1000).map { doubleArrayOf(it % 100.0, it % 50.0, it % 100.0 + 1, it % 50.0 + 1) }
        val raw = doubleArrayOf(0.0, 0.0, 1_000_000.0, 1_000_000.0)
        val rb = robustBounds(ents + listOf(doubleArrayOf(999_999.0, 999_999.0, 1_000_000.0, 1_000_000.0)), raw)
        assertTrue(rb[2] < 1000.0 && rb[3] < 1000.0)
        // بلا شواذ مهيمنة تبقى الخام
        val raw2 = doubleArrayOf(0.0, 0.0, 100.0, 50.0)
        assertEquals(raw2.toList(), robustBounds(ents, raw2).toList())
    }
    @Test fun panClampKeepsDrawingReachable() {
        val b = doubleArrayOf(0.0, 0.0, 100.0, 100.0)
        val lost = ViewTransform(1.0, -100000.0, 100000.0)
        val c = clampPan(lost, b, 1000, 800)
        assertTrue(c.screenX(100.0) >= -250.0)
        assertTrue(c.screenY(100.0) <= 800 + 200.0) // الحافة العليا داخل الهامش
        val fine = ViewTransform(1.0, 10.0, 700.0)
        assertEquals(fine, clampPan(fine, b, 1000, 800))
    }
    @Test fun measurePreviewDistanceLineAndValue() {
        val pv = measurePreview(Tool.DIST, listOf(Pt(0.0, 0.0)), Pt(3.0, 4.0))!!
        assertEquals(5.0, pv.value!!, 1e-9)
        assertEquals(listOf(Pt(0.0, 0.0) to Pt(3.0, 4.0)), pv.segments)
        assertEquals(2, pv.points.size)
        // قبل النقطة الأولى: نقطة تصويب فقط بلا قيمة
        val first = measurePreview(Tool.DIST, emptyList(), Pt(1.0, 1.0))!!
        assertNull(first.value); assertTrue(first.segments.isEmpty())
        assertNull(measurePreview(Tool.DIST, listOf(Pt(0.0, 0.0)), null))
    }
    @Test fun measurePreviewAngleAreaDimlin() {
        val ang = measurePreview(Tool.ANGLE,
            listOf(Pt(1.0, 0.0), Pt(0.0, 0.0)), Pt(0.0, 1.0))!!
        assertEquals(90.0, ang.value!!, 1e-9)
        assertEquals(Pt(0.0, 0.0), ang.angleVertex)
        assertEquals(2, ang.segments.size)
        val area = measurePreview(Tool.AREA,
            listOf(Pt(0.0, 0.0), Pt(10.0, 0.0)), Pt(10.0, 10.0))!!
        assertEquals(50.0, area.value!!, 1e-9)
        assertEquals(3, area.polygon.size); assertEquals(3, area.segments.size)
        val dl = measurePreview(Tool.DIM_LINEAR, listOf(Pt(0.0, 0.0)), Pt(7.0, 2.0))!!
        assertEquals(7.0, dl.value!!, 1e-9); assertEquals("ΔX=", dl.prefix)
        val dl2 = measurePreview(Tool.DIM_LINEAR, listOf(Pt(0.0, 0.0)), Pt(2.0, 7.0))!!
        assertEquals(7.0, dl2.value!!, 1e-9); assertEquals("ΔY=", dl2.prefix)
    }
    @Test fun measurePreviewDrawShapes() {
        val circ = measurePreview(Tool.DRAW_CIRCLE, listOf(Pt(1.0, 1.0)), Pt(4.0, 5.0))!!
        assertEquals(5.0, circ.circleRadius, 1e-9); assertEquals(Pt(1.0, 1.0), circ.circleCenter)
        val rect = measurePreview(Tool.DRAW_RECT, listOf(Pt(0.0, 0.0)), Pt(4.0, 3.0))!!
        assertEquals(4, rect.segments.size); assertEquals(4, rect.polygon.size)
        assertNull(measurePreview(Tool.NONE, emptyList(), Pt(0.0, 0.0)))
        assertNull(measurePreview(Tool.FREEHAND, emptyList(), Pt(0.0, 0.0)))
    }
    @Test fun angleAndDecimate() {
        assertEquals(180.0, angleDeg(Pt(-1.0, 0.0), Pt(0.0, 0.0), Pt(1.0, 0.0)), 1e-9)
        assertEquals(0.0, angleDeg(Pt(0.0, 0.0), Pt(0.0, 0.0), Pt(1.0, 0.0)), 1e-9)
        val pts = (0..100).map { Pt(it * 0.5, 0.0) }
        val dec = decimateScreenPoints(pts, 4.0)
        assertTrue(dec.size < pts.size / 4)
        assertEquals(pts.first(), dec.first()); assertEquals(pts.last(), dec.last())
        assertEquals(pts, decimateScreenPoints(pts, 0.0))
    }
    @Test fun unifiedLimit32MiB() {
        assertEquals(3L * 1024 * 1024 * 1024, DWG_MAX_BYTES)
        assertEquals(DWG_MAX_BYTES, FILE_MAX_BYTES)
        assertEquals(64 * 1024 * 1024, DWG_OUT_MAX_CHARS)
    }
}

class Dwg031Test {
    @org.junit.Test fun diagnosticErrorKeepsStageAndErrno() {
        val (key, detail) = errorKeyFor("DWG_READ:0x800:stage=read:errno=13:size=700188")
        org.junit.Assert.assertEquals("dwg_err_read", key)
        org.junit.Assert.assertTrue(detail!!.contains("stage=read"))
        org.junit.Assert.assertTrue(detail.contains("errno=13"))
        org.junit.Assert.assertEquals("dwg_no_lib", errorKeyFor("DWG_NO_LIB:arm64-v8a").first)
    }
    @org.junit.Test fun dwgHeaderDetectedWithoutExtension() {
        org.junit.Assert.assertTrue(isDwg("مستند من حمزة", "AC1032...."))
        org.junit.Assert.assertTrue(isDwg("plan.DWG", ""))
        org.junit.Assert.assertFalse(isDwg("plan.dxf", "0\nSECTION"))
    }
}

/** حدود النظام edge-to-edge: لا محتوى تحت شريط الحالة/التنقل في أي اتجاه. */
class SafeInsetsTest {
    @Test fun portraitStatusAndNavPadding() {
        // ساعة/بطارية/شبكة أعلى (80px) وتنقل أسفل (48px): الحشوة تساويهما تمامًا
        assertEquals(SafeInsets(0, 80, 0, 48),
            safePadding(SafeInsets(), SafeInsets(0, 80, 0, 48)))
    }
    @Test fun landscapeSideNavAndCutoutPadding() {
        // أفقي: نتوء يسارًا (90px) وشريط تنقل يمينًا (132px)، لا شيء أعلى/أسفل
        assertEquals(SafeInsets(90, 0, 132, 0),
            safePadding(SafeInsets(), SafeInsets(90, 0, 132, 0)))
        // والاتجاه المعاكس ينعكس بلا بقايا من الاتجاه السابق (حساب عديم الحالة)
        assertEquals(SafeInsets(132, 0, 90, 0),
            safePadding(SafeInsets(), SafeInsets(132, 0, 90, 0)))
    }
    @Test fun basePaddingPreservedAndNegativesCoerced() {
        assertEquals(SafeInsets(10, 90, 10, 56),
            safePadding(SafeInsets(10, 10, 10, 8), SafeInsets(0, 80, 0, 48)))
        assertEquals(SafeInsets(0, 80, 0, 0),
            safePadding(SafeInsets(-5, 0, 0, -1), SafeInsets(0, 80, 0, 0)))
    }
    @Test fun imeMergedOverNavAndReleased() {
        val nav = SafeInsets(0, 80, 0, 48)
        assertEquals(900, nav.mergedMax(SafeInsets(bottom = 900)).bottom)
        assertEquals(48, nav.mergedMax(SafeInsets()).bottom) // إغلاق المفاتيح يعيد التنقل
    }
    @Test fun dialogCappedAndCenteredInSafeArea() {
        assertEquals(1016 to 2208,
            dialogSafeMax(1080, 2400, SafeInsets(0, 80, 0, 48), 32))
        assertEquals(0 to 16, dialogCenterOffset(SafeInsets(0, 80, 0, 48)))
        assertEquals(-21 to 0, dialogCenterOffset(SafeInsets(90, 0, 132, 0)))
        // أفقي قصير: سقف الارتفاع داخل الأمان بهامش، لا يبلغ الشريطين
        val (_, maxH) = dialogSafeMax(2400, 1080, SafeInsets(90, 0, 132, 0), 48)
        assertEquals(984, maxH)
    }
    @Test fun dialogListHeightShrinksInLandscape() {
        assertEquals(1290, dialogListHeight(2272, 588, 1290, 360)) // عمودي: المفضّل
        assertEquals(402, dialogListHeight(990, 588, 1290, 360))   // أفقي: ينكمش
        assertEquals(360, dialogListHeight(700, 588, 1290, 360))   // مقسومة: حد أدنى
    }
}

/** انهيار إقلاع 0.4.0 على MIUI: insetsController قبل إنشاء DecorView. */
class StartupInsetsTest {
    @Test fun edgeToEdgeOnlyAfterContentAndDeferred() {
        val src = java.io.File(
            "app/src/main/java/com/owl/mimar/MainActivity.kt").readText()
        val onCreate = src.substringAfter("override fun onCreate")
            .substringBefore("private var dualCard")
        assertTrue(onCreate.indexOf("setContentView(root)") in
            0 until onCreate.indexOf("applyEdgeToEdge()"))
        assertEquals(1, onCreate.split("applyEdgeToEdge()").size - 1)
        val fn = src.substringAfter("private fun applyEdgeToEdge()")
            .substringBefore("override fun onConfigurationChanged")
        assertTrue(fn.indexOf("decor.post") in
            0 until fn.indexOf("window.insetsController"))
        assertTrue(fn.contains("runCatching"))
    }
}
