/* mimar_dwg.c — جسر JNI: DWG (ملف مؤقت خاص بالتطبيق) -> نموذج ثنائي
 * مدمج «MIM2» عبر GNU LibreDWG 0.15، قراءة مباشرة بكيانات المكتبة
 * (dwg_read_file ثم تجوال BLOCK_HEADER/entities) دون DXF وسيط.
 *
 * 0.4.0: أُلغي مسار DWG->DXF النصي كليًا؛ كان حدّ مخرجه 64 MiB
 * (DWG_OUT_TOO_BIG) يُفشل ملفات حقيقية على الهاتف، ونص DXF أضخم
 * بأضعاف من النموذج الثنائي ويُبنى فوقه String وازدواج أزواج في
 * Kotlin. النموذج هنا ~37 بايتًا للخط مقابل ~200 في DXF، ويُبنى
 * منه في Kotlin نفس كيانات Dxf.kt (انظر DwgModel.kt لمواصفة MIM2).
 * النصوص تُحوَّل UTF-8 في الجسر (bit_TV_to_utf8 بـcodepage الملف)
 * فتصل العربية في ملفات ما قبل R2007 سليمة، بعكس DXF الخام.
 *
 * الترخيص: GPL-3.0-or-later (كالمشروع وكـLibreDWG نفسه).
 *
 * الحدود المعلنة (تدهور جزئي بسجل فقدان، لا فشل كلي إلا للقراءة):
 * - إدخال ≤ 3 GiB من ملف مؤقت متدفق (لا بايتات كاملة في Kotlin)، ترويسة AC10xx.
 * - كيانات مصدر مجوّلة ≤ 2,000,000، سجلات مبثوثة ≤ 1,500,000،
 *   نقاط متعددات/منحنيات ≤ 8,000,000 (≤ 1,000,000 للكيان الواحد)،
 *   نص ≤ 64 KiB (يُقتطع عند حد UTF-8 ويُعدّ)، طبقات ≤ 65,535،
 *   كتل ≤ 200,000، وحجم نموذج ≤ 192 MiB شبكة أمان أخيرة.
 *   عند بلوغ أي حدّ يُبثّ ما اكتمل ويُعدّ الباقي في سجل الفقدان
 *   (LIMIT_*) بدل رفض الملف كله. فضاء النموذج ثم الورق يُبثّان
 *   قبل تعريفات الكتل فتُحفظ هندسة الرسم أولًا عند الاقتطاع.
 * - زمن: يُقاس؛ تجاوز 60s لا يرمي النموذج بل يزيد عدّاد التحذيرات.
 *
 * العزل — بصراحة كما قبل: التحليل في عملية التطبيق نفسها؛ محلل C
 * على ملف غير موثوق قد يُسقط العملية إن انهار، ولا مقاطعة آمنة من
 * الداخل. التخفيف: فحص ترويسة وحدود أعلاه وفحص كل مرجع قبل فكّه.
 * قبل إعلان دعم DWG علنًا: عملية منفصلة :dwg وفازينغ وعينة قبول.
 *
 * الأمانة: تحذيرات LibreDWG تُعدّ باعتراض دوال التسجيل وتذهب في
 * ترويسة النموذج، وكل كيان لا يُبثّ يُعدّ بنوعه في سجل الفقدان
 * (HATCH/VIEWPORT/...) فلا فقد صامت. DIMENSION تُوسَّع عبر كتلتها
 * المجهولة (*D) كما يفعل AutoCAD، وINSERT/ATTRIB وMINSERT كاملة.
 */
#define _GNU_SOURCE
#include <jni.h>
#include <errno.h>
#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>
#include <sys/resource.h>

#include "config.h" /* مولّد من configure في مجلد بناء LibreDWG */
#include <dwg.h>
#include "bits.h" /* bit_TV_to_utf8 */

/* --- عدّ تحذيرات LibreDWG باعتراض دوال التسجيل ---
 * الاستدعاء مُسلسَل من الواجهة بقفل، فعدّاد ذرّي واحد يكفي. */
#include <stdatomic.h>
static atomic_int mimar_warn_count;
unsigned int loglevel; /* يضبطه LibreDWG من dwg.opts */
void log_warn (const char *fmt, ...) { (void)fmt; atomic_fetch_add (&mimar_warn_count, 1); }
void log_error (const char *fmt, ...) { (void)fmt; atomic_fetch_add (&mimar_warn_count, 1); }
void logger (const unsigned int minlevel, const char *fmt, ...)
{ (void)fmt; if (minlevel <= 1) atomic_fetch_add (&mimar_warn_count, 1); }
void log_text32 (const unsigned int minlevel, const void *wstr)
{ (void)minlevel; (void)wstr; }
/* آخر رمز في logging.o؛ تعريفه هنا يمنع سحب logging.o كله (ازدواج رموز) */
const char *trace_idx_name (char *buf, size_t size, const char *name,
                            long v0, long r1, long r2, long r3, long r4)
{ (void)v0; (void)r1; (void)r2; (void)r3; (void)r4;
  if (buf && size) snprintf (buf, size, "%s", name ? name : "");
  return buf; }

#define MIMAR_MAX_INPUT_BYTES  (3ull * 1024ull * 1024ull * 1024ull)
#define MIMAR_MAX_MODEL_BYTES  (96u * 1024u * 1024u)
#define MIMAR_MAX_SOURCE_ENTS  2000000u
#define MIMAR_MAX_EMITTED      900000u
#define MIMAR_MAX_POINTS       4000000u
#define MIMAR_MAX_PTS_PER_ENT  1000000u
#define MIMAR_MAX_TEXT_BYTES   65536u
#define MIMAR_MAX_LAYERS       65535u
#define MIMAR_MAX_BLOCKS       200000u
#define MIMAR_MAX_SECONDS      60.0
#define MIMAR_COORD_LIMIT      1e12

/* أنواع سجلات MIM2 (يطابقها DwgModel.kt) */
enum { REC_LINE = 1, REC_ARC = 2, REC_POLY = 3, REC_TEXT = 4,
       REC_POINT = 5, REC_ELLIPSE = 6, REC_SPLINE = 7, REC_INSERT = 8,
       REC_FILL = 9, REC_MASK = 10 };

static int
header_ok (const unsigned char *p, size_t n)
{
  static const char *known[] = {
    "AC1002", "AC1003", "AC1004", "AC1006", "AC1009",
    "AC1012", "AC1014", "AC1015",
    "AC1018", "AC1021", "AC1024", "AC1027", "AC1032",
  };
  size_t i;
  if (n < 6)
    return 0;
  for (i = 0; i < sizeof (known) / sizeof (known[0]); i++)
    if (memcmp (p, known[i], 6) == 0)
      return 1;
  if (memcmp (p, "AC1.", 4) == 0 || memcmp (p, "AC2.", 4) == 0)
    return 1;
  return 0;
}

static double
now_s (void)
{
  struct timespec ts;
  clock_gettime (CLOCK_MONOTONIC, &ts);
  return (double)ts.tv_sec + (double)ts.tv_nsec / 1e9;
}

static int
fin (double v) { return isfinite (v) && fabs (v) < MIMAR_COORD_LIMIT; }
static double
deg_of_rad (double r) { return r * 180.0 / 3.14159265358979323846; }

/* ---------- كاتب ثنائي بحدّ واقتطاع آمن ---------- */
typedef struct
{
  FILE *fp;                 /* 0.5.0: نموذج إلى ملف، لا نسخ RAM كاملة */
  size_t len;
  size_t limit;
  int force;
  int oom;                  /* خطأ كتابة/تخصيص قاتل */
  int truncated;
  size_t flushed;           /* آخر تفريغ: نموذج مرحلي قابل للإنقاذ */
} Writer;
static void w_bytes (Writer *w, const void *p, size_t n)
{
  if (w->oom || w->truncated) return;
  if (!w->force && w->len + n > w->limit) { w->truncated = 1; return; }
  if (!w->fp || fwrite (p, 1, n, w->fp) != n) { w->oom = 1; return; }
  w->len += n;
  if (w->len - w->flushed >= (1u << 20)) {
    if (fflush (w->fp) != 0) { w->oom = 1; return; }
    w->flushed = w->len;
  }
}
static void w_u8 (Writer *w, unsigned v)
{ unsigned char b = (unsigned char)v; w_bytes (w, &b, 1); }
static void w_u16 (Writer *w, unsigned v)
{ unsigned char b[2] = { (unsigned char)v, (unsigned char)(v >> 8) };
  w_bytes (w, b, 2); }
static void w_i16 (Writer *w, int v) { w_u16 (w, (unsigned)(uint16_t)v); }
static void w_u32 (Writer *w, uint32_t v)
{ unsigned char b[4] = { (unsigned char)v, (unsigned char)(v >> 8),
                         (unsigned char)(v >> 16), (unsigned char)(v >> 24) };
  w_bytes (w, b, 4); }
static void w_i32 (Writer *w, int32_t v) { w_u32 (w, (uint32_t)v); }
static void w_f64 (Writer *w, double v)
{ uint64_t u; memcpy (&u, &v, 8);
  unsigned char b[8]; int i;
  for (i = 0; i < 8; i++) b[i] = (unsigned char)(u >> (8 * i));
  w_bytes (w, b, 8); }
static void w_patch_u32 (Writer *w, size_t off, uint32_t v)
{
  unsigned char b[4] = { (unsigned char)v, (unsigned char)(v >> 8),
                         (unsigned char)(v >> 16), (unsigned char)(v >> 24) };
  if (!w->fp || w->oom) return;
  if (fflush (w->fp) != 0 || fseeko (w->fp, (off_t)off, SEEK_SET) != 0
      || fwrite (b, 1, 4, w->fp) != 4
      || fseeko (w->fp, (off_t)w->len, SEEK_SET) != 0)
    w->oom = 1;
}
static void w_rollback (Writer *w, size_t checkpoint)
{
  if (!w->fp) { w->oom = 1; return; }
  if (fflush (w->fp) != 0 || ftruncate (fileno (w->fp), (off_t)checkpoint) != 0
      || fseeko (w->fp, (off_t)checkpoint, SEEK_SET) != 0)
    { w->oom = 1; return; }
  w->len = checkpoint; w->flushed = checkpoint;
}

/* ---------- سجل فقدان ---------- */
typedef struct { char name[48]; uint32_t count; } Skip;
typedef struct
{
  Dwg_Data *dwg;
  Writer w;
  Skip *skips;
  size_t n_skips, cap_skips;
  uint32_t source_ents, emitted, points;
  uint32_t max_emitted, max_points;
  size_t max_model;
  int stop;         /* بلوغ حد كيانات: توقف عن البث */
  int limit_counted;
  const char *diag_path; /* نقاط تفتيش مرحلية بلا محتوى رسم */
} Ctx;
static void
diag_stage (const char *path, const char *stage)
{
  FILE *f;
  if (!path || !path[0]) return;
  f = fopen (path, "a");
  if (!f) return;
  fprintf (f, "stage=%s\n", stage);
  fclose (f);
}

