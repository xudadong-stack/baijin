"""Original furnishings for the north market inn and Sanqing kitchen."""

from bake_support import beam, pebble


def _place_setting(room, group, x, y, top, *, filled=False):
    m = room.mat
    beam(group, m.cloth[0], (x, y, top), (x, y, top + .061), .080, 18, taper=1.5)
    inset = m.cloth[4] if filled else m.cloth[3]
    beam(group, inset, (x, y, top + .061), (x, y, top + .065), .089, 18)
    for offset in (-.016, .016):
        room.solid(group, m.timber, (x + .153 + offset, y, top + .015),
                   (.018, .22, .023), face=True, bevel=.006, angle=.055)


def _dining_set(room, y, *, laid):
    group = "前厅饭桌与饭碗" if laid else "前厅茶桌与茶具"
    m = room.mat
    room.chief_table(group, 3.5, y, .78, .66, .52)
    for x in (2.5, 4.5):
        room.chief_table("前厅长凳", x, y, .52, .31, .28)
    if laid:
        _place_setting(room, group, 3.30, y - .12, .524, filled=True)
        _place_setting(room, group, 3.65, y + .16, .524)
        beam(group, m.clay, (3.70, y - .15, .524), (3.70, y - .15, .652), .076, 18, taper=.79)
        pebble(group, m.cloth[4], (3.70, y - .15, .651), (.066, .066, .028), 16)
    else:
        _place_setting(room, group, 3.30, y + .16, .524)
        _teapot(room, group, 3.57, y - .14, .524)


def _teapot(room, group, x, y, top):
    m = room.mat
    pebble(group, m.cloth[3], (x, y, top + .094), (.112, .095, .090), 18)
    beam(group, m.cloth[3], (x, y, top + .16), (x, y, top + .182), .066, 18, taper=.74)
    pebble(group, m.edge, (x, y, top + .186), (.026, .025, .019), 12)
    beam(group, m.cloth[3], (x + .071, y, top + .084), (x + .186, y - .054, top + .141), .037, 12, taper=.61)
    beam(group, m.cloth[3], (x - .083, y, top + .089), (x - .156, y, top + .143), .028, 12)
    beam(group, m.cloth[3], (x - .156, y, top + .143), (x - .069, y, top + .169), .027, 12)


def _stove(room, x, y, *, broad=False):
    group = "石灶、双锅与灰膛" if broad else "石灶、铁锅与蒸笼"
    m = room.mat
    room.solid(group, m.base, (x, y, .26), (1.70, .74, .49), face=True, bevel=.05)
    room.solid(group, m.pavers[2], (x, y, .53), (1.80, .82, .115), face=True, bevel=.035)
    for dx in (-.44, .44):
        room.solid(group, m.pavers[0], (x + dx, y + .34, .23), (.58, .090, .32), face=True)
        room.solid(group, m.dark, (x + dx, y + .389, .201), (.29, .025, .174), face=True, bevel=.030)
        room.solid(group, m.clay, (x + dx, y + .390, .139), (.16, .025, .038), face=True, bevel=.009)
    pebble(group, m.dark, (x - .42, y - .035, .594), (.29, .26, .097), 26)
    beam(group, m.base, (x - .42, y - .035, .672), (x - .42, y - .035, .710), .245, 26, taper=.88)
    room.solid(group, m.dark, (x - .42, y - .035, .719), (.115, .055, .047), face=True, bevel=.017)
    if broad:
        pebble(group, m.dark, (x + .42, y - .035, .599), (.29, .26, .107), 26)
        beam(group, m.cloth[3], (x + .42, y - .035, .677), (x + .42, y - .035, .689), .226, 24)
        beam(group, m.timber, (x + .55, y + .025, .695), (x + .76, y + .20, .713), .026, 10)
    else:
        for tier in range(2):
            z = .610 + tier * .106
            beam(group, m.cloth[4], (x + .43, y - .035, z), (x + .43, y - .035, z + .096), .229, 24)
            beam(group, m.edge, (x + .43, y - .035, z + .017), (x + .43, y - .035, z + .034), .232, 24)
        pebble(group, m.cloth[4], (x + .43, y - .035, .806), (.234, .234, .061), 24)
        room.solid(group, m.edge, (x + .43, y - .035, .876), (.14, .047, .036), face=True, bevel=.012)


def _prep_table(room, x, y):
    group = "切配案、菜板与木柄勺"
    m = room.mat
    room.chief_table(group, x, y, .76, .58, .56)
    room.solid(group, m.edge, (x - .085, y + .026, .581), (.48, .35, .044), face=True, bevel=.017)
    for dx, dy in ((-.17, -.05), (-.02, .06), (-.16, .12)):
        pebble(group, m.cloth[3], (x + dx, y + dy, .628), (.061, .035, .026), 12)
    beam(group, m.timber, (x + .11, y - .135, .589), (x + .255, y - .07, .604), .030, 10)
    pebble(group, m.table, (x + .258, y - .065, .605), (.068, .049, .028), 18)


