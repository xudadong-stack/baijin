"""Bake the outdoor town maps from the approved Blender style."""

import json
import math
import random
import sys
from pathlib import Path

import bpy

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.dont_write_bytecode = True
from bake_support import add_faces, bake_map, beam, block, emit_meshes, meshes, occluders, paint, pebble, sky_plane, swatches


WORK = Path(sys.argv[sys.argv.index("--") + 1]).resolve()
SITE = json.loads((WORK / "site_geometry.json").read_text(encoding="utf-8"))
WEST = SITE["id"] == "town"
RNG = random.Random(73)

bpy.ops.wm.read_factory_settings(use_empty=True)
scene = bpy.context.scene


earth = paint("暖土与薄草地", "789653", mottling="C8B780", scale=0.89, relief=0.12)
road = paint("灰米夯土", "B7A789", mottling="D0BC96", scale=6, relief=0.13)
pavers = swatches("风化石板", "C6BEA2 B7AF97 BDB59F C9BD9E AEA990 D0C4A7")
stones = swatches("青灰河堤", "90968C A3A698 929F96 A8AAA0 B2B0A2")
wet_stone = paint("临水暗石", "425E59", mottling="77877C", scale=10, relief=0.22)
water = paint("河水青蓝", "246C86", 0.25, "54A6AF", scale=2.7, relief=0.13)
glint = paint("碎水光", "72ABAE", 0.36)
wood = paint("暖棕旧木", "563B31", mottling="9A603F", scale=9, relief=0.18)
wood_light = paint("木构受光面", "A46642", mottling="CC9060", scale=9)
dark = paint("檐下与室内", "292B21")
plaster = paint("暖白灰泥", "CBB597", mottling="EEE0B9", scale=7, relief=0.13)
plaster_edge = paint("灰泥墙脚", "A7A48D", mottling="C5B9A0", scale=10)
teal_roof = swatches("松青陶瓦", "244B51 2C565A 326066 40717A 4C7E82", 0.56)
slate_roof = swatches("黛青陶瓦", "343F4A 3F505C 4B606D 586D78 657681", 0.66)
roof_trim = paint("瓦当与灰脊", "607579", 0.66)
greens = swatches("灌木与树冠", "304F38 416843 537F4C 619555 7BA458 8FB75F")
olive = swatches("细草", "677C44 7D984C 8CA755 A1B15B")
terracotta = paint("棕红陶罐", "A96045", 0.52)
tan = paint("箩筐与井绳", "B18A55", mottling="D0A875", scale=14)
cloth = swatches("街边布料", "E8D7A8 527D86 AB775A C9A56F")
red = paint("少量灯笼朱红", "B94432", 0.55, "DA6940", 6)
gold = paint("灯笼木口", "D9A85D", 0.55)


sky_plane("地表", SITE["ground"], 0, earth)
sky_plane("连续河面", SITE["water"], -0.27, water)
sky_plane("沿河压顶石", SITE["bank"], 0.022, stones[1])
sky_plane("通行石路", SITE["roads"], 0.026, road)

for paving in SITE["pavers"]:
    n = len(paving)
    z = RNG.uniform(.042, .056)
    points = [(x, y, .026) for x, y in paving] + [(x, y, z) for x, y in paving]
    faces = [tuple(range(n, 2 * n))]
    for i in range(n):
        j = (i + 1) % n
        faces.append((i, j, j + n, i + n))
    add_faces("路面石片", RNG.choice(pavers), points, faces)

for ring in SITE["river_edges"]:
    carry = 0.10
    for (a, b) in zip(ring, ring[1:]):
        x, y = a
        u, v = b
        dx, dy = u - x, v - y
        length = math.hypot(dx, dy)
        if length < 0.002:
            continue
        add_faces("河岸立面", wet_stone, [(x, y, -0.39), (u, v, -0.39), (u, v, 0.022), (x, y, 0.022)], [(0, 1, 2, 3)])
        while carry < length:
            px, py = x + carry / length * dx, y + carry / length * dy
            angle = math.atan2(dy, dx)
            block("浅灰堤石", RNG.choice(stones), (px, py, 0.018),
                  (RNG.uniform(0.16, 0.23), 0.11, 0.079), angle + RNG.uniform(-0.10, 0.10))
            if RNG.random() < 0.29:
                pebble("低水位石", RNG.choice(stones), (px, py, -0.18), (0.085, 0.075, 0.044))
            carry += RNG.uniform(0.22, 0.28)
        carry -= length


