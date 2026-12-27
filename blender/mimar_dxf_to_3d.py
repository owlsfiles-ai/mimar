"""Mi'mar -> Blender proof of capability.

Parses a 2D DXF (LINE / LWPOLYLINE / CIRCLE on semantic layers), extrudes
walls/columns into a simple 3D massing model, adds floor, sun, orbiting
camera, renders a short turntable video (Workbench, headless-friendly),
exports glTF + OBJ and saves the .blend.

Run:
  blender -b --factory-startup -noaudio --python mimar_dxf_to_3d.py -- \
      <input.dxf> <out_dir> [frames] [width] [height]

Layer -> height map (metres) is the Mi'mar semantic layer: this is the part
a generic DXF importer cannot guess; Mi'mar knows its layers.
"""
import math
import os
import sys
import time

import bpy
from mathutils import Vector

argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
DXF = argv[0]
OUT = argv[1]
FRAMES = int(argv[2]) if len(argv) > 2 else 48
WIDTH = int(argv[3]) if len(argv) > 3 else 640
HEIGHT = int(argv[4]) if len(argv) > 4 else 360
os.makedirs(OUT, exist_ok=True)
t0 = time.time()

LAYER_HEIGHT = {          # layer name -> (height m, thickness m, rgb)
    "WALLS": (3.0, 0.24, (0.85, 0.80, 0.72)),
    "FOUNDATION": (0.4, 0.40, (0.55, 0.52, 0.48)),
    "ROOF": (0.25, 0.15, (0.62, 0.30, 0.22)),
    "STAIRS": (1.2, 0.18, (0.70, 0.62, 0.50)),
    "WINDOWS": (1.4, 0.08, (0.35, 0.55, 0.75)),
    "DOORS": (2.1, 0.08, (0.45, 0.30, 0.18)),
    "GRID": (0.05, 0.05, (0.75, 0.75, 0.75)),
    "AXES": (0.05, 0.05, (0.80, 0.40, 0.40)),
}
Z_BASE = {"ROOF": 3.0, "WINDOWS": 0.9}   # sill / roof elevation
SKIP_LAYERS = {"TEXT-AR", "TEXT-FR", "DIMS", "LEADERS", "NOTES", "WIPEOUT",
               "HATCH-SOLID", "HATCH-PATTERN", "HATCH-GRADIENT", "ELECTRIC",
               "PLUMBING", "FURNITURE", "SECTION", "DETAIL", "XREF-FRAME", "0"}


def parse_dxf(path):
    """Minimal ASCII DXF reader: returns list of (kind, layer, points)."""
    with open(path, encoding="utf-8", errors="replace") as f:
        lines = [ln.rstrip("\n") for ln in f]
    pairs = [(lines[i].strip(), lines[i + 1].strip())
             for i in range(0, len(lines) - 1, 2)]
    ents, cur = [], None
    in_entities = False
    i = 0
    while i < len(pairs):
        code, val = pairs[i]
        if code == "2" and val == "ENTITIES":
            in_entities = True
        elif code == "0" and val == "ENDSEC":
            in_entities = False
        elif in_entities and code == "0":
            if cur:
                ents.append(cur)
            cur = {"kind": val, "layer": "0", "pts": [], "r": None}
        elif in_entities and cur is not None:
            if code == "8":
                cur["layer"] = val
            elif code in ("10", "11"):
                x = float(val)
                y = float(pairs[i + 1][1]) if i + 1 < len(pairs) else 0.0
                cur["pts"].append((x, y))
                i += 1
            elif code == "40" and cur["kind"] == "CIRCLE":
                cur["r"] = float(val)
            elif code == "70" and cur["kind"] == "LWPOLYLINE":
                cur["closed"] = bool(int(float(val)) & 1)
        i += 1
    if cur:
        ents.append(cur)
    return ents


