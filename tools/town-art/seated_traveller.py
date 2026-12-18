"""Bake only the folded legs for the original illustrated travellers."""

import math
import sys
from pathlib import Path

import bpy
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.dont_write_bytecode = True
from bake_support import beam, emit_meshes, focus, meshes, occluders, paint, pebble


def folded_legs(pants, wrap, boots):
    pebble("布裤", pants, (0, -.025, .157), (.248, .192, .138), 18)
    for side in (-1, 1):
        hip = (side * .105, -.04, .191)
        knee = (side * .320, .100, .145)
        ankle = (-side * .104, .238 + side * .029, .075)
        beam("布裤", pants, hip, knee, .112, 16, taper=1.08)
        pebble("布裤", pants, knee, (.126, .119, .133), 18)
        calf = tuple(a * .46 + b * .54 for a, b in zip(knee, ankle))
        beam("布裤", pants, knee, calf, .098, 16, taper=.83)
        beam("腿带", wrap, calf, ankle, .068, 16, taper=.79)
        # Each boot points across the opposite calf.
        vector = Vector(ankle) - Vector(calf)
        toe = Vector(ankle) + vector.normalized() * .055
        beam("布鞋", boots, ankle, toe, .062, 16, taper=.88)
        pebble("布鞋", boots, toe, (.073, .061, .055), 18)


def render(output, gender):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    meshes.clear()
    occluders.clear()
    scene = bpy.context.scene
    pants = paint("裤腿", "44494B" if gender == "male" else "344657", .92,
                  "5D6466" if gender == "male" else "4A6172", 13)
    wrap = paint("旧麻布腿带", "706552", .88, "877965", 12)
    boots = paint("旧靴", "564B3B", .85, "70614D", 16)
    shoes = paint("软底布鞋", "8D8167", .86, "A09279", 14)
    camera_data = bpy.data.cameras.new("盘腿下身正交帧")
    camera = bpy.data.objects.new("盘腿下身正交帧", camera_data)
    scene.collection.objects.link(camera)
    pitch = math.radians(27)
    camera.location = (0,-18*math.cos(pitch),18*math.sin(pitch))
    focus(camera, (0,0,0))
    basis = camera.rotation_euler.to_quaternion()
    right, up = basis @ Vector((1,0,0)), basis @ Vector((0,1,0))
    camera_data.type = "ORTHO"
    camera_data.ortho_scale = 1024/178
    scene.camera = camera
    for col, angle in enumerate((0,-math.pi/2,math.pi/2,math.pi)):
        first = {group: len(vertices) for group, (vertices, _, _) in meshes.items()}
        folded_legs(pants, wrap, boots)
        center = ((col+.5)*256-512)/178*right + (56-(285-208))/178*up
        yaw = Matrix.Rotation(angle, 3, "Z")
        for group, (vertices, _, _) in meshes.items():
            start = first.get(group, 0)
            vertices[start:] = [yaw @ Vector(vertex) + center for vertex in vertices[start:]]
    emit_meshes(scene, {})
    for obj in scene.objects:
        if obj.type == "MESH":
            for polygon in obj.data.polygons:
                polygon.use_smooth = True
    scene.world = bpy.data.worlds.new("柔和环境光")
    scene.world.use_nodes = True
    ambient = scene.world.node_tree.nodes.get("Background")
    ambient.inputs["Color"].default_value = (.75,.79,.83,1)
    ambient.inputs["Strength"].default_value = .48
    light = bpy.data.lights.new("暖侧光", "SUN")
    sun = bpy.data.objects.new("暖侧光", light)
    scene.collection.objects.link(sun)
    sun.location = (-4,-7,9)
    focus(sun, (0,0,0))
    light.energy, light.angle, light.color = 2.30, math.radians(16), (1,.91,.82)
    scene.render.engine = "CYCLES"
    scene.cycles.samples = 16
    scene.cycles.use_denoising = True
    scene.render.resolution_x = 1536
    scene.render.resolution_y = 168
    scene.render.resolution_percentage = 100
    scene.render.film_transparent = True
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGBA"
    scene.view_settings.view_transform = "AgX"
    scene.view_settings.look = "AgX - Medium High Contrast"
    bpy.context.preferences.filepaths.save_version = 0
    for variant, material in ((gender, boots), (f"{gender}-shoes", shoes)):
        scene.objects["布鞋"].data.materials[0] = material
        scene.render.filepath = str(output / f"{variant}.png")
        bpy.ops.render.render(write_still=True)
    bpy.ops.wm.save_as_mainfile(filepath=str(output / f"{gender}-seated.blend"))


work = Path(sys.argv[sys.argv.index("--")+1]).resolve()
work.mkdir(parents=True, exist_ok=True)
for sex in ("male", "female"):
    render(work, sex)
