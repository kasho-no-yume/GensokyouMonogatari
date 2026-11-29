"""Build the five standalone Blockbench studies and their true-scale lineup."""
import base64
import json
from math import sin, cos, pi, sqrt, dist
from pathlib import Path
from uuid import uuid5, NAMESPACE_URL

OUT = Path(__file__).resolve().parent
SRC = OUT.parents[1] / 'src/main/resources'
ID = 'chinkon_hanshou_circle'
names = ['压魂书案', '守夜行龛', '返照铜镜', '四方魂辇', '周天星仪']
materials = ['ritual_stone_0', 'sacred_wood', 'ritual_fitting_copper', 'porcelain_clay',
             'ritual_fitting_seat_5', 'ritual_fitting_jewel_2', 'ritual_fitting_seat_2']
STONE, WOOD, GOLD, PAGE, WINE, ICE, INDIGO = range(7)


def uid(key):
    return str(uuid5(NAMESPACE_URL, 'gensokyou:chinkon/' + str(key)))


textures = [dict(name=m+'.png', uuid=uid(m), id=str(i), mode='bitmap', saved=True,
                 source='data:image/png;base64,' + base64.b64encode((SRC/'assets/gensokyou/textures/block'/(m+'.png')).read_bytes()).decode())
            for i,m in enumerate(materials)]


def group(name):
    groups.append(dict(name=name, uuid=uid((tier,name)), origin=[offset,0,0], children=[]))


def mesh(name, points, faces, mat):
    key = uid((tier,len(groups[-1]['children']),groups[-1]['name']))
    groups[-1]['children'].append(key)
    parts.append(dict(name=name, uuid=key, type='mesh', origin=[offset,0,0],
                      vertices={str(i):[round(q,4) for q in p] for i,p in enumerate(points)},
                      faces={str(i):dict(vertices=list(map(str,f)), texture=mat,
                          uv={str(k):v for k,v in zip(f,[[0,0],[8,0],[8,8],[0,8]])}) for i,f in enumerate(faces)}))


def box(name,x,y,z,w,h,d,m):
    p=[(x+i*w/2,y+j*h/2,z+k*d/2) for k in (-1,1) for j in (-1,1) for i in (-1,1)]
    mesh(name,p,[(0,2,3,1),(4,5,7,6),(0,4,6,2),(1,3,7,5),(2,6,7,3),(0,1,5,4)],m)


def ring(name,c,r,t,m,tilt=0,yaw=0,n=24,aspect=1):
    # A hollow, square-section hoop in a freely inclined plane.
    p=[]; faces=[]
    for i in range(n):
        a=2*pi*i/n
        for dr,b in [(t/2,-t/2),(-t/2,-t/2),(-t/2,t/2),(t/2,t/2)]:
            u,v=(r+dr)*cos(a),(r+dr)*sin(a)*aspect
            y,z=v*cos(tilt)-b*sin(tilt),v*sin(tilt)+b*cos(tilt)
            p.append((c[0]+u*cos(yaw)+z*sin(yaw),c[1]+y,c[2]-u*sin(yaw)+z*cos(yaw)))
        for j in range(4):
            k=((i+1)%n)*4; l=(j+1)%4
            faces.append((i*4+j,i*4+l,k+l,k+j))
    mesh(name,p,faces,m)


def flame(x,y,z,s):
    box('灯盏',x,y,z,4*s,s,4*s,GOLD)
    p=[(x,y+.4*s,z)]+[(x+cos(a)*1.55*s,y+2.2*s,z+sin(a)*1.55*s) for a in [0,pi/2,pi,3*pi/2]]+[(x+.6*s,y+6*s,z)]
    mesh('偏锋冷焰',p,[(0,i,1+i%4) for i in range(1,5)]+[(5,1+i%4,i) for i in range(1,5)],ICE)


def book(y,s,opened):
    group('魂籍 · '+('展卷' if opened else '封印'))
    if opened:
        for side in [-1,1]:
            x=side*3.5*s
            box('绛皮书衣',x,y,0,7.2*s,s,10*s,WINE)
            box('书页',x,y+.8*s,0,6.6*s,s,9.4*s,PAGE)
            for i in range(3):
                box('墨栏',x,y+1.36*s,(i-1)*2*s,(4.5-i*.6)*s,.12*s,.36*s,INDIGO)
        box('书脊',0,y+.8*s,0,s,1.6*s,10*s,GOLD)
    else:
        for dy,m,w in [(0,WINE,9),(.9,PAGE,8.5),(1.8,WINE,9)]:
            box('封存册',0,y+dy*s,0,w*s,s,12*s,m)
        box('题签',-2*s,y+2.36*s,-s,1.4*s,.16*s,6*s,PAGE)
        box('横封',0,y+2.4*s,2*s,9.3*s,.24*s,1.1*s,GOLD)


