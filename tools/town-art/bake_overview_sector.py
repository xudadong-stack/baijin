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
from bake_support import bake_map, beam, block, emit_meshes, occluders, paint, pebble
from building_signs import place_building_signs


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
    pebble("北市井水", water, (wx, wy, .12), (.34, .34, .04), segments=16)
    for i in range(12):
        a = math.tau * i / 12
        block("北市石井", stone, (wx + .40 * math.cos(a), wy + .40 * math.sin(a), .21),
              (.19, .23, .40), angle=a)
    for sign in (-1, 1):
        block("北市井架", timber, (wx + .43 * sign, wy + .16, .37), (.10, .10, .73))
    beam("北市井架", timber, (wx - .53, wy + .16, .73), (wx + .53, wy + .16, .73), .055)
    beam("井绳", timber, (wx, wy + .16, .72), (wx, wy + .16, .31), .012, sides=5)
    occluders.update({"北市石井", "北市井架", "井绳"})
    # Low counters flank the sellers, leaving the whole return street passable.
    cloth = [paint("布匹靛青", "506F83"), paint("布匹藕粉", "C38D78"), paint("布匹米黄", "D6B680")]
    lacquer = paint("糖衣", "AE3D28", roughness=.22)
    for cx, cy in ((18.42, 10.52), (19.59, 12.54), (21.63, 12.54)):
        for dx in (-.28, .28):
            block("摊脚", timber, (cx+dx, cy, .20), (.09, .42, .4))
        block("摊案", timber, (cx, cy, .42), (.76, .49, .07))
    for i, hue in enumerate(cloth):
        block("叠布", hue, (18.42, 10.52, .5 + i*.09), (.58-i*.05, .38, .085))
    for i in range(3):
        block("肉摊", cloth[1], (19.38+i*.21, 12.54, .50), (.17, .33, .10))
        block("肉摊", cloth[2], (19.38+i*.21, 12.54, .56), (.17, .09, .025))
        x = 21.42 + i*.20
        beam("糖串", timber, (x, 12.54, .45), (x, 12.54, .96), .02, sides=5)
        for j in range(3):
            pebble("糖串", lacquer, (x, 12.54, .66+j*.13), (.067, .067, .067), segments=8)
    occluders.update({"摊脚", "摊案", "叠布", "肉摊", "糖串"})
    emit_meshes(scene, {"北市石井": .025, "北市井架": .015})
    place_building_signs("north_market")

bake_map(output, site, len(sector["tiles"][0]), len(sector["tiles"]),
         samples=16 if site == "north_market" else None)
