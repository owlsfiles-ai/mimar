// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Worker071Test {
    @Test fun crossUserDetectedBeforeResolver() {
        assertEquals(10, crossUserIdOf("content://10@com.android.externalstorage.documents/document/primary%3Aplan.dwg"))
        assertTrue(isCrossUserUri("content://10@com.example/doc/1", 0))
        assertFalse(isCrossUserUri("content://10@com.example/doc/1", 10))
        assertFalse(isCrossUserUri("content://com.android.externalstorage.documents/document/primary%3Aplan.dwg", 0))
        assertNull(crossUserIdOf("file:///storage/emulated/0/plan.dwg"))
    }
    @Test fun workerErrorsNeverRaw() {
        assertEquals("dwg_worker_died", errorKeyFor("DWG_WORKER_FAILED:stage=read:size=217000000").first)
        assertEquals("dwg_worker_died", errorKeyFor("DWG_WORKER_DIED").first)
        assertEquals("dwg_worker_bind", errorKeyFor("DWG_WORKER_BIND:stage=bind:attempt=2").first)
        assertEquals("dwg_worker_timeout", errorKeyFor("DWG_WORKER_TIMEOUT").first)
        assertEquals("cross_user", errorKeyFor("CROSS_USER_FILE").first)
        val unknown = errorKeyFor("SOME_INTERNAL_CODE:secret-detail")
        assertEquals("dwg_failed", unknown.first); assertNull(unknown.second)
    }
    @Test fun capsDegradeMonotonically() {
        val a = dwgCapsFor(217L shl 20, 0); val b = dwgCapsFor(217L shl 20, 1)
        val c = dwgCapsFor(217L shl 20, 2)
        assertTrue(a.emitted >= b.emitted && b.emitted > c.emitted)
        assertTrue(a.modelBytes >= b.modelBytes && b.modelBytes > c.modelBytes)
    }
    @Test fun salvageTruncatedModelKeepsCompletedEntities() {
        // MIM2 v2: طبقة واحدة، سجل خط كامل ثم سجل مقطوع (موت عامل أثناء البث)
        val buf = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("MIM2".toByteArray()); buf.putShort(2); buf.putShort(0)
        buf.putInt(0); buf.putInt(0); buf.putInt(6) // warnings,mask,insunits=m
        buf.putInt(1); buf.putInt(0); buf.putInt(0) // layers,blocks,skipped
        fun str(s: String) { val b = s.toByteArray(); buf.putInt(b.size); buf.put(b) }
        str("0"); buf.put(1); buf.putShort(7); buf.putInt(0); str("Continuous")
        buf.putShort(-3); buf.put(0)
        buf.putInt(5) // عدّاد مرقّع دوريًا أكبر مما اكتمل
        buf.put(1); buf.putShort(0); buf.putShort(256) // LINE
        buf.putDouble(0.0); buf.putDouble(0.0); buf.putDouble(10.0); buf.putDouble(5.0)
        buf.put(1); buf.putShort(0) // سجل ثانٍ مقطوع
        val bytes = ByteArray(buf.position()); buf.flip(); buf.get(bytes)
        val d = DwgModelParser.parse(bytes, "partial.dwg", salvage = true)
        assertEquals(1, d.entities.size)
        assertTrue((d.skipped["WORKER_DIED_PARTIAL"] ?: 0) >= 1)
    }
}
