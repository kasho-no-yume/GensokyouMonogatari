"""Author the Bedrock Blockbench source and export its GeckoLib assets."""

import argparse
import base64
import io
import json
import math as m
import random
import sys
import uuid
from pathlib import Path

from PIL import Image, ImageColor, ImageDraw

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from export_reimu_npc import ASSETS, animations, geometry

ID = "kaenbyou_rin"
SIZE = 256
ATLAS = Image.new("RGBA", (SIZE, SIZE))
TILES = []
ELEMENTS = []
BONES = {}
FACES = ("north", "south", "east", "west", "up", "down")


def uid(key):
    return str(uuid.uuid5(uuid.NAMESPACE_URL, "gensokyou/" + ID + "/" + str(key)))


def clean(values):
    return [round(float(v), 5) or 0 for v in values]


def rgb(color):
    return ImageColor.getrgb("#" + color)


def tile(name, w, h, paint):
    im = Image.new("RGBA", (w, h))
    paint(im, ImageDraw.Draw(im))
    TILES.append((name, im))
    return name


def material(name, colors, style="cloth", w=12, h=20, bias=0, trim=None, flower=None):
    pal = list(map(rgb, colors.split()))
    seed = random.Random(name)
    wave = seed.uniform(-1, 1)

    def paint(im, d):
        for y in range(h):
            for x in range(w):
                u, v = (x+.5)/w, (y+.5)/h
                noise = seed.choice([-.25, -.10, 0, 0, .08, .2])
                if style == "hair":
                    streak = .64*m.sin(17*u+v*2.4+wave) + .32*m.sin(51*u-v*3)
                    glint = 1.27*m.exp(-((v-.26-.17*u)/.117)**2)
                    l = 2.47+streak+glint-1.35*v+noise
                elif style == "skin":
                    l = 3.1 - .83*v - .67*abs(2*u-1)**4 + noise*.65
                elif style == "leather":
                    l = 1.7 + 1.9*m.exp(-((u-.35)/.37)**2-((v-.24)/.25)**2)-.85*v+noise
                elif style == "braid":
                    l = 1.7+1.35*max(0, m.sin(3.3*u+5.4*v))+.72*m.sin(3.2*u)-1.1*v+noise
                elif style == "tail":
                    l = 1.9+1.35*m.exp(-((u-.30)/.31)**2)+.07*m.sin(v*9+u*5)+noise*.42
                elif style == "metal":
                    l = 1.3 + 1.75*(1-v) + .65*m.sin(8*u-5*v) + noise
                else:
                    l = 1.55 + .95*m.sin(4.4*u+wave)**2 + .37*m.sin(15*u+v*2)-.50*v+noise
                if x in (0, w-1):
                    l -= .34
                if y == 0:
                    l += .32
                if y == h-1:
                    l -= .46
                im.putpixel((x,y), (*pal[max(0,min(len(pal)-1,round(l+bias)))],255))
        if flower:
            ox, oy, variant = flower
            stem = "#3f6254"
            d.line([(ox-3,h-1),(ox,oy+5),(ox+1,oy)], fill=stem)
            d.polygon([(ox,oy+6),(ox-4,oy+3),(ox-6,oy+3),(ox-3,oy+6)],fill="#37584c")
            d.polygon([(ox,oy+8),(ox+4,oy+5),(ox+6,oy+4),(ox+4,oy+8)],fill="#4b7060")
            d.line([(ox-2,oy+9),(ox-5,oy+6)],fill="#56776a")
            petal = ("#4b5291","#5d71a0","#789dbe") if variant==0 else ("#464477","#6267a1","#9ca9cb")
            d.polygon([(ox-4,oy-1),(ox-2,oy-4),(ox+2,oy-4),(ox+4,oy-1),
                       (ox+3,oy+2),(ox,oy+4),(ox-3,oy+2)],fill="#27263c")
            d.polygon([(ox-3,oy),(ox-2,oy-2),(ox,oy-3),(ox+2,oy-2),(ox+3,oy),
                       (ox+1,oy+2),(ox-1,oy+2)],fill=petal[0])
            d.line([(ox-2,oy),(ox-1,oy-2),(ox+1,oy-2),(ox+2,oy)],fill=petal[1])
            d.line([(ox-1,oy),(ox+1,oy)],fill=petal[2])
            d.point((ox,oy+1),fill="#d3ddbd")
            d.point((ox+5,oy-4),fill="#728576")
        if trim:
            for y,color in trim:
                d.line((0,y%h,w-1,y%h),fill="#" + color)

    return tile(name,w,h,paint)


HAIR = "591a29 85212d b93239 df4845 f4755c ff9e7a"
RED = "351720 5a2029 812831 a63139 d14a4c e77363"
CHARCOAL = "201b27 2e242f 40333c 55434a 6a555a 7a6768"
SKIRT = "211a25 2f2531 42323c 59444b 6a5458 8b6b6b"
GREEN = "1b2c2c 273e37 36584a 47705b 639076 86a993"
SKIN = "aa5956 d18572 eda98b f6c4a4 ffdbba ffe7ca"
RIBBON = "221820 332431 49333c 62454c 7d555c 9b6868"
TAIL = "321d24 49282e 65403e 80524b a66a59 be8772"
SHOE = "211822 34232c 493039 684449 83585c a77d7c"

