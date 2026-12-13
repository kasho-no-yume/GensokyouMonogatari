"""Export the v1 village kit. Local +Z faces the street, y=0 replaces the existing top block."""
import json
from pathlib import Path
from PIL import Image, ImageDraw
from textures.village_landscape import COLORS

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT/'src/main/resources/assets/gensokyou'
DATA = ROOT/'src/main/resources/data/gensokyou/village_landscape/v1'
PREVIEW = ROOT/'design/human_village_landscape'
PARTS, MODELS, TEMPLATES = {}, {}, {}
FACING = ('south', 'west', 'north', 'east')
GROUND = 'trodden grass moss leaves pebbles path mud water field_path'.split()


def write(file, obj):
    file.parent.mkdir(exist_ok=True, parents=True)
    file.write_text(json.dumps(obj, ensure_ascii=False, separators=(',', ':'))+'\n', encoding='utf-8')


def box(material, x=0, y=0, z=0, X=16, Y=16, Z=16):
    assert 0 <= x < X <= 16 and 0 <= y < Y <= 16 and 0 <= z < Z <= 16
    return (material, [x,y,z,X,Y,Z])


def part(name, *boxes, collision=True, facing=True, light=0):
    assert name not in MODELS
    MODELS[name] = boxes
    cube = len(boxes)==1 and boxes[0][1] == [0,0,0,16,16,16]
    PARTS[name] = dict(boxes=[b for _, b in boxes], collision=collision, facing=facing, cube=cube, light=light)
    return name


