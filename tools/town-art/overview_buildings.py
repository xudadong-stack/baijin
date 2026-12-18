"""Purpose-built exteriors for the Ping'an Town overview."""

from math import cos, radians, sin, tau

from bake_support import add_faces, beam, block, paint, pebble, swatches


def materials():
    return {
        "lime": paint("石灰白墙", "E3D3B3", mottling="F7E8C9", scale=8, relief=.13),
        "clay": paint("低墙夯土", "A97447", mottling="C59B68", scale=5, relief=.19),
        "stone": paint("青石台基", "868D88", mottling="AEB0A3", scale=10, relief=.21),
        "wood": paint("梁柱深木", "4E2F27", mottling="8F5435", scale=10, relief=.18),
        "oak": paint("门窗原木", "A2673D", mottling="C49360", scale=9, relief=.18),
        "shade": paint("檐下暗面", "312E28"),
        "red": paint("衙门朱柱", "943D2D", mottling="B86141", scale=9, relief=.09),
        "metal": paint("门钉铜饰", "BD944F", .42),
        "brick": paint("窑炉红砖", "A65037", mottling="C47751", scale=13, relief=.26),
        "straw": swatches("叠铺茅草", "9C793F AC8846 C2A061 D5B574"),
        "gray": swatches("黛青陶瓦", "343E47 465761 53646D 677780"),
        "jade": swatches("青绿釉瓦", "285557 346E6C 4A807B 5B8F83", .53),
        "amber": swatches("暖赭土瓦", "7C4433 96563D A96646 B77951"),
        "indigo": swatches("蓝灰官瓦", "293F57 344F6B 405B78 57738C", .54),
        "reed": swatches("木棚屋板", "674D32 806341 94754A AA8B5C"),
        "textile": swatches("裁缝染布", "922D43 B16A46 396875 DBC18D"),
    }


