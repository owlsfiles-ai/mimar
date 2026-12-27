#!/usr/bin/env python3
"""Generate a large synthetic DXF city plan for Mi'mar Desktop perf tests.
GPL-3.0-or-later. Usage: gen_large.py [out.dxf] [grid]  (grid default 64)"""
import sys

out_path = sys.argv[1] if len(sys.argv) > 1 else "large-city.dxf"
G = int(sys.argv[2]) if len(sys.argv) > 2 else 64
LAYERS = [("STREETS", 8), ("BUILDINGS", 7), ("WALLS", 2), ("TREES", 3),
          ("DIMS", 1), ("TEXT", 6), ("GRID", 9), ("PIPES", 5)]
count = 0

with open(out_path, "w", encoding="utf-8") as f:
    w = f.write
    w("0\nSECTION\n2\nHEADER\n9\n$INSUNITS\n70\n6\n0\nENDSEC\n")
    w("0\nSECTION\n2\nTABLES\n0\nTABLE\n2\nLAYER\n")
    for name, ci in LAYERS:
        w(f"0\nLAYER\n2\n{name}\n70\n0\n62\n{ci}\n")
    w("0\nENDTAB\n0\nENDSEC\n0\nSECTION\n2\nENTITIES\n")

    def line(layer, x1, y1, x2, y2):
        global count; count += 1
        w(f"0\nLINE\n8\n{layer}\n10\n{x1:.2f}\n20\n{y1:.2f}\n11\n{x2:.2f}\n21\n{y2:.2f}\n")

    def rect(layer, x, y, a, b):
        global count; count += 1
        w(f"0\nLWPOLYLINE\n8\n{layer}\n90\n4\n70\n1\n"
          f"10\n{x:.2f}\n20\n{y:.2f}\n10\n{x+a:.2f}\n20\n{y:.2f}\n"
          f"10\n{x+a:.2f}\n20\n{y+b:.2f}\n10\n{x:.2f}\n20\n{y+b:.2f}\n")

    def circle(layer, x, y, r):
        global count; count += 1
        w(f"0\nCIRCLE\n8\n{layer}\n10\n{x:.2f}\n20\n{y:.2f}\n40\n{r:.2f}\n")

    def text(layer, x, y, h, s):
        global count; count += 1
        w(f"0\nTEXT\n8\n{layer}\n10\n{x:.2f}\n20\n{y:.2f}\n40\n{h:.2f}\n1\n{s}\n")

    cell = 40.0
    # street grid
    for i in range(G + 1):
        line("STREETS", i * cell, 0, i * cell, G * cell)
        line("STREETS", 0, i * cell, G * cell, i * cell)
        line("GRID", i * cell + 20, 0, i * cell + 20, G * cell)
    for gx in range(G):
        for gy in range(G):
            x, y = gx * cell + 4, gy * cell + 4
            rect("BUILDINGS", x, y, 32, 32)                    # block outline
            for k in range(4):                                  # 4 houses / block
                hx, hy = x + (k % 2) * 16, y + (k // 2) * 16
                rect("WALLS", hx + 1, hy + 1, 14, 14)
                line("WALLS", hx + 8, hy + 1, hx + 8, hy + 15)  # partition
                line("WALLS", hx + 1, hy + 8, hx + 15, hy + 8)
                line("DIMS", hx + 1, hy - 0.5, hx + 15, hy - 0.5)
                circle("TREES", hx + 13, hy + 13, 1.6)
                circle("PIPES", hx + 3, hy + 3, 0.7)
            text("TEXT", x + 2, y + 33.5, 2.2, f"B{gx}-{gy}")
            line("PIPES", x, y + 18, x + 32, y + 18)
    w("0\nENDSEC\n0\nEOF\n")
print(f"{out_path}: entities={count} grid={G}x{G}")
