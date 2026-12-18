"""Build scene-specific low vegetation and small outdoor furnishings in the approved map scale."""

import math
import random

from mathutils import Vector

from bake_support import add_faces, beam, block, emit_meshes, meshes, occluders, paint, pebble, swatches


# Each palette is adapted to the local terrain. All growth on open ground is short enough to step over.
PALETTES = {
    "meadow": ("4B6D3F 648849 829C51 A2AC62", "D4CB91 E4D7AB BDA45A", "9E794E 806B49"),
    "pine": ("385D48 4E7454 68875A 8E9A65", "D3D1A4 ADBE92 C6AC72", "8E714C 62563F"),
    "autumn": ("6B7442 85844A A39757 927A45", "D0B374 E4C583 B68250", "B9894C 956037"),
    "snow": ("576B5A 74826B 94977A B5B5A0", "F0EBDB C5D5D1 D1DACB", "A29C7E 8F927F"),
    "coast": ("476D55 648956 829D65 A0AC71", "E2DAB0 CBBE78 B8C899", "B7A284 8E8A68"),
    "redrock": ("5B6B47 7B804E 97935C B29B66", "DDB679 C7A064 CA9D7E", "AA755B 885A44"),
    "flower": ("4C714B 6D975B 87A76A AFB87A", "E3B8B8 D894A4 F2D59B", "A99A6F 897F52"),
    "ruin": ("4E675F 698276 83938C A2A49A", "BFC4BB B5BB9E CDBFA7", "8C8C94 74747E"),
}

