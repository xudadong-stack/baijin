"""Compile the atlas regions and their approaches into playable scene definitions."""

import json
from argparse import ArgumentParser
from copy import deepcopy

from world_atlas import CONTENT, ATLAS, ROOT, connected, rectangle, region_bridges, region_collisions, region_grid


TRANSIT = [
    {
        "id": "north-bridge", "name": "北渡桥", "theme": "pine", "size": [23, 17],
        "zones": [["A", "南岸候渡坪", [12, 12, 8, 4]], ["B", "北岸石阶", [4, 2, 8, 4]]],
        "roads": [[[16, 16], [16, 13], [11, 13], [11, 4], [7, 4], [7, 0]]],
        "water": [[0, 7, 23, 3]], "bridges": [[10, 7, 3, 3]],
        "ports": [["E1", "回北市", [16, 16], [16, 15]], ["E2", "往北路岔口", [7, 0], [7, 1]]],
        "spots": [],
    },
    {
        "id": "south-crossing", "name": "南渡桥与南岸三岔", "theme": "garden", "size": [31, 22],
        "zones": [["A", "北岸桥台", [10, 2, 10, 3]], ["B", "三岔路亭", [10, 10, 9, 6]],
                  ["C", "西坡旧窑边", [3, 12, 5, 4]], ["D", "东岸树坪", [21, 15, 6, 5]]],
        "roads": [[[14, 0], [14, 21]], [[0, 14], [14, 14], [18, 14], [18, 17], [30, 17]]],
        "water": [[0, 6, 31, 3]], "bridges": [[13, 6, 3, 3]],
        "ports": [["E1", "回南郊", [14, 0], [14, 1]], ["E2", "往五指山", [0, 14], [1, 14]],
                  ["E3", "往玉女峰", [14, 21], [14, 20]], ["E4", "往东南界址", [30, 17], [29, 17]]],
        "spots": [],
    },
]


def scene_id(area):
    return "world_" + area.replace("-", "_")


def load_atlas():
    return json.loads((ATLAS / "layout.json").read_text(encoding="utf-8"))


def tile(point):
    return dict(zip(("x", "y"), point))


def portal_key(area, port):
    return f"{scene_id(area)}_{port.lower()}"


def portal(key, name, gate, landing, partner):
    dx, dy = gate[0] - landing[0], gate[1] - landing[1]
    return {
        "id": key, "name": name, "tile": tile(gate),
        "direction": {(1, 0): "EAST", (-1, 0): "WEST", (0, 1): "SOUTH", (0, -1): "NORTH"}[dx, dy],
        "returnTile": tile(landing), "destinationExitId": partner,
    }


def connections(atlas):
    def end(area, gate):
        if area == "pingan":
            return "town_atlas_" + gate.lower()
        if area == "wudang_sanqing":
            return gate
        return portal_key(area, gate)

    links = [
        (end(area, port), end(target, target_port))
        for area, port, target, target_port in atlas["regionLinks"]
        if port not in {"H2", "H4"}
    ]
    links.extend([
        (end("pingan", "H2"), end("north-bridge", "E1")),
        (end("north-bridge", "E2"), end("north-road", "E1")),
        (end("pingan", "H4"), end("south-crossing", "E1")),
        (end("south-crossing", "E2"), end("wuzhi", "E1")),
        (end("south-crossing", "E3"), end("yunv", "E1")),
        (end("south-crossing", "E4"), end("time-end", "E1")),
    ])
    pairs = {}
    for left, right in links:
        assert left not in pairs and right not in pairs, (left, right)
        pairs.update({left: right, right: left})
    return pairs


def region_scene(region, pairs):
    walkable, water, roads = region_grid(region)
    bridges = region_bridges(region)
    width, height = region["size"]
    ports = region["ports"]
    first_land = tuple(ports[0][3])
    assert walkable == connected(first_land, walkable), region["id"]
    reserved = {tuple(point) for _, _, point, _ in region["spots"]}
    services = {tuple(point) for _, _, _, point in region["spots"]}
    assert (reserved | services) <= walkable, region["id"]
    assert services <= connected(first_land, walkable - reserved), region["id"]
    water_directions = {point: "h" if bounds[2] < bounds[3] else "v"
                        for bounds in region.get("water", []) for point in rectangle(bounds) & bridges}
    return {
        "id": scene_id(region["id"]),
        "name": region["name"],
        "tiles": ["".join("." if (x, y) in walkable else "#" for x in range(width)) for y in range(height)],
        "exits": [
            portal(portal_key(region["id"], code), name, gate, landing,
                   pairs[portal_key(region["id"], code)])
            for code, name, gate, landing in ports
        ],
        "terrain": ["".join(water_directions.get((x, y), "w" if (x, y) in water else
                            "r" if (x, y) in roads else ".") for x in range(width)) for y in range(height)],
    }


