"""Build reachable forest landmark pieces. All positions are relative to the site floor.

Run: python design/magic-forest/generate.py. Layer order is intentional: furniture,
windows and thresholds cut the timber frame; the trial liner seals natural hollows.
"""
from collections import defaultdict
import gzip
import io
import json
import math
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT))
from tools.struct_compile import put, _build_nbt, _parse_state, nbtlib
from tools.export_human_village_common import VillageBuilder, encode_glc3, render_isometric_sheet

DATA = ROOT / 'src/main/resources/data/gensokyou'
LM = 'gensokyou:landmark_'
AIR = 'minecraft:air'
WOOD, STONE, ROOF = LM+'wood', LM+'brick', LM+'tile'
SLAB, DESK, RAIL = LM+'tile_slab', LM+'wood_slab', LM+'wood_fence'
PANE, LIGHT, LAMP = LM+'shoji', LM+'lantern', LM+'lamp'
SHELF, FABRIC = LM+'bookshelf', LM+'curtain'
OAK, WALNUT, BARK, BONE = 0xb38256, 0x634634, 0x644a40, 0xf1d9b2
CREAM, SLATE, BLUE, MOSS = 0xefdcb8, 0x486368, 0x7396ae, 0x667c48
GOLD, GLOW, ROCK = 0xc5955c, 0xffcf78, 0x8a847b
DIRS = ['north', 'east', 'south', 'west']


class Blueprint:
    def __init__(self):
        self.cells, self.colors = {}, {}

    def at(self,x,y,z,state,color=None):
        pos = x,y,z
        self.cells.pop(pos,None)  # explicit later layer replaces earlier construction
        put(self.cells,x,y,z,state)
        if color is None: self.colors.pop(pos,None)
        else: self.colors[pos] = color

    def box(self,x0,y0,z0,x1,y1,z1,state,color=None):
        for x in range(x0,x1+1):
            for z in range(z0,z1+1):
                for y in range(y0,y1+1): self.at(x,y,z,state,color)

    def door(self,x,y,z,facing):
        for i,h in enumerate(('lower','upper')):
            self.at(x,y+i,z,LM+f'wood_door[facing={facing},half={h}]',WALNUT)


def gable(b,x0,z0,x1,z1,eave,wall,tile):
    """Ridge runs east-west; stepped rafters visible from both gable ends."""
    mid=(z0+z1)//2
    b.box(x0,-1,z0,x1,0,z1,STONE,ROCK)
    b.box(x0,0,z0,x1,0,z1,WOOD,OAK)
    for z in range(z0-1,z1+2):
        h=eave+min(z-z0+1,z1+1-z)
        for x in range(x0-1,x1+2):
            if x0<=x<=x1 and z0<=z<=z1:
                external=x in (x0,x1) or z in (z0,z1)
                for y in range(1,h):
                    beam=y in (1,eave-1) or (x-x0)%5==0 and z in (z0,z1) or (z-z0)%5==0 and x in (x0,x1)
                    b.at(x,y,z,(WOOD if beam else STONE) if external else AIR,(WALNUT if beam else wall) if external else None)
            roof=ROOF if z==mid else LM+'tile_stairs[facing='+('south' if z<mid else 'north')+']'
            b.at(x,h,z,roof,tile)
    for x in range(x0+2,x1-1,5):
        for z in (z0,z1):
            b.box(x,2,z,x+1,3,z,PANE,CREAM)
    for x in (x0,x1): b.box(x,eave,mid-1,x,eave+2,mid+1,PANE,CREAM)


def stairs(b,x,y,z,count,width=2):
    for n in range(count):
        b.box(x+n,y+n,z,x+n,y+n+3,z+width-1,AIR)
        b.box(x+n,y+n,z,x+n,y+n,z+width-1,LM+'wood_stairs[facing=east]',OAK)


