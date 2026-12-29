// SPDX-License-Identifier: GPL-3.0-or-later
package com.owl.mimar
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.*

/** نظام تصميم «مِعمار» 0.3.0 — زمردي عميق وذهبي، أيقونات متجهية مرسومة برمجيًا. */
object Theme {
    val bg = Color.rgb(7, 21, 18)            // خلفية التطبيق
    val surface = Color.rgb(13, 33, 28)      // أشرطة وبطاقات
    val surface2 = Color.rgb(18, 48, 42)     // بطاقة مرتفعة / حقل
    val emerald = Color.rgb(11, 61, 51)      // الشريط العلوي
    val emeraldDeep = Color.rgb(8, 42, 36)
    val stroke = Color.argb(46, 140, 220, 195)
    val strokeSoft = Color.argb(26, 140, 220, 195)
    val gold = Color.rgb(232, 197, 110)
    val goldDeep = Color.rgb(201, 164, 76)
    val goldSoft = Color.argb(52, 232, 197, 110)
    val teal = Color.rgb(45, 212, 168)
    val text = Color.rgb(242, 245, 240)
    val muted = Color.rgb(168, 196, 186)     // تباين ≥7:1 على surface
    val faint = Color.rgb(126, 156, 146)
    val danger = Color.rgb(255, 138, 128)
    val canvasBg = Color.rgb(8, 26, 22)
}
/**
 * اختيار لغة الواجهة (0.9.0): الافتراضي «تلقائية» تتبع لغة الجهاز من
 * اللغات العشرين المدعومة، وغير المدعومة تعود للإنجليزية. الاختيار
 * اليدوي المحفوظ يتقدّم دائمًا، و«auto» يعيد الاتباع. منطق صافٍ قابل
 * للاختبار بلا أندرويد: المدخلات وسوم BCP-47 كما يعطيها النظام.
 */
object LangChoice {
    const val AUTO = "auto"
    val SUPPORTED = listOf("ar", "en", "fr", "de", "es", "ur", "id", "fa", "ps", "tr",
        "pt", "zh-CN", "zh-TW", "ja", "ko", "fil", "bn", "ru", "sw", "hi")
    val RTL = setOf("ar", "ur", "fa", "ps")
    fun isRtl(code: String) = code in RTL
    /** هل الاختيار المحفوظ يدوي صالح؟ (null/auto/قيمة فاسدة = تلقائية) */
    fun isManual(saved: String?) = saved != null && saved in SUPPORTED
    /**
     * اللغة الفعّالة: يدوي محفوظ أولًا، وإلا أول لغة جهاز مدعومة
     * بترتيب تفضيل النظام، وإلا الإنجليزية.
     */
    fun resolve(saved: String?, deviceTags: List<String>): String {
        if (isManual(saved)) return saved!!
        for (tag in deviceTags) match(tag)?.let { return it }
        return "en"
    }
    /** مطابقة وسم جهاز واحد بلغة مدعومة أو null. */
    fun match(tag: String): String? {
        val parts = tag.trim().replace('_', '-').split('-').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        var lang = parts[0].lowercase()
        // رموز قديمة يصدرها أندرويد/جافا لبعض اللغات
        lang = when (lang) { "in" -> "id"; "tl" -> "fil"; "iw" -> "he"; "ji" -> "yi"; else -> lang }
        if (lang == "zh") {
            val script = parts.getOrNull(1)?.lowercase()
            val region = parts.lastOrNull()?.uppercase()
            return when {
                script == "hant" || region in setOf("TW", "HK", "MO") -> "zh-TW"
                else -> "zh-CN" // Hans أو CN/SG أو zh مجردة: المبسطة
            }
        }
        return if (lang in SUPPORTED) lang else null
    }
}

/**
 * الأرقام (باعتماد حمزة 2026-12-27): الغربية 1234567890 هي الأصل
 * دائمًا مهما كانت لغة الجهاز، والشرقية ١٢٣٤٥٦٧٨٩٠ اختيار صريح من
 * الإعدادات فقط. التحويل في طبقة العرض وحدها: صيغ الملفات والأوامر
 * والقيم المحفوظة تبقى غربية دائمًا.
 */
