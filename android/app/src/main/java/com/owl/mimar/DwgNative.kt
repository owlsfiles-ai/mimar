// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar

/**
 * جسر DWG الأصلي: LibreDWG 0.15 (GPL-3.0-or-later) داخل libmimar_dwg.so
 * (arm64-v8a فقط حاليًا، API 26+).
 *
 * 0.4.0 — قراءة مباشرة: dwg_read_file ثم تجوال كيانات LibreDWG وبثّ
 * نموذج ثنائي مدمج «MIM2» يفكّه DwgModelParser إلى كيانات Dxf.kt.
 * أُلغي مسار DWG->DXF النصي وحدّ مخرجه 64 MiB الذي أفشل ملفًا
 * حقيقيًا على الهاتف (DWG_OUT_TOO_BIG)؛ النموذج الثنائي أصغر
 * بأضعاف، وبلوغ أي حدّ معلن (إدخال 3 GiB متدفقًا لملف مؤقت، كيانات/نقاط/نص في
 * الجسر، توسّع في المحلل) يقتطع بسجل فقدان بدل رفض الملف.
 *
 * العزل والحدود — بصراحة: التحليل في عملية التطبيق نفسها لا منفصلة
 * بعد؛ محلل C على ملف غير موثوق قد يُسقط العملية إن انهار.
 * التخفيف: فحص ترويسة وحدود معلنة وأخطاء مشخصة مرحلة+errno.
 * قبل إعلان دعم DWG علنًا: عملية منفصلة :dwg وعينة قبول وفازينغ.
 *
 * الاستدعاء حاجب وثقيل: لا تستدعِه على خيط الواجهة، وسلسِله بقفل.
 * الربط الجاهز للواجهة في DwgOpen.kt: openDwgDrawing(bytes, name, cacheDir).
 */
object DwgNative {
    const val MAX_INPUT_BYTES: Long = 3L * 1024 * 1024 * 1024

    init {
        System.loadLibrary("mimar_dwg")
    }

    /**
     * يقرأ ملف DWG المؤقت في [tmpPath] ويعيد نموذج MIM2 الثنائي
     * (مواصفته في DwgModel.kt) شاملًا عدّاد تحذيرات LibreDWG
     * وسجل فقدان الكيانات المتجاوزة.
     * @throws IllegalArgumentException برمز مشخص DWG_*:stage=..:errno=..
     * @throws UnsatisfiedLinkError إن غابت المكتبة عن معمارية الجهاز.
     */
    external fun dwgToModelFile(inPath: String, outPath: String, maxModel: Long,
                                maxEmitted: Int, maxPoints: Int): Long
    /** كالسابق مع ملف نقاط تفتيش مرحلية (probe/read/tables/emit/blocks/done). */
    external fun dwgToModelFileDiag(inPath: String, outPath: String, maxModel: Long,
                                maxEmitted: Int, maxPoints: Int, diagPath: String): Long
    external fun setMemoryCapMb(mb: Int): Boolean
}
