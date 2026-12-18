"""Render miniature outdoor wildlife and plants with the established map camera.

Run with Blender --background --python wildlife_sprites.py -- <output directory>.
The frame origin and scale are shared by every atlas cell.
"""
import json
import math
import sys
from pathlib import Path

import bpy
from mathutils import Matrix, Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from bake_support import focus, paint

SIZE, PIXELS = 128, 144
ANCHOR = (64, 84)

def material(name, color):
    return paint(name, color, roughness=.77)

def oval(mat, at, size, rotation=(0, 0, 0)):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=16, ring_count=8, location=at)
    obj = bpy.context.object
    obj.scale = size
    obj.rotation_euler = rotation
    obj.data.materials.append(mat)
    for face in obj.data.polygons:
        face.use_smooth = True

def rod(mat, a, b, radius):
    a, b = Vector(a), Vector(b)
    oval(mat, (a+b)/2, (radius, radius, (b-a).length/2+radius*.35),
         (b-a).to_track_quat("Z", "Y").to_euler())

def patch(mat, points):
    mesh = bpy.data.meshes.new("leaf or wing")
    mesh.from_pydata(points, [], [(0,1,2,3)])
    obj = bpy.data.objects.new("leaf or wing", mesh)
    bpy.context.scene.collection.objects.link(obj)
    mesh.materials.append(mat)
    solid = obj.modifiers.new("thickness", "SOLIDIFY")
    solid.thickness = .006

def eyes(x, z, width, y=0):
    for side in [-1, 1]:
        oval(M["eye"], (x, y+side*width, z), (.017,.013,.018))
        oval(M["light"], (x+.004,y+side*(width+.008),z+.006), (.006,.004,.006))

def rabbit(frame, snow=False):
    color = M["snow"] if snow else M["rabbit"]
    light = M["cream"] if not snow else M["light"]
    jump = [0,.065,.015][frame]
    oval(color, (-.075,0,.145+jump), (.145,.094,.13))
    oval(light, (.065,0,.12+jump), (.11,.071,.087))
    oval(color, (.12,0,.205+jump), (.085,.067,.079))
    oval(light, (.175,0,.17+jump), (.045,.05,.043))
    oval(M["eye"], (.212,0,.176+jump), (.014,.021,.013))
    eyes(.15,.225+jump,.056)
    for side in [-1,1]:
        angle = (-.23 if frame == 1 else .23) + side*.08
        oval(color, (.095,side*.035,.34+jump), (.036,.026,.125), (0,angle,0))
        oval(M["pink"], (.11,side*.055,.35+jump), (.022,.012,.089), (0,angle,0))
        oval(color, (-.09,side*.065,.072+jump), (.095,.044,.067))
        oval(light, (.09+(.04 if frame == 1 else 0),side*.048,.038+jump), (.07,.025,.027))
    oval(light, (-.216,0,.14+jump), (.05,.046,.057))

def squirrel(frame):
    z = [.0,.025,.0][frame]
    oval(M["squirrel"], (-.04,0,.151+z), (.115,.075,.12))
    oval(M["cream"], (.06,0,.144+z), (.068,.062,.096))
    oval(M["squirrel"], (.085,0,.239+z), (.074,.059,.072))
    eyes(.113,.251+z,.05)
    for side in [-1,1]:
        oval(M["squirrel"], (.065,side*.034,.306+z), (.026,.023,.049))
        oval(M["squirrel"], (-.01,side*.065,.052+z), (.073,.033,.032))
        oval(M["squirrel"], (.112,side*.041,.13+z), (.05,.024,.025))
    tilt = [-.03,.025,.065][frame]
    oval(M["tail"], (-.153,0,.173+z), (.068,.061,.105), (0,-.35,0))
    oval(M["tail"], (-.217+tilt,0,.275+z), (.082,.076,.14), (0,-.35,0))
    oval(M["squirrel"], (-.212+tilt,0,.372+z), (.072,.068,.093), (0,.36,0))
    oval(M["cream"], (-.181+tilt,-.056,.34+z), (.041,.022,.076), (0,.36,0))

