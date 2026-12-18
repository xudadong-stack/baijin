"""Bake side routes and gathering sites from the packaged walkability grids."""

import json
import math
import random
import sys
from pathlib import Path

import bpy

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))
sys.dont_write_bytecode = True
from bake_support import add_faces, bake_map, beam, block, emit_meshes, occluders, paint, pebble, sky_plane


site, output = sys.argv[sys.argv.index("--") + 1:]
output = Path(output).resolve()
output.mkdir(parents=True, exist_ok=True)
root = TOOLS.parents[1]
content = json.loads((root / "app/src/main/assets/content/sample.json").read_text(encoding="utf-8"))
layout = next(scene for scene in content["scenes"] if scene["id"] == site)
width, height = len(layout["tiles"][0]), len(layout["tiles"])
randomizer = random.Random(site)

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.render.threads_mode = "FIXED"
scene.render.threads = 4

grass = paint("草甸", "839254", mottling="A9A267", scale=2, relief=.15)
path = paint("夯土和碎砂", "B7A586", mottling="D1BB94", scale=6, relief=.11)
stone = paint("青石", "777F77", mottling="B4AD96", scale=3, relief=.16)
brick = paint("窑砖", "955F4B", mottling="C38864", scale=6, relief=.19)
wood = paint("木柱", "63503D", mottling="986C42", scale=6)
board = paint("晒干的木板", "A78756", mottling="C1A278", scale=7)
roof = paint("旧青瓦", "425A5C", mottling="78908B", scale=6)
water = paint("浅河水", "3B7582", .32, "689DA1", 3, .09)
herb = paint("干药草", "9B8C49", mottling="C2A657", scale=8)
leaves = [paint("松树枝", color, mottling="83955A", scale=6) for color in ("416650", "52734F", "688251")]


def surface(group, material, x0, y0, x1, y1, z):
    a, b, c, d = (x0, y0), (x1, y0), (x1, y1), (x0, y1)
    sky_plane(group, [(a, b, c), (a, c, d)], z, material)


def block_at(group, material, x, y, z, size):
    block(group, material, (x, y, z), size)


def pine(x, y, height):
    beam("树干", wood, (x, y, 0), (x + .04, y - .06, height), .086, taper=.38)
    for crown in range(3):
        level = .56 + .19 * crown
        spread = (.43 - .083 * crown) * height
        pebble("松冠", leaves[crown], (x + .07 * crown, y, height * level), (spread, spread * .74, .22 * height))


def pavilion(x, y, span, depth, height):
    block_at("亭座", stone, x, y, .12, (span + .12, depth + .12, .24))
    for dx in (-span * .40, span * .40):
        for dy in (-depth * .36, depth * .36):
            block_at("亭柱", wood, x + dx, y + dy, .24 + height / 2, (.11, .11, height))
    for strip in range(12):
        sx = x - span / 2 + span * (strip + .5) / 12
        for side in (-1, 1):
            beam("亭顶", roof, (sx, y, height + .52), (sx, y + side * depth * .57, height + .26), span / 20)
    beam("亭顶", roof, (x - span / 2, y, height + .55), (x + span / 2, y, height + .55), .09)


