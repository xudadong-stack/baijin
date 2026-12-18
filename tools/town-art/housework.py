"""Furniture for the three chores. The south well stays in the street bake."""
from math import cos, sin
from random import Random

import bpy
from mathutils import Vector
from bake_support import add_faces, beam, block, emit_meshes, meshes, occluders, paint, pebble, swatches


def firewood(scene, prop):
    group = "茅屋门外 · 待劈的木柴"
    x, y = prop["x"], prop["y"] - .42
    bark = swatches("松木皮", "613724 864926 733B27")
    rings = swatches("木芯", "E2A766 F7C88A D89751")
    occluders.add(group)
    for offset in (-.395, .395):
        for z in (-.24, .20):
            beam(group, bark[0], (x+offset, y+z, 0), (x+offset, y+z, .44), .038)
    for row in range(3):
        for i in range(4-row):
            u = x + (i-(3-row)/2)*.177
            v = y + .32 + .035 * ((2*i+row) % 3)
            h = .119 + .151*row
            beam(group, bark[(i+row)%3], (u, y-.32, h), (u, v, h), .091, 10)
            beam(group, rings[i%3], (u, v, h), (u, v+.016, h), .074, 10)
            beam(group, rings[(i+2)%3], (u, v+.016, h), (u, v+.021, h), .039, 9)
    emit_meshes(scene, {})


def sweeping_tools(x, y, m):
    group = "西墙 · 竹扫帚与簸箕"
    occluders.add(group)
    reed = swatches("扫帚竹丝", "DEB057 F2CF7A B97C37")
    beam(group, m.timber, (x-.25, y-.54, .14), (x-.39, y-.77, .86), .027)
    for i in range(13):
        beam(group, reed[i % 3], (x-.25, y-.54, .30),
             (x-.21+.024*(i-6), y-.47-.012*abs(i-6), .036), .019, 6, 1.22)
    beam(group, m.cloth[5], (x-.25, y-.54, .239), (x-.25, y-.55, .281), .062)
    block(group, m.table, (x+.12, y-.76, .055), (.43, .28, .04))
    for dx in (-.205, .205):
        block(group, m.edge, (x+.12+dx, y-.76, .11), (.03, .28, .11))
    block(group, m.edge, (x+.12, y-.89, .11), (.43, .03, .11))


def render_litter(output, room):
    # Keep the same orthographic pitch and lighting. The sprite spans 1.25 grid cells.
    scene = bpy.context.scene
    for obj in scene.objects:
        if obj.type == "MESH":
            obj.hide_render = True
    meshes.clear()
    rng = Random(153)
    group = "待清扫 · 枯叶纸屑"
    leaves = swatches("秋叶", "B24E22 D98F2A A9A141 6A783B 824328")
    paper = paint("纸屑", "FAE6BC")
    pebble(group, room.mat.dark, (.045, .11, .025), (.333, .24, .052), 14)
    for i in range(47):
        a = i * 2.4
        r = .43 * (1-i/50)**.65
        x, y = .045 + r*cos(a), .12 + .72*r*sin(a)
        z = .023 + .125*(1-r/.43)
        if i in (4, 19, 27, 38):
            pebble(group, paper, (x, y, z+.023), (.069, .057, .064), 5)
        else:
            c, s = cos(a+.8), sin(a+.8)
            points = [(x+u*c-v*s, y+u*s+v*c, z+w) for u, v, w in
                      [(-.11, 0, .03), (0, -.062, .01), (.10, 0, .035), (0, .056, .0), (0, 0, .048)]]
            add_faces(group, rng.choice(leaves), points, [(j, (j+1)%4, 4) for j in range(4)])
    emit_meshes(scene, {})
    scene.camera.location -= Vector((room.width/2, -room.height/2, 0))
    scene.camera.data.ortho_scale = 1.25
    scene.render.resolution_x = scene.render.resolution_y = 192
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA"
    scene.render.filepath = str(output / "town_sweep_litter.png")
    bpy.ops.render.render(write_still=True)
