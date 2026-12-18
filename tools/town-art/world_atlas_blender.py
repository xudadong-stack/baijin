"""Build editable north-up Blender whiteboxes for the planned atlas regions."""

import sys
from pathlib import Path

import bpy

sys.path.insert(0, str(Path(__file__).resolve().parent))
from world_atlas import (BRIDGE, DOOR, PAPER, PATH, RESERVED, SERVICE, THEMES, WATER, current_maps, load,
                         neighbors, rectangle, region_bridges, region_grid, region_ports, region_spots,
                         validate)


def material(color):
    result = bpy.data.materials.get(color)
    if result is None:
        result = bpy.data.materials.new(color)
        result.diffuse_color = tuple(int(color[i:i + 2], 16) / 255 for i in (1, 3, 5)) + (1,)
    return result


def boxes(scene, name, color, cells, height, top, inset=0):
    vertices, faces = [], []
    for x, y in sorted(cells):
        start = len(vertices)
        left, right = x + inset, x + 1 - inset
        front, back = -y - 1 + inset, -y - inset
        vertices.extend((u, v, z) for z in (top - height, top)
                        for u, v in ((left, front), (right, front), (right, back), (left, back)))
        faces.extend(tuple(start + index for index in face) for face in (
            (3, 2, 1, 0), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)
        ))
    if not faces:
        return
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(vertices, [], faces)
    mesh.materials.append(material(color))
    obj = bpy.data.objects.new(name, mesh)
    scene.collection.objects.link(obj)


def label(scene, name, code, point, z, color=PAPER):
    sign = bpy.data.curves.new(name, "FONT")
    sign.body = code
    sign.align_x = "CENTER"
    sign.align_y = "CENTER"
    sign.size = .33
    sign.materials.append(material(color))
    obj = bpy.data.objects.new(name, sign)
    obj.location = (point[0] + .5, -point[1] - .5, z)
    scene.collection.objects.link(obj)


def build(region):
    width, height = region["size"]
    scene = bpy.data.scenes.new(region["name"])
    scene["grid_coordinates"] = "左上 (0,0)，格图 x 向东、y 向南。Blender 的 Y 轴朝北。"
    scene["source_layout"] = region["id"]
    scene["layout_note"] = region["note"]
    walkable, water, roads = region_grid(region)
    bridges = region_bridges(region)
    ground_color, zone_color = THEMES[region["theme"]]
    open_ground = rectangle((0, 0, width, height)) - water - walkable
    boundary = {point for point in open_ground if any(n in walkable for n in neighbors(point))}
    boxes(scene, "外缘地面", ground_color, open_ground - boundary, .28, .02)
    boxes(scene, "通道边界", ground_color, boundary, .54, .28)
    boxes(scene, "水面", WATER, water, .13, -.11)
    boxes(scene, "通行道", PATH, (walkable & roads) - bridges, .25, .02)
    boxes(scene, "桥面与栈道", BRIDGE, bridges, .36, .09)

    court_tiles = walkable - roads
    for code, name, bounds in region["zones"]:
        area = rectangle(bounds) & court_tiles
        boxes(scene, f"{code} {name}", zone_color, area, .25, .02)
        label(scene, f"{code} {name} 标签", code, bounds[:2], .025, "#3d594a")
        court_tiles -= area
    boxes(scene, "其他可走地面", zone_color, court_tiles, .25, .02)

    for code, name, gate, landing in region_ports(region):
        boxes(scene, f"{code} {name}", DOOR, [gate], .25, .27, .1)
        boxes(scene, f"{code} 回程 {landing}", DOOR, [landing], .05, .14 if landing in bridges else .07, .32)
        label(scene, f"{code} 门位标签", code, gate, .275)
    for index, (name, stand, use, _) in enumerate(region_spots(region), 1):
        key = f"P{index}"
        boxes(scene, f"{key} {name} {stand}", RESERVED, [stand], .75, .77, .14)
        boxes(scene, f"{key} 交互格 {use}", SERVICE, [use], .05, .07, .22)
        label(scene, f"{key} 预留标签", key, stand, .775)

    camera_data = bpy.data.cameras.new("正交北向上")
    camera_data.type = "ORTHO"
    camera_data.ortho_scale = width + 3
    camera = bpy.data.objects.new("正交北向上", camera_data)
    camera.location = width / 2, -height / 2, 40
    scene.collection.objects.link(camera)
    scene.camera = camera
    scene.render.engine = "BLENDER_WORKBENCH"
    scene.render.resolution_x = 1440
    scene.render.resolution_y = round(1440 * (height + 3) / (width + 3))
    scene.display.shading.color_type = "MATERIAL"
    scene.display.shading.light = "STUDIO"
    scene.display.shading.show_shadows = True
    scene.display.shading.show_cavity = True
    scene.view_settings.view_transform = "Standard"
    scene.view_settings.exposure = .4
    return scene


def main():
    output = Path(sys.argv[sys.argv.index("--") + 1]).resolve()
    output.mkdir(parents=True, exist_ok=True)
    data, content = load()
    validate(data, content, current_maps(content))
    default = bpy.context.scene
    scenes = [build(region) for region in data["regions"]]
    preview = scenes[0]
    bpy.context.window.scene = preview
    bpy.data.scenes.remove(default)
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type == "VIEW_3D":
                area.spaces.active.region_3d.view_perspective = "CAMERA"
                area.spaces.active.shading.color_type = "MATERIAL"
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(output / "world-atlas.blend"), compress=True)
    if "--preview" in sys.argv:
        preview.render.filepath = str(output / "wudang-blender.png")
        bpy.ops.render.render(write_still=True, scene=preview.name)


if __name__ == "__main__":
    main()
