"""Extend an already approved Blender scene to its newly connected atlas gate."""

import json
import sys
from pathlib import Path

import bpy

sys.path.insert(0, str(Path(__file__).resolve().parent))
from bake_support import bake_map, block, emit_meshes, occluders, paint
from world_routes import CONTENT, load_atlas


site, source, target = sys.argv[sys.argv.index("--") + 1:]
output = Path(target).resolve()
output.mkdir(parents=True, exist_ok=True)
content = json.loads(CONTENT.read_text(encoding="utf-8"))
layout = next(scene for scene in content["scenes"] if scene["id"] == site)
_, _, _, (gx, gy), (rx, ry), _ = next(port for port in load_atlas()["townPorts"] if port[1] == site)
dx, dy = gx - rx, gy - ry
bpy.ops.wm.open_mainfile(filepath=str(Path(source).resolve()), load_ui=False)
scene = bpy.context.scene
scene.render.threads_mode = "FIXED"
scene.render.threads = 5
for obj in tuple(scene.objects):
    if obj.type in {"CAMERA", "LIGHT"} or (site == "north_market" and obj.name in {"武当山支路", "山路界石"}):
        bpy.data.objects.remove(obj, do_unlink=True)
scene.camera = None

stone = paint("路口新铺石", "9F987F", mottling="C6B89C", scale=6, relief=.19)
wood = paint("路口木标", "79543B", mottling="A17850")
red = paint("路口暖色标记", "AA5E38")
for step in range(13):
    along = step * .24 - .17
    for side in (-1, 1):
        across = side * (.22 + (step % 2) * .015)
        cx = rx + .5 + along * dx - across * dy
        cy = ry + .5 + along * dy + across * dx
        size = (.224, .403, .050) if dx else (.403, .224, .050)
        block("延伸引道", stone, (cx, cy, .041), size)
for side in (-1, 1):
    cx = gx + .5 + .17 * dx - side * .63 * dy
    cy = gy + .5 + .17 * dy + side * .63 * dx
    block("路口界桩", wood, (cx, cy, .28), (.12, .12, .56))
    block("路口界桩", red, (cx, cy, .56), (.18, .18, .10))
occluders.add("路口界桩")
emit_meshes(scene, {"延伸引道": .017})
bake_map(output, site, len(layout["tiles"][0]), len(layout["tiles"]), samples=12, pixels_per_tile=84)
