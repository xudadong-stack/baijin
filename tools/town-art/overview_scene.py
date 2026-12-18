"""Build the editable, north-up Blender overview from the whole-town layout."""

import json
import math
import random
import sys
from pathlib import Path

import bpy
from mathutils import Vector

sys.dont_write_bytecode = True
sys.path.insert(0, str(Path(__file__).resolve().parent))
from bake_support import add_faces, beam, block, emit_meshes, focus, paint, pebble, sky_plane, swatches
import overview_buildings as buildings


work, west_file, east_file = (Path(value).resolve() for value in sys.argv[sys.argv.index("--") + 1:])
layout = json.loads((work / "overview_layout.json").read_text(encoding="utf-8"))
geometry = json.loads((work / "site_geometry.json").read_text(encoding="utf-8"))
width, height = len(layout["terrain"][0]), len(layout["terrain"])
rng = random.Random(864)

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.name = "平安镇室外总图"
scene["地图方向"] = "上北、下南、左西、右东"
scene["底稿尺寸"] = f"{width} × {height} 格"
scene["新区域状态"] = "室外美术与通行底稿"


def collection(name):
    group = bpy.data.collections.new(name)
    scene.collection.children.link(group)
    return group


ground = collection("地形与水系")
west = collection("镇西")
east = collection("镇东")
market = collection("北市街")
north = collection("北郊林径")
orchard = collection("西郊与河岸")
fields = collection("东郊田畦")
south = collection("南郊岔路")
lights = collection("正交相机与日光")

terrain_names = {"地表", "连续河面", "沿河压顶石", "通行石路", "路面石片", "河岸立面", "浅灰堤石", "低水位石", "水面碎光"}
replaced_buildings = {
    "town": {"主角家", "老婆婆家", "裁缝店", "豆腐店"},
    "town_east": {"武馆.001", "衙门.001", "村长家"},
}


def import_sector(file, group, sector):
    with bpy.data.libraries.load(str(file)) as (library, loaded):
        excluded = terrain_names | replaced_buildings[sector]
        names = tuple(name for name in library.objects if name not in excluded)
        loaded.objects = list(names)
    dx, dy = layout["core"][sector]
    models = {}
    for name, model in zip(names, loaded.objects):
        if model.type == "MESH":
            model.location += Vector((dx, -dy, 0))
            group.objects.link(model)
            models[name] = model
    return models


west_models = import_sector(west_file, west, "town")
east_models = import_sector(east_file, east, "town_east")
for sign in ("武馆", "匾额 HALL"):
    east_models[sign].location.z += .34
for x, y, kind in layout["bridges"]:
    sx, sy = (14, 4) if kind == "h" else (7, 6)
    for suffix in ("", " 桥栏"):
        model = west_models[f"石桥 {sx} {sy}{suffix}"].copy()
        model.name = f"外围石桥 {x} {y}{suffix}"
        model.location = (x - sx, sy - y, 0)
        ground.objects.link(model)

# All sectors use one river and road surface, including the west/east seam.
earth = paint("苔绿草地", "718F55", mottling="B5AD70", scale=.47, relief=.14)
road = paint("浅暖夯土", "A58C6A", mottling="D9C5A0", scale=7, relief=.19)
sand = paint("广场砂土", "B7A582", mottling="DAC9A5", scale=3, relief=.14)
water = paint("青蓝河水", "24657D", .24, "5BA6AC", scale=2.7, relief=.18)
wet_stone = paint("临水青岩", "485F59", mottling="8B9A83", scale=8, relief=.2)
stone = swatches("灰白堤石", "AFB3A2 969C8C BCC0AD A7AD9C 838C7C")
paving = swatches("风化石板", "C6BEA2 B7AF97 BDB59F C9BD9E AEA990 D0C4A7")
wood = paint("乡野暖木", "583C2D", mottling="9A6645", scale=9, relief=.19)
wood_light = paint("暖木亮面", "A56D45", mottling="C79764", scale=8)
roof = swatches("亭棚青瓦", "294B51 355E64 487279 557B82", .58)
cloth = swatches("北市布棚", "E7CF9C A65237 477777 BA9B54", .86)
leaf = swatches("乔木与作物", "304E37 466947 577A48 698E4D 809E51 9EAD57")
fruit = paint("海棠果色", "BE653F", mottling="D89449", scale=12)
soil = paint("田畦湿土", "786049", mottling="A68562", scale=5, relief=.24)

sky_plane("地表", geometry["ground"], 0, earth)
sky_plane("通行石路", geometry["roads"], .026, road)
sky_plane("连续河面", geometry["water"], -.27, water)
sky_plane("沿河压顶石", geometry["bank"], .022, stone[1])

