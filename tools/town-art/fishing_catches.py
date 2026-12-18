"""Render the six possible landed catches at the outdoor-map camera and scale."""
import math
import sys
from pathlib import Path

import bpy
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from bake_support import focus, paint
from wildlife_sprites import oval, rod, patch

SIZE = 112
PIXELS_PER_TILE = 144

def cube(mat, at, size, bevel=.012):
    bpy.ops.mesh.primitive_cube_add(size=1,location=at)
    obj=bpy.context.object
    obj.scale=size
    bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    obj.data.materials.append(mat)
    edge=obj.modifiers.new("soft corners","BEVEL")
    edge.width=bevel
    edge.segments=2
    obj.modifiers.new("weighted normals","WEIGHTED_NORMAL")

def render(output):
    output.mkdir(parents=True,exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene=bpy.context.scene
    colors={
        "fish":"9A8055","fishlight":"D6C5A0","eye":"302C24","shrimp":"CB8A72",
        "shrimplight":"E7C0A0","shell":"506763","shellrim":"928B68","paper":"BD976A",
        "cord":"765A42","glass":"5A8E87","cork":"B99864","wood":"987042",
        "iron":"6C6250","highlight":"E3D9AF",
    }
    mat={k:paint(k,v,roughness=.63) for k,v in colors.items()}
    bpy.ops.object.camera_add()
    camera=bpy.context.object
    center=Vector((0,0,.075))
    camera.location=center+Vector((0,-17.33,20.08))
    focus(camera,center)
    camera.data.type="ORTHO"
    camera.data.ortho_scale=SIZE/PIXELS_PER_TILE
    scene.camera=camera
    scene.world=bpy.data.worlds.new("Daylight")
    scene.world.use_nodes=True
    background=scene.world.node_tree.nodes.get("Background")
    background.inputs["Color"].default_value=(.59,.74,.93,1)
    background.inputs["Strength"].default_value=.36
    bpy.ops.object.light_add(type="SUN",location=(1.6,-5.75,10))
    sun=bpy.context.object
    focus(sun,(0,0,0))
    sun.data.energy=2.5
    sun.data.angle=math.radians(11)
    sun.data.color=(1,.89,.74)
    scene.render.engine="CYCLES"
    scene.cycles.samples=18
    scene.cycles.use_denoising=True
    scene.cycles.max_bounces=3
    scene.render.threads_mode="FIXED"
    scene.render.threads=8
    scene.view_settings.view_transform="AgX"
    scene.view_settings.look="AgX - Medium High Contrast"
    scene.view_settings.exposure=.15
    scene.render.resolution_x=scene.render.resolution_y=SIZE
    scene.render.resolution_percentage=100
    scene.render.film_transparent=True
    scene.render.image_settings.file_format="PNG"
    scene.render.image_settings.color_mode="RGBA"

    def carp():
        # A full-bodied carp hangs nose-up with its tail and fins visible in side view.
        oval(mat["fish"], (0,0,.02),(.175,.055,.080))
        oval(mat["fishlight"],(.035,-.035,-.006),(.112,.027,.045))
        patch(mat["fish"],[(-.11,0,.018),(-.235,0,.095),(-.20,0,.018),(-.235,0,-.060)])
        patch(mat["fishlight"],[(-.07,0,.06),(-.11,0,.14),(.025,0,.09),(.055,0,.065)])
        for side in (-1,1):
            patch(mat["fish"],[(.037,side*.04,.012),(-.08,side*.09,-.055),(-.095,side*.065,-.032),(-.025,side*.04,.012)])
            oval(mat["eye"],(.123,side*.043,.046),(.014,.011,.014))
        bpy.context.view_layer.update()
        turn=Matrix.Translation(Vector((0,0,.1))) @ Matrix.Rotation(math.radians(-59),4,"Y")
        for obj in scene.objects:
            if obj.type=="MESH":
                obj.matrix_world=turn @ obj.matrix_world

    def shrimp():
        for i in range(7):
            a=math.radians(20+i*23)
            x=.12*math.cos(a)
            z=.13+.12*math.sin(a)
            oval(mat["shrimp"],(x,0,z),(.06-i*.004,.046-i*.003,.047), (0,a,0))
            oval(mat["shrimplight"],(x,-.035,z),(.035,.012,.025),(0,a,0))
        for side in (-1,1):
            oval(mat["eye"],(.121,side*.03,.17),(.012,.009,.012))
            rod(mat["shrimplight"],(.13,side*.025,.17),(.24,side*.07,.29),.006)
            rod(mat["shrimp"],(.01,side*.014,.23),(-.04,side*.07,.19),.009)
        patch(mat["shrimp"],[(-.12,0,.17),(-.22,-.065,.17),(-.19,0,.15),(-.22,.065,.17)])

    def mussel():
        oval(mat["shell"],(0,0,.07),(.155,.065,.09),(0,-.25,-.12))
        oval(mat["shellrim"],(0,-.035,.055),(.143,.042,.055),(0,-.25,-.12))
        for i in range(5):
            oval(mat["shell"],(-.09+i*.037,-.055,.065+i*.009),(.017,.014,.045),(0,-.40,-.12))

    def parcel():
        cube(mat["paper"],(0,0,.07),(.26,.19,.13),.022)
        cube(mat["cord"],(0,0,.143),(.026,.19,.013),.003)
        cube(mat["cord"],(0,0,.143),(.26,.026,.013),.003)
        rod(mat["cord"],(-.04,-.03,.155),(.045,.035,.155),.009)
        rod(mat["cord"],(-.035,.04,.155),(.035,-.04,.155),.009)

    def bottle():
        oval(mat["glass"],(0,0,.12),(.071,.071,.115))
        oval(mat["glass"],(0,0,.235),(.036,.036,.061))
        oval(mat["cork"],(0,0,.294),(.036,.036,.027))
        oval(mat["highlight"],(-.025,-.058,.13),(.012,.009,.073))

    def box():
        cube(mat["wood"],(0,0,.07),(.28,.21,.15),.012)
        cube(mat["wood"],(0,0,.163),(.292,.222,.06),.016)
        for x in (-.1,.1):
            cube(mat["iron"],(x,0,.203),(.023,.22,.013),.003)
            cube(mat["iron"],(x,-.112,.106),(.023,.012,.17),.003)
        cube(mat["iron"],(0,-.118,.137),(.045,.022,.049),.005)

    for name,make in (("carp",carp),("shrimp",shrimp),("mussel",mussel),
                      ("parcel",parcel),("bottle",bottle),("box",box)):
        for obj in list(scene.objects):
            if obj.type=="MESH":
                bpy.data.objects.remove(obj,do_unlink=True)
        make()
        scene.render.filepath=str(output/f"{name}.png")
        bpy.ops.render.render(write_still=True)

if __name__=="__main__":
    render(Path(sys.argv[sys.argv.index("--")+1]).resolve())