# Theme, ground growth density, secondary growth and local furnishings around existing landmarks.
# Small furnishings use free parts of occupied cells or corners away from the walking centerlines.
PROFILES = {
    "town_east": ("meadow", .68, "flowers", [(3.9, 5.1, "jars"), (12.4, 8.4, "basket"), (13.4, 2.2, "planter"), (16.6, 8.3, "jars")]),
    "east_fields": ("meadow", .73, "flowers", [(5.3, 2.6, "basket"), (4.2, 3.4, "basket"), (5.6, 6.1, "straw")]),
    "south_road": ("meadow", .77, "flowers", [(4.4, 2.4, "jars"), (3.8, 2.5, "basket"), (6.4, 2.4, "straw")]),
    "quarry": ("redrock", .48, "gravel", [(3.8, 3.5, "crate"), (4.4, 4.4, "tools"), (1.4, 2.6, "tools")]),
    "roadwork": ("meadow", .55, "gravel", [(3.4, 3.6, "tools"), (6.5, 4.5, "crate"), (4.6, 4.3, "wood")]),
    "north_market": ("meadow", .65, "flowers", [(6.9, 7.0, "crate"), (10.3, 7.0, "jars"), (10.8, 9.3, "basket"), (16.8, 9.2, "crate"), (21.0, 12.5, "basket"), (18.5, 12.8, "jars"), (22.0, 7.3, "wood")]),
    "west_orchard": ("flower", .82, "flowers", [(2.8, 8.3, "fruit"), (2.1, 4.0, "fruit"), (2.5, 11.3, "basket")]),
    "old_kiln": ("meadow", .68, "gravel", [(3.7, 3.6, "jars"), (2.4, 4.5, "wood"), (5.4, 1.6, "jars")]),
    "pine_slope": ("pine", .87, "ferns", [(3.7, 1.6, "jars"), (3.6, 2.3, "basket")]),
    "river_wharf": ("coast", .75, "reeds", [(2.5, 3.6, "rope"), (5.4, 6.8, "basket"), (8.5, 6.7, "crate")]),
    "bridge_pavilion": ("meadow", .77, "flowers", [(5.5, 1.6, "jars"), (5.5, 2.4, "planter")]),
    "herb_slope": ("flower", .83, "ferns", [(2.5, 4.4, "basket"), (3.6, 4.4, "basket"), (6.5, 2.5, "jars")]),
    "old_pass": ("autumn", .56, "gravel", [(3.5, 1.5, "crate"), (7.4, 1.5, "jars"), (8.5, 4.4, "wood")]),
    "seal_gate": ("ruin", .52, "gravel", [(3.0, 1.5, "jars"), (5.5, 1.5, "jars")]),
    "wudang_sanqing": ("pine", .78, "ferns", [(3.6, 3.4, "planter"), (10.5, 3.3, "jars"), (9.5, 7.5, "basket"), (4.5, 4.5, "jars")]),
    "world_wudang": ("pine", .67, "ferns", [(6.4, 2.9, "planter"), (7.4, 19.5, "wood"), (28.0, 20.9, "jars"), (20.4, 8.0, "gravel")]),
    "world_north_road": ("autumn", .70, "flowers", [(5.5, 6.1, "jars"), (5.1, 6.3, "basket"), (22.2, 9.0, "crate"), (22.8, 9.1, "rope")]),
    "world_shang": ("autumn", .51, "gravel", [(27.1, 2.4, "planter"), (7.0, 8.0, "crate"), (6.4, 2.3, "jars"), (28.0, 21.8, "tools"), (4.8, 21.4, "crate")]),
    "world_snow": ("snow", .56, "snow", [(13.7, 2.3, "wood"), (28.0, 2.8, "wood"), (12.4, 10.9, "sacks"), (6.7, 12.0, "tools")]),
    "world_harbor": ("coast", .65, "reeds", [(9.5, 15.6, "basket"), (24.0, 11.5, "crate"), (18, 4.5, "rope"), (15.9, 4.2, "rope"), (21.0, 4.5, "basket")]),
    "world_island": ("coast", .70, "reeds", [(21, 3.3, "jars"), (15.4, 10.0, "crate"), (32.3, 7.7, "rope"), (10.4, 19.5, "basket"), (13.2, 19.5, "rope")]),
    "world_wuzhi": ("redrock", .55, "gravel", [(15, 2.2, "jars"), (7.8, 10.8, "crate"), (29.1, 21.9, "tools"), (31.6, 3.6, "wood")]),
    "world_yunv": ("flower", .84, "flowers", [(23.0, 22.3, "planter"), (5.5, 8.2, "planter"), (26, 3.6, "fruit"), (26, 8.9, "basket")]),
    "world_time_end": ("ruin", .48, "gravel", [(26.8, 9, "gravel"), (22.5, 4.5, "gravel"), (5.5, 7.4, "gravel")]),
    "world_langhuan": ("pine", .76, "ferns", [(7.3, 3.1, "jars"), (23.3, 1.8, "planter"), (10.7, 4.6, "wood")]),
    "world_north_bridge": ("pine", .72, "reeds", [(14, 3.8, "crate"), (14.3, 4.1, "jars"), (10.5, 6.6, "rope")]),
    "world_south_crossing": ("meadow", .79, "flowers", [(9.5, 11.1, "rope"), (9.1, 11.2, "jars"), (13.5, 9.2, "bundle")]),
}

GROUND_NAMES = ("地表", "原野", "场地", "地面", "河西岸", "河东岸")
PAVING_NAMES = ("道路", "步道", "连片通行面", "通行石路", "青石铺地", "路面石片", "风化路石")