def preserve_indoor_entries(scene, previous, indoor_exits):
    atlas_exits = {door["id"] for door in scene["exits"]}
    for door in previous.get("exits", []):
        if door.get("destinationExitId") not in indoor_exits or door["id"] in atlas_exits:
            continue
        scene["exits"].append(door)
        x, y = door["tile"]["x"], door["tile"]["y"]
        for key in ("tiles", "terrain"):
            line = scene[key][y]
            scene[key][y] = line[:x] + previous[key][y][x] + line[x + 1:]


def updated_content(content, atlas):
    pairs = connections(atlas)
    # Retain the approach scene IDs and their existing tiles, keeping old saves valid.
    updates = {}
    original = {scene["id"]: scene for scene in content["scenes"]}
    for code, area, name, gate, landing, paving in atlas["townPorts"]:
        scene = deepcopy(original[area])
        key = "town_atlas_" + code.lower()
        new_portal = portal(key, name, gate, landing, pairs[key])
        scene["exits"] = [{**entry, **new_portal} if entry["id"] == key else entry
                          for entry in scene["exits"] if entry["id"] != "market_sanqing"]
        if not any(entry["id"] == key for entry in scene["exits"]):
            scene["exits"].append(new_portal)
        for x, y in [gate, *paving]:
            for field, mark in (("terrain", "r"), ("tiles", ".")):
                line = scene[field][y]
                scene[field][y] = line[:x] + mark + line[x + 1:]
        updates[area] = scene
    sanqing = deepcopy(original["wudang_sanqing"])
    west_gate = next(e for e in sanqing["exits"] if e["id"] == "sanqing_market")
    west_gate.update(name="西岭山道", destinationExitId=pairs["sanqing_market"])
    updates[sanqing["id"]] = sanqing
    new = [region_scene(region, pairs) for region in atlas["regions"] + TRANSIT if region["id"] != "langhuan"]
    indoor_exits = {door["id"] for scene in original.values() if scene.get("indoors") for door in scene["exits"]}
    for scene in new:
        preserve_indoor_entries(scene, original.get(scene["id"], {}), indoor_exits)
    updates.update({scene["id"]: scene for scene in new})
    return updates


def replace_scenes(raw, updates):
    """Rewrite only changed scene objects, preserving the rest of the content file."""
    start = raw.index("[", raw.index('"scenes"')) + 1
    decoder = json.JSONDecoder()
    chunks = []
    cursor = start
    while True:
        index = cursor
        while raw[index].isspace() or raw[index] == ",":
            index += 1
        if raw[index] == "]":
            break
        row, consumed = decoder.raw_decode(raw[index:])
        end = index + consumed
        chunks.append(raw[cursor:index] + (encode(updates.pop(row["id"])) if row["id"] in updates else raw[index:end]))
        cursor = end
    chunks.extend(",\n    " + encode(scene) for scene in updates.values())
    return raw[:start] + "".join(chunks) + raw[cursor:]


def encode(scene):
    return json.dumps(scene, indent=2, ensure_ascii=False).replace("\n", "\n    ")


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true", help="Synchronize the affected packaged scenes")
    args = parser.parse_args()
    raw = CONTENT.read_text(encoding="utf-8")
    content = json.loads(raw)
    updates = updated_content(content, load_atlas())
    langhuan_path = ROOT / "game-core/src/main/resources/content/platinum-map-and-equipment.json"
    langhuan_raw = langhuan_path.read_text(encoding="utf-8")
    langhuan = json.loads(langhuan_raw)["langhuan"]
    langhuan_tiles = region_collisions()["langhuan"]
    if args.write:
        CONTENT.write_text(replace_scenes(raw, updates.copy()), encoding="utf-8", newline="\n")
        content = json.loads(CONTENT.read_text(encoding="utf-8"))
        if langhuan["tiles"] != langhuan_tiles:
            start = langhuan_raw.index("[", langhuan_raw.index('"tiles"', langhuan_raw.index('"langhuan"')))
            _, length = json.JSONDecoder().raw_decode(langhuan_raw[start:])
            rows = json.dumps(langhuan_tiles, indent=2).replace("\n", "\n    ")
            updated = langhuan_raw[:start] + rows + langhuan_raw[start + length:]
            langhuan_path.write_text(updated, encoding="utf-8", newline="\n")
            langhuan = json.loads(updated)["langhuan"]
    scenes = {scene["id"]: scene for scene in content["scenes"]}
    assert all(scenes.get(key) == scene for key, scene in updates.items()), "Run world_routes.py --write"
    assert langhuan["tiles"] == langhuan_tiles, "Run world_routes.py --write for Langhuan"
    doors = {gate["id"]: gate for scene in scenes.values() for gate in scene["exits"]}
    pairs = connections(load_atlas())
    assert all(doors[key]["destinationExitId"] == target for key, target in pairs.items())
    print(f"Verified {len(updates) - 5} playable atlas scenes and {len(pairs) // 2} new two-way links.")


if __name__ == "__main__":
    main()
