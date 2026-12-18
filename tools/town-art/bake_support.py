"""Shared materials, geometry and camera bake for the town maps."""

import json
import math

import bpy
from bpy_extras.object_utils import world_to_camera_view
from mathutils import Vector


def linear(color):
    values = (int(color[i:i + 2], 16) / 255 for i in (0, 2, 4))
    return tuple(c / 12.92 if c < 0.04045 else ((c + 0.055) / 1.055) ** 2.4 for c in values)


def paint(name, color, roughness=0.78, mottling=None, scale=5, relief=0):
    mat = bpy.data.materials.new(name)
    mat.diffuse_color = (*linear(color), 1)
    mat.use_nodes = True
    nodes = mat.node_tree.nodes
    links = mat.node_tree.links
    shader = nodes.get("Principled BSDF")
    shader.inputs["Base Color"].default_value = mat.diffuse_color
    shader.inputs["Roughness"].default_value = roughness
    if mottling or relief:
        coords = nodes.new("ShaderNodeTexCoord")
        noise = nodes.new("ShaderNodeTexNoise")
        noise.inputs["Scale"].default_value = scale
        noise.inputs["Detail"].default_value = 2.4
        links.new(coords.outputs["Object"], noise.inputs["Vector"])
        if mottling:
            ramp = nodes.new("ShaderNodeValToRGB")
            ramp.color_ramp.elements[0].position = 0.18
            ramp.color_ramp.elements[0].color = (*linear(color), 1)
            ramp.color_ramp.elements[1].position = 0.82
            ramp.color_ramp.elements[1].color = (*linear(mottling), 1)
            links.new(noise.outputs["Fac"], ramp.inputs["Fac"])
            links.new(ramp.outputs["Color"], shader.inputs["Base Color"])
        if relief:
            bump = nodes.new("ShaderNodeBump")
            bump.inputs["Strength"].default_value = relief
            bump.inputs["Distance"].default_value = 0.04
            links.new(noise.outputs["Fac"], bump.inputs["Height"])
            links.new(bump.outputs["Normal"], shader.inputs["Normal"])
    return mat


def swatches(label, colors, roughness=0.8):
    return [paint(f"{label} {i + 1}", c, roughness) for i, c in enumerate(colors.split())]


meshes = {}
occluders = set()


def add_faces(group, mat, points, faces):
    verts, polys, face_mats = meshes.setdefault(group, ([], [], []))
    first = len(verts)
    verts.extend((x, -y, z) for x, y, z in points)
    polys.extend(tuple(first + i for i in reversed(face)) for face in faces)
    face_mats.extend([mat] * len(faces))


def sky_plane(name, triangles, z, mat):
    for tri in triangles:
        add_faces(name, mat, [(x, y, z) for x, y in tri], [(0, 1, 2)])


def block(group, mat, center, size, angle=0):
    x, y, z = center
    sx, sy, sz = (side / 2 for side in size)
    c, s = math.cos(angle), math.sin(angle)
    verts = [(x + u * c - v * s, y + u * s + v * c, z + w) for w in (-sz, sz)
             for u, v in [(-sx, -sy), (sx, -sy), (sx, sy), (-sx, sy)]]
    add_faces(group, mat, verts, [(3, 2, 1, 0), (4, 5, 6, 7), (0, 1, 5, 4),
                                 (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)])


def beam(group, mat, start, end, radius, sides=8, taper=1):
    a, b = Vector(start), Vector(end)
    axis = (b - a).normalized()
    u = axis.cross(Vector((0, 0, 1)))
    if u.length < 0.001:
        u = axis.cross(Vector((0, 1, 0)))
    u.normalize()
    v = axis.cross(u)
    ring = [math.cos(i * math.tau / sides) * u + math.sin(i * math.tau / sides) * v for i in range(sides)]
    points = [a + r * radius for r in ring] + [b + r * radius * taper for r in ring]
    faces = [(i, (i + 1) % sides, (i + 1) % sides + sides, i + sides) for i in range(sides)]
    add_faces(group, mat, points, faces + [tuple(reversed(range(sides))), tuple(range(sides, sides * 2))])


def pebble(group, mat, loc, radii, segments=9):
    x, y, z = loc
    rx, ry, rz = radii
    points = [(x, y, z - rz), (x, y, z + rz)]
    for j in range(1, 5):
        lat = j * math.pi / 5
        points += [(x + rx * math.sin(lat) * math.cos(i * math.tau / segments),
                    y + ry * math.sin(lat) * math.sin(i * math.tau / segments),
                    z - rz * math.cos(lat)) for i in range(segments)]
    faces = []
    for i in range(segments):
        n = (i + 1) % segments
        faces += [(0, 2 + n, 2 + i), (1, 2 + 3 * segments + i, 2 + 3 * segments + n)]
        for row in range(3):
            idx = 2 + row * segments
            faces.append((idx + i, idx + n, idx + segments + n, idx + segments + i))
    add_faces(group, mat, points, faces)