class Exterior:
    def __init__(self, name, x, y, palette, turn=0):
        self.name = name
        self.x, self.y = x, y
        self.m = palette
        self.angle = radians(turn)
        self.c, self.s = cos(self.angle), sin(self.angle)

    def at(self, u, v, z):
        return self.x + u * self.c - v * self.s, self.y + u * self.s + v * self.c, z

    def box(self, mat, center, size):
        block(self.name, self.m[mat], self.at(*center), size, self.angle)

    def bar(self, mat, a, b, radius, sides=6):
        beam(self.name, self.m[mat], self.at(*a), self.at(*b), radius, sides)

    def face(self, mat, points):
        add_faces(self.name, mat, [self.at(*p) for p in points], [tuple(range(len(points)))])

    def pot(self, u, v, scale, z=0):
        pebble(self.name, self.m["brick"], self.at(u, v, z + .16 * scale),
               (.17 * scale, .16 * scale, .16 * scale), 12)
        self.bar("oak", (u, v, z + .24 * scale), (u, v, z + .30 * scale), .105 * scale, 12)
        self.bar("shade", (u, v, z + .30 * scale), (u, v, z + .304 * scale), .077 * scale, 12)

    def walls(self, w, d, h, *, door=0, opening=.46, wall="lime", base=.12, u=0, v=0, z=0):
        """Enclosed volume with a recessed opening on its south face."""
        front = v + d / 2
        top = z + h
        self.box("stone", (u, v, z + base / 2), (w + .04, d + .04, base))
        self.box(wall, (u, v - d / 2 + .04, z + h / 2), (w, .08, h))
        for side in (-1, 1):
            self.box(wall, (u + side * (w / 2 - .04), v, z + h / 2), (.08, d, h))
        left, right = u + door - opening / 2, u + door + opening / 2
        for a, b in ((u - w / 2, left), (right, u + w / 2)):
            self.box(wall, ((a + b) / 2, front - .04, z + h / 2), (b - a, .08, h))
        door_height = min(h * .77, .89)
        self.box(wall, (u + door, front - .04, (top + z + door_height) / 2),
                 (opening, .08, h - door_height))
        self.box("shade", (u + door, front - .14, z + door_height / 2), (opening, .022, door_height))
        self.box("wood", (u + door, front + .015, z + door_height), (opening + .10, .075, .057))
        for a in (left, right):
            self.box("oak", (a, front + .014, z + door_height * .52), (.051, .074, door_height))

    def lattice(self, u, v, z, w, h):
        self.box("shade", (u, v, z), (w, .027, h))
        for i in range(5):
            self.box("oak", (u + w * (i / 4 - .5), v + .021, z), (.025, .035, h + .025))
        for j in (-1, 0, 1):
            self.box("oak", (u, v + .028, z + j * h / 2), (w + .023, .037, .024))

    def roof(self, mat, w, d, eave, rise, *, hip=0, flare=.08, u=0, v=0, lean=False):
        """Fit a ridged, hipped or single-slope roof to a building's footprint."""
        tiles = self.m[mat]
        columns = max(10, round(w / .076))
        rows = 7

        def p(s, t, side, ripple=0):
            if lean:
                return u + s * w / 2, v + side * d / 2 * t, eave + rise * (.5 - side * t / 2) + ripple
            lift = rise * (1 - t) ** 1.62
            return (u + s * w / 2 * (1 - hip * (1 - t)), v + side * d / 2 * t,
                    eave + lift + flare * abs(s) ** 6 * t * t + ripple)

        def trim(a, b, radius):
            beam(self.name, tiles[1], self.at(*a), self.at(*b), radius, 7)

        def panels(surface, count):
            for j in range(rows):
                a, b = j / rows, (j + 1) / rows
                for i in range(count * 2):
                    s, t = i / count - 1, (i + 1) / count - 1
                    relief = .012 if mat == "straw" else .026
                    ripple = relief if i % 2 else 0
                    shade = 1 + (i // 2 % 7 == 0) if i % 2 else 2 + (i // 2 % 11 == 0)
                    if mat == "straw":
                        shade = (j // 2 + i // 10) % 4
                    pts = [surface(s, a, ripple), surface(t, a, relief - ripple),
                           surface(t, b, relief - ripple), surface(s, b, ripple)]
                    self.face(tiles[shade], pts)

        for side in (-1, 1):
            panels(lambda s, t, ripple: p(s, t, side, ripple), columns)
            points = [(u - w / 2, v + side * d / 2, eave + rise * (1 - side) / 2),
                      (u + w / 2, v + side * d / 2, eave + rise * (1 - side) / 2)]
            if not lean:
                points = [p(i / 8 - 1, 1, side) for i in range(17)]
            for a, b in zip(points, points[1:]):
                trim(a, b, .031)

        if lean:
            for edge in (-1, 1):
                trim((u + edge * w / 2, v - d / 2, eave + rise), (u + edge * w / 2, v + d / 2, eave), .03)
            return

        for side in (-1, 1):
            edge = [p(side, j / 10, -1) for j in range(10, 0, -1)] + [p(side, j / 10, 1) for j in range(11)]
            if hip:
                def end_panel(s, t, ripple):
                    tip_x, _, z = p(side, t, 1)
                    return tip_x, v + s * d / 2 * t, z - flare * (1 - abs(s) ** 6) * t * t + ripple * t

                panels(end_panel, max(8, round(d / .076)))
                for a, b in zip(range(12), range(1, 13)):
                    trim(end_panel(a / 6 - 1, 1, 0), end_panel(b / 6 - 1, 1, 0), .031)
            else:
                self.face(self.m["wood"], [(u + side * w / 2, v - d / 2, eave - .07),
                                           (u + side * w / 2, v + d / 2, eave - .07), *reversed(edge)])
            for a, b in zip(edge, edge[1:]):
                trim(a, b, .036)
        trim(p(-1, 0, 1, .025), p(1, 0, 1, .025), .055)


def family_home(b):
    b.walls(1.68, 1.42, 1.02, door=.53)
    b.roof("gray", 1.79, 1.64, 1.02, .47, flare=.024)
    b.lattice(-.27, .72, .57, .49, .30)
    b.walls(.60, .69, .56, door=.03, opening=.22, u=-.93, v=-.42, wall="clay")
    b.roof("amber", .78, .83, .57, .34, u=-.93, v=-.45, lean=True)
    b.box("brick", (-1.02, -.57, .94), (.156, .17, .48))
    b.box("stone", (-1.02, -.57, 1.20), (.21, .21, .05))


def granny_home(b):
    b.walls(1.68, 1.34, .92, door=-.32, wall="clay")
    b.roof("straw", 1.97, 1.64, .85, .65, hip=.38, flare=.018)
    b.lattice(.43, .69, .53, .38, .27)
    for u in (-.79, .77):
        b.box("oak", (u, .69, .47), (.07, .066, .89))
    b.pot(.54, .76, .67)
    b.box("oak", (.17, .71, .17), (.26, .18, .085))


def tailor(b):
    b.walls(1.83, 1.42, 1.75, door=-.20)
    b.roof("jade", 2.02, 1.69, 1.74, .51, flare=.10)
    b.box("wood", (0, .78, 1.00), (1.80, .37, .11))
    for u in (-.56, 0, .56):
        b.lattice(u, .715, 1.38, .30, .42)
    for u in (-.81, -.40, .40, .81):
        b.bar("oak", (u, .94, 1.03), (u, .94, 1.38), .026, 4)
    b.bar("oak", (-.85, .94, 1.38), (.85, .94, 1.38), .029, 4)
    for i, u in enumerate((-.71, -.46, .31, .60)):
        b.face(b.m["textile"][i], [(u, .97, 1.35), (u + .17, .97, 1.35),
                                  (u + .16, .982, 1.06), (u, .982, 1.09)])


def tofu_shop(b):
    b.walls(1.86, 1.52, 1.01, door=.30)
    b.roof("amber", 2.10, 1.76, .92, .39, flare=.025, lean=True)
    b.lattice(-.43, .77, .57, .47, .27)
    b.box("brick", (-.59, -.47, 1.06), (.25, .24, .54))
    b.box("stone", (-.59, -.47, 1.35), (.30, .31, .052))
    b.pot(.72, .68, .71)


def training_hall(b):
    b.box("stone", (0, 0, .081), (3.52, 2.15, .16))
    b.box("lime", (0, -.99, .62), (3.45, .12, 1.19))
    b.roof("gray", 3.92, 2.39, 1.40, .56, hip=.18, flare=.088)
    for u in (-1.57, -.69, .88, 1.57):
        for v in (-.81, 1.025):
            b.box("stone", (u, v, .19), (.22, .24, .23))
            b.bar("wood", (u, v, .23), (u, v, 1.37), .078, 8)
    b.box("wood", (0, 1.02, 1.25), (3.50, .18, .19))
    for side in (-1, 1):
        b.box("lime", (side * 1.67, -.17, .67), (.14, 1.60, 1.15))
        b.box("oak", (side * 1.20, .80, .43), (.55, .25, .085))
        b.box("stone", (side * 1.66, 1.10, .16), (.39, .42, .19))
    b.box("stone", (.33, 1.14, .073), (.91, .36, .145))
    for u in (-1.49, 1.47):
        b.face(b.m["textile"][2], [(u - .13, 1.10, 1.24), (u + .13, 1.10, 1.24),
                                  (u + .13, 1.10, .72), (u, 1.10, .65), (u - .13, 1.10, .72)])


def magistrate(b):
    b.walls(3.62, 2.42, 1.42, door=.49, opening=.82, wall="red", base=.20)
    b.roof("indigo", 3.98, 2.69, 1.52, .41, hip=.31, flare=.15)
    b.walls(2.34, 1.43, .84, opening=.50, wall="red", base=.11, z=1.36, v=-.09)
    b.roof("indigo", 2.65, 1.75, 2.17, .61, hip=.31, flare=.13, v=-.09)
    for u in (-1.63, -.03, 1.03, 1.63):
        b.box("stone", (u, 1.23, .19), (.23, .25, .32))
        b.bar("red", (u, 1.23, .29), (u, 1.23, 1.44), .086, 10)
    for u in (-.98, 1.38):
        b.lattice(u, 1.225, .73, .38, .53)
    for i in range(3):
        b.box("stone", (.49, 1.24 + i * .104, .088 - i * .025), (1.24 - .03 * i, .28, .166 - i * .051))
    for z, v, w in ((1.94, 0, 1.29), (2.80, -.09, .91)):
        for side in (-1, 1):
            b.bar("metal", (side * (w - .16), v, z - .021), (side * w, v, z + .135), .04, 6)


def village_head(b):
    b.walls(1.95, 1.30, 1.22, door=.26, opening=.47)
    b.roof("gray", 2.04, 1.47, 1.25, .50, flare=.028)
    for side in (-1, 1):
        # A stepped end wall is visible over the gray gabled roof.
        for count, (v, span, h) in enumerate(((0, 1.34, 1.33), (-.12, .94, 1.50), (-.23, .58, 1.68))):
            u = side * (1.019 - .012 * count)
            b.box("lime", (u, v, h / 2), (.09, span, h))
            b.box("stone", (u, v, h + .012), (.14, span + .036, .046))
    b.lattice(-.43, .67, .61, .54, .38)
    b.roof("jade", .91, .43, .91, .17, u=.26, v=.684, lean=True)
    b.box("stone", (.26, .71, .049), (.64, .29, .09))


def tea_shop(b):
    b.walls(1.96, 1.02, 1.36, door=-.20, opening=.64, v=-.18)
    b.roof("jade", 2.34, 1.42, 1.38, .54, hip=.39, flare=.09, v=-.18)
    b.roof("reed", 2.30, .75, .82, .26, v=.54, lean=True)
    for u in (-.99, .94):
        b.bar("wood", (u, .81, .03), (u, .81, .85), .044, 4)
    for u in (-.63, .52):
        b.box("oak", (u, .59, .37), (.46, .39, .065))
        b.bar("wood", (u, .59, .03), (u, .59, .35), .051, 6)
        for dx in (-.32, .32):
            b.box("oak", (u + dx, .62, .17), (.18, .24, .085))
        b.pot(u, .60, .32, z=.41)


def goods_shop(b):
    b.walls(1.92, 1.18, 1.29, door=.31, opening=.55, wall="oak")
    b.roof("gray", 2.13, 1.48, 1.28, .52, flare=.044)
    b.box("shade", (-.36, .605, .70), (.92, .031, .46))
    for z in (.46, .68, .88):
        b.box("oak", (-.36, .69, z), (.93, .22, .047))
    for u, z, s in ((-.63, .49, .44), (-.23, .49, .57), (-.46, .71, .31), (.74, .02, .73)):
        b.pot(u, .67, s, z)
    b.box("clay", (-.69, .76, .18), (.41, .30, .30))


def ceramics_shop(b):
    b.walls(1.61, 1.30, 1.08, door=.59, opening=.35, wall="clay", u=.13)
    b.roof("amber", 1.82, 1.51, 1.10, .38, u=.13, hip=.29, flare=.045)
    b.bar("brick", (-.86, -.27, .02), (-.86, -.27, .53), .41, 14)
    pebble(b.name, b.m["brick"], b.at(-.86, -.27, .49), (.43, .43, .39), 13)
    b.bar("brick", (-.87, -.40, .65), (-.87, -.40, 1.19), .155, 10)
    b.bar("shade", (-.87, -.40, 1.19), (-.87, -.40, 1.194), .103, 10)
    b.box("shade", (-.86, .136, .24), (.26, .022, .26))
    for u, v, s in ((-.76, .58, .80), (-.44, .64, .58), (-.14, .67, .91), (.13, .65, .60)):
        b.pot(u, v, s)


def storehouse(b):
    b.walls(2.18, 1.10, 1.39, opening=1.14, wall="wood", base=.25)
    b.roof("gray", 2.46, 1.37, 1.38, .47, hip=.19, flare=.031)
    for u in (-.48, -.30, -.12, .12, .30, .48):
        b.box("oak", (u, .59, .59), (.165, .064, .93))
    b.box("wood", (0, .63, .65), (1.14, .086, .079))
    b.box("stone", (0, .67, .073), (1.19, .30, .14))
    for u in (-.85, .82):
        b.box("oak", (u, .68, .29), (.31, .28, .31))


def food_shop(b):
    b.walls(1.92, 1.32, 1.02, door=-.29, opening=.59, wall="lime", v=-.14)
    b.roof("amber", 2.17, 1.72, .96, .27, v=-.06, lean=True)
    b.box("wood", (.48, .70, .44), (.80, .34, .093))
    for u in (.20, .46, .69):
        b.pot(u, .70, .60, .48)
    b.bar("brick", (.67, -.40, .55), (.67, -.40, 1.52), .138, 12)


def orchard_shed(b):
    for u in (-.65, .65):
        for v in (-.32, .32):
            b.bar("wood", (u, v, .02), (u, v, .86), .049, 5)
    b.roof("straw", 1.61, 1.01, .78, .36, lean=True)
    b.box("oak", (0, -.04, .42), (1.09, .39, .083))
    for u in (-.41, 0, .40):
        b.box("clay", (u, -.05, .52), (.31, .31, .13))


def field_house(b):
    b.walls(1.43, .91, .89, door=.32, opening=.40, u=.16, wall="clay")
    b.roof("gray", 1.69, 1.13, .90, .37, u=.16, flare=.019)
    b.roof("reed", .86, 1.02, .73, .25, u=-.84, lean=True)
    for v in (-.36, .36):
        b.bar("wood", (-1.19, v, .03), (-1.19, v, .80), .047, 4)
    b.box("oak", (-.85, .05, .21), (.51, .39, .14))
    b.pot(-.86, .08, .77, .27)


def rest_stop(b):
    for u in (-.69, .69):
        for v in (-.34, .34):
            b.bar("wood", (u, v, .02), (u, v, 1.02), .053)
    b.roof("reed", 1.68, 1.01, .96, .32, lean=True)
    b.box("oak", (0, -.27, .39), (1.28, .25, .085))
    for u in (-.54, .54):
        b.box("stone", (u, -.27, .17), (.18, .24, .30))