def bridge(x, y, kind):
    name = f"石桥 {x} {y}"
    railing = f"{name} 桥栏"
    occluders.add(railing)
    cx, cy = x + 0.5, y + 0.5

    def pos(u, v, z):
        return (cx + u, cy + v, z) if kind == "v" else (cx + v, cy + u, z)

    def height(v):
        return 0.033 + 0.155 * max(0, 1 - (v / 0.62) ** 2)

    count = 10
    points = []
    for i in range(count + 1):
        t = (i / count - 0.5) * 1.34
        for u, lift in [(-0.47, 0), (0.47, 0), (0.47, -0.135), (-0.47, -0.135)]:
            points.append(pos(u, t, height(t) + lift))
    faces = [(0, 1, 2, 3), tuple(range(4 * count + 3, 4 * count - 1, -1))]
    for i in range(count):
        for j in range(4):
            a, b = 4 * i + j, 4 * i + (j + 1) % 4
            faces.append((a, b, b + 4, a + 4))
    add_faces(name, stones[0], points, faces)
    for i in range(9):
        t = (i - 4) * 0.145
        for u in [-0.30, 0.0, 0.30]:
            block(name, RNG.choice(pavers), pos(u, t, height(t) + 0.015),
                  (0.286, 0.131, 0.032), 0 if kind == "v" else math.pi / 2)
    for u in (-0.42, 0.42):
        for v in (-0.52, 0, 0.52):
            z = height(v)
            block(railing, stones[2], pos(u, v, z + 0.052), (0.123, 0.123, 0.12))
            block(railing, wood, pos(u, v, z + 0.175), (0.086, 0.086, 0.255))
            block(railing, wood_light, pos(u, v, z + 0.311), (0.103, 0.103, 0.045))
        for a, b in [(-0.52, 0), (0, 0.52)]:
            for level in (0.17, 0.271):
                beam(railing, wood, pos(u, a, height(a) + level), pos(u, b, height(b) + level), 0.026, 4)


for y, row in enumerate(SITE["terrain"]):
    for x, kind in enumerate(row):
        if kind in "hv":
            bridge(x, y, kind)
        if kind == "w" and RNG.random() < 0.79:
            for _ in range(RNG.randint(1, 3)):
                a, b = x + 0.50 + RNG.uniform(-.15, .15), y + .50 + RNG.uniform(-.19, .19)
                span = RNG.uniform(0.105, 0.27)
                add_faces("水面碎光", glint, [(a, b, -0.266), (a + span * .5, b - .009, -0.266),
                                             (a + span, b + .005, -0.266), (a + span * .4, b + .009, -0.266)], [(0, 1, 2, 3)])