def emit_meshes(scene, bevel_widths):
    for group, (verts, faces, face_mats) in meshes.items():
        mesh = bpy.data.meshes.new(group)
        mesh.from_pydata(verts, [], faces)
        slots = list(dict.fromkeys(face_mats))
        mapping = {mat: n for n, mat in enumerate(slots)}
        for mat in slots:
            mesh.materials.append(mat)
        for poly, mat in zip(mesh.polygons, face_mats):
            poly.material_index = mapping[mat]
        mesh.update()
        obj = bpy.data.objects.new(group, mesh)
        obj.pass_index = int(group in occluders)
        scene.collection.objects.link(obj)
        if group in bevel_widths:
            mod = obj.modifiers.new("圆角受光", "BEVEL")
            mod.width = bevel_widths[group]
            mod.segments = 2


def focus(obj, target):
    obj.rotation_euler = (Vector(target) - obj.location).to_track_quat("-Z", "Y").to_euler()


def bake_map(work, site_id, width, height, *, indoors=False, samples=None, pixels_per_tile=None):
    scene = bpy.context.scene
    tile_pixels = pixels_per_tile or (134 if indoors else 112)
    camera_data = bpy.data.cameras.new("横屏斜俯视")
    camera = bpy.data.objects.new("横屏斜俯视", camera_data)
    scene.collection.objects.link(camera)
    center = Vector((width / 2, -height / 2, 0))
    # Pitch down from due south so east and south follow the screen axes.
    camera.location = center + Vector((0, -17.33, 20.08))
    focus(camera, center)
    camera_data.type = "ORTHO"
    scene.camera = camera
    bpy.context.view_layer.update()
    view = camera.matrix_world.inverted()
    corners = [view @ Vector((x, -y, 0)) for x in (0, width) for y in (0, height)]
    projected_width = (max(p.x for p in corners) - min(p.x for p in corners)) + (2.4 if indoors else 5.4)
    projected_height = (max(p.y for p in corners) - min(p.y for p in corners)) + (3.2 if indoors else 6.0)
    scene.render.resolution_x = math.ceil(projected_width * tile_pixels)
    scene.render.resolution_y = math.ceil(projected_height * tile_pixels)
    camera_data.ortho_scale = scene.render.resolution_x / tile_pixels

    scene.world = bpy.data.worlds.new("晴天环境光")
    scene.world.use_nodes = True
    background = scene.world.node_tree.nodes.get("Background")
    background.inputs["Color"].default_value = (.59, .74, .93, 1)
    background.inputs["Strength"].default_value = .36
    sun_data = bpy.data.lights.new("暖日光", "SUN")
    sun = bpy.data.objects.new("暖日光", sun_data)
    scene.collection.objects.link(sun)
    sun.location = center + Vector((1.6, -5.75, 10))
    focus(sun, center)
    sun_data.energy = 2.5
    sun_data.angle = math.radians(11)
    sun_data.color = (1.0, .89, .74)

    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Medium High Contrast"
    scene.view_settings.exposure = .15
    scene.render.engine = "CYCLES"
    scene.cycles.samples = samples if samples is not None else (20 if indoors else 32)
    scene.cycles.adaptive_threshold = .08
    scene.cycles.use_denoising = True
    scene.cycles.max_bounces = 4
    scene.render.resolution_percentage = 100
    scene.render.film_transparent = indoors
    layer = scene.view_layers[0]
    layer.use_pass_z = True
    layer.use_pass_object_index = True
    scene.render.image_settings.file_format = "OPEN_EXR_MULTILAYER"
    scene.render.filepath = str(work / "passes.exr")


    def project(point):
        uv = world_to_camera_view(scene, camera, Vector(point))
        return Vector((uv.x * scene.render.resolution_x,
                       (1 - uv.y) * scene.render.resolution_y, uv.z))


    origin = project((0, 0, 0))
    manifest = {
        "pixelsPerTile": tile_pixels,
        "imageWidth": scene.render.resolution_x,
        "imageHeight": scene.render.resolution_y,
        "origin": list(origin),
        "east": list(project((1, 0, 0)) - origin),
        "south": list(project((0, -1, 0)) - origin),
        "up": list(project((0, 0, 1)) - origin),
    }
    (work / "projection.json").write_text(json.dumps(manifest), encoding="utf-8")

    bpy.context.preferences.filepaths.save_version = 0
    for screen in bpy.data.screens:
        for area in screen.areas:
            if area.type == "VIEW_3D":
                area.spaces.active.region_3d.view_perspective = "CAMERA"
                area.spaces.active.shading.color_type = "MATERIAL"
    bpy.ops.wm.save_as_mainfile(filepath=str(work / f"{site_id}.blend"))
    bpy.ops.render.render(write_still=True)
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA" if indoors else "RGB"
    bpy.data.images["Render Result"].save_render(str(work / "color.png"), scene=scene)