def components():
    for key in GROUND + 'bark cedar straw stone zelkova fruit pine willow plum persimmon shrub'.split():
        part(key, box('path' if key=='field_path' else key), facing=key=='field_path')
    part('post', box('cedar',5,0,5,11,16,11))
    part('roof', box('tile',0,0,0,16,6,16), box('stone',0,6,6,16,8,10))
    part('beam', box('cedar',0,0,5,16,5,11))
    part('crossbar',box('cedar',0,0,5,16,4,11),box('cedar',6,4,6,10,16,10))
    part('seat', box('cedar',0,6,2,16,9,14), *(box('bark',a,0,4,a+3,6,12) for a in (2,11)))
    part('rest_tree', box('cedar',0,6,2,16,9,14),box('bark',4,0,4,12,6,12),box('straw',7,6,2,9,10,14),box('bark',6,9,2,10,16,9))
    part('well', box('stone',0,0,0,16,11,16), box('stone',0,11,0,16,14,16), box('cedar',5,14,3,11,16,10))
    part('rim', box('stone'))
    part('pool', box('water',0,0,0,16,7,16))
    part('jizo', box('stone',1,0,1,15,3,15), box('stone',3,3,3,13,14,13),box('vermilion',2,12,2,14,16,14),
         box('vermilion',5,8,13,11,13,14),box('straw',7,10,14,9,12,15))
    part('head', box('stone',3,0,3,13,10,13), box('straw',0,9,0,16,11,16), box('straw',3,11,3,13,14,13),
         *(box('tile',a,5,13,a+2,6,14) for a in (5,9)))
    part('stall', box('cedar',0,0,2,16,13,14),box('straw',0,13,1,16,16,15),box('vermilion',3,3,14,13,10,15))
    part('counter', box('cedar',0,0,2,16,13,14),box('straw',0,13,1,16,16,15))
    part('chime', box('bark',7,11,7,9,16,9), box('indigo',5,7,5,11,12,11), box('gold',4,6,4,12,8,12),
         box('linen',7,0,7,10,6,8), collision=False)
    part('chimney', box('stone',3,0,3,13,13,13), box('tile',2,13,2,14,16,14),box('bark',4,15,4,12,16,12))
    part('fence', box('bamboo',6,0,6,10,16,10), *(box('bamboo',0,h,5,16,h+3,8) for h in (3,11)))
    part('fence_side', box('bamboo',6,0,6,10,16,10), *(box('bamboo',5,h,0,8,h+3,16) for h in (3,11)))
    part('lamp',box('tile',3,0,3,13,2,13),box('vermilion',2,2,2,14,13,14),box('gold',4,4,14,12,11,15),
         box('tile',3,13,3,13,16,13),light=12)
    part('scarecrow',box('cedar',6,0,6,10,16,10),box('cedar',0,11,5,16,14,11),box('linen',2,2,4,14,14,12))
    for key, color in [('noren','vermilion'),('laundry','linen'),('dye','indigo'),('towel','linen'),('radish','straw')]:
        part(key, box('cedar',0,14,6,16,16,9), *(box(color,a,3 if key!='noren' else 7,7,a+6,15,9) for a in (1,9)),
             box('straw' if color!='straw' else 'linen',2,9,9,6,12,10),collision=False)
    for key, mat in [('bucket','cedar'), ('basket','straw'), ('basin','bark'), ('jar','clay'),('pot','indigo')]:
        h = {'jar':13, 'basin':5}.get(key,8)
        part(key,box(mat,3,0,3,13,h,13),box('bark',2,h-3,2,14,h-2,14),box(mat,2,h,2,14,h+2,14),
             box('water' if key in ('basin','jar') else 'bark',4,h+2,4,12,h+3,12))
    part('woodpile',*(box('bark',x,y,1,x+4,y+4,15) for x,y in [(1,0),(6,0),(11,0),(3,4),(8,4),(6,8)]),
         box('straw',1,0,6,15,10,8))
    part('bundle',box('cedar',1,0,3,15,5,13),box('straw',6,0,2,10,6,14))
    part('crate',box('cedar',1,0,1,15,12,15),box('bark',0,9,0,16,11,16),box('straw',6,10,0,10,13,16))
    for key, mat in [('ofuda','ofuda'), ('paper','news')]:
        part(key, box('cedar',6,0,6,10,16,9),box(mat,1,3,9,15,16,10))
    part('books',*(box(mat,1,y,3,14,y+2,13) for y, mat in [(0,'indigo'),(2,'linen'),(4,'clay'),(6,'news')]))
    part('dango',*(box(mat,x,0,2,x+3,4,14) for x,mat in [(2,'plum'),(6,'linen'),(10,'shrub')]))
    part('fish',box('indigo',2,0,4,12,4,12), box('linen',12,0,2,15,3,14),box('bark',3,3,7,5,5,9))
    part('umbrella',box('cedar',7,0,7,9,13,9),box('vermilion',0,10,0,16,12,16),box('clay',3,12,3,13,14,13),box('gold',7,14,7,9,16,9))
    for key, color, height in [('rice','rice',11),('tuft','grass',6),('reeds','reeds',15),('herbs','shrub',9),
                               ('flowers','lilac',10),('iris','indigo',13),('blossoms','plum',7),('flowerpot','lilac',13)]:
        boxes = [box('clay',3,0,3,13,6,13)] if key=='flowerpot' else []
        for x,z,h in [(3,5,height-2),(7,10,height),(12,4,height-1)]:
            boxes += [box('reeds' if key not in ('rice','tuft') else color,x,0,z,x+2,h,z+2),
                      box(color,x-1,h-2,z-1,x+3,h+1,z+3)]
        part(key,*boxes,collision=key=='flowerpot')


def export_parts():
    write(DATA/'parts.json', PARTS)
    for key, boxes in MODELS.items():
        name = 'village_' + key
        primary = 'gensokyou:block/village/' + boxes[0][0]
        if PARTS[key]['cube']:
            model = dict(parent='minecraft:block/cube_all', textures={'all':primary})
            if key in GROUND[:5]:
                model = dict(parent='minecraft:block/cube_bottom_top', textures=dict(top=primary,
                             bottom='gensokyou:block/gensokyo_dirt',side='gensokyou:block/landmark_packed_earth_side'))
        else:
            textures = {mat:'gensokyou:block/village/'+mat for mat, _ in boxes}
            elements = [{'from':b[:3], 'to':b[3:], 'faces':{f:{'texture':'#'+mat, 'uv':[0,0,16,16]}
                         for f in (*FACING,'up','down')}} for mat,b in boxes]
            model = dict(textures=dict(textures, particle=primary),elements=elements)
        write(ASSETS/'models/block/village'/f'{key}.json',model)
        ref = 'gensokyou:block/village/' + key
        variants = {'facing='+f:dict(model=ref,y=i*90) for i,f in enumerate(FACING)} if PARTS[key]['facing'] else {'':dict(model=ref)}
        write(ASSETS/'blockstates'/f'{name}.json',dict(variants=variants))


