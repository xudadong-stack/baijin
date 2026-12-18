"""Lay out an original full-town draft around the project's two playable sectors."""

import json
from argparse import ArgumentParser
from collections import deque
from pathlib import Path


WIDTH, HEIGHT = 60, 36
CORE = {"town": (10, 17), "town_east": (30, 17)}
WATER = [
    [(0, 14), (4, 14), (4, 18), (9, 18)],
    [(4, 18), (4, 21), (9, 21)],
    [(4, 21), (4, 27), (9, 27)],
    [(50, 21), (54, 21), (54, 23), (57, 23), (57, 25), (58, 25), (58, 28), (59, 28)],
]
ROUTES = [
    ("北市西口", [(17, 16), (17, 12), (21, 12), (21, 10), (28, 10)]),
    ("北市东口", [(39, 16), (39, 13), (36, 13), (36, 10), (28, 10)]),
    ("北市回街", [(17, 14), (23, 14), (23, 12), (32, 12), (32, 13), (36, 13)]),
    ("北郊林径", [(28, 10), (28, 7), (31, 7), (31, 4), (34, 4)]),
    ("西郊果园", [(9, 20), (1, 20), (1, 28), (3, 28)]),
    ("西郊果棚", [(1, 24), (3, 24)]),
    ("西岸支路", [(7, 20), (7, 24), (8, 24), (8, 26)]),
    ("东郊田埂", [(50, 26), (59, 26)]),
    ("东郊支路", [(52, 26), (52, 30), (55, 30)]),
    ("南郊西路", [(20, 29), (20, 32), (27, 32), (27, 35)]),
    ("南郊东路", [(39, 29), (39, 33), (32, 33), (32, 32), (27, 32)]),
]
BRIDGES = {(4, 20): "h", (7, 21): "v", (58, 26): "h"}
LANDMARKS = {
    "北市街": (28, 10),
    "北郊林径": (34, 4),
    "西郊果园": (3, 28),
    "西岸步道": (8, 26),
    "东郊田埂": (55, 30),
    "南郊岔路": (27, 32),
}


def steps(points):
    cells = set(points)
    for (x1, y1), (x2, y2) in zip(points, points[1:]):
        assert x1 == x2 or y1 == y2
        cells.update((x, y) for x in range(min(x1, x2), max(x1, x2) + 1)
                     for y in range(min(y1, y2), max(y1, y2) + 1))
    return cells


def neighbors(cell):
    x, y = cell
    return ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1))


def water_neighbors(grid, cell):
    x, y = cell
    for u, v in neighbors(cell):
        if not (0 <= u < WIDTH and 0 <= v < HEIGHT):
            continue
        kinds = (grid[y][x], grid[v][u])
        if all(kind in ("w", "h" if x == u else "v") for kind in kinds):
            yield u, v


def reachable(start, next_cells):
    seen = {start}
    todo = deque([start])
    while todo:
        for cell in next_cells(todo.popleft()):
            if cell not in seen:
                seen.add(cell)
                todo.append(cell)
    return seen


def door_road(start, entrance, outside, passable, grid):
    paths = deque([[outside, entrance, start]])
    seen = {entrance, start}
    while paths:
        path = paths.popleft()
        x, y = path[-1]
        if grid[y][x] in "rhv":
            return path
        for cell in neighbors((x, y)):
            if cell in passable and cell not in seen:
                seen.add(cell)
                paths.append([*path, cell])
    raise ValueError(f"Could not connect outer door {entrance} to the sector road")


def assemble(content):
    grid = [["."] * WIDTH for _ in range(HEIGHT)]
    playable = set()
    occupied = set()
    exits = {}
    approaches = []
    entrances = []
    for scene in content["scenes"]:
        if scene["id"] not in CORE:
            continue
        ox, oy = CORE[scene["id"]]
        sector_passable = set()
        for y, row in enumerate(scene["terrain"]):
            for x, tile in enumerate(row):
                grid[oy + y][ox + x] = tile
                occupied.add((ox + x, oy + y))
                if scene["tiles"][y][x] == ".":
                    sector_passable.add((ox + x, oy + y))
        playable.update(sector_passable)
        for door in scene["exits"]:
            x, y = (door["tile"][axis] for axis in ("x", "y"))
            cell = (ox + x, oy + y)
            exits[door["id"]] = cell
            playable.add(cell)
            approaches.append({key: {"x": ox + door[key]["x"], "y": oy + door[key]["y"]}
                               for key in ("tile", "returnTile")})
            landing = approaches[-1]["returnTile"]
            entrances.append((cell, (landing["x"], landing["y"]), sector_passable))

    water = set().union(*(steps(route) for route in WATER))
    roads = set().union(*(steps(route) for _, route in ROUTES))
    assert not ((water | roads) & occupied), "The draft must preserve the two playable terrain layers"
    assert water & roads == set(BRIDGES), "Each country-road crossing needs a bridge"
    for x, y in water | roads:
        grid[y][x] = BRIDGES.get((x, y), "w" if (x, y) in water else "r")
    channel = {(x, y) for y, row in enumerate(grid) for x, tile in enumerate(row) if tile in "whv"}
    assert reachable((0, 14), lambda cell: water_neighbors(grid, cell)) == channel, "Connect the whole river"
    for (x, y), kind in BRIDGES.items():
        across = ((x, y - 1), (x, y + 1)) if kind == "h" else ((x - 1, y), (x + 1, y))
        along = ((x - 1, y), (x + 1, y)) if kind == "h" else ((x, y - 1), (x, y + 1))
        assert all(neighbor in water for neighbor in across), "The river must pass under the bridge"
        assert all(neighbor in roads for neighbor in along), "A bridge needs two road approaches"

    # Draw the connection through the existing walkable approach, even where
    # the local scene ends on bare ground rather than a dedicated road tile.
    connectors = []
    for entrance, landing, passable in entrances:
        for outside in neighbors(entrance):
            if outside in roads:
                connectors.append(door_road(landing, entrance, outside, passable, grid))

    # Existing town exits act as anchors for the draft network.
    playable.update(roads)
    seen = reachable(exits["town_home_door"], lambda cell: (n for n in neighbors(cell) if n in playable))
    assert all(point in seen for point in LANDMARKS.values()), "Connect all proposed districts to the town"
    assert all(point in seen for point in exits.values()), "Preserve all existing door approaches"
    return {
        "id": "town_overview",
        "terrain": ["".join(row) for row in grid],
        "scenery": [],
        "exits": approaches,
        "core": CORE,
        "routes": ROUTES,
        "landmarks": LANDMARKS,
        "bridges": [[x, y, kind] for (x, y), kind in sorted(BRIDGES.items())],
        "connectors": connectors,
        "existingExits": exits,
    }


def main():
    parser = ArgumentParser()
    parser.add_argument("work_dir", type=Path)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[2]
    content = json.loads((root / "app/src/main/assets/content/sample.json").read_text(encoding="utf-8"))
    layout = assemble(content)
    args.work_dir.mkdir(parents=True, exist_ok=True)
    (args.work_dir / "overview_layout.json").write_text(json.dumps(layout, ensure_ascii=False, indent=2) + "\n",
                                                       encoding="utf-8")
    print(f"{WIDTH} x {HEIGHT}: two playable sectors, six draft destinations, three new bridge approaches")


if __name__ == "__main__":
    main()