def _water_jar(room, x, y, *, full):
    group = "水缸与汲水瓢"
    m = room.mat
    room.solid(group, m.timber, (x, y, .073), (.59, .57, .116), face=True, bevel=.018)
    pebble(group, m.clay, (x, y, .402), (.305, .300, .303), 24)
    beam(group, m.clay, (x, y, .580), (x, y, .692), .218, 24, taper=1.03)
    beam(group, m.dark if full else m.table, (x, y, .692), (x, y, .698), .173, 24)
    if full:
        beam(group, m.cloth[3], (x, y, .698), (x, y, .703), .152, 24)
        beam(group, m.edge, (x + .025, y - .017, .711), (x + .288, y + .086, .729), .027, 10)
        pebble(group, m.table, (x + .045, y - .014, .712), (.101, .079, .034), 18)
    else:
        room.solid(group, m.timber, (x, y, .72), (.13, .052, .049), face=True, bevel=.016)


def _grain_sack(room, x, y, *, color):
    group = "束口粮袋与垫板"
    m = room.mat
    room.solid(group, m.timber, (x, y, .08), (.73, .63, .14), face=True, bevel=.025)
    for dx, dy, z in ((-.13, -.11, .33), (.16, .10, .29)):
        pebble(group, m.cloth[color], (x + dx, y + dy, z), (.205, .162, z - .13), 18)
        beam(group, m.cloth[4], (x + dx, y + dy, z * 1.52),
             (x + dx, y + dy, z * 1.60), .083, 16, taper=.78)
        pebble(group, m.cloth[color], (x + dx, y + dy, z * 1.65), (.064, .063, .059), 16)


def _woodpile(room, x, y):
    group = "备灶柴与束绳"
    m = room.mat
    room.solid(group, m.dark, (x, y, .049), (.74, .62, .082), face=True, bevel=.016)
    for row in range(3):
        for index in range(4 - row):
            log_x = x + (index - (3 - row) / 2) * .138
            z = .146 + row * .109
            beam(group, m.timber, (log_x, y - .32, z), (log_x, y + .27, z), .064, 13)
            beam(group, m.edge, (log_x, y + .27, z), (log_x, y + .287, z), .053, 13)


def _screen(room):
    group = "客座隔屏"
    m = room.mat
    for x in (9.5, 10.5):
        room.solid(group, m.cloth[1], (x, 5.5, .47), (.81, .070, .74), face=True, bevel=.011)
        for border_x in (-.417, .417):
            room.solid(group, m.timber, (x + border_x, 5.5, .46), (.065, .135, .90), face=True)
            room.solid(group, m.edge, (x + border_x, 5.5, .10), (.075, .38, .085), face=True)
        for z in (.16, .67, .87):
            room.solid(group, m.edge, (x, 5.5, z), (.86, .107, .045), face=True, bevel=.013)
        for bar in range(-2, 3):
            room.solid(group, m.timber, (x + bar * .137, 5.5, .77), (.028, .095, .160), face=True, bevel=.008)


def furnish_inn(room):
    """Front dining hall, service counter, screened side seat, and rear cooking galley."""
    m = room.mat
    room.floor(8.86, .52, 12.52, 4.12, stone=True)
    room.wall((8.50, .45), (8.50, 3.96), .79)
    room.post(8.50, 3.87, .82)
    room.rug(6.50, 7.72, 1.10, 1.27, 5)
    _dining_set(room, 3.5, laid=True)
    _dining_set(room, 6.5, laid=False)
    group = "接待柜、宿簿与账格"
    room.solid(group, m.timber, (7.5, 3.0, .34), (.59, 1.80, .64), face=True)
    room.solid(group, m.table, (7.5, 3.0, .679), (.76, 1.88, .092), face=True)
    room.solid(group, m.cloth[4], (7.45, 2.6, .751), (.33, .40, .063), face=True, bevel=.011, angle=.12)
    room.solid(group, m.timber, (7.586, 2.6, .788), (.025, .37, .018), face=True, bevel=.008, angle=.12)
    for y in (2.34, 2.77, 3.23, 3.65):
        room.solid(group, m.edge, (7.19, y, .48), (.046, .345, .21), face=True, bevel=.014)
        room.solid(group, m.gold, (7.15, y, .492), (.072, .092, .039), face=True, bevel=.008)
    _screen(room)
    room.chief_table("隔屏小茶案", 11.50, 6.50, .67, .53, .48)
    _teapot(room, "隔屏小茶案", 11.50, 6.43, .484)
    room.chief_table("隔屏小凳", 11.50, 7.50, .47, .34, .27)
    _stove(room, 11.0, 1.5)
    _grain_sack(room, 10.5, 3.5, color=0)
    _prep_table(room, 11.50, 3.50)


def furnish_kitchen(room):
    """Sanqing kitchen with separate wet, dry, cutting, and serving stations."""
    room.floor(.46, .45, 8.54, 4.02, stone=True)
    room.rug(4.50, 6.20, .96, .86, 3)
    _stove(room, 2.0, 1.5, broad=True)
    _prep_table(room, 3.50, 2.50)
    _water_jar(room, 6.50, 1.50, full=True)
    _water_jar(room, 7.50, 1.50, full=False)
    _grain_sack(room, 7.50, 3.50, color=4)
    _grain_sack(room, 7.50, 4.50, color=0)
    _woodpile(room, 1.50, 4.50)
    _woodpile(room, 1.50, 5.50)
    group = "伙房盛碗长案"
    room.chief_table(group, 6.0, 3.50, 1.71, .65, .56)
    for x in (5.44, 5.91, 6.39):
        _place_setting(room, group, x, 3.42, .564)
