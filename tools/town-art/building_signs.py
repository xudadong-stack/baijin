"""Wooden entrance and room signs for the playable maps."""

from math import pi

import bpy

from bake_support import paint


# Scene-local mounting points (east, south, height). Plaques are attached to the
# existing facades or canopy fronts and leave the doorway and ground cells clear.
PLACEMENTS = {
    "pingan_streets": (
        ("自宅", 6.45, 5.90, .94, .93),
        ("老婆婆家", 2.51, 7.77, .88, 1.42),
        ("裁缝店", 11.50, 6.81, 1.46, 1.18),
        ("豆腐店", 16.49, 3.82, .94, 1.18),
        ("武馆", 25.50, 5.57, 1.22, .93),
        ("村长家", 33.50, 2.80, .98, 1.18),
        ("死牢", 35.50, 8.65, .92, .93),
    ),
    "north_market": (
        ("杂货店", 7.00, 7.45, .98, 1.18),
        ("兵器铺", 10.36, 7.08, 1.03, 1.18),
        ("客栈", 18.00, 7.34, .98, .93),
        ("当铺", 22.25, 8.84, .96, .93),
    ),
    "wudang_sanqing": (
        ("三清观", 7.50, 3.43, 1.55, 1.62),
        ("伙房", 9.50, 3.42, 1.27, 1.08),
    ),
    "world_shang": (
        ("商家堡", 7.75, 23.56, 2.12, 1.55),
        ("商家堡大厅", 27.10, 2.82, 1.40, 1.82),
    ),
    "shang_main_hall": (
        ("上楼", 2.50, 1.17, .86, .84),
        ("上楼", 12.50, 1.17, .86, .84),
    ),
    "shang_upper_hall": (
        ("下楼", 2.50, 9.17, .86, .84),
        ("下楼", 12.50, 9.17, .86, .84),
        ("客房一", .71, 3.20, .73, 1.12),
        ("←客房二", 3.90, 7.50, 1.22, 1.40),
        ("客房三", 14.29, 3.20, .73, 1.12),
        ("客房四", 14.29, 6.20, .73, 1.12),
    ),
    "shang_guest_room_1": (("返回二楼", 8.29, 4.20, .73, 1.42),),
    "shang_guest_room_2": (("返回二楼", 8.29, 4.20, .73, 1.42),),
    "shang_guest_room_3": (("返回二楼", .71, 4.20, .73, 1.42),),
    "shang_guest_room_4": (("返回二楼", .71, 4.20, .73, 1.42),),
}

OLD_SIGNS = {
    "pingan_streets": {"武馆", "死牢", "衙门", "匾额 HALL", "匾额 COURTHOUSE_GATE"},
    "wudang_sanqing": {"三清观", "三清观匾额", "伙房题字"},
    "world_shang": {"大厅题字"},
    "shang_main_hall": {"上楼匾", "上楼题字"},
    "shang_upper_hall": {
        "下楼匾", "下楼题字", "客房一匾", "客房一题字", "←客房二匾", "←客房二题字",
        "客房三匾", "客房三题字", "客房四匾", "客房四题字",
    },
    **{f"shang_guest_room_{number}": {"返回二楼匾", "返回二楼题字"} for number in range(1, 5)},
}


def plaque_box(name, material, location, size):
    bpy.ops.mesh.primitive_cube_add(size=1, location=location)
    obj = bpy.context.object
    obj.name = name
    obj.dimensions = size
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    obj.data.materials.append(material)
    obj.pass_index = 1
    edge = obj.modifiers.new("木牌倒角", "BEVEL")
    edge.width = .012
    edge.segments = 2
    return obj


def plaque_text(label, font, material, position, size):
    curve = bpy.data.curves.new(label, "FONT")
    curve.body = label
    curve.align_x = "CENTER"
    curve.align_y = "CENTER"
    curve.font = font
    curve.size = size
    curve.materials.append(material)
    obj = bpy.data.objects.new(f"招牌文字 {label}", curve)
    obj.location = position
    obj.rotation_euler[0] = pi / 2
    obj.pass_index = 1
    bpy.context.scene.collection.objects.link(obj)
    bpy.ops.object.select_all(action="DESELECT")
    obj.select_set(True)
    bpy.context.view_layer.objects.active = obj
    bpy.ops.object.convert(target="MESH")
    obj.select_set(False)
    return obj


def place_building_signs(site, font_path="C:/Windows/Fonts/msyh.ttc"):
    """Add entrance identifications without altering the existing building footprint."""
    placements = PLACEMENTS[site]
    replaced = OLD_SIGNS.get(site, set()) | {
        f"{part} {label}" for label, *_ in placements for part in ("招牌边框", "招牌匾面", "招牌文字")
    }
    for obj in tuple(bpy.context.scene.objects):
        if obj.name.split(".")[0] in replaced:
            bpy.data.objects.remove(obj, do_unlink=True)
    frame = paint("店招木框", "916742", mottling="AB8051", scale=8, relief=.09)
    panel = paint("店招匾面", "4B3325", mottling="6F4B2F", scale=10, relief=.07)
    ink = paint("店招描字", "F3D9A5", roughness=.60)
    font = bpy.data.fonts.load(font_path)
    signs = {}
    for label, x, y, z, width in placements:
        signs[(label, x, y)] = [
            plaque_box(f"招牌边框 {label}", frame, (x, -y, z), (width, .11, .40)),
            plaque_box(f"招牌匾面 {label}", panel, (x, -y-.062, z), (width-.09, .028, .32)),
            plaque_text(label, font, ink, (x, -y-.080, z), .33 if len(label) <= 3 else .30),
        ]
    return signs
