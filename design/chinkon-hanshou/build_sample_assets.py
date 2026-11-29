"""Bake the two-block interaction study using existing ritual materials."""
import json
import math
from pathlib import Path

ASSETS = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/gensokyou'
TEX = {k: 'gensokyou:block/' + v for k, v in {
    'stone': 'ritual_stone_0', 'gold': 'ritual_fitting_copper', 'velvet': 'ritual_fitting_seat_5',
    'blue': 'ritual_fitting_jewel_2', 'silver': 'ritual_fitting_claw_2', 'night': 'ritual_fitting_rim_1'
}.items()}
TEX['particle'] = '#stone'


def box(lo, hi, material, angle=0):
    e = {'from': lo, 'to': hi, 'faces': {d: {'texture': '#' + material, 'uv': [0, 0, 16, 16]}
         for d in ('up', 'down', 'north', 'south', 'east', 'west')}}
    if angle:
        e['rotation'] = {'origin': [8, 8, 10], 'axis': 'z', 'angle': angle}
    return e


def build(name):
    base = [box([1,0,1],[15,2,15],'stone'), box([2,2,2],[14,3,14],'gold'),
            box([4,3,4],[12,9,13],'stone'), box([5,8,8],[11,16,13],'night'),
            box([6.5,14,7.7],[9.5,16,13.2],'gold'), box([1,9,0],[15,10.5,10],'gold'),
            box([1.5,10.5,.4],[14.5,11,9.6],'velvet')]
    for x in (1.2,13.2):
        base.append(box([x,10.5,.2],[x+1.6,12,2.6],'gold'))
    mirror = []
    # Dark octagonal mirror glass. A solid readable click target behind the open bezel.
    for y0,y1,half in [(1.4,2.8,3.4),(2.8,4.6,5),(4.6,11.4,6.5),(11.4,13.2,5),(13.2,14.6,3.4)]:
        mirror.append(box([8-half,y0,9.9],[8+half,y1,11],'night'))
    # Rotate the four cardinal edges by 45° to generate the four mitres.
    for ang in [0,45]:
        for x,y,w,h in [(8,.95,6.45,1.4),(8,15.05,6.45,1.4),(.95,8,1.4,6.45),(15.05,8,1.4,6.45)]:
            mirror.append(box([x-w/2,y-h/2,8.9],[x+w/2,y+h/2,12.1],'gold',ang))
    # The central blue seal is the focus when opening the interface.
    mirror.extend([box([6,6,9.2],[10,10,9.85],'silver',45),box([6.6,6.6,8.8],[9.4,9.4,9.2],'blue',45)])
    for i in range(4):
        a=i*math.pi/2
        x,y=8+7*math.cos(a),8+7*math.sin(a)
        mirror.append(box([x-.6,y-.6,8.35],[x+.6,y+.6,9.2],'blue'))

    def write(path,data):
        (ASSETS/(path+'.json')).write_text(json.dumps(data,separators=(',',':'))+'\n',encoding='utf-8')

    for half, elements in [('lower',base),('upper',mirror)]:
        write(f'models/block/{name}_{half}',dict(parent='minecraft:block/block',textures=TEX,elements=elements))
    variants = {f'facing={d},half={h}': dict(model=f'gensokyou:block/{name}_{h}',y=i*90)
                for i,d in enumerate(('north','east','south','west')) for h in ('lower','upper')}
    write('blockstates/'+name,dict(variants=variants))
    # Inventory icon uses the complete silhouette, scaled back into one display cube.
    icon=json.loads(json.dumps(base+mirror))
    for i,e in enumerate(icon):
        def shrink(p): return [round(8+(p[0]-8)*.52,3),round((p[1]+16*(i>=len(base)))*.52,3),round(8+(p[2]-8)*.52,3)]
        for k in ['from','to']: e[k]=shrink(e[k])
        if 'rotation' in e: e['rotation']['origin']=shrink(e['rotation']['origin'])
    write('models/item/'+name,dict(parent='minecraft:block/block',textures=TEX,elements=icon,
          display={'gui':{'rotation':[12,158,0],'translation':[0,0,0],'scale':[.9,.9,.9]}}))


if __name__=='__main__':
    build('chinkon_mirror_sample')