def house(group, x, y, width, depth, wall, palette, door=0, opening=.22):
    occluders.add(group)
    front = depth / 2
    half = width / 2

    def pos(u, v, z):
        return x + u, y + v, z

    def piece(mat, u, v, z, w, d, h):
        block(group, mat, pos(u, v, z), (w, d, h))

    piece(plaster_edge, 0, 0, 0.079, width + 0.045, depth + 0.045, .16)
    piece(dark, door, front - .094, .38, 2 * opening + .02, .023, .66)
    for a, b in [(-half, door - opening), (door + opening, half)]:
        piece(plaster, (a + b) / 2, front - .045, wall / 2, b - a, .09, wall)
    piece(plaster, door, front - .045, wall - (wall - .70) / 2, 2 * opening, .09, wall - .70)
    piece(plaster, 0, -front + .045, wall / 2, width, .09, wall)
    for u in (-half + .045, half - .045):
        piece(plaster, u, 0, wall / 2, .09, depth, wall)
        piece(wood, u, front + .004, wall / 2, .083, .083, wall)
        piece(wood, u, -front - .004, wall / 2, .083, .083, wall)
    for u in (door - opening, door + opening):
        piece(wood_light, u, front + .025, .389, .055, .09, .67)
    piece(wood, door, front + .029, .739, 2 * opening + .07, .097, .084)
    piece(wood, door, front - .068, .387, .16, .032, .61)
    piece(stones[2], door, front + .102, .044, 2 * opening + .13, .22, .086)
    piece(stones[3], door, front + .14, .019, 2 * opening + .19, .26, .034)
    piece(wood, 0, front, wall - .06, width + .124, .13, .112)
    piece(wood_light, 0, front + .059, wall - .07, width + .145, .028, .035)
    for u in (-half * .64, half * .64):
        if abs(u - door) > .34:
            piece(dark, u, front + .012, .56, .31, .032, .272)
            for du in (-.132, -.068, 0, .068, .132):
                piece(wood_light, u + du, front + .038, .56, .023, .033, .269)
            for z in (.435, .51, .61, .685):
                piece(wood_light, u, front + .04, z, .286, .035, .021)
            piece(wood, u, front + .054, .415, .336, .069, .037)
        if wall > 1.25:
            piece(dark, u, front + .006, 1.125, .43, .035, .42)
            for j in range(7):
                piece(wood_light, u + (j - 3) * .06, front + .036, 1.125, .025, .035, .42)
            for z in (.915, 1.125, 1.335):
                piece(wood, u, front + .042, z, .47, .052, .045)
            piece(wood_light, u, front + .105, .87, .53, .255, .09)
    if wall > 1.25:
        piece(wood, 0, front + .030, .839, width + .08, .16, .081)
    for flank in (-1, 1):
        u = flank * (half + .010)
        piece(wood, u, 0, .57, .026, .32, .30)
        for v in [-.102, 0, .102]:
            piece(wood_light, u + flank * .02, v, .57, .027, .023, .25)
        points = [pos(u, -front, wall - .02), pos(u, front, wall - .02)]
        for i in range(9):
            v = front * (1 - i / 4)
            points.append(pos(u, v, wall + .058 + .46 * (1 - abs(v) / front) ** 1.5))
        add_faces(group, plaster, points, [tuple(range(len(points)))])

    tile_cols = max(11, round(width / .095))
    rows = 9
    across = tile_cols * 6
    eaves = front + .155
    wide = half + .17

    def roofpoint(u, t, sign, ripple=0):
        hip = .84 + .16 * t
        curve = wall + .055 + .52 * (1 - t) ** 1.50 + .14 * abs(u) ** 7 * t ** 2
        return pos(u * wide * hip, sign * eaves * t, curve + ripple)

    for sign in (-1, 1):
        for j in range(rows):
            t0, t1 = j / rows, (j + 1) / rows
            for i in range(across):
                u0, u1 = (i / across - .5) * 2, ((i + 1) / across - .5) * 2
                c0 = .043 * (0.5 - 0.5 * math.cos(math.tau * i / 6)) ** 1.2
                c1 = .043 * (0.5 - 0.5 * math.cos(math.tau * (i + 1) / 6)) ** 1.2
                m = palette[min(4, min(i % 6, 6 - i % 6) + RNG.choice((0, 0, 1)))]
                add_faces(group, m, [roofpoint(u0, t0, sign, c0), roofpoint(u1, t0, sign, c1),
                                     roofpoint(u1, t1, sign, c1), roofpoint(u0, t1, sign, c0)], [(0, 1, 2, 3)])
        for a in range(16):
            u0, u1 = (a / 16 - .5) * 2, ((a + 1) / 16 - .5) * 2
            beam(group, roof_trim, roofpoint(u0, 1, sign), roofpoint(u1, 1, sign), .038)
        for u in (-1, 1):
            for j in range(rows):
                beam(group, palette[3], roofpoint(u, j / rows, sign), roofpoint(u, (j + 1) / rows, sign), .048)
    ridge = wall + .613
    beam(group, roof_trim, pos(-wide * .89, 0, ridge), pos(wide * .89, 0, ridge), .064)
    for sign in (-1, 1):
        beam(group, roof_trim, pos(sign * wide * .83, 0, ridge),
             pos(sign * wide * .97, 0, ridge + .093), .055, taper=.53)
        beam(group, dark, pos(sign * half, 0, ridge - .065),
             pos(sign * half, 0, wall - .01), .038)


if WEST:
    house("主角家", 5.92, 5.02, 1.68, 1.42, 1.03, teal_roof, door=.53)
    block("家门东侧石阶", pavers[2], (6.82, 5.73, .026), (.33, .36, .052))
    house("老婆婆家", 2.83, 6.88, 1.68, 1.34, .91, slate_roof, door=-.32)
    house("裁缝店", 11.70, 5.78, 1.83, 1.42, 1.48, teal_roof, door=-.20)
    house("豆腐店", 16.19, 2.88, 1.86, 1.52, 1.02, slate_roof, door=.30)
