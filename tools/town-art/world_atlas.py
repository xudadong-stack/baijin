"""Regenerate the north-up world atlas and check the mapped cells."""

import json
import os
from argparse import ArgumentParser
from functools import lru_cache
from pathlib import Path

from overview_layout import CORE, assemble, neighbors, reachable, steps


ROOT = Path(__file__).resolve().parents[2]
ATLAS = ROOT / "docs/art/world-atlas"
CONTENT = ROOT / "app/src/main/assets/content/sample.json"
PLATINUM_MAP = ROOT / "game-core/src/main/resources/content/platinum-map-and-equipment.json"
INK = "#243c37"
MUTED = "#50665d"
PAPER = "#f7f4ea"
WATER = "#639c9c"
BRIDGE = "#c1a77f"
PATH = "#ded3b6"
FLOOR = "#e6d0b7"
WALL = "#617064"
DOOR = "#3c7790"
PERSON = "#a34833"
RESERVED = "#9a6c26"
SERVICE = "#367359"
PLANNED_GATE = "#765e83"
THEMES = {
    "pine": ("#9eaa8d", "#d5ddc8"),
    "fort": ("#b7a58a", "#e3d4b7"),
    "snow": ("#a9bdc1", "#edf0e8"),
    "coast": ("#a1b4a7", "#d7e2ce"),
    "red": ("#b59781", "#ead4bd"),
    "garden": ("#a5b094", "#e3e2c9"),
    "boundary": ("#a9a3ac", "#e5dbe2"),
}


def load():
    content = json.loads(CONTENT.read_text(encoding="utf-8"))
    platinum_map = json.loads(PLATINUM_MAP.read_text(encoding="utf-8"))
    relocated = {location["id"]: location for location in platinum_map["relocatedLocations"]}
    content["locations"] = [relocated.get(location["id"], location) for location in content["locations"]]
    return (
        json.loads((ATLAS / "layout.json").read_text(encoding="utf-8")),
        content,
    )


def cell(point):
    return point["x"], point["y"]


def fmt(point):
    return f"({point[0]},{point[1]})"


def rectangle(bounds):
    x, y, width, height = bounds
    return {(u, v) for u in range(x, x + width) for v in range(y, y + height)}


def region_paving(region):
    """The authored road and courtyard surfaces used to place the existing artwork."""
    width, height = region["size"]
    interior = rectangle((1, 1, width - 2, height - 2))
    water = set().union(*(rectangle(bounds) for bounds in region.get("water", [])))
    bridges = region_bridges(region)
    rooms = set().union(*(rectangle(bounds) for _, _, bounds in region["zones"]))
    centerline = set().union(*(steps(list(map(tuple, road))) for road in region["roads"]))
    roads = (centerline | {adjacent for p in centerline for adjacent in neighbors(p)}) & interior
    ports = {tuple(port[2]) for port in region["ports"]}
    paving = ((rooms | roads | ports) - water) | bridges
    return paving, water - bridges, roads | bridges


@lru_cache(maxsize=1)
def region_collisions():
    return json.loads((ATLAS / "collision.json").read_text(encoding="utf-8"))


def region_grid(region):
    """Physical walkability audited against the Blender scene, including unpaved ground."""
    _, water, roads = region_paving(region)
    width, height = region["size"]
    rows = region_collisions()[region["id"]]
    assert len(rows) == height and all(len(row) == width and set(row) <= {".", "#"} for row in rows), region["id"]
    walkable = {(x, y) for y, row in enumerate(rows) for x, kind in enumerate(row) if kind == "."}
    # The rendered Wudang river extends to both map edges.
    if region["id"] == "wudang":
        water |= {(x, y) for x in (18, 19) for y in (0, height - 1)}
    assert not walkable & water, region["id"]
    return walkable, water, roads


def region_bridges(region):
    return set().union(*(rectangle(bounds) for bounds in region.get("bridges", [])))


