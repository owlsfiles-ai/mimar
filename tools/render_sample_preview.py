#!/usr/bin/env python3
"""معاينة عيّنة مِعمار الأصلية بصورة PNG — بعربية سليمة التشكيل والاتجاه.

العيب الذي يصلحه: المعاينة السابقة رُسمت بأداة بلا bidi فظهرت العربية
معكوسة الحروف («ةبتكملا») رغم سلامة ترتيبها المنطقي داخل DXF. هنا
يُشكَّل النص ويُرتَّب بصريًا بـ libraqm عبر Pillow
(direction='rtl', language='ar')، كما يفعل عارض التطبيق والمتصفح.

الاستعمال:  python3 tools/render_sample_preview.py [dxf] [png]
الافتراضي: samples/mimar-sample.dxf -> preview/preview-0.9.0-sample.png
يتطلب Pillow مبنية بدعم raqm (features.check('raqm')) وخطًا عربيًا
(Noto Sans Arabic أو DejaVu Sans).
"""
import math
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont, features

ROOT = Path(__file__).resolve().parent.parent
DXF = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "samples/mimar-sample.dxf"
PNG = Path(sys.argv[2]) if len(sys.argv) > 2 else ROOT / "preview/preview-0.9.0-sample.png"

if not features.check("raqm"):
    sys.exit("✗ Pillow بلا دعم libraqm — العربية ستظهر معكوسة؛ ثبّت Pillow مع raqm")

# DejaVu أولًا: يغطي العربية واللاتينية معًا (Noto Sans Arabic وحده
# يرسم اللاتينية مربعات). التشكيل والاتجاه على raqm في الحالتين.
FONT_CANDIDATES = [
    "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
    "/usr/share/fonts/truetype/noto/NotoSansArabic-Regular.ttf",
]
FONT_PATH = next((f for f in FONT_CANDIDATES if Path(f).exists()), None)
if not FONT_PATH:
    sys.exit("✗ لا خط عربي (Noto Sans Arabic / DejaVu Sans)")


def parse_entities(path):
    lines = path.read_text(encoding="utf-8").splitlines()
    pairs = [(lines[i].strip(), lines[i + 1].strip())
             for i in range(0, len(lines) - 1, 2)]
    blocks, entities, section, cur_block, cur = {}, [], None, None, None
    for code, val in pairs:
        if code == "0":
            if cur is not None:
                (cur_block if cur_block is not None else entities).append(cur)
            cur = [(code, val)]
            if val == "SECTION":
                section = "?"
            elif val == "ENDSEC":
                section, cur_block = None, None
            continue
        if cur is None:
            continue
        cur.append((code, val))
        if cur[0][1] == "SECTION" and code == "2":
            section = val
        if section == "BLOCKS" and cur[0][1] == "BLOCK" and code == "2":
            cur_block = []
            blocks[val] = cur_block
        if cur[0][1] == "ENDBLK":
            cur_block = None
    return blocks, [e for e in entities if e[0][1] not in
                    ("SECTION", "ENDSEC", "EOF", "TABLE", "ENDTAB", "LAYER",
                     "LTYPE", "STYLE", "BLOCK", "ENDBLK")]


def fields(ent):
    d = {}
    for k, v in ent[1:]:
        d.setdefault(k, []).append(v)
    return d


def f(d, code, default=0.0):
    return float(d[code][0]) if code in d else default


# تجميع بدائيات: خطوط متعددة النقاط ونصوص، مع توسّع INSERT (تدوير/قياس)
segments, texts = [], []  # segments: [(x,y)...]  texts: (x,y,h,rot,string)