for name, colors, style, w, h, bias, trim in [
    ("hair",HAIR,"hair",16,20,0,None),("fringe",HAIR,"hair",14,22,.25,None),
    ("hair_dark",HAIR,"hair",12,16,-.6,None),("braid",HAIR,"braid",16,14,.1,None),
    ("braid_shade",HAIR,"braid",12,14,-.55,None),("red",RED,"cloth",12,14,.35,None),
    ("ear",RIBBON,"leather",14,16,.15,None),("ear_felt",RED,"cloth",12,14,.45,None),
    ("ear_dark",CHARCOAL,"leather",10,14,-.15,None),("skin",SKIN,"skin",12,18,0,None),
    ("skin_light",SKIN,"skin",10,12,.2,None),("bodice",CHARCOAL,"cloth",20,25,.12,None),
    ("cloth",CHARCOAL,"cloth",16,21,.02,None),("cloth_dark",CHARCOAL,"cloth",12,16,-.42,None),
    ("skirt",SKIRT,"cloth",14,21,.12,None),("lining",SKIRT,"cloth",9,12,-.78,None),
    ("waist",RIBBON,"leather",20,8,.12,[(0,"7f565a"),(-1,"30212b")]),
    ("ruffle",GREEN,"cloth",12,13,.75,[(0,"355949"),(-2,"749681"),(-1,"354e45")]),
    ("green",GREEN,"cloth",12,16,.22,None),("green_edge",GREEN,"cloth",13,9,.81,[(0,"466c58"),(-1,"304639")]),
    ("tail",TAIL,"tail",10,15,.05,None),("tail_tip",TAIL,"tail",10,14,.12,None),
    ("bow",RIBBON,"leather",14,14,.50,None),("bow_knot",RIBBON,"leather",8,11,.72,None),
    ("shoe",SHOE,"leather",14,16,.28,None),("sole",SHOE,"cloth",12,9,-.57,None),
    ("bone","426395 769bd4 a3c5f2 cfe3ff f5f6ff ffffff","skin",12,12,0,None),
    ("spark","3671c8 4b91e9 69b8ff 90d3ff d1f0ff f4fcff","metal",8,10,.55,None),
]:
    material(name,colors,style,w,h,bias,trim)

for i in range(16):
    material(f"gore_{i:02}",SKIRT,"cloth",14,23,.08+(i%2)*.17,
             flower=(6+i%3,9+(i*3)%8,i%2) if i not in (2,6,10,14) else None)
for i in range(3):
    material(f"brocade_{i}",CHARCOAL,"cloth",17,22,.23,flower=(8,9+i*2,i%2))


def face(im, d):
    for y in range(30):
        for x in range(32):
            a = abs(x-15.5)/15.5
            color = (255,220,185) if a < .8 else (244,194,164)
            if y>=27:
                color = (250,208,177) if a<.66 else (232,170,147)
            if y<=7:
                color = (248,207,172) if a<.72 else (233,168,143)
            im.putpixel((x,y),(*color,255))
    for flip in [False,True]:
        def pts(xs):
            return [(31-x if flip else x,y) for x,y in xs]
        def poly(xs,c):
            d.polygon(pts(xs), fill=c)
        def line(xs,c):
            d.line(pts(xs), fill=c)
        poly([(2,18),(8,18),(11,19),(10,21),(4,22),(2,21)],"#f1a09b")
        line([(3,20),(6,20)],"#e88989")
        line([(7,19),(8,19)],"#ffd0b1")
        poly([(3,10),(5,9),(10,9),(13,11),(12,16),(10,18),(6,18),(4,16)],"#682b37")
        poly([(4,11),(6,10),(10,10),(12,11),(12,15),(10,17),(6,17),(5,16)],"#fff2df")
        poly([(7,10),(10,10),(12,12),(12,15),(10,17),(7,16),(6,13)],"#9d263b")
        poly([(7,13),(11,13),(11,15),(10,16),(7,16)],"#d94048")
        line([(7,15),(10,15)],"#ff7660")
        line([(8,11),(8,14)],"#3a2233")
        line([(9,11),(9,13)],"#3a2233")
        poly([(6,11),(8,11),(8,12),(7,13),(6,13)],"#fffaf2")
        d.point(pts([(10,15)])[0],fill="#ffbe89")
        line([(2,9),(4,10),(5,9),(11,9),(13,11)],"#342131")
        line([(5,6),(8,5),(11,6)],"#932d3c")
    d.point((16,19),fill="#e8a38a")
    d.line([(13,23),(17,23),(19,22)],fill="#7b3943")
    d.line([(15,24),(17,24)],fill="#d17a73")
    d.point((20,21),fill="#f7bd9a")


tile("face",32,30,face)


def skull_face(im,d):
    d.rectangle((0,0,19,17), fill="#edf3ff")
    d.polygon([(0,0),(4,0),(2,4),(2,11),(4,14),(4,17),(0,17)],fill="#98bbf1")
    d.polygon([(13,0),(19,0),(19,17),(15,17),(18,10),(17,3)],fill="#aacdfb")
    for s in [1,-1]:
        def pts(a):
            return [(x if s==1 else 19-x,y) for x,y in a]
        d.polygon(pts([(2,6),(7,6),(9,8),(8,11),(5,12),(3,10)]),fill="#2c4c9e")
        d.line(pts([(3,7),(7,7)]),fill="#5577c8")
    d.polygon([(8,13),(9,11),(10,11),(11,13)],fill="#638aca")
    for x in (5,8,11,14):
        d.line((x,16,x,17),fill="#7ba0df")


tile("skull",20,18,skull_face)