def tether(a,b,count,sag):
    # Alternating oval links follow a sagging curve rather than a rigid rod.
    for i in range(count):
        t=(i+.5)/count
        c=[a[j]+(b[j]-a[j])*t for j in range(3)]
        c[1]-=4*sag*t*(1-t)
        from math import atan2
        dx,dy,dz=b[0]-a[0],b[1]-a[1]-4*sag*(1-2*t),b[2]-a[2]
        angle=atan2(dy,sqrt(dx*dx+dz*dz)); az=atan2(-dz,dx)
        # local major axis along chain tangent, narrow axis twists each link
        start=len(parts); ring('交错锁环',(0,0,0),sqrt(dx*dx+dy*dy+dz*dz)/count*.64,.38,GOLD,yaw=0,n=8,aspect=.57)
        for k,(u,v,w) in parts[start]['vertices'].items():
            roll=(i%2)*1.15; v,w=v*cos(roll)-w*sin(roll),v*sin(roll)+w*cos(roll)
            x,y=u*cos(angle)-v*sin(angle),u*sin(angle)+v*cos(angle)
            parts[start]['vertices'][k]=[round(c[0]+x*cos(az)+w*sin(az),4),round(c[1]+y,4),round(c[2]-x*sin(az)+w*cos(az),4)]


def build(t):
    group('器座 · '+names[t-1])
    if t==1:
        for x in [-7,7]: box('榻足',x,2,0,2.5,4,13,WOOD)
        box('低案',0,4.7,0,22,1.6,15,WOOD); flame(8,6,0,.67)
        book(6,1,False); tether((-8,5,4),(6,8,2),8,-1)
    elif t==2:
        for x in [-11,11]:
            box('抬杠',x,1.5,0,3,3,24,WOOD); box('龛柱',x,16,-3,2.5,26,3,WINE)
        box('供台',0,6,0,25,5,16,INDIGO)
        box('悬楣',0,28,-3,28,2.5,8,WOOD)
        for x in [-12,12]:
            box('翘角',x,30,-3,5,2,9,GOLD); flame(x,10,1,.8)
        book(10,1.25,False); tether((-11,24,-3),(0,14,0),8,2); tether((11,24,-3),(0,14,0),8,2)
    elif t==3:
        box('镜台',0,2,0,30,4,19,STONE); box('镜柄',0,11,-3,6,16,5,GOLD)
        ring('外镜郭',(0,29,-4),16,2.4,GOLD); ring('靛青内郭',(0,29,-4),13.8,1,INDIGO)
        for i in range(8):
            a=i*pi/4; box('镜背辟邪钉',16*cos(a),29+16*sin(a),-2.5,1.8,1.8,1,ICE)
        for x in [-12,12]: flame(x,5,5,1)
        tether((-14,36,-4),(-6,23,0),9,1.5); tether((14,36,-4),(6,23,0),9,1.5); book(22,1.1,True)
    elif t==4:
        for x in [-15,15]: box('辇杠',x,2,0,3,4,46,WOOD)
        box('舆座',0,6,0,37,5,29,INDIGO); box('金沿',0,9,0,39,1,31,GOLD)
        for x in [-16,16]:
            for z in [-12,12]:
                box('朱柱',x,23,z,2.5,28,2.5,WINE); flame(x,37,z,.8)
        for y,w,d,m in [(38,42,35,INDIGO),(40,36,29,GOLD),(42,32,26,INDIGO),(44,23,18,WINE),(46,14,10,GOLD)]:
            box('重檐宝盖',0,y,0,w,2,d,m)
        for x in [-14,14]:
            for z in [-15,15]: box('分幅垂幔',x,33,z,5,10,.8,WINE); box('幔脚金边',x,28,z,5,1,1,GOLD)
        for x in [-16,16]: tether((x,36,0),(x*.38,22,0),10,1.7)
        book(21,1.5,True)
    else:
        ring('地平盘',(0,2,0),24,3,INDIGO,pi/2,n=32)
        for i in range(4):
            a=i*pi/2; x,z=24*cos(a),24*sin(a)
            box('方位镇石',x,4,z,7,8,7,STONE); flame(x,8.5,z,1.25)
            tether((x,8,z),(x*.3,30,z*.3),13,3)
        for r,tilt,yaw,m in [(29,.13,0,GOLD),(25,.78,1.0,INDIGO),(21,1.26,-.5,GOLD)]:
            ring('浑天轨',(0,35,0),r,1.7,m,tilt,yaw,n=32)
        for i in range(12):
            a=i*pi/6; x,y,z=29*cos(a),35+29*sin(a)*cos(.13),29*sin(a)*sin(.13)
            box('十二辰刻',x,y,z,2.8,2.8,3,ICE if i%3==0 else WINE)
        ring('星冠',(0,65,0),4,1,GOLD,n=8); flame(0,63,0,.85)
        book(30,1.7,True)


def save(filename,title,e,g):
    m=dict(meta=dict(format_version='4.10',model_format='free',box_uv=False),name=title,
           resolution=dict(width=16,height=16),textures=textures,elements=e,outliner=g)
    (OUT/filename).write_text(json.dumps(m,ensure_ascii=False,separators=(',',':')),encoding='utf8')


if __name__=='__main__':
    tiers=json.loads((SRC/'data/gensokyou/rituals'/(ID+'.json')).read_text(encoding='utf8'))['tiers']
    assert tiers==[1,2,3,4,5]
    all_parts=[]; roots=[]
    for tier,pos in zip(tiers,[-96,-60,-15,41,105]):
        offset=0; parts=[]; groups=[]; build(tier)
        title=f'T{tier} · {names[tier-1]}'
        save(f'tier_{tier}.bbmodel',title,parts,groups)
        for p in parts: p['origin'][0]=pos
        for g in groups: g['origin'][0]=pos
        roots.append(dict(name=title,uuid=uid(title),origin=[pos,0,0],children=groups,isOpen=False))
        all_parts.extend(parts)
    save('lineup.bbmodel','镇魂返照之仪 · 五阶同尺',all_parts,roots)
