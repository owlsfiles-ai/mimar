"""Probe: Blender version + native DXF import operator availability. Run headless:
blender -b --factory-startup -noaudio --python probe_dxf_import.py
"""
import bpy

print("BLENDER_VERSION", bpy.app.version_string)
print("BLENDER_BUILD", bpy.app.build_hash.decode() if isinstance(bpy.app.build_hash, bytes) else bpy.app.build_hash)
ops = []
for cat in dir(bpy.ops):
    for op in dir(getattr(bpy.ops, cat)):
        if "dxf" in op.lower():
            ops.append(f"{cat}.{op}")
print("DXF_OPERATORS", ops if ops else "NONE")
# add-ons mentioning dxf
try:
    import addon_utils
    names = [m.bl_info.get("name", m.__name__) for m in addon_utils.modules()
             if "dxf" in m.__name__.lower() or "dxf" in str(m.bl_info.get("name", "")).lower()]
    print("DXF_ADDONS", names if names else "NONE")
except Exception as e:
    print("DXF_ADDONS_ERROR", e)
print("RENDER_ENGINES", [e for e in ("BLENDER_WORKBENCH", "BLENDER_EEVEE_NEXT", "CYCLES")])
print("FFMPEG_FORMATS_OK", hasattr(bpy.types, "FFmpegSettings"))