object Numerals {
    const val WESTERN = "western"
    const val EASTERN = "eastern"
    /** الحالة الحية للعرض؛ تُضبط من الإعدادات في applySettings. */
    var eastern = false
    /** المحفوظ الفاسد أو الغائب = غربية، لا اتباع للغة الجهاز. */
    fun resolve(saved: String?) = if (saved == EASTERN) EASTERN else WESTERN
    fun apply(s: String): String {
        val out = StringBuilder(s.length)
        for (c in s) out.append(when {
            eastern && c in '0'..'9' -> '٠' + (c - '0')
            !eastern && c in '٠'..'٩' -> '0' + (c - '٠')
            !eastern && c in '۰'..'۹' -> '0' + (c - '۰')
            else -> c })
        return out.toString() }
}

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density).roundToInt()
fun Context.sp(v: Float): Float = v // TextView.textSize بوحدة sp أصلًا

fun rounded(fill: Int, radiusPx: Int, strokeColor: Int = 0, strokePx: Int = 0) =
    GradientDrawable().apply { shape = GradientDrawable.RECTANGLE; cornerRadius = radiusPx.toFloat()
        setColor(fill); if (strokePx > 0) setStroke(strokePx, strokeColor) }

fun Context.ripple(fill: Int, radiusDp: Float, strokeColor: Int = 0): RippleDrawable {
    val content = rounded(fill, dp(radiusDp), strokeColor, if (strokeColor != 0) max(1, dp(1f)) else 0)
    val mask = rounded(Color.WHITE, dp(radiusDp))
    return RippleDrawable(ColorStateList.valueOf(Color.argb(70, 232, 197, 110)), content, mask)
}
fun Context.gradientBar(): GradientDrawable = GradientDrawable(
    GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Theme.emerald, Theme.emeraldDeep))

enum class Icon { LOGO, MENU, FIT, SEARCH, DUAL, UNDO, REDO, EXPORT, DIM, DIST, ANGLE, RADIUS,
    COORD, XY, AREA, PERIMETER, LAYERS, LAYOUTS, PROPS, EYE, EYE_OFF, SELECT, MOVE, COPY, ROTATE,
    SCALE, MIRROR, OFFSET, TRIM, EDIT_TEXT, DELETE, CLEAR, LINE, CIRCLE, RECT, FREE, TEXT, NOTE,
    FOLDER, LIBRARY, SAMPLE, SETTINGS, HELP, FORMATS, LANGUAGE, CHECK, CHEVRON, SNOW, LOCK,
    ISOLATE, CLOSE, BACKSPACE, SAVE, PENCIL, RULER, MAGNET, COMPASS, MAGNIFIER, SCREEN, SUN,
    GRID, SHIELD, DECIMAL, PALETTE, LINEWIDTH, TARGET, COMMAND, STAR, SHARE, PLUS, MINUS }

