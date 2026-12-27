// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import android.app.Service
import android.content.*
import android.os.*
import java.io.File
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicBoolean

/** سقوف محاولة تحليل واحدة؛ التدهور التدريجي عند موت العامل/مهلته. */
data class DwgCaps(val modelBytes: Long, val emitted: Int, val points: Int, val memMb: Int, val label: String)
fun dwgCapsFor(fileBytes: Long, attempt: Int): DwgCaps = when {
    attempt >= 2 -> DwgCaps(24L shl 20, 250_000, 1_000_000, 768, "minimal")
    attempt == 1 && fileBytes > 64L shl 20 ->
        DwgCaps(32L shl 20, 320_000, 1_200_000, 896, "large-reduced")
    attempt == 1 -> DwgCaps(48L shl 20, 500_000, 2_000_000, 1024, "reduced")
    fileBytes > 64L shl 20 -> DwgCaps(40L shl 20, 420_000, 2_200_000, 1024, "large-fast")
    else -> DwgCaps(96L shl 20, 900_000, 4_000_000, 1536, "full")
}

/** خدمة عملية منفصلة: انهيار LibreDWG/OOM يقتلها وحدها لا التطبيق.
 * 0.7.1: عمليتان متناوبتان (:dwg و:dwg2) ولا قتل ذاتي بعد فك الربط؛
 * كان مؤقّت القتل بعد onUnbind سباقًا قد يقتل ربطًا جديدًا على MIUI
 * فيظهر DWG_WORKER_DIED فورًا. العملية الدافئة أرخص وأثبت. */
open class DwgWorkerServiceBase : Service() {
    private val busy = AtomicBoolean(false)
    @Volatile private var bound = false
    @Volatile private var bindGen = 0
    private val handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            when (msg.what) {
                MSG_CANCEL -> { // إلغاء حقيقي أثناء native: العملية كلها تموت
                    Process.killProcess(Process.myPid()) }
                MSG_PARSE -> {
                    val reply = msg.replyTo; val data = msg.data
                    if (!busy.compareAndSet(false, true)) {
                        reply?.send(Message.obtain(null, MSG_ERROR).apply {
                            this.data = Bundle().apply { putString("error", "DWG_WORKER_BUSY") } })
                        return
                    }
                    Thread {
                        var err: String? = null; var len = -1L
                        val diag = data.getString("diag")?.let { File(it) }
                        fun stage(v: String) { try { diag?.appendText(
                            "stage=$v attempt=${data.getInt("attempt")} pid=${Process.myPid()} t=${System.currentTimeMillis()}\n") } catch (_: Exception) {} }
                        try {
                            stage("load")
                            val caps = dwgCapsFor(data.getLong("size"), data.getInt("attempt"))
                            stage("parse")
                            len = DwgNative.dwgToModelFileDiag(data.getString("in")!!,
                                data.getString("out")!!, caps.modelBytes, caps.emitted, caps.points,
                                diag?.absolutePath ?: "")
                            stage("done")
                        } catch (e: Throwable) { stage("error"); err = e.message ?: e.javaClass.simpleName }
                        busy.set(false)
                        try { reply?.send(Message.obtain(null,
                            if (err == null) MSG_DONE else MSG_ERROR).apply {
                            this.data = Bundle().apply {
                                putLong("len", len); putString("error", err ?: "") } }) }
                        catch (_: Exception) {}
                        // تبقى العملية دافئة: لا قتل بعد الفك إطلاقًا.
                    }.start()
                }
            }
        }
    }
    override fun onBind(intent: Intent?): IBinder { bound = true; bindGen++
        return Messenger(handler).binder }
    override fun onRebind(intent: Intent?) { bound = true; bindGen++ }
    override fun onUnbind(intent: Intent?): Boolean {
        bound = false
        // لا مؤقّت قتل: جيل خدمة معاد إنشاؤها قد يطابق جيلًا قديمًا فيقتل
        // عملية مربوطة فعلًا (موت فوري 0ث على MIUI). النظام يستعيد
        // العملية الخاملة عند ضغط الذاكرة، والإلغاء الصريح وحده يقتل.
        return true
    }
    companion object { const val MSG_PARSE = 1; const val MSG_CANCEL = 2
        const val MSG_DONE = 3; const val MSG_ERROR = 4 }
}
class DwgWorkerService : DwgWorkerServiceBase()
class DwgWorker2Service : DwgWorkerServiceBase()

