// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/**
 * عيّنة مِعمار الأصلية (مركز حيّ ثقافي) تُفتح بمحلّل المشروع نفسه:
 * كيانات وطبقات ونصوص عربية/إنجليزية وبثق ثلاثي دلالي.
 * تُقرأ من samples/ (أو نسخة assets المضمّنة) بحسب مجلد التشغيل.
 */
class SampleTest {
    private fun sampleFile(): File? = listOf(
        File("samples/mimar-sample.dxf"),
        File("../samples/mimar-sample.dxf"),
        File("../../samples/mimar-sample.dxf"),
        File("android/app/src/main/assets/mimar-sample.dxf"),
        File("app/src/main/assets/mimar-sample.dxf"),
    ).firstOrNull { it.exists() }

    @Test fun originalSampleParses() {
        val f = sampleFile() ?: return // خارج شجرة المشروع: لا شيء يُختبر
        val d = DxfParser.parse(f.readText(), "mimar-sample.dxf")
        assertEquals("m", d.units)
        assertTrue("entities=${d.entities.size}", d.entities.size >= 220)
        assertTrue("skipped=${d.skipped}", d.skipped.isEmpty())
        for (layer in listOf("A-WALLS", "A-DOORS", "A-WINDOWS", "A-DIMS", "A-TEXT",
                "A-AXES", "A-FURNITURE", "A-STAIRS", "A-ROOF", "A-FLOOR", "A-SITE",
                "A-SECTION", "A-ELEVATION", "A-TITLE",
                "S-COLUMNS", "S-SLAB", "S-FOUNDATION"))
            assertTrue("layer $layer", d.layers.containsKey(layer))
        assertEquals(8, d.blockCounts["DOOR-L"])
        assertEquals(2, d.blockCounts["DOOR-R"])
        assertEquals(12, d.blockCounts["COLUMN"])
        assertEquals(6, d.blockCounts["TREE"])
        assertEquals(12, d.blockCounts["DESK"])
        val texts = d.texts().map { it.text }
        for (t in listOf("المكتبة", "Library", "بهو المدخل", "Entrance Hall",
                "مركز الحيّ الثقافي", "Section A-A", "26.40", "13.20"))
            assertTrue("text $t", texts.any { it.contains(t) })
        // حدود تشمل المخطط والواجهة والمقطع
        assertTrue(d.bounds[2] - d.bounds[0] > 40)
        assertTrue(d.bounds[3] - d.bounds[1] > 30)
    }

    @Test fun originalSampleExtrudesSemantically() {
        val f = sampleFile() ?: return
        val d = DxfParser.parse(f.readText(), "mimar-sample.dxf")
        val mesh = extrudeDrawing(d) // دلالي فقط: جدران/أبواب/نوافذ/سقف/أعمدة
        assertTrue("built=${mesh.built}", mesh.built > 50)
        assertTrue(mesh.mesh.vertices.isNotEmpty())
    }
}
