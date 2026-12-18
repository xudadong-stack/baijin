"""Bake both playable Ping'an streets from one Blender scene."""

import json
import sys
from pathlib import Path

import bpy
from mathutils import Vector

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))
sys.dont_write_bytecode = True
from bake_support import bake_map
from overview_layout import CORE
from housework import firewood
from building_signs import place_building_signs


def mark(scene, name, point, origin):
    obj = bpy.data.objects.new(name, None)
    obj.empty_display_size = .23
    obj.location = (origin[0] + point["x"] + .5, -(origin[1] + point["y"] + .5), .05)
    scene.collection.objects.link(obj)


def main():
    source, output = (Path(value).resolve() for value in sys.argv[sys.argv.index("--") + 1:])
    output.mkdir(parents=True, exist_ok=True)
    content = json.loads((TOOLS.parents[1] / "app/src/main/assets/content/sample.json").read_text(encoding="utf-8"))
    sectors = {scene["id"]: scene for scene in content["scenes"] if scene["id"] in CORE}
    left = min(x for x, _ in CORE.values())
    top = min(y for _, y in CORE.values())
    origins = {key: [x - left, y - top] for key, (x, y) in CORE.items()}
    width = max(origins[key][0] + len(sector["tiles"][0]) for key, sector in sectors.items())
    height = max(origins[key][1] + len(sector["tiles"]) for key, sector in sectors.items())
    assert origins["town"] == [0, 0] and origins["town_east"] == [len(sectors["town"]["tiles"][0]), 0]

    bpy.ops.wm.open_mainfile(filepath=str(source), load_ui=False)
    scene = bpy.context.scene
    scene.name = "平安镇 · 游戏街区"
    for obj in tuple(scene.objects):
        if obj.type in {"CAMERA", "LIGHT"}:
            bpy.data.objects.remove(obj, do_unlink=True)
            continue
        if obj.type == "MESH":
            obj.location += Vector((-left, top, 0))
            obj.pass_index = int(max((obj.matrix_world @ Vector(p)).z for p in obj.bound_box) > .23)
    scene.camera = None
    scene.render.threads_mode = "FIXED"
    scene.render.threads = 8

    for key, sector in sectors.items():
        for door in sector["exits"]:
            mark(scene, door["id"], door["tile"], origins[key])
    locations = {location["id"]: location for location in content["locations"]}
    for npc in content["npcs"]:
        location = locations[npc["locationId"]]
        key = location["sceneId"]
        if key in origins:
            mark(scene, npc["name"], location["objectTile"], origins[key])
            mark(scene, f"{npc['name']} · 交互", location["tile"], origins[key])

    firewood(scene, next(prop for prop in sectors["town"]["scenery"] if prop["kind"] == "FIREWOOD"))
    place_building_signs("pingan_streets")
    bake_map(output, "pingan_streets", width, height, samples=16, pixels_per_tile=84)
    manifest_path = output / "projection.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    manifest["sceneOrigins"] = origins
    manifest_path.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