def bird(frame, gull=False):
    body = M["snow"] if gull else M["bird"]
    wing = M["gull"] if gull else M["tail"]
    scale = 1.32 if gull else .84
    def shape(mat, at, size, r=(0,0,0)):
        oval(mat, tuple(v*scale for v in at),tuple(v*scale for v in size),r)
    shape(body, (0,0,.10), (.13,.062,.079))
    shape(M["light"] if gull else M["cream"], (.09,0,.11), (.074,.051,.06))
    shape(body, (.107,0,.165), (.059,.052,.057))
    shape(M["beak"], (.172,0,.143), (.045,.022,.018))
    shape(wing, (-.132,0,.112), (.09,.036,.023), (0,-.12,0))
    for side in [-1,1]:
        shape(M["eye"], (.126,side*.044,.18), (.01,.009,.01))
        a = [.03,.095,-.055][frame]
        span = .10 if frame == 0 else .16
        shape(wing, (-.028,side*span*.65,.12+a), (.115,span,.024),
              (side*a*4,0,-side*.25))
        shape(M["light"] if gull else M["birdmark"],
              (-.055,side*span*.82,.13+a), (.07,span*.63,.014),
              (side*a*4,0,-side*.25))
        if not gull:
            shape(M["beak"], (.025,side*.025,.025), (.033,.012,.013))

def insect(frame, dragon=False):
    if dragon:
        oval(M["dragon"], (-.055,0,.045), (.15,.014,.015))
        oval(M["dragon"], (.092,0,.045), (.036,.026,.022))
        for side in [-1,1]:
            for x in [-.055,.04]:
                angle = [0,.25,-.18][frame] * side
                oval(M["wing"], (x,side*.10,.055+abs(angle)*.12),
                     (.031,.125,.006),(angle,0,-side*.28))
    else:
        oval(M["tail"], (0,0,.04), (.075,.014,.016))
        for side in [-1,1]:
            angle = [0,.84,.37][frame]*side
            extension = [.092,.057,.084][frame]
            for x,y,rx,ry in [(.027,.084,.074,.089),(-.046,.06,.048,.061)]:
                at=(x,side*extension,.047+abs(angle)*.07)
                oval(M["butterfly"],at,(rx,ry,.009),(angle,0,-side*.25))
                oval(M["butterspot"],(x+.013,side*extension*1.28,.058+abs(angle)*.09),
                     (.029,.028,.008),(angle,0,0))
            rod(M["tail"],(.061,0,.046),(.109,side*.028,.059),.004)

def frog(frame):
    z = [.0,.055,.015][frame]
    oval(M["frog"], (-.02,0,.085+z),(.125,.103,.075))
    oval(M["frog"], (.08,0,.105+z),(.077,.092,.06))
    oval(M["cream"], (.1,0,.064+z),(.077,.074,.032))
    for side in [-1,1]:
        oval(M["frog"], (.085,side*.066,.164+z),(.036,.032,.034))
        oval(M["eye"], (.106,side*.078,.183+z),(.016,.013,.018))
        oval(M["frogdark"],(-.09,side*.1,.051+z),(.088,.042,.047))
        oval(M["frog"],(.1,side*.095,.022+z),(.057,.029,.02))

def fish(frame):
    oval(M["fish"], (0,0,.032),(.16,.059,.036))
    oval(M["fishlight"], (.05,-.025,.041),(.095,.039,.023))
    tail = [0,.035,-.035][frame]
    patch(M["fish"], [(-.09,0,.032),(-.24,-.075+tail,.035),(-.21,tail,.03),(-.24,.075+tail,.035)])
    for side in [-1,1]:
        patch(M["fishlight"], [(.015,side*.025,.034),(-.058,side*.094,.034),(-.094,side*.074,.033),(-.05,side*.025,.034)])
        oval(M["eye"], (.106,side*.038,.042),(.012,.01,.008))