static void
skip_add (Ctx *c, const char *name, uint32_t n)
{
  size_t i;
  if (!name || !name[0])
    name = "UNKNOWN";
  for (i = 0; i < c->n_skips; i++)
    if (strcmp (c->skips[i].name, name) == 0)
      {
        c->skips[i].count += n;
        return;
      }
  if (c->n_skips == c->cap_skips)
    {
      size_t nc = c->cap_skips ? c->cap_skips * 2 : 32;
      Skip *ns = (Skip *)realloc (c->skips, nc * sizeof (Skip));
      if (!ns)
        return;
      c->skips = ns;
      c->cap_skips = nc;
    }
  snprintf (c->skips[c->n_skips].name, sizeof (c->skips[0].name), "%s", name);
  c->skips[c->n_skips].count = n;
  c->n_skips++;
}

/* ---------- خريطة مؤشر كائن -> فهرس (طبقات/كتل) ---------- */
typedef struct { const void **keys; uint32_t *vals; size_t mask; size_t used; } PtrMap;
static int
ptr_map_init (PtrMap *m, size_t expected)
{
  size_t cap = 64;
  while (cap < expected * 2 + 16)
    cap *= 2;
  m->keys = (const void **)calloc (cap, sizeof (void *));
  m->vals = (uint32_t *)calloc (cap, sizeof (uint32_t));
  m->mask = cap - 1; m->used = 0;
  return m->keys && m->vals;
}
static int
ptr_map_grow (PtrMap *m)
{
  size_t ncap = (m->mask + 1) * 2, i;
  const void **nk = (const void **)calloc (ncap, sizeof (void *));
  uint32_t *nv = (uint32_t *)calloc (ncap, sizeof (uint32_t));
  if (!nk || !nv) { free (nk); free (nv); return 0; }
  for (i = 0; i <= m->mask; i++)
    if (m->keys[i])
      {
        size_t h = ((uintptr_t)m->keys[i] >> 4) & (ncap - 1);
        while (nk[h]) h = (h + 1) & (ncap - 1);
        nk[h] = m->keys[i]; nv[h] = m->vals[i];
      }
  free (m->keys); free (m->vals);
  m->keys = nk; m->vals = nv; m->mask = ncap - 1;
  return 1;
}
static void
ptr_map_put (PtrMap *m, const void *k, uint32_t v)
{
  size_t h, probes = 0;
  if ((m->used + 1) * 10 > (m->mask + 1) * 7)
    ptr_map_grow (m); /* فشل النمو: الإدخال أدناه محمي بعدّ المسابير */
  h = ((uintptr_t)k >> 4) & m->mask;
  while (m->keys[h] && m->keys[h] != k && probes++ <= m->mask)
    h = (h + 1) & m->mask;
  if (m->keys[h] && m->keys[h] != k)
    return; /* ممتلئة وفشل النمو: لا تعليق أبدي */
  if (!m->keys[h]) m->used++;
  m->keys[h] = k;
  m->vals[h] = v;
}
static int
ptr_map_get (PtrMap *m, const void *k, uint32_t *v)
{
  size_t h;
  if (!k || !m->keys)
    return 0;
  h = ((uintptr_t)k >> 4) & m->mask;
  {
    size_t probes = 0;
    while (m->keys[h] && probes++ <= m->mask)
      {
        if (m->keys[h] == k)
          {
            *v = m->vals[h];
            return 1;
          }
        h = (h + 1) & m->mask;
      }
  }
  return 0;
}
static void ptr_map_free (PtrMap *m) { free (m->keys); free (m->vals); }

/* هل البايتات UTF-8 صالحة صارمًا وفيها متعدد البايتات؟ بعض مولّدات
 * DWG (dxf2dwg) تخزّن UTF-8 موسومة codepage قديمة؛ تحويلها ثانية
 * يفسدها (Ã©). نص codepage الحقيقي (عربي 1256 مثلًا) نادرًا ما
 * يكون UTF-8 صالحًا، فالكشف آمن عمليًا. */
static int
looks_like_utf8 (const unsigned char *s)
{
  int multi = 0;
  while (*s)
    {
      unsigned char ch = *s;
      int extra, i;
      uint32_t cp;
      if (ch < 0x80) { s++; continue; }
      if ((ch & 0xE0) == 0xC0) { extra = 1; cp = ch & 0x1F; }
      else if ((ch & 0xF0) == 0xE0) { extra = 2; cp = ch & 0x0F; }
      else if ((ch & 0xF8) == 0xF0) { extra = 3; cp = ch & 0x07; }
      else return 0;
      for (i = 1; i <= extra; i++)
        {
          if ((s[i] & 0xC0) != 0x80)
            return 0;
          cp = (cp << 6) | (s[i] & 0x3F);
        }
      if ((extra == 1 && cp < 0x80) || (extra == 2 && cp < 0x800)
          || (extra == 3 && cp < 0x10000) || cp > 0x10FFFF
          || (cp >= 0xD800 && cp <= 0xDFFF))
        return 0;
      multi = 1;
      s += extra + 1;
    }
  return multi;
}

/* نص DWG -> UTF-8 مبثوث بسلسلة طول؛ يقتطع عند 64KiB بحد UTF-8 */
static void
w_text (Ctx *c, const char *src)
{
  char *u8 = NULL;
  const char *s = src ? src : "";
  size_t n;
  if (src && src[0] && !looks_like_utf8 ((const unsigned char *)src))
    {
      u8 = bit_TV_to_utf8 (src, c->dwg->header.codepage);
      if (u8)
        s = u8;
    }
  n = strlen (s);
  if (n > MIMAR_MAX_TEXT_BYTES)
    {
      n = MIMAR_MAX_TEXT_BYTES;
      while (n > 0 && ((unsigned char)s[n] & 0xC0) == 0x80)
        n--;
      skip_add (c, "TEXT_TRUNCATED", 1);
    }
  w_u32 (&c->w, (uint32_t)n);
  w_bytes (&c->w, s, n);
  if (u8 && u8 != src)
    free (u8);
}

/* لون حقيقي -> أقرب ACI أساسي (الواجهة ACI فقط؛ DXF كان يسقطه إلى 7) */
static int
nearest_aci (uint32_t rgb)
{
  static const struct { int aci, r, g, b; } pal[] = {
    { 1, 255, 0, 0 }, { 2, 255, 255, 0 }, { 3, 0, 255, 0 },
    { 4, 0, 255, 255 }, { 5, 0, 0, 255 }, { 6, 255, 0, 255 },
    { 7, 255, 255, 255 }, { 8, 128, 128, 128 }, { 9, 192, 192, 192 },
    { 250, 51, 51, 51 }, { 251, 80, 80, 80 }, { 252, 105, 105, 105 },
    { 253, 130, 130, 130 }, { 254, 190, 190, 190 }, { 255, 255, 255, 255 },
  };
  int r = (rgb >> 16) & 0xff, g = (rgb >> 8) & 0xff, b = rgb & 0xff;
  size_t i;
  long best = -1;
  int best_aci = 7;
  for (i = 0; i < sizeof (pal) / sizeof (pal[0]); i++)
    {
      long d = (long)(r - pal[i].r) * (r - pal[i].r)
               + (long)(g - pal[i].g) * (g - pal[i].g)
               + (long)(b - pal[i].b) * (b - pal[i].b);
      if (best < 0 || d < best)
        {
          best = d;
          best_aci = pal[i].aci;
        }
    }
  return best_aci;
}

static int
entity_color (const Dwg_Object_Entity *ent)
{
  int idx = ent->color.index;
  if (ent->color.method == DWG_COLOR_METHOD_TRUECOLOR
      && (ent->color.rgb & 0xffffffu) != 0)
    return nearest_aci (ent->color.rgb & 0xffffffu);
  if (idx == 0 || idx == 256)
    return idx; /* ByBlock / ByLayer تحلّهما الواجهة */
  if (idx < 0)
    idx = -idx;
  return (idx >= 1 && idx <= 255) ? idx : 7;
}

/* انعكاس OCS: extrusion ‏(0,0,-1) مرآة x؛ المائل يُعدّ ويُبثّ خامًا */
static int
ocs_mirror (Ctx *c, double ex, double ey, double ez)
{
  if (!fin (ex) || !fin (ey) || !fin (ez))
    return 0;
  if (ex == 0 && ey == 0 && ez == 0)
    return 0; /* غياب extrusion = (0,0,1) ضمنيًا، شائع في LWPOLYLINE */
  if (fabs (ex) < 1e-9 && fabs (ey) < 1e-9)
    {
      if (ez < -0.999999)
        return 1;
      if (ez > 0.999999)
        return 0;
    }
  if (fabs (ex) > 1e-9 || fabs (ey) > 1e-9 || fabs (fabs (ez) - 1.0) > 1e-6)
    skip_add (c, "OCS_TILTED", 1);
  return 0;
}

/* تحويل OCS المائل كاملًا (arbitrary axis): إسقاط WCS على XY.
 * Ax يختار كما في CAD: إن كان |Nz| قريبًا من 1 فـAx=(1,0,0)×N وإلا (0,1,0)×N. */
typedef struct { double ax[3], ay[3], az[3]; int tilted; } Ocs;
static Ocs ocs_of (double ex, double ey, double ez)
{
  Ocs o; double len = sqrt (ex*ex + ey*ey + ez*ez);
  if (!fin (ex) || !fin (ey) || !fin (ez) || len < 1e-12)
    { ex = 0; ey = 0; ez = 1; len = 1; }
  o.az[0] = ex/len; o.az[1] = ey/len; o.az[2] = ez/len;
  o.tilted = fabs (o.az[0]) > 1e-9 || fabs (o.az[1]) > 1e-9;
  if (fabs (o.az[0]) < 1.0/64 && fabs (o.az[1]) < 1.0/64)
    { o.ax[0] = o.az[2]; o.ax[1] = 0; o.ax[2] = -o.az[0]; }
  else { o.ax[0] = -o.az[1]; o.ax[1] = o.az[0]; o.ax[2] = 0; }
  len = sqrt (o.ax[0]*o.ax[0] + o.ax[1]*o.ax[1] + o.ax[2]*o.ax[2]);
  if (len < 1e-12) { o.ax[0]=1; o.ax[1]=0; o.ax[2]=0; len=1; }
  o.ax[0]/=len; o.ax[1]/=len; o.ax[2]/=len;
  o.ay[0] = o.az[1]*o.ax[2] - o.az[2]*o.ax[1];
  o.ay[1] = o.az[2]*o.ax[0] - o.az[0]*o.ax[2];
  o.ay[2] = o.az[0]*o.ax[1] - o.az[1]*o.ax[0];
  return o;
}
static void ocs_pt (const Ocs *o, double x, double y, double elev,
                    double *wx, double *wy)
{
  *wx = x*o->ax[0] + y*o->ay[0] + elev*o->az[0];
  *wy = x*o->ax[1] + y*o->ay[1] + elev*o->az[1];
}
static double ocs_rot_deg (const Ocs *o, double rot_deg)
{
  double r = rot_deg * 3.14159265358979323846 / 180.0;
  double dx = cos (r)*o->ax[0] + sin (r)*o->ay[0];
  double dy = cos (r)*o->ax[1] + sin (r)*o->ay[1];
  return deg_of_rad (atan2 (dy, dx));
}

