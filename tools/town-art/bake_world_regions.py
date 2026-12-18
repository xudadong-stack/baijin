"""Build editable, north-up Blender scenes and bake the Android exploration passes."""

import json
import math
import random
import sys
from pathlib import Path

import bpy

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.dont_write_bytecode = True
from bake_support import add_faces, bake_map, beam, block, emit_meshes, meshes, occluders, paint, pebble, sky_plane, swatches
from building_signs import place_building_signs
from overview_buildings import Exterior, materials
from world_atlas import neighbors, rectangle, region_bridges, region_paving
from world_region_details import BUILDINGS, PALETTES, WALKWAYS
from world_routes import TRANSIT, load_atlas, scene_id


def quad(name, mat, bounds, z):
    x0, y0, x1, y1 = bounds
    add_faces(name, mat, [(x0, y0, z), (x1, y0, z), (x1, y1, z), (x0, y1, z)], [(0, 1, 2, 3)])


def disk(name, mat, x, y, radius, z, count=16):
    points = [(x + radius * math.cos(i * math.tau / count),
               y + radius * math.sin(i * math.tau / count), z) for i in range(count)]
    add_faces(name, mat, points, [tuple(range(count))])


class Region:
    def __init__(self, data):
        self.data = data
        self.key = data["id"]
        self.width, self.height = data["size"]
        # Keep roads and model placement stable when walkability on bare ground changes.
        self.walk, _, self.roads = region_paving(data)
        self.bridge = region_bridges(data)
        self.water = set().union(*(rectangle(bounds) for bounds in data.get("water", [])))
        self.open = rectangle((0, 0, self.width, self.height)) - self.walk - self.water
        self.occupied = set()
        self.rng = random.Random("baijin-atlas-" + self.key)
        base, light, track, dust, cliff, shale, tree = PALETTES[self.key]
        self.ground = paint("缓坡地表", base, mottling=light, scale=.65, relief=.24)
        self.track = paint("通行面", track, mottling=dust, scale=6, relief=.19)
        self.cliff = paint("风蚀层岩", cliff, mottling=shale, scale=3, relief=.33)
        self.rubble = swatches("层岩断面", f"{cliff} {shale} {track}")
        self.leaves = swatches("本地植物", tree)
        self.water_material = paint("湾水与涧流", "2C6D83", .23, "79ABB1", 2.8, .14)
        self.foam = paint("破浪", "BCD9D2", .61)
        self.paving = swatches("路面砌石", f"{track} {dust} {shale}")
        self.palette = materials()
        self.palette["snow"] = swatches("覆雪木瓦", "BBCBD0 DCE5E2 D2DEDD E5EBE4")
        self.flower = swatches("山花", "CC7891 E5ACAE E9C36C E6D5B6")

    def footprint(self, x, y, w, d):
        return (
            {(u, v) for u in range(math.floor(x - w / 2), math.ceil(x + w / 2))
             for v in range(math.floor(y - d / 2), math.ceil(y + d / 2))}
        )

    def find_pad(self, x, y, w, d):
        shifts = sorted((dx * dx + dy * dy, dx, dy)
                        for dx in range(-8, 9) for dy in range(-8, 9) if dx * dx + dy * dy <= 64)
        for _, dx, dy in shifts:
            u, v = x + dx * .5, y + dy * .5
            area = self.footprint(u, v, w, d)
            if area <= self.open - self.occupied:
                self.occupied.update(area)
                return u, v
        raise ValueError(f"{self.key}: no room for a {w} × {d} building near ({x},{y})")

    def architecture(self):
        for name, x, y, width, depth, roof, walls, rise in BUILDINGS.get(self.key, []):
            x, y = self.find_pad(x, y, width, depth)
            building = Exterior(name, x, y, self.palette)
            height = 1.55 if width > 5.6 else 1.18
            base = .31 if self.key in ("shang", "snow", "wuzhi") else .16
            building.walls(width, depth, height, opening=min(1.28, width * .34), wall=walls, base=base)
            building.roof(roof, width + .42, depth + .35, height, rise, hip=.31 if width > 5.6 else .08)
            building.box("stone", (0, depth * .5 - .07, .08), (width * .42, .30, .16))
            building.box("shade", (0, depth * .5 + .045, height * .77), (min(width * .43, 1.8), .08, .25))
            for dx in (-width * .34, width * .34):
                building.lattice(dx, depth * .5 + .012, height * .55, .52, .38)
                building.box("metal", (dx * .80, depth * .5 + .025, height * .82), (.10, .11, .17))
            if width > 5.6:
                for dx in (-width * .42, -width * .23, width * .23, width * .42):
                    building.bar("red" if self.key == "wuzhi" else "wood",
                                 (dx, depth / 2 + .11, .17), (dx, depth / 2 + .11, height), .09)
            occluders.add(name)

    def surfaces(self, contours):
        quad("原野", self.ground, (-11, -11, self.width + 11, self.height + 11), -.18)
        shoreline = paint("浅滩青蓝", "5B9290", .34, "93B5A6", 4, .08)
        sky_plane("岸沿轮廓", contours["bank"], -.087, self.cliff)
        sky_plane("水边浅滩", contours["wash"], -.098, shoreline)
        sky_plane("连续水面", contours["water"], -.10, self.water_material)
        sky_plane("连片通行面", contours["walk"], .01, self.track)
        for x, y in sorted(self.water):
            if self.rng.random() < .23:
                start, shift = self.rng.uniform(.04, .65), self.rng.uniform(.1, .9)
                span = self.rng.uniform(.12, .30)
                add_faces("水面薄浪", self.foam, [(x + start, y + shift, -.097),
                          (x + start + span, y + shift + .006, -.097),
                          (x + start + span * .42, y + shift + .026, -.097)], [(0, 1, 2)])
        for x, y in sorted(self.walk - self.bridge):
            if WALKWAYS[self.key] == "stone" and (x, y) in self.roads:
                self.pavers(x, y)
        for _, _, gate, landing in self.data["ports"]:
            x, y = gate
            dx, dy = x - landing[0], y - landing[1]
            if 0 < x < self.width - 1 and 0 < y < self.height - 1:
                continue
            if (x, y) not in self.bridge:
                quad("外接引道", self.track,
                     (min(x, x + 5 * dx) + .09, min(y, y + 5 * dy) + .09,
                      max(x + 1, x + 5 * dx) - .09, max(y + 1, y + 5 * dy) - .09), .009)

    def pavers(self, x, y):
        for row in range(3):
            for column in range(2):
                a = x + .08 + column * .44 + (.025 if row % 2 else 0)
                b = y + .06 + row * .29
                inset = self.rng.uniform(.01, .04)
                mat = self.rng.choice(self.paving)
                quad("风化路石", mat, (a + inset, b + inset, a + .39, b + .25), .017 + inset * .05)

    def decks(self):
        wood = self.palette["oak"]
        for x, y in sorted(self.bridge):
            # The Wudang bridge runs east-west. The others span north-south.
            horizontal = self.key == "wudang"
            for run in range(6):
                step = (run + .5) / 6
                at = (x + step, y + .5, .045) if horizontal else (x + .5, y + step, .045)
                size = (.158, 1.0, .12) if horizontal else (1.0, .158, .12)
                block("连续桥板", wood if run % 2 else self.palette["wood"], at, size)
            sides = ((0, -1), (0, 1)) if horizontal else ((-1, 0), (1, 0))
            for dx, dy in sides:
                if (x + dx, y + dy) in self.bridge:
                    continue
                edge_x, edge_y = x + .5 + dx * .44, y + .5 + dy * .44
                block("桥栏立柱", self.palette["wood"], (edge_x, edge_y, .31), (.105, .105, .61))
                if horizontal:
                    ends = (edge_x - .53, edge_y, .48), (edge_x + .53, edge_y, .48)
                else:
                    ends = (edge_x, edge_y - .53, .48), (edge_x, edge_y + .53, .48)
                beam("桥栏扶手", wood, *ends, .042, 6)
        occluders.update({"桥栏立柱", "桥栏扶手"})

    def tree(self, name, x, y, height, shape):
        beam(name, self.palette["wood"], (x, y, -.12), (x + .09, y, height * .82), height * .079, taper=.44)
        if shape in ("pine", "snow"):
            for i in range(4):
                spread = height * (.37 - .074 * i)
                level = height * (.36 + .18 * i)
                beam(name, self.leaves[i % 3], (x, y, level), (x, y, level + .36 * height),
                     spread, sides=10, taper=.06)
                if shape == "snow":
                    beam(name, self.palette["snow"][i % 3], (x, y, level + .045), (x, y, level + .38 * height),
                         spread * .84, sides=10, taper=.04)
        else:
            for i, (dx, dy, z) in enumerate(((.02, .08, .86), (-.30, .06, .67), (.29, -.19, .70), (.16, .22, .57))):
                mat = self.flower[i % 3] if shape == "blossom" else self.leaves[i % 3]
                pebble(name, mat, (x + dx * height, y + dy * height, height * z),
                       (.39 * height, .33 * height, .26 * height))
        occluders.add(name)

    def backdrop(self):
        span = self.width + 2 * self.height
        style = {"snow": "snow", "wudang": "pine", "north-bridge": "pine", "yunv": "blossom"}.get(self.key, "leaf")
        rocky = self.key in {"time-end", "langhuan", "snow", "wudang", "wuzhi", "island"}
        for x, y in sorted(self.open - self.occupied):
            adjacent = any(n in self.walk or n in self.water for n in neighbors((x, y)))
            if adjacent:
                if self.rng.random() < .69:
                    z = self.rng.uniform(.09, .25) if rocky else self.rng.uniform(.04, .14)
                    pebble("路沿乱石", self.rng.choice(self.rubble), (x + .5, y + .5, z - .08),
                           (self.rng.uniform(.22, .39), self.rng.uniform(.2, .34), z + .12), 7)
                continue
            if self.rng.random() < .13:
                if rocky and self.rng.random() < (.83 if self.key == "time-end" else .38):
                    high = self.rng.uniform(.65, 2.2)
                    for dx, z in ((0, high), (.37, high * .50), (-.37, high * .63)):
                        pebble("错层崖壁", self.cliff, (x + .48 + dx, y + .48, z * .42),
                               (.65, .78, z), 8 if self.key == "wuzhi" else 6)
                else:
                    self.tree("成簇山林", x + .5, y + .5, self.rng.uniform(.85, 1.85), style)
            elif self.rng.random() < .28:
                mat = self.rng.choice(self.leaves)
                pebble("草丛与低灌", mat, (x + .38, y + .47, -.12), (.28, .22, .21), 7)
        for i in range(span // 2):
            x = self.rng.uniform(-3.8, self.width + 3.8)
            y = self.rng.uniform(-3.8, self.height + 3.8)
            if 0 <= x <= self.width and 0 <= y <= self.height:
                continue
            if any(abs(x - gate[0] - .5) < 1.6 and abs(y - gate[1] - .5) < 4.8
                   for _, _, gate, _ in self.data["ports"]):
                continue
            if self.key == "harbor" and y < 4 or self.key == "island" and y >= 20:
                continue
            if rocky:
                high = self.rng.uniform(.84, 2.85)
                pebble("外缘岩脊", self.cliff, (x, y, high * .34), (.74, .81, high), 6)
            else:
                self.tree("视野远树", x, y, self.rng.uniform(.89, 1.61), style)
        occluders.update({"错层崖壁", "外缘岩脊"})

    def plaque(self, x, y, label, turn=0):
        name = label + "·路标"
        sign = Exterior(name, x, y, self.palette, turn)
        sign.box("wood", (-.35, 0, .49), (.13, .13, 1.19))
        sign.box("wood", (.35, 0, .49), (.13, .13, 1.19))
        size = max(.92, len(label) * .219 + .27)
        sign.box("oak", (0, 0, .89), (size, .13, .37))
        sign.box("shade", (0, .071, .89), (size - .07, .023, .27))
        occluders.add(name)
        face = bpy.data.curves.new(name, "FONT")
        face.body = label
        face.font = bpy.data.fonts.get("Microsoft YaHei") or bpy.data.fonts.load("C:/Windows/Fonts/msyh.ttc", check_existing=True)
        face.size, face.align_x, face.align_y = .21, "CENTER", "CENTER"
        face.materials.append(self.palette["metal"])
        sign_text = bpy.data.objects.new(name, face)
        a, b, c = sign.at(0, .088, .89)
        sign_text.location = (a, -b, c)
        sign_text.rotation_euler = (math.pi / 2, 0, -sign.angle)
        sign_text.pass_index = 1
        bpy.context.scene.collection.objects.link(sign_text)

    def training(self, x, y, face, color):
        material = self.palette[color]
        if isinstance(material, list):
            material = material[1]
        disk("演练面", material, x, y, 1.12, .028, face)
        disk("演练内面", self.track, x, y, 1.02, .033, face)
        for i in range(face):
            a = i * math.tau / face
            u, v = x + 1.40 * math.cos(a), y + 1.40 * math.sin(a)
            block("阵位嵌石", material, (u, v, .032), (.27, .22, .044), a)

    def brazier(self, x, y):
        beam("炭盆", self.palette["wood"], (x, y, 0), (x, y, .53), .27, taper=1.2)
        beam("炭芯", self.palette["red"], (x, y, .54), (x, y, .69), .21, sides=7, taper=.3)
        pebble("炭火", self.flower[2], (x, y, .63), (.11, .11, .18))
        occluders.add("炭盆")

    def boat(self, x, y, length, turn):
        boat = Exterior("系泊木船", x, y, self.palette, turn)
        for side in (-1, 1):
            hull = [(0, 0, -.065), (side * length * .28, .42, .22), (side * length * .5, 0, .27),
                    (side * length * .28, -.42, .22)]
            boat.face(boat.m["wood"], hull)
            for v in (-1, 1):
                boat.bar("oak", (side * length * .5, 0, .28), (side * length * .25, v * .43, .24), .046)
                boat.bar("oak", (side * length * .25, v * .43, .24), (0, v * .43, .21), .046)
        for u in (-.45, 0, .45):
            boat.box("oak", (u, 0, .16), (.13, .76, .045))
        boat.box("shade", (0, 0, .055), (length * .59, .76, .082))
        occluders.add("系泊木船")

    def rim(self):
        if self.key in {"harbor", "island"}:
            coast = 4 if self.key == "harbor" else 20
            for x in range(self.width):
                if any((x, y) in self.bridge for y in range(coast - 1, coast + 1)):
                    continue
                for i in range(3):
                    mat = self.paving[(x + i) % 3]
                    block("层叠潮岸石", mat, (x + i / 3 + .155, coast - .025, -.02),
                          (.301, .36, .18), .024 * ((i + x) % 3 - 1))
            for x in ([15.9, 20.7, 22.2] if self.key == "harbor" else [6.1, 10.4, 13.25]):
                for y in (coast - .24, coast + .22):
                    beam("系船桩", self.palette["wood"], (x, y, -.23), (x, y, .60), .10)
                    beam("桩头铜扣", self.palette["metal"], (x, y, .40), (x, y, .49), .107)
            occluders.add("系船桩")
        if self.key == "shang":
            for side in (1.0, self.width - 1.1):
                for y in range(2, self.height - 2):
                    self.wall_block(side, y + .5, False)
            for x in range(1, self.width - 1):
                if not 4 <= x <= 10:
                    self.wall_block(x + .5, self.height - 1.2, True)
            for x in (4.7, 10.8):
                block("瓮门墩", self.palette["stone"], (x, 22.5, .95), (1.21, 1.28, 1.90))
            gate = Exterior("瓮门门楼", 7.75, 22.5, self.palette)
            gate.box("red", (0, 0, 2.07), (7.3, .80, .34))
            gate.roof("indigo", 7.9, 2.03, 2.27, .80, hip=.28)
            occluders.update({"堡墙与箭垛", "瓮门墩", "瓮门门楼"})
        elif self.key in {"wudang", "wuzhi", "time-end", "langhuan"}:
            formations = {
                "wudang": ((3, 5, 1.5), (2, 9, 2.3), (32, 4, 2.05), (28, 4, 1.8), (34, 9, 2.3)),
                "wuzhi": ((3, 4, 2.7), (4.7, 5, 2.9), (7.1, 5, 2.4), (8.4, 4.8, 2.1), (9.8, 4.6, 1.65)),
                "time-end": ((11, 4, 2.2), (22, 3, 2.84), (26, 15.5, 2.7), (27.55, 10, 2.1), (5, 7, 1.5)),
                "langhuan": ((3, 2, 2.05), (14, 2, 2.3), (17.2, 4.7, 2.17), (29, 7, 2.16)),
            }[self.key]
            for x, y, height in formations:
                cx, cy = self.find_pad(x, y, 1.65, 1.55)
                for i in range(3):
                    z = height * (.65 + .26 * i)
                    pebble("层岩山脊", self.rubble[i], (cx + .27 * i - .21, cy + .18 * i, z * .46),
                           (.71 - .10 * i, .76 - .12 * i, z), 7)
            occluders.add("层岩山脊")

    def wall_block(self, x, y, horizontal):
        size = (1.02, .64) if horizontal else (.64, 1.02)
        block("堡墙与箭垛", self.palette["stone"], (x, y, .52), (*size, 1.20))
        block("堡墙与箭垛", self.palette["clay"], (x, y, 1.14), (*size, .16))
        block("堡墙与箭垛", self.palette["stone"], (x, y, 1.30), (.37, .39, .25))

    def details(self):
        title = {
            "wudang": "西岭山道", "north-road": "北路岔口", "shang": "商家堡", "snow": "大雪山寨",
            "harbor": "东北岸渡口", "island": "南湾栈桥", "wuzhi": "赤石台地", "yunv": "花谷",
            "time-end": "东南界址", "langhuan": "琅嬛福地", "north-bridge": "北渡桥", "south-crossing": "南渡桥",
        }
        _, _, (gx, gy), (rx, ry) = self.data["ports"][0]
        near_x = gx + .5 + (rx - gx) * 2 + (1.6 if rx == gx else 0)
        near_y = gy + .5 + (ry - gy) * 2 - (1.5 if ry == gy else 0)
        if self.key == "island":
            near_x, near_y = 16.5, 18.7
        x, y = self.find_pad(near_x, near_y, .95, .16)
        self.plaque(x, y, title[self.key])

        if self.key == "wudang":
            self.training(6.7, 16.8, 8, "stone")
            for i in range(4):
                disk("观前云纹", self.paving[i % 3], 11.1, 5.0 + i * .81, .22, .028, 8)
            for x, y in ((21.6, 5.6), (20.7, 8.2), (20.6, 9.3)):
                pebble("涧边青岩", self.rubble[1], (x, y, .25), (.59, .46, .52))
        elif self.key == "north-road":
            for x, y, label in ((2.9, 7.9, "雪山"), (24.9, 2.4, "商家堡")):
                x, y = self.find_pad(x, y, .85, .16)
                self.plaque(x, y, label)
            for i in range(16):
                x, y = self.rng.uniform(20.4, 26.4), self.rng.uniform(12.4, 16.5)
                pebble("金叶落径", self.leaves[i % 3], (x, y, .025), (.13, .08, .025), 6)
        elif self.key == "shang":
            self.training(28.5, 17.8, 8, "metal")
            for at in ((4.45, 20.50), (10.9, 20.5), (21.2, 9.5), (7.3, 11.1)):
                x, y = self.find_pad(*at, 1.1, 1.1)
                block("城垒砌墙", self.palette["stone"], (x, y, .67), (1.07, 1.07, 1.36))
                tower = Exterior("灰砖堡垛", x, y, self.palette)
                tower.roof("indigo", 1.48, 1.47, 1.38, .47)
            occluders.update({"城垒砌墙", "灰砖堡垛"})
        elif self.key == "snow":
            self.training(17.6, 14.5, 12, "stone")
            for at in ((22, 19), (23, 12), (29.8, 6.3), (6.5, 18)):
                self.brazier(*self.find_pad(*at, .53, .53))
            for x, y in sorted(self.walk - self.roads):
                if self.rng.random() < .34:
                    disk("庭沿残雪", self.palette["snow"][self.rng.randrange(4)], x + .52, y + .48,
                         self.rng.uniform(.20, .43), .026, 8)
        elif self.key in {"harbor", "island"}:
            tide = ((13.1, 1.3, 3.75, 27), (22.6, 1.7, 4.5, 95)) if self.key == "harbor" else (
                (4.8, 21.8, 3.9, 18), (12.75, 22.6, 4.3, 165), (26, 22, 3.35, 4))
            for pos in tide:
                self.boat(*pos)
            for i in range(9):
                x, y = self.find_pad((17 if self.key == "harbor" else 13) + i * .38,
                                     6.6 if self.key == "harbor" else 15.4, .39, .39)
                block("鱼筐与扎绳木箱", self.palette["oak"], (x, y, .21), (.36, .36, .41), i * .32)
            if self.key == "island":
                self.training(29.8, 12.8, 12, "metal")
            occluders.add("鱼筐与扎绳木箱")
        elif self.key == "wuzhi":
            self.training(15.5, 6.3, 12, "metal")
            self.training(28.6, 8.8, 8, "red")
            for at in ((11, 3), (19.9, 4.3), (26.2, 16.7), (30.7, 10)):
                self.brazier(*self.find_pad(*at, .52, .52))
        elif self.key == "yunv":
            self.training(23.9, 18.2, 16, "jade")
            flower_cells = sorted(rectangle((23, 5, 8, 6)) & self.walk - self.roads)
            spots = {tuple(p) for _, _, p, use in self.data["spots"]} | {tuple(use) for _, _, p, use in self.data["spots"]}
            for x, y in flower_cells:
                if (x, y) in spots:
                    continue
                for i in range(4):
                    for j in range(3):
                        a, b = x + .22 + .18 * i, y + .26 + .16 * j
                        beam("花田梗叶", self.leaves[0], (a, b, .02), (a, b, .18), .022, sides=4)
                        pebble("分畦山花", self.flower[(x + y + j) % 4], (a, b, .19), (.07, .065, .045), 7)
        elif self.key == "time-end":
            self.training(17, 9.3, 12, "stone")
            # The open overlook ends at a sealed stone arch on its east side.
            for y in (6.7, 11.3):
                block("风蚀界门", self.cliff, (27.66, y, 1.6), (.84, .85, 3.32))
                block("界门金石嵌条", self.palette["metal"], (27.17, y, 1.46), (.17, .11, 2.32))
            block("风蚀界门", self.cliff, (27.66, 9, 3.04), (.86, 5.35, .61))
            block("封存石扉", self.rubble[0], (27.8, 9, 1.21), (.33, 3.61, 2.68))
            occluders.update({"风蚀界门", "封存石扉"})
        elif self.key == "langhuan":
            self.training(14.5, 17.1, 16, "metal")
            self.training(22.4, 5.6, 12, "jade")
            for at in ((8.7, 5.1), (17.2, 14.4), (24.2, 9.6)):
                self.brazier(*self.find_pad(*at, .50, .50))
        elif self.key == "south-crossing":
            for x, y, label in ((4.5, 12.7, "五指山"), (15.6, 18.5, "玉女峰"), (25.1, 15.8, "东南界址")):
                x, y = self.find_pad(x, y, .90, .16)
                self.plaque(x, y, label)

    def editor_marks(self, scene):
        entries = [(name, gate) for _, name, gate, _ in self.data["ports"]]
        for key, name, stand, use in self.data["spots"]:
            entries.extend([(f"{key} {name}", stand), (f"{key} 玩家交互格", use)])
        for name, (x, y) in entries:
            obj = bpy.data.objects.new(name, None)
            obj.empty_display_size = .21
            obj.location = x + .5, -y - .5, .06
            scene.collection.objects.link(obj)


def main():
    output, *requested = sys.argv[sys.argv.index("--") + 1:]
    validate_only = "--check" in requested
    requested = [key for key in requested if key != "--check"]
    output = Path(output).resolve()
    atlas = load_atlas()
    for data in atlas["regions"] + TRANSIT:
        if requested and data["id"] not in requested:
            continue
        bpy.ops.wm.read_factory_settings(use_empty=True)
        meshes.clear()
        occluders.clear()
        scene = bpy.context.scene
        scene.name = data["name"]
        scene.render.threads_mode = "FIXED"
        scene.render.threads = 6
        site = scene_id(data["id"])
        path = output / site
        contours = json.loads((path / "contours.json").read_text(encoding="utf-8"))
        region = Region(data)
        region.surfaces(contours)
        region.decks()
        region.architecture()
        region.details()
        region.rim()
        region.backdrop()
        emit_meshes(scene, {"路沿乱石": .03, "城垒砌墙": .06})
        if site == "world_shang":
            place_building_signs(site)
        if validate_only:
            print(f"Checked {site}: building pads, landmark meshes, and gates.")
            continue
        region.editor_marks(scene)
        bake_map(path, site, region.width, region.height, samples=12, pixels_per_tile=62)
        projection = path / "projection.json"
        meta = json.loads(projection.read_text(encoding="utf-8"))
        meta.update(waterLevel=-.10, bridgeHeight=.105)
        projection.write_text(json.dumps(meta) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