def crab(frame):
    oval(M["crab"],(0,0,.061),(.105,.12,.057))
    for side in [-1,1]:
        for n,x in enumerate([-.08,-.025,.025]):
            y=side*(.17+(.015 if (n+frame)%2 else 0))
            rod(M["crabdark"],(x,side*.073,.047),(x-.024,y,.067),.013)
            rod(M["crab"],(x-.024,y,.067),(x-.045,y+side*.035,.011),.012)
        rod(M["crabdark"],(.065,side*.075,.062),(.124,side*.145,.049),.025)
        oval(M["crab"],(.15,side*.146,.064),(.065,.042,.032), (0,0,-side*.15))
        oval(M["crabdark"],(.185,side*.154,.059),(.029,.015,.019))
        rod(M["crab"],(.07,side*.045,.091),(.106,side*.052,.132),.012)
        oval(M["eye"],(.113,side*.052,.138),(.015,.014,.014))

def fern(frame):
    for offset in [(-.11,.035),(.10,-.05)]:
        x,y=offset
        for n in range(6):
            a=math.tau*n/6+.15+frame*.06
            for j in range(1,6):
                t=j/5
                u,v=x+math.cos(a)*.20*t,y+math.sin(a)*.20*t
                z=.035+.18*math.sin(t*2.2)
                for side in [-1,1]:
                    oval(M["fern"] if j%2 else M["leaf"],
                         (u-math.sin(a)*side*.025,v+math.cos(a)*side*.025,z),
                         (.038*(1-.35*t),.014,.007),(0,.1,a+side*.57))
        oval(M["leaf"],(x,y,.05),(.055,.055,.046))

def mushrooms(frame):
    for n,(x,y,h) in enumerate([(-.12,.045,.16),(.055,-.075,.19),(.14,.075,.115)]):
        rod(M["cream"],(x,y,.008),(x,y,h),.025)
        oval(M["mushunder"],(x,y,h),(.077,.071,.027))
        oval(M["mush"],(x,y,h+.02),(.082,.077,.039))
        oval(M["mushlight"],(x-.017,y-.018,h+.05),(.036,.029,.009))

def flowers(frame):
    for n,(x,y,h) in enumerate([(-.12,.04,.19),(.07,-.1,.25),(.14,.04,.15),(-.04,.10,.13)]):
        tip=x+(frame-.5)*.025
        rod(M["leaf"],(x,y,0),(tip,y,h),.008)
        for s in [-1,1]:
            oval(M["fern"],(x+s*.034,y,.055),(.048,.017,.008),(0,-s*.25,0))
        for j in range(5):
            a=j*math.tau/5
            oval(M["flower"] if n%2 else M["cream"],(tip+math.cos(a)*.032,y+math.sin(a)*.032,h),(.022,.018,.008))
        oval(M["beak"],(tip,y,h+.012),(.019,.019,.014))

def reeds(frame):
    for n,(x,y,h) in enumerate([(-.17,.02,.41),(-.065,-.065,.36),(.05,.09,.29),(.17,-.01,.43)]):
        tip=x+(frame-.5)*.07
        rod(M["fern"],(x,y,0),(tip,y,h),.009)
        oval(M["tail"],(tip,y,h-.035),(.022,.021,.069), (0,(frame-.5)*.15,0))
        for side in [-1,1]:
            rod(M["leaf"],(x,y,.025),(tip+side*.10,y+side*.035,h*.65),.019)

def lilies(frame):
    for x,y,r in [(-.12,.04,.118),(.10,-.07,.095),(.13,.11,.068)]:
        points=[(x,y,.009)]+[(x+r*math.cos(i*math.tau/13),y+r*math.sin(i*math.tau/13),.009) for i in range(1,13)]
        mesh=bpy.data.meshes.new("lily pad")
        mesh.from_pydata(points,[],[tuple(range(len(points)))])
        obj=bpy.data.objects.new("lily pad",mesh)
        bpy.context.scene.collection.objects.link(obj)
        mesh.materials.append(M["lily"])
    for a in range(6):
        angle=a*math.tau/6
        oval(M["lotus"],(.10+.034*math.cos(angle),-.07+.034*math.sin(angle),.045),(.039,.021,.016),(0,-.14,angle))
    oval(M["beak"],(.1,-.07,.061),(.023,.023,.018))

