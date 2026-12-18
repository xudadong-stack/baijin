"""Shop fittings for Ping'an Town's cutaway interiors."""

from bake_support import beam, occluders, paint, pebble


def _counter(room, name, x, y, width, *, face_material=None):
    m = room.mat
    room.solid(name, m.timber, (x, y, .06), (width - .12, .59, .12), face=True)
    room.solid(name, face_material or m.table, (x, y, .30), (width - .14, .54, .42), face=True)
    room.solid(name, m.edge, (x, y, .56), (width, .73, .11), face=True)
    for dx in (-width / 2 + .16, width / 2 - .16):
        room.solid(name, m.timber, (x + dx, y + .285, .3), (.10, .08, .44), face=True)
    return .615


def _shelf(room, name, x, y, width):
    m = room.mat
    room.solid(name, m.table, (x, y - .25, .51), (width, .09, 1.02), face=True)
    for dx in (-width / 2 + .053, width / 2 - .053):
        room.solid(name, m.timber, (x + dx, y, .52), (.106, .55, 1.04), face=True)
    for z in (.15, .54, .96):
        room.solid(name, m.edge, (x, y + .015, z), (width, .61, .071), face=True)


def _chest(room, name, x, y, width, depth, height, material=None):
    m = room.mat
    room.solid(name, material or m.table, (x, y, height / 2), (width, depth, height), face=True)
    room.solid(name, m.edge, (x, y, height + .024), (width + .045, depth + .04, .07), face=True)
    for dx in (-width * .29, width * .29):
        room.solid(name, m.timber, (x + dx, y + depth / 2, height * .52), (.075, .029, height), face=True)
    room.solid(name, m.gold, (x, y + depth / 2 + .021, height * .71), (.087, .035, .090), face=True)


def _jar(name, m, x, y, top, radius, *, tall=1):
    occluders.add(name)
    pebble(name, m.clay, (x, y, top + radius * tall), (radius, radius, radius * tall), 12)
    rim = top + radius * tall * 1.68
    beam(name, m.clay, (x, y, rim), (x, y, rim + .062), radius * .52, 12, taper=1.12)
    beam(name, m.dark, (x, y, rim + .062), (x, y, rim + .067), radius * .43, 12)


def furnish_general_store(room):
    m = room.mat
    green = paint("杂货店青漆柜面", "496F61", mottling="789582", scale=13)
    wicker = paint("鱼箩藤编", "AE8350", mottling="D8AE71", scale=16, relief=.15)
    fish = paint("银青鱼鳞", "9CAEB0", .45)
    room.rug(5.50, 6.08, 1.48, 1.03, 3)

    shelves = "杂货店货架与茶米"
    _shelf(room, shelves, 3.00, 1.44, 3.66)
    for x, radius, tall in ((1.57, .18, .83), (2.02, .14, 1.12), (2.43, .17, .99), (4.27, .16, .97)):
        _jar(shelves, m, x, 1.47, .58, radius, tall=tall)
    for x, size, hue in ((2.99, .20, 0), (3.43, .19, 4), (3.81, .16, 2)):
        for z in (.26, .39):
            room.solid(shelves, m.cloth[hue], (x, 1.48, z), (size * 1.77, .39, .091), face=True, bevel=.023)
    for x, y in ((8.36, 1.38), (8.72, 1.65), (9.08, 1.42)):
        _chest(room, "待清点的码箱", x, y, .49, .44, .34)
    for x, y in ((9.49, 1.36), (9.58, 1.70)):
        pebble("粮袋", m.cloth[4], (x, y, .19), (.204, .162, .215), 12)
    occluders.add("粮袋")

    checkout = "杂货主柜与算盘"
    top = _counter(room, checkout, 4.50, 4.50, 2.74, face_material=green)
    room.solid(checkout, m.timber, (4.41, 4.52, top + .024), (.46, .28, .05), face=True)
    for x in (4.24, 4.30, 4.36, 4.42, 4.48, 4.54, 4.60):
        beam(checkout, m.edge, (x, 4.415, top + .062), (x, 4.622, top + .062), .009, 6)
        for y in (4.45, 4.49, 4.58):
            pebble(checkout, m.gold, (x, y, top + .066), (.014, .022, .016), 7)
    room.solid(checkout, m.cloth[0], (5.26, 4.53, top + .026), (.40, .29, .047), face=True, angle=.09)
    _jar(checkout, m, 3.60, 4.55, top, .139)

    receiving = "鱼货副柜与竹箩"
    top = _counter(room, receiving, 9.00, 4.50, 1.73)
    beam(receiving, wicker, (8.61, 4.48, top), (8.61, 4.48, top + .108), .24, 16, taper=1.10)
    beam(receiving, m.dark, (8.61, 4.48, top + .108), (8.61, 4.48, top + .111), .217, 16)
    for dx, dy, angle in ((-.064, -.072, .45), (.071, .042, -.37), (-.069, .093, .15)):
        x, y = 8.61 + dx, 4.48 + dy
        room.solid(receiving, fish, (x, y, top + .132), (.26, .068, .032), face=True, bevel=.014, angle=angle)
    room.solid(receiving, m.cloth[1], (9.39, 4.50, top + .072), (.53, .40, .12), face=True, bevel=.046, angle=-.12)