/** أيقونة خطية على شبكة 24×24، سماكة موحدة ونهايات مستديرة — لا رموز نصية ولا إيموجي. */
class IconView(ctx: Context, var icon: Icon, tint: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    var tint: Int = tint
        set(v) { field = v; invalidate() }
    private var s = 1f; private var ox = 0f; private var oy = 0f
    private fun x(v: Float) = ox + v * s
    private fun y(v: Float) = oy + v * s
    private fun line(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) =
        c.drawLine(x(x1), y(y1), x(x2), y(y2), p)
    private fun poly(c: Canvas, vararg pts: Float, close: Boolean = false) {
        val path = Path(); var i = 0
        while (i < pts.size) { if (i == 0) path.moveTo(x(pts[i]), y(pts[i + 1]))
            else path.lineTo(x(pts[i]), y(pts[i + 1])); i += 2 }
        if (close) path.close(); c.drawPath(path, p) }
    private fun rect(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float = 0f) =
        c.drawRoundRect(RectF(x(l), y(t), x(r), y(b)), rad * s, rad * s, p)
    private fun circ(c: Canvas, cx: Float, cy: Float, r: Float) = c.drawCircle(x(cx), y(cy), r * s, p)
    private fun dot(c: Canvas, cx: Float, cy: Float, r: Float = 1.1f) = c.drawCircle(x(cx), y(cy), r * s, fill)
    private fun arc(c: Canvas, l: Float, t: Float, r: Float, b: Float, start: Float, sweep: Float) =
        c.drawArc(RectF(x(l), y(t), x(r), y(b)), start, sweep, false, p)
    override fun onDraw(c: Canvas) {
        val size = min(width, height).toFloat(); s = size / 24f
        ox = (width - size) / 2f; oy = (height - size) / 2f
        p.color = tint; fill.color = tint; p.strokeWidth = 1.8f * s
        when (icon) {
            Icon.LOGO -> { poly(c, 4f,20f, 4f,9f, 11f,9f, 11f,13f, 20f,13f, 20f,20f, close = true)
                line(c, 4f,15f, 11f,15f); line(c, 15f,20f, 15f,13f)
                line(c, 16.5f,3.5f, 13f,9f); line(c, 16.5f,3.5f, 20f,9f); dot(c, 16.5f,3.5f, 1.4f) }
            Icon.MENU -> { line(c, 4f,7f, 20f,7f); line(c, 4f,12f, 20f,12f); line(c, 4f,17f, 14f,17f) }
            Icon.FIT -> { poly(c, 4f,9f, 4f,4f, 9f,4f); poly(c, 15f,4f, 20f,4f, 20f,9f)
                poly(c, 20f,15f, 20f,20f, 15f,20f); poly(c, 9f,20f, 4f,20f, 4f,15f) }
            Icon.SEARCH -> { circ(c, 10.5f, 10.5f, 6f); line(c, 15f,15f, 20.5f,20.5f) }
            Icon.DUAL -> { rect(c, 3.5f, 4f, 20.5f, 20f, 2f); line(c, 3.5f,12f, 20.5f,12f) }
            Icon.UNDO -> { arc(c, 5f,5f, 19f,19f, 200f, 250f); poly(c, 4.5f,5f, 4.5f,10f, 9.5f,10f) }
            Icon.REDO -> { arc(c, 5f,5f, 19f,19f, -20f, -250f); poly(c, 19.5f,5f, 19.5f,10f, 14.5f,10f) }
            Icon.EXPORT -> { line(c, 12f,3.5f, 12f,14f); poly(c, 7f,9f, 12f,14f, 17f,9f)
                poly(c, 4.5f,15f, 4.5f,20f, 19.5f,20f, 19.5f,15f) }
            Icon.SAVE -> { poly(c, 5f,4f, 16f,4f, 19.5f,7.5f, 19.5f,20f, 5f,20f, close = true)
                rect(c, 8f, 4f, 15f, 9f); rect(c, 8f, 14f, 16f, 20f) }
            Icon.DIM -> { line(c, 4f,8f, 4f,16f); line(c, 20f,8f, 20f,16f)
                line(c, 4f,12f, 20f,12f); poly(c, 7.5f,9f, 4f,12f, 7.5f,15f)
                poly(c, 16.5f,9f, 20f,12f, 16.5f,15f) }
            Icon.DIST, Icon.RULER -> { rect(c, 3f, 9f, 21f, 15f, 1.5f)
                line(c, 7.5f,9f, 7.5f,12.5f); line(c, 12f,9f, 12f,12.5f); line(c, 16.5f,9f, 16.5f,12.5f) }
            Icon.ANGLE -> { poly(c, 20f,19f, 5f,19f, 14f,5f); arc(c, 5f,11f, 13f,19f, 0f, -57f) }
            Icon.RADIUS -> { circ(c, 12f, 12f, 8.5f); line(c, 12f,12f, 18f,6f); dot(c, 12f,12f) }
            Icon.COORD -> { line(c, 12f,3.5f, 12f,20.5f); line(c, 3.5f,12f, 20.5f,12f)
                circ(c, 12f, 12f, 4.5f); dot(c, 12f,12f) }
            Icon.XY -> { line(c, 5f,19f, 5f,5f); poly(c, 2.8f,7.5f, 5f,5f, 7.2f,7.5f)
                line(c, 5f,19f, 19f,19f); poly(c, 16.5f,16.8f, 19f,19f, 16.5f,21.2f)
                dot(c, 14f, 10f, 1.6f) }
            Icon.AREA -> { rect(c, 4.5f, 4.5f, 19.5f, 19.5f, 1f)
                line(c, 4.5f,19.5f, 19.5f,4.5f) }
            Icon.PERIMETER -> { poly(c, 5f,19f, 5f,8f, 13f,5f, 19f,10f, 19f,19f, close = true)
                dot(c, 5f,19f); dot(c, 5f,8f); dot(c, 13f,5f); dot(c, 19f,10f); dot(c, 19f,19f) }
            Icon.LAYERS -> { poly(c, 12f,4f, 21f,9f, 12f,14f, 3f,9f, close = true)
                poly(c, 3.5f,13.5f, 12f,18f, 20.5f,13.5f); poly(c, 3.5f,17.5f, 12f,22f, 20.5f,17.5f) }
            Icon.LAYOUTS -> { rect(c, 3.5f, 5f, 15f, 19f, 1.5f); poly(c, 15f,8f, 20.5f,8f, 20.5f,19f) }
            Icon.PROPS -> { line(c, 5f,7f, 19f,7f); circ(c, 15f, 7f, 2.2f)
                line(c, 5f,12f, 19f,12f); circ(c, 9f, 12f, 2.2f)
                line(c, 5f,17f, 19f,17f); circ(c, 16f, 17f, 2.2f) }
            Icon.EYE -> { val path = Path(); path.moveTo(x(2.5f), y(12f))
                path.quadTo(x(12f), y(4f), x(21.5f), y(12f))
                path.quadTo(x(12f), y(20f), x(2.5f), y(12f)); c.drawPath(path, p); circ(c, 12f, 12f, 3.2f) }
            Icon.EYE_OFF -> { val path = Path(); path.moveTo(x(2.5f), y(12f))
                path.quadTo(x(12f), y(4f), x(21.5f), y(12f))
                path.quadTo(x(12f), y(20f), x(2.5f), y(12f)); c.drawPath(path, p)
                line(c, 4f,20f, 20f,4f) }
            Icon.SELECT -> { poly(c, 6f,3.5f, 18f,12f, 12.5f,13f, 15f,19.5f, 12f,20.5f, 9.5f,14.5f, 6f,17.5f, close = true) }
            Icon.MOVE -> { line(c, 12f,3.5f, 12f,20.5f); line(c, 3.5f,12f, 20.5f,12f)
                poly(c, 9f,6.5f, 12f,3.5f, 15f,6.5f); poly(c, 9f,17.5f, 12f,20.5f, 15f,17.5f)
                poly(c, 6.5f,9f, 3.5f,12f, 6.5f,15f); poly(c, 17.5f,9f, 20.5f,12f, 17.5f,15f) }
            Icon.COPY -> { rect(c, 8.5f, 8.5f, 20f, 20f, 2f)
                poly(c, 15.5f,8.5f, 15.5f,4.5f, 4.5f,4.5f, 4.5f,15.5f, 8.5f,15.5f) }
            Icon.ROTATE -> { arc(c, 5f,5f, 19f,19f, -40f, 290f); poly(c, 19.5f,4f, 19.5f,9.5f, 14f,9.5f) }
            Icon.SCALE -> { rect(c, 4f, 12f, 12f, 20f, 1f); rect(c, 10f, 4f, 20f, 14f, 1f) }
            Icon.MIRROR -> { line(c, 12f,3.5f, 12f,20.5f)
                poly(c, 9f,8f, 4.5f,12f, 9f,16f, close = true)
                poly(c, 15f,8f, 19.5f,12f, 15f,16f, close = true) }
            Icon.OFFSET -> { rect(c, 6f, 6f, 18f, 18f, 1f)
                poly(c, 10f,3.5f, 20.5f,3.5f, 20.5f,14f) }
            Icon.TRIM -> { circ(c, 6.5f, 6.5f, 2.8f); circ(c, 6.5f, 17.5f, 2.8f)
                line(c, 8.8f,8.2f, 20f,18f); line(c, 8.8f,15.8f, 20f,6f) }
            Icon.EDIT_TEXT -> { rect(c, 4f, 4.5f, 20f, 19.5f, 2f)
                line(c, 8f,9f, 16f,9f); line(c, 8f,13f, 13.5f,13f) }
            Icon.DELETE -> { line(c, 4.5f,6.5f, 19.5f,6.5f)
                poly(c, 6.5f,6.5f, 7.5f,20f, 16.5f,20f, 17.5f,6.5f)
                poly(c, 9.5f,6.5f, 9.5f,4f, 14.5f,4f, 14.5f,6.5f)
                line(c, 10f,10f, 10.4f,16.5f); line(c, 14f,10f, 13.6f,16.5f) }
            Icon.CLEAR -> { poly(c, 5f,15.5f, 14.5f,5f, 19f,9.5f, 11f,19.5f, 5f,19.5f, close = true)
                line(c, 9.5f,19.5f, 20.5f,19.5f) }
            Icon.LINE -> { line(c, 5f,19f, 19f,5f); dot(c, 5f,19f, 1.6f); dot(c, 19f,5f, 1.6f) }
            Icon.CIRCLE -> circ(c, 12f, 12f, 8.5f)
            Icon.RECT -> rect(c, 4f, 6f, 20f, 18f, 1f)
            Icon.FREE -> { val path = Path(); path.moveTo(x(3.5f), y(17f))
                path.cubicTo(x(8f), y(6f), x(12f), y(20f), x(16f), y(9f))
                path.quadTo(x(18.5f), y(4.5f), x(20.5f), y(7f)); c.drawPath(path, p) }
            Icon.TEXT -> { line(c, 5f,6f, 19f,6f); line(c, 12f,6f, 12f,19f)
                line(c, 8.5f,19f, 15.5f,19f) }
            Icon.NOTE -> { poly(c, 6f,3.5f, 15f,3.5f, 19f,7.5f, 19f,20.5f, 6f,20.5f, close = true)
                poly(c, 15f,3.5f, 15f,7.5f, 19f,7.5f); line(c, 9f,12f, 16f,12f); line(c, 9f,16f, 14f,16f) }
            Icon.FOLDER -> { poly(c, 3.5f,6f, 9f,6f, 11.5f,8.5f, 20.5f,8.5f, 20.5f,18.5f, 3.5f,18.5f, close = true) }
            Icon.LIBRARY -> { rect(c, 4.5f, 4f, 9f, 20f, 1f); rect(c, 11f, 4f, 15.5f, 20f, 1f)
                line(c, 18.5f,5.5f, 20.5f,19f) }
            Icon.SAMPLE -> { rect(c, 4f, 5f, 20f, 19f, 1.5f); line(c, 4f,12f, 12f,12f)
                line(c, 12f,5f, 12f,19f); circ(c, 16f, 15.5f, 2.4f) }
            Icon.SETTINGS -> { circ(c, 12f, 12f, 3.4f)
                for (a in 0 until 8) { val t = a * PI / 4
                    line(c, 12f + 6.2f * cos(t).toFloat(), 12f + 6.2f * sin(t).toFloat(),
                        12f + 8.6f * cos(t).toFloat(), 12f + 8.6f * sin(t).toFloat()) } }
            Icon.HELP -> { circ(c, 12f, 12f, 8.8f)
                arc(c, 9f,6.5f, 15f,12.5f, 180f, 200f); line(c, 12f,12.5f, 12f,14.5f); dot(c, 12f,17.2f, 1.3f) }
            Icon.FORMATS -> { poly(c, 6f,3.5f, 14f,3.5f, 18.5f,8f, 18.5f,20.5f, 6f,20.5f, close = true)
                poly(c, 14f,3.5f, 14f,8f, 18.5f,8f); line(c, 9f,13f, 15.5f,13f); line(c, 9f,16.5f, 15.5f,16.5f) }
            Icon.LANGUAGE -> { circ(c, 12f, 12f, 8.8f); line(c, 3.2f,12f, 20.8f,12f)
                arc(c, 8f,3.2f, 16f,20.8f, 90f, 180f); arc(c, 8f,3.2f, 16f,20.8f, -90f, 180f) }
            Icon.CHECK -> poly(c, 4.5f,12.5f, 9.5f,17.5f, 19.5f,6.5f)
            Icon.CHEVRON -> { val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
                if (rtl) poly(c, 14.5f,5f, 8f,12f, 14.5f,19f) else poly(c, 9.5f,5f, 16f,12f, 9.5f,19f) }
            Icon.SNOW -> { for (a in 0 until 3) { val t = a * PI / 3
                    line(c, 12f - 8f * cos(t).toFloat(), 12f - 8f * sin(t).toFloat(),
                        12f + 8f * cos(t).toFloat(), 12f + 8f * sin(t).toFloat()) } }
            Icon.LOCK -> { rect(c, 5.5f, 10.5f, 18.5f, 20f, 2f)
                arc(c, 8f,4f, 16f,13f, 180f, 180f); dot(c, 12f,15.2f, 1.5f) }
            Icon.ISOLATE -> { circ(c, 12f, 12f, 8f); circ(c, 12f, 12f, 3.6f); dot(c, 12f,12f) }
            Icon.CLOSE -> { line(c, 6f,6f, 18f,18f); line(c, 18f,6f, 6f,18f) }
            Icon.BACKSPACE -> { poly(c, 8.5f,5.5f, 20.5f,5.5f, 20.5f,18.5f, 8.5f,18.5f, 3.5f,12f, close = true)
                line(c, 12f,9.5f, 17f,14.5f); line(c, 17f,9.5f, 12f,14.5f) }
            Icon.PENCIL -> { poly(c, 4.5f,19.5f, 6f,14f, 16.5f,3.5f, 20.5f,7.5f, 10f,18f, close = true)
                line(c, 14.5f,5.5f, 18.5f,9.5f) }
            Icon.MAGNET -> { arc(c, 6f,4f, 18f,16f, 180f, 180f); line(c, 6f,10f, 6f,17f)
                line(c, 18f,10f, 18f,17f); line(c, 6f,17f, 10f,17f); line(c, 14f,17f, 18f,17f) }
            Icon.COMPASS -> { circ(c, 12f, 12f, 8.8f)
                poly(c, 15.5f,8.5f, 13.2f,13.2f, 8.5f,15.5f, 10.8f,10.8f, close = true) }
            Icon.MAGNIFIER -> { circ(c, 10.5f, 10.5f, 6.5f); line(c, 15.2f,15.2f, 20.5f,20.5f)
                line(c, 10.5f,7.5f, 10.5f,13.5f); line(c, 7.5f,10.5f, 13.5f,10.5f) }
            Icon.SCREEN -> { rect(c, 3.5f, 5f, 20.5f, 16f, 2f); line(c, 9f,20f, 15f,20f)
                line(c, 12f,16f, 12f,20f) }
            Icon.SUN -> { circ(c, 12f, 12f, 4f)
                for (a in 0 until 8) { val t = a * PI / 4
                    line(c, 12f + 6.4f * cos(t).toFloat(), 12f + 6.4f * sin(t).toFloat(),
                        12f + 8.8f * cos(t).toFloat(), 12f + 8.8f * sin(t).toFloat()) } }
            Icon.GRID -> { rect(c, 4f, 4f, 20f, 20f, 1.5f); line(c, 9.3f,4f, 9.3f,20f)
                line(c, 14.7f,4f, 14.7f,20f); line(c, 4f,9.3f, 20f,9.3f); line(c, 4f,14.7f, 20f,14.7f) }
            Icon.SHIELD -> { poly(c, 12f,3.5f, 19f,6f, 19f,12f, 12f,20.5f, 5f,12f, 5f,6f, close = true)
                poly(c, 8.8f,12f, 11.2f,14.4f, 15.4f,9.6f) }
            Icon.DECIMAL -> { line(c, 5f,7f, 11f,7f); dot(c, 12f,15f, 1.5f)
                line(c, 15f,7f, 19f,7f); line(c, 15f,12f, 19f,12f); line(c, 15f,17f, 19f,17f) }
            Icon.PALETTE -> { circ(c, 12f, 12f, 8.6f); dot(c, 8.5f,9f, 1.4f); dot(c, 15f,8f, 1.4f)
                dot(c, 8f,14.5f, 1.4f); arc(c, 12f,12f, 20.6f,20.6f, 0f, 90f) }
            Icon.LINEWIDTH -> { line(c, 4f,7f, 20f,7f)
                p.strokeWidth = 3.6f * s; line(c, 4f,13f, 20f,13f)
                p.strokeWidth = 5.6f * s; line(c, 4f,19f, 20f,19f) }
            Icon.COMMAND -> { rect(c, 3.5f, 4.5f, 20.5f, 19.5f, 2.5f)
                poly(c, 7f,9f, 10.5f,12f, 7f,15f); line(c, 13f,15.5f, 17f,15.5f) }
            Icon.STAR -> poly(c, 12f,3.8f, 14.6f,9.3f, 20.5f,10f, 16.1f,14f, 17.4f,19.8f,
                12f,16.7f, 6.6f,19.8f, 7.9f,14f, 3.5f,10f, 9.4f,9.3f, close = true)
            Icon.SHARE -> { circ(c, 6f, 12f, 2.8f); circ(c, 17.5f, 5.5f, 2.8f)
                circ(c, 17.5f, 18.5f, 2.8f); line(c, 8.5f,10.8f, 15f,6.8f)
                line(c, 8.5f,13.2f, 15f,17.2f) }
            Icon.TARGET -> { circ(c, 12f, 12f, 8.5f); circ(c, 12f, 12f, 4.8f); dot(c, 12f,12f, 1.4f) }
            Icon.PLUS -> { line(c, 12f,5f, 12f,19f); line(c, 5f,12f, 19f,12f) }
            Icon.MINUS -> line(c, 5f,12f, 19f,12f)
        }
    }
}