def scope_mount(b):
    # A small brass pivot cradled by two darkwood cheeks. The interactive lens is
    # approached from the west, with clear eye height and a view out the east gable.
    b.at(3,7,0,'gensokyou:forest_telescope')
    for z in (-1,1): b.at(3,7,z,DESK,WALNUT)
    b.at(4,7,0,LM+'wood_stairs[facing=west]',GOLD)


def porch(b,x0,z0,x1,z1,h):
    b.box(x0,0,z0,x1,0,z1,WOOD,OAK)
    b.box(x0,h,z0,x1,h,z1,SLAB,SLATE)
    for x in (x0,x1):
        for z in (z0,z1): b.box(x,1,z,x,h-1,z,WOOD,WALNUT)


def tier_three(b,cx,cy,cz):
    pattern=json.loads((DATA/'rituals/doll_orchestration_circle.json').read_text('utf8'))
    level=next(l for l in pattern['levels'] if l['level']==3)
    for key,x,y,z,*direction in level['adds']:
        s=pattern['palette'][key]
        if s.startswith('#'):
            path=s.split(':')[1]; s=json.loads((DATA/f'tags/block/{path}.json').read_text())['values'][0]
        f=direction[0] if direction else None
        if x==z==0: orbit=[(0,0,f)]
        elif x==0 or z==0:
            orbit=[]
            for n in range(4):
                orbit.append((x,z,DIRS[(DIRS.index(f)+n)%4] if f else None)); x,z=-z,x
        else:
            orbit=[]
            for a in (-1,1):
                for c in (-1,1):
                    d=f
                    if a<0 and d in ('east','west') or c<0 and d in ('north','south'): d=DIRS[(DIRS.index(d)+2)%4]
                    orbit.append((a*x,c*z,d))
        for u,v,d in orbit: b.at(cx+u,cy+y,cz+v,s+(f'[facing={d}]' if d else ''))


def shrub(b,x,z,flower):
    for dx,dz in ((0,0),(1,0),(-1,0),(0,1),(0,-1)):
        b.at(x+dx,1,z+dz,'minecraft:azalea_leaves[persistent=true]')
    b.at(x,2,z,'minecraft:flowering_azalea_leaves[persistent=true]' if flower else 'minecraft:azalea_leaves[persistent=true]')


