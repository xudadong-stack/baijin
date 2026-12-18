"""Place wildlife on the actual outdoor Blender surfaces and game layout.

Run with Blender --background --python wildlife_habitats.py -- <bake directory> <output JSON>.
The bake directory contains each region's prepared .blend from decorate_maps.py.
"""
import json
import math
import random
import re
import sys
from pathlib import Path

import bpy
from mathutils import Vector

ROOT = Path(__file__).resolve().parents[2]

FOREST = ("rabbit", "squirrel", "sparrow", "butterfly", "fern", "mushrooms")
MEADOW = ("rabbit", "sparrow", "butterfly", "flowers", "fern")
DRY = ("rabbit", "sparrow", "butterfly", "flowers")
SNOW = ("snow_hare", "sparrow", "snow_scrub")
COAST = ("gull", "crab", "flowers", "reeds")
PROFILES = {
    "east_fields": MEADOW, "south_road": MEADOW, "quarry": DRY, "roadwork": DRY,
    "north_market": ("sparrow", "butterfly", "flowers"), "west_orchard": MEADOW,
    "old_kiln": MEADOW, "pine_slope": FOREST, "river_wharf": MEADOW,
    "bridge_pavilion": MEADOW, "herb_slope": FOREST, "old_pass": FOREST,
    "seal_gate": ("sparrow", "fern"), "wudang_sanqing": FOREST,
    "world_wudang": FOREST, "world_north_road": MEADOW, "world_shang": DRY,
    "world_snow": SNOW, "world_harbor": COAST, "world_island": COAST,
    "world_wuzhi": DRY, "world_yunv": FOREST, "world_time_end": ("sparrow", "fern"),
    "world_langhuan": FOREST, "world_north_bridge": FOREST, "world_south_crossing": MEADOW,
}
PLANTS = {"fern", "mushrooms", "flowers", "reeds", "lilies", "snow_scrub"}
GROUND = ("地表", "原野", "场地", "地面", "河西岸", "河东岸")
LOW = ("可踏细草", "矮蕨与宽叶", "野花与矮叶", "地面阔叶", "地表岩屑",
       "松散薄雪", "薄叶与土面碎屑", "草地细叶", "细草", "草丛")
WATER = ("连续水面", "连续河面", "河面", "水面", "海面", "田埂水渠", "鱼塘水面")

def load_layouts():
    sample = json.loads((ROOT / "app/src/main/assets/content/sample.json").read_text(encoding="utf8"))
    production = json.loads((ROOT / "game-core/src/main/resources/content/platinum-map-and-equipment.json").read_text(encoding="utf8"))
    layouts = {s["id"]:s for s in sample["scenes"] if s["id"] in PROFILES}
    layouts["world_langhuan"] = production["langhuan"]
    protected = {sid:set() for sid in layouts}
    for sid, layout in layouts.items():
        for door in layout["exits"]:
            for key in ("tile", "returnTile"):
                protected[sid].add((door[key]["x"],door[key]["y"]))
    for location in sample["locations"]:
        if location["sceneId"] in protected:
            for key in ("tile", "objectTile"):
                if key in location:
                    protected[location["sceneId"]].add((location[key]["x"],location[key]["y"]))
    core = (ROOT / "game-core/src/main/kotlin/com/baijin/game/core/PlatinumContent.kt").read_text(encoding="utf8")
    for sid, x, y, u, v in re.findall(r'ResidentSpot\("([^"]+)", Tile\((\d+), (\d+)\), Tile\((\d+), (\d+)\)\)', core):
        if sid in protected:
            protected[sid].update({(int(x),int(y)),(int(u),int(v))})
    protected["world_wudang"].update({(25,19),(25,20)})
    protected["south_road"].update({(7,3),(7,4)})
    protected["world_time_end"].update({(24,9),(24,8)})
    protected["world_langhuan"].update({(14,16),(14,17),(7,8),(22,5),(23,13)})
    return layouts, protected

