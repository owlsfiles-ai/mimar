// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

class ArchiveGeomTest {
    @Test fun nearestOnSegmentClampsAndProjects() {
        assertEquals(Pt(3.0, 0.0), nearestOnSegment(Pt(3.0, 5.0), Pt(0.0, 0.0), Pt(10.0, 0.0)))
        assertEquals(Pt(0.0, 0.0), nearestOnSegment(Pt(-4.0, 5.0), Pt(0.0, 0.0), Pt(10.0, 0.0)))
        assertEquals(Pt(10.0, 0.0), nearestOnSegment(Pt(14.0, 5.0), Pt(0.0, 0.0), Pt(10.0, 0.0)))
        assertEquals(Pt(2.0, 2.0), nearestOnSegment(Pt(9.0, 9.0), Pt(2.0, 2.0), Pt(2.0, 2.0)))
        assertEquals(5.0, segmentDistance(Pt(3.0, 5.0), Pt(0.0, 0.0), Pt(10.0, 0.0)), 1e-12)
    }

    @Test fun nearestOnEntityLinePolyCircleArc() {
        val line = LineE(Pt(0.0, 0.0), Pt(10.0, 0.0), "0", 7)
        assertEquals(Pt(4.0, 0.0), nearestPointOnEntity(line, Pt(4.0, 3.0)))
        val poly = PolyE(listOf(Pt(0.0, 0.0), Pt(10.0, 0.0), Pt(10.0, 10.0), Pt(0.0, 10.0)),
            true, "0", 7)
        assertEquals(Pt(0.0, 5.0), nearestPointOnEntity(poly, Pt(-3.0, 5.0))) // ضلع الإغلاق
        val circle = CircleE(Pt(0.0, 0.0), 5.0, 0.0, 360.0, "0", 7)
        val q = nearestPointOnEntity(circle, Pt(3.0, 4.0))
        assertEquals(3.0, q.x, 1e-9); assertEquals(4.0, q.y, 1e-9)
        // قوس ربع أول فقط: نقطة في الربع الثالث تنجذب لأقرب طرف قوس
        val arc = CircleE(Pt(0.0, 0.0), 5.0, 0.0, 90.0, "0", 7)
        assertEquals(Pt(5.0, 0.0), nearestPointOnEntity(arc, Pt(6.0, -6.0)))
        val arcEnd = nearestPointOnEntity(arc, Pt(-6.0, 6.0))
        assertEquals(0.0, arcEnd.x, 1e-9); assertEquals(5.0, arcEnd.y, 1e-9)
    }

    @Test fun quadrantAndDivision() {
        val full = CircleE(Pt(1.0, 2.0), 10.0, 0.0, 360.0, "0", 7)
        val quads = quadrantPoints(full)
        assertEquals(4, quads.size)
        for ((want, got) in listOf(Pt(11.0, 2.0), Pt(1.0, 12.0), Pt(-9.0, 2.0), Pt(1.0, -8.0))
            .zip(quads)) { assertEquals(want.x, got.x, 1e-9); assertEquals(want.y, got.y, 1e-9) }
        val arc = CircleE(Pt(0.0, 0.0), 10.0, 0.0, 90.0, "0", 7)
        val arcQuads = quadrantPoints(arc)
        assertEquals(2, arcQuads.size); assertEquals(Pt(10.0, 0.0), arcQuads[0])
        assertEquals(0.0, arcQuads[1].x, 1e-9); assertEquals(10.0, arcQuads[1].y, 1e-9)
        assertEquals(listOf(Pt(2.5, 0.0), Pt(5.0, 0.0), Pt(7.5, 0.0)),
            divisionPoints(Pt(0.0, 0.0), Pt(10.0, 0.0), 4))
        assertTrue(divisionPoints(Pt(0.0, 0.0), Pt(10.0, 0.0), 1).isEmpty())
    }

    @Test fun stickySnapHoldsThenYieldsToPriorityAndDistance() {
        val end = SnapCandidate(Pt(0.0, 0.0), SnapKind.END)
        val mid = SnapCandidate(Pt(0.4, 0.0), SnapKind.MID)
        // المؤشر أقرب للوسط لكن الطرف السابق ضمن السماحية الموسعة: يثبت
        assertEquals(end, stickySnap(end, listOf(end, mid), Pt(0.45, 0.0), 0.5))
        // تقاطع أعلى أولوية داخل السماحية يكسر الثبات فورًا
        val inter = SnapCandidate(Pt(0.45, 0.0), SnapKind.INTERSECTION)
        assertEquals(inter, stickySnap(end, listOf(end, mid, inter), Pt(0.45, 0.0), 0.5))
        // ابتعاد beyond tol*1.3 يحرر
        assertEquals(mid, stickySnap(end, listOf(end, mid), Pt(0.4, 0.0), 0.2))
        // مرشح سابق اختفى من القائمة: حسم عادي
        assertEquals(mid, stickySnap(end, listOf(mid), Pt(0.4, 0.0), 0.5))
        assertNull(stickySnap(null, emptyList(), Pt(0.0, 0.0), 0.5))
    }