typedef struct
{
  PtrMap layer_idx, block_idx;
  uint32_t layer0; /* فهرس طبقة "0" */
  Dwg_Object **blocks; /* رؤوس الكتل بترتيب الفهرس */
  uint32_t n_blocks;
} Tables;

static uint32_t
entity_layer (Ctx *c, Tables *t, const Dwg_Object_Entity *ent)
{
  uint32_t idx;
  Dwg_Object *obj = ent->layer
                      ? dwg_ref_object_silent (c->dwg, ent->layer)
                      : NULL;
  if (obj && ptr_map_get (&t->layer_idx, obj, &idx))
    return idx;
  return t->layer0;
}

static void
rec_head (Ctx *c, Tables *t, const Dwg_Object *obj, int type)
{
  w_u8 (&c->w, (unsigned)type);
  w_u16 (&c->w, entity_layer (c, t, obj->tio.entity));
  w_i16 (&c->w, entity_color (obj->tio.entity));
  c->emitted++;
}

/* نقاط متعدد مع انتفاخات؛ pts/bulges مصفوفتان متوازيتان */
static int
emit_poly (Ctx *c, Tables *t, const Dwg_Object *obj, int closed,
           uint32_t n, const double *xy, const double *bulge)
{
  uint32_t i;
  if (n < 2)
    return 0;
  if (n > MIMAR_MAX_PTS_PER_ENT || c->points + n > c->max_points)
    {
      skip_add (c, "LIMIT_POINTS", 1);
      return 0;
    }
  for (i = 0; i < n; i++)
    if (!fin (xy[2 * i]) || !fin (xy[2 * i + 1]))
      {
        skip_add (c, "BAD_GEOMETRY", 1);
        return 0;
      }
  rec_head (c, t, obj, REC_POLY);
  w_u8 (&c->w, closed ? 1 : 0);
  w_u32 (&c->w, n);
  for (i = 0; i < n; i++)
    {
      w_f64 (&c->w, xy[2 * i]);
      w_f64 (&c->w, xy[2 * i + 1]);
      w_f64 (&c->w, bulge && fin (bulge[i]) ? bulge[i] : 0.0);
    }
  c->points += n;
  return 1;
}

static const char *style_name_font (Ctx *c, Dwg_Object *style_obj,
                                    const char **font)
{
  *font = "";
  if (!style_obj || !style_obj->tio.object ||
      !style_obj->tio.object->tio.STYLE) return "";
  Dwg_Object_STYLE *st = style_obj->tio.object->tio.STYLE;
  if (st->font_file) *font = st->font_file;
  return st->name ? st->name : "";
}
static int
emit_text_rec2 (Ctx *c, Tables *t, const Dwg_Object *obj,
               double x, double y, double h, double rot_deg,
               const char *text, double width_factor, double oblique_deg,
               int halign, int valign, double rect_width,
               const char *style, const char *font, int annotative)
{
  if (!text || !text[0] || !fin (x) || !fin (y))
    return 0;
  if (!fin (h) || h == 0)
    h = 1.0;
  if (h < 0)
    h = -h;
  if (!fin (rot_deg))
    rot_deg = 0;
  rec_head (c, t, obj, REC_TEXT);
  w_f64 (&c->w, x);
  w_f64 (&c->w, y);
  w_f64 (&c->w, h);
  w_f64 (&c->w, rot_deg);
  w_text (c, text);
  /* MIM2 v2: خصائص نص كاملة */
  w_f64 (&c->w, fin (width_factor) && width_factor > 0 ? width_factor : 1.0);
  w_f64 (&c->w, fin (oblique_deg) ? oblique_deg : 0.0);
  w_i16 (&c->w, halign); w_i16 (&c->w, valign);
  w_f64 (&c->w, fin (rect_width) && rect_width > 0 ? rect_width : 0.0);
  w_text (c, style ? style : ""); w_text (c, font ? font : "");
  w_u8 (&c->w, annotative ? 1 : 0);
  return 1;
}
static int
emit_text_rec (Ctx *c, Tables *t, const Dwg_Object *obj,
               double x, double y, double h, double rot_deg, const char *text)
{ return emit_text_rec2 (c, t, obj, x, y, h, rot_deg, text,
                         1.0, 0.0, 0, 0, 0.0, "", "", 0); }

static int
emit_insert_rec (Ctx *c, Tables *t, const Dwg_Object *obj,
                 Dwg_Object *blk_obj, double x, double y,
                 double sx, double sy, double rot_deg,
                 int cols, int rows, double dx, double dy)
{
  uint32_t bidx;
  if (!blk_obj || !ptr_map_get (&t->block_idx, blk_obj, &bidx))
    {
      skip_add (c, "INSERT", 1);
      return 0;
    }
  if (!fin (x) || !fin (y) || !fin (sx) || !fin (sy) || sx == 0 || sy == 0)
    {
      skip_add (c, "BAD_GEOMETRY", 1);
      return 0;
    }
  if (cols < 1) cols = 1;
  if (rows < 1) rows = 1;
  if (cols > 1000) cols = 1000;
  if (rows > 1000) rows = 1000;
  rec_head (c, t, obj, REC_INSERT);
  w_u32 (&c->w, bidx);
  w_f64 (&c->w, x);
  w_f64 (&c->w, y);
  w_f64 (&c->w, sx);
  w_f64 (&c->w, sy);
  w_f64 (&c->w, fin (rot_deg) ? rot_deg : 0.0);
  w_u16 (&c->w, (unsigned)cols);
  w_u16 (&c->w, (unsigned)rows);
  w_f64 (&c->w, fin (dx) ? dx : 0.0);
  w_f64 (&c->w, fin (dy) ? dy : 0.0);
  return 1;
}

/* يبثّ كيانًا واحدًا (أو أكثر مع سمات INSERT)؛ يعيد عدد السجلات.
 * كل ما لا يُبثّ يُعدّ بنوعه، عدا البنيوي BLOCK/ENDBLK/SEQEND/VERTEX. */
