"""Add visible indoor entrances to the existing exterior Blender maps."""

import json
import math
import sys
from pathlib import Path

import bpy

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.dont_write_bytecode = True
from bake_support import bake_map, block, emit_meshes, occluders, paint


SIGNS = {
    "market_inn_entry": ("客栈", "795347"),
    "market_general_store_entry": ("杂货", "4A6B67"),
    "market_weapon_shop_entry": ("兵器", "4F5968"),
    "market_pawnshop_entry": ("当铺", "675165"),
    "sanqing_kitchen_entry": ("伙房", "596653"),
    "shang_main_hall_entry": ("大厅", "465670"),
}


def mark_entrance(scene, entry, font, stone, wood, letters):
    label, color = SIGNS[entry["id"]]
    group = f"{entry['name']}·门槛与匾额"
    x = entry["tile"]["x"] + .5
    y = entry["tile"]["y"] + .5
    sideways = entry["direction"] == "EAST"
    trim = paint(f"{label}门匾", color, mottling="BA926B", scale=9)
    if sideways:
        # 西侧通道抵达当铺，匾额朝镜头保留可读性。
        block(group, stone, (x-.19, y, .039), (.72, .82, .067))
        for side in (-1, 1):
            block(group, wood, (x+.24, y+side*.40, .58), (.12, .12, 1.12))
        block(group, trim, (x+.26, y+.40, 1.20), (.91, .084, .32))
        sign_x, sign_y = x+.26, y+.45
    else:
        block(group, stone, (x, y+.18, .038), (.76, .67, .065))
        for side in (-1, 1):
            block(group, wood, (x+side*.39, y-.19, .57), (.104, .111, 1.08))
        block(group, trim, (x, y-.19, 1.20), (.95, .091, .33))
        sign_x, sign_y = x, y-.14
    occluders.add(group)

    curve = bpy.data.curves.new(label, "FONT")
    curve.body = label
    curve.font = font
    curve.align_x = "CENTER"
    curve.align_y = "CENTER"
    curve.size = .235
    curve.extrude = .002
    curve.materials.append(letters)
    sign = bpy.data.objects.new(f"{label}题字", curve)
    sign.location = (sign_x, -sign_y, 1.20)
    sign.rotation_euler.x = math.pi / 2
    scene.collection.objects.link(sign)


def main():
    site_id, source_blend, target, font_path = sys.argv[sys.argv.index("--") + 1:]
    output = Path(target).resolve()
    output.mkdir(parents=True, exist_ok=True)
    content = json.loads((HERE.parents[1] / "app/src/main/assets/content/sample.json").read_text(encoding="utf-8"))
    site = next(value for value in content["scenes"] if value["id"] == site_id)
    entries = [entry for entry in site["exits"] if entry["id"] in SIGNS]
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
    letters = paint("门匾米色题字", "F2DBA6")
    font = bpy.data.fonts.load(str(Path(font_path).resolve()))
    for entry in entries:
        mark_entrance(scene, entry, font, stone, wood, letters)
    emit_meshes(scene, {f"{entry['name']}·门槛与匾额": .013 for entry in entries})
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
