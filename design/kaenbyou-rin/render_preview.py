"""Render the authored model and its looping clips without a Minecraft client."""

import argparse
import base64
import io
import json
import os
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parents[1]/"bbmodel/kaenbyou_rin.bbmodel"

# Indices of each textured quad, in top-left, top-right, bottom-right, bottom-left order.
QUADS = {"north":(3,2,1,0), "south":(6,7,4,5), "east":(2,6,5,1),
         "west":(7,3,0,4), "up":(7,6,2,3), "down":(0,1,5,4)}
NORMALS = dict(zip(QUADS, [(0,0,-1),(0,0,1),(1,0,0),(-1,0,0),(0,1,0),(0,-1,0)]))


def rotation(r):
    x,y,z=np.radians(r)
    cx,cy,cz=np.cos((x,y,z))
    sx,sy,sz=np.sin((x,y,z))
    return np.array([[cz*cy,cz*sy*sx-sz*cx,cz*sy*cx+sz*sx],
                     [sz*cy,sz*sy*sx+cz*cx,sz*sy*cx-cz*sx],
                     [-sy,cy*sx,cy*cx]])


def track_value(frames,time,default):
    if not frames:
        return default
    idx=next((i for i, (t,_) in enumerate(frames) if t>time),len(frames))
    if idx==0 or idx==len(frames):
        return frames[min(idx,len(frames)-1)][1]
    t0,p=frames[idx-1]
    t1,q=frames[idx]
    a=frames[idx-2][1] if idx>=2 else p
    b=frames[idx+1][1] if idx+1<len(frames) else q
    t=(time-t0)/(t1-t0)
    return .5*((2*p)+(-a+q)*t+(2*a-5*p+4*q-b)*t*t+(-a+3*p-3*q+b)*t*t*t)


class Character:
    def __init__(self,source):
        model=json.loads(source.read_text(encoding="utf-8"))
        texture=model["textures"][0]["source"].split(",",1)[1]
        self.atlas=np.array(Image.open(io.BytesIO(base64.b64decode(texture))).convert("RGBA"))
        el={}
        for e in model["elements"]:
            x0,y0,z0=e["from"]
            x1,y1,z1=e["to"]
            pivot=np.array(e["origin"])
            corners=np.array([(x0,y0,z0),(x1,y0,z0),(x1,y1,z0),(x0,y1,z0),
                              (x0,y0,z1),(x1,y0,z1),(x1,y1,z1),(x0,y1,z1)])
            rot=rotation(e["rotation"])
            el[e["uuid"]]=((corners-pivot)@rot.T+pivot, rot, e)
        self.cubes=el
        self.outliner=model["outliner"]
        self.clips={}
        for a in model["animations"]:
            tracks={}
            for key, value in a["animators"].items():
                channels={}
                for k in value["keyframes"]:
                    coords=k["data_points"][0]
                    channels.setdefault(k["channel"],[]).append((k["time"],np.array([float(coords[c]) for c in "xyz"])))
                tracks[key]=channels
            self.clips[a["name"]]=(a["length"],tracks)

    def posed(self,clip=None,t=0):
        tracks=self.clips[clip][1] if clip else {}

        def walk(b,mx,offset,lit):
            channels=tracks.get(b["uuid"],{})
            pivot=np.array(b["origin"])
            r=track_value(channels.get("rotation"),t,np.zeros(3)) + b["rotation"]
            sc=track_value(channels.get("scale"),t,np.ones(3))
            pos=track_value(channels.get("position"),t,np.zeros(3))
            mod=rotation(r)*sc
            ofs=mx@(pivot+pos-mod@pivot)+offset
            mx=mx@mod
            lit=lit or b["name"]=="spirits"
            for child in b["children"]:
                if isinstance(child,str):
                    vertices,rot,data=self.cubes[child]
                    yield (vertices@mx.T+ofs,mx@rot,data,lit,b["name"])
                else:
                    yield from walk(child,mx,ofs,lit)
        for b in self.outliner:
            yield from walk(b,np.eye(3),np.zeros(3),False)

    def draw(self, width, height, scale, yaw=0, pitch=5, center=18, clip=None, time=0, spirits=True):
        rgba=np.zeros((height,width,4),dtype=np.uint8)
        zbuffer=np.full((height,width),np.inf,dtype=np.float32)
        turn=rotation((pitch,yaw,0))
        light=np.array([-.35,.64,-.68])
        for verts,nmx,cube,lit,bone in self.posed(clip,time):
            if lit and not spirits:
                continue
            projected=verts@turn.T
            projected[:,0]=projected[:,0]*scale+width/2
            projected[:,1]=height/2-projected[:,1]*scale+center*scale
            for face in QUADS:
                uv=cube["faces"][face]
                if uv["texture"] is None:
                    continue
                normal=turn@nmx@NORMALS[face]
                normal/=np.linalg.norm(normal)
                if normal[2]>=-1e-7:
                    continue
                p,q,_,s=projected[list(QUADS[face])]
                du=q-p
                dv=s-p
                corners=np.array([p,q,q+dv,s])
                x0,y0=np.maximum(0,np.floor(corners.min(axis=0)[:2])).astype(int)
                x1,y1=np.minimum((width,height),np.ceil(corners.max(axis=0)[:2])).astype(int)
                det=du[0]*dv[1]-du[1]*dv[0]
                if x1<=x0 or y1<=y0 or abs(det)<1e-7:
                    continue
                yy,xx=np.ogrid[y0:y1,x0:x1]
                x,y=xx+.5-p[0],yy+.5-p[1]
                u=(x*dv[1]-y*dv[0])/det
                v=(y*du[0]-x*du[1])/det
                depth=p[2]+u*du[2]+v*dv[2]
                z=zbuffer[y0:y1,x0:x1]
                inside=(u>=0)&(u<1)&(v>=0)&(v<1)&(depth<z)
                if not np.any(inside):
                    continue
                ys,xs=np.nonzero(inside)
                tu,tv=u[ys,xs],v[ys,xs]
                u0,v0,u1,v1=uv["uv"]
                sampled=self.atlas[(v0+tv*(v1-v0)).astype(int),(u0+tu*(u1-u0)).astype(int)].copy()
                opaque=sampled[:,3]>=128
                ys,xs,sampled=ys[opaque],xs[opaque],sampled[opaque]
                if not lit:
                    shade=.83+.19*max(0,float(normal@light))+.15*min(0,float(normal@light))
                    sampled[:,:3]=np.minimum(255,np.rint(sampled[:,:3]*shade)).astype(np.uint8)
                rgba[ys+y0,xs+x0]=sampled
                z[ys,xs]=depth[ys,xs]
        return Image.fromarray(rgba)