for tile in geometry["pavers"]:
    x, y = tile[0]
    if (10 <= x < 50 and 17 <= y < 29) or (20 <= x < 37 and 9.95 <= y < 13.9):
        add_faces("路面石片", rng.choice(paving), [(u, v, rng.uniform(.042, .048)) for u, v in tile],
                  [tuple(range(len(tile)))])

for ring in geometry["river_edges"]:
    for (x, y), (u, v) in zip(ring, ring[1:]):
        add_faces("河岸立面", wet_stone, [(x, y, -.36), (u, v, -.36), (u, v, .026), (x, y, .026)], [(0, 1, 2, 3)])
        length = math.hypot(u - x, v - y)
        count = int(length / .25)
        for i in range(count):
            t = (i + .5) / count
            block("浅灰堤石", rng.choice(stone), (x + (u - x) * t, y + (v - y) * t, .014),
                  (.205, .10, .078), math.atan2(v - y, u - x))

for y, row in enumerate(layout["terrain"]):
    for x, tile in enumerate(row):
        if tile == "w":
            for _ in range(rng.randint(1, 3)):
                a, b = x + rng.uniform(.31, .66), y + rng.uniform(.31, .65)
                span = rng.uniform(.075, .16)
                add_faces("细水光", wet_stone, [(a, b, -.266), (a + span * .5, b - .010, -.266),
                                              (a + span, b, -.266), (a + span * .3, b + .008, -.266)], [(0, 1, 2, 3)])

for x, y in geometry["grass"]:
    if any(dx <= x < dx + 20 and dy <= y < dy + 12 for dx, dy in layout["core"].values()):
        continue
    size = rng.uniform(.055, .19)
    for i in range(4):
        angle = i * math.tau / 4 + rng.uniform(-.3, .3)
        tip = (x + size * math.cos(angle), y + size * math.sin(angle), size * .76)
        add_faces("草地细叶", rng.choice(leaf[2:]), [(x - .014, y, .006), (x + .018, y, .006), tip], [(0, 1, 2)])

geometry_groups = {name: ground for name in (
    "地表", "通行石路", "连续河面", "沿河压顶石", "路面石片", "河岸立面", "浅灰堤石", "细水光", "草地细叶")}


def feature(group, name):
    geometry_groups[name] = group
    return name


def tree(name, x, y, scale, orchard_tree=False):
    beam(name, wood, (x, y, .01), (x + .04 * scale, y, .88 * scale), scale * .092, 8, .58)
    lobes = [(-.28, .02, .88, .41), (.26, .05, .91, .36), (-.03, -.28, 1.04, .42),
             (.05, .22, 1.04, .37), (.15, .02, 1.29, .44)]
    for dx, dy, height, radius in lobes:
        for j in range(3):
            rr = radius * rng.uniform(.67, .98) * scale
            px = x + (dx + rng.uniform(-.14, .14)) * scale
            py = y + (dy + rng.uniform(-.15, .15)) * scale
            pz = (height + rng.uniform(-.09, .13)) * scale
            pebble(name, rng.choice(leaf[1:5]), (px, py, pz), (rr, rr * .93, rr * .66), 8)
            if orchard_tree and j == 0:
                pebble(name, fruit, (px + rr * .45, py + rr * .65, pz - rr * .25), (.055, .052, .055), 7)


def grove(group, name, rectangles, spacing, density, scale_range):
    feature(group, name)
    for x0, y0, nx, ny in rectangles:
        for i in range(nx):
            for j in range(ny):
                x = x0 + i * spacing + rng.uniform(-.40, .40)
                y = y0 + j * spacing + rng.uniform(-.40, .40)
                nearby = (layout["terrain"][v][u] for u in range(max(0, int(x - .8)), min(width, int(x + .8) + 1))
                          for v in range(max(0, int(y - .8)), min(height, int(y + .8) + 1)))
                if rng.random() < density and all(tile == "." for tile in nearby):
                    tree(name, x, y, rng.uniform(*scale_range))


def stall(group, name, x, y, tone):
    feature(group, name)
    for dx in (-.5, .5):
        for dy in (-.30, .28):
            beam(name, wood, (x + dx, y + dy, .03), (x + dx, y + dy, .93 - dy * .31), .034, 4)
    for i in range(8):
        a, b = x - .61 + i * .152, x - .61 + (i + 1) * .152
        mat = cloth[0 if i % 2 else tone]
        add_faces(name, mat, [(a, y - .36, 1.04), (b, y - .36, 1.04),
                              (b, y + .36, .83), (a, y + .36, .83)], [(0, 1, 2, 3)])
        add_faces(name, mat, [(a, y + .36, .83), (b, y + .36, .83),
                              (b - .015, y + .38, .72), (a + .015, y + .38, .72)], [(0, 1, 2, 3)])
    block(name, wood_light, (x, y + .06, .40), (.98, .47, .09))
    for dx in (-.31, 0, .31):
        block(name, wood, (x + dx, y + .07, .47), (.24, .26, .07))
        for k in range(4):
            pebble(name, rng.choice((fruit, leaf[4], cloth[0])),
                   (x + dx + rng.uniform(-.076, .076), y + rng.uniform(.015, .13), .53), (.043, .043, .04), 7)