def current_maps(content):
    locations = {location["id"]: location for location in content["locations"]}
    pursuit_profiles = set(content["pursuit"]["candidateNpcIds"])
    conditional = {content["herbDispute"]["carrierId"]}
    npcs = {actor["id"]: actor for actor in content["npcs"]}
    slots = {scene["id"]: [] for scene in content["scenes"]}
    for actor in content["npcs"]:
        if actor["id"] in pursuit_profiles or actor["id"] in {
            "sample_master", "town_sparring_partner", "town_trial_opponent", "herb_carrier_fang",
        }:
            continue
        location = locations[actor["locationId"]]
        kind = "conditional" if actor["id"] in conditional else "current"
        slots[location["sceneId"]].append(actor_slot(actor, location, kind))

    finale = content["finale"]
    duel = next(duel for duel in content["formalBattles"] if duel["id"] == finale["encounterId"])
    location = locations[finale["arenaLocationId"]]
    actor = npcs[duel["npcId"]]
    slots[location["sceneId"]].append(actor_slot(actor, location, "event"))
    return slots


def actor_slot(actor, location, kind):
    return actor["name"], cell(location["objectTile"]), cell(location["tile"]), kind


def connected(start, walkable):
    return reachable(start, lambda point: (n for n in neighbors(point) if n in walkable))


def check_cells(name, walkable, ports, spots, strict=True):
    exits = {point for _, _, point, _ in ports}
    returns = {point for _, _, _, point in ports}
    actors = {stand for _, stand, _, _ in spots}
    service = {use for _, _, use, _ in spots}
    assert len(actors) == len(spots) and len(service) == len(spots), name
    assert not actors & (exits | returns | service), (name, "occupied entrance or interaction", actors)
    assert not service & exits, (name, "interaction at gate")
    for actor, stand, use, _ in spots:
        assert use in neighbors(stand) and use in walkable, (name, actor, stand, use)
        if strict:
            assert stand in walkable, (name, actor, stand)
    for door, _, entrance, landing in ports:
        assert landing in walkable and landing != entrance, (name, door, landing)
        if strict:
            assert entrance in walkable and landing in neighbors(entrance), (name, door, entrance)
    if ports:
        available = (walkable | exits) - actors
        seen = connected(ports[0][3], available)
        assert (exits | returns | service) <= seen, (name, (exits | returns | service) - seen)
        if strict:
            assert seen == available, (name, "isolated floor", available - seen)


def validate(data, content, slots):
    world = data["world"]
    world_cells = rectangle((0, 0, *world["size"]))
    nodes = {key: tuple(point) for key, _, point, _ in world["nodes"]}
    assert len(nodes) == len(world["nodes"]) and set(nodes.values()) <= world_cells
    assert len(set(nodes.values())) == len(nodes)
    for start, end, _, line in world["routes"]:
        assert tuple(line[0]) == nodes[start] and tuple(line[-1]) == nodes[end]
        assert steps(list(map(tuple, line))) <= world_cells
    reached = reachable("pingan", lambda key: (
        end if key == start else start for start, end, _, _ in world["routes"] if key in (start, end)
    ))
    assert reached == set(nodes)
    town_x, town_y = nodes["pingan"]
    assert nodes["wudang"][0] < town_x
    assert nodes["snow"][0] < town_x and nodes["snow"][1] < town_y
    assert nodes["north-road"][1] < town_y and nodes["shang"][1] < nodes["north-road"][1]
    assert nodes["island"][0] > town_x and nodes["island"][1] < town_y
    assert nodes["wuzhi"][0] < town_x and nodes["wuzhi"][1] > town_y
    assert nodes["yunv"][1] > town_y and abs(nodes["yunv"][0] - town_x) <= 1
    assert nodes["time-end"][0] > town_x and nodes["time-end"][1] > town_y

    anchors = set()
    for region in data["regions"]:
        walkable, water, roads = region_grid(region)
        cells = rectangle((0, 0, *region["size"]))
        ports = region_ports(region)
        assert walkable | water | roads <= cells, region["id"]
        assert not walkable & water, region["id"]
        check_cells(region["id"], walkable, ports, region_spots(region))
        for code, _, point, _ in ports:
            assert region["id"] == "langhuan" or neighbors_on_map(point, cells) < 4, (region["id"], point)
            anchors.add((region["id"], code))

    current_doors = {}
    town_anchors = set()
    for scene in content["scenes"]:
        ports = scene_ports(scene)
        tiles = scene["tiles"]
        walkable = {(x, y) for y, row in enumerate(tiles) for x, kind in enumerate(row) if kind == "."}
        check_cells(scene["id"], walkable, ports, slots[scene["id"]], strict=False)
        planned, approaches = town_ports(data, scene["id"])
        installed = {(entrance, landing) for _, _, entrance, landing in ports}
        landmarks = {cell(location[key]) for location in content["locations"]
                     if location["sceneId"] == scene["id"] for key in ("tile", "objectTile")
                     if key in location}
        used = {point for _, _, entrance, landing in ports for point in (entrance, landing)}
        for code, _, entrance, landing in planned:
            assert code not in town_anchors
            town_anchors.add(code)
            if (entrance, landing) in installed:
                continue
            assert not ({entrance, landing} | approaches) & (used | landmarks), (scene["id"], code)
            assert landing in neighbors(entrance)
            assert 0 <= entrance[0] < len(tiles[0]) and 0 <= entrance[1] < len(tiles)
            assert neighbors_on_map(entrance, rectangle((0, 0, len(tiles[0]), len(tiles)))) < 4
        pending = [port for port in planned if (port[2], port[3]) not in installed]
        if pending:
            check_cells(scene["id"], walkable | approaches, ports + pending, slots[scene["id"]], strict=False)
        for door in scene["exits"]:
            current_doors[door["id"]] = door["destinationExitId"]
    assert all(current_doors[partner] == door for door, partner in current_doors.items())
    assert len(current_doors) == sum(len(scene["exits"]) for scene in content["scenes"])

    known_planned = anchors | {("wudang_sanqing", "sanqing_market")}
    linked = []
    for area, gate, target, target_gate in data["regionLinks"]:
        if area != "pingan":
            assert (area, gate) in known_planned
            linked.append((area, gate))
        else:
            assert gate in town_anchors
        assert (target, target_gate) in known_planned
        linked.append((target, target_gate))
    assert len(linked) == len(set(linked))
    assert set(linked) == known_planned - {("langhuan", "E1")}
    print(f"Checked {len(nodes)} world nodes, {len(data['regionLinks'])} planned links, "
          f"{len(anchors)} draft anchors, {len(town_anchors)} town connections, {len(content['scenes'])} current scenes, "
          f"{len(current_doors) // 2} current door pairs and {sum(map(len, slots.values()))} current NPC marks.")