def font(size,bold=False,serif=False):
    windir=Path(os.environ.get("WINDIR","C:/Windows"))/"Fonts"
    filename=("georgiab.ttf" if bold else "georgia.ttf") if serif else ("msyhbd.ttc" if bold else "msyh.ttc")
    try:
        return ImageFont.truetype(str(windir/filename),size)
    except OSError:
        try:
            return ImageFont.truetype("DejaVuSans.ttf",size)
        except OSError:
            return ImageFont.load_default(size=size)


def glow(size,base,accent,cx,cy,spread):
    w,h=size
    y,x=np.ogrid[:h,:w]
    a=np.exp(-((x-cx)**2+(y-cy)**2)/spread**2)[:,:,None]
    pixels=np.array(base)+(np.array(accent)-np.array(base))*a
    return Image.fromarray(np.rint(pixels).astype(np.uint8)).convert("RGBA")


def shadow(im,x,y,wide=100):
    w,h=im.size
    yy,xx=np.ogrid[:h,:w]
    a=(40*np.exp(-((xx-x)/wide)**2-((yy-y)/8)**2)).astype(np.uint8)
    drop=Image.new("RGBA",im.size,(13,11,20,0))
    drop.putalpha(Image.fromarray(a))
    im.alpha_composite(drop)


def poster(model,folder):
    W,H=1460,900
    out=Image.new("RGBA",(W,H),"#eae1d6")
    left=glow((812,H),(29,24,33),(75,49,54),395,497,405)
    d=ImageDraw.Draw(left)
    d.text((45,40),"火焰猫燐",font=font(53,True),fill="#fff2df")
    d.text((48,110),"R I N   K A E N B Y O U",font=font(16,serif=True),fill="#f0af9c")
    d.text((771,55),"東方地霊殿",font=font(19),anchor="ra",fill="#e8c2b6")
    d.line((46,150,768,150),fill="#916c70",width=1)
    for r in (273,290):
        d.ellipse((406-r,486-r,406+r,486+r),outline="#664955",width=1)
    shadow(left,391,798,144)
    left.alpha_composite(model.draw(812,675,16.5,yaw=12,pitch=3,center=18.3,clip="idle",time=.45),(0,153))
    d.text((47,855),"01   /   猫车的怨灵",font=font(16),fill="#f1c5b4")
    d.text((765,855),"B L O C K B E N C H   /   B E D R O C K",font=font(12,serif=True),anchor="ra",fill="#e3ad9c")
    out.alpha_composite(left)
    d=ImageDraw.Draw(out)
    d.text((852,45),"形体与服装",font=font(28,True),fill="#392a34")
    d.text((1418,52),"02  /  03",font=font(16,True),anchor="ra",fill="#796469")
    d.line((853,98,1417,98),fill="#bfaeaa",width=1)
    for x,yaw,label in [(830,-33,"侧前方"),(1135,173,"背面")]:
        shadow(out,x+144,449,74)
        out.alpha_composite(model.draw(300,353,8.75,yaw=yaw,pitch=6,center=18.3,spirits=False),(x,110))
        d.text((x+148,483),label,font=font(17),anchor="ma",fill="#675359")
    d.line((853,525,1417,525),fill="#bfaeaa",width=1)
    d.text((852,545),"三段循环动作",font=font(27,True),fill="#392a34")
    d.text((1418,554),"04  /  MOTION",font=font(14,True),anchor="ra",fill="#796469")
    motion=glow((565,238),(43,34,46),(74,57,69),273,134,204)
    md=ImageDraw.Draw(motion)
    for i,(label,time) in enumerate([("idle",.48),("walk",.04),("float",1.05)]):
        x=i*187
        shadow(motion,x+93,192,46)
        motion.alpha_composite(model.draw(187,204,4.68,yaw=16,pitch=4,center=19.0,clip=label,time=time,spirits=i==2),(x,0))
        md.text((x+93,219),label.upper(),font=font(13,serif=True),anchor="mm",fill="#f4dace")
        if i<2:
            md.line((x+187,13,x+187,225),fill="#77646d")
    out.alpha_composite(motion,(853,597))
    d.text((852,863),"KAENBYOU RIN",font=font(13,True),fill="#796469")
    d.text((1418,863),"256 × 256   /   EMBEDDED ATLAS",font=font(12),anchor="ra",fill="#796469")
    out.convert("RGB").save(folder/"model-sheet.png",optimize=True)


