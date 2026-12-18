"""Add visible indoor entrances to the existing exterior Blender maps."""

import json
import sys
from pathlib import Path

import bpy

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.dont_write_bytecode = True
from bake_support import bake_map, block, emit_meshes, occluders, paint
from building_signs import place_building_signs


SERVICE_ENTRIES = {
    "market_inn_entry", "market_general_store_entry", "market_weapon_shop_entry", "market_pawnshop_entry",
    "sanqing_kitchen_entry", "shang_main_hall_entry",
}


def mark_entrance(entry, stone, wood):
    group = f"{entry['name']}·门槛与匾额"
    x = entry["tile"]["x"] + .5
    y = entry["tile"]["y"] + .5
    sideways = entry["direction"] == "EAST"
    if sideways:
        # 西侧通道抵达当铺，匾额朝镜头保留可读性。
        block(group, stone, (x-.19, y, .039), (.72, .82, .067))
        for side in (-1, 1):
            block(group, wood, (x+.24, y+side*.40, .58), (.12, .12, 1.12))
    else:
        block(group, stone, (x, y+.18, .038), (.76, .67, .065))
        for side in (-1, 1):
            block(group, wood, (x+side*.39, y-.19, .57), (.104, .111, 1.08))
    occluders.add(group)


def main():
    site_id, source_blend, target, font_path = sys.argv[sys.argv.index("--") + 1:]
    output = Path(target).resolve()
    output.mkdir(parents=True, exist_ok=True)
    content = json.loads((HERE.parents[1] / "app/src/main/assets/content/sample.json").read_text(encoding="utf-8"))
    site = next(value for value in content["scenes"] if value["id"] == site_id)
    entries = [entry for entry in site["exits"] if entry["id"] in SERVICE_ENTRIES]
    if not entries:
        raise ValueError(f"No indoor entrances in {site_id}")
    source_blend = Path(source_blend).resolve()
    bundled = HERE.parents[1] / "app/src/main/assets/town-art" / site_id / "projection.json"
    projection = json.loads(bundled.read_text(encoding="utf-8"))
    bpy.ops.wm.open_mainfile(filepath=str(source_blend), load_ui=False)
    scene = bpy.context.scene
    scene.render.threads_mode = "FIXED"
    scene.render.threads = 5
    for obj in tuple(scene.objects):
        if obj.type in {"CAMERA", "LIGHT"}:
            bpy.data.objects.remove(obj, do_unlink=True)

    stone = paint("门阶旧石", "B19C80", mottling="CAB591", scale=7, relief=.14)
    wood = paint("入口深木", "72513F", mottling="B08055", scale=9, relief=.12)
    for entry in entries:
        mark_entrance(entry, stone, wood)
    emit_meshes(scene, {f"{entry['name']}·门槛与匾额": .013 for entry in entries})
    place_building_signs(site_id, str(Path(font_path).resolve()))
    bake_map(output, site_id, len(site["tiles"][0]), len(site["tiles"]), samples=16,
             pixels_per_tile=projection["pixelsPerTile"])
    # Keep the exterior's terrain settings with the newly rendered imagery.
    final_projection = output / "projection.json"
    updated = json.loads(final_projection.read_text(encoding="utf-8"))
    for key in ("waterLevel", "bridgeHeight"):
        if key in projection:
            updated[key] = projection[key]
    final_projection.write_text(json.dumps(updated) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
