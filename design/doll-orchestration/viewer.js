/* Offline orthographic viewer for the generated, authoritative pattern geometry. */
(() => {
  'use strict';
  const pattern = window.DOLL_PATTERN;
  const canvas = document.getElementById('model');
  const ctx = canvas.getContext('2d');
  const cut = document.getElementById('cut');
  const highlight = document.getElementById('highlight');
  const stats = document.getElementById('model-stats');
  const headings = ['north', 'east', 'south', 'west'];
  const colors = {
    C:'#d9a94d', P:'#cbb1a7', '3':'#88677b', '4':'#a25a79', '5':'#8c5cb5',
    f:'#7a8177', b:'#656c60', s:'#aaa9a6', d:'#4e5156', w:'#e7e5d8',
    q:'#eee8df', j:'#d6d1bf', o:'#47392e', i:'#c4b697', p:'#594532',
    r:'#315b56', e:'#315b56', k:'#347d75', t:'#c08768', u:'#c08768',
    h:'#707c7d', l:'#f1b85f', L:'#b1e0cd', v:'#ded9c9', R:'#9c5947', B:'#4d506a',
    S:'#bd4f54', T:'#d18a42', U:'#d9c850', V:'#639251', W:'#72c2d1', X:'#465db0', Y:'#9870ba'
  };
  const tiers = new Map();
  const cumulative = new Map();
  const posKey = (x,y,z) => `${x},${y},${z}`;
  for(const level of pattern.levels) {
    for(const [key,x,y,z,facing] of level.adds) {
      const put = (a,b,f) => cumulative.set(posKey(a,y,b), {x:a,y,z:b,key,facing:f});
      if(x === 0 && z === 0) put(0,0,facing);
      else if(x === 0) {
        for(let i=0;i<4;i++) {
          let a=0,b=z;
          for(let j=0;j<i;j++) [a,b]=[-b,a];
          const f=facing ? headings[(headings.indexOf(facing)+i)%4] : undefined;
          put(a,b,f);
        }
      } else {
        for(const sx of [-1,1]) for(const sz of [-1,1]) {
          let f=facing;
          if(sx<0 && (f==='east'||f==='west')) f=f==='east'?'west':'east';
          if(sz<0 && (f==='north'||f==='south')) f=f==='north'?'south':'north';
          put(sx*x,sz*z,f);
        }
      }
    }
    tiers.set(level.level,Array.from(cumulative.values()));
  }
  let tier=3, yaw=-Math.PI/4, pitch=0.52, zoom=1, dragging=false, previous=null;
  let boxes=[], reference=[], framePending=false;
  const glass = key => 'STUVWXY'.includes(key);
  function cube(block,dx,dy,dz,w,h,d,color,opacity=1) {
    boxes.push({x:block.x+dx,y:block.y+dy,z:block.z+dz,w,h,d,key:block.key,color,opacity});
  }
  function rebuild() {
    reference=tiers.get(tier);
    boxes=[];
    for(const b of reference) {
      if(b.y>Number(cut.value)) continue;
      let color=colors[b.key]||'#b2a8b9';
      const opacity=highlight.checked && b.key!=='P' && b.key!=='C' ? 0.18 : (glass(b.key)?0.72:1);
      if(highlight.checked && b.key==='P') color='#ffcf4f';
      if(b.key==='P') {
        cube(b,0,0,0,1,0.16,1,color,opacity);
        cube(b,0.28,0.16,0.28,0.44,0.58,0.44,color,opacity);
        cube(b,0.06,0.74,0.06,0.88,0.2,0.88,color,opacity);
      } else if(b.key==='e') cube(b,0,0,0,1,0.5,1,color,opacity);
      else if(b.key==='r'||b.key==='u') {
        cube(b,0,0,0,1,0.5,1,color,opacity);
        const f=b.facing;
        const dx=f==='east'?0.5:0, dz=f==='south'?0.5:0;
        cube(b,dx,0.5,dz, f==='east'||f==='west'?0.5:1,0.5,f==='north'||f==='south'?0.5:1,color,opacity);
      } else if(b.key==='h') cube(b,0.44,0,0.44,0.12,1,0.12,color,opacity);
      else if(b.key==='l') cube(b,0.25,0,0.25,0.5,0.65,0.5,color,opacity);
      else cube(b,0,0,0,1,1,1,color,opacity);
    }
    document.getElementById('cut-value').textContent=cut.value;
    const count=reference.filter(b=>b.key==='P').length;
    const width=Math.max(...reference.map(b=>Math.max(Math.abs(b.x),Math.abs(b.z))))*2+1;
    stats.textContent=`${reference.length} 格 · ${width}×${width} 外包络 · ${count} 台`;
    schedule();
  }
  function tint(hex,light) {
    const n=parseInt(hex.slice(1),16);
    return `rgb(${[n>>16,(n>>8)&255,n&255].map(c=>Math.round(Math.min(255,c*light))).join(',')})`;
  }
  function schedule() {
    if(framePending) return;
    framePending=true;
    requestAnimationFrame(()=>{framePending=false;draw();});
  }
  function draw() {
    const size=canvas.getBoundingClientRect(), dpr=window.devicePixelRatio||1;
    const width=Math.max(1,size.width), height=Math.max(1,size.height);
    if(canvas.width!==Math.round(width*dpr)||canvas.height!==Math.round(height*dpr)) {
      canvas.width=Math.round(width*dpr); canvas.height=Math.round(height*dpr);
    }
    ctx.setTransform(dpr,0,0,dpr,0,0);
    ctx.fillStyle='#14212d'; ctx.fillRect(0,0,width,height);
    const cy=Math.cos(yaw), sy=Math.sin(yaw), cp=Math.cos(pitch), sp=Math.sin(pitch);
    const centreY=tier===5?5:(tier===4?3:1.8);
    const modelWidth=tier===5?37:(tier===4?29:25);
    const scale=Math.min(width/(modelWidth*1.55),height/(modelWidth*0.8+18))*zoom;
    const project=(x,y,z)=> {
      x-=0.5;z-=0.5;y-=centreY;
      return [width/2+(cy*x-sy*z)*scale,height/2+(sp*(sy*x+cy*z)-cp*y)*scale,(sy*x+cy*z)*cp+y*sp];
    };
    const faces=[];
    for(const b of boxes) {
      const {x,y,z,w,h,d}=b;
      const add=(points,light)=> {
        const vertices=points.map(p=>project(...p));
        faces.push({vertices,depth:vertices.reduce((s,p)=>s+p[2],0)/4,color:tint(b.color,light),opacity:b.opacity,key:b.key});
      };
      add([[x,y+h,z],[x+w,y+h,z],[x+w,y+h,z+d],[x,y+h,z+d]],1.09);
      if(sy>0) add([[x+w,y,z],[x+w,y,z+d],[x+w,y+h,z+d],[x+w,y+h,z]],0.78);
      else add([[x,y,z],[x,y+h,z],[x,y+h,z+d],[x,y,z+d]],0.78);
      if(cy>0) add([[x,y,z+d],[x,y+h,z+d],[x+w,y+h,z+d],[x+w,y,z+d]],0.92);
      else add([[x,y,z],[x+w,y,z],[x+w,y+h,z],[x,y+h,z]],0.92);
    }
    faces.sort((a,b)=>a.depth-b.depth);
    for(const face of faces) {
      ctx.globalAlpha=face.opacity;
      ctx.beginPath();
      face.vertices.forEach(([x,y],i)=>i===0?ctx.moveTo(x,y):ctx.lineTo(x,y));
      ctx.closePath();ctx.fillStyle=face.color;ctx.fill();
      ctx.strokeStyle=face.key==='P' && highlight.checked?'#ffe19a':'#101a2438';
      ctx.lineWidth=0.45;ctx.stroke();
    }
    ctx.globalAlpha=1;
  }
  canvas.addEventListener('pointerdown',event=> {
    dragging=true;previous=[event.clientX,event.clientY];canvas.setPointerCapture(event.pointerId);
  });
  canvas.addEventListener('pointermove',event=> {
    if(!dragging) return;
    yaw-=(event.clientX-previous[0])*0.008;
    pitch=Math.max(0.12,Math.min(1.48,pitch+(event.clientY-previous[1])*0.006));
    previous=[event.clientX,event.clientY];schedule();
  });
  const finish=()=>{dragging=false;previous=null;};
  canvas.addEventListener('pointerup',finish);
  canvas.addEventListener('pointercancel',finish);
  canvas.addEventListener('wheel',event=> {
    event.preventDefault();zoom=Math.max(0.55,Math.min(3,zoom*Math.exp(-event.deltaY*0.001)));schedule();
  },{passive:false});
  cut.addEventListener('input',rebuild);
  highlight.addEventListener('change',rebuild);
  document.getElementById('reset-view').addEventListener('click',()=> {
    yaw=-Math.PI/4;pitch=0.52;zoom=1;cut.value='16';highlight.checked=false;rebuild();
  });
  window.addEventListener('resize',schedule);
  window.showDollTier=value=>{tier=value;rebuild();};
})();