else:
    house("武馆", 5.17, 4.35, 3.50, 2.14, 1.42, teal_roof, door=.33, opening=.34)
    house("衙门", 15.01, 7.30, 3.62, 2.42, 1.65, teal_roof, door=.49, opening=.38)
    house("村长家", 13.24, 1.83, 1.95, 1.30, 1.09, slate_roof, door=.26)


def jar(group, x, y, scale=1, material=terracotta):
    pebble(group, material, (x, y, .16 * scale), (.14 * scale, .14 * scale, .155 * scale))
    beam(group, material, (x, y, .258 * scale), (x, y, .315 * scale), .083 * scale, 12)
    beam(group, dark, (x, y, .315 * scale), (x, y, .318 * scale), .065 * scale, 12)


def well(x, y, name):
    occluders.add(name)
    beam(name, water, (x, y, .064), (x, y, .071), .276, 22)
    for row in range(3):
        for j in range(12):
            theta = (j + row * .5) * math.tau / 12
            radius = .324
            block(name, RNG.choice(stones), (x + radius * math.cos(theta), y + radius * math.sin(theta), .052 + row * .092),
                  (.114, .171, .085), theta)
    for j in range(15):
        theta = j * math.tau / 15
        block(name, RNG.choice(stones), (x + .324 * math.cos(theta), y + .324 * math.sin(theta), .287),
              (.148, .139, .075), theta)
    for side in (-1, 1):
        beam(name, wood, (x + side * .38, y - .12, 0), (x + side * .38, y - .12, .80), .045, 4)
        beam(name, wood_light, (x + side * .38, y - .12, .47), (x + side * .20, y - .12, .78), .027, 4)
    beam(name, wood, (x - .48, y - .12, .80), (x + .48, y - .12, .80), .061, 4)
    beam(name, tan, (x, y - .06, .795), (x, y - .06, .235), .012)
    jar(name, x + .46, y + .18, .72, tan)


def lettering(text, pos, size, font, palette=dark):
    curve = bpy.data.curves.new(text, "FONT")
    curve.font = font
    curve.body = text
    curve.align_x = "CENTER"
    curve.align_y = "CENTER"
    curve.space_line = .91
    curve.size = size
    curve.materials.append(palette)
    obj = bpy.data.objects.new(text, curve)
    obj.location = (pos[0], -pos[1], pos[2])
    obj.rotation_euler[0] = math.pi / 2
    obj.pass_index = 1
    scene.collection.objects.link(obj)
    bpy.context.view_layer.objects.active = obj
    obj.select_set(True)
    bpy.ops.object.convert(target="MESH")
    obj.select_set(False)


font = bpy.data.fonts.load(sys.argv[sys.argv.index("--") + 2])
if WEST:
    well(5.5, 7.48, "南井 · 取水点南侧")
    well(8.5, 3.48, "北井")
    for text, x, y in [("南\n井", 5.15, 7.96), ("缝\n坊", 10.7, 6.63), ("豆\n腐", 17.25, 3.78)]:
        group = f"木牌 {x}"
        occluders.add(group)
        block(group, wood, (x, y, .229), (.063, .053, .46))
        block(group, wood_light, (x, y + .038, .42), (.225, .046, .306))
        lettering(text, (x, y + .063, .422), .113, font)
else:
    for kind, x, y, z in [("HALL", 5.5, 5.47, .88), ("COURTHOUSE_GATE", 15.5, 8.56, .92)]:
        prop = next(prop for prop in SITE["scenery"] if prop["kind"] == kind)
        group = f"匾额 {kind}"
        occluders.add(group)
        block(group, wood_light, (x, y, z), (1.05, .12, .29))
        block(group, wood, (x, y + .064, z), (.97, .025, .215))
        lettering(prop["inscription"], (x, y + .078, z), .144, font, cloth[0])


