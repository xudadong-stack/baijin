"""Build rounded ground and water contours while keeping the atlas collision grid."""

import json
from argparse import ArgumentParser
from pathlib import Path

from shapely import constrained_delaunay_triangles, get_parts
from shapely.geometry import box
from shapely.geometry.polygon import orient
from shapely.ops import unary_union

from world_atlas import region_grid
from world_routes import TRANSIT, load_atlas, scene_id


def triangles(shape):
    return [list(orient(part).exterior.coords)[:3] for part in get_parts(constrained_delaunay_triangles(shape))]


def make(region):
    width, height = region["size"]
    walkable, _, _ = region_grid(region)
    dry = unary_union([box(x, y, x + 1, y + 1) for x, y in sorted(walkable)])
    dry = dry.buffer(-.19, quad_segs=4).buffer(.16, quad_segs=4)
    water_boxes = []
    for x, y, w, h in region.get("water", []):
        on_coast = region["theme"] == "coast"
        long_river = region["id"] == "wudang"
        left = -9 if not x else x
        right = width + 9 if x + w == width else x + w
        top = -9 if not y or long_river else y
        bottom = height + 9 if y + h == height or long_river else y + h
        if on_coast:
            left, right = -14, width + 14
        water_boxes.append(box(left, top, right, bottom))
    water = unary_union(water_boxes).buffer(-.12, quad_segs=4).buffer(.12, quad_segs=4)
    bank = water.buffer(.34, quad_segs=5)
    fringe = water.buffer(-.30, quad_segs=5)
    return {
        "walk": triangles(dry.difference(water)),
        "water": triangles(water),
        "bank": triangles(bank.difference(water)),
        "wash": triangles(water.difference(fringe)),
    }


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    for region in load_atlas()["regions"] + TRANSIT:
        path = args.output / scene_id(region["id"])
        path.mkdir(exist_ok=True)
        (path / "contours.json").write_text(json.dumps(make(region)), encoding="utf-8")


if __name__ == "__main__":
    main()