def flame(im,d):
    d.polygon([(2,22),(4,17),(8,13),(9,8),(12,12),(13,7),(13,4),(16,8),
               (19,5),(20,0),(22,3),(22,8),(26,5),(25,12),(28,10),(29,14),
               (31,10),(33,8),(32,16),(34,21),(34,28),(31,35),(26,41),(19,43),
               (12,42),(6,39),(3,34),(0,33),(1,30)], fill="#3363d0")
    d.polygon([(3,25),(6,20),(8,17),(10,10),(11,17),(15,14),(16,8),(17,15),
               (21,9),(22,5),(22,13),(26,10),(23,19),(28,16),(31,12),(29,20),
               (32,25),(32,30),(27,37),(22,41),(13,41),(7,37),(4,33)],fill="#518fec")
    d.polygon([(6,29),(8,22),(11,18),(10,24),(15,20),(17,15),(17,22),(23,17),
               (22,23),(25,22),(28,18),(28,25),(30,29),(25,37),(20,39),(13,38),(8,35)],fill="#7db8ff")
    d.polygon([(10,30),(13,24),(13,28),(18,25),(20,22),(20,26),(25,24),(24,29),(27,30),
               (24,35),(19,38),(13,36)],fill="#a7d7ff")
    d.line([(4,30),(4,27),(6,24)], fill="#b9ddff")
    d.line([(26,34),(27,32),(27,28)],fill="#d0ecff")
    d.line([(12,38),(18,40),(22,39)],fill="#bce9ff")
    d.line([(14,11),(15,9)],fill="#c3e5ff")


tile("flame",35,44,flame)


def bone(name, origin, parent=None, rotation=(0,0,0), color=0):
    b = dict(name=name, origin=clean(origin), rotation=clean(rotation), color=color, uuid=uid(name),
             export=True, isOpen=name in {"root","body","head"}, locked=False, visibility=True, children=[])
    BONES[name] = b
    if parent:
        BONES[parent]["children"].append(b)
    return name


def cube(b,name,p,size,tex,rot=(0,0,0),pivot=None):
    lo = clean(c-s/2 for c,s in zip(p,size))
    hi = clean(c+s/2 for c,s in zip(p,size))
    tex = ({f:tex for f in FACES} if isinstance(tex,str)
           else dict(zip(FACES,tex)) if isinstance(tex,tuple)
           else {f:tex.get(f,tex.get("all")) for f in FACES})
    eid = uid(f'{b}/{name}')
    assert all(e["uuid"] != eid for e in ELEMENTS), (b,name)
    ELEMENTS.append(dict(name=name,type="cube",uuid=eid,box_uv=False,autouv=0,locked=False,
                         visibility=True,render_order="default",allow_mirror_modeling=True,export=True,shade=True,
                         origin=clean(pivot or p),rotation=clean(rot),color=BONES[b]["color"],
                         **{"from":lo,"to":hi},faces=tex))
    BONES[b]["children"].append(eid)


def beam(b,name,a,e,w,d,tex,overlap=.12):
    # The cube's top is a, and its bottom is e.
    dx,dy,dz = [u-v for u,v in zip(a,e)]
    length = m.sqrt(dx*dx+dy*dy+dz*dz)
    pitch = m.degrees(m.asin(dz/length))
    roll = m.degrees(m.atan2(-dx,dy))
    cube(b,name,tuple((u+v)/2 for u,v in zip(a,e)),(w,length+overlap,d),tex,(pitch,0,roll))


def bow(parent,name,point,scale=1,angle=0):
    b = bone(name,point,parent,(0,0,angle),3)
    x,y,z=point
    for s, tag in [(1,"r"),(-1,"l")]:
        cube(b,tag+"_loop",(x+s*.71*scale,y+.20*scale,z),(.99*scale,.90*scale,.48*scale),"bow",(0,0,s*19))
        cube(b,tag+"_fold",(x+s*.39*scale,y-.17*scale,z-.04*scale),(.61*scale,.51*scale,.45*scale),"bow",(0,0,-s*22))
        beam(b,tag+"_end",(x+s*.22*scale,y-.15*scale,z+.1*scale),
             (x+s*.71*scale,y-.74*scale,z+.12*scale),.33*scale,.24*scale,"bow")
    cube(b,"knot",(x,y,z-.14*scale),(.50*scale,.62*scale,.49*scale),"bow_knot")
    return b