def sanqing_court():
    plaster = paint("道观白墙", "D7CDB4", mottling="BFB69D", scale=4, relief=.06)
    timber = paint("道观青灰木柱", "464F50", mottling="657575", scale=6)
    gold = paint("匾额铜字", "D7B67E", roughness=.55)
    copper = paint("香炉青铜", "7C7660", mottling="999374", scale=10)
    herb_linen = paint("演武坪素垫", "CCC09A", mottling="AD9E78", scale=8)
    glazed = [paint("三清观青瓦", shade, mottling="6B827F", scale=6) for shade in ("384F51", "445C5D", "526969")]

    # The hall footprint ends before the paved courtyard begins on row four.
    block_at("殿基", stone, 7.5, 2.37, .13, (7.15, 2.85, .26))
    block_at("殿身", plaster, 7.5, 1.97, .91, (6.32, 1.98, 1.42))
    for x in (4.49, 5.55, 6.53, 8.47, 9.45, 10.51):
        block_at("殿柱", timber, x, 3.19, .98, (.16, .18, 1.48))
        block_at("柱础", stone, x, 3.19, .31, (.32, .34, .21))
    block_at("殿额梁", timber, 7.5, 3.18, 1.63, (6.42, .24, .20))
    for x in (5.1, 6.1, 7.16, 7.84, 8.9, 9.9):
        block_at("殿门格扇", wood, x, 3.008, 1.02, (.61, .08, 1.24))
        for y in (.79, 1.24):
            block_at("格扇横木", timber, x, 3.058, y, (.57, .055, .054))
    for i in range(3):
        block_at("殿前踏步", stone, 7.5, 3.90 - .19 * i, .048 + .045 * i, (1.84, .30, .10 + .09 * i))

    for width, depth, level in ((7.10, 3.03, 1.84), (5.95, 2.37, 2.36)):
        center_y = 1.95
        rise = .44
        for sign in (-1, 1):
            for strip in range(44):
                left = 7.5 - width / 2 + width * strip / 44
                right = left + width / 44
                ends = (left, right)
                edge_height = tuple(level + .16 * (abs(x - 7.5) / (width / 2)) ** 6 for x in ends)
                edge_y = center_y + depth * .50 * sign
                slope_y = center_y + depth * .30 * sign
                points = [(left, center_y, level + rise), (right, center_y, level + rise),
                          (right, slope_y, level + .12), (left, slope_y, level + .12),
                          (right, edge_y, edge_height[1]), (left, edge_y, edge_height[0])]
                add_faces("道观青瓦", glazed[strip % len(glazed)], points, [(0, 1, 2, 3), (3, 2, 4, 5)])
                beam("瓦楞", glazed[(strip + 1) % len(glazed)], points[0], points[3], .025, sides=5)
                beam("瓦楞", glazed[(strip + 1) % len(glazed)], points[3], points[5], .029, sides=5)
        beam("青瓦正脊", timber, (7.5 - width / 2, center_y, level + rise + .035),
             (7.5 + width / 2, center_y, level + rise + .035), .067)
        for sign in (-1, 1):
            x = 7.5 + sign * width / 2
            beam("正脊翘尾", glazed[2], (x - .30 * sign, center_y, level + rise + .03),
                 (x, center_y, level + rise + .16), .065, taper=.28)

    block_at("三清观匾额", timber, 7.5, 3.37, 1.55, (1.62, .085, .41))
    font_curve = bpy.data.curves.new("三清观", "FONT")
    font_curve.font = bpy.data.fonts.load("C:/Windows/Fonts/msyh.ttc")
    font_curve.body = "三清观"
    font_curve.size = .29
    font_curve.align_x = "CENTER"
    font_curve.align_y = "CENTER"
    font_curve.materials.append(gold)
    plaque = bpy.data.objects.new("三清观", font_curve)
    plaque.location = (7.5, -3.417, 1.57)
    plaque.rotation_euler[0] = math.pi / 2
    plaque.pass_index = 1
    scene.collection.objects.link(plaque)

    for x in (4.47, 10.53):
        block_at("清供石座", stone, x, 4.56, .16, (.53, .44, .30))
        pebble("石座香炉", copper, (x, 4.56, .38), (.27, .21, .14))
    for x in (5.5, 9.5):
        block("坪边坐垫", herb_linen, (x, 6.52, .038), (.57, .44, .065), angle=.12)
    block_at("泉池基座", stone, 9.5, 7.5, .08, (.88, .71, .16))
    block_at("泉水", water, 9.5, 7.5, .17, (.63, .46, .045))
    for x in (9.11, 9.89):
        block_at("泉池沿", stone, x, 7.5, .24, (.13, .70, .17))
    for y in (7.22, 7.78):
        block_at("泉池沿", stone, 9.5, y, .24, (.67, .13, .17))
    beam("泉眼竹槽", wood, (9.5, 7.15, .55), (9.5, 7.46, .32), .047, sides=8)
    for x, y, size in ((.95, 4.5, 1.65), (2.0, 2.65, 1.60), (12.9, 2.1, 1.55), (13.8, 6.5, 1.71),
                       (1.40, 10.04, 1.35), (12.7, 10.5, 1.48), (3.2, 10.6, 1.26)):
        pine(x, y, size)
    for x, y in ((2.55, 4.65), (12.85, 4.02), (4.9, 10.42), (10.52, 10.5), (13.65, 8.35)):
        pebble("山崖风化石", stone, (x, y, .25), (.38, .32, .34))