def add_entity(ent, ox=0.0, oy=0.0, rot=0.0, sx=1.0, sy=1.0, blocks=None):
    t, d = ent[0][1], fields(ent)
    ca, sa = math.cos(math.radians(rot)), math.sin(math.radians(rot))

    def T(x, y):
        x, y = x * sx, y * sy
        return (ox + x * ca - y * sa, oy + x * sa + y * ca)

    if t == "LINE":
        segments.append([T(f(d, "10"), f(d, "20")), T(f(d, "11"), f(d, "21"))])
    elif t == "LWPOLYLINE":
        pts, bulges = [], []
        xs = [float(v) for v in d.get("10", [])]
        ys = [float(v) for v in d.get("20", [])]
        # الانتفاخ 42 يلي نقطة بدايته في ترتيب الأزواج؛ نعيد قراءته بالترتيب
        raw, cur_pt = [], None
        for k, v in ent[1:]:
            if k == "10":
                cur_pt = [float(v), 0.0, 0.0]
                raw.append(cur_pt)
            elif k == "20" and cur_pt is not None:
                cur_pt[1] = float(v)
            elif k == "42" and cur_pt is not None:
                cur_pt[2] = float(v)
        closed = int(float(d.get("70", ["0"])[0])) & 1
        n = len(raw)
        for i in range(n - 1 + (1 if closed and n > 2 else 0)):
            x1, y1, b = raw[i % n]
            x2, y2, _ = raw[(i + 1) % n]
            if abs(b) < 1e-9:
                segments.append([T(x1, y1), T(x2, y2)])
            else:  # قوس من الانتفاخ: عيّنات على القوس
                chord = math.hypot(x2 - x1, y2 - y1)
                if chord < 1e-9:
                    continue
                sag = abs(b) * chord / 2
                r = (chord ** 2 / 4 + sag ** 2) / (2 * sag)
                mx, my = (x1 + x2) / 2, (y1 + y2) / 2
                ux, uy = (x2 - x1) / chord, (y2 - y1) / chord
                side = 1 if b > 0 else -1
                cx = mx - side * uy * (r - sag)
                cy = my + side * ux * (r - sag)
                a1 = math.atan2(y1 - cy, x1 - cx)
                a2 = math.atan2(y2 - cy, x2 - cx)
                sweep = (a2 - a1) % (2 * math.pi) if b > 0 else -((a1 - a2) % (2 * math.pi))
                pts = []
                for j in range(17):
                    a = a1 + sweep * j / 16
                    pts.append(T(cx + r * math.cos(a), cy + r * math.sin(a)))
                segments.append(pts)
    elif t == "CIRCLE":
        cx, cy, r = f(d, "10"), f(d, "20"), f(d, "40")
        segments.append([T(cx + r * math.cos(a), cy + r * math.sin(a))
                         for a in [i * math.pi / 36 for i in range(73)]])
    elif t == "ARC":
        cx, cy, r = f(d, "10"), f(d, "20"), f(d, "40")
        a1, a2 = math.radians(f(d, "50")), math.radians(f(d, "51"))
        if a2 < a1:
            a2 += 2 * math.pi
        segments.append([T(cx + r * math.cos(a1 + (a2 - a1) * i / 32),
                           cy + r * math.sin(a1 + (a2 - a1) * i / 32))
                         for i in range(33)])
    elif t in ("TEXT", "MTEXT"):
        s = d.get("1", [""])[0]
        if s:
            x, y = T(f(d, "10"), f(d, "20"))
            texts.append((x, y, f(d, "40", 0.35) * abs(sy),
                          rot + f(d, "50"), s))
    elif t == "HATCH":
        xs = [float(v) for v in d.get("10", [])]
        ys = [float(v) for v in d.get("20", [])]
        pts = [T(x, y) for x, y in zip(xs, ys)]
        if len(pts) >= 3:
            segments.append(pts + [pts[0]])
            hatch_fills.append(pts)
    elif t == "INSERT" and blocks is not None:
        name = d.get("2", [""])[0]
        ix, iy = T(f(d, "10"), f(d, "20"))
        for sub in blocks.get(name, []):
            if sub[0][1] in ("BLOCK", "ENDBLK"):
                continue
            add_entity(sub, ix, iy, rot + f(d, "50"),
                       sx * f(d, "41", 1.0), sy * f(d, "42", 1.0), blocks)


hatch_fills = []
blocks, entities = parse_entities(DXF)
for e in entities:
    add_entity(e, blocks=blocks)

all_pts = [p for seg in segments for p in seg] + [(x, y) for x, y, *_ in texts]
minx = min(p[0] for p in all_pts); maxx = max(p[0] for p in all_pts)
miny = min(p[1] for p in all_pts); maxy = max(p[1] for p in all_pts)
# هامش بوحدات الرسم حتى لا تُقصّ نصوص الحواف (المناسيب ±0.00 مثلًا)
minx -= 1.2; maxx += 2.2; miny -= 0.8; maxy += 0.8
W = 1800
pad = 40
scale = (W - 2 * pad) / (maxx - minx)
H = int((maxy - miny) * scale + 2 * pad)


def P(x, y):
    return (pad + (x - minx) * scale, pad + (maxy - y) * scale)


img = Image.new("RGB", (W, H), "white")
dr = ImageDraw.Draw(img)
for pts in hatch_fills:
    dr.polygon([P(x, y) for x, y in pts], fill=(225, 225, 225))
for seg in segments:
    if len(seg) >= 2:
        dr.line([P(x, y) for x, y in seg], fill=(30, 30, 30), width=1)

font_cache = {}


def font(px):
    px = max(8, int(round(px)))
    if px not in font_cache:
        font_cache[px] = ImageFont.truetype(FONT_PATH, px)
    return font_cache[px]


for x, y, h, rot, s in texts:
    px, py = P(x, y)
    fnt = font(h * scale * 1.15)
    arabic = any("\u0600" <= c <= "\u06ff" for c in s)
    kwargs = dict(font=fnt, fill=(20, 20, 20))
    if arabic:
        kwargs.update(direction="rtl", language="ar")
    if abs(rot % 360) < 1e-6:
        # anchor='ls': نقطة إدخال DXF أسفل يسار النص (خط الأساس)،
        # والتشكيل والاتجاه البصري على raqm — العربية تُقرأ يمينًا
        # لليسار داخل صندوقها.
        dr.text((px, py), s, anchor="ls", **kwargs)
    else:
        tw = dr.textlength(s, **{k: v for k, v in kwargs.items() if k != "fill"})
        layer = Image.new("RGBA", (int(tw) + 8, fnt.size * 2), (0, 0, 0, 0))
        ImageDraw.Draw(layer).text((4, fnt.size + 2), s, anchor="ls", **kwargs)
        layer = layer.rotate(rot, expand=True, resample=Image.BICUBIC)
        img.paste(layer, (int(px) - 4, int(py) - layer.height + fnt.size), layer)

PNG.parent.mkdir(parents=True, exist_ok=True)
img.save(PNG)
print(f"✓ {PNG}  {W}x{H}  بدائيات={len(segments)} نصوص={len(texts)} "
      f"حدود=({minx:.2f},{miny:.2f})..({maxx:.2f},{maxy:.2f})")