def material(name, rgb):
    m = bpy.data.materials.get(name) or bpy.data.materials.new(name)
    m.diffuse_color = (*rgb, 1.0)
    m.use_nodes = True
    bsdf = m.node_tree.nodes["Principled BSDF"]
    bsdf.inputs["Base Color"].default_value = (*rgb, 1.0)
    bsdf.inputs["Roughness"].default_value = 0.85
    return m


def add_box(name, cx, cy, z0, sx, sy, sz, rot_z, mat):
    bpy.ops.mesh.primitive_cube_add(location=(cx, cy, z0 + sz / 2))
    ob = bpy.context.object
    ob.name = name
    ob.dimensions = (sx, sy, sz)
    ob.rotation_euler[2] = rot_z
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    if mat:
        ob.data.materials.append(mat)
    return ob


def wall_segment(p1, p2, layer, idx):
    h, th, rgb = LAYER_HEIGHT[layer]
    z0 = Z_BASE.get(layer, 0.0)
    dx, dy = p2[0] - p1[0], p2[1] - p1[1]
    length = math.hypot(dx, dy)
    if length < 0.05:
        return None
    return add_box(f"{layer}_{idx}", (p1[0] + p2[0]) / 2, (p1[1] + p2[1]) / 2,
                   z0, length + th, th, h, math.atan2(dy, dx),
                   material(f"mat_{layer}", rgb))


# --- clean scene -------------------------------------------------------------
bpy.ops.wm.read_factory_settings(use_empty=True)
ents = parse_dxf(DXF)
stats = {}
built = 0
xs, ys = [], []
for e in ents:
    layer = e["layer"].upper()
    stats[layer] = stats.get(layer, 0) + 1
    if layer in SKIP_LAYERS or layer not in LAYER_HEIGHT:
        continue
    pts = e["pts"]
    for x, y in pts:
        xs.append(x); ys.append(y)
    if e["kind"] == "LINE" and len(pts) >= 2:
        if wall_segment(pts[0], pts[1], layer, built):
            built += 1
    elif e["kind"] == "LWPOLYLINE" and len(pts) >= 2:
        seq = pts + [pts[0]] if e.get("closed") else pts
        for a, b in zip(seq, seq[1:]):
            if wall_segment(a, b, layer, built):
                built += 1
    elif e["kind"] == "CIRCLE" and pts and e["r"]:
        h, _th, rgb = LAYER_HEIGHT[layer]
        bpy.ops.mesh.primitive_cylinder_add(
            radius=e["r"], depth=h, location=(pts[0][0], pts[0][1], h / 2))
        ob = bpy.context.object
        ob.name = f"{layer}_col_{built}"
        ob.data.materials.append(material(f"mat_{layer}", rgb))
        built += 1

print("DXF_ENTITIES_BY_LAYER", dict(sorted(stats.items())))
print("BUILT_OBJECTS", built)
if not xs:
    raise SystemExit("no buildable geometry")
wx = [p[0] for e in ents if e["layer"].upper() == "WALLS" for p in e["pts"]]
wy = [p[1] for e in ents if e["layer"].upper() == "WALLS" for p in e["pts"]]
if wx:
    xs, ys = wx, wy
cx, cy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2
span = max(max(xs) - min(xs), max(ys) - min(ys))
print("PLAN_CENTRE", cx, cy, "SPAN_M", span)

# floor slab + ground
add_box("FLOOR", cx, cy, -0.25, (max(xs) - min(xs)) + 2, (max(ys) - min(ys)) + 2,
        0.25, 0.0, material("mat_floor", (0.78, 0.74, 0.66)))
add_box("GROUND", cx, cy, -0.45, span * 2.2, span * 2.2, 0.2, 0.0,
        material("mat_ground", (0.62, 0.68, 0.55)))

# sun + world
sun_data = bpy.data.lights.new("Sun", "SUN")
sun_data.energy = 3.0
sun = bpy.data.objects.new("Sun", sun_data)
sun.rotation_euler = (math.radians(50), 0, math.radians(35))
bpy.context.collection.objects.link(sun)
world = bpy.data.worlds.new("World")
world.use_nodes = True
world.node_tree.nodes["Background"].inputs[0].default_value = (0.75, 0.83, 0.92, 1)
world.node_tree.nodes["Background"].inputs[1].default_value = 0.35
bpy.context.scene.world = world