def snow_scrub(frame):
    for a in range(7):
        angle=a*math.tau/7
        x,y=.13*math.cos(angle),.13*math.sin(angle)
        rod(M["fern"],(0,0,0),(x,y,.18+(.04 if a%2 else 0)),.013)
        oval(M["snowleaf"],(x*.75,y*.75,.125),(.063,.025,.018),(0,-.22,angle))
        oval(M["snow"],(x*.74,y*.74,.151),(.05,.023,.013),(0,-.22,angle))

SPECIES = {
    "rabbit":(3,lambda f:rabbit(f)), "snow_hare":(3,lambda f:rabbit(f,True)),
    "squirrel":(3,squirrel), "sparrow":(3,bird), "gull":(3,lambda f:bird(f,True)),
    "butterfly":(3,insect), "dragonfly":(3,lambda f:insect(f,True)), "frog":(3,frog),
    "fish":(3,fish), "crab":(3,crab), "fern":(2,fern), "mushrooms":(1,mushrooms),
    "flowers":(2,flowers), "reeds":(2,reeds), "lilies":(1,lilies), "snow_scrub":(1,snow_scrub),
}

ROUTE_SPECIES = {"rabbit", "snow_hare", "squirrel", "frog", "fish", "crab"}

def main(output):
    output.mkdir(parents=True,exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene=bpy.context.scene
    global M
    palette={
        "rabbit":"9B7854","cream":"E6D6AD","snow":"DDDCD0","light":"FCF1CF","pink":"BA827E",
        "eye":"332C25","squirrel":"B87842","tail":"765039","bird":"987F5F","birdmark":"C8A86B",
        "gull":"676E76","beak":"D0A14B","dragon":"4A8C89","wing":"C4D8D9","butterfly":"E0A04C",
        "butterspot":"724E3E","frog":"73914A","frogdark":"4B693E","fish":"728F95","fishlight":"D1C393",
        "crab":"BA704F","crabdark":"82523A","fern":"48764B","leaf":"83A05A","mush":"B47542",
        "mushunder":"D1B78A","mushlight":"D49E61","flower":"D4A9B9","lily":"6F9859",
        "lotus":"D69CA8","snowleaf":"81937A",
    }
    M={name:material(name,color) for name,color in palette.items()}
    bpy.ops.object.camera_add()
    camera=bpy.context.object
    direction=Vector((0,-17.33,20.08))
    # Center on a point above the map surface so the common ground anchor is below center.
    center=Vector((0,0,(ANCHOR[1]-SIZE/2)/PIXELS/(17.33/direction.length)))
    camera.location=center+direction
    focus(camera,center)
    camera.data.type="ORTHO"
    camera.data.ortho_scale=SIZE/PIXELS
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
    scene.cycles.samples=12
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
    variants = [(name, count, draw, 0) for name, (count, draw) in SPECIES.items()]
    for name, (count, draw) in SPECIES.items():
        if name in ROUTE_SPECIES:
            variants.extend([(name+"_north", count, draw, math.pi/2),
                             (name+"_south", count, draw, -math.pi/2)])
    for name,count,draw,angle in variants:
        for frame in range(count):
            for obj in list(scene.objects):
                if obj.type=="MESH":
                    bpy.data.objects.remove(obj,do_unlink=True)
            draw(frame)
            if angle:
                rotation = Matrix.Rotation(angle, 4, "Z")
                bpy.context.view_layer.update()
                for obj in scene.objects:
                    if obj.type == "MESH":
                        obj.matrix_world = rotation @ obj.matrix_world
            scene.render.filepath=str(output/f"{name}-{frame}.png")
            bpy.ops.render.render(write_still=True)
    (output/"sprites.json").write_text(json.dumps({
        "frameSize":SIZE,"pixelsPerTile":PIXELS,"anchor":ANCHOR,
        "species":{name: count for name,count,_,_ in variants}},indent=2),encoding="utf8")

if __name__=="__main__":
    main(Path(sys.argv[sys.argv.index("--")+1]).resolve())