def neighbors_on_map(point, cells):
    return sum(neighbor in cells for neighbor in neighbors(point))


def region_ports(region):
    return [(key, name, tuple(point), tuple(landing)) for key, name, point, landing in region["ports"]]


def region_spots(region):
    return [(name, tuple(stand), tuple(use), "reserved") for _, name, stand, use in region["spots"]]


def scene_ports(scene):
    return [(door["id"], door["name"], cell(door["tile"]), cell(door["returnTile"])) for door in scene["exits"]]


def town_ports(data, scene_id):
    ports, approaches = [], set()
    for code, scene, name, entrance, landing, paving in data["townPorts"]:
        if scene == scene_id:
            ports.append((code, name, tuple(entrance), tuple(landing)))
            approaches.update(map(tuple, paving))
    return ports, approaches


class Sheet:
    def __init__(self, width, height, font_path):
        from PIL import Image, ImageDraw, ImageFont

        self.image = Image.new("RGB", (width, height), PAPER)
        self.draw = ImageDraw.Draw(self.image)
        self.fonts = {size: ImageFont.truetype(str(font_path), size) for size in (14, 16, 18, 21, 24, 29, 38, 48)}

    def text(self, at, value, size=21, fill=INK, anchor="lt"):
        self.draw.text(at, value, font=self.fonts[size], fill=fill, anchor=anchor)

    def heading(self, title, detail):
        self.text((42, 32), title, 38)
        self.text((44, 89), detail, 21, MUTED)

    def save(self, path):
        self.image.save(path, optimize=True)


def dashed(draw, points, fill, width, dash=10, gap=7):
    for (x, y), (u, v) in zip(points, points[1:]):
        length = abs(u - x) + abs(v - y)
        if length == 0:
            continue
        dx, dy = (u - x) / length, (v - y) / length
        for start in range(0, length, dash + gap):
            end = min(start + dash, length)
            draw.line((x + dx * start, y + dy * start, x + dx * end, y + dy * end), fill, width)