river = site == "river_wharf"
surface("地面", grass, -8, -8, width + 8, 7 if river else height + 8, 0)
if river:
    surface("河面", water, -8, 7, width + 8, height + 8, -.14)
    for i in range(-8, width + 8):
        block_at("河岸", stone, i + .5, 6.98, -.075, (.98, .17, .19))

feature_cells = {
    "old_kiln": {(2, 4), (5, 1), (3, 3), (4, 3), (3, 4)},
    "river_wharf": {(2, 3), (5, 7), (8, 7)},
    "bridge_pavilion": {(5, 2), (4, 1), (5, 1), (6, 1)},
    "pine_slope": {(3, 2), (3, 1), (4, 1)},
    "herb_slope": {(2, 4), (3, 4), (4, 4), (6, 2)},
    "old_pass": {(8, 4), (9, 4), (4, 0), (5, 0), (6, 0), (3, 1), (7, 1)},
    "seal_gate": set(),
    "wudang_sanqing": set(),
}[site]
for y, row in enumerate(layout["tiles"]):
    for x, cell in enumerate(row):
        if cell == ".":
            if site in {"seal_gate", "wudang_sanqing"}:
                block_at("青石铺地", stone, x + .5, y + .5, .005, (.985, .985, .018))
            else:
                surface("步道", path, x, y, x + 1, y + 1, .014)
        elif site not in {"seal_gate", "wudang_sanqing"} and (x, y) not in feature_cells and (not river or y < 7):
            if randomizer.random() < (.55 if site == "pine_slope" else .23):
                pine(x + .5, y + .5, randomizer.uniform(.72, 1.2))
            elif randomizer.random() < .51:
                pebble("碎石", stone, (x + .47, y + .52, .095), (.25, .23, .14))

for gate in layout["exits"]:
    x, y = gate["tile"]["x"], gate["tile"]["y"]
    if x in (0, width - 1) or y in (0, height - 1):
        dx, dy = {"NORTH": (0, -1), "EAST": (1, 0), "SOUTH": (0, 1), "WEST": (-1, 0)}[gate["direction"]]
        surface("步道", path, min(x + dx, x + 2 * dx), min(y + dy, y + 2 * dy),
                max(x + dx, x + 2 * dx) + 1, max(y + dy, y + 2 * dy) + 1, .014)

occluders.update({"松冠", "窑壁", "亭顶", "亭柱", "关墙", "望台"})
if site == "wudang_sanqing":
    occluders.update({"殿身", "殿柱", "殿额梁", "道观青瓦", "瓦楞", "青瓦正脊"})
    sanqing_court()
if site == "old_kiln":
    for level in range(6):
        span = 1.64 - level * .19
        for x in (-.31, .31):
            block_at("窑壁", brick, 3.72 + x * span, 3.66, .13 + level * .18, (span * .53, .87, .18))
    block_at("窑顶", stone, 3.72, 3.66, 1.22, (.46, .61, .22))
    block_at("木箱", wood, 2.5, 4.5, .20, (.70, .46, .40))
    block_at("箱盖", board, 2.5, 4.5, .41, (.74, .51, .09))
    block_at("刻石", stone, 5.5, 1.69, .27, (.53, .36, .54))
elif site == "river_wharf":
    for x in (4.65, 5.38, 6.12):
        block_at("石栏", stone, x, 7.12, .19, (.14, .15, .55))
    block_at("石栏", stone, 5.38, 7.12, .35, (1.66, .16, .11))
    for i in range(3):
        block_at("下水阶", stone, 8.5, 7.04 + i * .19, .029 - i * .055, (.76, .22, .12))
    block_at("缆桩", wood, 2.5, 3.66, .30, (.27, .26, .60))
    for i in range(3):
        block_at("缆绳", board, 2.5, 3.66, .35 + i * .041, (.31, .30, .027))
