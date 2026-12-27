// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel

/**
 * فتح DWG عبر عملية :dwg المنفصلة ثم فك النموذج mmap دون نسخة ByteArray.
 * [onChunk] لقطات تقدمية أثناء فك النموذج في Kotlin (بعد اكتمال عمل
 * العامل الأصلي): أول 50k كيانًا قابلة للعرض قبل اكتمال التوسيع كله.
 */
fun openDwgFile(ctx: android.content.Context, file: File, name: String,
                client: DwgWorkerClient = DwgWorkerClient(ctx),
                onChunk: ((Drawing) -> Unit)? = null): Drawing {
    if (file.length() > DwgNative.MAX_INPUT_BYTES)
        throw IllegalArgumentException("DWG_TOO_BIG:stage=input")
    val model = File.createTempFile("mimar-model-", ".mim2", ctx.cacheDir)
    try {
        client.parseToModel(file, model)
        return try { parseModelFile(model, name, onChunk = onChunk) }
            catch (e: IllegalArgumentException) {
                if (client.lastPartial) parseModelFile(model, name, salvage = true)
                else throw e }
            .also { if (client.lastPartial && it.sourceNote.isEmpty())
                it.sourceNote = "WORKER_DIED_PARTIAL" }
    } catch (e: LinkageError) {
        throw IllegalStateException("DWG_NO_LIB:" + (e.message ?: e.javaClass.simpleName), e)
    } finally { try { model.delete() } catch (_: Exception) {} }
}
fun parseModelFile(model: File, name: String, salvage: Boolean = false,
                   onChunk: ((Drawing) -> Unit)? = null): Drawing {
    RandomAccessFile(model, "r").use { raf ->
        val buf = raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())
        buf.order(java.nio.ByteOrder.LITTLE_ENDIAN)
        return DwgModelParser.parse(buf, name, salvage, onChunk)
    }
}

/**
 * فتح DXF تدفقيًا من ملف: لا readBytes ولا String كاملة ولا قائمة أزواج.
 * [onChunk] أول لقطة بعد 20k كيانًا ثم كل 50k؛ النهائية هي المعادة.
 * بلوغ سقف الكيانات يقتطع بسجل LIMIT_ENTITIES في Drawing.skipped
 * (وDrawing.truncated) بدل رفض الملف. يُستدعى على خيط خلفي، و[onChunk]
 * على الخيط نفسه فعلى المستدعي النقل لخيط الواجهة عند العرض.
 */
fun openDxfFile(file: File, name: String,
                charset: java.nio.charset.Charset = Charsets.UTF_8,
                onChunk: ((Drawing) -> Unit)? = null): Drawing =
    file.inputStream().buffered(1 shl 18).use {
        DxfParser.parseProgressive(it, name, charset, DxfParser.MAX_ENTITIES, onChunk)
    }