def furnish_weapon_shop(room):
    m = room.mat
    iron = paint("兵器铺熟铁与铁砧", "414B51", roughness=.55, mottling="65737C", scale=10)
    edge = paint("兵器铺银灰刃面", "B4C1C2", roughness=.39)
    red = paint("兵器铺暗朱木架", "773F36", mottling="9B6550", scale=13)
    room.rug(5.50, 6.15, 1.44, 1.0, 5)

    rack = "刀剑和长柄兵器陈列架"
    for x in (2.30, 4.35, 6.70):
        room.solid(rack, red, (x, 1.45, .54), (.15, .48, 1.08), face=True)
        room.solid(rack, m.base, (x, 1.48, .093), (.28, .66, .15), face=True)
    for z in (.24, .74, .98):
        room.solid(rack, m.timber, (4.50, 1.44, z), (4.47, .24, .11), face=True)

    # Alternating short blades and long wooden handles give the rack a varied outline.
    blades = ((2.61, .72, -.16), (3.08, .59, .19), (3.68, .73, -.12),
              (4.69, .64, -.22), (5.15, .78, .16), (5.74, .63, -.27))
    for x, length, lean in blades:
        y = 1.65
        hilt = (x, y, .40)
        tip = (x + lean, y, .40 + length)
        beam(rack, edge, hilt, tip, .053, 4, taper=.25)
        room.solid(rack, m.gold, hilt, (.26, .085, .055), face=True)
        beam(rack, m.timber, (x - lean * .24, y, .21), hilt, .048, 6)
    for x, z in ((4.04, 1.31), (6.11, 1.33), (6.43, 1.26)):
        beam(rack, m.edge, (x, 1.65, .14), (x - .13, 1.61, z - .12), .033, 8)
        beam(rack, iron, (x - .13, 1.61, z - .12), (x - .14, 1.61, z), .076, 4, taper=.35)

    for x, y, w in ((8.46, 1.32, .61), (9.37, 1.30, .67), (9.45, 1.68, .59)):
        _chest(room, "北墙铁器周转箱", x, y, w, .30, .30)
    for x, y in ((1.43, 4.45), (2.47, 4.49)):
        _chest(room, "验货木箱", x, y, .72, .67, .45, red)

    workbench = "检修台与铁砧"
    top = _counter(room, workbench, 9.00, 3.48, 1.69, face_material=m.base)
    room.solid(workbench, iron, (8.61, 3.45, top + .14), (.34, .25, .28), face=True, bevel=.050)
    room.solid(workbench, iron, (8.61, 3.45, top + .272), (.63, .23, .11), face=True, bevel=.065)
    room.solid(workbench, edge, (8.61, 3.45, top + .333), (.56, .17, .033), face=True)
    for x, angle in ((9.18, .28), (9.44, -.29), (9.59, .51)):
        room.solid(workbench, m.timber, (x, 3.49, top + .044), (.082, .39, .067), face=True, angle=angle)
        room.solid(workbench, iron, (x, 3.34, top + .049), (.19, .10, .094), face=True, angle=angle)
    group = "铺内测量板与刀鞘"
    room.chief_table(group, 7.48, 4.50, .72, .47, .43)
    room.solid(group, m.cloth[4], (7.46, 4.51, .448), (.58, .32, .041), face=True)
    room.solid(group, iron, (7.48, 4.51, .474), (.47, .093, .028), face=True, angle=-.30)