class Habitat:
    def __init__(self, layout, protected):
        self.layout = layout
        self.scene = bpy.context.scene
        self.graph = bpy.context.evaluated_depsgraph_get()
        self.rng = random.Random(layout["id"])
        self.width, self.height = len(layout["tiles"][0]), len(layout["tiles"])
        self.protected = protected
        self.ground_objects = [(obj.evaluated_get(self.graph), obj.matrix_world.inverted(), obj.matrix_world)
                               for obj in self.scene.objects if obj.type=="MESH" and obj.name.startswith(GROUND)]
        self.ground, self.water, self.road = {}, {}, set()
        for y,row in enumerate(layout["terrain"]):
            for x,t in enumerate(row):
                if t in "rhv":
                    self.road.add((x,y))
                if (x,y) in self.protected:
                    continue
                if t=="." and layout["tiles"][y][x]==".":
                    z=self.surface(x+.5,y+.5,False)
                    if z is not None:
                        self.ground[x,y]=z
                elif t=="w":
                    z=self.surface(x+.5,y+.5,True)
                    if z is not None:
                        self.water[x,y]=z
        self.used = set()
        self.items = []

    def surface(self,x,y,water):
        start = Vector((x,-y,8))
        down = Vector((0,0,-1))
        hit, point, normal, _, obj, _ = self.scene.ray_cast(self.graph,start,down,distance=10)
        if not hit:
            return None
        if water:
            return round(point.z,3) if obj.name.startswith(WATER) else None
        if obj.name.startswith(GROUND) and normal.z>.6:
            return round(point.z,3)
        if not obj.name.startswith(LOW):
            return None
        for ground, inverse, matrix in self.ground_objects:
            hit, p, normal, _ = ground.ray_cast(inverse@start,inverse.to_3x3()@down,distance=10)
            if hit:
                z=(matrix@p).z
                if point.z-z <= .19:
                    return round(z,3)
        return None

    def near(self, p, cells, distance):
        return any(abs(p[0]-x)+abs(p[1]-y)<=distance for x,y in cells)

    def route(self,p,medium):
        x,y=p
        # Cardinal segment, tested against the rendered surface along its full length.
        options=[(x+1,y),(x-1,y),(x,y+1),(x,y-1)]
        self.rng.shuffle(options)
        for q in options:
            if q not in medium or q in self.used:
                continue
            dx,dy=q[0]-x,q[1]-y
            heights=[self.surface(x+.5+dx*t,y+.5+dy*t,medium is self.water) for t in (.25,.5,.75)]
            if all(z is not None and abs(z-medium[p])<.055 for z in heights) and abs(medium[p]-medium[q])<.055:
                return q[0]+.5, q[1]+.5, medium[q]
        # An isolated clearing can still support a short shuffle or retreat.
        for dx,dy in ((.26,0),(-.26,0),(0,.26),(0,-.26)):
            u,v=x+.5+dx,y+.5+dy
            heights=[self.surface(x+.5+dx*t,y+.5+dy*t,medium is self.water) for t in (.5,1)]
            if all(z is not None and abs(z-medium[p])<.055 for z in heights):
                return u,v,heights[-1]
        return x+.5,y+.5,medium[p]

    def add(self,species,amount):
        aquatic=species in {"fish","lilies"}
        shore=species in {"frog","crab","reeds","dragonfly"}
        medium=self.water if aquatic else self.ground
        moving=species not in PLANTS and species not in {"sparrow","gull","butterfly","dragonfly"}
        # Open ground near the water or routes is visible to the character while exploring.
        shore_distance=1 if self.layout["id"]=="south_road" else 2
        candidates=[p for p in medium if (not shore or self.near(p,self.water,shore_distance))
                    and (not aquatic or self.near(p,self.ground,3))]
        if species=="gull":
            candidates=[p for p in self.ground if self.near(p,self.water,4)]
        self.rng.shuffle(candidates)
        def score(p):
            nearest=min((math.dist(p,q) for q in self.used),default=6)
            road=self.near(p,self.road,3) or aquatic
            return min(nearest,5)+(2 if road else 0)+self.rng.random()
        for _ in range(amount):
            valid=[p for p in candidates if p not in self.used and not self.near(p,self.used,0)]
            if not valid:
                break
            p=max(valid,key=score)
            u,v,z=self.route(p,medium) if moving else (p[0]+.5,p[1]+.5,medium[p])
            self.used.add(p)
            self.used.add((int(u),int(v)))
            self.items.append({"species":species,"x":p[0]+.5,"y":p[1]+.5,"z":medium[p],
                               "endX":u,"endY":v,"endZ":z,
                               "seed":self.rng.randint(1,1000)})

    def populate(self, profile):
        # Water species are reserved before inland species consume the best shoreline cells.
        if self.water:
            factor=max(1,round(len(self.water)/30))
            coastal="gull" in profile
            for species in (("fish","crab","gull") if coastal else ("fish","frog","dragonfly","lilies","reeds")):
                amount = min(5,factor)
                if self.layout["id"] == "south_road":
                    if species == "fish":
                        amount = 5
                    elif species == "lilies":
                        amount = 4
                self.add(species,amount)
        factor=max(1,round(len(self.ground)/68))
        for species in profile:
            if species=="crab" or species=="gull":
                continue
            amount=min(7,factor*(2 if species in PLANTS else 1))
            if self.width<=12 and species in PLANTS:
                amount=2
            self.add(species,amount)
        return self.items

def main(bakes, output, selected=None):
    layouts,protected=load_layouts()
    placement={}
    for sid, layout in layouts.items():
        if selected is not None and sid != selected:
            continue
        source=bakes/sid/f"{sid}.blend"
        bpy.ops.wm.open_mainfile(filepath=str(source))
        habitat=Habitat(layout,protected[sid])
        items=habitat.populate(PROFILES[sid])
        placement[sid]=items
        print(f"{sid}: {len(habitat.ground)} natural ground cells, {len(habitat.water)} water cells, {len(items)} placements",flush=True)
        assert items, f"No usable habitat in {sid}"
        for item in items:
            medium=habitat.water if item["species"] in {"fish","lilies"} else habitat.ground
            for x,y,z in (("x","y","z"),("endX","endY","endZ")):
                assert (int(item[x]),int(item[y])) in medium
                assert habitat.surface(item[x],item[y],medium is habitat.water)==item[z]
    output.parent.mkdir(parents=True,exist_ok=True)
    output.write_text(json.dumps(placement,indent=2,ensure_ascii=False)+"\n",encoding="utf8")

if __name__=="__main__":
    args=sys.argv[sys.argv.index("--")+1:]
    main(Path(args[0]).resolve(),Path(args[1]).resolve(),args[2] if len(args)>2 else None)