/** زر أيقونة دائري/مستدير بحالة مختار ومعطّل واضحة ولمسة ≥44dp. */
class IconButton(ctx: Context, icon: Icon, desc: String, private val radiusDp: Float = 14f) :
    FrameLayout(ctx) {
    val iconView = IconView(ctx, icon, Theme.muted)
    var selectedUi = false
        set(v) { field = v; isSelected = v; refresh() }
    init {
        contentDescription = desc; isClickable = true; isFocusable = true
        val d = ctx.dp(24f)
        addView(iconView, LayoutParams(d, d, Gravity.CENTER))
        refresh()
    }
    private fun refresh() {
        background = context.ripple(if (selectedUi) Theme.goldSoft else Color.TRANSPARENT, radiusDp,
            if (selectedUi) Theme.goldDeep else 0)
        iconView.tint = if (selectedUi) Theme.gold else Theme.muted
        alpha = if (isEnabled) 1f else 0.38f
    }
    override fun setEnabled(e: Boolean) { super.setEnabled(e); refresh() }
}

/** زر أداة/تبويب: أيقونة فوق تسمية، مختار بذهبي على حبة ناعمة. */
class LabeledButton(ctx: Context, icon: Icon, label: String) : LinearLayout(ctx) {
    val iconView = IconView(ctx, icon, Theme.muted)
    val labelView = TextView(ctx).apply { text = label; textSize = 11.5f
        setTextColor(Theme.muted); gravity = Gravity.CENTER; maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END }
    var selectedUi = false
        set(v) { field = v; isSelected = v; refresh() }
    init {
        orientation = VERTICAL; gravity = Gravity.CENTER; isClickable = true; isFocusable = true
        contentDescription = label
        val d = ctx.dp(23f)
        addView(iconView, LayoutParams(d, d))
        addView(labelView, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(3f) })
        setPadding(ctx.dp(4f), ctx.dp(7f), ctx.dp(4f), ctx.dp(6f))
        refresh()
    }
    private fun refresh() {
        background = context.ripple(if (selectedUi) Theme.goldSoft else Color.TRANSPARENT, 16f,
            if (selectedUi) Color.argb(90, 232, 197, 110) else 0)
        iconView.tint = if (selectedUi) Theme.gold else Theme.muted
        labelView.setTextColor(if (selectedUi) Theme.gold else Theme.muted)
        labelView.typeface = if (selectedUi) Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else Typeface.DEFAULT
        alpha = if (isEnabled) 1f else 0.35f
    }
    override fun setEnabled(e: Boolean) { super.setEnabled(e); refresh() }
}

