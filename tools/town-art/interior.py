"""Build indoor scenes as north-up cutaway models."""

import json
import math
import random
import sys
from pathlib import Path
from types import SimpleNamespace

import bpy

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.dont_write_bytecode = True
from bake_support import add_faces, bake_map, beam, block, emit_meshes, meshes, occluders, paint, pebble, swatches
from housework import render_litter, sweeping_tools
from inn_kitchen_details import furnish_inn, furnish_kitchen
from shang_interiors import SHANG_INTERIORS, build_shang_interior
from shop_details import furnish_general_store, furnish_pawnshop, furnish_weapon_shop

NEW_ROOMS = {
    "market_inn": furnish_inn,
    "market_general_store": furnish_general_store,
    "market_weapon_shop": furnish_weapon_shop,
    "market_pawnshop": furnish_pawnshop,
    "sanqing_kitchen": furnish_kitchen,
}


class Room:
    def __init__(self, site):
        self.site = site
        self.id = site["id"]
        self.width, self.height = len(site["tiles"][0]), len(site["tiles"])
        self.rng = random.Random(self.id)
        self.mat = SimpleNamespace(
            timber=paint("暖棕木框", "563B31", mottling="9A603F", scale=9, relief=.18),
            edge=paint("木构受光面", "A46642", mottling="CC9060", scale=9),
            plaster=paint("暖白灰泥", "CBB597", mottling="EEE0B9", scale=7, relief=.13),
            base=paint("青灰石基", "82867D", mottling="A7A48D", scale=10),
            dark=paint("家具暗部", "353027"),
            clay=paint("棕红陶罐", "A96045", .52),
            cloth=swatches("棉布与地毯", "E8D7A8 476D73 976B56 5B7A78 D0B887 B04F36"),
            table=paint("旧木面板", "7C4C34", mottling="B27848", scale=11, relief=.12),
            boards=swatches("木板", "AA7A50 B98A5D AD7F54 C19666 B48858 9C704D"),
            pavers=swatches("浅灰石板", "B6AA97 C5B7A0 BCB099 AFA594 C4BCA8"),
            gold=paint("黄铜扣件", "B38E51", .48),
        )
        self.bevels = {}

    def solid(self, group, material, center, size, *, face=False, bevel=.025, angle=0):
        block(group, material, center, size, angle)
        if face:
            occluders.add(group)
        if bevel:
            self.bevels[group] = bevel

    def rect(self, group, material, x0, y0, x1, y1, top, thickness, **options):
        self.solid(group, material, ((x0+x1)/2, (y0+y1)/2, top-thickness/2),
                   (x1-x0, y1-y0, thickness), **options)

    def floor(self, x0, y0, x1, y1, *, stone=False):
        materials = self.mat.pavers if stone else self.mat.boards
        group = "石板地面" if stone else "木地板"
        top = .028 if stone else .016
        self.rect("地板底层", materials[0], x0, y0, x1, y1, top-.009, .12, bevel=0)
        row_pitch = .44 if stone else .24
        y = y0
        row = 0
        while y < y1 - .012:
            row_end = min(y + row_pitch, y1)
            x = x0
            segment = 0
            while x < x1 - .012:
                if stone:
                    length = .57 if row % 2 and segment == 0 else .83
                else:
                    length = self.rng.uniform(1.60, 3.12)
                end = min(x + length, x1)
                if end - x > .04 and row_end - y > .04:
                    self.rect(group, self.rng.choice(materials), x+.007, y+.007,
                              end-.007, row_end-.007, top, .026, bevel=.009)
                segment += 1
                x = end
            y = row_end
            row += 1

    def wall(self, a, b, height):
        """One continuous wall run with a stone foot, plaster face and timber cap."""
        m = self.mat
        x, y = a
        u, v = b
        length = math.hypot(u-x, v-y)
        angle = math.atan2(v-y, u-x)
        group = "墙、柱与门框"
        center = ((x+u)/2, (y+v)/2)
        seam = .005 if x == u else 0
        self.solid(group, m.base, (*center, .081+seam), (length, .30, .16), face=True, angle=angle)
        self.solid(group, m.plaster, (*center, height/2+.066+seam), (length, .246, height-.12),
                   face=True, angle=angle)
        self.solid(group, m.edge, (*center, height+.034+seam), (length, .292, .068),
                   face=True, angle=angle)

    def post(self, x, y, height):
        group = "墙、柱与门框"
        self.solid(group, self.mat.timber, (x, y, height/2), (.126, .126, height), face=True)
        self.solid(group, self.mat.base, (x, y, .051), (.169, .169, .103), face=True)

    def threshold(self, x, y, north_south, exterior=False):
        m = self.mat
        width = .76
        depth = .39 if exterior else .19
        size = (width, depth) if north_south else (depth, width)
        self.solid("门槛", m.base if exterior else m.edge, (x, y, .038), (*size, .057))
        for side in (-1, 1):
            self.post(x + side*.43 if north_south else x, y if north_south else y + side*.43, .43)

    def lattice(self, x, y, width):
        group = "北墙木窗"
        self.solid(group, self.mat.dark, (x, y, .44), (width, .044, .39), face=True)
        self.solid(group, self.mat.cloth[0], (x, y+.026, .44), (width-.045, .019, .348), face=True)
        for index in range(7):
            self.solid(group, self.mat.timber, (x + (index/6-.5)*width, y+.041, .44),
                       (.024, .033, .39), face=True, bevel=.012)
        for height in (.25, .44, .63):
            self.solid(group, self.mat.edge, (x, y+.041, height), (width+.041, .043, .04),
                       face=True, bevel=.012)

    def rug(self, x, y, width, length, lining=0):
        group = "织物地席"
        m = self.mat
        self.solid(group, m.cloth[lining], (x, y, .031), (width, length, .029), bevel=.016)
        for sign in (-1, 1):
            self.solid(group, m.cloth[4], (x+sign*(width/2-.065), y, .047),
                       (.034, length-.075, .007), bevel=.005)
            self.solid(group, m.cloth[4], (x, y+sign*(length/2-.065), .047),
                       (width-.163, .034, .007), bevel=.005)

    def home_shell(self):
        m = self.mat
        self.rect("台基", m.base, .22, .13, 8.78, 7.42, -.008, .24)
        self.rect("台基", m.base, .22, 7.42, 7.71, 8.84, -.008, .24)
        self.floor(.47, .38, 8.53, 7.19)
        self.floor(.47, 7.19, 7.46, 8.54)
        self.floor(.47, 4.69, 2.55, 5.69, stone=True)
        self.floor(.47, 5.69, 4.50, 8.54, stone=True)
        self.rect("东门石阶", m.pavers[0], 8.29, 5.27, 9.12, 5.97, .017, .15)
        for a, b, height in [
            ((8.53, 5.14), (8.53, .38), .49), ((8.53, .38), (.47, .38), .78),
            ((.47, .38), (.47, 8.54), .50), ((.47, 8.54), (7.46, 8.54), .31),
            ((7.46, 8.54), (7.46, 7.19), .34), ((7.46, 7.19), (8.53, 7.19), .34),
            ((8.53, 7.19), (8.53, 6.08), .47), ((.47, 3.69), (2.85, 3.69), .45),
            ((4.11, 3.69), (5.96, 3.69), .45), ((5.96, 3.69), (5.96, 4.21), .45),
            ((4.50, .38), (4.50, 3.69), .52), ((7.05, 4.69), (8.53, 4.69), .45),
            ((.47, 4.69), (2.55, 4.69), .47), ((2.55, 4.69), (2.55, 5.69), .45),
            ((2.55, 5.69), (4.50, 5.69), .45), ((4.50, 5.69), (4.50, 6.10), .42),
            ((4.50, 7.19), (4.50, 8.54), .41),
        ]:
            self.wall(a, b, height)
        for x, y, height in [(.47, .38, .80), (4.50, .38, .80), (8.53, .38, .80), (.47, 8.54, .51),
                             (7.46, 8.54, .37), (7.46, 7.19, .39), (8.53, 7.19, .50),
                             (4.50, 3.69, .56), (5.96, 3.69, .50), (2.55, 4.69, .52),
                             (2.55, 5.69, .52), (4.50, 5.69, .49)]:
            self.post(x, y, height)
        for x, y, direction, exterior in [(3.5, 3.69, True, False), (6.5, 4.69, True, False),
                                          (4.5, 6.64, False, False), (8.53, 5.61, False, True)]:
            self.threshold(x, y, direction, exterior)
        self.lattice(2.39, .518, .91)
        self.lattice(6.33, .518, 1.16)
        self.rug(2.22, 2.64, .53, .53, 4)
        self.rug(7.27, 4.18, .65, .46, 4)
        self.rug(5.96, 7.61, 2.07, 1.04, 1)

    def public_shell(self):
        w, h, m = self.width, self.height, self.mat
        store = self.id == "tofu_shop"
        court = self.id in {"training_yard", "town_hall"}
        floor_h = 4.05 if store else h-.45
        door = self.site["exits"][0]["tile"]["x"]+.5
        self.rect("台基", m.base, .23, .16, w-.23, h-.15, -.009, .24)
        self.floor(.45, .44, w-.45, floor_h, stone=court)
        if store:
            self.floor(.45, floor_h, w-.45, h-.45, stone=True)
        self.wall((.45, .44), (w-.45, .44), .82 if court else .78)
        self.wall((.45, .44), (.45, h-.45), .51)
        self.wall((w-.45, .44), (w-.45, h-.45), .51)
        front_height = .20 if self.id == "chief_home" else .33
        self.wall((.45, h-.45), (door-.49, h-.45), front_height)
        self.wall((door+.49, h-.45), (w-.45, h-.45), front_height)
        for a, b, c in [(.45, .44, .82), (w-.45, .44, .82), (.45, h-.45, .54), (w-.45, h-.45, .54)]:
            self.post(a, b, c)
        self.threshold(door, h-.45, True, True)
        self.rect("入口石阶", m.pavers[0], door-.45, h-.38, door+.45, h+.12, .015, .13)
        self.lattice(w*.28, .58, 1.15)
        self.lattice(w*.72, .58, 1.15)
        if self.id == "town_hall":
            self.rug(w/2, 8.05, 2.10, 1.82, 5)
        if self.id == "granny_home":
            self.rug(w/2, 6.42, .89, .61, 4)

    def chief_table(self, group, x, y, width, depth, height):
        m = self.mat
        for dx in (-width*.39, width*.39):
            for dy in (-depth*.37, depth*.37):
                self.solid(group, m.timber, (x+dx, y+dy, height/2),
                           (.085, .085, height), face=True)
        self.solid(group, m.timber, (x, y, height-.066),
                   (width-.09, depth-.08, .14), face=True)
        self.solid(group, m.table, (x, y, height-.033),
                   (width, depth, .072), face=True)

    def chief_entry(self):
        m = self.mat
        bench = "门边木凳与换鞋"
        self.chief_table(bench, 6.22, 8.18, 1.52, .34, .40)
        for x, y, angle in ((5.30, 7.99, .10), (5.52, 7.91, -.14)):
            self.solid(bench, m.dark, (x, y, .062),
                       (.16, .27, .095), face=True, bevel=.043, angle=angle)
            self.solid(bench, m.cloth[4], (x, y+.032, .11),
                       (.099, .14, .021), face=True, bevel=.012, angle=angle)
        for z, material, angle in ((.439, m.cloth[1], -.08), (.507, m.cloth[3], .12)):
            self.solid(bench, material, (5.82, 8.18, z),
                       (.43, .31, .076), face=True, bevel=.029, angle=angle)
        beam(bench, m.cloth[4], (6.54, 8.17, .40), (6.54, 8.17, .441), .24, 20)
        beam(bench, m.cloth[4], (6.54, 8.17, .441), (6.54, 8.17, .59), .16, 18, taper=.70)
        beam(bench, m.cloth[2], (6.54, 8.17, .461), (6.54, 8.17, .490), .157, 18, taper=.94)

        basket = "门边竹篓"
        beam(basket, m.table, (7.56, 8.20, .026), (7.56, 8.20, .335), .184, 20, taper=1.22)
        for z, radius in ((.069, .194), (.151, .204), (.231, .215), (.313, .230)):
            beam(basket, m.edge, (7.56, 8.20, z), (7.56, 8.20, z+.032), radius, 20)
        beam(basket, m.dark, (7.56, 8.20, .340), (7.56, 8.20, .349), .189, 20)
        self.solid(basket, m.cloth[0], (7.49, 8.21, .373),
                   (.16, .31, .076), face=True, bevel=.028, angle=.34)

        broom = "靠墙竹扫帚"
        beam(broom, m.cloth[4], (8.19, 7.24, .023), (8.20, 7.21, .223), .127, 12, taper=.54)
        beam(broom, m.table, (8.19, 7.24, .182), (8.31, 6.99, 1.01), .027, 10)
        beam(broom, m.cloth[2], (8.19, 7.24, .189), (8.20, 7.21, .27), .103, 12, taper=.68)
        for y in (7.16, 7.22, 7.28, 7.34):
            beam(broom, m.edge, (8.10, y, .053), (8.16, 7.22, .199), .012, 6)
        occluders.update({basket, broom})
        self.rug(6.25, 7.56, 1.31, .51, 3)

    def chief_tea(self):
        m = self.mat
        group = "窗下茶案与茶具"
        ceramic = paint("青釉茶具", "5D8D82", roughness=.39, mottling="98ACA0", scale=5)
        self.chief_table(group, 2.10, .81, 1.82, .36, .53)
        self.solid(group, m.timber, (2.12, .82, .555),
                   (1.14, .29, .047), face=True, bevel=.018)
        self.solid(group, m.edge, (2.12, .82, .576),
                   (1.05, .228, .013), face=True, bevel=.008)
        self.solid(group, m.cloth[0], (1.38, .82, .567),
                   (.26, .27, .065), face=True, bevel=.022, angle=.10)

        pebble(group, ceramic, (1.98, .82, .70), (.169, .129, .133), 20)
        beam(group, ceramic, (1.98, .82, .775), (1.98, .82, .822), .112, 18, taper=.69)
        pebble(group, m.cloth[4], (1.98, .82, .837), (.034, .033, .028), 13)
        beam(group, ceramic, (2.08, .85, .686), (2.23, .863, .761), .048, 10, taper=.63)
        beam(group, ceramic, (2.23, .863, .761), (2.265, .854, .80), .029, 10, taper=.82)
        for start, end in [((1.86, .81, .753), (1.76, .78, .765)),
                           ((1.76, .78, .765), (1.76, .78, .672)),
                           ((1.76, .78, .672), (1.85, .81, .637))]:
            beam(group, ceramic, start, end, .027, 9)
        for x, y in ((2.38, .72), (2.52, .90)):
            beam(group, ceramic, (x, y, .577), (x, y, .658), .058, 16, taper=1.19)
            beam(group, m.table, (x, y, .657), (x, y, .662), .051, 16)
        beam(group, m.clay, (2.83, .79, .531), (2.83, .79, .720), .109, 16, taper=.90)
        beam(group, m.cloth[0], (2.83, .79, .715), (2.83, .79, .749), .105, 16)

    def chief_home(self):
        self.public_shell()
        m = self.mat
        for prop in self.site["scenery"]:
            if prop["kind"] in {"BED", "TRUNK", "JAR"}:
                self.furniture(prop, 1)

        # The east passage joins the entry and reception room. The west doorway
        # opens into the bedroom on row 6.
        for start, end, height in [
            ((.45, 4.92), (2.90, 4.92), .43),
            ((2.90, 4.92), (2.90, 5.98), .61),
            ((2.90, 7.02), (2.90, 8.55), .61),
            ((3.48, 4.82), (4.93, 4.82), .41),
            ((6.24, 4.82), (6.93, 4.82), .41),
        ]:
            self.wall(start, end, height)
        self.threshold(2.90, 6.50, False)
        self.rug(2.34, 2.57, 2.94, 2.08, 1)
        self.rug(2.37, 6.63, .52, 1.02, 4)
        self.rug(4.48, 7.23, 1.26, 1.54, 4)
        self.chief_entry()
        self.chief_tea()
        for x in (1.65, 3.04):
            self.solid("席上坐垫", m.cloth[4], (x, 3.02, .073),
                       (.50, .43, .064), bevel=.030)
            self.solid("席上坐垫", m.cloth[2], (x, 3.02, .107),
                       (.40, .057, .008), bevel=.005)

        group = "陶罐里的绿植"
        for x, y, z in [(7.22, 1.39, 1.05), (7.52, 1.28, 1.21), (7.79, 1.54, 1.01)]:
            beam(group, m.timber, (7.50, 1.46, .58), (x, y, z), .021, 8)
            pebble(group, m.cloth[3], (x, y, z), (.14, .10, .075), 13)
        occluders.add(group)

        scroll = "北墙山水挂轴"
        self.solid(scroll, m.cloth[2], (4.35, .596, .43),
                   (1.14, .028, .59), face=True, bevel=.009)
        self.solid(scroll, m.cloth[0], (4.35, .616, .43),
                   (1.00, .020, .45), face=True, bevel=.005)
        for start, peak, end, material in [
            ((3.88, .27), (4.16, .59), (4.59, .27), m.cloth[3]),
            ((4.23, .27), (4.63, .49), (4.81, .27), m.cloth[1]),
        ]:
            add_faces(scroll, material, [(x, .629, z) for x, z in (start, peak, end)], [(0, 1, 2)])
        for z in (.133, .726):
            beam(scroll, m.timber, (3.74, .62, z), (4.96, .62, z), .030, 12)
        self.solid(scroll, m.cloth[5], (4.77, .628, .573),
                   (.065, .007, .058), bevel=.004)

        desk = "会客案与木椅"
        self.chief_table(desk, 2.22, 4.39, 1.42, .73, .52)
        for x, outward in [(1.23, -1), (3.21, 1)]:
            self.chief_table(desk, x, 4.42, .40, .44, .30)
            self.solid(desk, m.timber, (x+outward*.16, 4.42, .46),
                       (.10, .44, .36), face=True)
            self.solid(desk, m.edge, (x+outward*.16, 4.42, .63),
                       (.12, .47, .052), face=True)

        ledger = "村务簿册与笔墨"
        self.solid(ledger, m.cloth[1], (2.12, 4.38, .545),
                   (.67, .44, .047), face=True, bevel=.013)
        for side in (-1, 1):
            page_x = 2.12+side*.155
            self.solid(ledger, m.cloth[0], (page_x, 4.38, .58),
                       (.30, .40, .037), face=True, bevel=.012)
            for offset in (-.077, 0, .077):
                self.solid(ledger, m.cloth[2], (page_x+offset, 4.38, .601),
                           (.014, .24, .004), bevel=0)
        self.solid(ledger, m.dark, (2.68, 4.22, .548),
                   (.22, .145, .057), face=True, bevel=.018)
        beam(ledger, m.timber, (2.60, 4.30, .55), (2.78, 4.54, .55), .019, 9)
        occluders.add(ledger)
        pebble(ledger, m.cloth[3], (2.71, 4.57, .581), (.063, .063, .052), 14)

        cabinet = "靠墙簿柜"
        self.solid(cabinet, m.timber, (5.50, 1.46, .34),
                   (.87, .54, .66), face=True)
        self.solid(cabinet, m.edge, (5.50, 1.46, .68),
                   (.94, .61, .078), face=True)
        for x in (5.29, 5.71):
            self.solid(cabinet, m.table, (x, 1.747, .35),
                       (.37, .044, .50), face=True)
            self.solid(cabinet, m.gold, (x, 1.78, .44),
                       (.065, .035, .038), face=True)
        for z, material in ((.735, m.cloth[1]), (.785, m.cloth[2])):
            self.solid(cabinet, material, (5.54, 1.42, z),
                       (.46, .31, .045), face=True, bevel=.012)

        sewing = "家用缝补桌"
        self.chief_table(sewing, 5.50, 4.49, .93, .57, .41)
        self.solid(sewing, m.cloth[0], (5.35, 4.57, .435),
                   (.42, .39, .044), face=True, bevel=.010, angle=.09)
        self.solid(sewing, m.cloth[0], (5.37, 4.76, .367),
                   (.32, .036, .155), face=True, bevel=.014)
        self.solid(sewing, m.cloth[3], (5.35, 4.55, .462),
                   (.16, .13, .015), face=True, bevel=.006, angle=-.21)
        for x, material in ((5.68, m.cloth[5]), (5.79, m.cloth[1])):
            beam(sewing, material, (x, 4.36, .42), (x, 4.36, .53), .049, 14)
            beam(sewing, m.edge, (x, 4.36, .53), (x, 4.36, .544), .057, 14)
        self.solid(sewing, m.gold, (5.72, 4.59, .432),
                   (.21, .028, .020), face=True, bevel=.009, angle=-.30)

    def bed(self, x, y, width, index):
        m = self.mat
        group = "木床与寝具"
        w, length = min(width, .94), 1.69
        y -= length*.50+.035
        self.solid(group, m.timber, (x, y, .171), (w, length, .26), face=True)
        self.solid(group, m.edge, (x, y, .295), (w+.022, length+.026, .085), face=True)
        self.solid(group, m.cloth[0], (x, y, .375), (w-.09, length-.11, .103), face=True, bevel=.051)
        self.solid(group, m.cloth[1 if index % 2 else 3], (x, y+.238, .444),
                   (w-.055, 1.08, .071), face=True, bevel=.032)
        for offset in [-.34, -.19, .23, .39]:
            self.solid(group, m.cloth[3 if index % 2 else 1], (x, y+.238+offset, .479),
                       (w-.09, .036, .015), face=True, bevel=.007)
        pebble(group, m.cloth[0], (x, y-.47, .459), (w*.31, .215, .078), 16)
        self.solid(group, m.timber, (x, y-length/2+.019, .417),
                   (w+.049, .085, .37), face=True)

    def furniture(self, prop, index):
        m = self.mat
        kind, x, y, w = prop["kind"], prop["x"], prop["y"], prop["width"]
        if kind == "GRANNY":
            return
        if kind == "BED":
            self.bed(x, y, w, index)
        elif kind == "JAR":
            y -= min(.39, w*.55)
            group = "陶罐"
            occluders.add(group)
            r = w*.46
            pebble(group, m.clay, (x, y, w*.41+.022), (r, r, w*.40), 16)
            beam(group, m.clay, (x, y, w*.67), (x, y, w*.84+.03), r*.68, 16, taper=1.06)
            beam(group, m.dark, (x, y, w*.84+.030), (x, y, w*.84+.033), r*.49, 16)
        elif kind == "TRUNK":
            group = "木箱"
            y -= .32
            w = min(w, .88)
            self.solid(group, m.timber, (x, y, .214), (w, .48, .37), face=True)
            self.solid(group, m.edge, (x, y, .422), (w+.05, .52, .084), face=True)
            self.solid(group, m.gold, (x, y+.253, .337), (.092, .027, .096), face=True)
        elif kind in {"TABLE", "COUNTER", "STOOL"}:
            group = "柜台和桌凳"
            counter = kind == "COUNTER"
            y -= .44 if counter else .24
            depth = .69 if counter else max(.31, w*.65)
            height = .55 if counter else (.42 if kind == "TABLE" else .26)
            w = min(.98, w)
            for dx in (-w*.36, w*.36):
                for dy in (-depth*.31, depth*.31):
                    self.solid(group, m.timber, (x+dx, y+dy, height*.48),
                               (.074, .074, height*.91), face=True)
            if counter:
                self.solid(group, m.table, (x, y+.24, .31), (w-.13, .079, .39), face=True)
            self.solid(group, m.edge, (x, y, height), (w, depth, .11), face=True)
            if kind != "STOOL":
                self.display(x, y, height+.056, index)
        elif kind == "STOVE":
            group = "石灶与铁锅"
            y -= .37
            self.solid(group, m.base, (x, y, .218), (w+.065, .61, .38), face=True)
            self.solid(group, m.dark, (x, y+.312, .157), (.26, .043, .161), face=True)
            self.solid(group, m.pavers[1], (x, y, .42), (w+.116, .68, .093), face=True)
            occluders.add(group)
            pebble(group, m.dark, (x, y-.09, .47), (.225, .202, .082), 16)
        elif kind == "SWEEPING":
            sweeping_tools(x, y, m)
        elif kind == "FIREWOOD":
            group = "柴堆"
            occluders.add(group)
            for row in range(3):
                for column in range(4-row):
                    x_log = x+(column-(3-row)/2)*.147
                    z = .091+.115*row
                    beam(group, m.timber, (x_log, y-.70, z), (x_log, y-.15, z), .072, 9)
                    beam(group, m.edge, (x_log, y-.15, z), (x_log, y-.137, z), .058, 9)

    def display(self, x, y, z, index):
        group = "桌面陈设"
        m = self.mat
        if self.id == "tofu_shop":
            self.solid(group, m.table, (x, y+.021, z+.017), (.63, .45, .033), face=True, bevel=.015)
            for col in (-.18, 0, .18):
                self.solid(group, m.cloth[0], (x+col, y+.011, z+.079),
                           (.154, .239, .092), face=True, bevel=.019)
        elif self.id == "tailor_shop":
            for layer in range(3):
                mat = m.cloth[(index+layer) % len(m.cloth)]
                self.solid(group, mat, (x-.115+layer*.04, y, z+.055+layer*.073),
                           (.49-layer*.041, .39, .068), face=True, bevel=.029, angle=.045*layer)
        elif index % 3 == 0 or self.id == "player_home":
            for dx, dy, scale in [(-.16, -.07, .105), (.09, -.117, .075), (.21, .05, .064)]:
                occluders.add(group)
                pebble(group, m.cloth[3 if self.id == "player_home" else 0], (x+dx, y+dy, z+.074),
                       (scale, scale*.83, scale*.67), 13)

    def build(self):
        if self.id in SHANG_INTERIORS:
            build_shang_interior(self)
        elif self.id == "chief_home":
            self.chief_home()
        else:
            if self.id == "player_home":
                self.home_shell()
            else:
                self.public_shell()
            for index, prop in enumerate(self.site["scenery"]):
                self.furniture(prop, index)
            if self.id in NEW_ROOMS:
                NEW_ROOMS[self.id](self)
        emit_meshes(bpy.context.scene, self.bevels)


args = sys.argv[sys.argv.index("--")+1:]
work = Path(args[0]).resolve()
content = HERE.parent.parent / "app/src/main/assets/content/sample.json"
sites = [site for site in json.loads(content.read_text(encoding="utf-8"))["scenes"] if site.get("indoors", False)]
requested = set(args[1:])
assert requested <= {site["id"] for site in sites}, f"Unknown indoor scene: {requested}"
for site in sites:
    if requested and site["id"] not in requested:
        continue
    bpy.ops.wm.read_factory_settings(use_empty=True)
    meshes.clear()
    occluders.clear()
    room = Room(site)
    room.build()
    output = work / room.id
    output.mkdir(parents=True, exist_ok=True)
    if room.id in NEW_ROOMS or room.id in SHANG_INTERIORS:
        bpy.context.scene.render.threads_mode = "FIXED"
        bpy.context.scene.render.threads = 5
        bake_map(output, room.id, room.width, room.height, indoors=True, samples=16, pixels_per_tile=112)
    else:
        bake_map(output, room.id, room.width, room.height, indoors=True)
        if any(prop["kind"] == "SWEEPING" for prop in site["scenery"]):
            render_litter(output, room)
