"""Build the south-road fishing ponds around the existing southbound causeway."""
import json
import math
import random
import sys
from pathlib import Path

import bpy
from mathutils import Vector
from mathutils.geometry import tessellate_polygon

sys.path.insert(0, str(Path(__file__).resolve().parent))
from bake_support import add_faces, bake_map, beam, block, emit_meshes, meshes, occluders, paint, pebble, sky_plane
from outdoor_details import OutdoorDetails

ROOT = Path(__file__).resolve().parents[2]
WATER_LEVEL = -.12
# Fill the southern land on both sides of the existing stone path. Keep the eastern
# road, the herb-slope exit and the south crossing approach at their original coordinates.
PONDS = [
    [(0,4),(5,4),(5,18),(0,18)],
    [(6,4),(12,4),(12,18),(6,18)],
]
FISHING_X = 7.5


def rectangle(group,mat,x0,y0,x1,y1,z=0):
    a,b,c,d=(x0,y0),(x1,y0),(x1,y1),(x0,y1)
    sky_plane(group,[(a,b,c),(a,c,d)],z,mat)

def rings(polygon):
    """Generate corresponding points for the grass edge, sloping bank and water."""
    points=[Vector(p) for p in polygon]
    normals=[]
    for a,b in zip(points,points[1:]+points[:1]):
        edge=(b-a).normalized()
        normals.append(Vector((-edge.y,edge.x)))
    corners=[normals[i-1]+normals[i] for i in range(len(points))]
    outer, middle, inner, deep = [], [], [], []
    for i,a in enumerate(points):
        n=(i+1)%len(points)
        b=points[n]
        count=max(2,math.ceil((b-a).length/.45))
        for j in range(count):
            t=j/count
            p=a.lerp(b,t)
            normal=corners[i].lerp(corners[n],t)
            jitter=.012*math.sin(i*2.1+j*1.9) if j else 0
            outer.append(tuple(p))
            middle.append(tuple(p+normal*.065))
            inner.append(tuple(p+normal*(.15+jitter)))
            deep.append(tuple(p+normal*(.25+jitter)))
    return outer,middle,inner,deep

def pond(polygon,mat,rng):
    outer,middle,inner,deep=rings(polygon)
    for i,o in enumerate(outer):
        n=(i+1)%len(outer)
        m,w=middle[i],inner[i]
        add_faces("鱼塘泥岸",mat["mud"],[(*o,0),(*outer[n],0),(*middle[n],-.05),(*m,-.05)],[(0,1,2,3)])
        add_faces("鱼塘泥岸",mat["bank"],[(*m,-.05),(*middle[n],-.05),(*inner[n],WATER_LEVEL),(*w,WATER_LEVEL)],[(0,1,2,3)])
        sky_plane("鱼塘水面浅缘",[(w,inner[n],deep[n]),(w,deep[n],deep[i])],WATER_LEVEL,mat["shore"])
    triangles=tessellate_polygon([[Vector(p) for p in deep]])
    sky_plane("鱼塘水面",[tuple(deep[i] for i in tri) for tri in triangles],WATER_LEVEL,mat["water"])
    for i,(a,b) in enumerate(zip(inner,inner[1:]+inner[:1])):
        if i%3==2:
            continue
        x,y=(a[0]+b[0])/2,(a[1]+b[1])/2
        # Keep the original fishing landing free.
        if FISHING_X-.4 < x < FISHING_X+.4 and y<4.4:
            continue
        radius=rng.uniform(.075,.135)
        pebble("鱼塘护岸石",mat["bank"],(x,y,-.045),(radius,radius*.76,radius*.64),segments=7)

def reed_cluster(x,y,angle,mat):
    for n in range(3):
        u=x+(n-1)*.09*math.cos(angle)
        v=y+(n-1)*.09*math.sin(angle)
        h=.22+.05*(n%2)
        beam("鱼塘岸边芦苇",mat["reed"],(u,v,-.065),(u+.035,v,h),.011,sides=5)
        pebble("鱼塘岸边芦苇",mat["reedtip"],(u+.035,v,h-.015),(.023,.021,.055),segments=6)
        for sign in (-1,1):
            beam("鱼塘岸边芦苇",mat["reed"],(u,v,-.025),(u+sign*.09,v+.04,h*.52),.014,sides=4)

