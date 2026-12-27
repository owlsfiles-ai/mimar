// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import kotlin.math.max

/**
 * منطق 0.10.0 النقي (بلا Android): مكتبة مرتبة ومفضلة ملفات، بحث موحّد
 * في الرسم، فلترة طبقات، إحصاء رسم، وحدود طبقة/مصغّرة آمنة. كل دالة هنا
 * مختبرة وحدةً في Library100Test؛ الواجهة في MainActivity/CadView فقط.
 */

// ---------- الأخيرة مرتبة: إصلاح فقد الترتيب في StringSet ----------
// قبل 0.10.0 حُفظت الأخيرة في SharedPreferences StringSet ففقدت ترتيب
// الفتح تمامًا (تكرار المجموعة غير مرتب) و«reversed()» كان وهمًا. الآن
// سلسلة واحدة بسطر لكل مدخل، الأحدث أولًا، مع ترحيل القديم عند أول قراءة.
const val RECENTS_CAP = 30
const val FAVORITES_CAP = 100
const val LAYER_ROWS_CAP = 250
const val SEARCH_HITS_CAP = 200

/** ترميز مرتب (الأحدث أولًا كما تُمرَّر) مع إزالة تكرار uri بإبقاء الأحدث. */
fun encodeRecentsOrdered(list: List<LibEntry>, cap: Int = RECENTS_CAP): String {
    val seen = HashSet<String>(); val out = ArrayList<String>()
    for (e in list) { if (out.size >= cap) break
        if (seen.add(e.uri)) out.add(e.encode()) }
    return out.joinToString("\n")
}
fun decodeRecentsOrdered(s: String?, cap: Int = RECENTS_CAP): MutableList<LibEntry> {
    if (s.isNullOrEmpty()) return ArrayList()
    val seen = HashSet<String>(); val out = ArrayList<LibEntry>()
    for (line in s.split("\n")) { if (out.size >= cap) break
        val e = LibEntry.decode(line) ?: continue
        if (seen.add(e.uri)) out.add(e) }
    return out
}
/** ترحيل مجموعة ما قبل 0.10.0: لا ترتيب محفوظ فيها، فالأقرب للصدق
 *  ترتيبها بتاريخ آخر فتح تنازليًا (المجهول آخرًا) ثم الاسم. */
fun migrateLegacyRecents(legacy: Collection<String>): MutableList<LibEntry> {
    val seen = HashSet<String>()
    return legacy.mapNotNull { LibEntry.decode(it) }
        .filter { seen.add(it.uri) }
        .sortedWith(compareByDescending<LibEntry> { it.date }
            .thenBy { it.name.lowercase() })
        .take(RECENTS_CAP).toMutableList()
}
/** فتح ملف: يتصدّر القائمة ويُزال أي مدخل أقدم له (LRU حقيقي). */
fun touchRecent(list: List<LibEntry>, entry: LibEntry,
                cap: Int = RECENTS_CAP): MutableList<LibEntry> {
    val out = ArrayList<LibEntry>(minOf(cap, list.size + 1)); out.add(entry)
    for (e in list) { if (out.size >= cap) break
        if (e.uri != entry.uri) out.add(e) }
    return out
}

// ---------- مفضلة الملفات ----------
fun encodeFavorites(uris: Collection<String>): String =
    uris.filter { it.isNotEmpty() && !it.contains('\n') }
        .distinct().take(FAVORITES_CAP).joinToString("\n")
fun decodeFavorites(s: String?): LinkedHashSet<String> =
    if (s.isNullOrEmpty()) LinkedHashSet()
    else s.split("\n").filter { it.isNotEmpty() }
        .take(FAVORITES_CAP).toCollection(LinkedHashSet())
/** تبديل مفضلة؛ الأحدث تفضيلًا أولًا، وسقف صريح لا نمو بلا حد. */
fun toggleFavorite(favs: Collection<String>, uri: String): LinkedHashSet<String> {
    val out = LinkedHashSet<String>()
    if (uri !in favs) out.add(uri)
    for (u in favs) if (u != uri && out.size < FAVORITES_CAP) out.add(u)
    return out
}
/**
 * ترتيب المكتبة وبحثها: المفضلة أولًا (بترتيب تفضيلها)، ثم الأخيرة
 * بترتيب فتحها؛ والبحث مطبّع عربيًا (همزات/ة/تشكيل) في الاسم والصيغة.
 */
fun libraryView(entries: List<LibEntry>, favorites: Collection<String>,
                query: String): List<LibEntry> {
    val q = normalizeSearch(query)
    val matched = if (q.isEmpty()) entries else entries.filter {
        normalizeSearch(it.name).contains(q) ||
            normalizeSearch(it.format).contains(q) }
    if (favorites.isEmpty()) return matched
    val rank = HashMap<String, Int>()
    favorites.forEachIndexed { i, u -> rank.putIfAbsent(u, i) }
    // فرز مستقر: المفضلة بترتيبها، وغيرها بترتيب الأخيرة كما هو
    return matched.sortedWith(compareBy { rank[it.uri] ?: Int.MAX_VALUE })
}

// ---------- بحث موحّد في الرسم: نصوص + طبقات + كتل ----------
enum class HitKind { TEXT, LAYER, BLOCK, MARK }
data class SearchHit(val kind: HitKind, val label: String,
                     val layer: String, val ent: Ent? = null,
                     val markIndex: Int = -1)
data class SearchOutcome(val hits: List<SearchHit>, val total: Int)