/** شارة أيقونة داخل دائرة ملوّنة لصفوف القوائم والإعدادات. */
fun Context.iconBadge(icon: Icon, tint: Int = Theme.gold, bg: Int = Theme.goldSoft,
                      sizeDp: Float = 38f): FrameLayout {
    val f = FrameLayout(this)
    f.background = rounded(bg, dp(sizeDp / 2))
    val d = dp(20f)
    f.addView(IconView(this, icon, tint), FrameLayout.LayoutParams(d, d, Gravity.CENTER))
    f.layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    return f
}

fun Context.hairline(): View = View(this).apply {
    setBackgroundColor(Theme.strokeSoft)
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, max(1, dp(1f)))
}

/**
 * حدود النظام (edge-to-edge): targetSdk 35 يفرض الرسم خلف شريطي الحالة والتنقل
 * في أندرويد 15، فلا محتوى ولا زر تحت الساعة/البطارية/الشبكة أو شريط التنقل
 * إلا بحشوة تساوي insets الفعلية (حالة + تنقل + نتوء الشاشة، ولوحة المفاتيح
 * للجذر). الحساب النقي هنا قابل للاختبار على JVM، والربط بـ WindowInsets أدناه.
 */
data class SafeInsets(val left: Int = 0, val top: Int = 0,
                      val right: Int = 0, val bottom: Int = 0) {
    fun coerced() = SafeInsets(max(0, left), max(0, top), max(0, right), max(0, bottom))
    /** الأكبر من كل جهة (مثلًا تنقل مقابل لوحة مفاتيح أسفل). */
    fun mergedMax(o: SafeInsets) = SafeInsets(max(left, o.left), max(top, o.top),
        max(right, o.right), max(bottom, o.bottom))
    operator fun plus(o: SafeInsets) = SafeInsets(left + o.left, top + o.top,
        right + o.right, bottom + o.bottom)
}
/** الحشوة النهائية = الأساسية + حدود النظام، بلا قيم سالبة. */
fun safePadding(base: SafeInsets, insets: SafeInsets): SafeInsets =
    base.coerced() + insets.coerced()
