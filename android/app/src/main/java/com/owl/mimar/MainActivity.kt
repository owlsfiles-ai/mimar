// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import android.app.*
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.widget.*

class MainActivity : Activity() {
    override fun attachBaseContext(base: android.content.Context) {
        // الافتراضي تلقائي: لغة الجهاز إن دعمناها وإلا الإنجليزية؛
        // واليدوي المحفوظ يتقدّم. نطبّق دائمًا حتى لا تتسرّب لغة جهاز
        // غير مدعومة إلى اتجاه التخطيط أو تنسيق الأرقام.
        val saved = base.getSharedPreferences("mimar", MODE_PRIVATE).getString("lang", null)
        Numerals.eastern = Numerals.resolve(
            base.getSharedPreferences("mimar", MODE_PRIVATE).getString("numerals", null)) == Numerals.EASTERN
        val device = base.resources.configuration.locales.let { list ->
            (0 until list.size()).map { list[it].toLanguageTag() } }
        val code = LangChoice.resolve(saved, device)
        val loc = java.util.Locale.forLanguageTag(code); java.util.Locale.setDefault(loc)
        val cfg = android.content.res.Configuration(base.resources.configuration)
        cfg.setLocale(loc); cfg.setLayoutDirection(loc)
        super.attachBaseContext(base.createConfigurationContext(cfg)) }

