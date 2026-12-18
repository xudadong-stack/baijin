import json
import math
import random
from argparse import ArgumentParser
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent

from shapely import constrained_delaunay_triangles, get_parts
from shapely.geometry import LineString, Point, Polygon, box
from shapely.geometry.polygon import orient
from shapely.ops import unary_union


parser = ArgumentParser(description="Convert a configured town layout into Blender geometry.")
parser.add_argument("site", choices=("town", "town_east", "town_overview"))
parser.add_argument("work_dir", type=Path)
args = parser.parse_args()
args.work_dir.mkdir(parents=True, exist_ok=True)
if args.site == "town_overview":
    town = json.loads((args.work_dir / "overview_layout.json").read_text(encoding="utf-8"))
else:
    content = json.loads((ROOT / "app/src/main/assets/content/sample.json").read_text(encoding="utf-8"))
    town = next(scene for scene in content["scenes"] if scene["id"] == args.site)
terrain = town["terrain"]
width, height = len(terrain[0]), len(terrain)
cells = {(x, y): kind for y, row in enumerate(terrain) for x, kind in enumerate(row)}


def channel_edge(start, end, step):
    left, right = cells[start], cells[end]
    dx, dy = step
    return all(kind == "w" or (kind == "v" and dx) or (kind == "h" and dy) for kind in (left, right))


runs = []
for x, y in cells:
    center = (x + 0.5, y + 0.5)
    for dx, dy in [(1, 0), (0, 1)]:
        neighbor = (x + dx, y + dy)
        if neighbor in cells and channel_edge((x, y), neighbor, (dx, dy)):
            runs.append(LineString([center, (center[0] + dx, center[1] + dy)]))
    if cells[x, y] == "w" and x in (0, width - 1):
        runs.append(LineString([center, (-11 if x == 0 else width + 11, center[1])]))

river = unary_union(runs).buffer(0.36, quad_segs=5)
river = river.buffer(0.12, quad_segs=5).buffer(-0.12, quad_segs=5).simplify(0.008)
shore = river.buffer(0.13, quad_segs=5).simplify(0.008)
ground = box(-14, -14, width + 14, height + 14).difference(river)

road_cells = {cell for cell, kind in cells.items() if kind in "rhv"}
road_fills = []
for x, y in sorted(road_cells):
    center = (x + 0.5, y + 0.5)
    road_fills.append(Point(center).buffer(0.44, quad_segs=5))
    for dx, dy in [(1, 0), (0, 1)]:
        if (x + dx, y + dy) in road_cells:
            road_fills.append(LineString([center, (center[0] + dx, center[1] + dy)]).buffer(0.44, quad_segs=5))
for exit in town["exits"]:
    a, b = exit["tile"], exit["returnTile"]
    end = (a["x"] + .5, a["y"] + .5)
    start = (b["x"] + .5, b["y"] + .5)
    if not (0 < a["x"] < width - 1 and 0 < a["y"] < height - 1):
        end = (end[0] + (end[0] - start[0]) * 3, end[1] + (end[1] - start[1]) * 3)
    road_fills.append(LineString([start, end]).buffer(.36, quad_segs=4))
for connector in town.get("connectors", []):
    road_fills.append(LineString([(x + .5, y + .5) for x, y in connector]).buffer(.40, quad_segs=5))
roads = unary_union(road_fills).buffer(0.055).buffer(-0.055).difference(river)
roads = unary_union([Polygon(part.exterior, [ring for ring in part.interiors if Polygon(ring).area >= .18])
                     for part in get_parts(roads)]).difference(river)


def triangles(shape):
    return [list(orient(part).exterior.coords)[:3] for part in get_parts(constrained_delaunay_triangles(shape))]


def rings(shape):
    return [list(ring.coords) for part in get_parts(shape) for ring in [part.exterior, *part.interiors]]


rng = random.Random(39)
pavers = []
deck_areas = unary_union([box(x - .16, y - .16, x + 1.16, y + 1.16)
                        for (x, y), kind in cells.items() if kind in "hv"])
paving_area = roads.buffer(-.04).difference(deck_areas)
for j in range(math.ceil(height / .225)):
    y = j * .225 + .015
    x = -.32 if j % 2 else 0
    while x < width:
        length = rng.uniform(.235, .43)
        shift = rng.uniform(-.012, .012)
        stone = box(x, y + shift, x + length - .020, y + .207 + shift)
        stone = stone.buffer(-.032).buffer(.032, quad_segs=2).intersection(paving_area)
        for part in get_parts(stone):
            if part.geom_type == "Polygon" and part.area > .019:
                pavers.append(list(orient(part).exterior.coords)[:-1])
        x += length

grass = []
for _ in range(5900):
    x, y = rng.uniform(0, width), rng.uniform(0, height)
    if cells.get((int(x), int(y))) != ".":
        continue
    point = Point(x, y)
    if shore.distance(point) < .13 or roads.distance(point) < .21:
        continue
    band = math.sin(2.1 * x + .7 * y) + math.cos(2.6 * y - .9 * x)
    if band > .80 and rng.random() < .65:
        grass.append((x, y))


geometry = {
    "id": town["id"],
    "terrain": terrain,
    "scenery": town["scenery"],
    "ground": triangles(ground),
    "water": triangles(river),
    "bank": triangles(shore.difference(river)),
    "river_edges": rings(river),
    "roads": triangles(roads),
    "pavers": pavers,
    "grass": grass,
}
(args.work_dir / "site_geometry.json").write_text(json.dumps(geometry, ensure_ascii=False), encoding="utf-8")
print(f"Prepared {town['id']}: {width} x {height}, {len(road_cells)} route cells")