def furnish_pawnshop(room):
    m = room.mat
    lacquer = paint("当铺深枣漆木", "633E3B", mottling="8D5A51", scale=12)
    felt = paint("估价深青毡", "38534E", mottling="536D62", scale=11)
    room.rug(4.52, 6.02, 1.26, .92, 2)

    storage = "票据格与抵押品架"
    _shelf(room, storage, 2.50, 1.42, 2.71)
    for x in (1.72, 2.27, 2.82, 3.28):
        room.solid(storage, lacquer, (x, 1.43, .386), (.47, .48, .38), face=True)
        room.solid(storage, m.gold, (x, 1.682, .397), (.091, .04, .065), face=True)
        room.solid(storage, m.cloth[4], (x, 1.50, .695), (.33, .33, .21), face=True, bevel=.035)
        for offset in (-.085, .043, .123):
            room.solid(storage, m.cloth[0], (x + offset, 1.61, .816), (.031, .17, .045), face=True)
    for x in (6.45, 7.32):
        _chest(room, "带锁当物木箱", x, 1.50, .75, .72, .62, lacquer)

    estimator = "估价高柜、木栏和秤盘"
    top = _counter(room, estimator, 4.00, 3.48, 3.71, face_material=lacquer)
    cabinet_front = 3.736
    for x in (2.46, 2.71, 2.96, 3.21, 3.46, 4.61, 4.86, 5.11, 5.36, 5.61):
        room.solid(estimator, m.timber, (x, cabinet_front, top + .147), (.062, .065, .30), face=True)
    for x in (2.96, 5.11):
        room.solid(estimator, m.edge, (x, cabinet_front, top + .303), (1.18, .094, .061), face=True)
    room.solid(estimator, felt, (4.01, 3.47, top + .013), (.90, .44, .026), face=True)
    x, y = 4.02, 3.39
    beam(estimator, m.gold, (x, y, top), (x, y, top + .34), .024, 10)
    beam(estimator, m.gold, (x - .34, y, top + .29), (x + .34, y, top + .31), .021, 8)
    for dx, dz in ((-.30, .29), (.30, .31)):
        for dy in (-.11, .11):
            beam(estimator, m.timber, (x + dx, y, top + dz), (x + dx, y + dy, top + .119), .009, 5)
        beam(estimator, m.gold, (x + dx, y, top + .103), (x + dx, y, top + .121), .14, 14, taper=1.13)

    room.chief_table("堂内等候长凳", 3.0, 5.51, 1.67, .43, .32)
    side = "侧案账簿与笔砚"
    room.chief_table(side, 6.50, 3.47, .73, .57, .52)
    room.solid(side, m.cloth[0], (6.36, 3.49, .555), (.27, .38, .07), face=True, angle=.14)
    room.solid(side, m.dark, (6.71, 3.54, .553), (.16, .21, .067), face=True)
    beam(side, m.edge, (6.65, 3.28, .544), (6.80, 3.44, .55), .014, 7)