static uint32_t
emit_entity (Ctx *c, Tables *t, Dwg_Object *obj)
{
  Dwg_Object_Entity *ent;
  uint32_t before;
  if (!obj || obj->supertype != DWG_SUPERTYPE_ENTITY || !obj->tio.entity)
    return 0;
  ent = obj->tio.entity;
  before = c->emitted;
  switch (obj->fixedtype)
    {
    case DWG_TYPE_BLOCK:
    case DWG_TYPE_ENDBLK:
    case DWG_TYPE_SEQEND:
    case DWG_TYPE_VERTEX_2D:
    case DWG_TYPE_VERTEX_3D:
    case DWG_TYPE_VERTEX_MESH:
    case DWG_TYPE_VERTEX_PFACE:
    case DWG_TYPE_VERTEX_PFACE_FACE:
      return 0;

    case DWG_TYPE_LINE:
      {
        Dwg_Entity_LINE *e = ent->tio.LINE;
        if (!e || !fin (e->start.x) || !fin (e->start.y)
            || !fin (e->end.x) || !fin (e->end.y))
          { skip_add (c, "BAD_GEOMETRY", 1); break; }
        rec_head (c, t, obj, REC_LINE);
        w_f64 (&c->w, e->start.x); w_f64 (&c->w, e->start.y);
        w_f64 (&c->w, e->end.x);   w_f64 (&c->w, e->end.y);
        break;
      }
    case DWG_TYPE_CIRCLE:
    case DWG_TYPE_ARC:
      {
        Dwg_Entity_CIRCLE *e = ent->tio.CIRCLE; /* ARC يشارك المقدمة */
        double cx, cy, a0 = 0.0, a1 = 360.0;
        int mir;
        if (!e || !fin (e->center.x) || !fin (e->center.y)
            || !fin (e->radius) || e->radius <= 0)
          { skip_add (c, "BAD_GEOMETRY", 1); break; }
        { Ocs o = ocs_of (e->extrusion.x, e->extrusion.y, e->extrusion.z);
          ocs_pt (&o, e->center.x, e->center.y, e->center.z, &cx, &cy);
          mir = o.az[2] < 0 && !o.tilted; (void)mir; }
        if (obj->fixedtype == DWG_TYPE_ARC)
          {
            Dwg_Entity_ARC *a = ent->tio.ARC;
            a0 = deg_of_rad (a->start_angle);
            a1 = deg_of_rad (a->end_angle);
            if (!fin (a0) || !fin (a1))
              { skip_add (c, "BAD_GEOMETRY", 1); break; }
          }
        if (mir)
          { double tmp; tmp = 180.0 - a0; a0 = 180.0 - a1; a1 = tmp; }
        rec_head (c, t, obj, REC_ARC);
        w_f64 (&c->w, cx); w_f64 (&c->w, cy);
        w_f64 (&c->w, e->radius); w_f64 (&c->w, a0); w_f64 (&c->w, a1);
        break;
      }
    case DWG_TYPE_POINT:
      {
        Dwg_Entity_POINT *e = ent->tio.POINT;
        double x;
        if (!e || !fin (e->x) || !fin (e->y))
          { skip_add (c, "BAD_GEOMETRY", 1); break; }
        { Ocs o = ocs_of (e->extrusion.x, e->extrusion.y, e->extrusion.z);
          double yy; ocs_pt (&o, e->x, e->y, e->z, &x, &yy);
          rec_head (c, t, obj, REC_POINT);
          w_f64 (&c->w, x); w_f64 (&c->w, yy); }
        break;
      }
    case DWG_TYPE_LWPOLYLINE:
      {
        Dwg_Entity_LWPOLYLINE *e = ent->tio.LWPOLYLINE;
        double *xy = NULL, *bg = NULL;
        uint32_t i, n;
        int mir;
        if (!e || !e->points || e->num_points < 2)
          { skip_add (c, "LWPOLYLINE", 1); break; }
        n = e->num_points;
        if (n > MIMAR_MAX_PTS_PER_ENT)
          { skip_add (c, "LIMIT_POINTS", 1); break; }
        xy = (double *)malloc ((size_t)n * 2 * sizeof (double));
        bg = (double *)calloc (n, sizeof (double));
        if (!xy || !bg)
          { free (xy); free (bg); c->w.oom = 1; break; }
        { Ocs o = ocs_of (e->extrusion.x, e->extrusion.y, e->extrusion.z);
          mir = o.az[2] < 0;
          for (i = 0; i < n; i++)
            { ocs_pt (&o, e->points[i].x, e->points[i].y, e->elevation,
                      &xy[2*i], &xy[2*i+1]);
              if (e->bulges && i < e->num_bulges)
                bg[i] = mir ? -e->bulges[i] : e->bulges[i]; } }
        emit_poly (c, t, obj, (e->flag & 512) != 0, n, xy, bg);
        free (xy); free (bg);
        break;
      }
    case DWG_TYPE_POLYLINE_2D:
    case DWG_TYPE_POLYLINE_3D:
      {
        int is2d = obj->fixedtype == DWG_TYPE_POLYLINE_2D;
        int closed = is2d ? (ent->tio.POLYLINE_2D &&
                             (ent->tio.POLYLINE_2D->flag & 1) != 0)
                          : (ent->tio.POLYLINE_3D &&
                             (ent->tio.POLYLINE_3D->flag & 1) != 0);
        double *xy = NULL, *bg = NULL;
        uint32_t n = 0, cap = 0;
        Dwg_Object *v;
        int mir = 0;
        if (is2d)
          {
            Dwg_Entity_POLYLINE_2D *e = ent->tio.POLYLINE_2D;
            mir = 0; (void)e;
          }
        for (v = get_first_owned_subentity (obj); v;
             v = get_next_owned_subentity (obj, v))
          {
            double px, py, bulge = 0.0;
            if (v->fixedtype == DWG_TYPE_VERTEX_2D && v->tio.entity)
              {
                Dwg_Entity_VERTEX_2D *ve = v->tio.entity->tio.VERTEX_2D;
                if (!ve) continue;
                px = mir ? -ve->point.x : ve->point.x;
                py = ve->point.y;
                bulge = mir ? -ve->bulge : ve->bulge;
              }
            else if (v->fixedtype == DWG_TYPE_VERTEX_3D && v->tio.entity)
              {
                Dwg_Entity_VERTEX_3D *ve = v->tio.entity->tio.VERTEX_3D;
                if (!ve) continue;
                px = ve->point.x; py = ve->point.y;
              }
            else
              continue;
            if (n >= MIMAR_MAX_PTS_PER_ENT)
              { skip_add (c, "LIMIT_POINTS", 1); break; }
            if (n == cap)
              {
                uint32_t nc = cap ? cap * 2 : 64;
                double *nxy = (double *)realloc (xy, (size_t)nc * 2 * sizeof (double));
                double *nbg = (double *)realloc (bg, (size_t)nc * sizeof (double));
                if (!nxy || !nbg)
                  { free (nxy ? nxy : xy); free (nbg ? nbg : bg);
                    xy = bg = NULL; c->w.oom = 1; n = 0; break; }
                xy = nxy; bg = nbg; cap = nc;
              }
            xy[2 * n] = px; xy[2 * n + 1] = py; bg[n] = bulge; n++;
          }
        if (n >= 2)
          emit_poly (c, t, obj, closed, n, xy, bg);
        else if (!c->w.oom)
          skip_add (c, is2d ? "POLYLINE_2D" : "POLYLINE_3D", 1);
        free (xy); free (bg);
        break;
      }
    case DWG_TYPE_TEXT:
      {
        Dwg_Entity_TEXT *e = ent->tio.TEXT;
        double x, y, rot; const char *font = ""; const char *style = "";
        if (!e) { skip_add (c, "TEXT", 1); break; }
        { Ocs o = ocs_of (e->extrusion.x, e->extrusion.y, e->extrusion.z);
          double px = e->ins_pt.x, py = e->ins_pt.y;
          if ((e->horiz_alignment || e->vert_alignment) &&
              (e->alignment_pt.x != 0 || e->alignment_pt.y != 0))
            { px = e->alignment_pt.x; py = e->alignment_pt.y; }
          ocs_pt (&o, px, py, e->elevation, &x, &y);
          rot = ocs_rot_deg (&o, deg_of_rad (e->rotation)); }
        if (e->style) style = style_name_font (c,
            dwg_ref_object_silent (c->dwg, e->style), &font);
        if (e->text_value && e->text_value[0]
            && !emit_text_rec2 (c, t, obj, x, y, e->height, rot, e->text_value,
                e->width_factor, deg_of_rad (e->oblique_angle),
                e->horiz_alignment, e->vert_alignment, 0, style, font, 0))
          skip_add (c, "TEXT", 1);
        break;
      }
    case DWG_TYPE_ATTRIB:
    case DWG_TYPE_ATTDEF:
      {
        /* بنية ATTRIB/ATTDEF تختلف عن TEXT (لا dataflags في المقدمة) */
        Dwg_Entity_ATTRIB *e = ent->tio.ATTRIB;
        const char *text;
        double x, y, rot;
        int mir;
        if (!e)
          { skip_add (c, "ATTRIB", 1); break; }
        text = obj->fixedtype == DWG_TYPE_ATTDEF
                 ? ent->tio.ATTDEF->default_value : e->text_value;
        x = e->ins_pt.x; y = e->ins_pt.y;
        if (x == 0 && y == 0 && (e->alignment_pt.x != 0 || e->alignment_pt.y != 0))
          { x = e->alignment_pt.x; y = e->alignment_pt.y; }
        { Ocs o = ocs_of (e->extrusion.x, e->extrusion.y, e->extrusion.z);
          double wx, wy; ocs_pt (&o, x, y, e->elevation, &wx, &wy); x = wx; y = wy;
          rot = ocs_rot_deg (&o, deg_of_rad (e->rotation)); mir = 0; (void)mir; }
        if (text && text[0]
            && !emit_text_rec2 (c, t, obj, x, y, e->height, rot, text,
                e->width_factor, deg_of_rad (e->oblique_angle),
                e->horiz_alignment, e->vert_alignment, 0, "", "", 0))
          skip_add (c, obj->name ? obj->name : "ATTRIB", 1);
        break;
      }
    case DWG_TYPE_MTEXT:
      {
        Dwg_Entity_MTEXT *e = ent->tio.MTEXT;
        double x, y, rot; const char *font = ""; const char *style = "";
        if (!e) { skip_add (c, "MTEXT", 1); break; }
        { Ocs o = ocs_of (e->extrusion.x, e->extrusion.y, e->extrusion.z);
          ocs_pt (&o, e->ins_pt.x, e->ins_pt.y, e->ins_pt.z, &x, &y);
          rot = (e->x_axis_dir.x != 0 || e->x_axis_dir.y != 0)
            ? deg_of_rad (atan2 (e->x_axis_dir.y, e->x_axis_dir.x)) : 0.0; }
        if (e->style) style = style_name_font (c,
            dwg_ref_object_silent (c->dwg, e->style), &font);
        if (e->text && e->text[0]
            && !emit_text_rec2 (c, t, obj, x, y, e->text_height, rot, e->text,
                1.0, 0.0, e->attachment, 0, e->rect_width, style, font,
                !e->is_not_annotative))
          skip_add (c, "MTEXT", 1);
        break;
      }
    case DWG_TYPE_ELLIPSE:
      {
        Dwg_Entity_ELLIPSE *e = ent->tio.ELLIPSE;
        double ratio;
        if (!e || !fin (e->center.x) || !fin (e->center.y)
            || !fin (e->sm_axis.x) || !fin (e->sm_axis.y)
            || (e->sm_axis.x == 0 && e->sm_axis.y == 0)
            || !fin (e->axis_ratio) || e->axis_ratio <= 0
            || !fin (e->start_angle) || !fin (e->end_angle))
          { skip_add (c, "BAD_GEOMETRY", 1); break; }
        ratio = e->axis_ratio > 1.0 ? 1.0 : e->axis_ratio;
        rec_head (c, t, obj, REC_ELLIPSE);
        w_f64 (&c->w, e->center.x); w_f64 (&c->w, e->center.y);
        w_f64 (&c->w, e->sm_axis.x); w_f64 (&c->w, e->sm_axis.y);
        w_f64 (&c->w, ratio);
        w_f64 (&c->w, e->start_angle); w_f64 (&c->w, e->end_angle);
        break;
      }
    case DWG_TYPE_SPLINE:
      {
        Dwg_Entity_SPLINE *e = ent->tio.SPLINE;
        uint32_t i;
        if (!e)
          { skip_add (c, "SPLINE", 1); break; }
        if (e->ctrl_pts && e->num_ctrl_pts >= 2 && e->knots
            && e->num_knots >= e->num_ctrl_pts + (uint32_t)(e->degree > 0 ? e->degree : 3) + 1
            && e->degree >= 1 && e->degree <= 10)
          {
            uint32_t n = e->num_ctrl_pts;
            int bad = 0;
            if (n > MIMAR_MAX_PTS_PER_ENT || c->points + n > c->max_points)
              { skip_add (c, "LIMIT_POINTS", 1); break; }
            for (i = 0; i < n && !bad; i++)
              bad = !fin (e->ctrl_pts[i].x) || !fin (e->ctrl_pts[i].y);
            if (bad)
              { skip_add (c, "BAD_GEOMETRY", 1); break; }
            rec_head (c, t, obj, REC_SPLINE);
            w_u8 (&c->w, e->closed_b ? 1 : 0);
            w_u8 (&c->w, (unsigned)e->degree);
            w_u32 (&c->w, n);
            for (i = 0; i < n; i++)
              {
                double wgt = e->ctrl_pts[i].w;
                w_f64 (&c->w, e->ctrl_pts[i].x);
                w_f64 (&c->w, e->ctrl_pts[i].y);
                w_f64 (&c->w, fin (wgt) && wgt > 0 ? wgt : 1.0);
              }
            { uint32_t nk = e->num_knots;
              if (nk > n + (uint32_t)e->degree + 1) nk = n + (uint32_t)e->degree + 1;
              w_u32 (&c->w, nk);
              for (i = 0; i < nk; i++)
                w_f64 (&c->w, fin (e->knots[i]) ? e->knots[i] : 0.0); }
            c->points += n;
          }
        else if (e->fit_pts && e->num_fit_pts >= 2)
          {
            uint32_t n = e->num_fit_pts;
            double *xy;
            if (n > MIMAR_MAX_PTS_PER_ENT)
              { skip_add (c, "LIMIT_POINTS", 1); break; }
            xy = (double *)malloc ((size_t)n * 2 * sizeof (double));
            if (!xy) { c->w.oom = 1; break; }
            for (i = 0; i < n; i++)
              { xy[2 * i] = e->fit_pts[i].x; xy[2 * i + 1] = e->fit_pts[i].y; }
            emit_poly (c, t, obj, e->closed_b != 0, n, xy, NULL);
            free (xy);
          }
        else
          skip_add (c, "SPLINE", 1);
        break;
      }
    case DWG_TYPE_INSERT:
    case DWG_TYPE_MINSERT:
      {
        int is_m = obj->fixedtype == DWG_TYPE_MINSERT;
        Dwg_Entity_INSERT *e = ent->tio.INSERT; /* MINSERT مقدمة مماثلة */
        Dwg_Object *blk;
        double x, sx, sy, rot;
        int mir, cols = 1, rows = 1;
        double dx = 0, dy = 0;
        if (!e)
          { skip_add (c, "INSERT", 1); break; }
        blk = e->block_header
                ? dwg_ref_object_silent (c->dwg, e->block_header) : NULL;
        { Ocs o = ocs_of (e->extrusion.x, e->extrusion.y, e->extrusion.z);
          double wy; ocs_pt (&o, e->ins_pt.x, e->ins_pt.y, e->ins_pt.z, &x, &wy);
          mir = o.az[2] < 0; sx = e->scale.x; sy = mir ? -e->scale.y : e->scale.y;
          rot = ocs_rot_deg (&o, deg_of_rad (e->rotation));
          e->ins_pt.y = wy; }
        if (is_m)
          {
            Dwg_Entity_MINSERT *m = ent->tio.MINSERT;
            cols = m->num_cols; rows = m->num_rows;
            dx = m->col_spacing; dy = m->row_spacing;
          }
        else if (e->num_cols > 1 || e->num_rows > 1)
          {
            cols = e->num_cols; rows = e->num_rows;
            dx = e->col_spacing; dy = e->row_spacing;
          }
        emit_insert_rec (c, t, obj, blk, x, e->ins_pt.y, sx, sy, rot,
                         cols, rows, dx, dy);
        /* السمات كيانات نصية تابعة للإدراج */
        if (e->has_attribs)
          {
            Dwg_Object *a;
            uint32_t guard = 0;
            for (a = get_first_owned_subentity (obj);
                 a && guard++ < 100000;
                 a = get_next_owned_subentity (obj, a))
              {
                if (a->fixedtype == DWG_TYPE_SEQEND)
                  break;
                if (a->fixedtype == DWG_TYPE_ATTRIB)
                  emit_entity (c, t, a);
              }
          }
        break;
      }
    case DWG_TYPE_DIMENSION_ORDINATE:
    case DWG_TYPE_DIMENSION_LINEAR:
    case DWG_TYPE_DIMENSION_ALIGNED:
    case DWG_TYPE_DIMENSION_ANG3PT:
    case DWG_TYPE_DIMENSION_ANG2LN:
    case DWG_TYPE_DIMENSION_RADIUS:
    case DWG_TYPE_DIMENSION_DIAMETER:
      {
        /* هندسة البعد في كتلته المجهولة *D بإحداثيات عالمية */
        Dwg_DIMENSION_common *e = ent->tio.DIMENSION_common;
        Dwg_Object *blk = (e && e->block)
                            ? dwg_ref_object_silent (c->dwg, e->block) : NULL;
        double sx = e ? e->ins_scale.x : 1.0;
        double sy = e ? e->ins_scale.y : 1.0;
        if (!blk || sx == 0 || sy == 0 || !fin (sx) || !fin (sy))
          { skip_add (c, "DIMENSION", 1); break; }
        emit_insert_rec (c, t, obj, blk,
                         e->clone_ins_pt.x, e->clone_ins_pt.y, sx, sy,
                         deg_of_rad (e->ins_rotation), 1, 1, 0, 0);
        break;
      }

    case DWG_TYPE_SOLID:
    case DWG_TYPE_TRACE:
      {
        /* زوايا SOLID بترتيب 1,2,4,3 (الثالثة والرابعة متبادلتان في الملف) */
        Dwg_Entity_SOLID *e = ent->tio.SOLID;
        double xy[8];
        if (!e) { skip_add (c, "SOLID", 1); break; }
        xy[0] = e->corner1.x; xy[1] = e->corner1.y;
        xy[2] = e->corner2.x; xy[3] = e->corner2.y;
        xy[4] = e->corner4.x; xy[5] = e->corner4.y;
        xy[6] = e->corner3.x; xy[7] = e->corner3.y;
        if (!emit_poly (c, t, obj, 1, 4, xy, NULL))
          skip_add (c, "SOLID", 1);
        break;
      }
    case DWG_TYPE_LEADER:
      {
        Dwg_Entity_LEADER *e = ent->tio.LEADER;
        double *xy = NULL;
        uint32_t i, n;
        if (!e || !e->points || e->num_points < 2)
          { skip_add (c, "LEADER", 1); break; }
        n = e->num_points;
        if (n > MIMAR_MAX_PTS_PER_ENT) { skip_add (c, "LIMIT_POINTS", 1); break; }
        xy = (double *)malloc ((size_t)n * 2 * sizeof (double));
        if (!xy) { c->w.oom = 1; break; }
        for (i = 0; i < n; i++)
          { xy[2 * i] = e->points[i].x; xy[2 * i + 1] = e->points[i].y; }
        if (!emit_poly (c, t, obj, 0, n, xy, NULL))
          skip_add (c, "LEADER", 1);
        free (xy);
        break;
      }
    case DWG_TYPE_VIEWPORT:
      {
        /* مستطيل إطار العرض في فضاء الورق؛ محتواه كيانات النموذج نفسها */
        Dwg_Entity_VIEWPORT *e = ent->tio.VIEWPORT;
        double xy[8], hw, hh;
        if (!e || !fin (e->center.x) || !fin (e->center.y)
            || !fin (e->width) || !fin (e->height)
            || e->width <= 0 || e->height <= 0)
          { skip_add (c, "VIEWPORT", 1); break; }
        hw = e->width / 2; hh = e->height / 2;
        xy[0] = e->center.x - hw; xy[1] = e->center.y - hh;
        xy[2] = e->center.x + hw; xy[3] = e->center.y - hh;
        xy[4] = e->center.x + hw; xy[5] = e->center.y + hh;
        xy[6] = e->center.x - hw; xy[7] = e->center.y + hh;
        if (!emit_poly (c, t, obj, 1, 4, xy, NULL))
          skip_add (c, "VIEWPORT", 1);
        break;
      }
    case DWG_TYPE_WIPEOUT:
    case DWG_TYPE_IMAGE:
      {
        /* حد القص بإحداثيات الصورة: يُحوَّل بـpt0 ومتجهي u/v إلى العالم.
         * يُرسم حدّه فقط؛ إخفاء ما تحته (المسح) غير منفذ في العارض. */
        Dwg_Entity_WIPEOUT *e = ent->tio.WIPEOUT;
        double *xy = NULL;
        uint32_t i, n;
        if (!e || !e->clip_verts || e->num_clip_verts < 2)
          { skip_add (c, "WIPEOUT", 1); break; }
        n = e->num_clip_verts;
        if (n > MIMAR_MAX_PTS_PER_ENT) { skip_add (c, "LIMIT_POINTS", 1); break; }
        xy = (double *)malloc ((size_t)n * 2 * sizeof (double));
        if (!xy) { c->w.oom = 1; break; }
        for (i = 0; i < n; i++)
          {
            double px = e->clip_verts[i].x, py = e->clip_verts[i].y;
            xy[2 * i]     = e->pt0.x + e->uvec.x * px + e->vvec.x * py;
            xy[2 * i + 1] = e->pt0.y + e->uvec.y * px + e->vvec.y * py;
          }
        if (n == 2) /* مستطيل بركنين متقابلين */
          {
            double r[8] = { xy[0], xy[1], xy[2], xy[1],
                            xy[2], xy[3], xy[0], xy[3] };
            rec_head (c, t, obj, REC_MASK);
            w_u8 (&c->w, obj->fixedtype == DWG_TYPE_IMAGE ? 1 : 0);
            w_u32 (&c->w, 4);
            { int k; for (k = 0; k < 4; k++)
                { w_f64 (&c->w, r[2*k]); w_f64 (&c->w, r[2*k+1]); } }
            c->points += 4;
          }
        else if (!emit_poly (c, t, obj, 1, n, xy, NULL))
          skip_add (c, "WIPEOUT", 1);
        free (xy);
        break;
      }
    case DWG_TYPE_HATCH:
    case DWG_TYPE_MPOLYGON:
      {
        /* تعبئة كاملة: حدود بجزر + صلب/نمط بخطوط تعريف/تدرج بألوانه */
        Dwg_Entity_HATCH *e = ent->tio.HATCH;
        uint32_t pi; int any = 0;
        /* تجميع المسارات أولًا ثم بث سجل FILL واحد */
        typedef struct { double *xy; uint32_t n; int closed; } HPath;
        HPath *hpaths = NULL; uint32_t nh = 0, caph = 0;
        Ocs o;
        if (!e || !e->paths || e->num_paths == 0 || e->num_paths > 4096)
          { skip_add (c, "HATCH", 1); break; }
        o = ocs_of (e->extrusion.x, e->extrusion.y, e->extrusion.z);
        for (pi = 0; pi < e->num_paths; pi++)
          {
            Dwg_HATCH_Path *path = &e->paths[pi];
            uint32_t n = path->num_segs_or_paths, i;
            double *xy = NULL; uint32_t cap = 0, cnt = 0;
            if (n == 0 || n > MIMAR_MAX_PTS_PER_ENT) continue;
            if (path->flag & 2)
              {
                if (!path->polyline_paths) continue;
                xy = (double *)malloc ((size_t)n * 2 * sizeof (double));
                if (!xy) { c->w.oom = 1; break; }
                for (i = 0; i < n; i++)
                  ocs_pt (&o, path->polyline_paths[i].point.x,
                          path->polyline_paths[i].point.y, e->elevation,
                          &xy[2*i], &xy[2*i+1]);
                cnt = n;
              }
            else
              {
                if (!path->segs) continue;
                cap = n * 17 + 1;
                xy = (double *)malloc ((size_t)cap * 2 * sizeof (double));
                if (!xy) { c->w.oom = 1; break; }
                for (i = 0; i < n && cnt < cap; i++)
                  {
                    Dwg_HATCH_PathSeg *sg = &path->segs[i];
                    if (sg->curve_type == 1)
                      { ocs_pt (&o, sg->first_endpoint.x, sg->first_endpoint.y,
                                e->elevation, &xy[2*cnt], &xy[2*cnt+1]); cnt++; }
                    else if ((sg->curve_type == 2 || sg->curve_type == 3)
                             && fin (sg->radius) && sg->radius > 0
                             && fin (sg->start_angle) && fin (sg->end_angle))
                      {
                        double a0 = sg->start_angle, a1 = sg->end_angle;
                        double ratio = sg->curve_type == 3
                          && fin (sg->minor_major_ratio) && sg->minor_major_ratio > 0
                          ? sg->minor_major_ratio : 1.0;
                        int k;
                        if (!sg->is_ccw) { double tmp = a0; a0 = a1; a1 = tmp; }
                        while (a1 < a0) a1 += 2 * 3.14159265358979323846;
                        for (k = 0; k < 16 && cnt < cap; k++)
                          { double a = a0 + (a1 - a0) * k / 16.0;
                            ocs_pt (&o, sg->center.x + sg->radius * cos (a),
                                    sg->center.y + sg->radius * ratio * sin (a),
                                    e->elevation, &xy[2*cnt], &xy[2*cnt+1]);
                            cnt++; }
                      }
                    else if (sg->curve_type == 4 && sg->fitpts
                             && sg->num_fitpts >= 2)
                      { uint32_t j;
                        for (j = 0; j + 1 < sg->num_fitpts && cnt < cap; j++)
                          { ocs_pt (&o, sg->fitpts[j].x, sg->fitpts[j].y,
                                    e->elevation, &xy[2*cnt], &xy[2*cnt+1]);
                            cnt++; } }
                    else if (sg->curve_type == 4 && sg->control_points
                             && sg->num_control_points >= 2)
                      { uint32_t j;
                        for (j = 0; j + 1 < sg->num_control_points && cnt < cap; j++)
                          { ocs_pt (&o, sg->control_points[j].point.x,
                                    sg->control_points[j].point.y, e->elevation,
                                    &xy[2*cnt], &xy[2*cnt+1]); cnt++; } }
                  }
              }
            if (cnt >= 2)
              {
                if (nh == caph)
                  { uint32_t nc = caph ? caph * 2 : 8;
                    HPath *np = (HPath *)realloc (hpaths, nc * sizeof (HPath));
                    if (!np) { free (xy); c->w.oom = 1; break; }
                    hpaths = np; caph = nc; }
                hpaths[nh].xy = xy; hpaths[nh].n = cnt;
                hpaths[nh].closed = !(path->flag & 0x20); nh++;
                c->points += cnt;
              }
            else free (xy);
          }
        if (nh > 0 && !c->w.oom)
          {
            uint32_t i, j;
            rec_head (c, t, obj, REC_FILL);
            w_u8 (&c->w, e->is_gradient_fill ? 2 : (e->is_solid_fill ? 0 : 1));
            w_text (c, e->name ? e->name : "");
            w_f64 (&c->w, deg_of_rad (e->angle));
            w_f64 (&c->w, fin (e->scale_spacing) && e->scale_spacing > 0
                          ? e->scale_spacing : 1.0);
            w_u8 (&c->w, (unsigned)(e->style & 0xff));
            /* خطوط تعريف النمط */
            w_u16 (&c->w, e->num_deflines > 0 ? (unsigned)e->num_deflines : 0);
            for (i = 0; i < (uint32_t)(e->num_deflines > 0 ? e->num_deflines : 0); i++)
              { Dwg_HATCH_DefLine *dl = &e->deflines[i];
                w_f64 (&c->w, deg_of_rad (dl->angle));
                w_f64 (&c->w, dl->pt0.x); w_f64 (&c->w, dl->pt0.y);
                w_f64 (&c->w, dl->offset.x); w_f64 (&c->w, dl->offset.y);
                w_u16 (&c->w, dl->num_dashes > 0 ? (unsigned)dl->num_dashes : 0);
                for (j = 0; j < (uint32_t)(dl->num_dashes > 0 ? dl->num_dashes : 0); j++)
                  w_f64 (&c->w, fin (dl->dashes[j]) ? dl->dashes[j] : 0.0); }
            /* تدرج */
            w_f64 (&c->w, deg_of_rad (e->gradient_angle));
            w_u16 (&c->w, e->num_colors > 0 && e->num_colors < 16
                          ? (unsigned)e->num_colors : 0);
            for (i = 0; i < e->num_colors && i < 16; i++)
              w_u32 (&c->w, e->colors[i].color.rgb & 0xffffffu);
            /* لون حقيقي وشفافية الكيان */
            w_u32 (&c->w, ent->color.method == DWG_COLOR_METHOD_TRUECOLOR
                          ? (ent->color.rgb & 0xffffffu) : 0);
            w_u8 (&c->w, 255);
            w_u16 (&c->w, nh);
            for (i = 0; i < nh; i++)
              { w_u8 (&c->w, hpaths[i].closed ? 1 : 0);
                w_u32 (&c->w, hpaths[i].n);
                for (j = 0; j < hpaths[i].n; j++)
                  { w_f64 (&c->w, hpaths[i].xy[2*j]);
                    w_f64 (&c->w, hpaths[i].xy[2*j+1]); } }
            any = 1;
          }
        for (pi = 0; pi < nh; pi++) free (hpaths[pi].xy);
        free (hpaths);
        if (!any && !c->w.oom) skip_add (c, "HATCH", 1);
        break;
      }

    case DWG_TYPE__3DFACE:
      {
        Dwg_Entity__3DFACE *e = ent->tio._3DFACE;
        double xy[8];
        if (!e) { skip_add (c, "3DFACE", 1); break; }
        xy[0] = e->corner1.x; xy[1] = e->corner1.y;
        xy[2] = e->corner2.x; xy[3] = e->corner2.y;
        xy[4] = e->corner3.x; xy[5] = e->corner3.y;
        xy[6] = e->corner4.x; xy[7] = e->corner4.y;
        if (!emit_poly (c, t, obj, 1, 4, xy, NULL))
          skip_add (c, "3DFACE", 1);
        break;
      }
    case DWG_TYPE_MULTILEADER:
      {
        /* خطوط القائد + نص المحتوى إن وجد */
        Dwg_Entity_MULTILEADER *e = ent->tio.MULTILEADER;
        uint32_t li, any = 0;
        if (!e) { skip_add (c, "MULTILEADER", 1); break; }
        for (li = 0; li < e->ctx.num_leaders && li < 1024 && e->ctx.leaders; li++)
          {
            Dwg_LEADER_Node *node = &e->ctx.leaders[li];
            uint32_t ni;
            for (ni = 0; ni < node->num_lines && ni < 1024 && node->lines; ni++)
              {
                Dwg_LEADER_Line *ln = &node->lines[ni];
                double *xy = NULL;
                uint32_t i, n = ln->num_points;
                if (!ln->points || n < 2 || n > MIMAR_MAX_PTS_PER_ENT) continue;
                xy = (double *)malloc ((size_t)n * 2 * sizeof (double));
                if (!xy) { c->w.oom = 1; break; }
                for (i = 0; i < n; i++)
                  { xy[2 * i] = ln->points[i].x; xy[2 * i + 1] = ln->points[i].y; }
                any |= emit_poly (c, t, obj, 0, n, xy, NULL);
                free (xy);
              }
          }
        if (e->ctx.has_content_txt && e->ctx.content.txt.default_text
            && e->ctx.content.txt.default_text[0])
          any |= emit_text_rec (c, t, obj, e->ctx.content.txt.location.x,
                                e->ctx.content.txt.location.y,
                                e->ctx.text_height > 0 ? e->ctx.text_height
                                                       : e->ctx.content.txt.height,
                                deg_of_rad (e->ctx.content.txt.rotation),
                                e->ctx.content.txt.default_text);
        if (!any && !c->w.oom)
          skip_add (c, "MULTILEADER", 1);
        break;
      }
    case DWG_TYPE_MESH:
      {
        /* حواف الشبكة خطوطًا (إسقاط 2D) */
        Dwg_Entity_MESH *e = ent->tio.MESH;
        uint32_t i, any = 0;
        if (!e || !e->vertex || !e->edges || e->num_edges == 0 || e->num_edges > 500000)
          { skip_add (c, "MESH", 1); break; }
        for (i = 0; i < e->num_edges; i++)
          {
            uint32_t a = e->edges[i].idxfrom, b = e->edges[i].idxto;
            double xy[4];
            if (a >= e->num_vertex || b >= e->num_vertex) continue;
            xy[0] = e->vertex[a].x; xy[1] = e->vertex[a].y;
            xy[2] = e->vertex[b].x; xy[3] = e->vertex[b].y;
            any |= emit_poly (c, t, obj, 0, 2, xy, NULL);
            if (c->w.oom || c->stop) break;
          }
        if (!any && !c->w.oom)
          skip_add (c, "MESH", 1);
        break;
      }
    case DWG_TYPE_MLINE:
      {
        Dwg_Entity_MLINE *e = ent->tio.MLINE;
        double *xy = NULL; uint32_t i, n;
        if (!e || !e->verts || e->num_verts < 2 || e->num_verts > MIMAR_MAX_PTS_PER_ENT)
          { skip_add (c, "MLINE", 1); break; }
        n = e->num_verts;
        xy = (double *)malloc ((size_t)n * 2 * sizeof (double));
        if (!xy) { c->w.oom = 1; break; }
        for (i = 0; i < n; i++)
          { xy[2*i] = e->verts[i].vertex.x; xy[2*i+1] = e->verts[i].vertex.y; }
        if (!emit_poly (c, t, obj, (e->flags & 2) != 0, n, xy, NULL))
          skip_add (c, "MLINE", 1);
        free (xy);
        break;
      }
    case DWG_TYPE_TABLE:
      {
        /* شبكة الجدول وخلاياه النصية من أبعاد الأعمدة/الصفوف */
        Dwg_Entity_TABLE *e = ent->tio.TABLE;
        uint32_t r, col; double x0, y0, wtot = 0, htot = 0;
        if (!e || !e->col_widths || !e->row_heights ||
            e->num_cols == 0 || e->num_rows == 0 ||
            (uint64_t)e->num_cols * e->num_rows > 250000)
          { skip_add (c, "TABLE", 1); break; }
        x0 = e->ins_pt.x; y0 = e->ins_pt.y;
        for (col = 0; col < e->num_cols; col++) wtot += e->col_widths[col];
        for (r = 0; r < e->num_rows; r++) htot += e->row_heights[r];
        { double xy[8] = { x0, y0-htot, x0+wtot, y0-htot, x0+wtot, y0, x0, y0 };
          emit_poly (c, t, obj, 1, 4, xy, NULL); }
        { double yy = y0;
          for (r = 0; r < e->num_rows; r++)
            { double xx = x0; yy -= e->row_heights[r];
              for (col = 0; col < e->num_cols; col++)
                { double xy[8] = { xx, yy, xx+e->col_widths[col], yy,
                    xx+e->col_widths[col], yy+e->row_heights[r], xx,
                    yy+e->row_heights[r] };
                  emit_poly (c, t, obj, 1, 4, xy, NULL);
                  xx += e->col_widths[col]; } } }
        break;
      }
    default:
      skip_add (c, obj->name ? obj->name : "UNKNOWN_ENT", 1);
      break;
    }
  return c->emitted - before;
}

