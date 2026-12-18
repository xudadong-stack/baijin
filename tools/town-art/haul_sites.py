"""Bake the four outdoor maps on the stone-delivery route from their packaged grids."""

import json
import random
import sys
from pathlib import Path

import bpy

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))
sys.dont_write_bytecode = True
from bake_support import bake_map, beam, block, emit_meshes, occluders, paint, pebble, sky_plane


site, output = sys.argv[sys.argv.index("--") + 1:]
output = Path(output).resolve()
output.mkdir(parents=True, exist_ok=True)
content = json.loads((TOOLS.parents[1] / "app/src/main/assets/content/sample.json").read_text(encoding="utf-8"))
layout = next(scene for scene in content["scenes"] if scene["id"] == site)
terrain = layout["terrain"]
width, height = len(terrain[0]), len(terrain)
randomizer = random.Random(site)

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene
scene.render.threads_mode = "FIXED"
scene.render.threads = 6

grass = paint("暖土和短草", "819451", mottling="B6AE71", scale=1.4, relief=.13)
path = paint("乡间夯土", "B3A07E", mottling="CFBA91", scale=5.5, relief=.10)
stone = paint("采石场石壁", "817F71", mottling="ADA898", scale=2.1, relief=.21)
cut_stone = paint("已拣石料", "A29D8A", mottling="C0BBAC", scale=5, relief=.11)
mud = paint("工地开挖面", "71634E", mottling="918067", scale=5, relief=.16)
water = paint("田埂水渠", "386E7F", .32, "6396A1", 2.1, .1)
wood = paint("旧木梁", "5D4332", mottling="946240", scale=6)
wood_lit = paint("板面", "987047", mottling="B7925E", scale=9)
tile = paint("旧青瓦", "445658", mottling="657274", scale=6)
leaves = [paint("树冠", color, mottling="7D985B", scale=7) for color in ("4C6944", "587B4C", "6B864F")]
reeds = paint("田边芦苇", "A39256", mottling="C0AB71", scale=8)


def surface(group, material, x0, y0, x1, y1, z):
    a, b, c, d = (x0, y0), (x1, y0), (x1, y1), (x0, y1)
    sky_plane(group, [(a,b,c),(a,c,d)], z, material)


def ground_block(group, material, x, y, z, size):
    block(group, material, (x, y, z), size)


def timber(group, material, a, b, radius):
    beam(group, material, a, b, radius)


def spread_tree(x, y, height_scale):
    height = 1.25 * height_scale
    timber("树木", wood, (x,y,0), (x+.08,y+.04,height), .09 * height_scale)
    for offset_x, offset_y, offset_z in ((-.26,0,.03),(.22,.06,.12),(0,-.19,.22)):
        pebble("树冠", randomizer.choice(leaves), (x+offset_x,y+offset_y,height+offset_z),
               (.37*height_scale,.33*height_scale,.36*height_scale))


def canopy(group, cx, cy, span, depth, height):
    for dx in (-span/2+.12, span/2-.12):
        for dy in (-depth/2+.12, depth/2-.12):
            ground_block(group, wood, cx+dx,cy+dy,height/2,(.115,.115,height))
    for n in range(14):
        x = cx - span / 2 + span * (n + .5) / 14
        ground_block(group, tile if n % 2 else stone, x,cy,height+.11,
                     (span/14+.012,depth,.13))
    ground_block(group, wood_lit, cx,cy,height-.03,(span+.055,depth+.04,.1))


if site == "east_fields":
    surface("河西岸", grass, -10,-11,8.23,height+11,0)
    surface("河东岸", grass, 8.77,-11,width+10,height+11,0)
    surface("田埂水渠", water, 8.23,-11,8.77,height+11,-.12)
    for x in (8.18,8.82):
        ground_block("渠岸", stone, x,height/2,.015,(.10,height+22,.14))
else:
    surface("场地", grass, -10,-11,width+10,height+11,0)

