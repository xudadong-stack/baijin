"""Add outdoor details to an approved Blender map and bake the original game camera again."""

import json
import sys
from argparse import ArgumentParser
from pathlib import Path

import bpy
from bpy_extras.object_utils import world_to_camera_view
from mathutils import Vector

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))
sys.dont_write_bytecode = True
from bake_support import emit_meshes, meshes, occluders, sky_plane
from outdoor_details import OutdoorDetails, PROFILES

ROOT = TOOLS.parents[1]
ASSETS = ROOT / "app/src/main/assets/town-art"

EXIT_SEAMS = {
    "old_kiln": {"kiln_quarry"},
    "pine_slope": {"pines_quarry"},
    "river_wharf": {"wharf_fields", "wharf_pavilion"},
    "bridge_pavilion": {"pavilion_wharf"},
    "herb_slope": {"herbs_south"},
}


def load_layouts():
    sample = json.loads((ROOT / "app/src/main/assets/content/sample.json").read_text(encoding="utf-8"))
    production = json.loads((ROOT / "game-core/src/main/resources/content/platinum-map-and-equipment.json").read_text(encoding="utf-8"))
    layouts = {s["id"]: s for s in sample["scenes"] if not s.get("indoors")}
    layouts["world_langhuan"] = production["langhuan"]
    protected = {sid: set() for sid in layouts}
    for sid, layout in layouts.items():
        for door in layout["exits"]:
            for key in ("tile", "returnTile"):
                protected[sid].add((door[key]["x"], door[key]["y"]))
    for location in sample["locations"]:
        if location["sceneId"] not in protected:
            continue
        for key in ("tile", "objectTile"):
            if key in location:
                protected[location["sceneId"]].add((location[key]["x"], location[key]["y"]))
    protected["world_langhuan"].update({(14,16), (14,17), (7,8), (22,5), (23,13)})
    return layouts, protected


def asset_site(site):
    return "pingan_streets" if site == "town_east" else site


def check_projection(scene, meta):
    width = scene.render.resolution_x
    height = scene.render.resolution_y
    assert scene.render.resolution_percentage == 100
    assert (width, height) == (meta["imageWidth"], meta["imageHeight"])

    def project(x,y,z):
        p = world_to_camera_view(scene, scene.camera, Vector((x,-y,z)))
        return Vector((p.x*width, (1-p.y)*height, p.z))

    origin = project(0,0,0)
    for actual, key in ((origin,"origin"), (project(1,0,0)-origin,"east"),
                        (project(0,1,0)-origin,"south"), (project(0,0,1)-origin,"up")):
        assert all(abs(a-b) < .005 for a,b in zip(actual, meta[key])), (key, actual, meta[key])


def configure_device(scene, mode):
    prefs = bpy.context.preferences.addons["cycles"].preferences
    if mode == "oneapi":
        prefs.compute_device_type = "ONEAPI"
        prefs.get_devices()
        devices = [d for d in prefs.devices if d.type == "ONEAPI"]
        assert devices, "No oneAPI GPU available"
        for device in prefs.devices:
            device.use = device in devices
        scene.cycles.device = "GPU"
    else:
        scene.cycles.device = "CPU"
        scene.render.threads_mode = "FIXED"
        scene.render.threads = 10


def render_detail_mask(scene, output, mode):
    # Preserve the approved map image when an older Blender scene has a different
    # building bake. Distinct indices identify only the newly built decoration meshes.
    groups = {
        "可踏细草", "矮蕨与宽叶", "野花与矮叶", "芦苇和草穗", "地面阔叶",
        "路边陶罐与花器", "竹篮与行旅小件", "木箱与货包", "柴束与作业器物", "缆绳与草束",
        "地表岩屑", "松散薄雪", "薄叶与土面碎屑",
    }
    added = [obj for obj in scene.objects if obj.name in groups]
    assert added, "Prepared Blender file has no outdoor decorations"
    for obj in added:
        obj.pass_index = 3 if obj.pass_index == 1 else 2
    material = bpy.data.materials.new("Decoration mask emission")
    material.use_nodes = True
    nodes = material.node_tree.nodes
    nodes.clear()
    shader = nodes.new("ShaderNodeEmission")
    shader.inputs["Color"].default_value = (1, 1, 1, 1)
    end = nodes.new("ShaderNodeOutputMaterial")
    material.node_tree.links.new(shader.outputs[0], end.inputs["Surface"])
    scene.view_layers[0].material_override = material
    scene.view_layers[0].use_pass_z = True
    scene.view_layers[0].use_pass_object_index = True
    configure_device(scene, mode)
    scene.cycles.samples = 1
    scene.cycles.use_denoising = False
    scene.render.image_settings.file_format = "OPEN_EXR_MULTILAYER"
    scene.render.filepath = str(output/"detail-mask.exr")
    bpy.ops.render.render(write_still=True)