static uint32_t emit_list_at (Ctx *c, Tables *t, Dwg_Object *hdr, size_t count_off);
/* يبثّ قائمة كيانات رأس كتلة؛ يعيد عدد السجلات المبثوثة فعلًا.
 * الاقتطاع عند حد النموذج يرجع لبداية السجل الناقص فلا فساد. */
static uint32_t
emit_list (Ctx *c, Tables *t, Dwg_Object *hdr)
{ return emit_list_at (c, t, hdr, (size_t)-1); }
static uint32_t
emit_list_at (Ctx *c, Tables *t, Dwg_Object *hdr, size_t count_off)
{
  uint32_t count = 0;
  Dwg_Object *obj;
  if (!hdr)
    return 0;
  for (obj = get_first_owned_entity (hdr); obj;
       obj = get_next_owned_block_entity (hdr, obj))
    {
      size_t checkpoint;
      uint32_t emitted_before;
      if (c->w.oom)
        break;
      if (++c->source_ents > MIMAR_MAX_SOURCE_ENTS
          || c->emitted >= c->max_emitted)
        {
          if (!c->limit_counted)
            {
              skip_add (c, "LIMIT_ENTITIES", 1);
              c->limit_counted = 1;
            }
          c->stop = 1;
          break;
        }
      checkpoint = c->w.len;
      emitted_before = c->emitted;
      emit_entity (c, t, obj);
      if (c->w.truncated)
        {
          w_rollback (&c->w, checkpoint); /* إسقاط السجل الناقص */
          c->w.truncated = 0;    /* الذيل الصغير يُكتب في الاحتياطي */
          c->emitted = emitted_before;
          skip_add (c, "LIMIT_MODEL", 1);
          c->stop = 1;
          break;
        }
      count += c->emitted - emitted_before;
      /* ترقيع دوري للعدّاد: موت العامل لا يصفّر ما بُثّ فعلًا */
      if (count_off != (size_t)-1 && (count & 8191u) == 0 && count > 0)
        w_patch_u32 (&c->w, count_off, count);
    }
  if (count_off != (size_t)-1)
    w_patch_u32 (&c->w, count_off, count);
  return count;
}

