"""Cutaway interiors for Shang Fort's main hall, upper gallery and guest rooms."""

import math
import os
from pathlib import Path

import bpy

from bake_support import beam, paint, pebble


SHANG_INTERIORS = {
    "shang_main_hall", "shang_upper_hall", "shang_guest_room_1", "shang_guest_room_2",
    "shang_guest_room_3", "shang_guest_room_4",
}


def plaque(room, text, x, y, height, font, *, letter_size=.196):
    """Timber plaques face south so labels remain legible from the map camera."""
    room.solid(f"{text}匾", room.mat.indigo, (x, y, height),
               (len(text) * .235 + .17, .069, .30), face=True, bevel=.02)
    curve = bpy.data.curves.new(f"{text}刻字", "FONT")
    curve.body = text
    curve.font = font
    curve.align_x = "CENTER"
    curve.align_y = "CENTER"
    curve.size = letter_size
    curve.extrude = .002
    curve.materials.append(room.mat.ink)
    label = bpy.data.objects.new(f"{text}题字", curve)
    label.location = (x, -y-.039, height)
    label.rotation_euler.x = math.pi / 2
    bpy.context.scene.collection.objects.link(label)


def wall_run(room, doors, direction, bound, length, height):
    horizontal = direction in {"NORTH", "SOUTH"}

    def position(along):
        return (along, bound) if horizontal else (bound, along)

    slots = sorted(e["tile"]["x" if horizontal else "y"]+.5 for e in doors if e["direction"] == direction)
    start = .43
    for slot in slots:
        if slot-.48 > start:
            room.wall(position(start), position(slot-.48), height)
        if direction in {"WEST", "EAST"}:
            room.threshold(*position(slot), north_south=False, exterior=True)
        start = slot+.48
    if start < length-.43:
        room.wall(position(start), position(length-.43), height)


def staircase(room, door, font):
    x, y = (door["tile"][axis]+.5 for axis in ("x", "y"))
    up = door["direction"] == "NORTH"
    group = "西木梯" if "west" in door["id"] else "东木梯"
    front = 1 if up else -1
    room.solid(group, room.mat.dark, (x, y, .042), (.94, .93, .063), face=True)
    if up:
        room.rect(group, room.mat.edge, x-.39, .42, x+.39, y-.43, .35, .12, face=True)
    for index in range(5):
        rise = .035 + (index if up else 4-index)*.072
        step_y = y+front*(.40-index*.198)
        room.solid(group, room.mat.edge, (x, step_y, rise/2+.024), (.78, .198, rise), face=True, bevel=.012)
    for side in (-1, 1):
        px = x+side*.462
        for offset, height in ((.395,.40),(-.394,.58)):
            room.solid(group, room.mat.timber, (px, y+front*offset, height*.5), (.089,.089,height), face=True)
        beam(group, room.mat.timber, (px,y+front*.395,.373), (px,y-front*.395,.548), .048, 7)
    plaque(room, "上楼" if up else "下楼", x, y-.33, .86, font)


def shell(room, font):
    w, h = room.width,room.height
    doors = room.site["exits"]
    room.rect("灰石台基",room.mat.base,.24,.22,w-.24,h-.16,.008,.24)
    room.floor(.43,.43,w-.43,h-.43,stone=room.id=="shang_main_hall")
    for side in ("NORTH","WEST","EAST","SOUTH"):
        length = w if side in {"NORTH","SOUTH"} else h
        bound = {"NORTH": .43, "SOUTH": h-.43, "WEST": .43, "EAST":w-.43}[side]
        wall_run(room, doors, side, bound, length, {"NORTH":.86,"WEST":.51,"EAST":.51,"SOUTH":.31}[side])
    for x,y in ((.43,.43),(w-.43,.43),(.43,h-.43),(w-.43,h-.43)):
        room.post(x,y,.83 if y<1 else .52)
    room.lattice(w*.36,.57,1.30)
    room.lattice(w*.64,.57,1.30)
    for door in doors:
        if "_stairs_" in door["id"]:
            staircase(room, door, font)
        elif door["direction"] == "SOUTH":
            x=door["tile"]["x"]+.5
            room.threshold(x,h-.43,True,True)
            room.rect("进厅石阶", room.mat.base,x-.42,h-.38,x+.42,h+.05,.026,.10)
        elif door["id"] == "shang_guest_room_2_entry":
            # Mount the marker by the luggage chest so its face is level with the doorway
            # and clears the joystick. The sign shares the chest's blocked floor tile.
            room.solid("客房二匾座", room.mat.timber, (3.80, 7.46, .78),
                       (.10, .11, .78), face=True, bevel=.012)
            plaque(room, f"←{door['name']}", 3.90, 7.50, 1.22, font, letter_size=.23)
        elif door["direction"] in {"WEST", "EAST"}:
            x=.71 if door["direction"]=="WEST" else w-.71
            plaque(room, door["name"], x, door["tile"]["y"] + .20, .73, font)