elif site == "bridge_pavilion":
    pavilion(5.54, 1.49, 2.08, .83, 1.24)
    block_at("亭座刻字", stone, 5.5, 2.47, .27, (.67, .51, .54))
elif site == "pine_slope":
    pavilion(3.62, 1.49, 1.65, .84, 1.03)
    for i in range(3):
        block_at("松亭石阶", stone, 3.5, 2.85 - i * .21, .02 + i * .061, (.76, .24, .15))
elif site == "herb_slope":
    for x in (2.16, 2.84):
        block_at("晒架", wood, x, 4.5, .26, (.085, .42, .52))
    block_at("晒架", board, 2.5, 4.5, .54, (.77, .47, .08))
    for j in range(4):
        for i in range(7):
            pebble("晒药", herb, (2.21 + i * .09, 4.34 + j * .10, .60), (.09, .07, .045), segments=5)
    for x in (3.22, 3.52, 3.82, 4.12, 4.42, 4.72):
        for y in (4.26, 4.61):
            pebble("药畦", leaves[1], (x, y, .13), (.14, .14, .16), segments=6)
    block_at("界碑", stone, 6.5, 2.48, .31, (.44, .35, .62))
elif site == "old_pass":
    for x in (3.65, 6.35):
        block_at("关墙", stone, x, .49, .70, (1.85, .82, 1.4))
    block_at("关墙", stone, 5, .49, 1.30, (.95, .81, .22))
    block_at("旧关门板", wood, 5, .47, .51, (.89, .19, 1.05))
    block_at("验印石台", stone, 3.5, 1.62, .15, (.60, .48, .30))
    block_at("验印石台", stone, 3.5, 1.62, .33, (.76, .54, .12))
    block_at("验印拓板", board, 3.5, 1.67, .406, (.42, .28, .03))
    for x in (3.39, 3.50, 3.61):
        for y in (1.61, 1.72):
            block_at("验印拓板", wood, x, y, .427, (.068, .066, .025))
    block_at("关簿木案", wood, 7.5, 1.62, .22, (.61, .55, .44))
    block_at("关簿木案", board, 7.5, 1.62, .46, (.79, .57, .11))
    block_at("关簿", herb, 7.50, 1.65, .535, (.36, .27, .04))
    pavilion(8.55, 4.49, 1.58, .76, 1.18)
elif site == "seal_gate":
    for x in range(9):
        block_at("关墙", stone, x + .5, 1.42, .42, (.98, .48, .84))
    for side in (.72, 8.28):
        for y in (2.55, 3.55, 4.55, 5.55):
            block_at("关墙", stone, side, y, .42, (.46, .98, .84))
    for x in (3.10, 5.90):
        block_at("钟座", stone, x, 1.96, .18, (.64, .72, .36))
        block_at("钟架", wood, x, 1.96, .68, (.11, .16, .73))
        pebble("铜钟", herb, (x, 2.04, .82), (.27, .25, .30), segments=12)
    block_at("试艺石台", stone, 4.5, 2.5, .10, (.73, .62, .20))
    for x in (3.36, 5.64):
        block_at("关门柱", wood, x, 7.25, .55, (.26, .35, 1.10))
        block_at("关门柱", stone, x, 7.25, .13, (.43, .45, .26))
        block_at("关门柱帽", roof, x, 7.25, 1.12, (.36, .43, .14))
    for x, y, tree_height in ((-.26, 2.17, 1.30), (.15, 6.2, 1.08), (8.92, 2.46, 1.14), (8.59, 6.26, 1.38)):
        pine(x, y, tree_height)
    for x, y in ((2.42, 5.60), (6.58, 5.60), (2.42, 3.43), (6.58, 3.43)):
        block_at("石板嵌条", wood, x, y, .018, (.06, .68, .006))

emit_meshes(scene, {"窑壁": .022, "亭座": .035, "河岸": .016, "石栏": .018, "验印石台": .026})
bake_map(output, site, width, height, samples=16 if site == "wudang_sanqing" else None)
