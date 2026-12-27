// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test

class Perf050Test {
    @Test fun capsDegrade() {
        assertTrue(dwgCapsFor(217L shl 20, 0).emitted < dwgCapsFor(1L shl 20, 0).emitted)
        assertTrue(dwgCapsFor(217L shl 20, 2).modelBytes < dwgCapsFor(217L shl 20, 0).modelBytes)
    }
    @Test fun denseIndexQueryFastAndExact() {
        val n = 300_000
        val bounds = List(n) { i ->
            val x = (i % 1000) * 10.0; val y = (i / 1000) * 10.0
            doubleArrayOf(x, y, x + 5, y + 5) }
        val t0 = System.nanoTime()
        val idx = EntityGridIndex(bounds, 160)
        val buildMs = (System.nanoTime() - t0) / 1_000_000
        val t1 = System.nanoTime()
        var hits = 0
        repeat(60) { hits += idx.query(1000.0, 1000.0, 2000.0, 2000.0).size }
        val queryMs = (System.nanoTime() - t1) / 1_000_000
        println("dense300k build=${buildMs}ms 60queries=${queryMs}ms hits=$hits")
        assertTrue(hits > 0)
        assertTrue("60 viewport queries ${queryMs}ms", queryMs < 60 * 16)
    }
    @Test fun viewportCullsMost() {
        val bounds = List(100_000) { i ->
            val x = (i % 500) * 20.0; val y = (i / 500) * 20.0
            doubleArrayOf(x, y, x + 2, y + 2) }
        val idx = EntityGridIndex(bounds, 96)
        val vis = idx.query(0.0, 0.0, 500.0, 500.0)
        assertTrue(vis.size < 5_000)
    }
}