def motion_preview(model,folder):
    panels=[("idle","待机"),("walk","步行"),("float","悬浮")]
    frames=[]
    w,h=288,347
    bg=glow((w*len(panels),h),(32,25,36),(64,48,61),w*1.5,173,370)
    d=ImageDraw.Draw(bg)
    for i,(clip,cn) in enumerate(panels):
        x=i*w
        if i:
            d.line((x,20,x,h-22),fill="#69535d")
        shadow(bg,x+w/2,292,57)
        d.text((x+w/2,318),f"{cn}   /   {clip.upper()}",font=font(15),anchor="mm",fill="#f0d7cf")
    frame_count=56
    for i in range(frame_count):
        frame=bg.copy()
        for j,(clip,_) in enumerate(panels):
            # Synchronize all three loops over the preview's 2.8 seconds.
            clip_t=i*model.clips[clip][0]/frame_count
            face=10 if clip=="idle" else 30 if clip=="walk" else 16
            frame.alpha_composite(model.draw(w,305,6.30,yaw=face,pitch=5,center=20.6,clip=clip,time=clip_t),(j*w,2))
        frames.append(frame.convert("P",palette=Image.Palette.ADAPTIVE,colors=160))
    frames[0].save(folder/"animations.gif",save_all=True,append_images=frames[1:],duration=50,loop=0,optimize=True,disposal=2)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output",type=Path,default=HERE)
    parser.add_argument("--motion",action="store_true")
    args=parser.parse_args()
    args.output.mkdir(parents=True,exist_ok=True)
    model=Character(PROJECT)
    poster(model,args.output)
    if args.motion:
        motion_preview(model,args.output)


if __name__=="__main__":
    main()