def shelter(group, name, x, y, scale):
    feature(group, name)

    def p(u, v, z):
        return (x + u * scale, y + v * scale, z * scale)

    block(name, stone[1], p(0, 0, .104), (2.1 * scale, 1.45 * scale, .22 * scale))
    block(name, stone[2], p(0, .78, .075), (.84 * scale, .29 * scale, .14 * scale))
    for u in (-.80, .80):
        for v in (-.49, .49):
            block(name, stone[0], p(u, v, .24), (.25 * scale, .25 * scale, .18 * scale))
            beam(name, wood, p(u, v, .23), p(u, v, 1.31), .066 * scale, 8, .90)
        beam(name, wood_light, p(u, -.59, 1.20), p(u, .59, 1.20), .055 * scale, 4)
    for v in (-.50, .50):
        beam(name, wood, p(-.95, v, 1.22), p(.95, v, 1.22), .079 * scale, 4)
    block(name, wood_light, p(0, -.49, .52), (1.57 * scale, .28 * scale, .075 * scale))

    def contour(u, v, side):
        return p(u, side * v, 1.25 + .55 * (1 - v / .8) ** 1.7 + .15 * abs(u) ** 4)

    for side in (-1, 1):
        for i in range(32):
            u, v = (i / 32 - .5) * 2.35, ((i + 1) / 32 - .5) * 2.35
            for a, b in ((0, .33), (.33, .59), (.59, .8)):
                add_faces(name, roof[(i + i // 4) % 4],
                          [contour(u, a, side), contour(v, a, side), contour(v, b, side), contour(u, b, side)], [(0, 1, 2, 3)])
            beam(name, roof[3], p(u, side * .8, 1.25 + .15 * abs(u) ** 4),
                 p(v, side * .8, 1.25 + .15 * abs(v) ** 4), .031 * scale, 6)
    beam(name, roof[3], p(-1.20, 0, 1.98), p(1.20, 0, 1.98), .064 * scale, 8)


def crop_rows(group, name, x, y, length, rows, crop):
    feature(group, name)
    block(name, soil, (x, y, .019), (length + .30, rows * .53 + .21, .043))
    for j in range(rows):
        yy = y + (j - (rows - 1) / 2) * .53
        block(name, soil, (x, yy, .065), (length, .33, .10))
        for i in range(round(length / .25)):
            xx = x - length / 2 + .13 + i * .25
            for side in (-1, 1):
                pebble(name, rng.choice(crop), (xx, yy + side * .060, .14), (.085, .070, rng.uniform(.060, .10)), 7)


palette = buildings.materials()
for group, name, at, turn, build in (
    (west, "主角家", (15.92, 22.02), 0, buildings.family_home),
    (west, "老婆婆家", (12.83, 23.88), 0, buildings.granny_home),
    (west, "裁缝店", (21.70, 22.78), 0, buildings.tailor),
    (west, "豆腐店", (26.19, 19.88), 0, buildings.tofu_shop),
    (east, "武馆主体", (35.17, 21.35), 0, buildings.training_hall),
    (east, "衙门主体", (45.01, 24.30), 0, buildings.magistrate),
    (east, "村长家", (43.24, 18.83), 0, buildings.village_head),
    (market, "茶棚与铺屋", (23.20, 8.47), 0, buildings.tea_shop),
    (market, "杂货铺", (26.05, 8.10), 0, buildings.goods_shop),
    (market, "陶作坊", (33.40, 8.42), 0, buildings.ceramics_shop),
    (market, "北市库房", (38.30, 9.35), 90, buildings.storehouse),
    (market, "回街饭铺", (27.20, 14.24), 180, buildings.food_shop),
    (orchard, "西郊果棚", (2.72, 26.45), 180, buildings.orchard_shed),
    (fields, "东郊田舍", (56.25, 25.10), 0, buildings.field_house),
    (south, "岔路凉棚", (29.60, 31.42), 0, buildings.rest_stop),
):
    build(buildings.Exterior(feature(group, name), *at, palette, turn))

block(feature(market, "北市街场"), sand, (29, 11.55, .013), (6.7, 2.55, .027))

for i, (x, y, tone) in enumerate(((26.95, 11.59, 1), (29.35, 11.6, 2), (31.3, 11.57, 3),
                                (25.08, 9.58, 2), (33.18, 11.59, 1), (34.80, 11.62, 3))):
    stall(market, f"北市摊棚 {i + 1}", x, y, tone)

thresholds = feature(market, "铺屋门前步石")
for x, y, count in ((23.01, 9.35, 4), (26.36, 8.83, 6), (34.12, 9.16, 5), (27.49, 12.97, 3)):
    for i in range(count):
        block(thresholds, rng.choice(paving), (x, y + i * .23, .025), (.57, .213, .052), rng.uniform(-.04, .04))

shelter(north, "林径歇亭", 35.60, 3.52, 1.09)

orchard_name = feature(orchard, "西郊海棠")
for x in (1.32, 2.61, 3.72):
    for y in (29.6, 31.15, 32.7, 34.25):
        tree(orchard_name, x, y, .78 + rng.uniform(-.07, .13), orchard_tree=True)
for x, y in ((1.9, 25.9), (2.1, 22.3), (3.17, 22.55), (6.28, 23.25), (6.45, 25.87)):
    tree(orchard_name, x, y, .69 + rng.uniform(-.12, .11), orchard_tree=True)

crop_rows(fields, "东郊豆畦", 55.70, 28.93, 4.0, 3, leaf[2:5])
crop_rows(fields, "田舍晒场旁菜畦", 53.1, 24.27, 2.48, 3, leaf[3:])
crop_rows(fields, "河口小田", 54.09, 32.17, 4.90, 5, leaf[2:])
crop_rows(south, "南郊药草畦", 23.85, 30.08, 3.45, 3, leaf[1:5])
crop_rows(south, "南郊作物畦", 34.87, 30.77, 4.6, 4, leaf[3:])

grove(north, "北郊成片乔木", [(6, 2, 27, 2), (7, 5.7, 8, 3), (41.4, 5.3, 8, 4),
                                  (23.2, 5.1, 3, 1), (36.95, 5.1, 2, 2)], 1.83, .64, (.81, 1.35))
grove(orchard, "西岸树丛", [(2.5, 5.3, 4, 5), (7, 13.3, 5, 3), (7.15, 30.15, 6, 3)], 1.83, .57, (.64, 1.17))
grove(market, "街市树荫", [(15.2, 10.5, 3, 3), (20.8, 15.61, 8, 1), (40.8, 11.8, 8, 3)],
      1.95, .49, (.69, 1.06))
grove(fields, "东岸林带", [(52.1, 15.0, 4, 3), (49, 30.2, 2, 3), (58.4, 31, 1, 3)], 1.74, .73, (.69, 1.2))
grove(south, "南郊林带", [(11.6, 33.7, 8, 1), (41.25, 30.5, 5, 3), (32.7, 35.14, 4, 1)],
      1.71, .64, (.57, 1.13))

emit_meshes(scene, {"浅灰堤石": .016})
for item in list(scene.collection.objects):
    geometry_groups[item.name].objects.link(item)
    scene.collection.objects.unlink(item)

center = Vector((width / 2, -height / 2, .27))
camera = bpy.data.objects.new("正南向北正交相机", bpy.data.cameras.new("正交"))
lights.objects.link(camera)
camera.location = center + Vector((0, -34.66, 40.16))
focus(camera, center)
camera.data.type = "ORTHO"
camera.data.ortho_scale = 64.4
scene.camera = camera

scene.world = bpy.data.worlds.new("晴天环境光")
scene.world.use_nodes = True
background = scene.world.node_tree.nodes.get("Background")
background.inputs["Color"].default_value = (.66, .79, .96, 1)
background.inputs["Strength"].default_value = .46
sun = bpy.data.objects.new("暖日光", bpy.data.lights.new("日光", "SUN"))
lights.objects.link(sun)
sun.location = center + Vector((-5.5, -8, 12))
focus(sun, center)
sun.data.energy = 2.55
sun.data.angle = math.radians(15)
sun.data.color = (1, .90, .76)

scene.view_settings.view_transform = "AgX"
scene.view_settings.look = "AgX - Medium High Contrast"
scene.view_settings.exposure = .15
scene.render.engine = "CYCLES"
scene.cycles.samples = 20
scene.cycles.adaptive_threshold = .08
scene.cycles.use_denoising = True
scene.cycles.max_bounces = 4
scene.render.resolution_x = 2400
scene.render.resolution_y = 1200
scene.render.resolution_percentage = 100
scene.render.image_settings.file_format = "PNG"
scene.render.image_settings.color_mode = "RGB"
scene.render.filepath = "//ping-an-overview.png"

bpy.context.preferences.filepaths.save_version = 0
for screen in bpy.data.screens:
    for area in screen.areas:
        if area.type == "VIEW_3D":
            area.spaces.active.region_3d.view_perspective = "CAMERA"
            area.spaces.active.shading.color_type = "MATERIAL"
bpy.ops.wm.save_as_mainfile(filepath=str(work / "ping-an-overview.blend"))
bpy.ops.render.render(write_still=True)
