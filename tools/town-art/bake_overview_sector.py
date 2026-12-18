"""Reuse an approved whole-town sector for a north-up exploration map."""

import json
import math
import sys
from pathlib import Path

import bpy
from mathutils import Vector

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))
sys.dont_write_bytecode = True
from bake_support import bake_map, beam, block, emit_meshes, occluders, paint, pebble, sky_plane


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

if site == "north_market":
    well = next(loc for loc in content["locations"] if loc["id"] == "market_well")["objectTile"]
    wx, wy = well["x"] + .5, well["y"] + .5
    stone = paint("北市井石", "86887A", mottling="B8AE91", scale=6, relief=.11)
    water = paint("北市井水", "49818B", roughness=.30, mottling="6C9B9E", scale=5)
    timber = paint("北市井架", "77563E", mottling="997957", scale=5)
    path = paint("武当山支路", "B9A88A", mottling="D7C2A3", scale=6, relief=.09)
    pebble("北市井水", water, (wx, wy, .12), (.34, .34, .04), segments=16)
    for i in range(12):
        a = math.tau * i / 12
        block("北市石井", stone, (wx + .40 * math.cos(a), wy + .40 * math.sin(a), .21),
              (.19, .23, .40), angle=a)
    for sign in (-1, 1):
        block("北市井架", timber, (wx + .43 * sign, wy + .16, .37), (.10, .10, .73))
    beam("北市井架", timber, (wx - .53, wy + .16, .73), (wx + .53, wy + .16, .73), .055)
    beam("井绳", timber, (wx, wy + .16, .72), (wx, wy + .16, .31), .012, sides=5)
    link = next(exit for exit in sector["exits"] if exit["id"] == "market_sanqing")
    gx, gy = link["tile"]["x"], link["tile"]["y"]
    a, b, c, d = (gx + .64, gy + .1), (gx + 4, gy + .1), (gx + 4, gy + .9), (gx + .64, gy + .9)
    sky_plane("武当山支路", [(a, b, c), (a, c, d)], .022, path)
    block("山路界石", stone, (gx + 1.36, gy + .03, .22), (.24, .31, .46))
    occluders.update({"北市石井", "北市井架", "井绳", "山路界石"})
    emit_meshes(scene, {"北市石井": .025, "北市井架": .015})

bake_map(output, site, len(sector["tiles"][0]), len(sector["tiles"]),
         samples=16 if site == "north_market" else None)
