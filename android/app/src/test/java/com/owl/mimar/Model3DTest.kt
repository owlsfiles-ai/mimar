package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class Model3DTest {
    private fun plan(): Drawing {
        val ents = listOf<Ent>(
            PolyE(listOf(Pt(0.0,0.0), Pt(30.0,0.0), Pt(30.0,18.0), Pt(0.0,18.0)), true, "WALLS", 7),
            LineE(Pt(10.0,0.0), Pt(10.0,18.0), "WALLS", 7),
            LineE(Pt(20.0,0.0), Pt(20.0,18.0), "WALLS", 7),
            LineE(Pt(0.0,9.0), Pt(30.0,9.0), "WALLS", 7),
            CircleE(Pt(5.0,4.5), 0.2, 0.0, 360.0, "COLUMN", 7),
            LineE(Pt(12.0,0.0), Pt(15.0,0.0), "WINDOWS", 5),
            TextE(Pt(1.0,1.0), "قاعة", 0.5, 0.0, "TEXT-AR", 6),
            LineE(Pt(0.0,0.0), Pt(30.0,0.0), "GRID", 8))
        return Drawing(ents, mapOf("WALLS" to true), emptyMap(), "plan", "")
    }

    @Test fun layerRulesArabicEnglishFrench() {
        assertEquals(3.0, layerRule("WALLS")!!.height, 1e-9)
        assertEquals(3.0, layerRule("جدران")!!.height, 1e-9)
        assertEquals(0.9, layerRule("FENETRE")!!.zBase, 1e-9)
        assertNull(layerRule("GRID"))
        assertNull(layerRule("TEXT-AR"))
    }

    @Test fun extrudeSemanticPlan() {
        val r = extrudeDrawing(plan())
        // 4 outer + 3 inner walls + 1 column + 1 window = 9 built
        assertEquals(9, r.built)
        assertEquals(9, r.segments)
        assertTrue(r.skippedLayers.containsKey("GRID"))
        val b = r.mesh.toMesh3D().bounds3()
        assertEquals(30.24, b[3]-b[0], 0.3)
        assertEquals(3.0, b[5], 1e-9)          // wall height
        assertTrue(r.mesh.toMesh3D().volume() > 50.0)
        assertTrue(r.mesh.groups().containsAll(listOf("WALLS", "COLUMN", "WINDOWS")))
    }

    @Test fun glbRoundTrip() {
        val mesh = extrudeDrawing(plan()).mesh
        val glb = meshToGlb(mesh)
        assertEquals(0x46546C67, java.nio.ByteBuffer.wrap(glb)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(0))
        val back = parseGlb(glb, "plan.glb")
        val triCount = mesh.faces.sumOf { max(0, it.size - 2) }
        assertEquals(triCount, back.faces.size)
        val b = back.bounds3()
        assertEquals(3.0, b[5], 0.01)          // height survives axis conversion
        assertEquals(30.24, b[3]-b[0], 0.3)
        assertTrue(back.volume() > 10.0)
    }

    @Test fun objGroups() {
        val obj = meshToObj(extrudeDrawing(plan()).mesh)
        assertTrue(obj.contains("g WALLS"))
        assertTrue(obj.contains("g COLUMN"))
        val back = parseObj(obj, "plan.obj")
        assertTrue(back.faces.isNotEmpty())
    }

    @Test fun defaultHeightForUnknownLayers() {
        val d = Drawing(listOf(LineE(Pt(0.0,0.0), Pt(5.0,0.0), "MISC", 7)),
            emptyMap(), emptyMap(), "x", "")
        assertEquals(0, extrudeDrawing(d).built)
        assertEquals(1, extrudeDrawing(d, defaultHeight = 3.0).built)
    }

    @Test fun exportSemanticFirst() {
        val r = extrudeForExport(plan())
        assertEquals(9, r.built)   // GRID not extruded
        val misc = Drawing(listOf(LineE(Pt(0.0,0.0), Pt(5.0,0.0), "MISC", 7)),
            emptyMap(), emptyMap(), "x", "")
        assertEquals(1, extrudeForExport(misc).built)  // fallback, never empty
    }

    @Test fun benchmarkExtrudeGlb10kSegments() {
        val ents = ArrayList<Ent>()
        for (i in 0 until 10_000)
            ents.add(LineE(Pt(i % 100.0, (i/100).toDouble()),
                           Pt(i % 100.0 + 0.9, (i/100).toDouble()), "WALLS", 7))
        val d = Drawing(ents, emptyMap(), emptyMap(), "bench", "")
        val t0 = System.nanoTime()
        val r = extrudeDrawing(d)
        val glb = meshToGlb(r.mesh)
        val ms = (System.nanoTime()-t0)/1_000_000
        println("BENCH extrude+glb 10k segments: ${ms}ms glb=${glb.size}B faces=${r.mesh.faces.size}")
        assertEquals(10_000, r.built)
        assertTrue("too slow: ${ms}ms", ms < 10_000)
    }
}
