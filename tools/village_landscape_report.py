"""Render the district CSVs produced by VillageLandscapeTest. Run from the repository root."""
import csv
import re
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
REPORT = ROOT/'build/village-landscape'
PREVIEW = ROOT/'design/human_village_landscape'
COLORS = {'MARKET':'#cf5b3b', 'TOWN':'#948475', 'GARDEN':'#b8759e', 'ARTISAN':'#475d92',
          'WATER':'#31a7b2', 'FARM':'#d29c2a', 'FOREST':'#508762'}


def chart(seed):
    with (REPORT/f'districts-{seed}.csv').open(encoding='utf-8') as src:
        data = list(csv.DictReader(src))
    im = Image.new('RGB',(1160,1020),'#f8f3e6')
    draw = ImageDraw.Draw(im)
    label = ImageFont.load_default(size=16)
    title = ImageFont.load_default(size=24)
    draw.text((24,24),f'Human Village   /   seed {seed}',fill='#382f2a',font=title)
    draw.text((24,60),'NORTH     -Z',fill='#87765c',font=label)
    xmin, zmin = [min(int(p[a]) for p in data) for a in ('x','z')]
    xmax, zmax = [max(int(p[a]) for p in data) for a in ('x','z')]
    scale = min(875/(xmax-xmin),900/(zmax-zmin))

    def screen(x,z):
        return (x-xmin)*scale+40,(z-zmin)*scale+86

    cx,cz = screen(-200,100)
    draw.line((cx,85,cx,990),fill='#cbbfa9')
    draw.line((24,cz,930,cz),fill='#cbbfa9')
    r = scale*200
    draw.ellipse((cx-r,cz-r,cx+r,cz+r),outline='#605339')
    for row in data:
        x,z = screen(int(row['x']),int(row['z']))
        w,h = (5,2) if row['axis']=='X' else (2,5)
        draw.rectangle((x-w,z-h,x+w,z+h),fill=COLORS[row['theme']])
    for i,(theme,color) in enumerate(COLORS.items()):
        y = 160+i*38
        draw.rectangle((954,y,966,y+12),fill=color)
        n = sum(row['theme']==theme for row in data)
        draw.text((977,y-2),f'{theme}  {n}',fill='#382f2a',font=label)
    draw.multiline_text((954,465),'Bar = lane axis\nRing = 200 blocks\nCenter = plaza',fill='#746148',font=label,spacing=8)
    im.save(PREVIEW/f'districts-{seed}.png')


def counts(seeds):
    rows = {}
    for seed in seeds:
        lines = (REPORT/f'coverage-{seed}.txt').read_text(encoding='utf-8').splitlines()
        print(lines[0])
        for key, count in re.findall(r'(\w+)=(\d+)',lines[2]):
            rows.setdefault(key,{})[seed] = int(count)
    with (PREVIEW/'instances.csv').open('w',encoding='utf-8',newline='') as out:
        table = csv.writer(out)
        table.writerow(['template',*seeds])
        for key,values in sorted(rows.items()):
            table.writerow([key,*[values.get(s,0) for s in seeds]])


if __name__=='__main__':
    seeds = (0,1,42)
    for s in seeds:
        chart(s)
    counts(seeds)