def character():
    bone("root",(0,0,0))
    body=bone("body",(0,15.3,0),"root",color=2)
    cube(body,"hip",(0,15.21,.13),(6.29,1.65,4.25),"cloth_dark")
    cube(body,"waist_seam",(0,16.24,.05),(6.7,1.15,4.9),"waist")
    cube(body,"fitted_waist",(0,17.7,.02),(6.1,2.95,4.55),"bodice")
    cube(body,"bodice",(0,20.13,.03),(7.15,3.96,4.91),{"all":"bodice","north":"brocade_0","south":"brocade_1"})
    cube(body,"upper_yoke",(0,21.6,-.08),(6.9,1.40,5.06),"cloth")
    for s in (-1,1):
        cube(body,"yoke_"+str(s),(s*2.66,22.13,.10),(1.77,1.08,4.58),"cloth",(0,0,-s*14))
        beam(body,"princess_seam_"+str(s),(s*2.58,20.84,-2.56),(s*1.8,16.74,-2.33),.22,.14,"cloth_dark")
    cube(body,"neck",(0,23.2,0),(2.32,2.11,2.32),"skin")
    cube(body,"collar_back",(0,23.01,1.08),(3.73,1.54,.83),"green",(13,0,0))
    for s in (-1,1):
        cube(body,"collar_side_"+str(s),(s*1.62,23,-.03),(.85,1.52,2.26),"green",(0,0,s*12))
        beam(body,"collar_front_"+str(s),(s*1.65,23.25,-1.64),(s*.17,22.10,-2.56),.70,.40,"green_edge")
        beam(body,"red_binding_"+str(s),(s*2.52,22.25,-2.43),(s*.21,21.90,-2.65),.21,.21,"red")
    cube(body,"collar_clasp",(0,21.95,-2.73),(.43,.37,.38),"red")

    head=bone("head",(0,24,0),body,color=1)
    cube(head,"complexion",(0,27.57,-.30),(7.9,7.30,6.71),{"all":"skin","north":"face"})
    hair=bone("hair",(0,29.6,.05),head,color=1)
    cube(hair,"crown",(0,30.78,.22),(8.65,2.75,7.51),"hair")
    cube(hair,"crown_rounding",(0,32.10,.32),(7.12,.57,6.32),"hair")
    cube(hair,"occiput",(0,28.74,2.70),(8.26,5.8,2.64),"hair")
    for i in range(7):
        x=(i-3)*1.08
        y=25.05+abs(x)*.17+(i%3)*.16
        beam(hair,"nape_"+str(i),(x,29.45,3.57),(x*1.08,y,3.35),1.53,1.34,
             "hair" if i%3 else "hair_dark")
    fringe=bone("fringe",(0,31.04,-3.21),hair,color=1)
    locks=[(-3.54,28.65,-3.97,1.28),(-2.72,29.0,-4.13,1.30),(-1.68,29.54,-4.10,1.34),
           (-.62,29.08,-4.22,1.45),(.52,29.33,-4.20,1.4),(1.64,29.77,-4.14,1.27),
           (2.74,29.28,-4.02,1.34),(3.58,28.55,-3.91,1.31)]
    for i,(x,y,z,w) in enumerate(locks):
        t=(x*.79-.28,31.65-.09*abs(x),-3.04+.085*abs(x))
        q=(x-.10,y+.53,z+.12)
        beam(fringe,f"fringe_{i}_sweep",t,q,w,1.24,"fringe")
        beam(fringe,f"fringe_{i}_tip",q,(x+.13,y,z),w*.67,.81,"hair")
    beam(hair,"part_swept",(-.64,31.99,-1.93),(-2.91,31.91,-2.94),.63,.41,"fringe")

    for s,tag in [(1,"right"),(-1,"left")]:
        side=bone("lock_"+tag,(s*3.94,30.43,-1.88),hair,color=1)
        cube(side,"temple",(s*4.0,28.76,-1.14),(1.16,4.39,4.78),"hair",(0,s*3,-s*7))
        beam(side,"face_lock",(s*3.73,30.25,-3.32),(s*4.10,26.76,-3.66),1.36,1.18,"fringe")
        beam(side,"face_tip",(s*4.10,27.2,-3.63),(s*3.77,25.99,-3.07),.87,.75,"hair_dark")
        cube(side,"flared_tuft",(s*4.25,27.87,1.00),(1.03,2.2,2.18),"hair",(2,0,s*13))
        ear=bone("ear_"+tag,(s*2.92,31.24,.28),head,(0,-s*4,0),3)
        # Layered silhouette with a slim red interior.
        for i,(dx,y,z,w,h,d) in enumerate([
            (2.94,31.77,.33,3.05,1.49,2.87),(3.26,32.75,.38,2.45,1.55,2.32),
            (3.56,33.61,.39,1.82,1.36,1.89),(3.94,34.33,.41,1.37,1.25,1.47),
            (4.29,34.92,.43,.90,1.03,1.08),(4.54,35.36,.43,.51,.83,.67),
        ]):
            cube(ear,f"outer_{i}",(s*dx,y,z),(w,h,d),{"all":"ear","south":"ear_dark"},(0,0,-s*28))
            if i<5:
                cube(ear,f"inner_{i}",(s*(dx-.05),y+.06,z-d/2-.045),(w*.62,h*.94,.26),
                     "ear_felt",(0,0,-s*28))
        bow(head,"ear_bow_"+tag,(s*(4.13 if s<0 else 4.05),31.72 if s<0 else 31.37,
                               -3.66 if s<0 else -3.43),1.22 if s<0 else .87,-s*21)

        points=[(s*4.00,27.42,-.77),(s*4.52,25.52,-1.9),(s*4.78,23.70,-2.48),
                (s*4.89,22.0,-2.87),(s*5.20,20.39,-3.18),(s*5.48,19.18,-3.22)]
        if s<0:
            points=[(x-.14*(i>1),y-.28*i,z+.33*i) for i,(x,y,z) in enumerate(points)]
        last=head
        for i,(a,e) in enumerate(zip(points,points[1:]),1):
            last=bone(f"braid_{tag}_{i}",a,last,color=1)
            width=1.38-.095*i
            beam(last,"plait_core",a,e,width*.82,width*.78,"hair_dark")
            for v in (-1,1):
                p=(a[0]+v*width*.23,a[1]-.08,a[2]+v*.24)
                q=(e[0]-v*width*.23,e[1]+.21,e[2]-v*.29)
                beam(last,"plait_"+str(v),p,q,width*.71,width*.79,"braid" if v<0 else "braid_shade")
        x,y,z=points[-1]
        bow(last,"braid_bow_"+tag,(x,y+.59,z-.38),.79,-s*15)
        beam(last,"loose_tip",(x,y+.56,z),(x+s*.54,y-.92,z+.12),.79,.68,"hair")
        beam(last,"loose_wisp",(x+s*.2,y+.22,z-.24),(x+s*.22,y-1.27,z-.33),.54,.45,"fringe")

        arm=bone("arm_"+tag,(s*3.68,21.9,.06),body,(0,0,s*9),2)
        cube(arm,"gathered_shoulder",(s*4.39,21.13,.04),(2.87,2.79,3.27),"cloth",(0,0,s*6))
        cube(arm,"shoulder_brocade",(s*4.45,21.06,-1.53),(2.37,2.31,.20),"brocade_2",(0,0,s*6))
        cube(arm,"upper_sleeve",(s*4.56,19.25,.03),(2.49,3.82,2.78),"cloth")
        elbow=bone("elbow_"+tag,(s*4.56,17.69,-.05),arm,(-8 if s==1 else -13,0,s*2),2)
        cube(elbow,"elbow_crease",(s*4.57,17.56,-.05),(2.23,1.23,2.55),"cloth_dark")
        cube(elbow,"lower_sleeve",(s*4.57,15.85,-.06),(2.3,3,2.68),"cloth")
        cube(elbow,"front_fold",(s*4.75,15.91,-1.42),(.53,2.65,.18),"cloth_dark",(0,0,s*6))
        cube(elbow,"cuff",(s*4.57,14.4,-.08),(2.57,1.19,2.87),"green")
        cube(elbow,"cuff_binding",(s*4.57,14.03,-.08),(2.63,.29,2.94),"red")
        hand=bone("hand_"+tag,(s*4.57,13.88,-.10),elbow,color=1)
        cube(hand,"palm",(s*4.57,13.21,-.12),(1.62,1.69,1.72),"skin")
        cube(hand,"thumb",(s*3.83,13.25,-.5),(.56,1.11,.81),"skin_light",(0,0,s*14))
        cube(hand,"finger_edge",(s*4.57,12.63,-.23),(1.51,.62,1.39),"skin_light")

        x=s*2.12
        leg=bone("leg_"+tag,(x,14.67,.12),"root",color=1)
        cube(leg,"thigh",(x,11.30,.16),(2.73,7.48,2.87),"skin")
        shin=bone("shin_"+tag,(x,7.91,.22),leg,color=1)
        cube(shin,"knee",(x,7.56,.19),(2.55,1.61,2.61),"skin")
        cube(shin,"calf",(x,5.17,.24),(2.43,5.23,2.52),"skin")
        shoe=bone("shoe_"+tag,(x,2.77,.1),shin,color=3)
        cube(shoe,"sole",(x,.28,-.46),(2.89,.56,4.38),"sole")
        cube(shoe,"toe",(x,.89,-1.19),(2.83,1.24,2.92),"shoe")
        cube(shoe,"toe_cap",(x,1.35,-1.51),(2.65,.66,2.18),"shoe")
        cube(shoe,"heel",(x,1.12,.91),(2.74,1.7,1.61),"shoe")
        cube(shoe,"strap",(x,1.92,-.59),(2.82,.47,.69),"bow")
        bow(shoe,"shoe_bow_"+tag,(x,1.95,-1.11),.62,s*5)
        if s<0:
            cube(shin,"gaiter_top",(x,6.94,.23),(2.76,.64,2.86),"bow",(0,0,-9))
            for j in range(2):
                cube(shin,f"gaiter_wrap_{j}",(x,5.78-j*1.50,.24),(2.68,.56,2.77),"bow",(0,0,22 if not j else -17))
            bow(shin,"gaiter_bow",(x-.89,6.97,-1.21),.48,-16)
            beam(shin,"gaiter_tie_A",(x-.96,6.81,-1.32),(x-1.70,5.65,-1.37),.46,.19,"bow")
            beam(shin,"gaiter_tie_B",(x-1.70,5.65,-1.37),(x-1.47,4.76,-1.54),.36,.16,"bow")

    skirt=bone("skirt",(0,16.18,.05),"root",color=4)
    cube(skirt,"inner_skirt",(0,12.1,0),(7.2,7.7,5.25),"lining")
    # Each sector has its own hinge, three sloped skirt sections and a deeper green pleat.
    for i in range(16):
        angle=i*m.tau/16
        const=(-m.sin(angle),-m.cos(angle))
        a,b=const
        # The dress is broader from side to side, with extra fabric toward the back.
        elliptic=1+.27*abs(a)+.06*max(0,b)
        radius=lambda x:(x*elliptic*a,x*elliptic*b+.10)
        p=radius(2.56)
        g=bone(f"panel_{i:02}",(p[0],16.05,p[1]),skirt,color=4)
        stages=[(16.14,13.48,2.54,3.65,1.40,"skirt"),(13.54,10.27,3.61,5.31,2.12,f"gore_{i:02}"),
                (10.34,7.55,5.23,7.03,2.77,f"gore_{i:02}"),(7.64,6.28+(i%2)*.18,6.95,7.96,3.35,"ruffle")]
        tangential=1+.25*abs(b)+.10*abs(a)
        for j,(top,bottom,r1,r2,w,t) in enumerate(stages):
            y=(top+bottom)/2
            r=(r1+r2)/2*elliptic
            pitch=m.degrees(m.atan2((r2-r1)*elliptic,top-bottom))
            length=m.hypot((r2-r1)*elliptic,top-bottom)
            cube(g,f"cloth_{j}",(r*a,y,r*b+.10),(w*tangential,length+.17,.86 if j<3 else .65),
                 {"north":t,"up":t,"all":"green" if j==3 else "lining"},
                 (pitch,m.degrees(angle),0))
        r=7.48*elliptic
        cube(g,"raised_hem_pleat",(a*(r+.34),7.00,b*(r+.34)+.10),(.58,1.61,.29),
             "green_edge",(31,m.degrees(angle),0))

    tail_points = {
        "high": [(1.22,15.73,2.47),(2.85,16.09,4.19),(5.06,17.46,5.50),(6.83,20.03,5.77),
                 (7.79,22.75,5.78),(9.10,25.20,5.58),(11.51,26.17,5.05),(13.57,25.47,4.23),
                 (14.48,24.13,3.49)],
        "low": [(1.17,15.62,2.67),(3.25,15.14,4.07),(6.02,15.49,5.83),(8.03,17.01,6.73),
                (9.12,19.31,6.61),(10.58,20.88,6.21),(12.21,21.02,5.60),(13.31,20.04,4.91),
                (13.36,18.7,4.42)],
    }
    for name, points in tail_points.items():
        parent=body
        for i,(a,e) in enumerate(zip(points,points[1:])):
            parent=bone(f"tail_{name}_{i}",a,parent,color=3)
            w=1.23-.053*i
            beam(parent,"curve",a,e,w,w*.90,"tail" if i<6 else "tail_tip",.42)
            if i==7:
                cube(parent,"round_tip",e,(w*.86,w*.84,w*.86),"tail_tip",(14,0,-24))

    spirits=bone("spirits",(0,19.40,0),"root",color=5)
    for tag,p,scale in [("right",(12.4,13.45,-1.8),.88),("left",(-11.7,22.9,.0),1.04)]:
        x,y,z=p
        wisp=bone("wisp_"+tag,p,spirits,(0,-8 if x>0 else 14,-8 if x>0 else 8),5)
        flame_b=bone("flame_"+tag,(x,y+.9,z+.52),wisp,color=5)
        for i,angle in enumerate([0,90]):
            cube(flame_b,"flame_"+str(i),(x,y+1.90*scale,z+.31*scale),(6.25*scale,9.96*scale,.012),
                 {"north":"flame","south":"flame"},(0,angle,0))
        skull=bone("skull_"+tag,(x,y,z-.10),wisp,(1,9 if x>0 else -12,0),5)
        cube(skull,"cranium",(x,y+.13*scale,z-.66*scale),(2.75*scale,2.34*scale,2.16*scale),
             {"all":"bone","north":"skull"})
        cube(skull,"rounded_crown",(x,y+1.17*scale,z-.63*scale),(2.22*scale,.50*scale,1.86*scale),"bone")
        cube(skull,"jaw",(x,y-1.08*scale,z-.86*scale),(1.67*scale,.55*scale,1.45*scale),"bone")
        for s in [-1,1]:
            cube(skull,"cheek_"+str(s),(x+s*1.16*scale,y-.72*scale,z-1.18*scale),(.53*scale,.59*scale,.99*scale),
                 "bone",(0,0,s*15))
        for i,(dx,dy,dz) in enumerate([(-2.91,4.8,.28),(2.62,5.7,-.21),(-2.50,-1.21,.9)]):
            p2=(x+dx*scale,y+dy*scale,z+dz*scale)
            spark=bone(f"ember_{tag}_{i}",p2,wisp,color=5)
            cube(spark,"ember",p2,(.25+(.13 if i==0 else 0),.63-i*.08,.26),"spark",(0,12,27-24*i))