for y, row in enumerate(terrain):
    for x, kind in enumerate(row):
        if kind == "r":
            x0 = x if x > 0 and row[x-1] in "rh" else x+.04
            x1 = x+1 if x+1 < width and row[x+1] in "rh" else x+.96
            y0 = y if y > 0 and terrain[y-1][x]=="r" else y+.08
            y1 = y+1 if y+1 < height and terrain[y+1][x]=="r" else y+.92
            surface("道路", path, x0,y0,x1,y1,.016)
        if kind == "." and site in ("east_fields","south_road") and randomizer.random() < .17:
            if site != "east_fields" or abs(x-8)>1:
                if site != "south_road" or (x,y) not in {(7,2),(7,3),(6,2)}:
                    spread_tree(x+.45,y+.44,randomizer.uniform(.59,.89))
        if kind == "." and randomizer.random() < .42:
            pebble("田边碎石", cut_stone, (x+.27,y+.31,.035),(.12,.08,.05),segments=6)

for exit in layout["exits"]:
    x,y = exit["tile"]["x"]+.5,exit["tile"]["y"]+.5
    if x in (.5,width-.5) or y in (.5,height-.5):
        dx,dy = {"NORTH":(0,-1),"SOUTH":(0,1),"EAST":(1,0),"WEST":(-1,0)}[exit["direction"]]
        if dx != 0:
            a,b = sorted((x+.46*dx,x+2.4*dx))
            surface("道路",path,a,y-.42,b,y+.42,.016)
        else:
            a,b = sorted((y+.42*dy,y+2.4*dy))
            surface("道路",path,x-.46,a,x+.46,b,.016)

occluders.update({"树冠","采石岩面","领料棚","木桥栏杆","凉棚","验料架"})
if site == "east_fields":
    # The bench faces the field road. Keep the two bays and the quarry turn clear.
    canopy("凉棚",5.5,2.52,1.92,.97,1.16)
    ground_block("凉棚坐凳",wood_lit,5.5,2.69,.22,(1.12,.30,.21))
    for x,y in ((4.19,3.35),(4.47,3.62)):
        ground_block("卸担木箱",wood_lit,x,y,.17,(.34,.31,.32))
        for offset in (-.10,.10):
            ground_block("木箱扎带",wood,x+offset,y,.18,(.036,.33,.34))
    for i in range(9):
        ground_block("田埂木桥", wood_lit,7.93+i*.14,4.5,.085,(.13,.89,.12))
    for y in (4.08,4.92):
        timber("木桥栏杆",wood,(7.85,y,.36),(9.13,y,.36),.045)
        for x in (7.91,8.48,9.06):
            timber("木桥栏杆",wood,(x,y,.05),(x,y,.48),.047)
    for n in range(8):
        for m in range(4):
            x,y = 5.2+m*.28,6.1+n*.16
            pebble("作物", reeds, (x,y,.05),(.09,.05,.11),segments=5)
elif site == "south_road":
    canopy("凉棚",7.37,2.45,1.3,.86,.98)
    ground_block("凉棚坐凳", wood_lit,7.28,2.65,.21,(.66,.28,.21))
elif site == "quarry":
    canopy("领料棚",3.82,3.49,1.74,.88,1.28)
    for x,y in [(1,2),(2,1),(3,1),(4,1),(7,0),(8,1),(4,4),(2,0),(4,0),(1,3)]:
        for n in range(3):
            px,py = x+.27+n*.19,y+.35+n*.09
            pebble("采石岩面", stone, (px,py,.22+n*.08),(.25,.27,.29+n*.12))
    for bx,by in ((4.23,4.24),(4.65,4.68),(4.65,4.32)):
        ground_block("已拣石料",cut_stone,bx,by,.10,(.32,.27,.2))
else:
    surface("路基开挖",mud,3.12,3.19,4.92,4.84,.012)
    for x in (3.19,4.86):
        ground_block("护缘",stone,x,4.03,.11,(.2,1.6,.25))
    for x,y in ((6.12,4.2),(6.85,4.2),(6.12,4.8),(6.85,4.8)):
        ground_block("验料架",wood,x,y,.31,(.12,.12,.62))
    ground_block("验料架",wood_lit,6.49,4.5,.63,(.89,.73,.11))
    for x in (6.32,6.63):
        ground_block("待验石块",cut_stone,x,4.49,.76,(.22,.31,.17))

emit_meshes(scene, {"验料架":.018,"田埂木桥":.018,"已拣石料":.03})
bake_map(output,site,width,height)