/** معرّف مستخدم مضمّن في content URI من مستخدم/تطبيق مزدوج، أو null. */
fun crossUserIdOf(uriString: String): Int? =
    Regex("""^content://(\d+)@""").find(uriString)?.groupValues?.get(1)?.toIntOrNull()
fun isCrossUserUri(uriString: String, myUserId: Int): Boolean =
    crossUserIdOf(uriString)?.let { it != myUserId } == true
class CrossUserFileException : SecurityException("CROSS_USER_FILE")

/** عميل العامل: مهلة وإلغاء واسترداد بمحاولات متدهورة عند موت العملية. */
class DwgWorkerClient(context: Context) {
    private val ctx: Context = context.applicationContext
    @Volatile private var conn: ServiceConnection? = null
    @Volatile private var worker: Messenger? = null
    @Volatile private var cancelled = false
    @Volatile var lastStage: String = ""; private set
    @Volatile var lastPartial: Boolean = false; private set
    @Volatile var onStage: ((String) -> Unit)? = null
    fun cancel() { cancelled = true; killCurrent() }
    /** قتل حارس (مهلة/RSS) دون إلغاء المستخدم: التدهور التالي يستمر. */
    private fun killCurrent() {
        try { worker?.send(Message.obtain(null, DwgWorkerServiceBase.MSG_CANCEL)) } catch (_: Exception) {}
        unbind()
    }
    private fun unbind(captured: ServiceConnection? = conn) {
        // Android يوجب الفك حتى لو أعاد bindService false؛ captured يمنع
        // فك اتصال محاولة أحدث عند سباق إلغاء/إعادة محاولة.
        captured?.let { try { ctx.unbindService(it) } catch (_: Exception) {} }
        if (conn === captured) { conn = null; worker = null }
    }
    /** حاجب: يُستدعى على خيط خلفي. يعيد ملف النموذج الجاهز للفك mmap. */
    @Volatile var onProgress: ((Long) -> Unit)? = null
    /**
     * مهلة المحاولة الأولى تتناسب مع الحجم إن لم تُمرر: ملف 217MB يحتاج
     * قراءة LibreDWG كاملة قبل أي بث، ومهلة 60s ثابتة كانت تقتله ثم
     * تعيد المحاولة بسقوف أصغر لكن بكلفة القراءة نفسها فتموت مجددًا.
     * 60s أساس + ثانية لكل 2MB بسقف 300s للمحاولة.
     */
    fun parseToModel(input: File, modelOut: File, timeoutMs: Long = 0): File {
        val timeoutMs = if (timeoutMs > 0) timeoutMs else
            (60_000L + input.length() / (2L shl 20) * 1000L).coerceAtMost(300_000L)
        cancelled = false; lastPartial = false; lastStage = ""
        var lastErr: Throwable? = null
        // ثلاث محاولات متناوبة العمليتين بسقوف متدهورة ومهلة كلية قصيرة
        val attempts = 0..2
        val diag = File(modelOut.parentFile, modelOut.name + ".diag")
        for (attempt in attempts) {
            if (cancelled) throw CancellationException()
            try {
                runAttempt(input, modelOut, attempt,
                    if (attempt == 0) timeoutMs else timeoutMs * 2 / 3, diag)
                if (modelOut.length() > 32) return modelOut
                lastErr = IllegalArgumentException("DWG_MODEL_EMPTY:attempt=$attempt")
            } catch (e: CancellationException) { throw e }
              catch (e: Throwable) {
                lastErr = e
                // خطأ ملف حقيقي لا يفيد معه التدهور؛ الموت/المهلة/الذاكرة فقط
                val m = e.message ?: ""
                // إنقاذ فوري: مات أثناء البث والنموذج المرحلي مكتوب ومفرّغ
                // دوريًا وعدّاداته مرقّعة؛ إعادة المحاولة ستصطدم بالكيان نفسه.
                if (modelOut.length() > 65_536 &&
                    (lastStage.startsWith("emit") || lastStage.startsWith("blocks"))) {
                    lastPartial = true; return modelOut }
                if (attempt == attempts.last && m.contains("DWG_WORKER_BIND") &&
                    input.length() <= 48L * 1024 * 1024) {
                    // بديل أخير مشخص: تحليل داخل العملية بسقوف مخفضة،
                    // للملفات الصغيرة فقط، بدل فشل كلي بسبب ربط النظام.
                    val caps = dwgCapsFor(input.length(), 2)
                    DwgNative.dwgToModelFile(input.absolutePath,
                        modelOut.absolutePath, caps.modelBytes, caps.emitted, caps.points)
                    if (modelOut.length() > 32) return modelOut
                }
                if (m.contains("DWG_WORKER_BUSY")) Thread.sleep(800)
                if (!m.contains("WORKER") && !m.contains("DWG_MEM") &&
                    !m.contains("DWG_MODEL_FILE")) throw e
                if (attempt < attempts.last)
                    try { modelOut.delete() } catch (_: Exception) {}
            }
        }
        if (modelOut.length() > 65_536 &&
            (lastStage.startsWith("emit") || lastStage.startsWith("blocks"))) {
            lastPartial = true; return modelOut }
        throw IllegalStateException("DWG_WORKER_FAILED:stage=$lastStage:size=${input.length()}", lastErr)
    }
    private fun rssCapKb(): Long {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
        return (mi.totalMem * 0.35 / 1024).toLong().coerceIn(640L * 1024, 1792L * 1024)
    }
    private fun workerRssKb(): Long {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val pid = am.runningAppProcesses?.firstOrNull {
            it.processName.endsWith(":dwg") || it.processName.endsWith(":dwg2") }?.pid ?: return 0
        return try {
            java.io.File("/proc/$pid/status").readLines()
                .firstOrNull { it.startsWith("VmRSS:") }
                ?.filter { it.isDigit() }?.toLong() ?: 0
        } catch (_: Exception) { 0 }
    }
    /** آخر مرحلة من ملف التشخيص بقراءة ذيله فقط لا كله كل مرة. */
    private fun readDiagStage(diag: File): String? = try {
        java.io.RandomAccessFile(diag, "r").use { raf ->
            val len = raf.length(); if (len == 0L) return null
            val from = maxOf(0L, len - 4096)
            raf.seek(from)
            val buf = ByteArray((len - from).toInt()); raf.readFully(buf)
            String(buf, Charsets.UTF_8).lines().lastOrNull { it.isNotBlank() }
                ?.substringAfter("stage=", "")?.substringBefore(' ')
                ?.ifEmpty { null } }
    } catch (_: Exception) { null }
    private fun runAttempt(input: File, modelOut: File, attempt: Int, timeoutMs: Long, diag: File) {
        val latch = CountDownLatch(1)
        val resultErr = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val doneFlag = AtomicBoolean(false)
        val replyHandler = object : Handler(Looper.getMainLooper()) {
            override fun handleMessage(msg: Message) {
                if (msg.what == DwgWorkerServiceBase.MSG_ERROR)
                    resultErr.set(msg.data?.getString("error") ?: "DWG_WORKER_ERROR")
                else doneFlag.set(true)
                latch.countDown()
            }
        }
        val connected = CountDownLatch(1)
        val c = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (conn === this) worker = Messenger(binder); connected.countDown() }
            override fun onServiceDisconnected(name: ComponentName?) {
                if (conn === this && !doneFlag.get()) { worker = null
                    resultErr.set("DWG_WORKER_DIED") }
                latch.countDown(); connected.countDown() }
            override fun onBindingDied(name: ComponentName?) {
                if (conn === this && !doneFlag.get()) { worker = null
                    resultErr.set("DWG_WORKER_DIED") }
                latch.countDown(); connected.countDown() }
            override fun onNullBinding(name: ComponentName?) {
                if (conn === this) resultErr.set("DWG_WORKER_NULL")
                latch.countDown(); connected.countDown() }
        }
        conn = c
        // تناوب عمليتين: موت/خنق إعادة تشغيل إحداهما على MIUI لا يحبس
        // المحاولة التالية في العملية نفسها.
        val svc = if (attempt % 2 == 0) DwgWorkerService::class.java
                  else DwgWorker2Service::class.java
        val intent = Intent(ctx, svc).setPackage(ctx.packageName)
        var boundOk = false
        // اتصال جديد لكل محاولة ربط وفك الفاشل فورًا: إعادة استعمال
        // ServiceConnection نفسه بعد false تسمّم التسجيل على Android 15.
        for (i in 0 until 20) {
            if (cancelled) throw CancellationException()
            boundOk = try { ctx.bindService(intent, c,
                Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT) }
                catch (_: Exception) { false }
            if (boundOk) break
            try { ctx.unbindService(c) } catch (_: Exception) {}
            Thread.sleep(300)
        }
        if (!boundOk) {
            throw IllegalStateException("DWG_WORKER_BIND:stage=bind:attempt=$attempt") }
        try {
            if (!connected.await(20, TimeUnit.SECONDS))
                throw IllegalStateException("DWG_WORKER_CONNECT_TIMEOUT:stage=connect:attempt=$attempt")
            try { diag.writeText("stage=bind attempt=$attempt\n") } catch (_: Exception) {}
            val msg = Message.obtain(null, DwgWorkerServiceBase.MSG_PARSE).apply {
                replyTo = Messenger(replyHandler)
                data = Bundle().apply {
                    putString("in", input.absolutePath); putString("out", modelOut.absolutePath)
                    putString("diag", diag.absolutePath)
                    putLong("size", input.length()); putInt("attempt", attempt) }
            }
            worker?.send(msg) ?: throw IllegalStateException("DWG_WORKER_DIED")
            val deadline = System.currentTimeMillis() + timeoutMs
            val rssCapKb = rssCapKb()
            var overSamples = 0; var lastRssCheck = 0L
            val tStart = System.currentTimeMillis(); var lastProg = 0L
            while (!latch.await(200, TimeUnit.MILLISECONDS)) {
                val el = System.currentTimeMillis() - tStart
                if (el - lastProg >= 500) { lastProg = el; onProgress?.invoke(el)
                    readDiagStage(diag)?.let {
                        if (it != lastStage) { lastStage = it; onStage?.invoke(it) } } }
                // حارس RSS كل ثانية لا كل 200ms: runningAppProcesses نداء
                // Binder مكلف نسبيًا ولا حاجة له بهذا التكرار.
                if (el - lastRssCheck >= 1000) { lastRssCheck = el
                    val rss = workerRssKb()
                    if (rss > rssCapKb) { if (++overSamples >= 2) {
                        killCurrent(); throw IllegalStateException("DWG_WORKER_RSS_LIMIT:${rss / 1024}MB") } }
                    else overSamples = 0 }
                if (cancelled) { killCurrent(); throw CancellationException() }
                if (System.currentTimeMillis() > deadline) {
                    killCurrent(); throw IllegalStateException("DWG_WORKER_TIMEOUT") }
            }
            readDiagStage(diag)?.let { lastStage = it }
            if (cancelled) throw CancellationException()
            resultErr.get()?.let { throw IllegalStateException(it) }
        } finally { unbind(c) }
    }
}