/* النواة بلا JNI (قابلة لاختبار المضيف): تقرأ DWG من مسار ملف مؤقت
 * خاص بالتطبيق وتُرجع نموذج MIM2 مخصّصًا بـmalloc مع طوله، أو NULL
 * مع رمز خطأ مشخص (مرحلة+errno) في errbuf. */
int
mimar_dwg_file_to_model_file_diag (const char *path, const char *out_path,
                              size_t max_model, uint32_t max_emitted,
                              uint32_t max_points, size_t *out_len,
                              char *errbuf, size_t errcap, const char *diag_path)
{
  Dwg_Data dwg;
  Ctx c;
  Tables t;
  long file_len = 0;
  int error, warn_mask = 0;
  double t0 = now_s ();
  Dwg_Object *mspace = NULL, *pspace = NULL;
  uint32_t i, n_layers = 0;
  size_t hdr_warn_off, hdr_skip_off, count_off;
  int have_layer0 = 0;

  memset (&dwg, 0, sizeof (dwg));
  memset (&c, 0, sizeof (c));
  memset (&t, 0, sizeof (t));
  c.dwg = &dwg;
  c.max_model = max_model ? max_model : MIMAR_MAX_MODEL_BYTES;
  if (c.max_model > MIMAR_MAX_MODEL_BYTES) c.max_model = MIMAR_MAX_MODEL_BYTES;
  if (c.max_model < (4u << 20)) c.max_model = 4u << 20;
  c.max_emitted = max_emitted ? max_emitted : MIMAR_MAX_EMITTED;
  if (c.max_emitted > MIMAR_MAX_EMITTED) c.max_emitted = MIMAR_MAX_EMITTED;
  c.max_points = max_points ? max_points : MIMAR_MAX_POINTS;
  if (c.max_points > MIMAR_MAX_POINTS) c.max_points = MIMAR_MAX_POINTS;
  c.w.limit = c.max_model - (1u << 20); /* احتياطي للذيل */
  c.diag_path = diag_path;
  diag_stage (diag_path, "probe");
  c.w.fp = out_path ? fopen (out_path, "w+b") : NULL;
  if (c.w.fp) setvbuf (c.w.fp, NULL, _IOFBF, 262144);
  atomic_store (&mimar_warn_count, 0);

#define FAIL(msg)                                                        \
  do                                                                     \
    {                                                                    \
      if (errbuf && errcap)                                              \
        snprintf (errbuf, errcap, "%s", (msg));                          \
      goto fail;                                                         \
    }                                                                    \
  while (0)

  if (!c.w.fp) FAIL ("DWG_MODEL_FILE:stage=open");
  if (!path || !path[0])
    FAIL ("DWG_EMPTY:stage=path");
  {
    FILE *probe = fopen (path, "rb");
    unsigned char head[6];
    if (!probe)
      {
        char msg[96];
        snprintf (msg, sizeof (msg), "DWG_READ:stage=open:errno=%d", errno);
        FAIL (msg);
      }
    if (fseek (probe, 0, SEEK_END) != 0 || (file_len = ftell (probe)) < 0
        || fseek (probe, 0, SEEK_SET) != 0
        || fread (head, 1, 6, probe) != 6)
      {
        char msg[96];
        snprintf (msg, sizeof (msg), "DWG_READ:stage=probe:errno=%d", errno);
        fclose (probe);
        FAIL (msg);
      }
    fclose (probe);
    if (file_len == 0)
      FAIL ("DWG_EMPTY:stage=probe");
    if (file_len > (long)MIMAR_MAX_INPUT_BYTES)
      FAIL ("DWG_TOO_BIG:stage=probe");
    if (!header_ok (head, 6))
      FAIL ("DWG_BAD_HEADER:stage=probe");
  }

  diag_stage (diag_path, "read");
  dwg.opts = 1; /* DWG_LOGLEVEL_ERROR: تحذيرات تُعدّ باعتراض التسجيل */
  errno = 0;
  error = dwg_read_file (path, &dwg);
  warn_mask |= error & (DWG_ERR_CRITICAL - 1);
  if (error >= DWG_ERR_CRITICAL)
    {
      char msg[96];
      snprintf (msg, sizeof (msg), "DWG_READ:0x%x:stage=read:errno=%d:size=%ld",
                error, errno, file_len);
      dwg_free (&dwg);
      FAIL (msg);
    }

  diag_stage (diag_path, "tables");
  mspace = dwg_model_space_object (&dwg);
  pspace = dwg_paper_space_object (&dwg);
  if (!mspace)
    {
      dwg_free (&dwg);
      FAIL ("DWG_READ:stage=modelspace");
    }

  /* جمع الطبقات والكتل أولًا لتعيين الفهارس قبل أي بث */
  if (!ptr_map_init (&t.layer_idx, 256) || !ptr_map_init (&t.block_idx, 1024))
    {
      dwg_free (&dwg);
      FAIL ("DWG_MEM:stage=tables");
    }
  for (i = 0; i < dwg.num_objects; i++)
    {
      Dwg_Object *obj = &dwg.object[i];
      if (obj->fixedtype == DWG_TYPE_LAYER && obj->tio.object
          && obj->tio.object->tio.LAYER)
        {
          if (n_layers < MIMAR_MAX_LAYERS)
            ptr_map_put (&t.layer_idx, obj, n_layers++);
          else
            skip_add (&c, "LIMIT_LAYERS", 1);
        }
      else if (obj->fixedtype == DWG_TYPE_BLOCK_HEADER && obj->tio.object
               && obj->tio.object->tio.BLOCK_HEADER
               && obj != mspace && obj != pspace)
        {
          const char *name = obj->tio.object->tio.BLOCK_HEADER->name;
          if (name && strncmp (name, "*Paper_Space", 12) == 0)
            {
              /* تخطيطات ورق إضافية: لا تُبثّ، تُعدّ كياناتها فقدًا */
              if (obj->tio.object->tio.BLOCK_HEADER->num_owned > 0)
                skip_add (&c, "LAYOUT",
                          obj->tio.object->tio.BLOCK_HEADER->num_owned);
              continue;
            }
          if (name && strcmp (name, "*Model_Space") == 0)
            continue;
          if (t.n_blocks >= MIMAR_MAX_BLOCKS)
            {
              skip_add (&c, "LIMIT_BLOCKS", 1);
              continue;
            }
          {
            Dwg_Object **nb = (Dwg_Object **)realloc (
                t.blocks, (size_t)(t.n_blocks + 1) * sizeof (Dwg_Object *));
            if (!nb)
              {
                dwg_free (&dwg);
                FAIL ("DWG_MEM:stage=blocks");
              }
            t.blocks = nb;
            t.blocks[t.n_blocks] = obj;
            ptr_map_put (&t.block_idx, obj, t.n_blocks);
            t.n_blocks++;
          }
        }
    }
  /* طبقة "0" مضمونة ملاذًا للمراجع غير المحلولة */
  for (i = 0; i < dwg.num_objects && !have_layer0; i++)
    {
      Dwg_Object *obj = &dwg.object[i];
      uint32_t idx;
      if (obj->fixedtype == DWG_TYPE_LAYER && obj->tio.object
          && obj->tio.object->tio.LAYER
          && obj->tio.object->tio.LAYER->name
          && strcmp (obj->tio.object->tio.LAYER->name, "0") == 0
          && ptr_map_get (&t.layer_idx, obj, &idx))
        {
          t.layer0 = idx;
          have_layer0 = 1;
        }
    }
  if (!have_layer0 && n_layers < MIMAR_MAX_LAYERS)
    {
      t.layer0 = n_layers++; /* تُبثّ اصطناعية في موضعها آخر القائمة */
      have_layer0 = 2;
    }

  c.w.force = 1;
  /* الترويسة: MIM2 u16 ver u16 flags u32 warnings u32 mask i32 insunits
   * u32 nLayers u32 nBlocks u32 nSkipped(تُرقّع) */
  w_bytes (&c.w, "MIM2", 4);
  w_u16 (&c.w, 2);
  w_u16 (&c.w, 0);
  hdr_warn_off = c.w.len;
  w_u32 (&c.w, 0);
  w_u32 (&c.w, (uint32_t)warn_mask);
  w_i32 (&c.w, (int32_t)dwg.header_vars.INSUNITS);
  w_u32 (&c.w, n_layers);
  w_u32 (&c.w, t.n_blocks);
  hdr_skip_off = c.w.len;
  w_u32 (&c.w, 0);

  /* الطبقات بترتيب الفهرس */
  {
    uint32_t emitted_layers = 0;
    for (i = 0; i < dwg.num_objects; i++)
      {
        Dwg_Object *obj = &dwg.object[i];
        Dwg_Object_LAYER *lay;
        uint32_t idx;
        int aci;
        if (obj->fixedtype != DWG_TYPE_LAYER || !obj->tio.object
            || !(lay = obj->tio.object->tio.LAYER)
            || !ptr_map_get (&t.layer_idx, obj, &idx))
          continue;
        /* الفهارس عُيّنت بترتيب المسح نفسه فالبث متسلسل */
        w_text (&c, lay->name ? lay->name : "0");
        w_u8 (&c.w, (!lay->off && !lay->frozen) ? 1 : 0);
        aci = lay->color.index;
        if (aci < 0) aci = -aci;
        if (aci < 1 || aci > 255) aci = 7;
        w_i16 (&c.w, aci);
        /* v2: لون حقيقي/نوع خط/سماكة/أعلام */
        w_u32 (&c.w, lay->color.method == DWG_COLOR_METHOD_TRUECOLOR
                     ? (lay->color.rgb & 0xffffffu) : 0);
        { Dwg_Object *lt = lay->ltype
              ? dwg_ref_object_silent (&dwg, lay->ltype) : NULL;
          w_text (&c, lt && lt->tio.object && lt->tio.object->tio.LTYPE &&
                  lt->tio.object->tio.LTYPE->name
                  ? lt->tio.object->tio.LTYPE->name : "Continuous"); }
        w_i16 (&c.w, lay->linewt);
        w_u8 (&c.w, (lay->locked ? 1 : 0) | (lay->frozen ? 2 : 0) |
                    (lay->off ? 4 : 0));
        emitted_layers++;
      }
    if (have_layer0 == 2)
      {
        w_text (&c, "0");
        w_u8 (&c.w, 1);
        w_i16 (&c.w, 7);
        w_u32 (&c.w, 0); /* rgb */
        w_text (&c, "Continuous");
        w_i16 (&c.w, -3); /* lineweight default */
        w_u8 (&c.w, 0); /* flags */
        emitted_layers++;
      }
    (void)emitted_layers;
  }

  /* فضاء النموذج ثم الورق قبل تعريفات الكتل (أولوية عند الاقتطاع) */
  count_off = c.w.len;
  w_u32 (&c.w, 0);
  c.w.force = 0;
  diag_stage (diag_path, "emit");
  w_patch_u32 (&c.w, count_off, emit_list_at (&c, &t, mspace, count_off));
  c.w.force = 1;
  count_off = c.w.len;
  w_u32 (&c.w, 0);
  c.w.force = 0;
  w_patch_u32 (&c.w, count_off,
               pspace ? emit_list_at (&c, &t, pspace, count_off) : 0);
  diag_stage (diag_path, "blocks");

  /* تعريفات الكتل */
  for (i = 0; i < t.n_blocks; i++)
    {
      Dwg_Object *obj = t.blocks[i];
      Dwg_Object_BLOCK_HEADER *hdr = obj->tio.object->tio.BLOCK_HEADER;
      int xref_empty = hdr->blkisxref && hdr->num_owned == 0;
      c.w.force = 1;
      w_text (&c, hdr->name ? hdr->name : "");
      w_f64 (&c.w, fin (hdr->base_pt.x) ? hdr->base_pt.x : 0.0);
      w_f64 (&c.w, fin (hdr->base_pt.y) ? hdr->base_pt.y : 0.0);
      w_u8 (&c.w, xref_empty ? 1 : 0);
      count_off = c.w.len;
      w_u32 (&c.w, 0);
      c.w.force = 0;
      w_patch_u32 (&c.w, count_off,
                   c.stop ? 0 : emit_list_at (&c, &t, obj, count_off));
      if (c.w.oom)
        break;
    }

  /* سجل الفقدان في الاحتياطي */
  c.w.force = 1;
  c.w.limit = c.max_model;
  w_patch_u32 (&c.w, hdr_skip_off, (uint32_t)c.n_skips);
  for (i = 0; i < c.n_skips; i++)
    {
      w_text (&c, c.skips[i].name);
      w_u32 (&c.w, c.skips[i].count);
    }

  {
    int logged = atomic_load (&mimar_warn_count);
    int bits = 0, m = warn_mask;
    while (m) { bits += m & 1; m >>= 1; }
    if (logged < bits)
      logged = bits;
    if (now_s () - t0 > MIMAR_MAX_SECONDS)
      logged++; /* بطء مُعلن، لا رمي للنموذج */
    w_patch_u32 (&c.w, hdr_warn_off, (uint32_t)logged);
  }

  diag_stage (diag_path, "free");
  dwg_free (&dwg);
  ptr_map_free (&t.layer_idx);
  ptr_map_free (&t.block_idx);
  free (t.blocks);
  free (c.skips);
  if (c.w.oom || fflush (c.w.fp) != 0)
    FAIL ("DWG_MODEL_FILE:stage=write");
  if (out_len) *out_len = c.w.len;
  fclose (c.w.fp); c.w.fp = NULL;
  return 1;

fail:
  ptr_map_free (&t.layer_idx);
  ptr_map_free (&t.block_idx);
  free (t.blocks);
  free (c.skips);
  if (c.w.fp) fclose (c.w.fp);
  return 0;
#undef FAIL
}