# orbiting camera, keyframed around the plan centre
cam_data = bpy.data.cameras.new("Cam")
cam = bpy.data.objects.new("Cam", cam_data)
bpy.context.collection.objects.link(cam)
bpy.context.scene.camera = cam
target = Vector((cx, cy, 1.0))
radius, cam_h = span * 1.35, span * 0.85
cam_data.lens = 35
scene = bpy.context.scene
scene.frame_start, scene.frame_end = 1, FRAMES
for f in range(1, FRAMES + 1):
    ang = 2 * math.pi * (f - 1) / FRAMES
    cam.location = (cx + radius * math.cos(ang), cy + radius * math.sin(ang), cam_h)
    cam.rotation_euler = (target - Vector(cam.location)).to_track_quat("-Z", "Y").to_euler()
    cam.keyframe_insert("location", frame=f)
    cam.keyframe_insert("rotation_euler", frame=f)

# render settings: Workbench = fast, no GPU, honest massing look
ENGINE = os.environ.get("MIMAR_ENGINE", "CYCLES")
scene.render.engine = ENGINE
if ENGINE == "CYCLES":
    # CPU path tracing: works headless without GPU/EGL (Workbench/EEVEE abort
    # on this VM: no libEGL). Low samples + few bounces keep it light.
    scene.cycles.device = "CPU"
    scene.cycles.samples = int(os.environ.get("MIMAR_SAMPLES", "12"))
    scene.cycles.use_denoising = False
    scene.cycles.max_bounces = 3
    scene.cycles.diffuse_bounces = 2
    scene.cycles.glossy_bounces = 1
    scene.render.threads_mode = "FIXED"
    scene.render.threads = 2
else:
    scene.display.shading.light = "STUDIO"
    scene.display.shading.color_type = "MATERIAL"
    scene.display.shading.show_cavity = True
scene.render.resolution_x, scene.render.resolution_y = WIDTH, HEIGHT
scene.render.resolution_percentage = 100
scene.render.fps = int(os.environ.get("MIMAR_FPS", "18"))
scene.render.image_settings.media_type = "VIDEO"
scene.render.image_settings.file_format = "FFMPEG"
scene.render.ffmpeg.format = "MPEG4"
scene.render.ffmpeg.codec = "H264"
scene.render.ffmpeg.constant_rate_factor = "MEDIUM"
scene.render.filepath = os.path.join(OUT, "mimar-orbit.mp4")

bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, "mimar-model.blend"))
print("SCENE_READY_SEC", round(time.time() - t0, 2))

# one still first (frame 1) as PNG proof, then the video
scene.render.image_settings.media_type = "IMAGE"
scene.render.image_settings.file_format = "PNG"
scene.render.filepath = os.path.join(OUT, "mimar-still.png")
scene.frame_set(1)
bpy.ops.render.render(write_still=True)
print("STILL_DONE_SEC", round(time.time() - t0, 2))

scene.render.image_settings.media_type = "VIDEO"
scene.render.image_settings.file_format = "FFMPEG"
scene.render.filepath = os.path.join(OUT, "mimar-orbit.mp4")
bpy.ops.render.render(animation=True)
print("VIDEO_DONE_SEC", round(time.time() - t0, 2))

# exports for the Android app (glTF is the realistic on-phone format)
bpy.ops.export_scene.gltf(filepath=os.path.join(OUT, "mimar-model.glb"),
                          export_format="GLB")
try:
    bpy.ops.wm.obj_export(filepath=os.path.join(OUT, "mimar-model.obj"))
except Exception as e:
    print("OBJ_EXPORT_FAILED", e)
print("ALL_DONE_SEC", round(time.time() - t0, 2))
for fn in sorted(os.listdir(OUT)):
    print("OUTPUT", fn, os.path.getsize(os.path.join(OUT, fn)))