def author_animations():
    tracks=[]

    def clip(label, seconds):
        animators={}
        a=dict(uuid=uid(label),name=label,loop="loop",override=False,length=seconds,snapping=24,
               selected=label=="idle",anim_time_update="",blend_weight="",start_delay="",loop_delay="",
               animators=animators)
        tracks.append(a)

        def track(bone_name,channel,fn,samples=8,interpolation="catmullrom"):
            key=BONES[bone_name]["uuid"]
            entry=animators.setdefault(key,dict(name=bone_name,type="bone",keyframes=[]))
            for i in range(samples+1):
                q=i/samples
                values=clean(fn(m.tau*q if i<samples else 0))
                point={axis:str(value) for axis,value in zip("xyz", values)}
                entry["keyframes"].append(dict(channel=channel,data_points=[point],uuid=uid(f"{label}/{bone_name}/{channel}/{i}"),
                    time=round(seconds*q,5),color=-1,interpolation=interpolation))
        return track

    sin,cos=m.sin,m.cos

    def stride(t,s):
        phase=t+(m.pi if s<0 else 0)
        stance=max(0,sin(phase))
        swing=max(0,-sin(phase))
        thigh=(23*cos(phase)+9*swing,s*1.4*sin(t),s*(1.4+.8*cos(t)))
        knee=(-46*swing**1.45-5.5*stance**2,0,0)
        shoe=(-.76*(thigh[0]+knee[0])+9*stance**4+2*swing**2,0,0)
        return thigh,knee,shoe

    def rotate_point(point,pivot,angles):
        x,y,z=(v-p for v,p in zip(point,pivot))
        a,b,c=map(m.radians,angles)
        y,z=y*cos(a)-z*sin(a),y*sin(a)+z*cos(a)
        x,z=x*cos(b)+z*sin(b),-x*sin(b)+z*cos(b)
        x,y=x*cos(c)-y*sin(c),x*sin(c)+y*cos(c)
        return tuple(v+p for v,p in zip((x,y,z),pivot))

    def ground(t):
        heights=[]
        for side in (1,-1):
            tag="right" if side>0 else "left"
            joints=[BONES[f"{joint}_{tag}"]["origin"] for joint in ("leg","shin","shoe")]
            angles=stride(t,side)
            for x in (-1.445,1.445):
                for z in (-2.65,1.73):
                    p=(joints[0][0]+x,0,z)
                    for pivot,axis in reversed(list(zip(joints,angles))):
                        p=rotate_point(p,pivot,axis)
                    heights.append(p[1])
        return (.13*sin(t),.035-min(heights),0)

    idle=clip("idle",2.8)
    walk=clip("walk",1.0)
    fly=clip("float",2.6)
    idle("body","position",lambda t:(0,.15-.15*cos(t),0))
    idle("body","rotation",lambda t:(.6*sin(t),.8*sin(t+.6),1.18*sin(t)))
    idle("head","rotation",lambda t:(-1.3+1.7*sin(t+.9),2.6*sin(t-.7),1.5*sin(t+.72)))
    walk("root","position",ground,16)
    walk("body","rotation",lambda t:(6+1.5*sin(2*t),4.8*sin(t),2.5*cos(t)))
    walk("head","rotation",lambda t:(-3+1.3*sin(2*t+.8),-3.5*sin(t),-1.8*cos(t-.4)))
    fly("root","position",lambda t:(.29*sin(t),3.12-.77*cos(t),.22*sin(t+.55)))
    fly("root","rotation",lambda t:(0,3.6*sin(t+.48),1.4*cos(t)))
    fly("body","rotation",lambda t:(-7+2.2*sin(t+.28),1.8*sin(t),1.3*cos(t-.2)))
    fly("head","rotation",lambda t:(3.8+2.2*cos(t+.62),-2.3*sin(t+.32),-2*cos(t-.38)))

    for tag,s in [("right",1),("left",-1)]:
        phase=0 if s==1 else m.pi
        idle("arm_"+tag,"rotation",lambda t:(1.8*sin(t+phase),0,s*(1+.96*sin(t-.28))))
        walk("arm_"+tag,"rotation",lambda t:(-s*19*cos(t-.12)-3,s*2*sin(t),s*(.9+1.7*sin(t+phase))))
        fly("arm_"+tag,"rotation",lambda t:(-11+5*sin(t+phase),s*(4+2*cos(t)),s*(13+4.7*cos(t+phase))))
        idle("elbow_"+tag,"rotation",lambda t:(-2.2+2*cos(t+phase),0,.9*s*sin(t)))
        walk("elbow_"+tag,"rotation",lambda t:(-3-9*max(0,s*sin(t+.4)),0,s*1.6*sin(t-.12)))
        fly("elbow_"+tag,"rotation",lambda t:(-16+5*cos(t+phase+.5),s*6,s*4*sin(t+phase)))
        fly("hand_"+tag,"rotation",lambda t:(5+5*sin(t+phase),s*3,s*6*cos(t+.5)))
        idle("leg_"+tag,"rotation",lambda t:(0,0,s*.55*sin(t)))
        for i,joint in enumerate(("leg","shin","shoe")):
            walk(joint+"_"+tag,"rotation",lambda t:stride(t,s)[i],16)
        fly("leg_"+tag,"rotation",lambda t:((-13 if s==1 else 9)+4.4*sin(t+phase),s*4,s*(3+2.4*cos(t+phase))))
        fly("shin_"+tag,"rotation",lambda t:(-8.8+4.2*sin(t+phase-.45),0,0))
        fly("shoe_"+tag,"rotation",lambda t:(-21+4.2*cos(t+phase+.4),s*2,s*1.5*sin(t)))
        idle("ear_"+tag,"rotation",lambda t:(2*sin(t+phase),s*1.5*cos(t),s*(2.8*cos(t+phase)+3*sin(2*t-.5)**6)))
        walk("ear_"+tag,"rotation",lambda t:(2.3*sin(2*t+phase-.7),s*sin(t),s*3*cos(2*t+phase)))
        fly("ear_"+tag,"rotation",lambda t:(-5+3*sin(t+phase),s*2*sin(t),s*(3+3*cos(t+phase))))
        for j in range(1,6):
            n=f"braid_{tag}_{j}"
            idle(n,"rotation",lambda t:(1.45*sin(t+phase-.38*j),s*.9*sin(t-.44*j),s*1.3*cos(t+phase-.37*j)))
            walk(n,"rotation",lambda t:(4.2*sin(t+phase-.43*j)+1.3*cos(2*t-.25*j),s*1.86*sin(t-.3*j),s*3*sin(t+phase-.35*j)))
            fly(n,"rotation",lambda t:(-3.6+4*sin(t+phase-.51*j),s*2.8*cos(t+phase-.35*j),s*(4.2+4.4*sin(t+phase-.44*j))))
        for i in range(3):
            n=f"ember_{tag}_{i}"
            for clip_t,amp in [(idle,.18),(walk,.29),(fly,.6)]:
                clip_t(n,"position",lambda t:(amp*.64*sin(t+phase+i),amp*cos(t-i*1.7),amp*.66*sin(t+i)))
                clip_t(n,"scale",lambda t:((1+.27*sin(2*t+phase+i*2.0)),)*3)

    for i in range(16):
        sub=i*m.tau/16
        for clip_t,amp,flare,rate in [(idle,1.12,0,1),(walk,4.0,2.4,1),(fly,3.7,8.9,1)]:
            # Tilt around the tangent of the sector so it fans away from the legs.
            def cloth(t):
                flutter=flare + amp*sin(t*rate+sub-.22) + amp*.33*cos(t*2-sub)
                return (flutter*cos(sub),.43*amp*sin(t-sub),-flutter*sin(sub))
            clip_t(f"panel_{i:02}","rotation",cloth)
    idle("skirt","rotation",lambda t:(.55*sin(t),.68*cos(t),.38*sin(t-.42)))
    walk("skirt","rotation",lambda t:(2+2*cos(2*t),4*sin(t-.42),2.65*cos(t-.68)))
    fly("skirt","rotation",lambda t:(-4+2.8*sin(t),4*sin(t-.7),2.9*cos(t-.55)))

    for name,phase in [("high",.22),("low",1.85)]:
        for i in range(8):
            n=f"tail_{name}_{i}"
            for clip_t,amp in [(idle,2.8),(walk,4.7),(fly,5.9)]:
                clip_t(n,"rotation",lambda t:(amp*.53*sin(t+phase-i*.45),amp*sin(t+phase-i*.51),
                                              amp*.62*cos(t+phase-i*.48)))
    for tag,p in [("right",0),("left",m.pi)]:
        for clip_t,amp in [(idle,.70),(walk,1.04),(fly,2.45)]:
            clip_t("wisp_"+tag,"position",lambda t:(amp*.6*cos(t+p),amp*sin(t+p+.52),amp*.85*sin(t+p)))
            clip_t("wisp_"+tag,"rotation",lambda t:(3.5*sin(t+p),6*cos(t+p),amp*4*sin(t+p-.36)))
            clip_t("flame_"+tag,"scale",lambda t:(1+.08*sin(t*2+p),1+.12*cos(t*2+p+.42),1+.08*sin(t*2+p)))
            clip_t("skull_"+tag,"rotation",lambda t:(4*cos(t+p),5*sin(t+p-.42),3*sin(t+p)))
    return tracks