    @Test fun gridIndexMatchesBruteForce() {
        val rnd = Random(42)
        val bounds = ArrayList<DoubleArray>()
        repeat(2000) {
            val x = rnd.nextDouble(-1000.0, 1000.0); val y = rnd.nextDouble(-1000.0, 1000.0)
            val w = rnd.nextDouble(0.0, 50.0); val h = rnd.nextDouble(0.0, 50.0)
            bounds.add(doubleArrayOf(x, y, x + w, y + h))
        }
        bounds.add(doubleArrayOf(-1e6, -1e6, 1e6, 1e6))       // عملاق -> فيض
        bounds.add(doubleArrayOf(Double.NaN, 0.0, 1.0, 1.0))  // غير منتهٍ -> فيض
        val index = EntityGridIndex(bounds)
        repeat(200) {
            val qx = rnd.nextDouble(-1100.0, 1100.0); val qy = rnd.nextDouble(-1100.0, 1100.0)
            val qw = rnd.nextDouble(0.0, 300.0); val qh = rnd.nextDouble(0.0, 300.0)
            val got = index.query(qx, qy, qx + qw, qy + qh)
            val want = bounds.indices.filter { i ->
                val b = bounds[i]
                !b.all { v -> v.isFinite() } ||
                    (b[2] >= qx && b[0] <= qx + qw && b[3] >= qy && b[1] <= qy + qh)
            }
            assertEquals(want, got)
        }
        assertTrue(EntityGridIndex(emptyList()).query(0.0, 0.0, 1.0, 1.0).isEmpty())
        // استعلام يغطي الكل
        assertEquals(bounds.indices.toList(),
            index.query(-2e6, -2e6, 2e6, 2e6).filter { it < bounds.size })
    }

    @Test fun douglasPeuckerKeepsShapeDropsNoise() {
        val pts = listOf(Pt(0.0, 0.0), Pt(10.0, 0.1), Pt(20.0, 0.0), Pt(30.0, 5.0), Pt(40.0, 0.0))
        assertEquals(listOf(Pt(0.0, 0.0), Pt(20.0, 0.0), Pt(30.0, 5.0), Pt(40.0, 0.0)),
            douglasPeucker(pts, 1.0))
        // ضجيج صغير دون السماحية يختفي كله عدا الطرفين
        val noisy = (0..100).map { Pt(it.toDouble(), 0.1 * sin(it.toDouble())) }
        assertEquals(2, douglasPeucker(noisy, 0.5).size)
        assertEquals(pts, douglasPeucker(pts, 0.0))
        assertEquals(pts.take(2), douglasPeucker(pts.take(2), 1.0))
        // آلاف النقاط بلا فيض مكدس
        val big = (0..20000).map { Pt(it.toDouble(), sin(it * 0.01) * 5) }
        assertTrue(douglasPeucker(big, 0.1).size < big.size)
    }

    @Test fun signedAreaStableAtUtmCoordinates() {
        // مربع 10x10 عند إحداثيات UTM: المساحة 100 بدقة، والإشارة للاتجاه
        val ox = 500000.0; val oy = 3000000.0
        val ccw = listOf(Pt(ox, oy), Pt(ox + 10, oy), Pt(ox + 10, oy + 10), Pt(ox, oy + 10))
        assertEquals(100.0, signedPolygonArea(ccw), 1e-9)
        assertEquals(-100.0, signedPolygonArea(ccw.reversed()), 1e-9)
        assertEquals(0.0, signedPolygonArea(ccw.take(2)), 0.0)
        val c = polygonCentroid(ccw)
        assertEquals(ox + 5, c.x, 1e-9); assertEquals(oy + 5, c.y, 1e-9)
        // مثلث: مركز الثقل = متوسط الرؤوس
        val tri = listOf(Pt(0.0, 0.0), Pt(6.0, 0.0), Pt(0.0, 3.0))
        val tc = polygonCentroid(tri)
        assertEquals(2.0, tc.x, 1e-12); assertEquals(1.0, tc.y, 1e-12)
    }

    @Test fun pointInPolygonInsideOutsideBoundaryConcave() {
        val square = listOf(Pt(0.0, 0.0), Pt(10.0, 0.0), Pt(10.0, 10.0), Pt(0.0, 10.0))
        assertTrue(pointInPolygon(Pt(5.0, 5.0), square))
        assertFalse(pointInPolygon(Pt(15.0, 5.0), square))
        assertTrue(pointInPolygon(Pt(0.0, 5.0), square)) // على الحد
        // مضلع مقعر على شكل L: النقطة في الشق خارجة
        val ell = listOf(Pt(0.0, 0.0), Pt(10.0, 0.0), Pt(10.0, 5.0),
            Pt(5.0, 5.0), Pt(5.0, 10.0), Pt(0.0, 10.0))
        assertTrue(pointInPolygon(Pt(2.0, 7.0), ell))
        assertFalse(pointInPolygon(Pt(7.0, 7.0), ell))
    }
}