def vessel(room, label, x, y, *, low=False):
    mat = room.mat.indigo if low else room.mat.clay
    scale = .33 if low else .55
    pebble(label,mat,(x,y,scale*.48),(.26,.25,scale*.47),16)
    beam(label,mat,(x,y,scale*.75),(x,y,scale*.97),.172,14)
    beam(label,room.mat.dark,(x,y,scale*.97),(x,y,scale*.99),.129,14)
    room.solid(label,room.mat.edge,(x,y,.035),(.42,.40,.061),face=True)


def knife_rack(room, label, x, y, width):
    mat = room.mat
    room.solid(label,mat.timber,(x,y,.32),(width,.21,.40),face=True)
    room.solid(label,mat.edge,(x,y+.09,.49),(width,.25,.047),face=True)
    for side in (-1,1):
        room.solid(label,mat.timber,(x+side*(width/2-.08),y,.28),(.13,.31,.53),face=True)
    for index in range(round(width)):
        px=x+(index-(round(width)-1)/2)*.81
        room.solid(label,mat.indigo,(px,y+.14,.48),(.63,.11,.067),face=True,angle=.06*(index-2))
        beam(label,mat.gold,(px+.21,y+.142,.48),(px+.37,y+.15,.48),.038,7)


def furnishing(room, prop, index):
    kind, label = prop["kind"],prop["inscription"]
    x,y,w = prop["x"],prop["y"],prop["width"]
    mat=room.mat
    if kind == "BED":
        room.bed(x,y+.88,w,index)
    elif kind == "JAR":
        vessel(room,label,x,y,low="铜盆" in label)
    elif kind == "TRAINING":
        knife_rack(room,label,x,y,w)
    elif kind == "TRUNK":
        room.solid(label,mat.timber,(x,y,.22),(.72,.60,.36),face=True)
        room.solid(label,mat.edge,(x,y,.404),(.75,.63,.065),face=True)
        for dx in (-.22,.22):
            room.solid(label,mat.gold,(x+dx,y+.313,.32),(.057,.029,.17),face=True,bevel=.008)
    elif kind == "SHOP_SIGN":
        room.solid(label,mat.timber,(x,y,.43),(w,.17,.74),face=True)
        room.solid(label,mat.indigo,(x,y+.096,.44),(w-.15,.037,.55),face=True)
        for dx in (-w*.33,0,w*.33):
            room.solid(label,mat.edge,(x+dx,y+.128,.44),(.027,.042,.59),face=True)
    else:
        height = .61 if kind=="COUNTER" else .32 if kind in {"STOOL","BENCH"} else .49
        depth = prop["height"] if kind not in {"STOOL","BENCH"} else .39
        room.chief_table(label,x,y,min(w,.63) if kind=="STOOL" else w,depth,height)
        if kind in {"COUNTER","TABLE"}:
            if "茶" in label or "会客" in label:
                pebble(label,mat.indigo,(x-.19,y-.10,height+.10),(.12,.12,.10),14)
                for dx in (.11,.30):
                    beam(label,mat.ink,(x+dx,y+.11,height),(x+dx,y+.11,height+.068),.051,10)
            else:
                room.solid(label,mat.ink,(x-.15,y,height+.029),(.35,.26,.031),face=True,bevel=.009,angle=-.14)
                beam(label,mat.dark,(x+.14,y-.10,height+.042),(x+.39,y+.10,height+.042),.016,6)


def build_shang_interior(room):
    room.mat.indigo = paint("商家堡靛青漆木","3D586A",mottling="75918E",scale=10,relief=.09)
    room.mat.plaster = paint("商家堡暖灰墙","B2A28F",mottling="D8CABA",scale=8,relief=.12)
    room.mat.ink = paint("匾文与纸页","EDDCAD")
    path = Path(os.environ.get("BAIJIN_SCENE_FONT", "C:/Windows/Fonts/msyh.ttc"))
    font = bpy.data.fonts.load(str(path),check_existing=True)
    shell(room,font)
    if room.id == "shang_main_hall":
        room.rug(7.5,7.43,2.34,2.78,1)
        room.rug(7.5,2.15,2.78,1.05,3)
    elif room.id == "shang_upper_hall":
        room.rug(7.5,5.90,2.62,3.55,1)
        room.rug(7.5,2.41,2.94,.72,4)
    else:
        variant = int(room.id[-1])
        room.rug(4.49,4.50,1.8,1.32,(1,3,2,5)[variant-1])
    for index,prop in enumerate(room.site["scenery"]):
        furnishing(room,prop,index)
