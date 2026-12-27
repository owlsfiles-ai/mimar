package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class Parity070Test {
    @Test fun constraints() {
        assertEquals(Pt(5.0,0.0), constrainOrtho(Pt(0.0,0.0),Pt(5.0,2.0)))
        val p=constrainPolar(Pt(0.0,0.0),Pt(10.0,1.0),15.0)
        assertEquals(0.0, Math.toDegrees(atan2(p.y,p.x)), 1e-9)
        assertEquals(3.0, Pt(0.0,0.0).dist(constrainDistance(Pt(0.0,0.0),Pt(10.0,0.0),3.0)),1e-9)
    }
    @Test fun gripsAndArrays() {
        val rect=Overlay("rect",listOf(Pt(0.0,0.0),Pt(10.0,5.0)))
        assertEquals(4,overlayGrips(rect).size)
        assertEquals(Pt(12.0,6.0),moveOverlayGrip(rect,2,Pt(12.0,6.0))!!.pts[1])
        assertEquals(9,arrayRect(rect,3,3,2.0,2.0).size)
        assertEquals(6,arrayPolar(rect,Pt(0.0,0.0),6).size)
        assertTrue(arrayRect(rect,100,100,1.0,1.0).isEmpty())
    }
    @Test fun filletChamferTrim() {
        val sq=listOf(Pt(0.0,0.0),Pt(10.0,0.0),Pt(10.0,10.0),Pt(0.0,10.0))
        assertTrue(filletPolyline(sq,true,2.0).size>8)
        assertEquals(8,chamferPolyline(sq,true,2.0).size)
        val line=Overlay("line",listOf(Pt(0.0,0.0),Pt(5.0,0.0)))
        val ext=trimExtendToBoundary(line,Pt(10.0,-1.0),Pt(10.0,1.0))!!
        assertEquals(10.0,ext.pts[1].x,1e-9)
        assertNull(trimExtendToBoundary(line,Pt(0.0,1.0),Pt(10.0,1.0)))
    }
    @Test fun paperScale() {
        val b=doubleArrayOf(0.0,0.0,30.0,20.0) // metres
        assertTrue(fitsPaper(b,1000.0,PAPER_A3,100.0))
        assertEquals(75,bestScaleDenominator(b,1000.0,PAPER_A3))
        assertEquals(1191,paperPdfPoints(PAPER_A3).first)
    }
    @Test fun objStlVolume() {
        val cube=parseObj("""
            v 0 0 0
            v 1 0 0
            v 1 1 0
            v 0 1 0
            v 0 0 1
            v 1 0 1
            v 1 1 1
            v 0 1 1
            f 1 2 3 4
            f 5 8 7 6
            f 1 5 6 2
            f 2 6 7 3
            f 3 7 8 4
            f 4 8 5 1
        """.trimIndent(),"cube.obj")
        assertEquals(1.0,cube.volume(),1e-9)
        assertEquals(6.0,cube.surfaceArea(),1e-9)
        assertTrue(meshToDrawing(cube).entities.isNotEmpty())
        val stl=parseStlAscii("solid t\n facet normal 0 0 1\n  outer loop\n   vertex 0 0 0\n   vertex 1 0 0\n   vertex 0 1 0\n  endloop\n endfacet\nendsolid t","t.stl")
        assertEquals(1,stl.faces.size)
    }
    @Test fun dxfNewEntitiesAndWriterRoundtrip() {
        val dxf="""
            0
            SECTION
            2
            ENTITIES
            0
            SOLID
            8
            S
            10
            0
            20
            0
            11
            10
            21
            0
            12
            0
            22
            10
            13
            10
            23
            10
            0
            RAY
            8
            R
            10
            0
            20
            0
            11
            1
            21
            0
            0
            ACAD_TABLE
            8
            T
            10
            0
            20
            20
            40
            2
            1
            Cell A
            0
            INSERT
            8
            X
            2
            MISSING_XREF
            10
            5
            20
            5
            0
            ENDSEC
            0
            EOF
        """.trimIndent()
        val d=DxfParser.parse(dxf,"t.dxf")
        assertTrue(d.entities.any{it is FillE})
        assertTrue(d.entities.any{it is TextE && it.text=="Cell A"})
        assertEquals(1,d.skipped["XREF_MISSING"])
        val written=drawingDxf(d,emptyList())
        assertTrue(written.contains("\$ACADVER"))
        assertTrue(written.contains("TABLE"))
        val again=DxfParser.parse(written,"roundtrip.dxf")
        assertTrue(again.entities.isNotEmpty())
        assertTrue(again.layers.containsKey("S"))
    }
    @Test fun fiftyOpensSimulation() {
        val sample=templateDrawing("arch")
        repeat(50){
            val text=drawingDxf(sample,emptyList())
            val d=DxfParser.parse(text,"sim$it.dxf")
            assertTrue(d.entities.size>=10)
        }
    }
}