/** أكبر حجم لحوار داخل منطقة الأمان بهامش من كل جهة: (عرض، ارتفاع). */
fun dialogSafeMax(screenW: Int, screenH: Int, insets: SafeInsets, margin: Int): Pair<Int, Int> {
    val i = insets.coerced(); val m = max(0, margin)
    return max(0, screenW - i.left - i.right - 2 * m) to
        max(0, screenH - i.top - i.bottom - 2 * m)
}
/** إزاحة مركز الحوار ليتمركز داخل منطقة الأمان لا الشاشة كلها: (x، y). */
fun dialogCenterOffset(insets: SafeInsets): Pair<Int, Int> {
    val i = insets.coerced()
    return (i.left - i.right) / 2 to (i.top - i.bottom) / 2
}
/** ارتفاع قائمة داخل حوار: المفضّل ما لم يضق الأمان (أفقي/شاشة مقسومة). */
fun dialogListHeight(safeHeightPx: Int, reservedPx: Int, preferredPx: Int, minPx: Int): Int =
    (safeHeightPx - reservedPx).coerceIn(min(minPx, preferredPx), preferredPx)

/** استخراج حدود الأمان من WindowInsets: حالة+تنقل+نتوء (+مفاتيح اختياريًا). */
fun windowSafeInsets(wi: WindowInsets, includeIme: Boolean): SafeInsets {
    if (Build.VERSION.SDK_INT >= 30) {
        var types = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
        if (includeIme) types = types or WindowInsets.Type.ime()
        val i = wi.getInsets(types)
        return SafeInsets(i.left, i.top, i.right, i.bottom)
    }
    // قبل 30: insets النافذة النظامية تشمل الشريطين والنتوء، وadjustResize يتكفل بالمفاتيح
    @Suppress("DEPRECATION")
    return SafeInsets(wi.systemWindowInsetLeft, wi.systemWindowInsetTop,
        wi.systemWindowInsetRight, wi.systemWindowInsetBottom)
}

/**
 * حشوة هذا العرض = [base] + حدود النظام، تتحدث مع كل تدوير/تغيير تنقل/مفاتيح.
 * تُترك الـ insets غير مستهلكة لتصل أي ابن يحتاجها.
 */
fun View.applySystemBarPadding(base: SafeInsets = SafeInsets(), includeIme: Boolean = false) {
    setOnApplyWindowInsetsListener { v, wi ->
        val p = safePadding(base, windowSafeInsets(wi, includeIme))
        v.setPadding(p.left, p.top, p.right, p.bottom)
        wi
    }
    if (isAttachedToWindow) requestApplyInsets()
    else addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            v.removeOnAttachStateChangeListener(this); v.requestApplyInsets() }
        override fun onViewDetachedFromWindow(v: View) {}
    })
}

/** خلفية الجذر خلف الشريطين: زمردي عند الحالة، وسطحي عند التنقل، كالشرائط المجاورة. */
fun rootBackground(): GradientDrawable = GradientDrawable(
    GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(Theme.emeraldDeep, Theme.bg, Theme.bg, Theme.surface))