    private fun aiProviderLabel(p: AiProvider): String = when (p.id) {
        "ollama" -> "Ollama (" + S("ai_prov_local") + ")"
        "lmstudio" -> "LM Studio (" + S("ai_prov_local") + ")"
        "custom" -> S("ai_prov_custom")
        "manual" -> S("ai_prov_manual")
        else -> p.name
    }
    private fun markKindLabel(kind: String): String = when (kind) {
        "line" -> S("tool_line")
        "circle" -> S("tool_circle")
        "rect" -> S("tool_rect")
        "free" -> S("tool_free")
        "text" -> S("tool_text")
        "note" -> S("tool_note")
        "dim" -> S("tool_dim")
        "dimlin" -> S("tool_dimlin")
        "dimcoord" -> S("tool_dimcoord")
        "leader" -> S("tool_leader")
        "revcloud" -> S("tool_revcloud")
        else -> kind
    }
    fun S(name: String, vararg args: Any): String {
        val id = resources.getIdentifier(name, "string", packageName)
        val raw = if (id != 0) getString(id) else name
        return Numerals.apply(if (args.isEmpty()) raw else String.format(java.util.Locale.getDefault(), raw, *args)) }
    private val prefs get() = getSharedPreferences("mimar", MODE_PRIVATE)
    private lateinit var canvas: CadView
    private lateinit var canvas2: CadView
    private lateinit var status: TextView
    private lateinit var toolsRow: LinearLayout
    private var dual = false
    private val thumbCache = LinkedHashMap<String, android.graphics.Bitmap>()
    // رمز جيل لكل لوحة: فتح أحدث يبطل نتيجة فتح أبطأ سابق (لا كتابة فوق الأحدث)
    private val genCanvas = LoadGeneration()
    private val genCanvas2 = LoadGeneration()
    // تسلسل التحليل/التحويل الثقيل: ذاكرة محدودة وعدّاد تحذيرات الجسر مشترك
    private val parseLock = Any()
    @Volatile private var dwgClient: DwgWorkerClient? = null
    private var currentKey: String? = null // uri الملف الحالي أو "sample" للحفظ التلقائي
    private val tabButtons = ArrayList<LabeledButton>()
    private val toolButtons = HashMap<Tool, LabeledButton>()
    private var undoBtn: IconButton? = null; private var redoBtn: IconButton? = null
    private var dualBtn: IconButton? = null
    private var fitBtn: IconButton? = null; private var searchBtn: IconButton? = null
    /** أزرار إجراءات التبويب الحالي بمفتاح تسميتها، لتحديث تفعيلها/تعطيلها. */
    private val actionBtns = HashMap<String, LabeledButton>()
    private var promptCancel: IconButton? = null; private var promptFinish: IconButton? = null
    private lateinit var promptBar: LinearLayout
    private lateinit var promptText: TextView
    private lateinit var dynInput: EditText
    private lateinit var dynApply: IconButton
    private var currentTab = 1
    private var rootView: View? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        // ترحيل فوري لأي مفتاح API من إصدار سابق إلى ملف المفاتيح المستثنى
        // من النسخ الاحتياطي (لا انتظار فتح حوار الذكاء الاصطناعي).
        if (prefs.contains(AiKeyStore.PREF_LEGACY) || prefs.contains(AiKeyStore.PREF_ENC)) {
            val secret = AiKeyStore.secrets(this)
            if (secret.contains(AiKeyStore.PREF_LEGACY)) AiKeyStore.load(secret)
        }
        // مسح بقايا ملفات مؤقتة من فتح سابق قُتل (حتى 3GB)
        Thread { try { cacheDir.listFiles()?.forEach {
            if (it.name.startsWith("mimar-")) it.delete() } } catch (_: Exception) {} }.start()
        super.onCreate(savedInstanceState)
        // edge-to-edge مفروض بـ targetSdk 35 (أندرويد 15): نفعّله صراحة في كل
        // الإصدارات ونحمي المحتوى بحشوة insets، بدل وقوعه تحت الشريطين
        @Suppress("DEPRECATION") // لونا الشريطين لما قبل 35؛ بعده خلفية الجذر تظهر
        runCatching { window.statusBarColor = Theme.emeraldDeep
            window.navigationBarColor = Theme.surface }
            .onFailure { android.util.Log.w("Mimar", "bar colors", it) }
        // لا applyEdgeToEdge هنا: على MIUI يكون DecorView غير منشأ بعد فينهار
        // window.insetsController بـNPE عند الإقلاع (0.4.0). يُستدعى بعد
        // setContentView ويؤجَّل داخليًا إلى decorView.post.
        if (prefs.getBoolean("keep_screen", false)) runCatching {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            background = rootBackground() }
        // كل الشاشات والأشرطة العائمة وأزرار التكبير داخل هذا الجذر، فحشوته
        // بحدود الحالة/التنقل/النتوء/المفاتيح تحميها كلها في كل اتجاه
        root.applySystemBarPadding(includeIme = true)
        rootView = root
        // ---- شريط علوي رفيع: هوية + أيقونات متجهية ----
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL; background = gradientBar()
            setPadding(dp(12f), dp(8f), dp(6f), dp(8f)) }
        val logo = FrameLayout(this).apply {
            background = rounded(Color.argb(46, 232, 197, 110), dp(11f), Color.argb(120, 232, 197, 110), dp(1f))
            addView(IconView(this@MainActivity, Icon.LOGO, Theme.gold),
                FrameLayout.LayoutParams(dp(24f), dp(24f), Gravity.CENTER))
            layoutParams = LinearLayout.LayoutParams(dp(36f), dp(36f)) }
        top.addView(logo)
        val title = TextView(this).apply { text = S("app_name"); textSize = 18f
            setTextColor(Theme.text); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(10f), 0, dp(6f), 0); maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        top.addView(title)
        fun topBtn(icon: Icon, desc: String, act: () -> Unit): IconButton {
            val b = IconButton(this, icon, desc)
            b.layoutParams = LinearLayout.LayoutParams(dp(42f), dp(44f))
            b.setOnClickListener { act() }; top.addView(b); return b }
        topBtn(Icon.MENU, S("menu_word")) { menuDialog() }
        fitBtn = topBtn(Icon.FIT, S("fit")) { canvas.fit(); if (dual) canvas2.fit() }
        fitBtn?.setOnLongClickListener { canvas.fit(all = true)
            if (dual) canvas2.fit(all = true); toast(S("fit_all")); true }
        searchBtn = topBtn(Icon.SEARCH, S("search")) { searchDialog() }
        dualBtn = topBtn(Icon.DUAL, S("dual_off")) { toggleDual() }
        undoBtn = topBtn(Icon.UNDO, S("undo")) { canvas.undo() }
        redoBtn = topBtn(Icon.REDO, S("redo")) { canvas.redo() }
        // ---- شريط حالة أنيق ----
        val statusBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(Theme.surface)
            setPadding(dp(14f), dp(6f), dp(14f), dp(6f)) }
        statusBar.addView(View(this).apply { background = rounded(Theme.gold, dp(3f))
            layoutParams = LinearLayout.LayoutParams(dp(6f), dp(6f)).apply { marginEnd = dp(8f) } })
        status = TextView(this).apply { text = S("hint_open"); textSize = 12.5f
            setTextColor(Theme.muted); maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        statusBar.addView(status)
        val cmdBtn = IconButton(this, Icon.COMMAND, S("cmd_palette"))
        cmdBtn.layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
            .apply { marginStart = dp(6f) }
        cmdBtn.setOnClickListener { commandPalette() }
        statusBar.addView(cmdBtn)
        canvas = CadView(this) { status.text = it }
        canvas2 = CadView(this) { status.text = it }
        canvas.onHistoryChanged = { refreshHistory() }
        canvas.onMarksChanged = { autosaveMarks(); refreshToolStates() }
        canvas.onSelectionChanged = { refreshToolStates() }
        val live: (String?) -> Unit = { v -> if (v != null) status.text = v }
        canvas.onLiveValue = live; canvas2.onLiveValue = live
        val describer: (Ent) -> String = { e -> e.describeWith { k, a -> S(k, *a) } }
        canvas.describeEnt = describer; canvas2.describeEnt = describer
        status.setOnClickListener { if (opening) { cancelOpen = true; dwgClient?.cancel(); toast(S("cancel")) }
            else lossDialog() }
        applySettings()
        // ---- لوحة رسم كبطاقة مستديرة مرتفعة ----
        fun stageCard(cv: CadView): FrameLayout {
            val card = FrameLayout(this).apply {
                background = rounded(Theme.canvasBg, dp(18f), Theme.stroke, dp(1f))
                elevation = dp(6f).toFloat(); clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(v: View, o: Outline) =
                        o.setRoundRect(0, 0, v.width, v.height, dp(18f).toFloat()) } }
            card.addView(cv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT))
            // أزرار تكبير/تصغير/ملاءمة ظاهرة دائمًا على اللوحة (لا قرص فقط)
            val zoomCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
                background = rounded(Color.argb(215, 13, 33, 28), dp(16f), Theme.stroke, dp(1f))
                elevation = dp(4f).toFloat(); setPadding(dp(2f), dp(2f), dp(2f), dp(2f)) }
            fun zoomBtn(icon: Icon, desc: String, act: () -> Unit): IconButton {
                val b = IconButton(this, icon, desc)
                b.layoutParams = LinearLayout.LayoutParams(dp(48f), dp(48f))
                b.setOnClickListener { act() }; zoomCol.addView(b); return b }
            val plus = zoomBtn(Icon.PLUS, S("zoom_in")) { cv.zoomBy(2.0) }
            val fitB = zoomBtn(Icon.FIT, S("fit")) { cv.fit() }
            fitB.setOnLongClickListener { cv.fit(all = true); toast(S("fit_all")); true }
            val minus = zoomBtn(Icon.MINUS, S("zoom_out")) { cv.zoomBy(0.5) }
            fun refreshZoom() { plus.isEnabled = cv.canZoomIn()
                minus.isEnabled = cv.canZoomOut(); fitB.isEnabled = cv.drawing != null }
            cv.onViewChanged = { refreshZoom(); if (cv === canvas) refreshToolStates() }
            refreshZoom()
            card.addView(zoomCol, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.BOTTOM).apply {
                setMargins(dp(10f), dp(10f), dp(10f), dp(10f)) })
            return card }
        val card1 = stageCard(canvas); val card2 = stageCard(canvas2)
        card2.visibility = View.GONE
        val stage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            setPadding(dp(10f), dp(10f), dp(10f), dp(8f)) }
        stage.addView(card1, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        stage.addView(card2, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            .apply { topMargin = dp(8f) })
        dualCard = card2
        // ---- شريط أدوات سفلي + تبويبات ----
        toolsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10f), dp(6f), dp(10f), dp(4f)) }
        val toolsScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false
            isFillViewport = true
            setBackgroundColor(Theme.surface); addView(toolsRow) }
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Theme.surface)
            setPadding(dp(6f), dp(4f), dp(6f), dp(6f)) }
        val tabDefs = listOf(Triple("tab_dim", 0, Icon.DIM), Triple("measure", 1, Icon.RULER),
            Triple("layers", 2, Icon.LAYERS), Triple("tab_edit", 3, Icon.PENCIL),
            Triple("tab_draw", 4, Icon.FREE), Triple("tab_note", 5, Icon.NOTE))
        for ((key, idx, icon) in tabDefs) {
            val b = LabeledButton(this, icon, S(key))
            b.layoutParams = LinearLayout.LayoutParams(0, dp(58f), 1f)
                .apply { setMargins(dp(2f), 0, dp(2f), 0) }
            b.setOnClickListener { showTools(idx) }
            tabButtons.add(b); tabs.addView(b) }
        promptBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(Theme.surface)
            setPadding(dp(14f), dp(5f), dp(8f), dp(5f)); visibility = View.GONE }
        promptText = TextView(this).apply { textSize = 12.5f; setTextColor(Theme.gold)
            maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
        promptBar.addView(promptText)
        dynInput = EditText(this).apply {
            hint = S("dyn_hint"); textSize = 14f; setTextColor(Theme.text)
            setHintTextColor(Theme.faint); maxLines = 1
            background = rounded(Theme.surface2, dp(12f), Theme.stroke, dp(1f))
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            layoutParams = LinearLayout.LayoutParams(dp(138f), ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = dp(8f) }
            setOnEditorActionListener { _, _, _ -> applyDynamic(); true }
            setOnKeyListener { _, code, ev ->
                if (code == KeyEvent.KEYCODE_ENTER && ev.action == KeyEvent.ACTION_DOWN) {
                    applyDynamic(); true } else false } }
        promptBar.addView(dynInput)
        dynApply = IconButton(this, Icon.CHECK, S("done")).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
                .apply { marginStart = dp(4f) }
            isEnabled = false
            setOnClickListener { applyDynamic() } }
        promptBar.addView(dynApply)
        dynInput.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(t: Editable?) {
                val ok = !t.isNullOrBlank()
                dynApply.isEnabled = ok; dynApply.selectedUi = ok }
            override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {} })
        // إتمام مساحة ظاهر (بدل لمس النقطة الأولى فقط) + إلغاء خطوة/أداة
        promptFinish = IconButton(this, Icon.AREA, S("tool_area")).apply {
            selectedUi = true
            layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
                .apply { marginStart = dp(4f) }
            visibility = View.GONE
            setOnClickListener { canvas.finishArea(); refreshPrompt() } }
        promptBar.addView(promptFinish)
        promptCancel = IconButton(this, Icon.CLOSE, S("cancel")).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
                .apply { marginStart = dp(2f) }
            setOnClickListener { canvas.cancelStep(); refreshPrompt() } }
        promptBar.addView(promptCancel)
        canvas.onPromptChanged = { refreshPrompt() }
        canvas.snapLabelFor = { S("snap_" + it.name.lowercase(java.util.Locale.ROOT)) }
        canvas2.snapLabelFor = canvas.snapLabelFor
        root.addView(top); root.addView(hairline()); root.addView(statusBar)
        root.addView(stage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(hairline()); root.addView(promptBar)
        root.addView(hairline()); root.addView(toolsScroll)
        root.addView(hairline()); root.addView(tabs)
        setContentView(root)
        applyEdgeToEdge()
        showTools(1); refreshHistory()
        val startUri = intent?.data
        var savedUri = prefs.getString("autosave_uri", null)
        // ملف مستخدم مزدوج محفوظ من جلسة سابقة: يُمسح قبل أي resolve
        if (savedUri != null && isCrossUserUri(savedUri, android.os.Process.myUid() / 100000)) {
            prefs.edit().remove("autosave_uri").apply(); savedUri = null }
        when {
            startUri != null -> readUri(startUri, canvas)
            // استعادة بعد انهيار/إعادة إنشاء: آخر ملف بعلاماته المحفوظة تلقائيًا
            savedUri != null && savedUri != "sample" -> readUri(Uri.parse(savedUri), canvas)
            else -> openSample()
        }
    }
    private var dualCard: FrameLayout? = null
    /** يُستدعى فقط بعد setContentView، وكل لمس لـDecorView/InsetsController
     *  مؤجل إلى post بعد الالتصاق ومحمي: على MIUI كان getWindowInsetsController
     *  ينهار بـNPE لأن DecorView الداخلي لم يُنشأ بعد (انهيار إقلاع 0.4.0).
     *  فشل المظهر وحده لا يجوز أن يقتل الإقلاع؛ حشوة insets على الجذر تبقى
     *  هي الحماية الفعلية لحدود الشاشة. */
    @Suppress("DEPRECATION") // setDecorFitsSystemWindows مهجور في 35 لأنه مفروض، ويلزم قبلها
    private fun applyEdgeToEdge() {
        if (Build.VERSION.SDK_INT >= 28) {
            runCatching {
                val lp = window.attributes
                lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                window.attributes = lp
            }
        }
        // setContentView أنشأ Decor: هذا آمن متزامنًا ويمنع قفزة إطار أول
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            window.setDecorFitsSystemWindows(false) }
            .onFailure { android.util.Log.w("Mimar", "decorFits", it) }
        val decor = runCatching { window.decorView }.getOrNull() ?: return
        decor.post {
            if (isFinishing || isDestroyed) return@post
            runCatching {
                if (Build.VERSION.SDK_INT >= 30) {
                    // خلفية داكنة خلف الشريطين: أيقونات ساعة/بطارية/شبكة فاتحة
                    window.insetsController?.setSystemBarsAppearance(0,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
                } else {
                    @Suppress("DEPRECATION")
                    decor.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                        View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                }
            }.onFailure { android.util.Log.w("Mimar", "insets appearance", it) }
            rootView?.requestApplyInsets()
        }
    }
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // تدوير بلا إعادة إنشاء (configChanges): أعد حساب حشوة الشريطين فورًا
        rootView?.requestApplyInsets()
    }
    private fun refreshHistory() {
        undoBtn?.isEnabled = canvas.canUndo(); redoBtn?.isEnabled = canvas.canRedo()
        refreshToolStates() }
    /** حالة كل زر ظاهرة: لا زر ميت — ما لا ينطبق الآن معطّل باهت. */
    private fun refreshToolStates() {
        if (!::canvas.isInitialized) return
        val hasDrawing = canvas.drawing != null
        val hasMark = canvas.selectedMark() != null
        val hasSel = hasMark || canvas.selectedEnt != null
        fitBtn?.isEnabled = hasDrawing; searchBtn?.isEnabled = hasDrawing
        for ((key, b) in actionBtns) b.isEnabled = when (key) {
            "undo" -> canvas.canUndo(); "redo" -> canvas.canRedo()
            "clear_marks", "save_marks" -> canvas.overlays.isNotEmpty()
            "move_word", "copy_word", "rotate_word", "scale_word", "mirror_word",
            "offset_word", "trim_end", "edit_text", "delete_mark" -> hasMark
            "properties" -> hasSel || hasDrawing
            "layers", "layouts_word", "all_on", "all_off", "tool_xy",
            "search", "export_word" -> hasDrawing
            else -> true }
        promptFinish?.visibility =
            if (canvas.canFinishArea()) View.VISIBLE else View.GONE }
    // ---------- مكوّنات حوارات موحدة ----------
    private fun AlertDialog.styled(): AlertDialog { show()
        getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(Theme.gold)
        getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(Theme.muted)
        getButton(AlertDialog.BUTTON_NEUTRAL)?.setTextColor(Theme.teal)
        constrainToSafeArea()
        return this }
    /** الحوار نافذة مستقلة: يُسقَّف حجمه بمنطقة الأمان ويتمركز فيها، فلا عنوان
     *  ولا أزرار تحت شريط الحالة/التنقل ولو أفقيًا أو بشاشة مقسومة. */
    private fun AlertDialog.constrainToSafeArea() {
        val w = window ?: return
        val decor = w.decorView
        decor.post {
            val actDecor = this@MainActivity.window.decorView
            val wi = actDecor.rootWindowInsets
            val insets = if (wi != null) windowSafeInsets(wi, false) else SafeInsets()
            val screenW = if (actDecor.width > 0) actDecor.width
                else resources.displayMetrics.widthPixels
            val screenH = if (actDecor.height > 0) actDecor.height
                else resources.displayMetrics.heightPixels
            val (maxW, maxH) = dialogSafeMax(screenW, screenH, insets, dp(16f))
            val lp = w.attributes; var changed = false
            if (lp.gravity != Gravity.CENTER) { lp.gravity = Gravity.CENTER; changed = true }
            if (maxW > 0 && decor.width > maxW) { lp.width = maxW; changed = true }
            if (maxH > 0 && decor.height > maxH) { lp.height = maxH; changed = true }
            val (ox, oy) = dialogCenterOffset(insets)
            if (lp.x != ox || lp.y != oy) { lp.x = ox; lp.y = oy; changed = true }
            if (changed) w.attributes = lp
        }
    }
    /** ارتفاع قائمة حوار (بحث/مكتبة): 430dp عموديًا، وينكمش أفقيًا بدل الخروج
     *  تحت الشريطين؛ المحجوز للعنوان والبحث والأزرار. */
    private fun dialogListHeightPx(): Int {
        val decor = window.decorView
        val wi = decor.rootWindowInsets
        val insets = if (wi != null) windowSafeInsets(wi, false) else SafeInsets()
        val safeH = (if (decor.height > 0) decor.height
            else resources.displayMetrics.heightPixels) - insets.top - insets.bottom
        return dialogListHeight(safeH, dp(196f), dp(430f), dp(120f))
    }
    private fun styledInput(hint: String = "", initial: String = "") = EditText(this).apply {
        this.hint = hint; setText(initial); textSize = 15f; setTextColor(Theme.text)
        setHintTextColor(Theme.faint); background = rounded(Theme.surface2, dp(14f), Theme.stroke, dp(1f))
        setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(4f), dp(6f), dp(4f), dp(6f)) } }
    /** صف قائمة حديث: شارة أيقونة + تسمية + عنصر ختامي اختياري. */
    private fun menuRow(icon: Icon, label: String, trailing: View? = null,
                        act: (() -> Unit)? = null): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            background = ripple(Color.TRANSPARENT, 16f); isClickable = act != null
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT) }
        row.addView(iconBadge(icon))
        row.addView(TextView(this).apply { text = label; textSize = 15.5f
            setTextColor(Theme.text); setPadding(dp(12f), 0, dp(8f), 0); maxLines = 2
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) })
        if (trailing != null) row.addView(trailing)
        if (act != null) row.setOnClickListener { act() }
        return row }
    private fun dialogScroll(content: LinearLayout) = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        content.setPadding(dp(10f), dp(6f), dp(10f), dp(6f)); addView(content) }
    private fun showTools(idx: Int) {
        currentTab = idx
        tabButtons.forEachIndexed { i, b -> b.selectedUi = i == idx }
        toolsRow.removeAllViews(); toolButtons.clear(); actionBtns.clear()
        fun toolBtn(labelKey: String, icon: Icon, act: () -> Unit): LabeledButton {
            val b = LabeledButton(this, icon, S(labelKey))
            b.layoutParams = LinearLayout.LayoutParams(dp(70f), dp(62f))
                .apply { marginEnd = dp(6f) }
            b.setOnClickListener { act() }; toolsRow.addView(b); return b }
        fun add(labelKey: String, icon: Icon, tool: Tool) {
            val b = toolBtn(labelKey, icon) { }
            toolButtons[tool] = b; b.selectedUi = canvas.tool == tool }
        fun btn(labelKey: String, icon: Icon, act: () -> Unit) {
            actionBtns[labelKey] = toolBtn(labelKey, icon, act) }
        when (idx) {
            0 -> { add("tool_dim", Icon.DIM, Tool.DIM); add("tool_dimlin", Icon.DIM, Tool.DIM_LINEAR)
                   add("tool_dist", Icon.DIST, Tool.DIST); add("tool_angle", Icon.ANGLE, Tool.ANGLE)
                   add("tool_radius", Icon.RADIUS, Tool.RADIUS); add("tool_coord", Icon.COORD, Tool.COORD)
                   add("tool_dimarc", Icon.DIM, Tool.DIM_ARC)
                   add("tool_dimdia", Icon.CIRCLE, Tool.DIM_DIAMETER)
                   add("tool_dimcoord", Icon.COORD, Tool.DIM_COORD)
                   btn("tool_xy", Icon.XY) { xyDialog() } }
            1 -> { add("tool_dist", Icon.DIST, Tool.DIST); add("tool_angle", Icon.ANGLE, Tool.ANGLE)
                   add("tool_area", Icon.AREA, Tool.AREA)
                   add("tool_perimeter", Icon.PERIMETER, Tool.PERIMETER)
                   add("tool_radius", Icon.RADIUS, Tool.RADIUS)
                   add("tool_coord", Icon.COORD, Tool.COORD); btn("tool_xy", Icon.XY) { xyDialog() } }
            2 -> { btn("layers", Icon.LAYERS) { layersDialog() }
                   btn("layouts_word", Icon.LAYOUTS) { layoutsDialog() }
                   btn("properties", Icon.PROPS) { propertiesDialog() }
                   btn("all_on", Icon.EYE) { canvas.allLayers(true) }
                   btn("all_off", Icon.EYE_OFF) { canvas.allLayers(false) } }
            3 -> { val sel = toolBtn("select_mark", Icon.SELECT) { }
                   toolButtons[Tool.NONE] = sel; sel.selectedUi = canvas.tool == Tool.NONE
                   btn("properties", Icon.PROPS) { propertiesDialog() }
                   btn("move_word", Icon.MOVE) { moveMark() }
                   btn("copy_word", Icon.COPY) { copyMark() }
                   btn("rotate_word", Icon.ROTATE) { rotateMark() }
                   btn("scale_word", Icon.SCALE) { scaleMark() }
                   btn("mirror_word", Icon.MIRROR) { mirrorMark() }
                   btn("offset_word", Icon.OFFSET) { offsetMark() }
                   btn("trim_end", Icon.TRIM) { trimMark() }
                   btn("edit_text", Icon.EDIT_TEXT) { editMarkText() }
                   btn("delete_mark", Icon.DELETE) { withMark { canvas.deleteSelected() } }
                   btn("undo", Icon.UNDO) { canvas.undo() }; btn("redo", Icon.REDO) { canvas.redo() }
                   btn("clear_marks", Icon.CLEAR) { clearMarks() }
                   btn("save_marks", Icon.SAVE) { saveOverlay() } }
            4 -> { add("tool_line", Icon.LINE, Tool.DRAW_LINE)
                   add("tool_circle", Icon.CIRCLE, Tool.DRAW_CIRCLE)
                   add("tool_rect", Icon.RECT, Tool.DRAW_RECT)
                   add("tool_free", Icon.FREE, Tool.FREEHAND)
                   val tb = toolBtn("tool_text", Icon.TEXT) { }
                   toolButtons[Tool.DRAW_TEXT] = tb
                   tb.selectedUi = canvas.tool == Tool.DRAW_TEXT }
            else -> { val nb = toolBtn("tool_note", Icon.NOTE) { }
                   toolButtons[Tool.NOTE] = nb; nb.selectedUi = canvas.tool == Tool.NOTE
                   add("tool_free", Icon.FREE, Tool.FREEHAND); add("tool_dim", Icon.DIM, Tool.DIM)
                   add("tool_leader", Icon.NOTE, Tool.LEADER)
                   add("tool_revcloud", Icon.FREE, Tool.REVCLOUD)
                   btn("search", Icon.SEARCH) { searchDialog() }
                   btn("export_word", Icon.EXPORT) { exportDialog() }
                   btn("clear_marks", Icon.CLEAR) { clearMarks() } }
        }
        // ربط مرجع الزر المختار بعد البناء (تجنّب إحالة ذاتية داخل اللامدا)
        for ((tool, b) in toolButtons) b.setOnClickListener {
            // لمس الأداة النشطة مجددًا يطفئها (عودة للتحديد) — حالة واضحة لا زر عالق
            if (canvas.tool == tool && tool != Tool.NONE) {
                canvas.tool = Tool.NONE; status.text = S("tap_mark")
            } else if (tool == Tool.DRAW_TEXT || tool == Tool.NOTE) textTool(tool)
            else { canvas.tool = tool
                status.text = if (tool == Tool.NONE) S("tap_mark") else b.labelView.text.toString() }
            refreshPrompt() }
        refreshToolStates()
    }
    // ---------- تحرير العلامات ----------
    private fun withMark(act: (Overlay) -> Unit) {
        val m = canvas.selectedMark() ?: return toast(S("no_selection"))
        if (canvas.isLocked(m.layer)) return toast(S("locked_layer", m.layer))
        act(m); status.text = S("applied") }
    private fun moveMark() { val m = canvas.selectedMark() ?: return toast(S("no_selection"))
        if (canvas.isLocked(m.layer)) return toast(S("locked_layer", m.layer))
        status.text = S("move_tap_place"); canvas.tool = Tool.NONE
        canvas.tapInterceptor = { w -> val c = overlayCentroid(m)
            canvas.replaceSelected(moveOverlay(m, w.x - c.x, w.y - c.y)); true } }
    private fun copyMark() { val m = canvas.selectedMark() ?: return toast(S("no_selection"))
        if (canvas.isLocked(m.layer)) return toast(S("locked_layer", m.layer))
        val input = styledInput("ΔX,ΔY", "1,1")
        AlertDialog.Builder(this).setTitle(S("copy_word")).setView(input)
            .setPositiveButton(S("done")) { _,_ ->
                val parts = input.text.toString().split(",").map { it.trim().toDoubleOrNull() }
                if (parts.size != 2 || parts.any { it == null || !it.isFinite() }) toast(S("invalid_value"))
                else { canvas.addOverlay(moveOverlay(m, parts[0]!!, parts[1]!!))
                    status.text = S("applied") } }
            .setNegativeButton(S("cancel"), null).create().styled() }
    private fun rotateMark() = valueDialog(S("rotate_word"), S("angle_deg"), "90") { v ->
        withMark { canvas.replaceSelected(rotateOverlay(it, v)) } }
    private fun scaleMark() = valueDialog(S("scale_word"), S("factor_word"), "2") { v ->
        if (v == 0.0) toast(S("invalid_value"))
        else withMark { canvas.replaceSelected(scaleOverlay(it, v)) } }
    private fun offsetMark() = valueDialog(S("offset_word"), S("distance_word"), "1") { v ->
        withMark { val o = offsetOverlay(it, v)
            if (o == null) toast(S("invalid_value")) else canvas.addOverlay(o) } }
    private fun trimMark() = valueDialog(S("trim_end"), S("trim_length"), "1") { v ->
        withMark { val o = trimOverlayEnd(it, v)
            if (o == null) toast(S("invalid_value")) else canvas.replaceSelected(o) } }
    private fun mirrorMark() { val m = canvas.selectedMark() ?: return toast(S("no_selection"))
        if (canvas.isLocked(m.layer)) return toast(S("locked_layer", m.layer))
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lateinit var dlg: AlertDialog
        layout.addView(menuRow(Icon.MIRROR, S("mirror_v")) {
            canvas.replaceSelected(mirrorOverlay(m, true)); status.text = S("applied"); dlg.dismiss() })
        layout.addView(menuRow(Icon.MIRROR, S("mirror_h")) {
            canvas.replaceSelected(mirrorOverlay(m, false)); status.text = S("applied"); dlg.dismiss() })
        dlg = AlertDialog.Builder(this).setTitle(S("mirror_word")).setView(dialogScroll(layout))
            .setNegativeButton(S("cancel"), null).create(); dlg.styled() }
    private fun editMarkText() { val m = canvas.selectedMark() ?: return toast(S("no_selection"))
        if (canvas.isLocked(m.layer)) return toast(S("locked_layer", m.layer))
        val input = styledInput("", m.text)
        AlertDialog.Builder(this).setTitle(S("edit_text")).setView(input)
            .setPositiveButton(S("done")) { _,_ ->
                val t = input.text.toString()
                if (m.kind == "text" || m.kind == "note" || m.kind == "dim" || m.kind == "dimlin")
                    canvas.replaceSelected(m.copy(text = t))
                else toast(S("invalid_value")) }
            .setNegativeButton(S("cancel"), null).create().styled() }
    private fun clearMarks() {
        if (prefs.getBoolean("confirm_clear", true))
            AlertDialog.Builder(this).setMessage(S("confirm_clear"))
                .setPositiveButton(S("done")) { _,_ -> canvas.clearOverlays() }
                .setNegativeButton(S("cancel"), null).create().styled()
        else canvas.clearOverlays() }
    private fun valueDialog(title: String, hint: String, def: String, act: (Double) -> Unit) {
        val input = styledInput(hint, def).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED }
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton(S("done")) { _,_ ->
                val v = input.text.toString().trim().replace(',', '.').toDoubleOrNull()
                if (v == null || !v.isFinite()) toast(S("invalid_value")) else act(v) }
            .setNegativeButton(S("cancel"), null).create().styled() }
    private fun textTool(tool: Tool) {
        val input = styledInput(S("tool_text"))
        var confirmed = false
        val dlg = AlertDialog.Builder(this).setTitle(S("tool_text")).setView(input)
            .setPositiveButton(S("done")) { _,_ -> confirmed = true
                canvas.pendingText = input.text.toString()
                canvas.tool = tool; status.text = S("tap_place"); refreshPrompt() }
            .setNegativeButton(S("cancel"), null).create()
        // إلغاء الحوار لا يترك زر النص/الملاحظة مختارًا كاذبًا
        dlg.setOnDismissListener { if (!confirmed) refreshPrompt() }
        dlg.styled() }

    // ---------- موجّه الخطوة والإدخال الديناميكي ----------
    private fun refreshPrompt() {
        if (!::promptBar.isInitialized) return
        for ((tool, b) in toolButtons) b.selectedUi = canvas.tool == tool
        val key = promptKey(canvas.tool.name, canvas.pointsPlaced())
        if (key == null) { promptBar.visibility = View.GONE; return }
        promptBar.visibility = View.VISIBLE
        val snap = canvas.lastSnap
        promptText.text = S(key) + if (snap != null)
            "  •  " + S("snap_" + snap.kind.name.lowercase(java.util.Locale.ROOT)) else ""
        val dyn = canvas.tool != Tool.FREEHAND
        dynInput.visibility = if (dyn) View.VISIBLE else View.GONE
        dynApply.visibility = if (dyn) View.VISIBLE else View.GONE
        promptFinish?.visibility =
            if (canvas.canFinishArea()) View.VISIBLE else View.GONE
    }
    private fun applyDynamic() {
        val t = dynInput.text.toString()
        if (t.isBlank()) return
        if (canvas.submitDynamic(t)) dynInput.setText("") else toast(S("invalid_value"))
    }
    private fun tabForTool(tool: Tool): Int = when (tool) {
        Tool.DIM, Tool.DIM_LINEAR, Tool.DIM_ARC, Tool.DIM_DIAMETER, Tool.DIM_COORD -> 0
        Tool.DIST, Tool.ANGLE, Tool.AREA, Tool.PERIMETER, Tool.RADIUS, Tool.COORD -> 1
        Tool.NONE -> 3
        Tool.DRAW_LINE, Tool.DRAW_CIRCLE, Tool.DRAW_RECT, Tool.FREEHAND, Tool.DRAW_TEXT -> 4
        Tool.NOTE, Tool.LEADER, Tool.REVCLOUD -> 5
    }
    private fun activateTool(tool: Tool) {
        if (currentTab != tabForTool(tool)) showTools(tabForTool(tool))
        if (tool == Tool.DRAW_TEXT || tool == Tool.NOTE) textTool(tool)
        else { canvas.tool = tool
            status.text = if (tool == Tool.NONE) S("tap_mark")
                else toolButtons[tool]?.labelView?.text?.toString() ?: S("cmd_palette") }
        refreshPrompt()
    }
    // ---------- لوحة الأوامر السريعة ----------
    private fun cmdList(key: String): MutableList<String> =
        prefs.getString(key, "")!!.split(",").filter { it.isNotEmpty() }.toMutableList()
    private fun saveCmdList(key: String, list: List<String>) =
        prefs.edit().putString(key, list.joinToString(",")).apply()
    private fun commandPalette() {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(8f), dp(14f), dp(4f)) }
        val searchBox = FrameLayout(this)
        val input = styledInput(S("cmd_hint")).apply {
            setPadding(dp(44f), dp(12f), dp(14f), dp(12f))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }
        searchBox.addView(input, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        searchBox.addView(IconView(this, Icon.COMMAND, Theme.faint), FrameLayout.LayoutParams(
            dp(20f), dp(20f), Gravity.CENTER_VERTICAL or Gravity.START).apply {
            marginStart = dp(16f) })
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(rows) }
        layout.addView(searchBox); layout.addView(scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dialogListHeightPx()))
        val dlg = AlertDialog.Builder(this).setTitle(S("cmd_palette")).setView(layout)
            .setNegativeButton(S("close"), null).create()
        lateinit var rebuild: (String) -> Unit
        fun header(key: String) {
            rows.addView(TextView(this).apply { text = S(key); textSize = 12f
                setTextColor(Theme.gold)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(dp(10f), dp(12f), dp(10f), dp(2f)) }) }
        fun cmdRow(c: CmdDef) {
            val favs = cmdList("cmd_favorites")
            val codePill = TextView(this).apply { text = c.code; textSize = 11.5f
                setTextColor(Theme.teal); gravity = Gravity.CENTER
                typeface = Typeface.MONOSPACE
                background = rounded(Color.argb(36, 45, 212, 168), dp(8f))
                setPadding(dp(8f), dp(3f), dp(8f), dp(3f)) }
            val star = IconButton(this, Icon.STAR, S("cmd_fav")).apply {
                selectedUi = c.id in favs
                layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
                    .apply { marginStart = dp(4f) } }
            val trail = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL; addView(codePill); addView(star) }
            val icon = try { Icon.valueOf(c.icon) } catch (e: Exception) { Icon.COMMAND }
            val row = menuRow(icon, S(c.labelKey), trail)
            row.setOnClickListener {
                val rec = cmdList("cmd_recents"); rec.remove(c.id); rec.add(0, c.id)
                saveCmdList("cmd_recents", rec.take(8))
                dlg.dismiss(); runCommand(c.id) }
            star.setOnClickListener {
                val f = cmdList("cmd_favorites")
                if (c.id in f) f.remove(c.id) else f.add(0, c.id)
                saveCmdList("cmd_favorites", f.take(16))
                rebuild(input.text.toString()) }
            rows.addView(row) }
        rebuild = { q ->
            rows.removeAllViews()
            val labels = COMMANDS.associate { it.id to S(it.labelKey) }
            val favs = cmdList("cmd_favorites"); val recs = cmdList("cmd_recents")
            if (q.isBlank()) {
                val byId = COMMANDS.associateBy { it.id }
                val favCmds = favs.mapNotNull { byId[it] }
                val recCmds = recs.filter { it !in favs }.mapNotNull { byId[it] }
                if (favCmds.isNotEmpty()) { header("cmd_favorites"); favCmds.forEach { cmdRow(it) } }
                if (recCmds.isNotEmpty()) { header("cmd_recent"); recCmds.forEach { cmdRow(it) } }
                header("cmd_all")
                COMMANDS.filter { it.id !in favs && it.id !in recs }.forEach { cmdRow(it) }
            } else {
                val hits = searchCommands(q, labels, recs, favs)
                if (hits.isEmpty()) rows.addView(TextView(this).apply {
                    text = S("no_results", q); setTextColor(Theme.muted); textSize = 14f
                    gravity = Gravity.CENTER; setPadding(dp(16f), dp(28f), dp(16f), dp(28f)) })
                else hits.forEach { cmdRow(it) }
            }
            scroll.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dialogListHeightPx())
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { rebuild(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {} })
        rebuild(""); dlg.styled()
        input.requestFocus()
        dlg.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }
    private fun runCommand(id: String) {
        when (id) {
            "tool_select" -> activateTool(Tool.NONE)
            "tool_dim" -> activateTool(Tool.DIM)
            "tool_dimlin" -> activateTool(Tool.DIM_LINEAR)
            "tool_dist" -> activateTool(Tool.DIST)
            "tool_angle" -> activateTool(Tool.ANGLE)
            "tool_area" -> activateTool(Tool.AREA)
            "tool_perimeter" -> activateTool(Tool.PERIMETER)
            "tool_radius" -> activateTool(Tool.RADIUS)
            "tool_coord" -> activateTool(Tool.COORD)
            "tool_xy" -> xyDialog()
            "tool_line" -> activateTool(Tool.DRAW_LINE)
            "tool_circle" -> activateTool(Tool.DRAW_CIRCLE)
            "tool_rect" -> activateTool(Tool.DRAW_RECT)
            "tool_free" -> activateTool(Tool.FREEHAND)
            "tool_text" -> activateTool(Tool.DRAW_TEXT)
            "tool_note" -> activateTool(Tool.NOTE)
            "open" -> openFile(7)
            "library" -> libraryDialog()
            "sample" -> openSample()
            "fit" -> { canvas.fit(); if (dual) canvas2.fit() }
            "dual" -> toggleDual()
            "undo" -> canvas.undo()
            "redo" -> canvas.redo()
            "search" -> searchDialog()
            "layers" -> layersDialog()
            "layouts" -> layoutsDialog()
            "properties" -> propertiesDialog()
            "all_on" -> canvas.allLayers(true)
            "all_off" -> canvas.allLayers(false)
            "move" -> moveMark()
            "copy" -> copyMark()
            "rotate" -> rotateMark()
            "scale" -> scaleMark()
            "mirror" -> mirrorMark()
            "offset" -> offsetMark()
            "trim" -> trimMark()
            "edit_text" -> editMarkText()
            "delete" -> withMark { canvas.deleteSelected() }
            "clear" -> clearMarks()
            "save_marks" -> saveOverlay()
            "export" -> exportDialog()
            "health" -> healthDialog(false)
            "settings" -> settingsDialog()
            "help" -> helpDialog()
            "language" -> languageDialog()
            "formats" -> formatsDialog()
            "tool_dimarc" -> activateTool(Tool.DIM_ARC)
            "tool_dimdia" -> activateTool(Tool.DIM_DIAMETER)
            "tool_dimcoord" -> activateTool(Tool.DIM_COORD)
            "tool_leader" -> activateTool(Tool.LEADER)
            "tool_revcloud" -> activateTool(Tool.REVCLOUD)
            "pro" -> proDialog()
            "commands" -> commandPalette()
        }
        refreshPrompt()
    }
    // ---------- اختصارات لوحة مفاتيح خارجية ----------
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (currentFocus is EditText) return super.onKeyDown(keyCode, event)
        val special = when (keyCode) {
            KeyEvent.KEYCODE_ESCAPE -> "ESCAPE"
            KeyEvent.KEYCODE_DEL -> "DELETE"
            KeyEvent.KEYCODE_FORWARD_DEL -> "FORWARD_DELETE"
            else -> null }
        val ch = if (keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z)
            ('a' + (keyCode - KeyEvent.KEYCODE_A))
            else event.unicodeChar.takeIf { it != 0 }?.toChar()
        when (keyCode) {
            KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS,
            KeyEvent.KEYCODE_NUMPAD_ADD -> { canvas.zoomBy(2.0); return true }
            KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> {
                canvas.zoomBy(0.5); return true }
        }
        val sc = shortcutFor(event.isCtrlPressed, event.isShiftPressed, ch, special)
            ?: return super.onKeyDown(keyCode, event)
        when (sc) {
            Shortcut.UNDO -> canvas.undo()
            Shortcut.REDO -> canvas.redo()
            Shortcut.SAVE -> exportDialog()
            Shortcut.OPEN -> openFile(7)
            Shortcut.PALETTE -> commandPalette()
            Shortcut.FIT -> { canvas.fit(); if (dual) canvas2.fit() }
            Shortcut.ESCAPE -> if (!canvas.cancelStep()) return super.onKeyDown(keyCode, event)
            Shortcut.DELETE -> {
                val m = canvas.selectedMark()
                if (m != null) withMark { canvas.deleteSelected() } else canvas.deselect() }
        }
        refreshPrompt()
        return true
    }
    private fun menuDialog() {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lateinit var dlg: AlertDialog
        fun item(icon: Icon, key: String, act: () -> Unit) {
            layout.addView(menuRow(icon, S(key)) { dlg.dismiss(); act() }) }
        item(Icon.COMMAND, "cmd_palette") { commandPalette() }
        item(Icon.FOLDER, "open") { openFile(7) }
        item(Icon.LIBRARY, "library") { libraryDialog() }
        item(Icon.SAMPLE, "sample") { openSample() }
        item(Icon.PROPS, "pro_tools") { proDialog() }
        item(Icon.LAYOUTS, "layouts_word") { layoutsDialog() }
        item(Icon.PROPS, "properties") { propertiesDialog() }
        item(Icon.EXPORT, "export_word") { exportDialog() }
        item(Icon.STAR, "ai_word") { aiDialog() }
        item(Icon.SETTINGS, "settings") { settingsDialog() }
        item(Icon.HELP, "help_word") { helpDialog() }
        item(Icon.FORMATS, "formats") { formatsDialog() }
        item(Icon.LANGUAGE, "language") { languageDialog() }
        dlg = AlertDialog.Builder(this).setTitle(S("title")).setView(dialogScroll(layout))
            .setNegativeButton(S("close"), null).create(); dlg.styled() }


    // ---------- مساعد الذكاء الاصطناعي: كل الطرق ----------
    private fun aiDialog() {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            setPadding(36, 12, 36, 12) }
        fun label(t: String) = TextView(this).apply { text = t; textSize = 13f }
        fun field(hint: String, value: String, password: Boolean = false) =
            EditText(this).apply { this.hint = hint; setText(value); textSize = 14f
                if (password) inputType = android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD }
        val spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                AI_PROVIDERS.map { aiProviderLabel(it) }) }
        val savedId = prefs.getString("ai_provider", "openai") ?: "openai"
        spinner.setSelection(AI_PROVIDERS.indexOfFirst { it.id == savedId }.coerceAtLeast(0))
        val baseF = field(S("ai_base"), prefs.getString("ai_base", "") ?: "")
        val modelF = field(S("ai_model"), prefs.getString("ai_model", "") ?: "")
        val keyF = field(S("ai_key"), AiKeyStore.load(AiKeyStore.secrets(this)), true)
        val askF = field(S("ai_ask"), "")
        val out = TextView(this).apply { textSize = 14f; setTextIsSelectable(true) }
        var pending: List<AiAction> = emptyList()
        val applyBtn = Button(this).apply { text = S("ai_apply"); isEnabled = false }
        fun cfg(): AiConfig {
            val p = AI_PROVIDERS[spinner.selectedItemPosition]
            return AiConfig(p.id, baseF.text.toString().trim(),
                modelF.text.toString().trim(), keyF.text.toString().trim()) }
        fun saveCfg() { val c = cfg(); prefs.edit().putString("ai_provider", c.provider)
            .putString("ai_base", c.base).putString("ai_model", c.model).apply()
            AiKeyStore.save(AiKeyStore.secrets(this), c.key) } // مشفّر Keystore، لا نص صريح
        fun handleReply(text: String) {
            val (reply, actions) = aiParseActions(text)
            out.text = reply; pending = actions
            applyBtn.isEnabled = actions.isNotEmpty()
            if (actions.isNotEmpty()) out.text = reply + "\n\n(${actions.size})" }
        fun contextText(): String {
            val d = canvas.drawing ?: return ""
            val layers = d.layers.keys.joinToString(", ")
            return "[Drawing context] Entities: ${d.entities.size}; Layers: $layers" }
        val sendBtn = Button(this).apply { text = S("ai_send"); setOnClickListener {
            saveCfg(); val c = cfg(); val q = askF.text.toString().trim()
            if (q.isBlank()) return@setOnClickListener
            val msgs = listOf("system" to aiSystemPrompt(), "system" to contextText(), "user" to q)
            if (aiProvider(c.provider).kind == "manual") {
                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("mimar-ai",
                    msgs.joinToString("\n\n") { it.second }))
                out.text = S("ai_manual"); return@setOnClickListener }
            out.text = S("ai_thinking"); isEnabled = false
            Thread {
                val result = runCatching { aiChat(c, msgs) }
                runOnUiThread { isEnabled = true
                    result.onSuccess { handleReply(it) }
                        .onFailure { out.text = it.message ?: it.toString() } }
            }.start() } }
        val pasteBtn = Button(this).apply { text = S("ai_paste"); setOnClickListener {
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this@MainActivity)?.toString()
            if (!text.isNullOrBlank()) handleReply(text) } }
        applyBtn.setOnClickListener {
            val overlays = aiActionsToOverlays(pending)
            if (overlays.isNotEmpty()) { canvas.addOverlaysBatch(overlays); canvas.invalidate() }
            pending = emptyList(); applyBtn.isEnabled = false }
        layout.addView(label(S("ai_provider"))); layout.addView(spinner)
        layout.addView(label(S("ai_base"))); layout.addView(baseF)
        layout.addView(label(S("ai_model"))); layout.addView(modelF)
        layout.addView(label(S("ai_key"))); layout.addView(keyF)
        layout.addView(label(S("ai_privacy")))
        layout.addView(askF); layout.addView(sendBtn)
        layout.addView(pasteBtn); layout.addView(out); layout.addView(applyBtn)
        AlertDialog.Builder(this).setTitle(S("ai_word")).setView(dialogScroll(layout))
            .setNegativeButton(S("close"), null).create().styled() }

    private fun proDialog() {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lateinit var dlg: AlertDialog
        fun item(key: String, act: () -> Unit) {
            layout.addView(menuRow(Icon.PROPS, S(key)) { dlg.dismiss(); act() }) }
        item("measure_log_csv") { createDoc(14, "text/csv", "mimar-measures.csv") }
        item("calibration") {
            val last = canvas.overlays.lastOrNull { it.value > 0 }?.value ?: 1.0
            valueDialog(S("calibration"), S("known_length"), fmt(last)) { known ->
                calibrationFactor(last, known)?.let {
                    prefs.edit().putFloat("calibration", it.toFloat()).apply()
                    status.text = S("applied") } ?: toast(S("invalid_value")) } }
        item("block_counts") {
            val d = canvas.drawing
            val txt = if (d == null || d.blockCounts.isEmpty()) S("no_blocks")
                else blockCountSummary(d).joinToString("\n") { "${it.first} × ${it.second}" }
            AlertDialog.Builder(this).setTitle(S("block_counts")).setMessage(txt)
                .setPositiveButton(S("done"), null).create().styled() }
        item("compare_drawings") {
            val a = canvas.drawing; val b = canvas2.drawing
            if (a == null || b == null) toast(S("no_drawing"))
            else { val diff = compareDrawings(a, b)
                AlertDialog.Builder(this).setTitle(S("compare_drawings"))
                    .setMessage(S("diff_result", diff.added, diff.removed, diff.common) +
                        "\n+" + diff.byKindAdded + "\n-" + diff.byKindRemoved)
                    .setPositiveButton(S("done"), null).create().styled() } }
        item("template_arch") { currentKey = "template"; show(templateDrawing("arch"), canvas, 0, "template") }
        item("template_struct") { currentKey = "template"; show(templateDrawing("structural"), canvas, 0, "template") }
        item("bookmark_save") {
            val (cx, cy, sc) = canvas.viewCenterScale()
            val list = decodeBookmarks(prefs.getString("bookmarks", "") ?: "") +
                ViewBookmark("V${System.currentTimeMillis() % 100000}", cx, cy, sc)
            prefs.edit().putString("bookmarks",
                encodeBookmarks(capBookmarks(list))).apply()
            status.text = S("applied") }
        item("bookmark_list") {
            val list = decodeBookmarks(prefs.getString("bookmarks", "") ?: "")
            if (list.isEmpty()) toast(S("no_results", ""))
            else AlertDialog.Builder(this).setTitle(S("bookmark_list"))
                .setItems(list.map { it.name }.toTypedArray()) { _, w ->
                    canvas.gotoView(list[w].cx, list[w].cy, list[w].scale) }
                .setNegativeButton(S("close"), null).create().styled() }
        item("volume_calc") {
            val area = canvas.selectedEnt?.let { entityArea(it) } ?: 0.0
            valueDialog(S("volume_calc"), S("depth_word"), "1") { depth ->
                status.text = Numerals.apply("V=${fmt(volumeFromArea(area, depth))}")
                toast(status.text.toString()) } }
        item("trim_extend") {
            valueDialog(S("trim_extend"), S("distance_word"), "1") { len ->
                withMark { val o = trimExtendLine(it, len)
                    if (o == null) toast(S("invalid_value"))
                    else canvas.replaceSelected(o) } } }
        item("project_package") { createDoc(15, "application/zip", "mimar-project.zip") }
        item("array_rect") { valueDialog(S("array_rect"), S("count_word"), "3") { n ->
            withMark { canvas.addOverlaysBatch(arrayRect(it, n.toInt().coerceIn(1,20), n.toInt().coerceIn(1,20), 1.0, 1.0).drop(1)) } } }
        item("array_polar") { valueDialog(S("array_polar"), S("count_word"), "6") { n ->
            withMark { canvas.addOverlaysBatch(arrayPolar(it, overlayCentroid(it), n.toInt().coerceIn(2,36)).drop(1)) } } }
        item("fillet_word") { valueDialog(S("fillet_word"), S("distance_word"), "0.5") { r ->
            withMark { if (it.pts.size>=2) canvas.replaceSelected(it.copy(kind="free",pts=filletPolyline(it.pts,it.kind=="rect",r))) else toast(S("invalid_value")) } } }
        item("chamfer_word") { valueDialog(S("chamfer_word"), S("distance_word"), "0.5") { r ->
            withMark { if (it.pts.size>=2) canvas.replaceSelected(it.copy(kind="free",pts=chamferPolyline(it.pts,it.kind=="rect",r))) else toast(S("invalid_value")) } } }
        item("print_scale") {
            val d=canvas.drawing; if(d==null) toast(S("no_drawing")) else {
                val unitMm=unitMillimetres(d.units); if(unitMm==null){toast(S("invalid_value")); return@item}
                val best=bestScaleDenominator(d.bounds,unitMm,PAPER_A3)
                AlertDialog.Builder(this).setTitle(S("print_scale"))
                    .setMessage("A3 1:$best\nA4 1:${bestScaleDenominator(d.bounds,unitMm,PAPER_A4)}\nA1 1:${bestScaleDenominator(d.bounds,unitMm,PAPER_A1)}")
                    .setPositiveButton(S("done"),null).create().styled() } }
        dlg = AlertDialog.Builder(this).setTitle(S("pro_tools"))
            .setView(dialogScroll(layout))
            .setNegativeButton(S("close"), null).create(); dlg.styled() }
    private fun helpDialog() {
        val body = S("help_body") + "\n\n" + S("help_gestures") + "\n\n" + S("help_keys")
        val tv = TextView(this).apply { text = body; textSize = 14.5f
            setTextColor(Theme.text); setPadding(dp(20f), dp(14f), dp(20f), dp(8f))
            setLineSpacing(0f, 1.25f) }
        AlertDialog.Builder(this).setTitle(S("help_word"))
            .setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton(S("done"), null).create().styled() }
    private fun toggleDual() {
        dual = !dual; dualCard?.visibility = if (dual) View.VISIBLE else View.GONE
        dualBtn?.selectedUi = dual; dualBtn?.contentDescription = if (dual) S("dual_on") else S("dual_off")
        if (dual && canvas2.drawing == null) { openFile(8) } else if (dual) canvas2.post { canvas2.fit() }
        status.text = if (dual) S("dual_on") else S("dual_off") }
    private fun applySettings() {
        Numerals.eastern = Numerals.resolve(prefs.getString("numerals", null)) == Numerals.EASTERN
        for (cv in listOf(canvas, canvas2)) {
            cv.snapOn = prefs.getBoolean("snap", true); cv.polarOn = prefs.getBoolean("polar", true)
            cv.snapOpts = SnapOptions(
                end = prefs.getBoolean("snap_end", true),
                mid = prefs.getBoolean("snap_mid", true),
                center = prefs.getBoolean("snap_center", true),
                intersection = prefs.getBoolean("snap_intersection", true),
                perp = prefs.getBoolean("snap_perp", true),
                tangent = prefs.getBoolean("snap_tangent", true),
                grid = prefs.getBoolean("snap_grid", false))
            cv.precision = prefs.getInt("precision", 3); cv.magnifierOn = prefs.getBoolean("magnifier", true)
            cv.strongLight = prefs.getBoolean("strong_light", false)
            cv.gridOn = prefs.getBoolean("grid", true)
            cv.autoFit = prefs.getBoolean("autofit", true)
            cv.lineWidthFactor = when (prefs.getInt("line_width", 0)) { 1 -> 1.6f; 2 -> 2.4f; else -> 1f }
            cv.snapTolPx = when (prefs.getInt("snap_tol", 1)) { 0 -> 18.0; 2 -> 48.0; else -> 30.0 }
            cv.bgColor = when (prefs.getInt("bg", 0)) { 1 -> Color.BLACK; 2 -> Color.WHITE
                3 -> Color.rgb(245,235,220); else -> Color.rgb(8,24,21) }
            cv.invalidate() } }
    private fun settingsDialog() {
        val toggles = listOf(
            Triple("snap", "set_snap", Icon.MAGNET), Triple("polar", "set_polar", Icon.COMPASS),
            Triple("magnifier", "set_magnifier", Icon.MAGNIFIER),
            Triple("keep_screen", "set_keep", Icon.SCREEN),
            Triple("strong_light", "set_strong", Icon.SUN), Triple("grid", "set_grid", Icon.GRID),
            Triple("autofit", "set_autofit", Icon.FIT),
            Triple("confirm_clear", "set_confirm_clear", Icon.SHIELD),
            Triple("snap_end", "snap_end", Icon.TARGET),
            Triple("snap_mid", "snap_mid", Icon.TARGET),
            Triple("snap_center", "snap_center", Icon.TARGET),
            Triple("snap_intersection", "snap_intersection", Icon.TARGET),
            Triple("snap_perp", "snap_perp", Icon.TARGET),
            Triple("snap_tangent", "snap_tangent", Icon.TARGET),
            Triple("snap_grid", "snap_grid", Icon.GRID))
        val defaults = setOf("snap", "polar", "grid", "autofit", "confirm_clear", "magnifier",
            "snap_end", "snap_mid", "snap_center", "snap_intersection",
            "snap_perp", "snap_tangent")
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for ((key, labelKey, icon) in toggles) {
            val sw = Switch(this).apply {
                isChecked = prefs.getBoolean(key, key in defaults)
                thumbTintList = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(Theme.gold, Theme.faint))
                trackTintList = android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(Color.argb(120, 232, 197, 110), Color.argb(70, 140, 220, 195)))
                contentDescription = S(labelKey)
                setOnCheckedChangeListener { _, v ->
                    prefs.edit().putBoolean(key, v).apply()
                    if (key == "keep_screen") {
                        if (v) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                    applySettings() } }
            val row = menuRow(icon, S(labelKey), sw)
            row.setOnClickListener { sw.isChecked = !sw.isChecked }
            layout.addView(row) }
        layout.addView(hairline().apply {
            (layoutParams as LinearLayout.LayoutParams).setMargins(dp(10f), dp(8f), dp(10f), dp(8f)) })
        // قيم دورية: شارة قيمة ذهبية + سهم
        fun cycleRow(icon: Icon, labelKey: String, value: () -> String, next: () -> Unit) {
            val pill = TextView(this).apply { text = value(); textSize = 13f
                setTextColor(Theme.gold); gravity = Gravity.CENTER
                background = rounded(Theme.goldSoft, dp(12f))
                setPadding(dp(12f), dp(5f), dp(12f), dp(5f)); minWidth = dp(52f) }
            val trail = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL; addView(pill)
                addView(IconView(this@MainActivity, Icon.CHEVRON, Theme.faint).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(20f), dp(20f)) }) }
            layout.addView(menuRow(icon, S(labelKey), trail) {
                next(); applySettings(); pill.text = value() }) }
        cycleRow(Icon.DECIMAL, "set_precision",
            { S("precision_value", prefs.getInt("precision", 3)) }) {
            prefs.edit().putInt("precision", (prefs.getInt("precision", 3) + 1) % 7).apply() }
        cycleRow(Icon.PALETTE, "set_bg",
            { S(listOf("bg_emerald", "bg_black", "bg_white", "bg_paper")[prefs.getInt("bg", 0).coerceIn(0, 3)]) }) {
            prefs.edit().putInt("bg", (prefs.getInt("bg", 0) + 1) % 4).apply() }
        cycleRow(Icon.LINEWIDTH, "set_line_width",
            { S(listOf("lw_thin", "lw_medium", "lw_thick")[prefs.getInt("line_width", 0).coerceIn(0, 2)]) }) {
            prefs.edit().putInt("line_width", (prefs.getInt("line_width", 0) + 1) % 3).apply() }
        cycleRow(Icon.TARGET, "set_snap_tol",
            { S(listOf("tol_small", "tol_medium", "tol_large")[prefs.getInt("snap_tol", 1).coerceIn(0, 2)]) }) {
            prefs.edit().putInt("snap_tol", (prefs.getInt("snap_tol", 1) + 1) % 3).apply() }
        // الأرقام: غربية 1234567890 أصلًا، وشرقية ١٢٣٤٥٦٧٨٩٠ باختيار صريح
        cycleRow(Icon.DECIMAL, "set_numerals",
            { if (Numerals.eastern) "١٢٣٤٥٦٧٨٩٠" else "1234567890" }) {
            prefs.edit().putString("numerals",
                if (Numerals.eastern) Numerals.WESTERN else Numerals.EASTERN).apply() }
        // اللغة: تلقائية (لغة الجهاز) افتراضيًا أو يدوية محفوظة
        val langSaved = prefs.getString("lang", null)
        val langPill = TextView(this).apply {
            text = if (LangChoice.isManual(langSaved)) langSaved else S("lang_auto")
            textSize = 13f; setTextColor(Theme.gold); gravity = Gravity.CENTER
            background = rounded(Theme.goldSoft, dp(12f))
            setPadding(dp(12f), dp(5f), dp(12f), dp(5f)); minWidth = dp(52f) }
        val langTrail = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL; addView(langPill)
            addView(IconView(this@MainActivity, Icon.CHEVRON, Theme.faint).apply {
                layoutParams = LinearLayout.LayoutParams(dp(20f), dp(20f)) }) }
        layout.addView(menuRow(Icon.LANGUAGE, S("language"), langTrail) { languageDialog() })
        AlertDialog.Builder(this).setTitle(S("settings")).setView(dialogScroll(layout))
            .setNegativeButton(S("done"), null).create().styled() }
    private fun xyDialog() {
        var target = 0; val vals = arrayOf("", "")
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(10f), dp(16f), dp(6f)) }
        val disp = TextView(this).apply { textSize = 20f; setTextColor(Theme.text)
            typeface = Typeface.MONOSPACE; gravity = Gravity.CENTER
            background = rounded(Theme.surface2, dp(14f), Theme.stroke, dp(1f))
            setPadding(dp(12f), dp(12f), dp(12f), dp(12f)); text = "X:    Y:" }
        fun refresh() { disp.text = "X: ${vals[0]}    Y: ${vals[1]}" }
        layout.addView(disp)
        val xyPaints = ArrayList<() -> Unit>()
        fun xyPill(label: String, i: Int): TextView {
            val b = TextView(this).apply { text = label; textSize = 16f; gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(0, dp(10f), 0, dp(10f)); isClickable = true
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { setMargins(dp(3f), dp(8f), dp(3f), dp(4f)) } }
            fun paint() { val sel = target == i
                b.background = ripple(if (sel) Theme.goldSoft else Theme.surface2, 14f,
                    if (sel) Theme.goldDeep else Theme.strokeSoft)
                b.setTextColor(if (sel) Theme.gold else Theme.muted) }
            b.setOnClickListener { target = i; xyPaints.forEach { it() } }
            paint(); xyPaints.add(::paint); return b }
        val rowXY = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rowXY.addView(xyPill("X", 0)); rowXY.addView(xyPill("Y", 1))
        layout.addView(rowXY)
        lateinit var dlg: AlertDialog
        for (r in listOf(listOf("7","8","9"), listOf("4","5","6"), listOf("1","2","3"),
                listOf(".","-","0"))) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in r) row.addView(TextView(this).apply { text = k; textSize = 19f
                setTextColor(Theme.text); gravity = Gravity.CENTER; isClickable = true
                background = ripple(Theme.surface2, 14f)
                setPadding(0, dp(13f), 0, dp(13f))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { setMargins(dp(3f), dp(3f), dp(3f), dp(3f)) }
                setOnClickListener { vals[target] += k; refresh() } })
            layout.addView(row) }
        val lastRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun keyView(content: View, act: () -> Unit): FrameLayout {
            val f = FrameLayout(this).apply { isClickable = true
                background = ripple(Theme.surface2, 14f)
                layoutParams = LinearLayout.LayoutParams(0, dp(52f), 1f)
                    .apply { setMargins(dp(3f), dp(3f), dp(3f), dp(3f)) }
                setOnClickListener { act() } }
            f.addView(content, FrameLayout.LayoutParams(dp(26f), dp(26f), Gravity.CENTER))
            return f }
        lastRow.addView(keyView(IconView(this, Icon.BACKSPACE, Theme.muted)) {
            vals[target] = vals[target].dropLast(1); refresh() }
            .apply { contentDescription = S("delete_word") })
        lastRow.addView(keyView(TextView(this).apply { text = "C"; textSize = 18f
            setTextColor(Theme.muted); gravity = Gravity.CENTER }) {
            vals[target] = ""; refresh() })
        lastRow.addView(FrameLayout(this).apply { isClickable = true
            background = ripple(Theme.gold, 14f)
            layoutParams = LinearLayout.LayoutParams(0, dp(52f), 1f)
                .apply { setMargins(dp(3f), dp(3f), dp(3f), dp(3f)) }
            contentDescription = S("done")
            addView(IconView(this@MainActivity, Icon.CHECK, Theme.emeraldDeep),
                FrameLayout.LayoutParams(dp(26f), dp(26f), Gravity.CENTER))
            setOnClickListener { val x = vals[0].toDoubleOrNull(); val y = vals[1].toDoubleOrNull()
                if (x != null && y != null && x.isFinite() && y.isFinite()) {
                    canvas.gotoXY(x, y); dlg.dismiss() } else toast(S("invalid_value")) } })
        layout.addView(lastRow)
        dlg = AlertDialog.Builder(this).setTitle(S("tool_xy")).setView(layout)
            .setNegativeButton(S("close"), null).create(); dlg.styled() }
    // ---------- مكتبة ببطاقات ----------
    /** الأخيرة مرتبة الأحدث أولًا (0.10.0): كانت StringSet ففقدت الترتيب؛
     *  تُرحَّل القديمة مرة واحدة بتاريخها ثم تُحفظ سلسلة مرتبة. */
    private fun recents(): MutableList<LibEntry> {
        val ordered = prefs.getString("recents_ordered", null)
        if (ordered != null) return decodeRecentsOrdered(ordered)
        val legacy = prefs.getStringSet("recents", emptySet()) ?: emptySet()
        val migrated = migrateLegacyRecents(legacy)
        if (legacy.isNotEmpty()) saveRecents(migrated)
        return migrated }
    private fun saveRecents(list: List<LibEntry>) {
        prefs.edit().putString("recents_ordered", encodeRecentsOrdered(list))
            .remove("recents").apply() }
    private fun favorites(): LinkedHashSet<String> =
        decodeFavorites(prefs.getString("file_favorites", null))
    private fun saveFavorites(f: Collection<String>) {
        prefs.edit().putString("file_favorites", encodeFavorites(f)).apply() }
    private fun thumbnail(d: Drawing): Bitmap {
        val bmp = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.rgb(8,24,21))
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f
            color = Color.rgb(150,230,200) }
        val b = d.bounds; val sc = thumbScale(b, 220.0, 140.0)
        fun x(v: Double) = (120 + (v-(b[0]+b[2])/2)*sc).toFloat()
        fun y(v: Double) = (80 - (v-(b[1]+b[3])/2)*sc).toFloat()
        val stride = thumbStride(d.entities.size)
        for (ei in d.entities.indices step stride) { val e = d.entities[ei]; when (e) {
            is LineE -> c.drawLine(x(e.a.x),y(e.a.y),x(e.b.x),y(e.b.y),p)
            is CircleE -> c.drawCircle(x(e.c.x),y(e.c.y),
                (e.r*sc).toFloat().coerceIn(1f, 400f),p)
            is PolyE -> { val path=Path(); e.pts.forEachIndexed{i,pt->
                if(i==0) path.moveTo(x(pt.x),y(pt.y)) else path.lineTo(x(pt.x),y(pt.y)) }
                if (e.closed) path.close(); c.drawPath(path,p) }
            is TextE -> c.drawCircle(x(e.p.x),y(e.p.y),3f,p)
            is PointE -> c.drawCircle(x(e.p.x),y(e.p.y),3f,p)
            is FillE -> for (loop in e.paths) for (i in 1 until loop.size)
                c.drawLine(x(loop[i-1].x),y(loop[i-1].y),x(loop[i].x),y(loop[i].y),p)
            is MaskE -> for (i in 1 until e.pts.size)
                c.drawLine(x(e.pts[i-1].x),y(e.pts[i-1].y),x(e.pts[i].x),y(e.pts[i].y),p) } }
        return bmp }
    private fun libraryDialog() {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(8f), dp(14f), dp(4f)) }
        val searchBox = FrameLayout(this)
        val search = styledInput(S("library_search")).apply {
            setPadding(dp(44f), dp(12f), dp(14f), dp(12f)) }
        searchBox.addView(search, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        searchBox.addView(IconView(this, Icon.SEARCH, Theme.faint), FrameLayout.LayoutParams(
            dp(20f), dp(20f), Gravity.CENTER_VERTICAL or Gravity.START).apply {
            marginStart = dp(16f) })
        val cards = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(cards) }
        layout.addView(searchBox); layout.addView(scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dialogListHeightPx()))
        val dlg = AlertDialog.Builder(this).setTitle(S("library")).setView(layout)
            .setPositiveButton(S("open")) { _,_ -> openFile(7) }
            .setNegativeButton(S("close"), null).create()
        fun rebuild(q: String) {
            cards.removeAllViews()
            val favs = favorites()
            val all = libraryView(recents() + LibEntry("sample", S("sample") + ".dxf"),
                favs, q)
            for (e in all) {
                val card = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10f), dp(10f), dp(6f), dp(10f))
                    background = ripple(Theme.surface2, 18f, Theme.strokeSoft)
                    elevation = dp(2f).toFloat(); isClickable = true
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        setMargins(0, dp(5f), 0, dp(5f)) } }
                val thumbBox = FrameLayout(this).apply {
                    background = rounded(Theme.canvasBg, dp(12f), Theme.strokeSoft, dp(1f))
                    clipToOutline = true
                    outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(v: View, o: Outline) =
                            o.setRoundRect(0, 0, v.width, v.height, dp(12f).toFloat()) }
                    layoutParams = LinearLayout.LayoutParams(dp(92f), dp(64f)) }
                val cached = thumbCache[e.uri]
                if (cached != null) thumbBox.addView(ImageView(this).apply {
                    setImageBitmap(cached); scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT) })
                else thumbBox.addView(IconView(this, Icon.SAMPLE, Theme.faint), FrameLayout.LayoutParams(
                    dp(30f), dp(30f), Gravity.CENTER))
                card.addView(thumbBox)
                val metaCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
                    setPadding(dp(12f), 0, dp(6f), 0)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
                metaCol.addView(TextView(this).apply { text = e.name; textSize = 15f
                    setTextColor(Theme.text); maxLines = 1
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
                val metaRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(5f) } }
                metaRow.addView(TextView(this).apply { text = e.format; textSize = 10.5f
                    setTextColor(Theme.gold); gravity = Gravity.CENTER
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    background = rounded(Theme.goldSoft, dp(8f))
                    setPadding(dp(8f), dp(2f), dp(8f), dp(2f)) })
                val meta = StringBuilder()
                if (e.size >= 0) meta.append(formatSize(e.size))
                if (e.date > 0) { if (meta.isNotEmpty()) meta.append("  •  ")
                    meta.append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm",
                        java.util.Locale.getDefault()).format(java.util.Date(e.date))) }
                else if (e.uri != "sample") { if (meta.isNotEmpty()) meta.append("  •  ")
                    meta.append(S("unknown_word")) }
                if (meta.isNotEmpty()) metaRow.addView(TextView(this).apply {
                    text = Numerals.apply(meta.toString()); textSize = 12f; setTextColor(Theme.muted)
                    setPadding(dp(8f), 0, 0, 0); maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END })
                metaCol.addView(metaRow)
                card.addView(metaCol)
                val star = IconButton(this, Icon.STAR, S("cmd_fav"))
                star.selectedUi = e.uri in favs
                star.layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
                star.setOnClickListener {
                    saveFavorites(toggleFavorite(favorites(), e.uri))
                    rebuild(search.text.toString()) }
                card.addView(star)
                if (e.uri != "sample") {
                    val del = IconButton(this, Icon.DELETE, S("delete_word"))
                    del.iconView.tint = Theme.faint
                    del.layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
                    del.setOnClickListener { saveRecents(recents().filter { it.uri != e.uri })
                        saveFavorites(favorites().filter { it != e.uri })
                        thumbCache.remove(e.uri); rebuild(search.text.toString()) }
                    card.addView(del) }
                card.setOnClickListener { dlg.dismiss()
                    if (e.uri == "sample") openSample()
                    else readUri(Uri.parse(e.uri), canvas) }
                cards.addView(card) }
            scroll.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                if (cards.childCount == 0) dp(96f)
                else minOf(dialogListHeightPx(), cards.childCount * dp(98f) + dp(8f)))
            if (cards.childCount == 0) cards.addView(TextView(this).apply {
                text = S("no_results", q); setTextColor(Theme.muted); textSize = 14f
                gravity = Gravity.CENTER; setPadding(dp(16f), dp(28f), dp(16f), dp(28f)) })
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { rebuild(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {} })
        rebuild(""); dlg.styled() }
    private fun languageDialog() {
        val codes = LangChoice.SUPPORTED
        val names = listOf("العربية","English","Français","Deutsch","Español","اردو","Bahasa Indonesia","فارسی","پښتو","Türkçe","Português","简体中文","繁體中文","日本語","한국어","Filipino","বাংলা","Русский","Kiswahili","हिन्दी")
        val current = prefs.getString("lang", null)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lateinit var dlg: AlertDialog
        fun checkView(on: Boolean) = if (on) IconView(this, Icon.CHECK, Theme.gold).apply {
            layoutParams = LinearLayout.LayoutParams(dp(22f), dp(22f)) } else null
        // «تلقائية» أولًا: تتبع لغة الجهاز (الافتراضي أيضًا عند غياب اختيار)
        layout.addView(menuRow(Icon.LANGUAGE, S("lang_auto"),
            checkView(!LangChoice.isManual(current))) {
            prefs.edit().putString("lang", LangChoice.AUTO).apply(); dlg.dismiss(); recreate() })
        for ((i, name) in names.withIndex()) {
            layout.addView(menuRow(Icon.LANGUAGE, name, checkView(codes[i] == current)) {
                prefs.edit().putString("lang", codes[i]).apply(); dlg.dismiss(); recreate() }) }
        dlg = AlertDialog.Builder(this).setTitle(S("language")).setView(dialogScroll(layout))
            .setNegativeButton(S("cancel"), null).create(); dlg.styled() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); intent.data?.let { readUri(it, canvas) } }
    private fun openFile(req: Int) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type="*/*"; addCategory(Intent.CATEGORY_OPENABLE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) }
        startActivityForResult(i, req) }
    // ---------- تصدير: فحص سلامة ثم ورقة موحدة ----------
    /** فحص السلامة الثقيل على خيط خلفي من لقطة، ثم الحوار على خيط الواجهة. */
    private fun healthDialog(thenExport: Boolean) {
        val d = canvas.drawing ?: return toast(S("no_drawing"))
        val entities = d.entities + d.paperEntities
        val layers = d.layers.keys.toList(); val marks = canvas.overlays.toList()
        Thread { try {
                val h = checkHealth(entities, layers, marks)
                runOnUiThread { showHealth(h, thenExport) }
            } catch (e: OutOfMemoryError) { runOnUiThread { toast(S("err_oom")) } }
              catch (e: Exception) { runOnUiThread { toast(errText(e)) } } }.start()
    }
    private fun showHealth(h: HealthReport, thenExport: Boolean) {
        val sb = StringBuilder()
        if (h.issues == 0) sb.append(S("health_clean"))
        else {
            sb.append(S("health_report", h.duplicates, h.zeroLength, h.emptyLayers.size))
            if (h.emptyLayers.isNotEmpty()) {
                sb.append("\n").append(S("layers")).append(": ")
                    .append(h.emptyLayers.take(8).joinToString("، "))
                if (h.emptyLayers.size > 8) sb.append(" …") }
        }
        val b = AlertDialog.Builder(this).setTitle(S("health_title"))
            .setMessage(sb.toString())
        if (thenExport) b.setPositiveButton(S("health_continue")) { _, _ -> exportSheet() }
            .setNegativeButton(S("cancel"), null)
        else b.setPositiveButton(S("done"), null)
        b.create().styled()
    }
    private fun exportDialog() {
        if (canvas.drawing == null) return toast(S("no_drawing"))
        healthDialog(true)
    }
    private fun exportSheet() {
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lateinit var dlg: AlertDialog
        fun item(icon: Icon, label: String, act: () -> Unit) {
            layout.addView(menuRow(icon, label) { dlg.dismiss(); act() }) }
        item(Icon.SAVE, S("save_marks") + " DXF") { saveOverlay() }
        item(Icon.FORMATS, S("export_dxf_full")) { createDoc(12, "application/dxf", "mimar-drawing.dxf") }
        item(Icon.NOTE, S("export_pdf")) { createDoc(11, "application/pdf", "mimar.pdf") }
        item(Icon.SAMPLE, S("export_png")) { createDoc(10, "image/png", "mimar.png") }
        item(Icon.FREE, S("export_svg")) { createDoc(13, "image/svg+xml", "mimar.svg") }
        item(Icon.FORMATS, S("share_word") + " 3D GLB") { createDoc(16, "model/gltf-binary", "mimar-3d.glb") }
        item(Icon.FORMATS, S("share_word") + " 3D OBJ") { createDoc(17, "model/obj", "mimar-3d.obj") }
        layout.addView(hairline().apply {
            (layoutParams as LinearLayout.LayoutParams).setMargins(dp(10f), dp(8f), dp(10f), dp(8f)) })
        item(Icon.SHARE, S("share_word") + " DXF") { shareExport("dxf") }
        item(Icon.SHARE, S("share_word") + " PDF") { shareExport("pdf") }
        item(Icon.SHARE, S("share_word") + " PNG") { shareExport("png") }
        item(Icon.SHARE, S("share_word") + " SVG") { shareExport("svg") }
        item(Icon.SHARE, S("share_word") + " 3D GLB") { shareExport("glb") }
        item(Icon.SHARE, S("share_word") + " 3D OBJ") { shareExport("obj") }
        dlg = AlertDialog.Builder(this).setTitle(S("export_word")).setView(dialogScroll(layout))
            .setNegativeButton(S("cancel"), null).create(); dlg.styled()
    }
    private fun createDoc(req: Int, type: String, title: String) {
        if (canvas.drawing == null) return toast(S("no_drawing"))
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            this.type = type; addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_TITLE, title) }, req) }
    private fun saveOverlay() {
        if (canvas.overlays.isEmpty()) { toast(S("no_marks")); return }
        createDoc(9, "application/dxf", "mimar-marks.dxf") }
    /**
     * لقطة تصدير من خيط الواجهة تعيد دالة بناء بايتات تعمل على خيط خلفي:
     * DXF/SVG/علامات بناء نصي ثقيل خلفيًا كاملًا؛ PNG/PDF يُرسمان هنا
     * (View غير آمنة للخيوط) ويُضغطان/يُكتبان خلفيًا.
     */
    private fun prepareExport(format: String): () -> ByteArray {
        val d = canvas.drawing ?: throw IllegalStateException(S("no_drawing"))
        val marks = canvas.overlays.toList(); val paper = canvas.paperSpace
        val entities = canvas.currentEntities()
        val colors = d.layers.keys.associateWith { canvas.layerColorAci(it) }
        val bmp: Bitmap? = if (format == "png" || format == "pdf") {
            val w = if (format == "png") 1920 else 842
            val h = if (format == "png")
                (1920.0 * canvas.height / maxOf(1, canvas.width)).toInt().coerceIn(480, 1920) else 595
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                if (format == "pdf") {
                    val fit = fitRect(canvas.width.toDouble(), canvas.height.toDouble(), 842.0, 595.0)
                    val c = Canvas(bmp); c.translate(fit[0].toFloat(), fit[1].toFloat())
                    canvas.renderTo(c, fit[2].toInt(), fit[3].toInt())
                } else canvas.renderTo(Canvas(bmp), w, h) }
        } else null
        return {
            when (format) {
                "marks" -> overlayDxf(marks).toByteArray()
                "csv" -> measuresCsv(measureRecords(marks,
                    prefs.getFloat("calibration", 1f).toDouble())).toByteArray()
                "package" -> { val bos = java.io.ByteArrayOutputStream()
                    java.util.zip.ZipOutputStream(bos).use { zip ->
                        fun entry(name: String, data: ByteArray) {
                            zip.putNextEntry(java.util.zip.ZipEntry(name))
                            zip.write(data); zip.closeEntry() }
                        entry("drawing.dxf", drawingDxf(d, marks, paper).toByteArray())
                        entry("marks.txt", encodeOverlays(marks).toByteArray())
                        entry("measures.csv", measuresCsv(measureRecords(marks)).toByteArray())
                        entry("bookmarks.txt", (prefs.getString("bookmarks", "") ?: "").toByteArray())
                        entry("README.txt", "Mimar local project package\n".toByteArray()) }
                    bos.toByteArray() }
                "dxf" -> drawingDxf(d, marks, paper).toByteArray()
                "glb" -> meshToGlb(extrudeForExport(d).mesh)
                "obj" -> meshToObj(extrudeForExport(d).mesh).toByteArray()
                "svg" -> drawingSvg(entities, marks, colors).toByteArray()
                "png" -> { val bos = java.io.ByteArrayOutputStream()
                    bmp!!.compress(Bitmap.CompressFormat.PNG, 100, bos)
                    bmp.recycle(); bos.toByteArray() }
                "pdf" -> { val doc = android.graphics.pdf.PdfDocument()
                    val page = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo
                        .Builder(842, 595, 1).create())
                    page.canvas.drawBitmap(bmp!!, 0f, 0f, null); bmp.recycle()
                    doc.finishPage(page)
                    val bos = java.io.ByteArrayOutputStream(); doc.writeTo(bos); doc.close()
                    bos.toByteArray() }
                else -> throw IllegalArgumentException(format)
            }
        }
    }
    private fun shareExport(format: String) {
        if (canvas.drawing == null) return toast(S("no_drawing"))
        val build = try { prepareExport(format) }
            catch (e: OutOfMemoryError) { toast(S("err_oom")); return }
            catch (e: Exception) { toast(errText(e)); return }
        // اسم عشوائي 128 بت غير قابل للتخمين؛ المزود exported=false والوصول
        // بمنح قراءة مؤقت في النية فقط، وتُحذف ملفات المشاركة السابقة كلها
        val entropy = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val name = safeShareFileName(shareFileName(format, entropy))
        Thread { try {
                val bytes = build()
                val dir = java.io.File(cacheDir, "share").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                java.io.File(dir, name).writeBytes(bytes)
                val uri = Uri.parse("content://com.owl.mimar.share/$name")
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = shareMimeFor(name)
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = android.content.ClipData.newUri(contentResolver, name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                runOnUiThread {
                    startActivity(Intent.createChooser(send, S("share_word"))
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
            } catch (e: OutOfMemoryError) { runOnUiThread { toast(S("err_oom")) } }
              catch (e: Exception) { runOnUiThread { toast(errText(e)) } } }.start()
    }
    private fun writeExport(req: Int, uri: Uri) {
        val format = when (req) { 9 -> "marks"; 12 -> "dxf"; 10 -> "png"; 11 -> "pdf"; 14 -> "csv"; 15 -> "package"; 16 -> "glb"; 17 -> "obj"
            13 -> "svg"; else -> return }
        val build = try { prepareExport(format) }
            catch (e: OutOfMemoryError) { toast(S("err_oom")); return }
            catch (e: Exception) { toast(errText(e)); return }
        Thread { try {
                val bytes = build()
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: throw IllegalStateException(S("cannot_open"))
                runOnUiThread { toast(S("saved")) } }
            catch (e: OutOfMemoryError) { runOnUiThread { toast(S("err_oom")) } }
              catch (e: Exception) { runOnUiThread { toast(errText(e)) } } }.start() }
    @Deprecated("deprecated") override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (res != RESULT_OK) { if (req == 8) { dual = false; dualCard?.visibility = View.GONE
            dualBtn?.selectedUi = false; dualBtn?.contentDescription = S("dual_off")
            status.text = S("dual_off") }; return }
        when (req) { 7 -> data?.data?.let { readUri(it, canvas) }
            8 -> data?.data?.let { readUri(it, canvas2) }
            9, 10, 11, 12, 13, 14, 15, 16, 17 -> data?.data?.let { writeExport(req, it) } } }
    // ---------- فتح ملف: DXF أو DWG عبر DwgNative ----------
    private fun readUri(uri: Uri, target: CadView) {
        // اكتشاف userId في Uri قبل أي ContentResolver: لا خطأ خام أبدًا
        if (isCrossUserUri(uri.toString(), android.os.Process.myUid() / 100000) ||
            (uri.userInfo?.toIntOrNull()?.let { it != android.os.Process.myUid() / 100000 } == true)) {
            prefs.edit().remove("autosave_uri").apply()
            saveRecents(recents().filter { it.uri != uri.toString() })
            errorDialog(CrossUserFileException()); return }
        val gen = if (target === canvas) genCanvas else genCanvas2
        val token = gen.next() // أي فتح أحدث يبطل نتيجة هذا الفتح
        Thread { try {
                try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
                var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
                var size = -1L; var date = -1L
                try { contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME,
                        OpenableColumns.SIZE), null, null, null)?.use { cur ->
                    if (cur.moveToFirst()) {
                        cur.getString(0)?.let { name = it }
                        if (!cur.isNull(1)) size = cur.getLong(1) } } } catch (_: Exception) {}
                try { contentResolver.query(uri, arrayOf("last_modified"), null, null, null)?.use { cur ->
                    if (cur.moveToFirst() && !cur.isNull(0)) date = cur.getLong(0) } } catch (_: Exception) {}
                // نسخ متدفق إلى ملف مؤقت خاص: لا بايتات ملف كاملة في الذاكرة،
                // فيُفتح DWG أكبر من 32MB حتى حد أمان 512MB (0.4.2)
                opening = true; cancelOpen = false
                if (size > 0 && cacheDir.usableSpace in 1 until (size * 6 / 5 + 32L*1024*1024))
                    throw IllegalArgumentException(S("too_big"))
                val tmpIn = java.io.File.createTempFile("mimar-input-", ".tmp", cacheDir)
                var copied = 0L; val headBuf = ByteArray(8192); var headLen = 0
                try {
                    contentResolver.openInputStream(uri)?.use { input ->
                        tmpIn.outputStream().buffered().use { out ->
                            val chunk = ByteArray(262144)
                            var lastPct = -1
                            while (true) { val n = input.read(chunk); if (n < 0) break
                                if (cancelOpen) throw java.util.concurrent.CancellationException()
                                copied += n
                                if (size > 0) { val pct = (copied * 100 / size).toInt()
                                    if (pct != lastPct && pct % 2 == 0) { lastPct = pct
                                        runOnUiThread { if (gen.isCurrent(token))
                                            status.text = name + " … " + pct + "%" } } }
                                if (copied > FILE_MAX_BYTES)
                                    throw IllegalArgumentException(S("too_big"))
                                // رفض مبكر قبل إتمام النسخ: الشبكيات تُقرأ في
                                // الذاكرة فحدها 128MiB، وDXF تدفقي فحده 1GiB
                                // والسقف الحاكم كياناته (اقتطاع معلن لا رفض)
                                if (headLen >= 6 &&
                                    !isDwg(name, String(headBuf, 0, headLen,
                                        Charsets.ISO_8859_1)) &&
                                    copied > if (name.lowercase().let {
                                        it.endsWith(".glb") || it.endsWith(".obj") ||
                                        it.endsWith(".stl") }) MESH_MAX_BYTES
                                        else DXF_MAX_BYTES)
                                    throw IllegalArgumentException(S("too_big"))
                                if (headLen < headBuf.size) {
                                    val take = minOf(n, headBuf.size - headLen)
                                    System.arraycopy(chunk, 0, headBuf, headLen, take)
                                    headLen += take }
                                out.write(chunk, 0, n) } } }
                        ?: throw IllegalArgumentException(S("cannot_open"))
                    if (size < 0) size = copied
                    val head = String(headBuf, 0, headLen, Charsets.ISO_8859_1)
                    val t0 = System.nanoTime()
                    // لقطات تقدمية (DXF تدفقي وفك DWG): أول لقطة كاملة
                    // العرض ثم تحديثات تحفظ العرض والطبقات والعلامات
                    var progressive = false; var firstChunk = true
                    val onChunk: (Drawing) -> Unit = { chunk ->
                        val first = firstChunk; firstChunk = false; progressive = true
                        runOnUiThread { if (gen.isCurrent(token)) {
                            target.setDrawingProgressive(chunk, first, false)
                            status.text = S("loaded", chunk.name,
                                chunk.entities.size + chunk.paperEntities.size,
                                chunk.layers.size) + " …" } } }
                    val d: Drawing = synchronized(parseLock) {
                        if (isDwg(name, head)) {
                            runOnUiThread { if (gen.isCurrent(token)) status.text = S("dwg_reading", 0) }
                            dwgClient?.onProgress = { el -> runOnUiThread {
                                if (gen.isCurrent(token)) status.text = S("dwg_reading", (el/1000).toInt()) } }
                            openDwgFile(this, tmpIn, name, DwgWorkerClient(this).also { c -> dwgClient = c; c.onProgress = { el ->
                                runOnUiThread { if (gen.isCurrent(token))
                                    status.text = S("dwg_reading", (el/1000).toInt()) } } },
                                onChunk).also {
                                it.sourceNote = S("dwg_converted") }
                        } else if (name.lowercase().endsWith(".glb") || is3dMesh(name, head)) {
                            // شبكيات فقط تُقرأ بايتاتها في الذاكرة، بحدها الخاص
                            if (copied > MESH_MAX_BYTES)
                                throw IllegalArgumentException(S("too_big"))
                            if (name.lowercase().endsWith(".stl") && head.contains('\u0000'))
                                throw IllegalArgumentException(S("dxf_err_binary"))
                            val bytes = tmpIn.readBytes()
                            val text = if (head.contains("ANSI_1256") || head.contains("cp1256"))
                                String(bytes, charset("windows-1256")) else String(bytes, Charsets.UTF_8)
                            if (name.lowercase().endsWith(".glb")) meshToDrawing(parseGlb(bytes, name))
                            else meshToDrawing(
                                if (name.lowercase().endsWith(".obj")) parseObj(text, name)
                                else parseStlAscii(text, name))
                        } else {
                            // DXF تدفقي من الملف المؤقت: لا readBytes ولا
                            // String كاملة؛ سقف كيانات باقتطاع معلن،
                            // ولقطات تقدمية من أول 20k كيانًا
                            if (copied > DXF_MAX_BYTES)
                                throw IllegalArgumentException(S("too_big"))
                            val cs = if (head.contains("ANSI_1256") || head.contains("cp1256"))
                                charset("windows-1256") else Charsets.UTF_8
                            openDxfFile(tmpIn, name, cs, onChunk)
                        }
                    }
                val ms = (System.nanoTime()-t0)/1_000_000
                runOnUiThread {
                    if (!gen.isCurrent(token)) return@runOnUiThread // فتح أحدث سبقه
                    if (target === canvas) currentKey = uri.toString()
                    show(d, target, ms, uri.toString(), progressive)
                    saveRecents(touchRecent(recents(),
                        LibEntry(uri.toString(), name, size, date))) }
                } finally { opening = false
                    try { tmpIn.delete() } catch (_: Exception) {} }
            } catch (e: java.util.concurrent.CancellationException) {
                runOnUiThread { if (gen.isCurrent(token)) status.text = S("cancel") } }
              catch (e: OutOfMemoryError) {
                runOnUiThread { if (gen.isCurrent(token)) toast(S("err_oom")) } }
              catch (e: LinkageError) {
                android.util.Log.e("Mimar", "open linkage failed", e)
                runOnUiThread { if (gen.isCurrent(token)) errorDialog(e) } }
              catch (e: Exception) {
                android.util.Log.e("Mimar", "open failed", e)
                runOnUiThread { if (gen.isCurrent(token)) errorDialog(e) } } }.start() }
    /**
     * عيّنة مِعمار الأصلية المضمّنة (مركز حيّ ثقافي: مخطط أرضي وواجهة
     * ومقطع، tools/gen_mimar_sample.py) — DXF تُفتح بمحلّل التطبيق نفسه.
     */
    private fun openSample() {
        val token = genCanvas.next()
        Thread { try {
            val t0 = System.nanoTime()
            val d = synchronized(parseLock) {
                assets.open("mimar-sample.dxf").buffered().use {
                    DxfParser.parse(it, S("sample") + ".dxf") } }
            val ms = (System.nanoTime() - t0) / 1_000_000
            runOnUiThread { if (genCanvas.isCurrent(token)) {
                currentKey = "sample"; show(d, canvas, ms, "sample") } }
        } catch (e: Exception) {
            android.util.Log.e("Mimar", "sample open failed", e)
            runOnUiThread { if (genCanvas.isCurrent(token)) errorDialog(e) }
        } }.start()
    }
    /** حوار خطأ مشخص قابل للنسخ: مرحلة وerrno ومعمارية وحجم — بلا محتوى رسم. */
    private var errorDialogShown = false
    @Volatile private var opening = false
    @Volatile private var cancelOpen = false
    private fun errorDialog(e: Throwable) {
        if (isFinishing || isDestroyed || errorDialogShown) return // رسالة واحدة لا مكررة
        errorDialogShown = true
        val detail = "ABI: " + android.os.Build.SUPPORTED_ABIS.joinToString("/") +
            "  SDK: " + android.os.Build.VERSION.SDK_INT
        val crossUser = e is CrossUserFileException || e is SecurityException ||
            (e.message ?: "").let {
            if (it.contains("INTERACT_ACROSS_USERS") || it.contains("resolveContentProvider"))
                prefs.edit().remove("autosave_uri").apply()
            it.contains("INTERACT_ACROSS_USERS") || it.contains("resolveContentProvider") }
        val b = AlertDialog.Builder(this).setTitle(S("err_generic"))
            .setMessage(errText(e) + "\n\n" + detail)
            .setPositiveButton(S("done"), null)
        if (crossUser) b.setNeutralButton(S("open")) { _, _ -> openFile(7) }
        b
            .setOnDismissListener { errorDialogShown = false }
            .create().styled()
    }
    private fun show(d: Drawing, target: CadView, ms: Long, key: String = "",
                     progressive: Boolean = false) {
        // لقطة نهائية بعد لقطات تقدمية: تحديث يحفظ العرض والطبقات
        // والعلامات ويبدأ التجهيز الثقيل، لا إعادة ضبط كاملة
        if (progressive) target.setDrawingProgressive(d, false, true)
        else target.setDrawing(d)
        // استعادة العلامات المحفوظة تلقائيًا لهذا الملف نفسه
        if (target === canvas && key.isNotEmpty()) {
            val saved = prefs.getString("marks:$key", null)
            if (!saved.isNullOrEmpty()) {
                val marks = decodeOverlays(saved)
                if (marks.isNotEmpty()) { canvas.restoreOverlays(marks)
                    toast(S("marks_restored", marks.size)) }
            }
            autosaveMarks()
        }
        // مصغرة المكتبة على خيط خلفي (لا عند كل حرف بحث)
        if (key.isNotEmpty()) Thread { try {
                val bmp = thumbnail(d)
                runOnUiThread { thumbCache[key] = bmp
                    while (thumbCache.size > 6) thumbCache.remove(thumbCache.keys.first()) }
            } catch (_: OutOfMemoryError) {} }.start()
        val skipCount = d.skipped.values.sum()
        val skip = if (d.skipped.isEmpty()) S("skipped_none")
            else S("skipped_some", skipCount)
        val unitTxt = unitKeyFor(d.units)?.let { "، " + S("unit", S(it)) } ?: ""
        val timeTxt = if (ms > 0) "، ${ms}ms" else ""
        val partialTxt = if (d.dwgWarnings > 0 && d.skipped.isEmpty())
            "، " + S("dwg_warnings_only", d.dwgWarnings)
            else if (d.dwgWarnings > 0)
            "، ⚠ " + S("dwg_partial", d.dwgWarnings)
            else if (d.sourceNote.isNotEmpty()) "، " + d.sourceNote else ""
        val layoutTxt = if (d.paperEntities.isNotEmpty()) "، " + S("layouts_word") +
            " (" + d.paperEntities.size + ")" else ""
        // اقتطاع عند سقف أمان لا يُخفى: تنبيه بلغة الواجهة في الحالة
        // نفسها، وتفصيله في سجل الفقد الذي يُفتح فورًا أدناه
        val truncTxt = if (d.truncated) "، " + S("truncated_notice") else ""
        status.text = S("loaded", d.name, d.entities.size + d.paperEntities.size, d.layers.size) +
            unitTxt + timeTxt + partialTxt + layoutTxt + truncTxt + "، " + skip
        refreshToolStates()
        // فقد لا يُقصّ صامتًا: سجل كامل قابل للتمرير فور الفتح عند أي فقد
        if (target === canvas && d.skipped.isNotEmpty()) lossDialog()
    }
    private fun formatsDialog() {
        AlertDialog.Builder(this).setTitle(S("formats_title")).setMessage(S("formats_body"))
            .setPositiveButton(S("done"), null).create().styled() }
    // ---------- طبقات كاملة ----------
    private fun layersDialog() {
        val d = canvas.drawing ?: return toast(S("no_drawing"))
        // بحث طبقات + سقف صفوف معروضة (0.10.0): رسم بآلاف الطبقات كان
        // يبني صفًا لكل طبقة فيتجمد الحوار؛ البحث يصل لأي طبقة والسقف معلن
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(8f), dp(14f), dp(4f)) }
        val search = styledInput(S("search_hint"))
        val countLine = TextView(this).apply { textSize = 12f
            setTextColor(Theme.muted); setPadding(dp(6f), dp(2f), dp(6f), dp(4f)) }
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val rowsScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false; addView(layout) }
        outer.addView(search); outer.addView(countLine)
        outer.addView(rowsScroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dialogListHeightPx()))
        lateinit var layersDlg: AlertDialog
        val counts = HashMap<String, Int>()
        for (e in d.entities) counts[e.layer] = (counts[e.layer] ?: 0) + 1
        for (e in d.paperEntities) counts[e.layer] = (counts[e.layer] ?: 0) + 1
        fun rebuild(q: String) {
        layout.removeAllViews()
        val nameViews = HashMap<String, TextView>()
        val matched = filterLayers(d.layers.keys.toList(), q)
        countLine.text = S("results", matched.size) +
            if (matched.size > LAYER_ROWS_CAP) " (" + LAYER_ROWS_CAP + ")" else ""
        for (name in matched.take(LAYER_ROWS_CAP)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8f), dp(6f), dp(4f), dp(6f))
                background = rounded(Theme.surface2, dp(16f), Theme.strokeSoft, dp(1f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(0, dp(4f), 0, dp(4f)) } }
            val swatchDot = View(this).apply {
                background = rounded(canvas.aciColor(canvas.layerColorAci(name)), dp(13f),
                    Theme.stroke, dp(1f)) }
            val swatch = FrameLayout(this).apply { isClickable = true
                contentDescription = S("prop_color")
                background = ripple(Color.TRANSPARENT, 14f)
                layoutParams = LinearLayout.LayoutParams(dp(42f), dp(42f))
                addView(swatchDot, FrameLayout.LayoutParams(dp(26f), dp(26f), Gravity.CENTER))
                setOnClickListener { canvas.cycleLayerColor(name)
                    swatchDot.background = rounded(
                        canvas.aciColor(canvas.layerColorAci(name)), dp(13f), Theme.stroke, dp(1f))
                    status.text = name + " ACI " + canvas.layerColorAci(name) } }
            row.addView(swatch)
            val nameCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) }
            val nameView = TextView(this).apply { text = name; textSize = 14.5f
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
            nameViews[name] = nameView; nameCol.addView(nameView)
            nameCol.addView(TextView(this).apply {
                text = S("layer_items", counts[name] ?: 0); textSize = 11.5f
                setTextColor(Theme.muted) })
            fun paintActive() { for ((n, tv) in nameViews) {
                val active = n == canvas.activeMarkLayer
                tv.setTextColor(if (active) Theme.gold else Theme.text)
                tv.typeface = if (active)
                    Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT } }
            paintActive()
            nameCol.setOnClickListener { canvas.activeMarkLayer = name
                paintActive(); status.text = S("active_layer", name) }
            // ضغط مطوّل: ملاءمة حدود الطبقة (عزل بصري دون إخفاء الباقي)
            nameCol.setOnLongClickListener {
                layerBounds(canvas.currentEntities(),
                    if (canvas.paperSpace) d.paperBoundsFlat else d.boundsFlat,
                    name)?.let { canvas.fitToBounds(it) }
                status.text = S("fit") + ": " + name; layersDlg.dismiss(); true }
            row.addView(nameCol)
            fun toggle(iconOn: Icon, iconOff: Icon, desc: String, initial: Boolean,
                       act: (Boolean) -> Unit): IconButton {
                var state = initial
                val b = IconButton(this, if (state) iconOn else iconOff, desc)
                b.selectedUi = state
                b.layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
                b.setOnClickListener { state = !state; b.selectedUi = state
                    b.iconView.icon = if (state) iconOn else iconOff; b.iconView.invalidate()
                    act(state) }
                return b }
            row.addView(toggle(Icon.EYE, Icon.EYE_OFF, S("layers") + ": " + name,
                canvas.isLayerVisible(name)) { canvas.setLayerVisible(name, it) })
            row.addView(toggle(Icon.SNOW, Icon.SNOW, S("freeze_word") + ": " + name,
                canvas.isFrozen(name)) { canvas.setFrozen(name, it) })
            row.addView(toggle(Icon.LOCK, Icon.LOCK, S("lock_word") + ": " + name,
                canvas.isLocked(name)) { canvas.setLocked(name, it) })
            val iso = IconButton(this, Icon.ISOLATE, S("isolate_word") + ": " + name)
            iso.layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
            iso.setOnClickListener { canvas.isolateLayer(name)
                status.text = S("isolate_word") + ": " + name; layersDlg.dismiss() }
            row.addView(iso)
            layout.addView(row) }
        }
        rebuild("")
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(t: Editable?) {
                rebuild(t?.toString() ?: "") }
            override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {} })
        val legend = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER; setPadding(dp(8f), dp(10f), dp(8f), dp(2f)) }
        for ((icon, key) in listOf(Icon.EYE to "layers", Icon.SNOW to "freeze_word",
                Icon.LOCK to "lock_word", Icon.ISOLATE to "isolate_word")) {
            legend.addView(IconView(this, icon, Theme.gold).apply {
                layoutParams = LinearLayout.LayoutParams(dp(16f), dp(16f)) })
            legend.addView(TextView(this).apply { text = S(key); textSize = 11.5f
                setTextColor(Theme.muted); setPadding(dp(4f), 0, dp(12f), 0) }) }
        outer.addView(legend)
        // إظهار/إخفاء الكل يغلق الحوار حتى لا تبقى مفاتيح الطبقات قديمة الحالة
        layersDlg = AlertDialog.Builder(this).setTitle(S("layers")).setView(outer)
            .setPositiveButton(S("all_on")) { _,_ -> canvas.allLayers(true) }
            .setNeutralButton(S("all_off")) { _,_ -> canvas.allLayers(false) }
            .setNegativeButton(S("done"), null).create(); layersDlg.styled() }
    // ---------- تخطيطات ----------
    private fun layoutsDialog() {
        val d = canvas.drawing ?: return toast(S("no_drawing"))
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lateinit var dlg: AlertDialog
        fun checkView(on: Boolean): View? = if (on) IconView(this, Icon.CHECK, Theme.gold).apply {
            layoutParams = LinearLayout.LayoutParams(dp(22f), dp(22f)) } else null
        layout.addView(menuRow(Icon.SAMPLE,
            S("model_space") + " (" + d.entities.size + ")", checkView(!canvas.paperSpace)) {
            canvas.setSpace(false); status.text = S("model_space"); dlg.dismiss() })
        if (d.paperEntities.isEmpty())
            layout.addView(menuRow(Icon.LAYOUTS, S("no_layouts")).apply { alpha = 0.45f })
        else layout.addView(menuRow(Icon.LAYOUTS,
            S("layout_space") + " (" + d.paperEntities.size + ")", checkView(canvas.paperSpace)) {
            canvas.setSpace(true); status.text = S("layout_space"); dlg.dismiss() })
        dlg = AlertDialog.Builder(this).setTitle(S("layouts_word")).setView(dialogScroll(layout))
            .setNegativeButton(S("close"), null).create(); dlg.styled() }
    // ---------- خصائص كاملة ----------
    private fun propertiesDialog() {
        val mark = canvas.selectedMark()
        val e = canvas.selectedEnt
        val sb = StringBuilder()
        if (e == null && mark == null) {
            // بلا تحديد: بطاقة الرسم نفسه (إحصاء مهندس سريع) لا رسالة ميتة
            val d0 = canvas.drawing ?: return toast(S("no_selection"))
            val st = drawingStats(d0)
            sb.append(d0.name).append('\n')
            sb.append(S("layer_items", st.total)).append("  •  ")
                .append(S("layers")).append(": ").append(st.layerCount).append('\n')
            if (st.paperTotal > 0) sb.append(S("layout_space")).append(": ")
                .append(st.paperTotal).append('\n')
            if (st.textCount > 0) sb.append(S("type_text")).append(": ")
                .append(st.textCount).append('\n')
            if (st.blockKinds > 0) sb.append(S("block_counts")).append(": ")
                .append(st.blockKinds).append(" × ").append(st.blockInserts).append('\n')
            val kindKey = mapOf("خط" to "type_line", "دائرة" to "type_circle",
                "قوس" to "type_arc", "متعدد خطوط" to "type_poly",
                "نص" to "type_text", "نقطة" to "type_point")
            for ((k, n) in st.byKind) sb.append(kindKey[k]?.let { S(it) } ?: k)
                .append(": ").append(n).append('\n')
            val b = d0.bounds
            sb.append(canvas.fmtP(b[2] - b[0])).append(" × ")
                .append(canvas.fmtP(b[3] - b[1]))
            if (d0.units.isNotEmpty()) sb.append("  •  ").append(S("unit", d0.units))
            sb.append('\n')
        }
        if (mark != null) {
            sb.append(S("select_mark")).append(": ").append(markKindLabel(mark.kind)).append('\n')
            sb.append(S("prop_layer")).append(": ").append(mark.layer).append('\n')
            if (mark.text.isNotEmpty()) sb.append(S("type_text")).append(": ").append(mark.text).append('\n')
            val c = overlayCentroid(mark)
            sb.append("X=").append(canvas.fmtP(c.x)).append("  Y=").append(canvas.fmtP(c.y)).append('\n')
            var l = 0.0; for (i in 1 until mark.pts.size) l += mark.pts[i].dist(mark.pts[i-1])
            if (mark.kind == "circle" && mark.pts.size >= 2) {
                val r = mark.pts[0].dist(mark.pts[1])
                sb.append("R=").append(canvas.fmtP(r)).append("  ⌀=").append(canvas.fmtP(r*2)).append('\n')
                sb.append(S("prop_area")).append(": ").append(canvas.fmtP(Math.PI*r*r)).append('\n') }
            else if (l > 0) sb.append(S("prop_length")).append(": ").append(canvas.fmtP(l)).append('\n')
            if (mark.value != 0.0) sb.append("= ").append(canvas.fmtP(mark.value)).append('\n')
        } else if (e != null) {
            val typeKey = when (e) { is LineE -> "type_line"; is PolyE -> "type_poly"
                is TextE -> "type_text"; is PointE -> "type_point"; is FillE -> "type_poly"; is MaskE -> "type_poly"
                is CircleE -> if (e.a1 - e.a0 >= 359.9) "type_circle" else "type_arc" }
            sb.append(S("prop_type")).append(": ").append(S(typeKey)).append('\n')
            sb.append(S("prop_layer")).append(": ").append(e.layer).append('\n')
            val resolved = if (e.color == 256 || e.color == 0) canvas.layerColorAci(e.layer) else e.color
            sb.append(S("prop_color")).append(": ").append(e.color)
                .append(" → ").append(resolved).append('\n')
            sb.append(S("prop_geom")).append(": ").append(e.describeWith { k, a -> S(k, *a) }).append('\n')
            val b = e.bounds()
            sb.append("X ").append(canvas.fmtP(b[0])).append("…").append(canvas.fmtP(b[2]))
                .append("  Y ").append(canvas.fmtP(b[1])).append("…").append(canvas.fmtP(b[3])).append('\n')
            val len = entityLength(e); val area = entityArea(e)
            if (len > 0) sb.append(S("prop_length")).append(": ").append(canvas.fmtP(len)).append('\n')
            if (area > 0) sb.append(S("prop_area")).append(": ").append(canvas.fmtP(area)).append('\n')
            if (e is CircleE) sb.append("R=").append(canvas.fmtP(e.r))
                .append("  ⌀=").append(canvas.fmtP(e.r*2)).append('\n')
            if (e is TextE) sb.append(S("type_text")).append(": ").append(e.text)
                .append("\nH=").append(canvas.fmtP(e.h)).append("  ∠").append(canvas.fmtP(e.rot)).append("°")
                .append("\n").append(e.style).append(" ").append(e.font)
                .append(" W=").append(canvas.fmtP(e.widthFactor)).append("\n")
            if (e is FillE) sb.append(e.fillKind).append(" ").append(e.patternName)
                .append(" ∠").append(canvas.fmtP(e.angleDeg)).append("\n")
            canvas.drawing?.layerMeta?.get(e.layer)?.let {
                sb.append(it).append("\n") }
        }
        val d = canvas.drawing
        if (d != null && (d.dwgWarnings > 0 || d.skipped.isNotEmpty() ||
                d.sourceNote.isNotEmpty()))
            sb.append('\n').append(lossText(d))
        AlertDialog.Builder(this).setTitle(S("properties")).setMessage(sb.toString().trim())
            .setPositiveButton(S("done"), null).create().styled() }
    // ---------- بحث واستبدال ----------
    private fun searchDialog() {
        val d = canvas.drawing ?: return toast(S("no_drawing"))
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16f),dp(10f),dp(16f),dp(4f)) }
        val input = styledInput(S("search_hint"))
        val repl = styledInput(S("replacement_hint"))
        layout.addView(input); layout.addView(repl)
        AlertDialog.Builder(this).setTitle(S("search")).setView(layout)
            .setPositiveButton(S("search_btn")) { _,_ ->
                val q = input.text.toString().trim()
                if (q.isEmpty()) { toast(S("enter_query")); return@setPositiveButton }
                // بحث موحّد 0.10.0: نصوص وطبقات وكتل وعلامات، مطبّع
                // عربيًا وبسقف عرض معلن في العنوان (لا آلاف صفوف حوار)
                val outcome = searchDrawing(d, canvas.overlays, q)
                if (outcome.total == 0) toast(S("no_results", q))
                else { val labels = outcome.hits.map { h -> when (h.kind) {
                        HitKind.LAYER -> S("layers") + ": " + h.label
                        HitKind.BLOCK -> S("block_counts") + ": " + h.label
                        HitKind.TEXT -> h.label + "  •  " + h.layer
                        HitKind.MARK -> S("select_mark") + ": " + h.label } }
                        .toTypedArray()
                    val title = S("results", outcome.total) +
                        if (outcome.total > outcome.hits.size)
                            " (" + outcome.hits.size + ")" else ""
                    AlertDialog.Builder(this).setTitle(title)
                        .setItems(labels) { _, w -> val h = outcome.hits[w]
                            when (h.kind) {
                                HitKind.TEXT -> h.ent?.let { canvas.focusOn(it) }
                                HitKind.LAYER -> { canvas.isolateLayer(h.layer)
                                    layerBounds(canvas.currentEntities(),
                                        if (canvas.paperSpace) d.paperBoundsFlat
                                        else d.boundsFlat, h.layer)
                                        ?.let { canvas.fitToBounds(it) }
                                    status.text = S("isolate_word") + ": " + h.layer }
                                HitKind.BLOCK -> status.text =
                                    S("block_counts") + ": " + h.label
                                HitKind.MARK -> { val m =
                                        canvas.overlays.getOrNull(h.markIndex)
                                    if (m != null) { canvas.selectOverlay(h.markIndex)
                                        if (m.pts.isNotEmpty())
                                            canvas.gotoXY(m.pts[0].x, m.pts[0].y) } } } }
                        .setNegativeButton(S("close"), null).create().styled() } }
            .setNeutralButton(S("replace_word")) { _,_ ->
                val q = input.text.toString().trim()
                if (q.isEmpty()) { toast(S("enter_query")); return@setNeutralButton }
                if (canvas.isLocked(canvas.activeMarkLayer))
                    return@setNeutralButton toast(S("locked_layer", canvas.activeMarkLayer))
                val news = replaceAsMarks(d.texts(), canvas.overlays, q,
                    repl.text.toString(), canvas.activeMarkLayer)
                if (news.isEmpty()) toast(S("no_results", q))
                else { canvas.addOverlaysBatch(news)
                    status.text = S("replace_done", news.size); toast(S("replace_done", news.size)) } }
            .setNegativeButton(S("cancel"), null).create().styled() }
    /** رسالة خطأ بلغة الواجهة من رمز الجسر/المحلل أو استثناء عام. */
    private fun errText(e: Throwable): String = when (e) {
        is OutOfMemoryError -> S("err_oom")
        is LinkageError -> S("dwg_no_lib")
        else -> {
            val msg = e.message ?: ""
            if (e is CrossUserFileException || e is SecurityException ||
                msg.contains("INTERACT_ACROSS_USERS") || msg.contains("resolveContentProvider"))
                S("cross_user")
            else if (msg.matches(Regex("[A-Z_]+(:.*)?")) && msg.contains('_')) {
                val (key, detail) = errorKeyFor(msg)
                // تفصيل تقني فقط إن كان رمزًا قصيرًا معروف الشكل
                if (detail != null && detail.matches(Regex("0x[0-9a-fA-F]+"))) S(key, detail)
                else S(key)
            } else S("err_generic") // لا رسالة استثناء خام للمستخدم أبدًا
        }
    }
    private fun autosaveMarks() {
        val key = currentKey ?: return
        prefs.edit().putString("autosave_uri", key)
            .putString("marks:$key", encodeOverlays(canvas.overlays)).apply()
    }
    override fun onPause() { super.onPause(); autosaveMarks() }
    /** سجل فقدان كامل قابل للتمرير: تحذيرات DWG + متجاوزات المحلل، بلا قصّ. */
    private fun lossText(d: Drawing): String {
        val sb = StringBuilder()
        if (d.truncated) sb.append(S("truncated_notice")).append("\n")
        if (d.dwgWarnings > 0) {
            sb.append(S("dwg_partial", d.dwgWarnings))
            if (d.dwgWarningCode.isNotEmpty() && d.dwgWarningCode != "0x0")
                sb.append(" (").append(d.dwgWarningCode).append(")")
            sb.append("\n")
        } else if (d.dwgWarnings == 0 && d.sourceNote.isNotEmpty())
            sb.append(d.sourceNote).append("\n")
        if (d.skipped.isEmpty()) sb.append(S("skipped_none"))
        else sb.append(d.skipped.entries.joinToString("\n") { e ->
            val k = skippedKeyFor(e.key)
            (if (k != null) S(k) else e.key) + "×" + e.value })
        if ((d.skipped["DIMENSION"] ?: 0) > 0)
            sb.append("\n").append(S("dim_warn"))
        return sb.toString()
    }
    private fun lossDialog() {
        val d = canvas.drawing ?: return
        val tv = TextView(this).apply { text = lossText(d); textSize = 14.5f
            setTextColor(Theme.text); setPadding(dp(20f), dp(14f), dp(20f), dp(8f))
            setLineSpacing(0f, 1.3f) }
        AlertDialog.Builder(this).setTitle(S("loss_title"))
            .setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton(S("done"), null).create().styled()
    }
    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()
}