/**
 * بحث واحد يغطي ما يبحث عنه المهندس فعلًا: نصوص الرسم، أسماء الطبقات،
 * أسماء الكتل وعددها، وعلامات المستخدم. مطبّع عربيًا، وبسقف عرض معلن
 * (total كامل دائمًا فلا قصّ صامت). مسح خطي واحد بلا قوائم وسيطة كبيرة:
 * النصوص تُفحص من entities مباشرة لا texts() التي تنسخ قائمة.
 */
fun searchDrawing(d: Drawing, marks: List<Overlay>, query: String,
                  cap: Int = SEARCH_HITS_CAP): SearchOutcome {
    val q = normalizeSearch(query)
    if (q.isEmpty()) return SearchOutcome(emptyList(), 0)
    val hits = ArrayList<SearchHit>(); var total = 0
    fun add(h: SearchHit) { total++; if (hits.size < cap) hits.add(h) }
    for (name in d.layers.keys)
        if (normalizeSearch(name).contains(q)) add(SearchHit(HitKind.LAYER, name, name))
    for ((name, count) in d.blockCounts)
        if (normalizeSearch(name).contains(q))
            add(SearchHit(HitKind.BLOCK, "$name × $count", ""))
    for (e in d.entities) if (e is TextE && normalizeSearch(e.text).contains(q))
        add(SearchHit(HitKind.TEXT, e.text, e.layer, e))
    for ((i, m) in marks.withIndex())
        if ((m.kind == "text" || m.kind == "note") &&
            normalizeSearch(m.text).contains(q))
            add(SearchHit(HitKind.MARK, m.text, m.layer, null, i))
    return SearchOutcome(hits, total)
}

// ---------- طبقات: فلترة وحدود ----------
/** فلترة طبقات للعرض: المطابق التام ثم البادئ ثم المحتوي، وداخل كل
 *  مرتبة الترتيب الأصلي (فرز مستقر)؛ بلا استعلام الكل كما هو. */
fun filterLayers(names: List<String>, query: String): List<String> {
    val q = normalizeSearch(query)
    if (q.isEmpty()) return names
    fun rank(n: String): Int { val t = normalizeSearch(n)
        return when { t == q -> 0; t.startsWith(q) -> 1; t.contains(q) -> 2
            else -> 3 } }
    return names.filter { rank(it) < 3 }.sortedBy { rank(it) }
}
/** حدود كيانات طبقة واحدة من الحدود المسطحة إن وُجدت (بلا e.bounds()
 *  لكل كيان)، وإلا حسابًا مباشرًا؛ null إن لا كيان لها. */
fun layerBounds(ents: List<Ent>, flat: DoubleArray?, layer: String): DoubleArray? {
    var b: DoubleArray? = null
    val useFlat = flat != null && flat.size == ents.size * 4
    for (i in ents.indices) { if (ents[i].layer != layer) continue
        val o = i * 4
        val eb = if (useFlat) doubleArrayOf(flat!![o], flat[o+1], flat[o+2], flat[o+3])
                 else ents[i].bounds()
        if (!eb.all { it.isFinite() }) continue
        val cur = b
        if (cur == null) b = eb.copyOf() else {
            if (eb[0] < cur[0]) cur[0] = eb[0]; if (eb[1] < cur[1]) cur[1] = eb[1]
            if (eb[2] > cur[2]) cur[2] = eb[2]; if (eb[3] > cur[3]) cur[3] = eb[3] } }
    return b
}

// ---------- إحصاء الرسم لخصائص بلا تحديد ----------
data class DrawingStats(val total: Int, val paperTotal: Int,
    val byKind: List<Pair<String, Int>>, val layerCount: Int,
    val blockKinds: Int, val blockInserts: Int, val textCount: Int)
fun drawingStats(d: Drawing): DrawingStats {
    val kinds = LinkedHashMap<String, Int>(); var texts = 0
    for (e in d.entities) { kinds[e.kind] = (kinds[e.kind] ?: 0) + 1
        if (e is TextE) texts++ }
    return DrawingStats(d.entities.size, d.paperEntities.size,
        kinds.entries.sortedByDescending { it.value }.map { it.key to it.value },
        d.layers.size, d.blockCounts.size,
        d.blockCounts.values.sum(), texts)
}

// ---------- مصغّرة آمنة وممثّلة ----------
/** مقياس مصغّرة لا ينفجر عند حدود منحلّة (نقطة/خط أفقي/عمودي/NaN):
 *  قبل 0.10.0 كان القسمة على صفر تعطي Infinity فتختفي المصغّرة. */
fun thumbScale(bounds: DoubleArray, wPx: Double, hPx: Double): Double {
    val bw = bounds[2] - bounds[0]; val bh = bounds[3] - bounds[1]
    val sx = if (bw.isFinite() && bw > 0) wPx / bw else Double.POSITIVE_INFINITY
    val sy = if (bh.isFinite() && bh > 0) hPx / bh else Double.POSITIVE_INFINITY
    val s = minOf(sx, sy)
    return if (s.isFinite() && s > 0) s else 1.0
}
/** خطوة عيّنة للمصغّرة: تمثيل الرسم كله لا أول 4000 كيان فقط. */
fun thumbStride(count: Int, cap: Int = 4000): Int =
    if (count <= cap || cap <= 0) 1 else (count + cap - 1) / cap

/** سقف إشارات العرض المحفوظة: الأحدث يبقى والأقدم يُسقط صراحة. */
fun capBookmarks(list: List<ViewBookmark>, cap: Int = 50): List<ViewBookmark> =
    if (list.size <= cap) list else list.takeLast(cap)