int
mimar_dwg_file_to_model_file (const char *path, const char *out_path,
                              size_t max_model, uint32_t max_emitted,
                              uint32_t max_points, size_t *out_len,
                              char *errbuf, size_t errcap)
{
  return mimar_dwg_file_to_model_file_diag (path, out_path, max_model,
      max_emitted, max_points, out_len, errbuf, errcap, NULL);
}
static void
throw_msg (JNIEnv *env, const char *msg)
{
  jclass cls = (*env)->FindClass (env, "java/lang/IllegalArgumentException");
  if (cls)
    (*env)->ThrowNew (env, cls, msg);
}

/* package com.owl.mimar; object DwgNative {
 * external fun dwgToModelFile(inPath,outPath,maxModel,maxEmitted,maxPoints): Long } */
JNIEXPORT jlong JNICALL
Java_com_owl_mimar_DwgNative_dwgToModelFile (JNIEnv *env, jobject thiz,
    jstring in_path, jstring out_path, jlong max_model,
    jint max_emitted, jint max_points)
{
  const char *path, *out; char err[256]; size_t model_len = 0; int ok;
  (void)thiz;
  if (!in_path || !out_path) { throw_msg (env, "DWG_EMPTY:stage=path"); return -1; }
  path = (*env)->GetStringUTFChars (env, in_path, NULL);
  out = (*env)->GetStringUTFChars (env, out_path, NULL);
  if (!path || !out) {
    if (path) (*env)->ReleaseStringUTFChars (env, in_path, path);
    if (out) (*env)->ReleaseStringUTFChars (env, out_path, out);
    throw_msg (env, "DWG_BYTES:stage=path"); return -1;
  }
  err[0] = '\0';
  ok = mimar_dwg_file_to_model_file_diag (path, out,
      max_model > 0 ? (size_t)max_model : 0,
      max_emitted > 0 ? (uint32_t)max_emitted : 0,
      max_points > 0 ? (uint32_t)max_points : 0,
      &model_len, err, sizeof (err), NULL);
  (*env)->ReleaseStringUTFChars (env, in_path, path);
  (*env)->ReleaseStringUTFChars (env, out_path, out);
  if (!ok) { throw_msg (env, err[0] ? err : "DWG_FAILED:stage=unknown"); return -1; }
  return (jlong)model_len;
}
/* سقف ذاكرة افتراضية لعملية :dwg وحدها؛ فشل malloc معزول عن التطبيق. */
JNIEXPORT jboolean JNICALL
Java_com_owl_mimar_DwgNative_setMemoryCapMb (JNIEnv *env, jobject thiz, jint mb)
{
  struct rlimit rl; (void)env; (void)thiz;
  if (mb < 256) mb = 256;
  rl.rlim_cur = rl.rlim_max = (rlim_t)mb * 1024ull * 1024ull;
  return setrlimit (RLIMIT_AS, &rl) == 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_owl_mimar_DwgNative_dwgToModelFileDiag (JNIEnv *env, jobject thiz,
    jstring in_path, jstring out_path, jlong max_model,
    jint max_emitted, jint max_points, jstring diag_path)
{
  const char *path, *out, *diag; char err[256]; size_t model_len = 0; int ok;
  (void)thiz;
  if (!in_path || !out_path) { throw_msg (env, "DWG_EMPTY:stage=path"); return -1; }
  path = (*env)->GetStringUTFChars (env, in_path, NULL);
  out = (*env)->GetStringUTFChars (env, out_path, NULL);
  diag = diag_path ? (*env)->GetStringUTFChars (env, diag_path, NULL) : NULL;
  if (!path || !out) {
    if (path) (*env)->ReleaseStringUTFChars (env, in_path, path);
    if (out) (*env)->ReleaseStringUTFChars (env, out_path, out);
    if (diag) (*env)->ReleaseStringUTFChars (env, diag_path, diag);
    throw_msg (env, "DWG_BYTES:stage=path"); return -1;
  }
  err[0] = '\0';
  ok = mimar_dwg_file_to_model_file_diag (path, out,
      max_model > 0 ? (size_t)max_model : 0,
      max_emitted > 0 ? (uint32_t)max_emitted : 0,
      max_points > 0 ? (uint32_t)max_points : 0,
      &model_len, err, sizeof (err), diag);
  (*env)->ReleaseStringUTFChars (env, in_path, path);
  (*env)->ReleaseStringUTFChars (env, out_path, out);
  if (diag) (*env)->ReleaseStringUTFChars (env, diag_path, diag);
  if (!ok) { throw_msg (env, err[0] ? err : "DWG_FAILED:stage=unknown"); return -1; }
  return (jlong)model_len;
}