def alice():
    b=Blueprint(); gable(b,-25,-8,-9,8,8,CREAM,SLATE)
    b.box(-24,5,-7,-10,5,7,WOOD,OAK); stairs(b,-23,1,-6,5)
    # Salon and sewing room share a hearth; partial partition with broad opening.
    for z in (-7,-6,-5,5,6,7): b.box(-17,1,z,-17,4,z,SHELF,WALNUT)
    porch(b,-21,9,-15,12,4); b.door(-18,1,8,'south')
    porch(b,-8,-5,-3,5,5); b.box(-9,1,-1,-9,3,1,AIR)
    for z in (-4,3):
        b.box(-14,2,z,-10,2,z,DESK,OAK)
        for x in (-14,-10): b.at(x,1,z,RAIL,WALNUT)
    for x,col in ((-14,BLUE),(-13,CREAM),(-12,0xd38385)): b.at(x,3,3,FABRIC,col)
    b.box(-24,1,2,-24,3,5,SHELF,WALNUT); b.at(-22,1,3,DESK,BLUE)
    b.box(-15,6,4,-13,6,5,DESK,BLUE); b.at(-12,6,5,LIGHT,GLOW)
    b.at(-6,4,0,LIGHT+'[hanging=true]',GLOW)
    # Curtain rail and fabric outside the array; east side left clear for viewing.
    for x in (-20,-12): b.box(x,1,-13,x,4,-13,RAIL,OAK)
    b.box(-20,5,-13,-12,5,-13,DESK,OAK)
    for x in (-19,-18,-15,-14): b.box(x,3,-13,x,4,-13,FABRIC,CREAM if x<-16 else BLUE)
    # Three dormers break the long roof; red thread and blue shutters pick out the workshop.
    for x in (-22,-15):
        b.box(x,10,5,x+2,12,6,STONE,CREAM); b.box(x+1,10,6,x+1,11,6,PANE,BLUE)
        for dx in range(-1,4): b.box(x+dx,13-min(abs(dx-1),2),4,x+dx,13-min(abs(dx-1),2),7,SLAB,SLATE)
    for x in (-23,-13):
        b.box(x-1,2,8,x-1,3,8,WOOD,BLUE); b.box(x+2,2,8,x+2,3,8,WOOD,BLUE)
        b.box(x-1,1,9,x+2,1,9,DESK,OAK)
    b.box(-24,6,-5,-23,16,-4,STONE,ROCK); b.box(-24,17,-5,-23,17,-4,SLAB,WALNUT)
    # Stone path meets the garden tightly around the array.
    for x in range(4, 21):
        for z in range(-8, 9):
            b.at(x,-1,z,STONE,ROCK)
    # Keep the pattern's two foundation layers at/above the prepared terrain.
    tier_three(b,12,2,0)
    # A projecting glazed sewing bay, with a striped scalloped awning facing the garden.
    gable(b,-25,8,-22,13,4,CREAM,BLUE)
    b.box(-24,1,8,-23,3,8,AIR); b.box(-24,2,13,-23,3,13,PANE,BLUE)
    for x in range(-21,-14):
        b.box(x,5,9,x,5,11,SLAB,0xaabbd2 if x%2 else CREAM)
        b.at(x,4,12,DESK,0xaabbd2 if x%2 else CREAM)
    for x,z in [(-12,12),(-7,10),(-4,-9),(1,11),(21,-9),(22,8)]: shrub(b,x,z,True)
    for x in range(-3,0): b.box(x,0,-1,x,0,1,'minecraft:mossy_stone_bricks')
    b.box(-1,1,-1,-1,1,1,LM+'brick_stairs[facing=east]',ROCK)
    return b