def canopy(x, y, group, accent):
    occluders.add(group)
    for dx in (-.46, .46):
        for dy in (-.19, .20):
            beam(group, wood, (x + dx, y + dy, 0), (x + dx, y + dy, .70 - .34 * dy), .034, 4)
    for i in range(8):
        a, b = x - .52 + i * .13, x - .52 + (i + 1) * .13
        add_faces(group, cloth[accent if i % 2 else 0],
                  [(a, y - .24, .83), (b, y - .24, .83), (b, y + .28, .63), (a, y + .28, .63)], [(0, 1, 2, 3)])
        add_faces(group, cloth[accent if i % 2 else 0],
                  [(a, y + .28, .631), (b, y + .28, .631), (b, y + .29, .53), (a, y + .29, .53)], [(0, 1, 2, 3)])
    block(group, wood_light, (x, y + .05, .30), (.85, .38, .083))
    for i, c in enumerate((2, 0, 1)):
        block(group, cloth[c], (x - .27 + i * .25, y + .08, .381), (.21, .28, .076), .07 * i)


if WEST:
    canopy(12.49, 6.62, "裁缝店布棚", 1)
    for x, y, s in [(5.11, 5.76, .97), (5.37, 5.8, .69), (6.87, 5.81, .65), (3.52, 7.73, .94),
                    (2.08, 7.8, .72), (10.89, 6.54, .71), (16.83, 3.68, .89)]:
        jar("门边陶器", x, y, s)
    block("豆腐店灶台", stones[0], (15.14, 3.79, .155), (.42, .36, .31))
    pebble("豆腐店铁锅", dark, (15.14, 3.79, .327), (.18, .14, .064))
    block("豆腐店长案", wood_light, (15.59, 3.77, .26), (.50, .28, .10))
    for x in (15.44, 15.61, 15.75):
        block("豆腐店长案", cloth[0], (x, 3.75, .349), (.12, .14, .074))
else:
    canopy(12.48, 8.56, "药摊布棚", 2)
    for x, y in [(12.12, 8.39), (12.76, 8.43), (14.52, 8.57), (16.36, 8.55), (13.93, 2.58)]:
        jar("门边陶器", x, y, .84)
    for x in (3.91, 4.23, 4.53):
        beam("武馆练功木桩", wood_light, (x, 5.69, .01), (x, 5.69, .73), .06, 9)
        beam("武馆练功木桩", wood, (x - .15, 5.69, .50), (x + .15, 5.69, .50), .025, 7)
    occluders.add("武馆练功木桩")

lanterns = [(11.04, 6.53, .98), (12.23, 6.51, .98), (16.73, 3.71, .66)] if WEST else [
    (14.13, 8.60, 1.14), (16.55, 8.60, 1.14), (13.85, 2.53, .76),
]
occluders.add("暖红灯笼")
for x, y, z in lanterns:
    pebble("暖红灯笼", red, (x, y, z), (.095, .092, .118), 12)
    beam("暖红灯笼", gold, (x, y, z + .091), (x, y, z + .126), .063, 10)
    beam("暖红灯笼", wood, (x, y, z + .126), (x, y, z + .29), .009, 6)
    beam("暖红灯笼", red, (x, y, z - .098), (x, y, z - .184), .018, 8, taper=.57)

def tree(group, x, y, scale):
    occluders.add(group)
    def pos(dx, dy, z):
        return x + scale * dx, y + scale * dy, z * scale

    beam(group, wood, pos(0, 0, 0), pos(-.058, .043, .79), .117 * scale, 9, taper=.56)
    for dx, dy, z, s in [(-.35, .05, .86, .42), (.27, .03, .90, .43), (-.08, -.27, .88, .43),
                         (.07, .24, 1.01, .39), (-.12, .03, 1.22, .46), (.30, -.16, 1.11, .33)]:
        beam(group, wood, pos(-.04, .02, .48), pos(dx, dy, z), .048 * scale, 7, taper=.30)
        for i in range(5):
            t = RNG.uniform(0, math.tau)
            jitter = RNG.uniform(.05, .18)
            rr = s * scale * RNG.uniform(.44, .73)
            pebble(group, greens[RNG.randint(1, 5)],
                   pos(dx + math.cos(t) * jitter, dy + math.sin(t) * jitter, z + RNG.uniform(-.07, .18)),
                   (rr, rr * RNG.uniform(.78, 1.10), rr * .73), 9)