def build(output):
    output.mkdir(parents=True, exist_ok=True)
    data = json.loads((ROOT / "app/src/main/assets/content/sample.json").read_text(encoding="utf8"))
    layout = next(scene for scene in data["scenes"] if scene["id"] == "south_road")
    width, height = len(layout["tiles"][0]), len(layout["tiles"])
    assert (width, height) == (14, 7)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.threads_mode = "FIXED"
    scene.render.threads = 10
    meshes.clear()
    occluders.clear()
    grass=paint("暖土和短草","819451",mottling="B6AE71",scale=1.4,relief=.13)
    path=paint("乡间夯土","B3A07E",mottling="CFBA91",scale=5.5,relief=.1)
    dark=paint("旧木梁","5D4332",mottling="946240",scale=6)
    wood=paint("板面","987047",mottling="B7925E",scale=9)
    roof=paint("旧青瓦","445658",mottling="657274",scale=6)
    stone=paint("石堤踏步","9F987F",mottling="C6B89C",scale=6,relief=.19)
    leaves=[paint("树冠",color,mottling="7D985B",scale=7) for color in ("4C6944","587B4C","6B864F")]
    rectangle("场地",grass,-10,-11,24,4)
    rectangle("场地",grass,-10,4,0,18)
    rectangle("场地",grass,5,4,6,18)
    rectangle("场地",grass,12,4,24,18)
    mat={
        "mud": paint("鱼塘湿土岸","807858",mottling="AA9772",scale=7,relief=.12),
        "bank": paint("鱼塘浅水石岸","929273",mottling="BCB58E",scale=8,relief=.18),
        "water": paint("南郊鱼塘水","446F6C",mottling="6B9890",scale=2.9,roughness=.44,relief=.055),
        "shore": paint("浅滩水","668F85",mottling="83A99A",scale=4,roughness=.48),
        "wood": paint("塘边旧木","8F6843",mottling="B48A5B",scale=6,relief=.11),
        "reed": paint("鱼塘芦苇青叶","76945D"),
        "reedtip": paint("鱼塘芦苇穗","8B704A"),
    }
    rng=random.Random(113)
    for polygon in PONDS:
        pond(polygon,mat,rng)
    for x,y,angle in ((.18,4.6,1.57),(1.5,4.13,0),(3.7,4.15,0),
                      (4.86,6.15,1.57),(6.15,5.36,1.57),(8.8,4.13,0),
                      (10.7,4.14,0),(11.86,5.65,1.57)):
        reed_cluster(x,y,angle,mat)
    for j in range(5):
        block("鱼塘钓位木板",mat["wood"],(FISHING_X-.30+j*.15,4.12,.003),(.143,.31,.065))
    for x in (FISHING_X-.30,FISHING_X+.30):
        block("鱼塘钓位支桩",dark,(x,4.27,-.08),(.073,.073,.28))

    # Make the three northern entrances and both southern causeways visually continuous.
    for x in (1,10,12):
        rectangle("道路",path,x+.08,-3,x+.92,3.88,.016)
    rectangle("道路",path,1.04,3.08,12.96,3.92,.017)
    for x in (5,12):
        rectangle("道路",path,x+.065,3.92,x+.935,10.25,.016)
        for i in range(25):
            for side in (-1,1):
                block("石堤踏步",stone,(x+.5+side*.205,4.05+i*.24,.039),(.393,.23,.044))
    for x,y in ((3,0),(8,1),(0,2),(13,2)):
        u,v=x+.48,y+.46
        h=rng.uniform(.86,1.06)
        beam("树木",dark,(u,v,0),(u+.045,v+.04,h),.085)
        for dx,dy,dz in ((-.22,0,.01),(.20,.04,.11),(0,-.16,.22)):
            pebble("树冠",rng.choice(leaves),(u+dx,v+dy,h+dz),(.30,.27,.31))
    # The old rest shelter remains a recognizable landmark; no resident occupies it in production.
    cx,cy=4.37,2.45
    for dx in (-.53,.53):
        for dy in (-.31,.31):
            block("凉棚",dark,(cx+dx,cy+dy,.49),(.115,.115,.98))
    for j in range(14):
        block("凉棚",roof if j%2 else stone,(cx-.65+(j+.5)*1.3/14,cy,1.09),(1.3/14+.012,.86,.13))
    block("凉棚",wood,(cx,cy,.95),(1.35,.9,.10))
    block("凉棚坐凳",wood,(cx-.09,cy+.2,.21),(.66,.28,.21))
    occluders.update({"树木","树冠","凉棚","凉棚坐凳","鱼塘护岸石","鱼塘钓位木板","鱼塘钓位支桩"})
    emit_meshes(scene,{"鱼塘钓位木板":.009,"石堤踏步":.012})
    bpy.context.view_layer.update()
    graph=bpy.context.evaluated_depsgraph_get()
    for y,row in enumerate(layout["terrain"]):
        for x,kind in enumerate(row):
            if kind!="w":
                continue
            hit,p,_,_,obj,_=scene.ray_cast(graph,Vector((x+.5,-y-.5,5)),Vector((0,0,-1)),distance=10)
            assert hit and obj.name.startswith("鱼塘水面") and abs(p.z-WATER_LEVEL)<.002,(x,y,obj.name,p)
    protected={(7,3),(7,4),(4,2),(4,3)}
    for door in layout["exits"]:
        for key in ("tile","returnTile"):
            protected.add((door[key]["x"],door[key]["y"]))
    meshes.clear()
    occluders.clear()
    detail=OutdoorDetails(scene,graph,layout,protected).build()
    (output/"details.json").write_text(json.dumps(detail,ensure_ascii=False,indent=2),encoding="utf8")
    bake_map(output,"south_road",width,height,samples=20,pixels_per_tile=112)
    metadata=json.loads((output/"projection.json").read_text(encoding="utf8"))
    metadata["waterLevel"]=WATER_LEVEL
    (output/"projection.json").write_text(json.dumps(metadata,indent=2)+"\n",encoding="utf8")


if __name__=="__main__":
    build(Path(sys.argv[sys.argv.index("--")+1]).resolve())