def template(key, kind, width, depth, cells):
    assert key not in TEMPLATES
    blocks = []
    for (x,y,z), part_name in sorted(cells.items()):
        assert -(width//2) <= x <= (width-1)//2 and -(depth//2) <= z <= (depth-1)//2, (key,x,y,z)
        solid = (0 < y <= 3 and PARTS[part_name]['collision']) or part_name=='water'
        blocks.append(dict(x=x,y=y,z=z,part=part_name,solid=solid))
    TEMPLATES[key] = dict(kind=kind,width=width,depth=depth,height=max(y for x,y,z in cells)+1,cells=blocks)


def tree(name, side, rest=False):
    size = {'zelkova':9,'willow':7,'fruit':5,'plum':5,'pine':5}[name] if not rest else 7
    cells = {}
    def trunk(x,y,z=0):
        cells[x*side,y,z] = 'bark'
    def tuft(x,y,z,r,material):
        for i in range(-r,r+1):
            for j in range(-r,r+1):
                if i*i+j*j > r*r+1 or abs(x+i)>size//2 or abs(z+j)>size//2:
                    continue
                cells.setdefault(((x+i)*side,y,z+j),material)
    for h in range(1,{'zelkova':8,'willow':7,'fruit':5,'plum':4,'pine':6}[name]):
        trunk(0,h)
    if name=='zelkova':
        for i,z,y in [(-1,0,5),(1,1,6),(0,-1,6),(1,0,7)]:
            trunk(i,y,z)
            trunk(i*2,y+1,z*2)
            tuft(i*2,y+1,z*2,2,name)
            tuft(i*2,y+2,z*2,2,name)
            tuft(i*2,y+3,z*2,1,name)
        tuft(0,8,0,3,name)
        tuft(0,9,0,2,name)
        tuft(0,10,0,1,name)
    elif name=='fruit':
        trunk(1,4)
        for x,y,z,r in [(1,4,0,1),(-1,4,1,1),(0,5,0,2),(1,6,-1,1)]:
            tuft(x,y,z,r,name)
        for p in [(2*side,4,0),(-side,4,2),(0,5,-2),(side,5,2)]:
            cells[p]='persimmon'
    elif name=='plum':
        for x,h,z in [(1,3,0),(1,4,0),(2,4,0),(-1,3,0),(-1,4,1),(0,4,-1)]:
            trunk(x,h,z)
        for x,h,z in [(2,5,0),(-1,4,1),(0,5,-1)]:
            tuft(x,h,z,1,'fruit')
            tuft(x,h+1,z,1,'plum')
    elif name=='pine':
        for x,h,z in [(-1,4,0),(1,5,1),(0,7,0)]:
            trunk(x,h-1,z)
            tuft(x,h,z,1,name)
            tuft(x,h,z-1,1,name)
    else:
        for x,z,h in [(1,1,6),(-1,0,6),(1,-1,7)]:
            trunk(x,h,z)
            tuft(x,h+1,z,2,name)
        tuft(0,9,0,1,name)
        for x,z,y in [(-2,2,3),(0,3,2),(2,3,4),(3,1,4),(-3,0,5),(-2,-1,6),(1,-3,6)]:
            for h in range(y,8):
                cells[x*side,h,z]=name
            tuft(x,7,z,1,name)
    if rest:
        for x in range(-1,2):
            cells[x,1,1] = 'seat' if x else 'rest_tree'
            cells[x,0,2] = 'trodden'
        cells[2,0,0] = 'leaves'
        cells[0,2,1] = 'ofuda'
    key = ('rest_tree' if rest else name) + ('_l' if side < 0 else '_r')
    template(key, 'rest_tree' if rest else 'tree',size,size,cells)


def nodes():
    cells = {(x,1,z):'rim' for x in range(-1,2) for z in range(-1,2)}
    cells[0,1,0]='pool'
    cells[0,1,1]='well'
    for x in (-1,1):
        cells[x,0,2]='pebbles'
        for y in range(2,5):
            cells[x,y,0]='post'
    for x in range(-2,3):
        for z in range(-1,2):
            cells[x,5,z]='roof'
    cells[0,4,0]='crossbar'
    cells[0,3,0]='chime'
    template('well','well',5,5,cells)
    template('jizo','jizo',3,3,{(0,1,0):'jizo',(0,2,0):'head',(-1,1,0):'flowerpot',(1,1,0):'rim',(0,0,1):'pebbles'})
    for stock,cloth in [('books','dye'),('fish','laundry'),('umbrella','noren'),('dango','radish')]:
        c = {(0,0,1):'trodden',(0,1,0):'stall'}
        for i in (-1,0,1):
            c[i,2,0]=stock
            if i:
                c[i,1,0]='counter'
            for z in range(-2,1):
                c[i,4,z]='roof'
            c[i,3,0]=cloth
        for x in (-2,2):
            for y in range(1,4):
                c[x,y,-1]='post'
            c[x,3,0]='lamp'
            for z in range(-2,1):
                c[x,4,z]='roof'
        template('stall_'+stock,'stall',5,4,c)


def gardens():
    for w,d in [(4,5),(5,7),(7,9)]:
        c = {}
        for i in range(w):
            for j in range(d):
                x,z = i-w//2,j-d//2
                if i in (0,w-1):
                    c[x,1,z]='fence_side'
                elif j in (0,d-1):
                    if j==0 or x!=0:
                        c[x,1,z]='fence'
                    else:
                        c[x,0,z]='path'
                else:
                    c[x,0,z]='mud'
                    c[x,1,z]='herbs' if i%2 else 'rice'
        template('garden_'+str(w),'garden',w,d,c)
    for w,d in [(12,18),(14,22)]:
        c = {}
        for i in range(w):
            for j in range(d):
                x,z=i-w//2,j-d//2
                if i in (0,w-1) or j in (0,d//2,d-1):
                    c[x,0,z]='path'
                else:
                    c[x,0,z]='water'
                    if i%3 and j%4!=0:
                        c[x,1,z]='rice'
        c[0,0,0]='field_path'
        c[1-w//2,1,0]='post'
        c[1-w//2,2,0]='scarecrow'
        c[1-w//2,3,0]='head'
        template('paddy_'+str(w),'field',w,d,c)


def households():
    for key,p in {'firewood':'woodpile','jar':'jar','vase':'pot','poor':'bucket','kindling':'bundle','basket':'basket',
                  'flowerpot':'flowerpot','basin':'basin','bench':'seat','prayer':'ofuda','newspaper':'paper','crate':'crate',
                  'parasol':'umbrella','hay':'straw','sign':'paper','stone':'rim','lantern':'lamp'}.items():
        template(key,'household',1,1,{(0,1,0):p})
    for key,cloth in [('wash','laundry'),('indigo','dye'),('drying','radish'),('curtain','noren')]:
        c = {(x,y,0):'post' for x in (-1,1) for y in range(1,3)}
        c[-1,3,0]=c[1,3,0]='beam'
        c[0,3,0]='beam'
        c[0,2,0]=cloth
        if key=='wash':
            c[1,1,1]='basin'
        if key=='curtain':
            c[0,0,1]='trodden'
        template(key,'household',3,4 if key=='wash' else 3,c)
    for key,p in [('carpenter','woodpile'),('potter','pot'),('goods','dango'),('grain','bundle'),('washboard','basin')]:
        c = {(0,1,0):'counter',(0,2,0):p,(-1,1,0):'basket'}
        if key=='goods':
            c[0,0,1]='trodden'
        template(key,'household',2,3 if key=='goods' else 1,c)
    template('flowerbed','household',2,1,{(-1,1,0):'flowerpot',(0,1,0):'blossoms'})
    template('shrine_notice','household',2,1,{(-1,1,0):'ofuda',(0,1,0):'paper'})
    c = {(x,4,z):'roof' for x in range(-1,2) for z in range(-1,2)}
    for y in range(1,4):
        c[-1,y,-1]='post'
        c[1,y,-1]='post'
        c[0,y,-1]='stone'
    c[0,4,-1]='stone'
    c[0,5,-1]='chimney'
    c[0,1,0]='crate'
    c[1,3,1]='chime'
    template('kiln','household',3,3,c)
    for key,parts in [('bank',['reeds','shrub','iris','tuft','reeds']),('meadow',['flowers','tuft','tuft','blossoms']),
                      ('verge',['tuft','herbs','tuft']),('hedge',['shrub','shrub','tuft','herbs','tuft','tuft'])]:
        cells = {(x,1,z):p for (x,z),p in zip([(0,0),(-1,0),(1,1),(1,0),(-1,-1),(0,-1)],parts)}
        template(key,'plants',3,3,cells)


def preview():
    PREVIEW.mkdir(exist_ok=True,parents=True)
    for family, kinds in [('trees',['tree','rest_tree']),('street',['well','stall','jizo','plants']),
                          ('yards',['household']),('farm',['field','garden'])]:
        entries = [(key,m) for key,m in TEMPLATES.items() if m['kind'] in kinds]
        n = 2 if family!='yards' else 4
        w = 430 if n==2 else 270
        sheet = Image.new('RGB',(n*w,((len(entries)+n-1)//n)*222),'#eee6d2')
        draw = ImageDraw.Draw(sheet)
        for i,(key,m) in enumerate(entries):
            x0,y0=(i%n)*w,(i//n)*222
            draw.text((x0+12,y0+6),f"{key}   {m['width']} x {m['depth']}   h{m['height']}",fill='#413933')
            for top in [False,True]:
                tile_size = min(32, (w//2-10)/m['width'], 175/max(m['height'],m['depth']))
                pieces=[]
                for b in m['cells']:
                    for mat,(x,y,z,X,Y,Z) in MODELS[b['part']]:
                        a = b['x']+m['width']//2
                        h = b['z']+m['depth']//2 if top else m['height']-1-b['y']
                        v,V = (z,Z) if top else (16-Y,16-y)
                        depth = b['y']*16+Y if top else b['z']*16+Z
                        pieces.append((depth,mat,a+x/16,h+v/16,a+X/16,h+V/16))
                for _,mat,x,y,X,Y in sorted(pieces):
                    xp = x0 + w*(.75 if top else .25)-m['width']*tile_size/2
                    yp = y0+110-(m['depth'] if top else m['height'])*tile_size/2
                    draw.rectangle((xp+x*tile_size,yp+y*tile_size,xp+X*tile_size,yp+Y*tile_size),fill=COLORS[mat],
                                   outline=tuple(int(t*.88) for t in COLORS[mat]))
        sheet.save(PREVIEW/(family+'.png'))


def sites():
    def slot(name,use,x,y,z,**kwargs):
        return dict(id=name,use=use,offset=[x,y,z],**kwargs)
    definitions = {
        'well':[slot('left','stand',-1,0,1,lookAt=[0,0,-1]),slot('right','stand',1,0,1,lookAt=[0,0,-1])],
        'rest_tree':[slot('left','stand',-1,0,1,lookAt=[1,0,1]),slot('right','stand',1,0,1,lookAt=[-1,0,1]),
                     slot('shade','animal',2,0,-1),slot('crown','leaves',0,5,1)],
        'stall':[slot('customer','stand',0,0,1,lookAt=[0,1,0])],
        'field_path':[slot('ridge','walk',0,1,0,points=[[x,1,0] for x in range(5)])],
        'flowers':[slot('day','butterfly',0,1,0,radius=2),slot('night','firefly',0,1,0,radius=3)],
        'chimney':[slot('smoke','smoke',0,1,0)],
        'chime':[slot('bell','sound',0,0,0)],
    }
    fixtures = []
    for key,slots in definitions.items():
        assert PARTS[key]['facing']
        definition = dict(version=1,kind=key,variant='wood' if key=='well' else 'default',block='gensokyou:village_'+key,slots=slots)
        write(ASSETS/'village_sites'/(key+'.json'), definition)
        for i,f in enumerate(FACING):
            def world(offset):
                x,y,z = offset
                for _ in range(i):
                    x,z = -z,x
                return [x+15,y+72,z-1]
            points = {s['id']:[world(p) for p in s.get('points',[s['offset']])] for s in slots}
            fixtures.append(dict(kind=key,origin=[15,72,-1],facing=f,points=points))
    write(PREVIEW/'rotation-fixtures.json',fixtures)


if __name__ == '__main__':
    components()
    for direction in [-1,1]:
        for shape in ['zelkova','fruit','plum','willow','pine']:
            tree(shape,direction)
        tree('zelkova',direction,True)
    nodes()
    gardens()
    households()
    export_parts()
    write(DATA/'templates.json',TEMPLATES)
    preview()
    sites()
    print(f'{len(PARTS)} parts, {len(TEMPLATES)} templates')
