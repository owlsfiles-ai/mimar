#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""عيّنة مِعمار الأصلية: مركز حيّ ثقافي (مخطط أرضي + واجهة + مقطع).

مخطط من تصميم مشروع مِعمار نفسه بأبعاد وترتيب خاصين به، لم يُنسخ من أي
مخطط أو عيّنة تطبيق آخر. الوحدة متر. يولّد:
  samples/mimar-sample.dxf            (نسخة المشروع)
  android/app/src/main/assets/mimar-sample.dxf  (المضمّنة في التطبيق)
  samples/mimar-sample.manifest.json  (توقعات للاختبارات)
الطبقات دلالية (A-WALLS/A-DOORS/A-WINDOWS/A-ROOF/S-COLUMNS...) ليعمل
القياس وإخفاء الطبقات والبثق الثلاثي على العيّنة مباشرة.
"""
import json, pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
L = []  # أزواج رمز/قيمة
def p(c, v): L.extend([str(c), str(v)])
def ent(t, layer, color=None):
    p(0, t); p(8, layer)
    if color is not None: p(62, color)
def line(layer, x1, y1, x2, y2, color=None):
    ent("LINE", layer, color); p(10, x1); p(20, y1); p(11, x2); p(21, y2)
def rect(layer, x1, y1, x2, y2, color=None):
    ent("LWPOLYLINE", layer, color); p(90, 4); p(70, 1)
    for x, y in [(x1, y1), (x2, y1), (x2, y2), (x1, y2)]: p(10, x); p(20, y)
def circle(layer, x, y, r, color=None):
    ent("CIRCLE", layer, color); p(10, x); p(20, y); p(40, r)
def arc(layer, x, y, r, a0, a1):
    ent("ARC", layer); p(10, x); p(20, y); p(40, r); p(50, a0); p(51, a1)
def text(layer, x, y, h, s, rot=0):
    ent("TEXT", layer); p(10, x); p(20, y); p(40, h); p(1, s)
    if rot: p(50, rot)
def mtext(layer, x, y, h, s):
    ent("MTEXT", layer); p(10, x); p(20, y); p(40, h); p(71, 1); p(1, s)
def insert(layer, name, x, y, rot=0, sx=1.0, sy=1.0):
    ent("INSERT", layer); p(2, name); p(10, x); p(20, y)
    if sx != 1.0: p(41, sx)
    if sy != 1.0: p(42, sy)
    if rot: p(50, rot)
def hatch(layer, pts, name="SOLID", solid=1, angle=45, scale=0.35):
    ent("HATCH", layer); p(2, name); p(70, solid); p(91, 1)
    p(92, 3); p(93, len(pts))
    for x, y in pts: p(10, x); p(20, y)
    if not solid: p(52, angle); p(41, scale)
    p(75, 0); p(98, 0)

# ---------- جدران بفتحات ----------
def _segments(a, b, openings):
    """قطع [a,b] بعد طرح الفتحات (مرتبة)."""
    segs, cur = [], a
    for o1, o2 in sorted(openings):
        if o1 > cur: segs.append((cur, o1))
        cur = max(cur, o2)
    if cur < b: segs.append((cur, b))
    return segs

def wall_h(y, x1, x2, t, openings=()):
    """جدار أفقي مركزه y وسماكته t، فتحات بقيم x مطلقة."""
    for s, e in _segments(x1, x2, openings):
        line("A-WALLS", s, y - t/2, e, y - t/2)
        line("A-WALLS", s, y + t/2, e, y + t/2)
    for o1, o2 in openings:  # أطراف الفتحة (جوانب)
        line("A-WALLS", o1, y - t/2, o1, y + t/2)
        line("A-WALLS", o2, y - t/2, o2, y + t/2)

def wall_v(x, y1, y2, t, openings=()):
    for s, e in _segments(y1, y2, openings):
        line("A-WALLS", x - t/2, s, x - t/2, e)
        line("A-WALLS", x + t/2, s, x + t/2, e)
    for o1, o2 in openings:
        line("A-WALLS", x - t/2, o1, x + t/2, o1)
        line("A-WALLS", x - t/2, o2, x + t/2, o2)

def window_h(y, x1, x2, t=0.30):
    for dy in (-t/2 + 0.05, 0.0, t/2 - 0.05):
        line("A-WINDOWS", x1, y + dy, x2, y + dy)
def window_v(x, y1, y2, t=0.30):
    for dx in (-t/2 + 0.05, 0.0, t/2 - 0.05):
        line("A-WINDOWS", x + dx, y1, x + dx, y2)

def dim_h(x1, x2, y, label):
    line("A-DIMS", x1, y - 0.18, x1, y + 0.18); line("A-DIMS", x2, y - 0.18, x2, y + 0.18)
    line("A-DIMS", x1, y, x2, y)
    for x, s in [(x1, 1), (x2, -1)]:  # علامتا قطع مائلتان
        line("A-DIMS", x - 0.12*s, y - 0.12, x + 0.12*s, y + 0.12)
    text("A-DIMS", (x1 + x2)/2 - 0.55, y + 0.16, 0.34, label)
def dim_v(y1, y2, x, label):
    line("A-DIMS", x - 0.18, y1, x + 0.18, y1); line("A-DIMS", x - 0.18, y2, x + 0.18, y2)
    line("A-DIMS", x, y1, x, y2)
    for y, s in [(y1, 1), (y2, -1)]:
        line("A-DIMS", x - 0.12, y - 0.12*s, x + 0.12, y + 0.12*s)
    text("A-DIMS", x - 0.5, (y1 + y2)/2 - 0.55, 0.34, label, rot=90)

LAYERS = [  # (الاسم، لون ACI)
    ("0", 7), ("A-WALLS", 7), ("A-DOORS", 30), ("A-WINDOWS", 5),
    ("A-DIMS", 2), ("A-TEXT", 7), ("A-AXES", 1), ("A-FURNITURE", 8),
    ("A-STAIRS", 6), ("A-ROOF", 1), ("A-FLOOR", 9), ("A-SITE", 3),
    ("A-LANDSCAPE", 3), ("A-SECTION", 7), ("A-ELEVATION", 7),
    ("A-TITLE", 2), ("S-COLUMNS", 7), ("S-SLAB", 8), ("S-FOUNDATION", 8),
]

p(0, "SECTION"); p(2, "HEADER")
p(9, "$ACADVER"); p(1, "AC1015")
p(9, "$INSUNITS"); p(70, 6)       # متر
p(9, "$MEASUREMENT"); p(70, 1)    # متري
p(0, "ENDSEC")
p(0, "SECTION"); p(2, "TABLES")
p(0, "TABLE"); p(2, "LTYPE"); p(70, 2)
for name, desc in [("Continuous", "Solid line"), ("DASHED", "Dashed")]:
    p(0, "LTYPE"); p(2, name); p(70, 0); p(3, desc); p(72, 65); p(73, 0); p(40, 0)
p(0, "ENDTAB")
p(0, "TABLE"); p(2, "LAYER"); p(70, len(LAYERS))
for name, color in LAYERS:
    p(0, "LAYER"); p(2, name); p(70, 0); p(62, color); p(6, "Continuous")
p(0, "ENDTAB")
p(0, "TABLE"); p(2, "STYLE"); p(70, 1)
p(0, "STYLE"); p(2, "Standard"); p(70, 0); p(40, 0); p(41, 1); p(50, 0)
p(71, 0); p(42, 0.3); p(3, "txt"); p(4, "")
p(0, "ENDTAB"); p(0, "ENDSEC")

# ---------- الكتل ----------
p(0, "SECTION"); p(2, "BLOCKS")
def block(name, draw):
    p(0, "BLOCK"); p(8, "0"); p(2, name); p(70, 0); p(10, 0); p(20, 0); p(3, name); p(1, "")
    draw()
    p(0, "ENDBLK"); p(8, "0")
def door_l():  # ضلفة 0.9 على +x، فتح عكس عقارب الساعة
    line("0", 0, 0, 0.9, 0); arc("0", 0, 0, 0.9, 0, 90); circle("0", 0.78, 0.07, 0.035)
def door_r():  # ضلفة 0.9 على +x، فتح مع عقارب الساعة
    line("0", 0, 0, 0.9, 0); arc("0", 0, 0, 0.9, -90, 0); circle("0", 0.78, -0.07, 0.035)
def column():
    rect("0", -0.2, -0.2, 0.2, 0.2)
    line("0", -0.2, -0.2, 0.2, 0.2); line("0", -0.2, 0.2, 0.2, -0.2)
def tree():
    circle("0", 0, 0, 1.1); circle("0", 0, 0, 0.18)
    line("0", -1.1, 0, 1.1, 0); line("0", 0, -1.1, 0, 1.1)
def desk():  # طاولة دراسة وكرسي
    rect("0", -0.6, -0.3, 0.6, 0.3); rect("0", -0.22, -0.85, 0.22, -0.45)
for name, fn in [("DOOR-L", door_l), ("DOOR-R", door_r), ("COLUMN", column),
                 ("TREE", tree), ("DESK", desk)]:
    block(name, fn)
p(0, "ENDSEC")
p(0, "SECTION"); p(2, "ENTITIES")

# ---------- الموقع ----------
rect("A-SITE", -5.0, -5.0, 31.4, 18.2)
hatch("A-SITE", [(12.3, -5.0), (14.1, -5.0), (14.1, 0.0), (12.3, 0.0)],
      "ANSI31", solid=0, angle=45, scale=0.3)          # ممر المدخل
for i in range(6):                                     # مواقف جنوب شرق
    x = 19.0 + i * 2.4
    line("A-SITE", x, -4.7, x, -3.1)
line("A-SITE", 19.0, -4.7, 31.0, -4.7)
text("A-SITE", 23.2, -4.15, 0.4, "مواقف  Parking")
for x, y in [(-3.2, 15.8), (4.0, 16.2), (22.0, 16.2), (-3.6, 10.5), (29.6, 10.0), (29.6, 3.4)]:
    insert("A-LANDSCAPE", "TREE", x, y)
circle("A-TITLE", 29.6, 16.4, 0.85)                    # سهم الشمال
line("A-TITLE", 29.6, 15.75, 29.6, 17.05)
line("A-TITLE", 29.35, 16.75, 29.6, 17.05); line("A-TITLE", 29.85, 16.75, 29.6, 17.05)
text("A-TITLE", 29.42, 17.35, 0.5, "N")

# ---------- الأساسات والبلاطة والسقف (للبثق الثلاثي) ----------
rect("S-FOUNDATION", -1.0, -1.0, 27.4, 14.2)
rect("S-SLAB", -0.6, -0.6, 27.0, 13.8)
rect("A-ROOF", -0.45, -0.45, 26.85, 13.65)
rect("A-ROOF", 0.15, 0.15, 26.25, 13.05)               # حافة السترة الداخلية

# ---------- الجدران الخارجية (سماكة 0.30) ----------
W, D = 26.4, 13.2
south_win = [(1.3, 3.1), (5.7, 7.5), (9.7, 11.5), (14.9, 16.7), (18.5, 20.3), (23.4, 24.3)]
north_win = [(1.3, 3.1), (5.7, 7.5), (10.2, 12.0), (14.4, 16.2), (18.9, 20.7), (23.7, 25.5)]
west_win = [(2.4, 4.2), (9.0, 10.8)]
east_win = [(1.2, 2.1), (9.0, 10.8)]
wall_h(0.15, 0.15, W - 0.15, 0.30, south_win + [(12.3, 14.1)])   # جنوب + مدخل
wall_h(D - 0.15, 0.15, W - 0.15, 0.30, north_win)               # شمال
wall_v(0.15, 0.15, D - 0.15, 0.30, west_win)                     # غرب
wall_v(W - 0.15, 0.15, D - 0.15, 0.30, east_win)                # شرق
for a, b in south_win: window_h(0.15, a, b)
for a, b in north_win: window_h(D - 0.15, a, b)
for a, b in west_win: window_v(0.15, a, b)
for a, b in east_win: window_v(W - 0.15, a, b)

# ---------- الجدران الداخلية (سماكة 0.15) ----------
wall_v(8.8, 0.3, D - 0.3, 0.15, [(2.0, 2.9), (10.0, 10.9)])      # مكتبة/درس١ | بهو/قاعة
wall_v(17.6, 0.3, D - 0.3, 0.15, [(2.0, 2.9), (10.0, 10.9)])     # بهو/قاعة | إدارة/درس٢
wall_h(6.6, 0.3, W - 0.3, 0.15, [(12.3, 14.1)])                  # جنوب | شمال + باب القاعة
wall_v(22.0, 0.3, 6.6, 0.15, [(1.5, 2.4), (4.8, 5.7)])          # إدارة | مرافق
wall_h(3.3, 22.0, W - 0.3, 0.15, [])                             # مرافق رجال | نساء

# ---------- الأبواب ----------
insert("A-DOORS", "DOOR-L", 12.3, 0.15, rot=90)                   # مدخل رئيسي مزدوج
insert("A-DOORS", "DOOR-R", 14.1, 0.15, rot=90)
insert("A-DOORS", "DOOR-L", 12.3, 6.6, rot=90)                   # باب القاعة مزدوج
insert("A-DOORS", "DOOR-R", 14.1, 6.6, rot=90)
insert("A-DOORS", "DOOR-L", 8.8, 2.0, rot=180)                   # مكتبة
insert("A-DOORS", "DOOR-L", 8.8, 10.0, rot=180)                  # قاعة درس ١
insert("A-DOORS", "DOOR-L", 17.6, 2.9, rot=0)                    # إدارة
insert("A-DOORS", "DOOR-L", 17.6, 10.9, rot=0)                   # قاعة درس ٢
insert("A-DOORS", "DOOR-L", 22.0, 1.5, rot=0)                    # مرافق رجال
insert("A-DOORS", "DOOR-L", 22.0, 4.8, rot=0)                    # مرافق نساء

# ---------- الأعمدة على شبكة المحاور ----------
for x in (0.15, 8.8, 17.6, W - 0.15):
    for y in (0.15, 6.6, D - 0.15):
        insert("S-COLUMNS", "COLUMN", x, y)

# ---------- المحاور ----------
for i, x in enumerate((0.15, 8.8, 17.6, W - 0.15)):
    line("A-AXES", x, -1.1, x, D + 1.1)
    circle("A-AXES", x, D + 1.55, 0.45)
    text("A-AXES", x - 0.14, D + 1.38, 0.42, str(i + 1))
for j, y in enumerate((0.15, 6.6, D - 0.15)):
    line("A-AXES", -1.1, y, W + 1.1, y)
    circle("A-AXES", -1.55, y, 0.45)
    text("A-AXES", -1.69, y - 0.17, 0.42, "ABC"[j])

# ---------- أرضيات مميزة ----------
hatch("A-FLOOR", [(8.95, 0.3), (17.45, 0.3), (17.45, 6.45), (8.95, 6.45)],
      "ANSI31", solid=0, angle=45, scale=0.45)                   # بلاط البهو
hatch("A-FLOOR", [(22.15, 0.3), (26.1, 0.3), (26.1, 6.45), (22.15, 6.45)],
      "SOLID", solid=1)                                          # أرضية المرافق

# ---------- الأثاث ----------
for i in range(4):                                               # رفوف المكتبة
    y = 0.7 + i * 1.45
    rect("A-FURNITURE", 0.4, y, 0.85, y + 1.2)
for x, y in [(3.2, 2.0), (5.8, 2.0), (3.2, 4.6), (5.8, 4.6)]:    # طاولات مطالعة
    rect("A-FURNITURE", x, y, x + 1.8, y + 0.9)
    for dx in (0.25, 1.15):
        rect("A-FURNITURE", x + dx, y - 0.55, x + dx + 0.42, y - 0.13)
        rect("A-FURNITURE", x + dx, y + 1.03, x + dx + 0.42, y + 1.45)
for cx, cy in [(4.4, 9.9), (22.0, 9.9)]:                         # قاعتا الدرس
    line("A-FURNITURE", cx - 2.4, cy + 2.85, cx + 2.4, cy + 2.85)  # سبورة
    rect("A-FURNITURE", cx - 0.8, cy + 2.0, cx + 0.8, cy + 2.6)    # مكتب المعلم
    for r in range(2):
        for c in range(3):
            insert("A-FURNITURE", "DESK", cx - 2.6 + c * 2.6, cy + 0.9 - r * 1.9)
rect("A-FURNITURE", 10.2, 11.9, 16.2, 12.75)                     # منصة القاعة
for r in range(3):                                               # مقاعد القاعة
    for c in range(6):
        x = 10.0 + c * 1.25; y = 8.0 + r * 1.15
        rect("A-FURNITURE", x, y, x + 0.55, y + 0.55)
rect("A-FURNITURE", 18.6, 4.9, 20.6, 5.7)                        # مكتب الإدارة
rect("A-FURNITURE", 19.35, 4.05, 19.85, 4.55)
rect("A-FURNITURE", 21.35, 0.6, 21.75, 4.6)                      # خزانة ملفات
for yy in (0.85, 4.15):                                         # تجهيزات المرافق
    for i in range(3):
        x = 23.0 + i * 1.05
        circle("A-FURNITURE", x, yy, 0.26)
        rect("A-FURNITURE", x - 0.26, yy + (0.3 if yy < 3 else -0.75), x + 0.26,
             yy + (0.75 if yy < 3 else -0.3))

# ---------- الدرج في البهو ----------
for i in range(8):
    y = 4.35 + i * 0.27
    line("A-STAIRS", 15.35, y, 17.3, y)
line("A-STAIRS", 15.35, 4.35, 15.35, 6.45)
line("A-STAIRS", 17.3, 4.35, 17.3, 6.45)
line("A-STAIRS", 16.3, 4.5, 16.3, 6.2)
line("A-STAIRS", 16.05, 5.9, 16.3, 6.2); line("A-STAIRS", 16.55, 5.9, 16.3, 6.2)
text("A-STAIRS", 14.15, 5.15, 0.32, "درج")

# ---------- أسماء الغرف (عربي + إنجليزي + مساحة) ----------
rooms = [
    (1.15, 3.35, "المكتبة", "Library", "58.1 m²"),
    (1.0, 7.55, "قاعة درس ١", "Classroom 1", "58.1 m²"),
    (11.15, 3.05, "بهو المدخل", "Entrance Hall", "58.1 m²"),
    (9.6, 7.55, "القاعة متعددة الاستعمالات", "Multi-purpose Hall", "58.1 m²"),
    (18.55, 3.05, "الإدارة", "Office", "29.0 m²"),
    (23.55, 2.45, "مرافق رجال", "WC Men", ""),
    (23.55, 5.75, "مرافق نساء", "WC Women", ""),
    (18.6, 7.55, "قاعة درس ٢", "Classroom 2", "58.1 m²"),
]
for x, y, ar, en, area in rooms:
    text("A-TEXT", x, y, 0.55, ar)
    text("A-TEXT", x, y - 0.62, 0.36, en)
    if area: text("A-TEXT", x, y - 1.15, 0.3, area)

# ---------- الأبعاد ----------
dim_h(0.0, W, -1.35, "26.40")
dim_h(0.0, 8.8, -2.35, "8.80"); dim_h(8.8, 17.6, -2.35, "8.80"); dim_h(17.6, W, -2.35, "8.80")
dim_v(0.0, D, -2.75, "13.20")
dim_v(0.0, 6.6, -3.75, "6.60"); dim_v(6.6, D, -3.75, "6.60")
dim_h(12.3, 14.1, 1.35, "1.80")                                  # عرض المدخل

# ---------- الواجهة الجنوبية (أسفل المخطط) ----------
EY = -13.6                                                       # خط الأرض
text("A-ELEVATION", 0.0, EY + 4.35, 0.55, "الواجهة الجنوبية")
text("A-ELEVATION", 0.0, EY + 3.8, 0.36, "South Elevation")
line("A-ELEVATION", -1.2, EY, W + 1.2, EY)
hatch("A-ELEVATION", [(-1.2, EY - 0.35), (W + 1.2, EY - 0.35), (W + 1.2, EY), (-1.2, EY)],
      "ANSI31", solid=0, angle=-45, scale=0.3)
rect("A-ELEVATION", 0.0, EY, W, EY + 3.3)                        # جسم الواجهة
rect("A-ELEVATION", -0.45, EY + 3.3, W + 0.45, EY + 3.6)         # السترة
for a, b in south_win:
    sill = 1.5 if b - a < 1.2 else 0.9
    head = 2.1 if b - a < 1.2 else 2.4
    rect("A-ELEVATION", a, EY + sill, b, EY + head)
    line("A-ELEVATION", (a + b)/2, EY + sill, (a + b)/2, EY + head)
rect("A-ELEVATION", 12.3, EY, 14.1, EY + 2.4)                    # باب المدخل
line("A-ELEVATION", 13.2, EY, 13.2, EY + 2.4)
line("A-ELEVATION", 12.3, EY + 2.1, 14.1, EY + 2.1)
rect("A-ELEVATION", 10.7, EY + 2.65, 15.7, EY + 3.15)            # لافتة
text("A-ELEVATION", 11.15, EY + 2.78, 0.36, "مركز الحيّ الثقافي")
text("A-DIMS", W + 0.7, EY - 0.12, 0.32, "±0.00")
text("A-DIMS", W + 0.7, EY + 3.42, 0.32, "+3.60")

# ---------- المقطع أ-أ (يمين الواجهة، قطع شمال-جنوب عبر البهو والقاعة) ----------
SX, SY = 30.5, EY
text("A-SECTION", SX, SY + 4.35, 0.55, "المقطع أ-أ")
text("A-SECTION", SX, SY + 3.8, 0.36, "Section A-A")
line("A-SECTION", SX - 1.2, SY, SX + D + 1.2, SY)
hatch("A-SECTION", [(SX - 1.2, SY - 0.35), (SX + D + 1.2, SY - 0.35),
                    (SX + D + 1.2, SY), (SX - 1.2, SY)],
      "ANSI31", solid=0, angle=-45, scale=0.3)
rect("A-SECTION", SX - 0.6, SY - 0.2, SX + D + 0.6, SY)          # بلاطة
for wx in (SX, SX + 6.6, SX + D - 0.3):                          # جدران مقطوعة
    rect("A-SECTION", wx, SY, wx + 0.3, SY + 3.3)
    hatch("A-SECTION", [(wx, SY), (wx + 0.3, SY), (wx + 0.3, SY + 3.3), (wx, SY + 3.3)],
          "ANSI31", solid=0, angle=45, scale=0.18)
rect("A-SECTION", SX - 0.45, SY + 3.3, SX + D + 0.45, SY + 3.6)  # سقف وسترة
line("A-SECTION", SX + 0.3, SY + 2.4, SX + 6.6, SY + 2.4)        # عتب باب القاعة/المدخل
line("A-SECTION", SX + 6.9, SY + 2.4, SX + D - 0.3, SY + 2.4)
rect("A-SECTION", SX + D - 0.3, SY + 0.9, SX + D, SY + 2.4)      # نافذة شمالية
text("A-SECTION", SX + 2.2, SY + 1.5, 0.4, "بهو المدخل")
text("A-SECTION", SX + 8.6, SY + 1.5, 0.4, "القاعة")
text("A-DIMS", SX + D + 0.7, SY - 0.12, 0.32, "±0.00")
text("A-DIMS", SX + D + 0.7, SY + 3.12, 0.32, "+3.30")

# ---------- لوحة العنوان ----------
TX, TY = 30.5, -8.6
rect("A-TITLE", TX, TY, TX + 13.2, TY + 3.1)
line("A-TITLE", TX, TY + 2.05, TX + 13.2, TY + 2.05)
line("A-TITLE", TX, TY + 1.05, TX + 13.2, TY + 1.05)
line("A-TITLE", TX + 6.6, TY, TX + 6.6, TY + 1.05)
text("A-TITLE", TX + 0.4, TY + 2.45, 0.55, "مركز الحيّ الثقافي — مخطط أرضي")
text("A-TITLE", TX + 0.4, TY + 1.35, 0.36, "Neighbourhood Community Centre — Ground Floor")
text("A-TITLE", TX + 0.4, TY + 0.35, 0.34, "المقياس 1:100   الوحدة: متر")
text("A-TITLE", TX + 7.0, TY + 0.35, 0.34, "Scale 1:100   Unit: m")
mtext("A-TITLE", TX, TY - 1.15, 0.4,
      "عيّنة أصلية من مِعمار — جرّب القياس والطبقات والبثق الثلاثي")
mtext("A-TITLE", TX, TY - 1.95, 0.34,
      "Original Mi'mar sample — try measuring, layers and 3D extrusion")

p(0, "ENDSEC"); p(0, "EOF")

dxf = "\n".join(L) + "\n"
for out in [ROOT / "samples" / "mimar-sample.dxf",
            ROOT / "android/app/src/main/assets" / "mimar-sample.dxf"]:
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(dxf, encoding="utf-8")
    print(out, len(dxf.encode("utf-8")), "bytes")

# عدّ خام من قسم ENTITIES للبيان (التحقق الحقيقي بمحلّل التطبيق في الاختبارات)
ents = dxf.split("ENTITIES\n", 1)[1]
raw = ents.count("\n0\n")
manifest = {
    "name": "mimar-sample",
    "original": True,
    "description": "Neighbourhood Community Centre: ground plan, south elevation, section A-A",
    "unit": "m",
    "layers": [n for n, _ in LAYERS],
    "expect": {
        "entities_min": 500,
        "block_counts": {"DOOR-L": 8, "DOOR-R": 2, "COLUMN": 12, "TREE": 6, "DESK": 12},
        "texts_contain": ["المكتبة", "Library", "بهو المدخل", "Entrance Hall",
                          "مركز الحيّ الثقافي", "Section A-A", "26.40"],
        "semantic_layers": ["A-WALLS", "A-DOORS", "A-WINDOWS", "A-ROOF",
                            "S-COLUMNS", "S-SLAB", "S-FOUNDATION", "A-STAIRS"],
    },
    "raw_entity_records": raw,
}
(ROOT / "samples" / "mimar-sample.manifest.json").write_text(
    json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print("manifest written, raw entity records:", raw)
