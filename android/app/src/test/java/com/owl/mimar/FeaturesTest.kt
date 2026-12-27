// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class FeaturesTest {
    private fun line(x1: Double, y1: Double, x2: Double, y2: Double, layer: String = "0") =
        LineE(Pt(x1, y1), Pt(x2, y2), layer, 7)

    // ---------- انجذاب موسع ----------
    @Test fun snapEndMidCenter() {
        val ents = listOf(line(0.0, 0.0, 10.0, 0.0),
            CircleE(Pt(20.0, 0.0), 5.0, 0.0, 360.0, "0", 7))
        val end = resolveSnap(snapCandidates(ents, Pt(0.2, 0.1), null, 1.0, SnapOptions()), Pt(0.2, 0.1), 1.0)
        assertEquals(SnapKind.END, end!!.kind); assertEquals(Pt(0.0, 0.0), end.pt)
        val mid = resolveSnap(snapCandidates(ents, Pt(5.1, 0.0), null, 1.0, SnapOptions()), Pt(5.1, 0.0), 1.0)
        assertEquals(SnapKind.MID, mid!!.kind); assertEquals(Pt(5.0, 0.0), mid.pt)
        val cen = resolveSnap(snapCandidates(ents, Pt(20.2, 0.0), null, 1.0, SnapOptions()), Pt(20.2, 0.0), 1.0)
        assertEquals(SnapKind.CENTER, cen!!.kind); assertEquals(Pt(20.0, 0.0), cen.pt)
    }
    @Test fun snapIntersectionBeatsEndAndMid() {
        // تقاطع عند (5,0) وهو وسط الأفقي أيضًا: الأولوية للتقاطع
        val ents = listOf(line(0.0, 0.0, 10.0, 0.0), line(5.0, -5.0, 5.0, 5.0))
        val c = resolveSnap(snapCandidates(ents, Pt(5.05, 0.05), null, 1.0, SnapOptions()), Pt(5.05, 0.05), 1.0)
        assertEquals(SnapKind.INTERSECTION, c!!.kind)
        assertEquals(5.0, c.pt.x, 1e-9); assertEquals(0.0, c.pt.y, 1e-9)
        // تعطيل التقاطع يعيد الوسط
        val off = SnapOptions(intersection = false)
        val c2 = resolveSnap(snapCandidates(ents, Pt(5.05, 0.05), null, 1.0, off), Pt(5.05, 0.05), 1.0)
        assertEquals(SnapKind.MID, c2!!.kind)
    }
    @Test fun snapLineCircleAndCircleCircleIntersection() {
        val ents = listOf(line(-10.0, 0.0, 10.0, 0.0),
            CircleE(Pt(0.0, 0.0), 5.0, 0.0, 360.0, "0", 7),
            CircleE(Pt(8.0, 0.0), 5.0, 0.0, 360.0, "0", 7))
        val lc = resolveSnap(snapCandidates(ents, Pt(5.1, 0.0), null, 1.0, SnapOptions()), Pt(5.1, 0.0), 1.0)
        assertEquals(SnapKind.INTERSECTION, lc!!.kind); assertEquals(5.0, lc.pt.x, 1e-9)
        val cc = snapCandidates(ents, Pt(4.0, 3.0), null, 0.5, SnapOptions())
            .firstOrNull { it.kind == SnapKind.INTERSECTION }
        assertNotNull(cc); assertEquals(4.0, cc!!.pt.x, 1e-9); assertEquals(3.0, cc.pt.y, 1e-9)
    }
    @Test fun snapPerpAndTangentNeedReference() {
        val ents = listOf(line(0.0, 0.0, 10.0, 0.0),
            CircleE(Pt(20.0, 0.0), 5.0, 0.0, 360.0, "0", 7))
        val from = Pt(3.0, 8.0)
        val perp = snapCandidates(ents, Pt(3.05, 0.05), from, 1.0, SnapOptions())
            .firstOrNull { it.kind == SnapKind.PERP }
        assertNotNull(perp); assertEquals(Pt(3.0, 0.0), perp!!.pt)
        // بلا مرجع لا عمودي ولا مماسي
        val none = snapCandidates(ents, Pt(3.05, 0.05), null, 1.0, SnapOptions())
        assertTrue(none.none { it.kind == SnapKind.PERP || it.kind == SnapKind.TANGENT })
        // مماس من (20,13) إلى دائرة نصف قطرها 5: نقطة المماس على الدائرة والشعاع عمودي على الخط
        val tps = tangentPoints(Pt(20.0, 13.0), CircleE(Pt(20.0, 0.0), 5.0, 0.0, 360.0, "0", 7))
        assertEquals(2, tps.size)
        for (tp in tps) {
            assertEquals(5.0, tp.dist(Pt(20.0, 0.0)), 1e-9)
            val dot = (tp.x - 20.0) * (20.0 - tp.x) + (tp.y - 0.0) * (13.0 - tp.y)
            assertEquals(0.0, dot, 1e-9)
        }
        assertTrue(tangentPoints(Pt(20.0, 1.0),
            CircleE(Pt(20.0, 0.0), 5.0, 0.0, 360.0, "0", 7)).isEmpty()) // داخل الدائرة
    }
    @Test fun snapGridLowestPriorityAndOptions() {
        val g = gridCandidate(Pt(3.4, 5.6), 2.0, Pt(0.0, 0.0))!!
        assertEquals(Pt(4.0, 6.0), g.pt); assertEquals(SnapKind.GRID, g.kind)
        assertNull(gridCandidate(Pt(0.0, 0.0), 0.0, Pt(0.0, 0.0)))
        // طرف أقرب أولوية من شبكة حتى لو الشبكة أقرب مسافة
        val cands = listOf(SnapCandidate(Pt(0.0, 0.0), SnapKind.GRID),
            SnapCandidate(Pt(0.4, 0.0), SnapKind.END))
        assertEquals(SnapKind.END, resolveSnap(cands, Pt(0.0, 0.0), 1.0)!!.kind)
        // خارج السماحية لا انجذاب
        assertNull(resolveSnap(cands, Pt(5.0, 5.0), 1.0))
        // خيار معطل يزيل نوعه
        val ents = listOf(line(0.0, 0.0, 10.0, 0.0))
        val noEnd = snapCandidates(ents, Pt(0.1, 0.0), null, 1.0, SnapOptions(end = false))
        assertTrue(noEnd.none { it.kind == SnapKind.END })
    }
    @Test fun snapArcEndMid() {
        val arc = CircleE(Pt(0.0, 0.0), 10.0, 0.0, 90.0, "0", 7)
        val cands = snapCandidates(listOf(arc), Pt(7.07, 7.07), null, 0.5, SnapOptions())
        assertTrue(cands.any { it.kind == SnapKind.MID })
        val ends = snapCandidates(listOf(arc), Pt(10.0, 0.1), null, 0.5, SnapOptions())
        assertTrue(ends.any { it.kind == SnapKind.END && it.pt.dist(Pt(10.0, 0.0)) < 1e-9 })
    }

    // ---------- لوحة أوامر ----------
    @Test fun commandCodesUniqueAndSearch() {
        assertEquals(COMMANDS.size, COMMANDS.map { it.code }.toSet().size)
        assertEquals(COMMANDS.size, COMMANDS.map { it.id }.toSet().size)
        assertEquals("tool_line", searchCommands("LI").first().id)
        assertEquals("tool_line", searchCommands("li").first().id)
        assertEquals("tool_line", searchCommands("خط").first().id)
        assertEquals("tool_circle", searchCommands("circle").first().id)
        assertEquals("tool_circle", searchCommands("دائره").first().id) // ة/ه تطبيع
        assertEquals("layers", searchCommands("طبقات").first().id)
        assertEquals("export", searchCommands("تصدير").first().id)
        assertTrue(searchCommands("zzzqqq").isEmpty())
        // تسمية مترجمة قابلة للبحث
        assertEquals("tool_line",
            searchCommands("Ligne", mapOf("tool_line" to "Ligne")).first().id)
    }
    @Test fun commandEmptyQueryFavoritesThenRecents() {
        val out = searchCommands("", emptyMap(),
            recents = listOf("export", "tool_line"), favorites = listOf("layers"))
        assertEquals(listOf("layers", "export", "tool_line"), out.take(3).map { it.id })
        assertEquals(COMMANDS.size, out.size) // بلا تكرار ولا نقص
        assertEquals(COMMANDS.size, out.map { it.id }.toSet().size)
    }

    // ---------- إدخال ديناميكي وموجّه ----------
    @Test fun dynamicInputForms() {
        val from = Pt(1.0, 1.0)
        assertEquals(Pt(4.0, 5.0), parseDynamicInput("@3,4", from, null, null))
        assertEquals(Pt(3.0, 4.0), parseDynamicInput("3,4", from, null, null))
        val polar = parseDynamicInput("10<90", from, null, null)!!
        assertEquals(1.0, polar.x, 1e-9); assertEquals(11.0, polar.y, 1e-9)
        val relPolar = parseDynamicInput("@10<0", from, null, null)!!
        assertEquals(11.0, relPolar.x, 1e-9); assertEquals(1.0, relPolar.y, 1e-9)
        val len = parseDynamicInput("5", from, 0.0, null)!!
        assertEquals(Pt(6.0, 1.0), len)
        val angOnly = parseDynamicInput("<180", from, null, 2.0)!!
        assertEquals(-1.0, angOnly.x, 1e-9); assertEquals(1.0, angOnly.y, 1e-9)
        assertEquals(Pt(4.0, 5.0), parseDynamicInput("@٣,٤", from, null, null)) // أرقام عربية
        assertNull(parseDynamicInput("abc", from, 0.0, null))
        assertNull(parseDynamicInput("5", null, 0.0, null)) // طول بلا مرجع
        assertNull(parseDynamicInput("@5", from, null, null))
        assertNull(parseDynamicInput("", from, null, null))
        assertNull(parseDynamicInput("1,2,3", from, null, null))
    }
    @Test fun promptSteps() {
        assertEquals("prompt_first", promptKey("DRAW_LINE", 0))
        assertEquals("prompt_second", promptKey("DRAW_LINE", 1))
        assertEquals("prompt_vertex", promptKey("ANGLE", 1))
        assertEquals("prompt_third", promptKey("ANGLE", 2))
        assertEquals("prompt_area", promptKey("AREA", 2))
        assertEquals("prompt_entity", promptKey("RADIUS", 0))
        assertNull(promptKey("NONE", 0))
    }

    // ---------- فحص سلامة ----------
    @Test fun healthDuplicatesZeroEmpty() {
        val ents = listOf(line(0.0, 0.0, 1.0, 1.0, "a"), line(1.0, 1.0, 0.0, 0.0, "a"),
            line(2.0, 2.0, 2.0, 2.0, "a"), CircleE(Pt(0.0, 0.0), 0.0, 0.0, 360.0, "b", 7))
        val marks = listOf(Overlay("line", listOf(Pt(0.0, 0.0), Pt(1.0, 0.0))),
            Overlay("line", listOf(Pt(0.0, 0.0), Pt(1.0, 0.0))))
        val h = checkHealth(ents, listOf("a", "b", "empty1", "empty2"), marks)
        assertEquals(2, h.duplicates) // خط معكوس مكرر + علامة مكررة
        assertEquals(2, h.zeroLength)
        assertEquals(listOf("empty1", "empty2"), h.emptyLayers)
        assertEquals(6, h.totalEntities)
        val clean = checkHealth(listOf(line(0.0, 0.0, 1.0, 0.0, "a")), listOf("a"))
        assertEquals(0, clean.issues)
    }

    // ---------- SVG ومشاركة واختصارات ----------
    @Test fun svgExportStructureAndEscape() {
        val ents = listOf(line(0.0, 0.0, 10.0, 5.0),
            CircleE(Pt(5.0, 5.0), 2.0, 0.0, 360.0, "0", 1),
            CircleE(Pt(5.0, 5.0), 3.0, 0.0, 90.0, "0", 3),
            TextE(Pt(1.0, 1.0), "a<b>&\"c\"", 0.5, 0.0, "0", 2))
        val marks = listOf(Overlay("rect", listOf(Pt(0.0, 0.0), Pt(2.0, 2.0))),
            Overlay("note", listOf(Pt(3.0, 3.0)), "ملاحظة"))
        val svg = drawingSvg(ents, marks, mapOf("0" to 7))
        assertTrue(svg.startsWith("<?xml"))
        assertTrue(svg.contains("<line")); assertTrue(svg.contains("<circle"))
        assertTrue(svg.contains("<polygon")); assertTrue(svg.contains("ملاحظة"))
        assertTrue(svg.contains("a&lt;b&gt;&amp;&quot;c&quot;"))
        assertFalse(svg.contains("a<b>"))
        assertTrue(svg.trimEnd().endsWith("</svg>"))
    }
    @Test fun shortcutMap() {
        assertEquals(Shortcut.UNDO, shortcutFor(true, false, 'z', null))
        assertEquals(Shortcut.REDO, shortcutFor(true, true, 'Z', null))
        assertEquals(Shortcut.REDO, shortcutFor(true, false, 'y', null))
        assertEquals(Shortcut.SAVE, shortcutFor(true, false, 's', null))
        assertEquals(Shortcut.OPEN, shortcutFor(true, false, 'o', null))
        assertEquals(Shortcut.PALETTE, shortcutFor(true, false, 'k', null))
        assertEquals(Shortcut.FIT, shortcutFor(false, false, 'f', null))
        assertEquals(Shortcut.FIT, shortcutFor(false, true, 'F', null))
        assertEquals(Shortcut.ESCAPE, shortcutFor(false, false, null, "ESCAPE"))
        assertEquals(Shortcut.DELETE, shortcutFor(false, false, null, "FORWARD_DELETE"))
        assertNull(shortcutFor(true, false, 'f', null))
        assertNull(shortcutFor(false, false, 'x', null))
    }
    @Test fun shareHelpers() {
        assertEquals("image/svg+xml", shareMimeFor("mimar.svg"))
        assertEquals("application/dxf", shareMimeFor("a.DXF"))
        assertEquals("mimar.pdf", safeShareFileName("mimar.pdf"))
        assertEquals("etc_passwd", safeShareFileName("../etc/passwd"))
        assertFalse(safeShareFileName("../../x").contains("/"))
        assertEquals("mimar-export", safeShareFileName(".."))
    }
}
