"""Check shipped pieces (not in-memory blueprints): seams, walking/flying clearance and prize isolation."""
from collections import deque
import json
from pathlib import Path
import sys
import nbtlib
from generate import Blueprint, tier_three

ROOT=Path(__file__).resolve().parents[2]; DATA=ROOT/'src/main/resources/data/gensokyou'
AIR='minecraft:air'


def load(site):
    cells={}
    for piece in site['pieces']:
        src=piece['template'].split(':')[1]; doc=nbtlib.load(DATA/f'structure/{src}.nbt')
        palette=[str(e['Name']) for e in doc['palette']]
        for block in doc['blocks']:
            pos=tuple(piece[a]+int(v) for a,v in zip('xyz',block['pos']))
            assert pos not in cells,(src,pos)
            cells[pos]=palette[int(block['state'])]
    return cells


def walk(cells,start,goals,bounds,gates=()):
    """Conservative single-voxel width and two full blocks of headroom."""
    def ok(x,y,z):
        return (bounds[0]<=x<=bounds[3] and bounds[1]<=y<=bounds[4] and bounds[2]<=z<=bounds[5]
                and not (x in gates and -4<=z<=4 and 40<=y<=47)
                and cells.get((x,y,z),AIR)==AIR and cells.get((x,y+1,z),AIR)==AIR)
    todo=deque([start]); seen={start}; goals=set(goals)
    while todo and goals:
        x,y,z=todo.popleft(); goals.discard((x,y,z))
        for p in ((x-1,y,z),(x+1,y,z),(x,y-1,z),(x,y+1,z),(x,y,z-1),(x,y,z+1)):
            if p not in seen and ok(*p): seen.add(p); todo.append(p)
    return not goals


def footpath(cells,start,end):
    """House stairs must work before flight: feet supported, rise at most one block per stride."""
    def free(x,y,z): return cells.get((x,y,z),AIR) in (AIR,'gensokyou:landmark_wood_door')
    queue=deque([start]); seen={start}
    while queue:
        x,y,z=queue.popleft()
        if (x,y,z)==end: return True
        for dx,dz in ((1,0),(-1,0),(0,1),(0,-1)):
            for step in (-1,0,1):
                u,v,w=x+dx,y+step,z+dz
                if ((u,v,w) not in seen and free(u,v,w) and free(u,v+1,w) and not free(u,v-1,w)
                        and (step<=0 or free(x,y+2,z)) and (step>=0 or free(u,y+1,w))):
                    seen.add((u,v,w)); queue.append((u,v,w))
    return False


def main():
    manifest=json.loads((DATA/'forest_landmarks/layout.json').read_text(encoding='utf-8'))['sites']
    if sys.argv[1:]==['--tree-only']:
        check_tree(load(next(s for s in manifest if s['id']=='tree')))
        return
    sites={s['id']:load(s) for s in manifest}
    a=sites['alice']; assert a[12,2,0]=='gensokyou:ritual_core'
    pattern=Blueprint(); tier_three(pattern,12,2,0)
    for pos,state in pattern.cells.items():
        assert a.get(pos)==state.split('[',1)[0], ('array pattern overwritten',pos,state,a.get(pos))
    assert a[12,0,0]=='minecraft:tuff_bricks', 'array foundations must not be buried below the site floor'
    assert a[-1,1,0]=='gensokyou:landmark_brick_stairs'
    assert sum(v=='gensokyou:ritual_pedestal' for v in a.values())==16
    assert sum(v=='gensokyou:ritual_stone_3' for v in a.values())>0
    # Two-block-high route from atelier through side porch to the array core.
    assert walk(a,(-11,1,0),[(12,3,0)],[-12,1,-14,26,5,14])
    assert footpath(a,(-11,1,0),(12,3,0)), 'side porch -> raised array on foot'
    m=sites['marisa']; assert walk(m,(-16,1,-1),[(0,1,0),(3,8,0),(11,7,0)],[-19,1,-5,13,10,5])
    assert footpath(m,(-18,1,-1),(2,7,0)), 'mushroom shed -> telescope on foot'
    assert footpath(a,(-18,1,10),(-14,6,0)), 'porch -> bedroom on foot'
    check_tree(sites['tree'])
    print('PASS: 3 shipped sites, nonoverlapping pieces, 16 pedestals and both house routes')


def check_tree(t):
    bounds=[-28,0,-29,42,76,31]; prize=(11,41,0)
    assert t[12,40,0]=='gensokyou:forest_main_reward' and t[25,57,1]=='gensokyou:forest_side_reward'
    for i,w in enumerate((2,3,1)):
        assert t[22+i,57,1]=='gensokyou:forest_water_dial'
        assert t[22+i,58+i,3]=='gensokyou:forest_watermark'
        assert [z for z in range(1,5) if t[-8,2+i*2,z]=='gensokyou:forest_watermark']==list(range(1,w+1))
    for dest in [(-6,27,-1),(-12,40,0),(24,57,2),(0,79,0)]:
        assert footpath(t,(0,1,39),dest), f'no grounded dungeon route to {dest}'
    for x,y,z in [(-9,4,7),(8,7,-9),(-12,28,9),(10,33,-8),(23,57,-1),(34,59,1),(-15,80,-10),(16,80,9)]:
        assert t[x,y-1,z]=='gensokyou:forest_guard_seal' and all(t.get((x,y+h,z),AIR)==AIR for h in (0,1)), ('guard',x,y,z)
    assert walk(t,(0,2,30),[(-24,28,0),(0,72,0),(24,58,2),prize],bounds)
    # Start behind each nominal laser curtain: even walking out through an adjacent
    # wall or the crown would connect the two sides if the reward liner leaked.
    for x in (-5,4):
        assert all(t[x,y,z]=='gensokyou:forest_emitter' for y in range(40,48) for z in (-5,5))
        assert not walk(t,prize,[(x-1,41,0)],bounds,gates=(x,)),f'beam {x} bypass'
    print('PASS: tree controls, watermarks, guard seals, entrances and two sealed trial planes')


if __name__=='__main__': main()