for prop in SITE["scenery"]:
    kind = prop["kind"]
    x, y = prop["x"], prop["y"]
    if kind == "TREE":
        tree("树冠与枝干", x, y - .34, .55 + .38 * prop["width"])
    elif kind in {"MEADOW_GRASS", "REEDS", "BUSH"}:
        for i in range(RNG.randint(7, 16)):
            dx, dy = RNG.gauss(0, prop["width"] * .18), RNG.gauss(0, .071)
            h = RNG.uniform(.065, .26) * (1.6 if kind == "REEDS" else 1)
            root = (x + dx, y - .09 + dy, .01)
            add_faces("浅草与芦苇", RNG.choice(olive), [root, (root[0] + .037, root[1], .01),
                      (root[0] + RNG.uniform(-.065, .065), root[1] + RNG.uniform(-.07, .07), h)], [(0, 1, 2)])
        if kind == "BUSH":
            r = prop["width"] * .36
            for j in range(6):
                pebble("沿墙矮灌木", greens[RNG.randint(1, 4)],
                       (x + RNG.uniform(-r, r), y - .12 + RNG.uniform(-r, r), r * .56),
                       (r * .65, r * .62, r * .73))
    elif kind == "VEGETABLE_PATCH":
        w, h = prop["width"], prop["height"]
        block("南街菜畦", road, (x, y - h * .39, .014), (w, h * .70, .034))
        for row in range(2):
            for i in range(round(w * 4)):
                tx, ty = x - w * .43 + i * .237, y - .24 - row * .32
                for j in range(4):
                    t = j * math.tau / 4
                    pebble("南街菜畦", RNG.choice(greens[2:]),
                           (tx + math.cos(t) * .039, ty + math.sin(t) * .039, .076),
                           (.073, .058, RNG.uniform(.036, .063)), 7)
    elif kind in {"WALL_H", "WALL_V"}:
        vertical = kind == "WALL_V"
        occluders.add("外围石墙")
        width = prop["width"]
        length = prop.get("height", 1.04) if vertical else width
        inset = .22 if WEST and vertical else 0
        wall_height = (.55 if WEST else .66)
        for i in range(3):
            delta = (i - 1) * length / 3
            block("外围石墙", RNG.choice(stones), (x if vertical else x + delta, y - inset + (delta if vertical else 0), wall_height / 2),
                  (.20, length / 3, wall_height) if vertical else (length / 3, .20, wall_height))
        block("外围石墙", slate_roof[2], (x, y - inset, wall_height + .024),
              (.26, length, .071) if vertical else (length, .26, .071))
    elif kind == "WALL_POST":
        height = prop.get("height", .65) + .18
        block("外围石墙", stones[2], (x, y, height / 2), (.32, .32, height))
        block("外围石墙", slate_roof[2], (x, y, height), (.40, .40, .096))
    elif kind in {"BASKET", "HARVEST_BASKET", "WASHBASKET", "FLOWER_POT"}:
        jar("门边器物", x, y - .18, prop["width"] * 1.35, tan if kind != "FLOWER_POT" else terracotta)
    elif kind in {"TRUNK", "BENCH", "HANDCART"}:
        w = prop["width"]
        block("街边木器", wood_light, (x, y - .17, .19), (w * .83, w * .48, .21))
        for side in (-1, 1):
            block("街边木器", wood, (x + side * w * .31, y - .17, .067), (.07, .13, .134))
    elif kind == "WOODSHED":
        house("柴棚", x, y - .35, 1.01, .61, .79, slate_roof)
    elif kind == "GRAIN_MAT":
        h = prop["height"]
        block("晒粮席", tan, (x, y - h * .50, .023), (prop["width"], h, .044))

for x, y in SITE["grass"]:
    scale = RNG.uniform(.035, .109)
    for i in range(5):
        angle = RNG.uniform(0, math.tau)
        dx, dy = math.cos(angle), math.sin(angle)
        tip = (x + scale * dx, y + scale * dy, scale * RNG.uniform(.64, 1.35))
        add_faces("地表点缀草簇", RNG.choice(olive),
                  [(x + .025 * dy, y - .025 * dx, .006), (x - .013 * dy, y + .013 * dx, .006), tip], [(0, 1, 2)])


bevel_widths = {"路面石片": .027, "浅灰堤石": .025, "外围石墙": .02, "门边陶器": .008}
bevel_widths.update({group: .021 for group in meshes if group.startswith("石桥")})
emit_meshes(scene, bevel_widths)
bake_map(WORK, SITE["id"], len(SITE["terrain"][0]), len(SITE["terrain"]))