class OutdoorDetails:
    def __init__(self, scene, depsgraph, layout, protected, offset=(0, 0)):
        self.scene = scene
        self.depsgraph = depsgraph
        self.layout = layout
        self.offset = offset
        self.width, self.height = len(layout["tiles"][0]), len(layout["tiles"])
        self.protected = protected
        self.theme, self.density, self.secondary, self.props = PROFILES[layout["id"]]
        self.rng = random.Random(layout["id"] + "-outdoor-details")
        self.growth = swatches("野地细草", PALETTES[self.theme][0])
        self.petals = swatches("野花和枯穗", PALETTES[self.theme][1])
        self.litter = swatches("细碎地表", PALETTES[self.theme][2])
        self.wood = paint("旧木与竹器", "806044", mottling="B18A61", scale=10)
        self.wicker = paint("藤编与麻绳", "B29364", mottling="D0B581", scale=16)
        self.clay = paint("生活陶器", "A9634D", .58, "C08963", 7)
        self.dark = paint("器物暗部", "57493D", .82)
        self.cloth = paint("旧布与麻袋", "B5A184", mottling="D0BD94", scale=11)
        self.stone = paint("细岩屑", "A49980", mottling="C0B79C", scale=9)
        self.snow = paint("积雪碎团", "D8E2DD", mottling="EDF0E7", scale=8)
        self.fruit = swatches("果实", "AE674B D2A653 94A65B")
        self.solid_centers = []
        self.report = {"scene": layout["id"], "growthPatches": 0, "surfaceAccents": 0, "furnishings": []}

    def world(self, x, y, z):
        return x + self.offset[0], y + self.offset[1], z

    def surface(self, x, y, paving=False):
        u, v, _ = self.world(x, y, 0)
        hit, point, normal, _, obj, _ = self.scene.ray_cast(
            self.depsgraph, Vector((u, -v, 12)), Vector((0, 0, -1)), distance=15,
        )
        if not hit or normal.z < .55:
            return None
        names = GROUND_NAMES + PAVING_NAMES if paving else GROUND_NAMES
        if obj.name.startswith(names) and -.30 <= point.z <= .09:
            return point.z + .008
        return None

    def near_protected(self, x, y, radius=.42):
        return any((x - u - .5) ** 2 + (y - v - .5) ** 2 < radius ** 2 for u, v in self.protected)

    def blade(self, x, y, z, height, angle, width):
        # A slightly bent blade, with three tapered sections catching the common sunlight.
        c, s = math.cos(angle), math.sin(angle)
        dx, dy = -s * width, c * width
        lean = height * self.rng.uniform(.22, .78)
        points = [(x - dx, y - dy, z), (x + dx, y + dy, z),
                  (x + c * lean * .40 + dx * .65, y + s * lean * .40 + dy * .65, z + height * .60),
                  (x + c * lean, y + s * lean, z + height),
                  (x + c * lean * .40 - dx * .65, y + s * lean * .40 - dy * .65, z + height * .60)]
        add_faces("可踏细草", self.rng.choice(self.growth), [self.world(*p) for p in points], [(0, 1, 2, 4), (4, 2, 3)])

    def grass(self, x, y, z, scale=1):
        for i in range(self.rng.randint(6, 11)):
            angle = i * math.tau / 7 + self.rng.uniform(-.3, .3)
            height = self.rng.uniform(.08, .23) * scale
            self.blade(x + self.rng.uniform(-.055, .055), y + self.rng.uniform(-.05, .05),
                       z, height, angle, self.rng.uniform(.018, .034) * scale)

    def flowers(self, x, y, z):
        self.grass(x, y, z, .82)
        for i in range(self.rng.randint(3, 6)):
            px, py = x + self.rng.uniform(-.13, .13), y + self.rng.uniform(-.10, .10)
            h = self.rng.uniform(.09, .20)
            beam("野花与矮叶", self.growth[1], self.world(px, py, z), self.world(px + .018, py, z + h), .012, 5)
            color = self.rng.choice(self.petals)
            for j in range(5):
                angle = j * math.tau / 5
                pebble("野花与矮叶", color, self.world(px + .018 + .032 * math.cos(angle), py + .032 * math.sin(angle), z + h), (.028, .024, .017), 6)
            pebble("野花与矮叶", self.wicker, self.world(px + .018, py, z + h + .009), (.024, .024, .016), 6)

    def fern(self, x, y, z):
        for j in range(5):
            angle = j * math.tau / 5 + self.rng.uniform(-.2, .2)
            c, s = math.cos(angle), math.sin(angle)
            length = self.rng.uniform(.12, .23)
            for side in (-1, 1):
                for i in range(1, 4):
                    t = i / 4
                    a = (x + c * length * t, y + s * length * t, z + .10 * math.sin(t * math.pi))
                    b = (a[0] - s * .055 * side + c * .035, a[1] + c * .055 * side + s * .035, a[2] + .025)
                    end = (a[0] + c * .052, a[1] + s * .052, a[2] + .015)
                    add_faces("矮蕨与宽叶", self.rng.choice(self.growth[1:]), [self.world(*a), self.world(*b), self.world(*end)], [(0, 1, 2)])

    def low_leaves(self, x, y, z):
        for i in range(7):
            angle = i * math.tau / 7 + self.rng.uniform(-.3, .3)
            r = self.rng.uniform(.055, .13)
            px = x + r * math.cos(angle)
            py = y + r * math.sin(angle)
            pebble("地面阔叶", self.rng.choice(self.growth), self.world(px, py, z + .035),
                   (.09, .065, .035), 7)
        self.grass(x, y, z, .76)

    def reed(self, x, y, z):
        self.grass(x, y, z, 1.04)
        for i in range(3):
            dx, dy = self.rng.uniform(-.07, .07), self.rng.uniform(-.055, .055)
            top = self.rng.uniform(.17, .26)
            beam("芦苇和草穗", self.growth[2], self.world(x + dx, y + dy, z), self.world(x + dx + .035, y + dy, z + top), .012, 5)
            pebble("芦苇和草穗", self.wicker, self.world(x + dx + .035, y + dy, z + top), (.024, .020, .036), 7)

    def gravel(self, x, y, z):
        for i in range(self.rng.randint(3, 6)):
            r = self.rng.uniform(.025, .069)
            pebble("地表岩屑", self.rng.choice(self.litter), self.world(x + self.rng.uniform(-.15, .15), y + self.rng.uniform(-.12, .12), z + r * .22),
                   (r, r * .71, r * .37), 6)

    def snow_patch(self, x, y, z):
        for i in range(4):
            r = self.rng.uniform(.08, .18)
            pebble("松散薄雪", self.snow, self.world(x + self.rng.uniform(-.17, .17), y + self.rng.uniform(-.12, .12), z + .012),
                   (r, r * .72, r * .18), 8)

    def leaf_litter(self, x, y, z):
        for i in range(self.rng.randint(3, 7)):
            a = self.rng.uniform(0, math.tau)
            c, s = math.cos(a), math.sin(a)
            r = self.rng.uniform(.025, .058)
            px, py = x + self.rng.uniform(-.15, .15), y + self.rng.uniform(-.12, .12)
            points = [(px - c * r, py - s * r, z), (px - s * r * .48, py + c * r * .48, z + .004),
                      (px + c * r, py + s * r, z + .009), (px + s * r * .48, py - c * r * .48, z + .004)]
            add_faces("薄叶与土面碎屑", self.rng.choice(self.litter), [self.world(*p) for p in points], [(0, 1, 2), (0, 2, 3)])

    def vegetation(self):
        # Loose clusters, connected by smaller tufts, allow the same ground to read at play scale.
        margin = 2
        for cy in range(-margin, self.height + margin):
            for cx in range(-margin, self.width + margin):
                if self.layout["id"] == "town_east" and cx < 0:
                    continue  # Shared street bake: the confirmed west town is the reference.
                wave = math.sin(cx * .83 + cy * .49) + math.cos(cx * .41 - cy * .91)
                probability = self.density + .17 * wave
                if self.rng.random() > probability:
                    continue
                ax, ay = cx + self.rng.uniform(.20, .80), cy + self.rng.uniform(.19, .81)
                if self.near_protected(ax, ay):
                    continue
                center = self.surface(ax, ay)
                if center is None:
                    continue
                count = self.rng.randint(2, 5)
                for k in range(count):
                    x, y = ax + self.rng.uniform(-.28, .28), ay + self.rng.uniform(-.23, .23)
                    if self.layout["id"] == "town_east" and x < 0:
                        continue
                    z = self.surface(x, y)
                    if z is None or self.near_protected(x, y):
                        continue
                    roll = self.rng.random()
                    if self.theme == "snow":
                        if roll < .70:
                            self.snow_patch(x, y, z)
                        else:
                            self.grass(x, y, z, .65)
                    elif self.secondary == "ferns" and roll < .34:
                        self.fern(x, y, z)
                    elif self.secondary == "flowers" and roll < (.37 if self.theme == "flower" else .16):
                        self.flowers(x, y, z)
                    elif self.secondary == "flowers" and roll < .40:
                        self.low_leaves(x, y, z)
                    elif self.secondary == "reeds" and roll < .25:
                        self.reed(x, y, z)
                    elif self.secondary == "gravel" and roll < .40:
                        self.gravel(x, y, z)
                    else:
                        self.grass(x, y, z, self.rng.uniform(.75, 1.12))
                    self.report["surfaceAccents"] += 1
                self.report["growthPatches"] += 1
                if self.rng.random() < .45:
                    self.leaf_litter(ax, ay, center)

    def paving_accents(self):
        for y in range(self.height):
            for x in range(self.width):
                if self.rng.random() > .36:
                    continue
                px, py = x + self.rng.choice((.17, .83)), y + self.rng.choice((.17, .83))
                if self.near_protected(px, py, .55) or self.surface(px, py) is not None:
                    continue
                z = self.surface(px, py, paving=True)
                if z is None:
                    continue
                # Keep the packed center of each street and exercise court clear.
                if not any(self.surface(px + dx, py + dy) is not None for dx,dy in ((-.4,0),(.4,0),(0,-.4),(0,.4))):
                    continue
                if self.secondary == "gravel":
                    self.gravel(px, py, z)
                elif self.theme == "snow":
                    self.snow_patch(px, py, z)
                else:
                    self.leaf_litter(px, py, z)
                self.report["surfaceAccents"] += 1

    def pad(self, anchor_x, anchor_y, radius=.16):
        candidates = []
        for y in range(max(0, int(anchor_y) - 3), min(self.height, int(anchor_y) + 4)):
            for x in range(max(0, int(anchor_x) - 3), min(self.width, int(anchor_x) + 4)):
                if (x, y) in self.protected:
                    continue
                terrain = self.layout["terrain"][y][x] if self.layout.get("terrain") else "."
                if terrain in "whv":
                    continue
                blocked = self.layout["tiles"][y][x] == "#"
                if not blocked and terrain == "r":
                    continue
                # A radius-.16 object in a corner leaves .14 tiles beyond its footprint
                # before the horizontal and vertical movement centerlines at .5.
                offsets = (.22, .50, .78) if blocked else (.20, .80)
                for dx in offsets:
                    for dy in offsets:
                        px, py = x + dx, y + dy
                        distance = (px - anchor_x) ** 2 + (py - anchor_y) ** 2
                        if distance <= 6.25:
                            candidates.append((not blocked, distance, px, py))
        for corner, _, x, y in sorted(candidates):
            if self.near_protected(x, y, .72) or any((x-u)**2 + (y-v)**2 < .65**2 for u,v in self.solid_centers):
                continue
            ground = self.surface(x, y, paving=True)
            if ground is None:
                continue
            corners = [self.surface(x + a, y + b, paving=True) for a in (-radius, radius) for b in (-radius, radius)]
            if any(z is None or abs(z - ground) > .04 for z in corners):
                continue
            self.solid_centers.append((x, y))
            return x, y, ground, "corner" if corner else "occupied-cell"
        return None

    def jar(self, x, y, z, s=1):
        group = "路边陶罐与花器"
        pebble(group, self.clay, self.world(x,y,z + .12*s), (.14*s,.14*s,.12*s), 12)
        beam(group, self.clay, self.world(x,y,z+.20*s), self.world(x,y,z+.25*s), .083*s, 12)
        beam(group, self.dark, self.world(x,y,z+.25*s), self.world(x,y,z+.253*s), .065*s, 12)

    def basket(self, x, y, z, fruit=False):
        group = "竹篮与行旅小件"
        # Low tapered woven basket, with a dark recess and raised rim.
        beam(group, self.wicker, self.world(x,y,z+.015), self.world(x,y,z+.13), .104, 14, taper=1.48)
        beam(group, self.dark, self.world(x,y,z+.128), self.world(x,y,z+.132), .126, 14)
        for level in (.04,.075,.11):
            for i in range(14):
                a,b=i*math.tau/14,(i+1)*math.tau/14
                r=.104+level*.38
                beam(group, self.wicker, self.world(x+r*math.cos(a),y+r*math.sin(a),z+level),
                     self.world(x+r*math.cos(b),y+r*math.sin(b),z+level), .012, 5)
        if fruit:
            for i in range(7):
                a=i*math.tau/7; r=.077 if i<6 else 0
                pebble(group,self.rng.choice(self.fruit),self.world(x+r*math.cos(a),y+r*math.sin(a),z+.153),(.041,.041,.042),8)

    def crate(self, x, y, z):
        for i in range(3):
            block("木箱与货包", self.wood, self.world(x, y, z+.045+.06*i), (.30,.25,.055))
        for dx in (-.104,.104):
            block("木箱与货包", self.wicker, self.world(x+dx,y,z+.105), (.028,.26,.22))

    def bundle(self, x, y, z, tools=False):
        group = "柴束与作业器物"
        for i in range(5):
            a = self.rng.uniform(-.10,.10)
            beam(group, self.wood, self.world(x-.15,y+a,z+.045), self.world(x+.15,y+a,z+.055), .027, 7)
        for dx in (-.085,.085):
            beam(group,self.wicker,self.world(x+dx,y-.115,z+.066),self.world(x+dx,y+.115,z+.066),.018,6)
        if tools:
            beam(group,self.wood,self.world(x-.10,y-.12,z+.10),self.world(x+.10,y+.10,z+.15),.015,7)
            block(group,self.stone,self.world(x+.10,y+.10,z+.15),(.10,.055,.036),.55)

    def rope(self,x,y,z):
        for j in range(3):
            r=.13-.035*j
            for i in range(14):
                a,b=i*math.tau/14,(i+1)*math.tau/14
                beam("缆绳与草束",self.wicker,self.world(x+r*math.cos(a),y+r*math.sin(a),z+.027+j*.005),
                     self.world(x+r*math.cos(b),y+r*math.sin(b),z+.027+j*.005),.017,6)

    def furnishings(self):
        related = {"jars":"basket", "planter":"jars", "crate":"sacks", "fruit":"basket", "tools":"wood", "rope":"basket"}
        requests = []
        for anchor_x, anchor_y, kind in self.props:
            requests.append((anchor_x, anchor_y, kind))
            if kind in related:
                requests.append((anchor_x + .35, anchor_y + .35, related[kind]))
        for anchor_x, anchor_y, kind in requests:
            position = self.pad(anchor_x, anchor_y)
            if position is None:
                # The foreground stays open when an existing obstacle has no free space alongside it.
                continue
            x,y,z,placement = position
            if kind in ("jars", "planter"):
                self.jar(x,y,z)
                if kind == "planter":
                    self.flowers(x,y,z+.23)
            elif kind in ("basket", "fruit"):
                self.basket(x,y,z,kind=="fruit")
            elif kind == "crate":
                self.crate(x,y,z)
            elif kind in ("wood", "tools", "bundle", "straw"):
                self.bundle(x,y,z,kind=="tools")
            elif kind == "rope":
                self.rope(x,y,z)
            elif kind == "sacks":
                pebble("木箱与货包",self.cloth,self.world(x,y,z+.095),(.14,.12,.095),9)
                beam("木箱与货包",self.wicker,self.world(x,y,z+.175),self.world(x,y,z+.20),.048,8)
            elif kind == "gravel":
                self.gravel(x,y,z)
            self.report["furnishings"].append({"kind":kind,"x":round(x,3),"y":round(y,3),"tile":[int(x),int(y)],"placement":placement})

    def build(self):
        self.vegetation()
        self.paving_accents()
        self.furnishings()
        occluders.update({"可踏细草", "矮蕨与宽叶", "野花与矮叶", "芦苇和草穗", "地面阔叶", "路边陶罐与花器", "竹篮与行旅小件", "木箱与货包", "柴束与作业器物", "缆绳与草束"})
        emit_meshes(self.scene, {"木箱与货包":.012})
        return self.report