def world_sheet(world, output, font):
    sheet = Sheet(1272, 1020, font)
    sheet.heading("白金 · 世界地图全览", "北向上　南向下　西向左　东向右　｜　示意距离，路口按图册落格")
    draw = sheet.draw
    x0, y0, scale = 60, 132, 16

    def xy(point):
        return x0 + point[0] * scale, y0 + point[1] * scale

    draw.rounded_rectangle((42, 118, 1230, 938), radius=18, fill="#e4e8d7")
    draw.polygon([xy(p) for p in [(61,0),(73,0),(73,50),(67,50),(63,44),(65,35),(61,26),(60,18),(56,12),(58,7)]], "#b4d0c9")
    draw.polygon([xy(p) for p in [(60,6),(66,5),(70,10),(68,14),(63,15),(60,12)]], "#dce2c5")
    draw.polygon([xy(p) for p in [(1,3),(8,1),(17,3),(16,10),(20,14),(8,15),(1,12)]], "#d5e1df")
    draw.polygon([xy(p) for p in [(2,24),(11,21),(17,23),(17,30),(9,32),(2,30)]], "#c8d3b7")
    draw.polygon([xy(p) for p in [(2,39),(10,37),(17,40),(17,46),(12,49),(4,48)]], "#e4cdb6")
    draw.polygon([xy(p) for p in [(26,42),(35,41),(42,43),(42,48),(28,49)]], "#cfd9b9")
    for line in (world["northRiver"], world["southRiver"]):
        points = [xy(point) for point in line]
        draw.line(points, "#a8c8bf", width=24, joint="curve")
        draw.line(points, WATER, width=11, joint="curve")
    for _, _, kind, line in world["routes"]:
        points = [xy(point) for point in line]
        draw.line(points, "#f7f4e7", width=11, joint="curve")
        if kind == "existing":
            draw.line(points, "#536f55", width=4, joint="curve")
        else:
            dashed(draw, points, {"planned": "#8c633e", "reserved": "#82737e", "ferry": "#2a6d77"}[kind], 4)

    for title, point in world["labels"]:
        sheet.text(xy(point), title, 16, MUTED, "mm")

    styles = {
        "hub": ("#3e5b4d", "#fff7dc"), "existing": ("#d9e5cb", INK),
        "mixed": ("#e5debd", INK), "planned": ("#f4eada", INK), "reserved": ("#e9e0e5", INK),
    }
    for key, title, point, status in world["nodes"]:
        x, y = xy(point)
        size = 29 if status == "hub" else 21
        width = int(draw.textlength(title, font=sheet.fonts[size])) + 34
        fill, letters = styles[status]
        draw.rounded_rectangle((x - width // 2, y - 20, x + width // 2, y + 20), 9, fill, "#929d87", 1)
        sheet.text((x, y - 1), title, size, letters, "mm")
        if key == "wudang":
            sheet.text((x, y - 27), "西岭山道 · 三清观", 14, MUTED, "mb")

    sheet.text((110, 158), "北", 18, INK, "mm")
    draw.polygon([(110, 174), (102, 195), (110, 190), (118, 195)], INK)
    legends = [(50, "#536f55", "已接入陆路"), (272, "#2a6d77", "双向渡线"),
               (490, "#82737e", "界门内剧情待定")]
    for x, color, label in legends:
        draw.line((x, 975, x + 34, 975), color, 4)
        sheet.text((x + 44, 975), label, 18, MUTED, "lm")
    sheet.text((1225, 975), "琅嬛福地单列传送图", 18, MUTED, "rm")
    sheet.save(output / "overview.png")


def tile_layer(sheet, width, height, size, fills):
    x0, y0 = 70, 158
    for y in range(height):
        for x in range(width):
            left, top = x0 + x * size, y0 + y * size
            sheet.draw.rectangle((left, top, left + size, top + size),
                                 fills.get((x, y), "#c9cdb9"), "#b7b9a5", 1)
    spacing = 2 if width < 24 else 3
    for x in range(0, width, spacing):
        sheet.text((x0 + x * size + size // 2, y0 - 18), str(x), 14, MUTED, "mm")
    for y in range(0, height, spacing):
        sheet.text((x0 - 17, y0 + y * size + size // 2), str(y), 14, MUTED, "mm")

    def center(point):
        x, y = point
        return x0 + x * size + size // 2, y0 + y * size + size // 2

    return center, y0 + height * size


def dot(sheet, point, size, color, label=None, hollow=False):
    x, y = point
    if hollow:
        sheet.draw.ellipse((x - size, y - size, x + size, y + size), outline=color, width=3)
    else:
        sheet.draw.ellipse((x - size, y - size, x + size, y + size), fill=color)
    if label:
        sheet.text((x, y), label, 14, "#ffffff", "mm")


def chip(sheet, point, label, color):
    x, y = point
    sheet.draw.rounded_rectangle((x - 14, y - 10, x + 14, y + 10), 4, color)
    sheet.text((x, y), label, 14, "#ffffff", "mm")


def port_label(index, key):
    if len(key) == 2 and key[0] == "H" and key[1].isdigit():
        return key, PLANNED_GATE
    return f"E{index}", DOOR


def area_sheet(title, detail, size, fills, ports, spots, zones, categories, filename, font):
    width, height = size
    tile = min(45, 1080 // width)
    block_size = max(len(ports), len(spots) + len(zones), 1)
    page_width = max(1180, tile * width + 138)
    sheet = Sheet(page_width, 270 + tile * height + block_size * 31, font)
    sheet.heading(title, detail)
    center, bottom = tile_layer(sheet, width, height, tile, fills)
    for code, _, box in zones:
        x, y, _, _ = box
        dot(sheet, center((x, y)), 10, "#53675a", code)
    for index, (key, _, point, landing) in enumerate(ports, 1):
        code, color = port_label(index, key)
        x, y = center(landing)
        sheet.draw.rectangle((x-5, y-5, x+5, y+5), outline=color, width=2)
        chip(sheet, center(point), code, color)
    for index, (_, stand, use, kind) in enumerate(spots, 1):
        color = PERSON if kind == "current" else RESERVED
        dot(sheet, center(use), 8, SERVICE, hollow=True)
        chip(sheet, center(stand), f"P{index}", color)

    heading = "出入口　方框＝回程落点"
    if any(port_label(index, port[0])[1] == PLANNED_GATE for index, port in enumerate(ports, 1)):
        heading += "　H＝拟建"
    sheet.text((70, bottom + 26), heading, 21, INK)
    detail_heading = categories if spots else "功能分区" if zones else "本场景无人物点位"
    sheet.text((612, bottom + 26), detail_heading, 21, INK)
    for index, (key, name, point, landing) in enumerate(ports, 1):
        code, color = port_label(index, key)
        sheet.text((70, bottom + 29 + 31 * index),
                   f"{code}　{name}　{fmt(point)} / {fmt(landing)}", 18, color)
    for index, (name, stand, use, kind) in enumerate(spots, 1):
        state = {"current": "", "conditional": "〔任务〕", "event": "〔剧情〕", "reserved": "〔预留〕"}[kind]
        sheet.text((612, bottom + 29 + 31 * index),
                   f"P{index}　{name}{state}　{fmt(stand)} / {fmt(use)}", 18, MUTED)
    for index, (code, name, _) in enumerate(zones, len(spots) + 1):
        sheet.text((612, bottom + 29 + 31 * index), f"{code}　{name}", 18, MUTED)
    sheet.text((70, sheet.image.height - 30), "坐标从左上 (0,0) 起　x 向东　y 向南　｜　北 ↑", 16, MUTED)
    sheet.text((612, sheet.image.height - 30), "浅色地面可走　蓝绿色为水面", 16, MUTED)
    sheet.save(filename)


def town_sheet(content, slots, output, font):
    layout = assemble(content)
    terrain = layout["terrain"]
    palette = {"r": PATH, "w": WATER, "h": BRIDGE, "v": BRIDGE, "f": FLOOR, ".": "#cbd4bb"}
    fills = {(x, y): palette[key] for y, row in enumerate(terrain) for x, key in enumerate(row)}
    sheet = Sheet(1220, 905, font)
    sheet.heading("平安镇 · 两街与五个外围分区", "60 × 36 排布　｜　外围分区为示意；屋内、支路及站位可查对应格图")
    for route in layout["connectors"]:
        for point in route:
            fills[tuple(point)] = PATH
    for scene in content["scenes"]:
        if scene["id"] in CORE:
            ox, oy = CORE[scene["id"]]
            for y, row in enumerate(scene["tiles"]):
                for x, kind in enumerate(row):
                    point = ox + x, oy + y
                    if kind == "#" and fills[point] != WATER:
                        fills[point] = "#acac99"
    center, bottom = tile_layer(sheet, 60, 36, 18, fills)
    for scene in content["scenes"]:
        if scene["id"] not in CORE:
            continue
        ox, oy = CORE[scene["id"]]
        for _, _, point, _ in scene_ports(scene):
            dot(sheet, center((point[0] + ox, point[1] + oy)), 5, DOOR)
        for _, stand, service, _ in slots[scene["id"]]:
            dot(sheet, center((stand[0] + ox, stand[1] + oy)), 5, PERSON)
            dot(sheet, center((service[0] + ox, service[1] + oy)), 5, SERVICE, hollow=True)
    labels = [
        ("北市街", (28, 9)), ("北郊林径", (34, 3)), ("西郊果园", (6, 30)), ("镇西", (19, 22)),
        ("镇东", (40, 22)), ("东郊田埂", (54, 24)), ("南郊岔路", (32, 31)),
    ]
    for label, point in labels:
        x, y = center(point)
        width = int(sheet.draw.textlength(label, font=sheet.fonts[18])) + 17
        sheet.draw.rounded_rectangle((x-width//2, y-13, x+width//2, y+13), 5, PAPER, "#929d87")
        sheet.text((x, y), label, 18, INK, "mm")
    sheet.text((70, bottom + 36), "蓝点：门与路口　　红点：常驻人物　　绿圈：交互格　　北 ↑", 18, MUTED)
    sheet.save(output / "pingan.png")


def render(data, content, slots, output, font):
    output.mkdir(parents=True, exist_ok=True)
    world_sheet(data["world"], output, font)
    town_sheet(content, slots, output, font)
    for region in data["regions"]:
        walkable, water, roads = region_grid(region)
        ground, zone = THEMES[region["theme"]]
        fills = {point: ground for point in rectangle((0, 0, *region["size"]))}
        fills.update({point: WATER for point in water})
        fills.update({point: PATH if point in roads else zone for point in walkable})
        fills.update({point: BRIDGE for point in region_bridges(region)})
        active_spots = {spot[1]: spot for spot in slots.get("world_" + region["id"].replace("-", "_"), [])}
        spots = [active_spots.pop(spot[1], spot) for spot in region_spots(region)]
        area_sheet(region["name"], region["note"], region["size"], fills, region_ports(region),
                   spots + list(active_spots.values()), region["zones"], "红点＝常驻人物　棕点＝预留　绿圈＝交互格",
                   output / f"{region['id']}.png", font)

    terrain = {"r": PATH, "w": WATER, "h": BRIDGE, "v": BRIDGE, ".": "#dce2cb", "f": FLOOR}
    for scene in content["scenes"]:
        if scene["id"].startswith("world_"):
            continue
        height, width = len(scene["tiles"]), len(scene["tiles"][0])
        surface = scene.get("terrain")
        fills = {}
        for y, row in enumerate(scene["tiles"]):
            for x, kind in enumerate(row):
                ground = terrain[surface[y][x]] if surface else terrain["."]
                obstacle = WALL if ground == FLOOR else "#acac99"
                fills[x, y] = ground if kind == "." or ground == WATER else obstacle
        planned, approaches = town_ports(data, scene["id"])
        gates = scene_ports(scene)
        installed = {(entrance, landing) for _, _, entrance, landing in gates}
        planned = [port for port in planned if (port[2], port[3]) not in installed]
        for point in approaches:
            if planned:
                fills[point] = "#e0d2e2"
        spots = slots[scene["id"]]
        zones = []
        if scene["id"] == "south_road":
            spots = [spot for spot in spots if spot[3] == "current"]
            zones = [["钓", "南郊鱼塘钓位 (7,3)", [7, 3, 1, 1]]]
        area_sheet(scene["name"], f"现行场景 · {scene['id']}　｜　{width} × {height} 格",
                   (width, height), fills, gates + planned, spots, zones,
                   "现有人物　绿圈＝交互格", output / f"current-{scene['id']}.png", font)


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Check data without writing images")
    parser.add_argument("--output", type=Path, default=ATLAS)
    default_font = Path(os.environ.get("WINDIR", "C:/Windows")) / "Fonts/msyh.ttc"
    parser.add_argument("--font", type=Path, default=default_font)
    args = parser.parse_args()
    data, content = load()
    slots = current_maps(content)
    validate(data, content, slots)
    if not args.check:
        render(data, content, slots, args.output, args.font)


if __name__ == "__main__":
    main()