def pack():
    height = [0]*SIZE
    rectangles={}
    for name, image in sorted(TILES,key=lambda x:(-x[1].height,-x[1].width,x[0])):
        w,h=image.size
        y,x=min((max(height[x:x+w+2]),x) for x in range(SIZE-w-1))
        if y+h+2>SIZE:
            raise ValueError(f"Atlas overflow at {name}")
        ATLAS.paste(image,(x+1,y+1))
        # Duplicate the one-pixel border for sampling along UV seams.
        ATLAS.paste(image.crop((0,0,1,h)),(x,y+1))
        ATLAS.paste(image.crop((w-1,0,w,h)),(x+w+1,y+1))
        ATLAS.paste(image.crop((0,0,w,1)),(x+1,y))
        ATLAS.paste(image.crop((0,h-1,w,h)),(x+1,y+h+1))
        for xx,yy in [(0,0),(w+1,0),(0,h+1),(w+1,h+1)]:
            ATLAS.putpixel((x+xx,y+yy),image.getpixel((min(w-1,xx),min(h-1,yy))))
        height[x:x+w+2]=[y+h+2]*(w+2)
        rectangles[name]=[x+1,y+1,x+w+1,y+h+1]
    return rectangles


def build():
    character()
    tracks=author_animations()
    uv=pack()
    for cube_data in ELEMENTS:
        cube_data["faces"]={f:dict(uv=uv[t] if t else [0,0,0,0],texture=0 if t else None)
                            for f,t in cube_data["faces"].items()}
    stream=io.BytesIO()
    ATLAS.save(stream,format="PNG",optimize=True)
    png=stream.getvalue()
    tex=dict(name=f"{ID}.png",path="",id="0",group="",width=SIZE,height=SIZE,uv_width=SIZE,uv_height=SIZE,
             particle=False,render_mode="default",saved=False,mode="bitmap",visible=True,internal=True,uuid=uid("texture"),
             source="data:image/png;base64,"+base64.b64encode(png).decode("ascii"))
    project=dict(meta=dict(format_version="4.10",model_format="bedrock",box_uv=False),name=ID,model_identifier=ID,
                 visible_box=[4,4,1.2],resolution=dict(width=SIZE,height=SIZE),elements=ELEMENTS,
                 outliner=[BONES["root"]],textures=[tex],animations=tracks)
    geo=geometry(project,ID)
    desc=geo["minecraft:geometry"][0]["description"]
    desc.update(visible_bounds_width=4,visible_bounds_height=4,visible_bounds_offset=[0,1.2,0])
    return project,geo,animations(project,ID),png