def marisa():
    b=Blueprint(); gable(b,-8,-6,8,6,8,0xc3aa81,0x4d474d)
    porch(b,-4,7,2,10,4); b.door(-1,1,6,'south')
    gable(b,-18,-5,-9,3,4,0x9b8665,MOSS)
    b.box(-9,1,-2,-8,3,0,AIR); b.door(-18,1,-1,'west')
    # Mushroom drying trays and the worn route back past them to the stove.
    for x in range(-16,-10,2):
        for y in (1,3): b.at(x,y,2,WOOD,OAK); b.at(x,y+1,2,'minecraft:potted_red_mushroom')
    b.box(-7,1,2,-5,2,4,STONE,ROCK); b.at(-6,2,3,LAMP,GLOW)
    b.box(-7,3,4,-6,10,5,STONE,ROCK); b.box(-6,11,4,-5,14,5,STONE,ROCK)
    b.box(-5,15,4,-4,16,5,STONE,ROCK); b.box(-5,17,4,-4,17,5,SLAB,WALNUT)
    b.box(-7,6,-5,7,6,5,WOOD,OAK); stairs(b,-5,1,-4,6)
    for x,z,h in [(6,4,4),(5,4,2),(2,5,3),(-3,5,2),(-7,-4,3)]: b.box(x,1,z,x,h,z,SHELF,WALNUT)
    b.box(1,1,0,3,1,1,DESK,OAK); b.at(3,2,1,LIGHT,GLOW)
    scope_mount(b); b.box(8,7,-2,8,9,2,AIR)
    porch(b,9,-3,13,3,5); b.box(9,6,-3,13,6,3,WOOD,OAK)
    for n in range(6): b.box(14+n,5-n,-1,14+n,5-n,1,LM+'wood_stairs[facing=west]',OAK)
    # Cantilevered shop sign and battered five-point brass star on the front gable.
    b.box(3,5,7,3,5,12,WOOD,WALNUT); b.box(3,3,9,3,6,12,WOOD,0x82633c); b.at(3,6,12,LAMP,GOLD)
    for dy,dz in ((0,0),(1,-1),(1,1),(2,0),(3,0)):
        b.at(-8,8+dy,dz,LAMP,GOLD)
    for z,h in [(12,3),(15,2)]:
        b.box(14,1,z,14,h,z,WOOD,0x5e5349); b.at(14,h+1,z,SLAB,0x38332d)
    for x in range(-21,-17): b.box(x,0,-2,x,0,0,LM+'packed_earth')
    # A round copper-capped lantern tower straddles the east gable over the lens.
    for y in range(10,22):
        r=4 if y<15 else max(0,4-(y-15)//2)
        for dx in range(-r,r+1):
            for dz in range(-r,r+1):
                d=math.hypot(dx,dz)
                if r-1<d<=r or r==0:
                    glass=y<15 and dx*dz!=0
                    b.at(6+dx,y,dz,PANE if glass else ROOF,GOLD if glass else (WALNUT if y<15 else 0x52877f))
    b.at(6,22,0,LAMP,GOLD)
    for x,z in [(-16,8),(-10,11),(9,12),(12,-7)]:
        shrub(b,x,z,False)
        b.at(x+2,0,z,'minecraft:podzol'); b.at(x+2,1,z,'minecraft:red_mushroom')
    return b


def stem(b,a,end,r0,r1,state,col,hollow=False):
    """Union of tapered cross sections normal to a limb's axis."""
    dx,dy,dz=(v-u for u,v in zip(a,end)); length2=dx*dx+dy*dy+dz*dz
    r=max(r0,r1)+1
    ranges=[range(math.floor(min(u,v)-r),math.ceil(max(u,v)+r)+1) for u,v in zip(a,end)]
    for x in ranges[0]:
        for z in ranges[2]:
            for y in ranges[1]:
                t=((x-a[0])*dx+(y-a[1])*dy+(z-a[2])*dz)/length2
                if not 0<=t<=1: continue
                rr=r0+(r1-r0)*t
                d2=(x-a[0]-dx*t)**2+(y-a[1]-dy*t)**2+(z-a[2]-dz*t)**2
                if d2<=rr*rr:
                    inner=hollow and d2<(rr-2)**2
                    b.at(x,y,z,AIR if inner else state,None if inner else col)


def canopy(b,cx,cy,cz,rx,ry,rz,col):
    # Overlapping scalloped leaf masses with a visible underside, not a solid ball.
    for x in range(cx-rx,cx+rx+1):
        for z in range(cz-rz,cz+rz+1):
            a=math.atan2(z-cz,x-cx); edge=1-.10*(1+math.sin(a*5+cx))-.04*(1+math.cos(a*9))
            q=(((x-cx)/rx)**2+((z-cz)/rz)**2)/edge**2
            if q>=1: continue
            h=round(ry*math.sqrt(1-q)); wave=round(math.sin(x*.66)*math.cos(z*.5))
            for y in {cy+h+wave,cy+h-1+wave,cy-h+wave}:
                b.at(x,y,z,ROOF,col+(0x080805 if math.sin(x*.51+z*.29)+math.sin(z*.47)>.73 else 0))


def tree():
    b=Blueprint()
    # Fluted, listing bole: cross section and rim vary by bearing and height.
    for y in range(-2,86):
        cx=5*math.sin(y/40); cz=3*math.sin(y/30)
        mean=32-.075*y+5*math.exp(-max(y,0)/9)
        for x in range(-42,43):
            for z in range(-42,43):
                ang=math.atan2(z-cz,x-cx); d=math.hypot(x-cx,z-cz)
                r=mean+1.5*math.sin(7*ang+y/24)+1.1*math.cos(3*ang-y/33)
                if d>r or y>78+4*math.sin(3*ang)+3*math.cos(7*ang): continue
                shell=d>r-2.7 or y<1
                b.at(x,y,z,WOOD if shell else AIR,(BARK if math.sin(9*ang+y/22)>.1 else WALNUT) if shell else None)
    # Buttresses run out into the forest: tapered and angular, with unequal reach.
    for i,(deg,reach) in enumerate(((15,44),(62,36),(107,42),(152,38),(202,45),(248,34),(298,43),(337,33))):
        c,s=math.cos(math.radians(deg)),math.sin(math.radians(deg))
        stem(b,(round(26*c),18,round(26*s)),(round(reach*1.35*c),0,round(reach*1.35*s)),6,1.7,WOOD,BARK)
    # Empty mouth looking in from the south; submerged landing off to one side.
    b.box(-4,1,11,4,9,40,AIR); b.box(-3,0,15,3,0,40,STONE,ROCK)
    b.box(-6,0,0,5,0,9,'minecraft:water'); b.box(-6,-1,0,5,-1,9,STONE,ROCK)
    # Three staggered heart ribs. Shelves and bracket fungi read as landings below.
    for x,z,top in [(-8,-3,37),(6,7,36),(2,-11,48)]:
        stem(b,(x,1,z),(x+3,top,z-2),3,1.6,WOOD,OAK)
    for n in range(24):
        a=n*.64; x,z=round(15*math.cos(a)),round(15*math.sin(a)); y=3+n*2
        for u in range(-4,5):
            for v in range(-3,4):
                if u*u/17+v*v/10<=1: b.at(x+u,y,z+v,DESK,0xb58a62 if n%3 else 0xa06c59)
        if n%3==1:
            # Amber gills under the inner edge silhouette an aerial retreat route.
            b.at(x,y-1,z,LAMP,0xdbac69)
            b.at(x,y-2,z,FABRIC,0x907b54)
    # Wind split, a projecting broken bridge and its matching stump.
    b.box(-35,24,-4,-12,35,3,AIR)
    b.box(-20,26,-3,-5,26,0,WOOD,WALNUT); b.box(1,26,-3,13,26,0,WOOD,WALNUT)
    for x in (-18,-14,-10,4,8): b.at(x,27,-3,RAIL,OAK)
    for x in (-16,8):
        b.box(x,27,0,x,30,0,WOOD,OAK); b.at(x,30,-1,DESK,OAK); b.at(x,29,-1,LIGHT+'[hanging=true]',GLOW)
    # Branch shell becomes a horizontal gallery; open slot lets archers counter-snipe.
    stem(b,(8,51,0),(40,60,2),9,5,WOOD,BARK,True)
    b.box(25,56,-12,32,60,-2,AIR)
    for x,z,y in [(-9,7,4),(8,-9,7),(-12,9,28),(10,-8,33),(23,0,55),(34,1,59)]:
        b.box(x-2,y-1,z-2,x+2,y-1,z+2,WOOD,WALNUT); b.box(x-1,y,z-1,x+1,y+2,z+1,AIR)
    # Two bleached lightning prongs above the crown. Living crown leans east.
    for a,e,r,s in [((-8,59,4),(-15,83,8),6,3.8),((-15,82,8),(-10,99,12),3.8,1),((-15,80,9),(-24,90,14),3,1),((3,61,-7),(9,84,-12),7,4),((9,83,-12),(19,92,-18),4,1.5)]:
        stem(b,a,e,r,s,WOOD,BONE)
    for a,e,r,s in [((8,59,3),(30,72,11),6,3),((4,62,-4),(21,75,-17),6,2.5),((3,60,9),(8,71,23),5,2)]:
        stem(b,a,e,r,s,WOOD,BARK)
    for x,y,z,rx,ry,rz,col in [(28,74,12,18,6,13,MOSS),(21,78,-16,18,7,15,0x48604a),(8,73,21,16,6,14,0x556e49),(35,67,-1,12,4,13,0x738950),(36,76,13,9,5,8,MOSS),(28,80,-12,10,5,8,0x506c50),(5,77,25,9,5,8,0x61764d),(17,71,21,11,4,9,MOSS),(-4,70,17,8,4,8,0x556548)]:
        canopy(b,x,y,z,rx,ry,rz,col)
    # The protected reward chamber is a blind-ended hollow, never a roof-top chest.
    b.box(-12,38,-6,16,49,6,WOOD,BARK); b.box(-12,40,-4,14,47,4,AIR)
    b.box(-12,40,-4,14,47,-4,AIR); b.box(-12,39,-4,14,39,4,STONE,WALNUT)
    # Narrow amber instrument windows and two recessed waiting niches (between gates).
    for x in (-10,0):
        b.box(x-1,40,5,x+1,45,5,AIR); b.box(x-1,44,6,x+1,44,6,LAMP,GLOW)
    for x in (-5,4):
        for z in (-5,5):
            b.box(x,40,z,x,47,z,'gensokyou:forest_emitter')
    # Beyond the second curtain the gallery opens into an amber-lined treasury.
    b.box(7,38,-9,18,50,9,WOOD,BARK); b.box(8,40,-7,16,48,7,AIR)
    b.box(7,40,-4,7,47,4,AIR)
    for z in (-7,7):
        for x in (8,12,16):
            b.box(x,40,z,x,46,z,WOOD,OAK); b.at(x,45,z,LAMP,GOLD)
    b.at(12,40,0,'gensokyou:forest_main_reward')
    # Survey station at the side of the living branch; dial walk and clue register.
    b.box(20,56,-2,27,56,3,WOOD,OAK); b.box(20,57,-2,27,60,3,AIR)
    # Bench under rising brass gauge: read the water levels from low to high, left to right.
    for j in range(3):
        b.box(22+j,57,3,22+j,58+j,3,STONE,ROCK); b.at(22+j,58+j,3,'gensokyou:forest_watermark')
    for x in (22,23,24): b.at(x,57,1,'gensokyou:forest_water_dial')
    b.box(22,57,-2,24,59,-1,AIR)
    b.at(25,57,1,'gensokyou:forest_side_reward')
    b.box(-9,0,0,-9,7,4,WOOD,WALNUT)
    for i,w in enumerate((2,3,1)):
        b.box(-8,2+i*2,1,-8,2+i*2,w,'gensokyou:forest_watermark')
    # Amber switchback: six flights link root floor, split bridge, beam vault,
    # survey branch and the upper duelling bowl. Landings alternate ends.
    for flight in range(6):
        forward=flight%2==0; x=-23 if forward else -20
        for step in range(1,14):
            z=step if forward else 14-step; y=13*flight+step
            b.box(x,y+1,z,x+2,y+3,z,AIR)
            b.box(x,y,z,x+2,y,z,LM+'wood_stairs[facing='+('south' if forward else 'north')+']',OAK)
        z=14 if forward else 0; y=13*(flight+1)
        b.box(-23,y+1,z,-18,y+4,z,AIR); b.box(-23,y,z,-18,y,z,WOOD,OAK)
        b.at(-24,y+1,z,LAMP,GLOW)
    b.box(-22,26,-2,-19,26,0,WOOD,OAK)
    b.box(-21,39,13,-14,39,15,WOOD,OAK); b.box(-15,39,0,-13,39,15,WOOD,OAK)
    b.box(-15,40,0,-13,43,15,AIR)
    b.box(-22,52,-1,15,52,1,WOOD,OAK); b.box(-22,53,-1,19,56,1,AIR)
    stairs(b,16,53,0,4); b.box(19,56,0,22,56,1,WOOD,OAK)
    # Open crown arena: brass rings, opposite firing balconies and broken boughs.
    for x in range(-25,26):
        for z in range(-25,26):
            r=math.hypot(x,z)
            if r<=25:
                b.box(x,79,z,x,88,z,AIR)
                b.at(x,78,z,WOOD,GOLD if int(r) in (12,23) else WALNUT)
                if r>24 and abs(z)>2: b.at(x,79,z,RAIL,OAK)
    # Stairwell must stay open under the final landing.
    b.box(-20,78,2,-18,78,4,AIR)
    b.box(-20,78,1,-18,78,1,LM+'wood_stairs[facing=north]',OAK)
    for x,z in [(-15,-10),(16,9)]:
        b.box(x-2,79,z-2,x+2,79,z+2,WOOD,BARK)
    for a,e in [((-24,74,-4),(-36,104,-9)),((-36,103,-9),(-31,119,-17)),((24,77,6),(43,97,15))]:
        stem(b,a,e,5,1.5,WOOD,BONE)
    canopy(b,40,98,15,18,8,16,MOSS)
    for p in [(-9,3,7),(8,6,-9),(-12,27,9),(10,32,-8),(23,56,-1),(34,58,1),(-15,79,-10),(16,79,9)]:
        b.at(*p,'gensokyou:forest_guard_seal')
    return b


def publish(site,b,bounds):
    pieces=defaultdict(dict)
    for (x,y,z),s in b.cells.items():
        assert all(lo<=v<=hi for lo,v,hi in zip(bounds[:3],(x,y,z),bounds[3:])), (site,x,y,z)
        pieces[x//32,y//32,z//32][x,y,z]=s
    out=[]
    for i,(_,cells) in enumerate(sorted(pieces.items())):
        if all(v==AIR for v in cells.values()): continue
        name=f'{site}_{i:02d}'; root,n=_build_nbt(name,cells)
        stream=io.BytesIO(); nbtlib.File(root).write(stream)
        dest=DATA/'structure/forest'/f'{name}.nbt'; dest.parent.mkdir(parents=True,exist_ok=True)
        dest.write_bytes(gzip.compress(stream.getvalue(),mtime=0))
        ox,oy,oz=map(min,zip(*cells)); out.append(dict(template='gensokyou:forest/'+name,x=ox,y=oy,z=oz))
    art=VillageBuilder(*(hi-lo+1 for lo,hi in zip(bounds[:3],bounds[3:])))
    for (x,y,z),state in b.cells.items():
        if state==AIR: continue
        name,props=_parse_state(state); color=b.colors.get((x,y,z))
        art.set(x-bounds[0],y-bounds[1],z-bounds[2],name.removeprefix(LM) if color is not None else name,color,**props)
    dest=ROOT/'src/main/resources/assets/gensokyou/landmark/forest'/f'{site}.local.bin'
    dest.parent.mkdir(parents=True,exist_ok=True)
    dest.write_bytes(gzip.compress(gzip.decompress(encode_glc3(art)),mtime=0))
    render_isometric_sheet(art,Path(__file__).with_name(site+'.png'),site)
    if site=='tree':
        # Keep the far half only, exposing the survey tube, bridge and rooted well.
        art.cells={p:state for p,state in art.cells.items() if p[2]+bounds[2]<=0}
        render_isometric_sheet(art,Path(__file__).with_name('tree-section.png'),'longitudinal section')
    print(site,len(b.cells),'cells',len(out),'pieces')
    return dict(id=site,bounds=bounds,pieces=out)


if __name__=='__main__' and sys.argv[1:]==['--tree-only']:
    layout=json.loads((DATA/'forest_landmarks/layout.json').read_text(encoding='utf-8'))
    site=next(s for s in layout['sites'] if s['id']=='tree')
    exported=publish('tree',tree(),site['bounds'])
    assert exported==site, 'Tree piece offsets changed; review the site manifest'
elif __name__=='__main__':
    sites=[publish('alice',alice(),[-26,-2,-13,24,20,14]),publish('marisa',marisa(),[-21,-2,-8,19,22,15]),publish('tree',tree(),[-60,-4,-60,60,122,60])]
    dest=DATA/'forest_landmarks/layout.json'; dest.parent.mkdir(parents=True,exist_ok=True)
    dest.write_text(json.dumps(dict(sites=sites),indent=2)+'\n',encoding='utf8')
