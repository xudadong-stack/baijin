"""Reuse an approved whole-town sector for a north-up exploration map."""

import json
import sys
from pathlib import Path

import bpy
from mathutils import Vector

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))
sys.dont_write_bytecode = True
from bake_support import bake_map


site, overview, output = sys.argv[sys.argv.index("--") + 1:]
origins = {"north_market": (16, 2), "west_orchard": (0, 18)}
x, y = origins[site]
content = json.loads((TOOLS.parents[1] / "app/src/main/assets/content/sample.json").read_text(encoding="utf-8"))
sector = next(scene for scene in content["scenes"] if scene["id"] == site)
output = Path(output).resolve()
output.mkdir(parents=True, exist_ok=True)
bpy.ops.wm.open_mainfile(filepath=str(Path(overview).resolve()), load_ui=False)
scene = bpy.context.scene
scene.render.threads_mode = "FIXED"
scene.render.threads = 6
for obj in tuple(scene.objects):
    if obj.type != "MESH":
        bpy.data.objects.remove(obj, do_unlink=True)
        continue
    obj.location += Vector((-x, y, 0))
    top = max((obj.matrix_world @ Vector(corner)).z for corner in obj.bound_box)
    obj.pass_index = int(top > .23)
bake_map(output, site, len(sector["tiles"][0]), len(sector["tiles"]))