def validate(project,geo,anim,png):
    seen=set()
    cube_ids={e["uuid"] for e in project["elements"]}
    assert len(cube_ids)==len(project["elements"])
    for node in BONES.values():
        for child in node["children"]:
            if isinstance(child,str):
                assert child in cube_ids and child not in seen
                seen.add(child)
    assert seen==cube_ids
    for e in project["elements"]:
        assert all(a<b for a,b in zip(e["from"],e["to"])), e["name"]
        for face in e["faces"].values():
            if face["texture"]==0:
                x,y,r,b=face["uv"]
                assert 0<=x<r<=SIZE and 0<=y<b<=SIZE
                assert ATLAS.crop((x,y,r,b)).getbbox()
    runtime_bones={b["name"] for b in geo["minecraft:geometry"][0]["bones"]}
    assert runtime_bones==set(BONES)
    assert [a["name"] for a in project["animations"]]==["idle","walk","float"]
    for clip in project["animations"]:
        a=anim["animations"][f'animation.{ID}.{clip["name"]}']
        assert a["loop"] and a["animation_length"]==clip["length"]
        assert set(a["bones"])<=runtime_bones
        for bone_id, animator in clip["animators"].items():
            assert bone_id==BONES[animator["name"]]["uuid"]
        for channels in a["bones"].values():
            for frames in channels.values():
                t=list(map(float,frames))
                assert len(t)==len(set(t)) and sorted(t)==t and t[0]==0 and t[-1]==clip["length"]
                assert list(frames.values())[0]==list(frames.values())[-1]
    assert Image.open(io.BytesIO(png)).size==(SIZE,SIZE)


def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--check",action="store_true",help="Check that the outputs match the authoring script")
    args=ap.parse_args()
    project,geo,anim,png=build()
    validate(project,geo,anim,png)

    def payload(value,indent=None):
        return (json.dumps(value,ensure_ascii=False,indent=indent,separators=None if indent else (",",":"))+"\n").encode("utf-8")

    outputs={
        ROOT/f"bbmodel/{ID}.bbmodel":payload(project),
        ASSETS/f"geo/entity/{ID}.geo.json":payload(geo,2),
        ASSETS/f"animations/entity/{ID}.animation.json":payload(anim,2),
        ASSETS/f"textures/entity/{ID}.png":png,
    }
    for path,content in outputs.items():
        if args.check:
            if path.read_bytes()!=content:
                raise SystemExit(f"Out of date: {path.relative_to(ROOT)}")
        else:
            path.write_bytes(content)
        print(path.relative_to(ROOT))
    print(f'{len(ELEMENTS)} cubes, {len(BONES)} bones, 3 seamless loops')


if __name__=="__main__":
    main()
