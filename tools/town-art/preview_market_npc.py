"""Place the flower seller in the editable Ping'an Town overview and render the market."""

import sys
from pathlib import Path

import bpy
from mathutils import Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from bake_support import beam, block, emit_meshes, paint, pebble


def flower_display(scene, market):
    name = "花摊木架与花篮"
    timber = paint("花架旧木", "92704C", mottling="AB895E", scale=7, relief=.16)
    weave = paint("花篮藤条", "B79056")
    leaf = paint("花叶", "58744F")
    petals = [paint("花枝", color) for color in ("B06F79", "DD9A97", "DFBF7B")]
    block(name, timber, (23.14, 11.59, .28), (.74, .34, .06))
    for x in (22.88, 23.40):
        for y in (11.47, 11.71):
            block(name, timber, (x, y, .13), (.044, .044, .26))
    for x, height, bloom in [(22.93, .49, 0), (23.15, .58, 1), (23.37, .51, 2)]:
        beam(name, weave, (x, 11.59, .31), (x, 11.59, .39), .084, 8, 1.23)
        for dx, dy, dz in [(-.047, -.036, .02), (.044, .032, 0), (-.016, .043, -.03)]:
            beam(name, leaf, (x, 11.59, .36), (x + dx, 11.59 + dy, height + dz), .009, 5)
            pebble(name, petals[bloom], (x + dx, 11.59 + dy, height + dz), (.043, .037, .025), 8)
    emit_meshes(scene, {})
    display = scene.collection.objects[name]
    market.objects.link(display)
    scene.collection.objects.unlink(display)


def main():
    output, sprite = map(Path, sys.argv[sys.argv.index("--") + 1:])
    output = output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    scene = bpy.context.scene
    old_camera = scene.camera
    bpy.context.view_layer.update()
    rotation = old_camera.matrix_world.to_quaternion()
    right = rotation @ Vector((1, 0, 0))
    up = rotation @ Vector((0, 1, 0))

    image = bpy.data.images.load(str(sprite.resolve()))
    image.pack()
    height = .70
    half_width = height * image.size[0] / image.size[1] / 2
    anchor = Vector((22.5, -11.5, .045))
    mesh = bpy.data.meshes.new("花摊摊主贴图")
    mesh.from_pydata([
        anchor - right * half_width, anchor + right * half_width,
        anchor + right * half_width + up * height, anchor - right * half_width + up * height,
    ], [], [(0, 1, 2, 3)])
    uv = mesh.uv_layers.new()
    for corner, value in zip(uv.data, [(0, 0), (1, 0), (1, 1), (0, 1)]):
        corner.uv = value
    material = bpy.data.materials.new("花摊人物贴图")
    material.use_nodes = True
    nodes, links = material.node_tree.nodes, material.node_tree.links
    nodes.clear()
    texture = nodes.new("ShaderNodeTexImage")
    texture.image = image
    emission = nodes.new("ShaderNodeEmission")
    visible = nodes.new("ShaderNodeMixShader")
    transparent = nodes.new("ShaderNodeBsdfTransparent")
    surface = nodes.new("ShaderNodeOutputMaterial")
    links.new(texture.outputs["Color"], emission.inputs["Color"])
    links.new(texture.outputs["Alpha"], visible.inputs[0])
    links.new(transparent.outputs[0], visible.inputs[1])
    links.new(emission.outputs[0], visible.inputs[2])
    links.new(visible.outputs[0], surface.inputs["Surface"])
    mesh.materials.append(material)
    seller = bpy.data.objects.new("花摊摊主", mesh)
    seller.visible_shadow = False
    seller["总图站位"] = "(22,11)"
    market = bpy.data.collections["北市街"]
    market.objects.link(seller)
    flower_display(scene, market)

    detail_camera = old_camera.copy()
    detail_camera.data = old_camera.data.copy()
    detail_camera.name = "北市街人物近景"
    detail_camera.location += Vector((-2.7, 7.3, .3))
    detail_camera.data.ortho_scale = 18.2
    bpy.data.collections["正交相机与日光"].objects.link(detail_camera)
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str(output / "pingan-npc-market.blend"))

    scene.camera = detail_camera
    scene.render.resolution_x = 1520
    scene.render.resolution_y = 690
    scene.render.filepath = str(output / "pingan-npc-market.png")
    scene.cycles.samples = 14
    bpy.ops.render.render(write_still=True)


if __name__ == "__main__":
    main()
