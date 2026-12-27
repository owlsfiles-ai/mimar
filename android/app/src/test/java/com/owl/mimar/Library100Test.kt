// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test

class Library100Test {
    private fun e(uri: String, name: String = "$uri.dxf", date: Long = -1) =
        LibEntry(uri, name, 100, date)

    @Test fun recentsKeepOpenOrderNewestFirst() {
        val list = listOf(e("c"), e("b"), e("a"))
        assertEquals(listOf("c", "b", "a"),
            decodeRecentsOrdered(encodeRecentsOrdered(list)).map { it.uri }) }

    @Test fun touchRecentMovesToFrontAndCaps() {
        var list = (1..35).map { e("u$it") }
        list = touchRecent(list, e("u20"))
        assertEquals("u20", list.first().uri)
        assertEquals(RECENTS_CAP, list.size)
        assertEquals(1, list.count { it.uri == "u20" }) }

    @Test fun legacyStringSetMigratesByDateDesc() {
        val legacy = setOf(e("old", date = 10).encode(),
            e("new", date = 99).encode(), e("unknown").encode())
        assertEquals(listOf("new", "old", "unknown"),
            migrateLegacyRecents(legacy).map { it.uri }) }

    @Test fun libEntryEscapesTabsAndNewlines() {
        val weird = LibEntry("content://x\ty", "a\tb\nc%d.dwg", 5, 6)
        assertEquals(weird, LibEntry.decode(weird.encode()))
        // legacy unescaped still decodes
        assertEquals("plain.dxf",
            LibEntry.decode("u1\tplain.dxf\t3\t4")!!.name) }

    @Test fun favoritesToggleOrderAndLibraryView() {
        var favs = toggleFavorite(emptyList(), "b")
        favs = toggleFavorite(favs, "a")
        assertEquals(listOf("a", "b"), favs.toList())
        favs = toggleFavorite(favs, "a")
        assertEquals(listOf("b"), favs.toList())
        val entries = listOf(e("x", "مخطط.dwg"), e("b", "plan.dxf"),
            e("y", "other.dxf"))
        assertEquals(listOf("b", "x", "y"),
            libraryView(entries, favs, "").map { it.uri })
        // Arabic-normalized search: ة/ه and hamza folding
        assertEquals(listOf("x"),
            libraryView(entries, favs, "مخطط").map { it.uri })
        assertEquals(listOf("x"),
            libraryView(entries, favs, "DWG").map { it.uri })
        assertEquals(listOf("b"),
            libraryView(entries, favs, "plan").map { it.uri }) }

    @Test fun favoritesEncodeRoundTrip() {
        val f = linkedSetOf("u1", "u2")
        assertEquals(f, decodeFavorites(encodeFavorites(f)))
        assertTrue(decodeFavorites(null).isEmpty()) }

    private fun drawing(): Drawing {
        val ents = listOf(
            LineE(Pt(0.0, 0.0), Pt(10.0, 0.0), "WALLS", 7),
            TextE(Pt(1.0, 1.0), "غرفة النوم", 0.3, 0.0, "TEXT", 7),
            TextE(Pt(2.0, 2.0), "Kitchen", 0.3, 0.0, "TEXT", 7),
            CircleE(Pt(5.0, 5.0), 2.0, layer = "WALLS", color = 1))
        val d = Drawing(ents, mapOf("WALLS" to true, "TEXT" to true,
            "الأبواب" to true), emptyMap(), "t.dxf")
        d.blockCounts = mapOf("DOOR-90" to 4, "WINDOW" to 2)
        return d }

    @Test fun unifiedSearchCoversLayersBlocksTextsMarks() {
        val marks = listOf(Overlay("note", listOf(Pt(0.0, 0.0)), "Kitchen note"))
        val out = searchDrawing(drawing(), marks, "kitchen")
        assertEquals(2, out.total) // text + mark, case-insensitive
        assertEquals(HitKind.TEXT, out.hits[0].kind)
        assertEquals(HitKind.MARK, out.hits[1].kind)
        assertEquals(1, searchDrawing(drawing(), marks, "door").total)
        assertEquals(HitKind.BLOCK,
            searchDrawing(drawing(), marks, "door").hits[0].kind)
        // Arabic normalization: الابواب finds الأبواب layer
        val ar = searchDrawing(drawing(), marks, "الابواب")
        assertEquals(1, ar.total); assertEquals(HitKind.LAYER, ar.hits[0].kind)
        assertEquals(0, searchDrawing(drawing(), marks, "  ").total) }

    @Test fun unifiedSearchCapAnnouncesTotal() {
        val ents = (1..300).map {
            TextE(Pt(it.toDouble(), 0.0), "room $it", 1.0, 0.0, "T", 7) }
        val d = Drawing(ents, mapOf("T" to true), emptyMap(), "t")
        val out = searchDrawing(d, emptyList(), "room", cap = 50)
        assertEquals(300, out.total); assertEquals(50, out.hits.size) }

    @Test fun filterLayersRanksExactPrefixContains() {
        val names = listOf("A-WALL-EXT", "WALL", "WALLS", "DOOR")
        assertEquals(listOf("WALL", "WALLS", "A-WALL-EXT"),
            filterLayers(names, "wall"))
        assertEquals(names, filterLayers(names, "")) }

    @Test fun layerBoundsFromFlatAndFallback() {
        val d = drawing()
        val flat = Drawing.flatBoundsOf(d.entities)
        val b = layerBounds(d.entities, flat, "WALLS")!!
        assertEquals(0.0, b[0], 1e-9); assertEquals(10.0, b[2], 1e-9)
        assertEquals(7.0, b[3], 1e-9) // circle top
        assertArrayEquals(b, layerBounds(d.entities, null, "WALLS")!!, 1e-9)
        assertNull(layerBounds(d.entities, flat, "MISSING")) }

    @Test fun drawingStatsCounts() {
        val st = drawingStats(drawing())
        assertEquals(4, st.total); assertEquals(3, st.layerCount)
        assertEquals(2, st.textCount); assertEquals(2, st.blockKinds)
        assertEquals(6, st.blockInserts)
        assertEquals(2, st.byKind.first { it.first == "نص" }.second) }

    @Test fun thumbScaleDegenerateSafe() {
        assertEquals(22.0, thumbScale(doubleArrayOf(0.0, 0.0, 10.0, 5.0),
            220.0, 140.0), 1e-9)
        // single point / vertical line / NaN: finite positive, never Infinity
        for (b in listOf(doubleArrayOf(3.0, 3.0, 3.0, 3.0),
                doubleArrayOf(3.0, 0.0, 3.0, 10.0),
                doubleArrayOf(Double.NaN, 0.0, 1.0, 1.0)))
            assertTrue(thumbScale(b, 220.0, 140.0).let {
                it.isFinite() && it > 0 })
        assertEquals(1, thumbStride(100)); assertEquals(3, thumbStride(10000)) }

    @Test fun bookmarksCappedNewestKept() {
        val list = (1..60).map { ViewBookmark("V$it", it.toDouble(), 0.0, 1.0) }
        val capped = capBookmarks(list)
        assertEquals(50, capped.size); assertEquals("V60", capped.last().name) }

    @Test fun newCommandsRegisteredAndSearchable() {
        val ids = COMMANDS.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        val codes = COMMANDS.map { it.code }
        assertEquals(codes.size, codes.distinct().size)
        for (id in listOf("tool_dimarc", "tool_dimdia", "tool_dimcoord",
                "tool_leader", "tool_revcloud", "pro"))
            assertTrue(id, id in ids)
        assertEquals("tool_dimdia", searchCommands("DI").first().id) }
}