def repair_exit_seams(scene, layout):
    ids = EXIT_SEAMS.get(layout["id"], set())
    if not ids or scene.objects.get("出口接缝铺地") is not None:
        return
    path = scene.objects.get("步道")
    assert path is not None and path.data.materials, layout["id"]
    material = path.data.materials[0]
    meshes.clear()
    occluders.clear()
    for door in layout["exits"]:
        if door["id"] not in ids:
            continue
        x, y = door["tile"]["x"], door["tile"]["y"]
        a, b, c, d = (x,y), (x+1,y), (x+1,y+1), (x,y+1)
        sky_plane("出口接缝铺地", [(a,b,c), (a,c,d)], .024, material)
    emit_meshes(scene, {})


def bake(site, source, output, layouts, protected, args):
    asset = asset_site(site)
    output = output.resolve()
    source = source.resolve()
    output.mkdir(parents=True, exist_ok=True)
    if args.mask_only and args.resume and (output/"detail-mask.exr").is_file():
        return
    if not args.mask_only and not args.repair_seams and args.resume and (output/"color.png").is_file() and (output/"passes.exr").is_file():
        return
    meta = json.loads((ASSETS / asset / "projection.json").read_text(encoding="utf-8"))
    prepared = output/(asset+".blend")
    if args.render_only or args.mask_only or args.repair_seams:
        source = prepared
        assert (output/"details.json").is_file(), site
    bpy.ops.wm.open_mainfile(filepath=str(source), load_ui=False)
    scene = bpy.context.scene
    bpy.context.view_layer.update()
    check_projection(scene, meta)
    if args.mask_only:
        render_detail_mask(scene, output, args.device)
        return
    if not args.render_only and not args.repair_seams:
        meshes.clear()
        occluders.clear()
        assert scene.objects.get("可踏细草") is None, "Use the source before the outdoor-detail pass"
        offset = meta.get("sceneOrigins", {}).get(site, [0,0])
        detail = OutdoorDetails(scene, bpy.context.evaluated_depsgraph_get(), layouts[site], protected[site], offset)
        report = detail.build()
        assert report["surfaceAccents"] > 0, site
        (output/"details.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
        (output/"projection.json").write_text(json.dumps(meta, indent=2), encoding="utf-8")
        print(f"Decorated {site}: {report['growthPatches']} patches, {report['surfaceAccents']} accents, {len(report['furnishings'])} furnishings", flush=True)
        repair_exit_seams(scene, layouts[site])
    elif args.repair_seams:
        repair_exit_seams(scene, layouts[site])
    check_projection(scene, meta)
    configure_device(scene, args.device)
    if args.samples:
        scene.cycles.samples = args.samples
    scene.render.image_settings.file_format = "OPEN_EXR_MULTILAYER"
    scene.render.filepath = str(output/"passes.exr")
    scene.view_layers[0].use_pass_z = True
    scene.view_layers[0].use_pass_object_index = True
    if not args.render_only or args.repair_seams:
        bpy.context.preferences.filepaths.save_version = 0
        bpy.ops.wm.save_as_mainfile(filepath=str(prepared))
    if args.check:
        return
    bpy.ops.render.render(write_still=True)
    scene.render.image_settings.file_format = "PNG"
    scene.render.image_settings.color_mode = "RGB"
    bpy.data.images["Render Result"].save_render(str(output/"color.png"), scene=scene)


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path, help="JSON list with site, source Blender file and output directory")
    parser.add_argument("--device", choices=("cpu", "oneapi"), default="cpu")
    parser.add_argument("--samples", type=int)
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--render-only", action="store_true", help="Render the prepared Blender files without changing their details")
    parser.add_argument("--mask-only", action="store_true", help="Render the new decoration object indices and depths for an existing map")
    parser.add_argument("--repair-seams", action="store_true", help="Repair the known uncovered exits on prepared local scenes and render again")
    parser.add_argument("--resume", action="store_true")
    args = parser.parse_args(sys.argv[sys.argv.index("--")+1:])
    layouts, protected = load_layouts()
    assert set(PROFILES) == set(layouts)-{"town"}
    for entry in json.loads(args.manifest.read_text(encoding="utf-8")):
        bake(entry["site"], Path(entry["source"]), Path(entry["output"]), layouts, protected, args)


if __name__ == "__main__":
    main()
