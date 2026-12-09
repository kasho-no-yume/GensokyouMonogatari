/* Standalone review prototype. The native client and server contract is in gui-redesign.md. */
'use strict';
(() => {
  const $ = id => document.getElementById(id);
  const esc = value => String(value).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
  const clone = value => JSON.parse(JSON.stringify(value));
  const STORE = 'gensokyou-doll-graph-review-v2';
   const NS = 'http://www.w3.org/2000/svg';
   const illustrated = document.documentElement.dataset.theme === 'theatre';
   const puppet = document.documentElement.dataset.theme === 'puppet';
   const itemImage = (kind, label='') => `<img class="game-item" src="gui-art/workshop/${kind}.png" alt="${esc(label)}" draggable="false">`;
   const iconItems = {take:'chest',put:'chest',move:'compass',wait:'clock',notify:'bell',branch:'redstone',repeat:'string',variable:'book',binding:'compass',number:'paper'};
   const icon = (kind, glyph) => puppet ? `${itemImage(iconItems[kind] || 'book')}${kind==='take'||kind==='put'?`<i class="item-direction">${kind==='take'?'↑':'↓'}</i>`:''}` : illustrated ? `<img class="painted-icon" src="gui-art/assets/icon-${kind}.webp" alt="" draggable="false">` : glyph;
   const dollColors = ['blue','green','red','gold','violet','pink'];
   function taskArt(task) {
     const art = {
       1:['blue','sand','东仓','东炉','chest','furnace-lit'],
       2:['green','compass','西侧回廊','工房入口','stone','grass'],
       3:['red','diamond','东仓','南侧祭品台','chest','altar'],
       4:['gold','log','林间仓库','工房木料箱','chest','chest'],
       5:['violet','iron','原料箱','工作台','chest','bench'],
       6:['pink','book','西仓','收纳箱','chest','chest'],
       7:['gold','bell','工房入口','回廊灯架','grass','stone'],
       8:['blue','glass','东炉','工房仓库','furnace','chest']
     }[task.id] || [dollColors[task.id%dollColors.length],'sand','东仓','工房','chest','bench'];
     return {color:art[0],item:art[1],from:art[2],to:art[3],source:art[4],target:art[5]};
   }
   function dollImage(color, extra='') { return `<img class="doll-render ${extra}" src="gui-art/workshop/doll-${color}.png" alt="${color==='red'?'红色':color==='blue'?'蓝色':'工房'}人形" draggable="false">`; }
   function gameSlot(item, count=1) { return `<span class="inventory-slot"${item?' title="'+({diamond:'钻石',sand:'沙子',log:'橡木',iron:'铁锭',book:'书',glass:'玻璃'}[item]||'携带物品')+' × '+count+'"':''}>${item?itemImage(item)+`<b>${count}</b>`:''}</span>`; }
   function sceneBlock(kind) { return kind==='altar'?'<span class="world-altar"><i></i><i></i><i></i></span>':`<span class="world-block" style="--block-image:url('gui-art/workshop/${kind}.png')"><i></i><i></i><i></i></span>`; }
   function renderScene(task) {
     if(!puppet||!task)return;
     const art=taskArt(task),attention=task.status==='attention',idle=['stopped','cancelled','completed','queued'].includes(task.status);
     const speech=attention?'台上有东西，放不下啦。':task.status==='paused'?'我把东西拿好了，等你。':idle?'下一份工作是什么？':task.status==='waiting'?'等一小会儿，再去看看。':'交给我吧！';
     $('workshop-scene').innerHTML=`<div class="scene-heading"><span class="scene-lamp ${attention?'warning':''}"></span><strong>${esc(task.name)}</strong><small>${idle?'等候派工':attention?'需要你帮帮她':esc(task.detail)}</small></div><div class="scene-route"><div class="scene-place">${sceneBlock(art.source)}<strong>${art.from}</strong><small>${attention?'已取出钻石 × 1':'取物处'}</small></div><span class="route-thread done" aria-hidden="true">·············· →</span><div class="scene-doll ${idle||task.status==='paused'?'resting':''}"><span class="doll-speech">${speech}</span>${dollImage(art.color)}${!idle?`<span class="carried-item">${itemImage(art.item)}<b>${attention?1:8}</b></span>`:''}<span class="doll-shadow"></span></div><span class="route-thread ${attention?'blocked':''}" aria-hidden="true">${attention?'····· × ·····':'·········· →'}</span><div class="scene-place ${attention?'blocked-place':''}">${sceneBlock(art.target)}${attention?`<span class="altar-item">${itemImage('book')}</span>`:''}<strong>${art.to}</strong><small>${attention?'台上已有供物':'送往这里'}</small></div></div>`;
   }
  const types = {flow:'流程',target:'容器口',position:'位置',number:'整数',item:'物品筛选',boolean:'布尔',text:'文本'};
  const defs = {
    start:{title:'开始',icon:'▸',group:'flow',endpoint:true},
    end:{title:'本轮结束',icon:'■',group:'flow',endpoint:true},
    take:{title:'从容器取物',icon:'↥',group:'action',subtitle:'容器 → 人形背包',fields:[['target','从','target','东仓 · 南面'],['item','取','item','沙子'],['count','数量','number',8]],output:['count','实收数量','number'],cost:16},
    put:{title:'存入目标容器',icon:'↧',group:'action',subtitle:'人形背包 → 容器',fields:[['target','向','target','东炉 · 原料槽'],['item','存','item','沙子'],['count','数量','number',8]],output:['count','实存数量','number'],cost:16},
    move:{title:'移动到位置',icon:'◇',group:'action',subtitle:'前往一个作业点',fields:[['target','位置','position','工房入口']],cost:1},
    wait:{title:'等待时长',icon:'◷',group:'action',subtitle:'到时继续下一步',fields:[['count','秒数','number',5]],cost:1},
    notify:{title:'通知终端',icon:'♧',group:'action',subtitle:'记录一条任务消息',fields:[['text','内容','text','备料完成']],cost:1},
    branch:{title:'条件分支',icon:'⑂',group:'flow',subtitle:'根据条件选择一条路',fields:[['test','条件','boolean',true]],branches:[['yes','满足'],['no','否则']],cost:1},
    repeat:{title:'有限重复',icon:'↻',group:'flow',subtitle:'为一轮工作设置上限',fields:[['count','上限','number',3]],branches:[['body','循环体'],['after','结束后']],cost:1},
    variable:{title:'定义变量',icon:'≔',group:'flow',subtitle:'保存当前执行中的值',fields:[['name','名称','text','批量'],['count','初值','number',8]],output:['count','当前值','number'],cost:1},
    binding:{title:'现场标记',icon:'◇',group:'flow',subtitle:'返回已绑定的容器口',value:true,output:['target','容器口','target'],fields:[['value','目标','target','东仓 · 南面']]},
    number:{title:'整数值',icon:'#',group:'flow',subtitle:'可连接到数量参数',value:true,output:['value','整数','number'],fields:[['value','数值','number',8]]}
  };
  let serial = 10;
  let graph, selected = null, category = 'action', diagnosticOpen = false, viewingTask = null, draftBeforeView = null;
  let history = [], future = [], camera = {x:0,y:0,scale:1}, gesture = null, wireStart = null, wirePointer = null, spaceDown = false;
  let tasks = sampleTasks(), selectedTask = 3, statusFilter = 'all', taskSerial = 10;
  let raf = 0;
  let cameraReady = false;

  function makeNode(kind,x,y,id) {
    return {id:id || `n${++serial}`,kind,x,y,values:Object.fromEntries((defs[kind].fields || []).map(([key,,,value]) => [key,value]))};
  }
  function exampleGraph() {
    const start=makeNode('start',puppet?297:345,puppet?20:24,'start'), take=makeNode('take',puppet?270:318,puppet?82:127,'take'), put=makeNode('put',puppet?270:318,puppet?300:402,'put'), end=makeNode('end',puppet?297:345,puppet?518:675,'end'), binding=makeNode('binding',puppet?20:40,puppet?105:155,'binding');
    return {version:2,name:'给东炉备料',mode:'once',nodes:[start,take,put,end,binding],edges:[
      {id:'e1',from:['start','next'],to:['take','in'],type:'flow'},
      {id:'e2',from:['take','next'],to:['put','in'],type:'flow'},
      {id:'e3',from:['put','next'],to:['end','in'],type:'flow'},
      {id:'e4',from:['binding','target'],to:['take','target'],type:'target'},
      {id:'e5',from:['take','count'],to:['put','count'],type:'number'}]};
  }
  function sampleTasks() {
    return [
      {id:1,name:'给东炉备料',mode:'once',status:'running',dolls:1,detail:'正在放入原料 · 第 2 / 3 步',stand:1,spent:38},
      {id:2,name:'工房四周巡逻',mode:'shift',status:'running',dolls:3,detail:'西侧回廊 · 本轮第 3 个路点',stand:2,spent:124},
      {id:3,name:'给南台供物',mode:'once',status:'attention',dolls:1,detail:'南侧祭品台已有物品 · 停在第 2 步',stand:5,spent:16},
      {id:4,name:'补充木材库存',mode:'shift',status:'waiting',dolls:2,detail:'等待下一次检查 · 还剩 12 秒',stand:6,spent:64},
      {id:5,name:'制作工房补给',mode:'once',status:'queued',dolls:0,detail:'等待调度 · 队列第 1 项',stand:null,spent:0},
      {id:6,name:'整理西仓',mode:'once',status:'paused',dolls:1,detail:'已暂停 · 物品在人形背包中',stand:8,spent:26},
      {id:7,name:'夜间照明维护',mode:'shift',status:'stopped',dolls:0,detail:'尚未启动 · 需要 1 只人形',stand:null,spent:0},
      {id:8,name:'给东炉取玻璃',mode:'once',status:'completed',dolls:0,detail:'已完成 · 收取玻璃 × 8',stand:null,spent:32},
      {id:9,name:'备用材料搬运',mode:'once',status:'running',dolls:1,detail:'飞往东仓 · 第 1 / 3 步',stand:9,spent:12}
    ];
  }
  let noticeTimer;
  function notify(text) {
    $('notice').textContent=text;
    clearTimeout(noticeTimer);
    noticeTimer=setTimeout(()=>$('notice').textContent='',3500);
  }
  function modal(title,content) { $('dialog-title').textContent=title; $('dialog-content').innerHTML=content; $('dialog-ok').textContent='知道了'; $('dialog-ok').onclick=()=>$('review-dialog').close(); $('review-dialog').showModal(); }
  function findNode(id) { return graph.nodes.find(n=>n.id===id); }
  function remember() { history.push(clone(graph)); if(history.length>48)history.shift(); future=[]; }
  function persist() {
    if(viewingTask)return;
    try { localStorage.setItem(STORE,JSON.stringify({graph,serial})); $('draft-state').innerHTML='<span class="live-dot"></span>本机草稿已保存'; }
    catch { $('draft-state').textContent='草稿保留在当前窗口'; }
  }
  function changed() { persist(); renderGraph(); }
  function setPage(page) {
    const editor=page==='editor';
    $('editor-page').hidden=!editor; $('tasks-page').hidden=editor;
    $('editor-tab').setAttribute('aria-selected',String(editor)); $('tasks-tab').setAttribute('aria-selected',String(!editor));
    $('editor-tab').tabIndex=editor?0:-1; $('tasks-tab').tabIndex=editor?-1:0;
    if(editor){positionPorts();if(!cameraReady)fit();else applyCamera();renderWires();}else renderTasks();
  }
  function renderPalette() {
    document.querySelectorAll('[data-category]').forEach(button=>button.setAttribute('aria-pressed',String(button.dataset.category===category)));
    const query=$('palette-search').value.trim();
    const cards=Object.entries(defs).filter(([,d])=>!d.endpoint&&d.group===category&&(!query||(d.title+d.subtitle).includes(query)));
     const make=([kind,d])=>`<button class="palette-card ${d.group==='flow'?'flow-palette':''}" data-kind="${kind}" aria-label="添加${esc(d.title)}"><span class="card-icon">${icon(kind,d.icon)}</span><span><strong>${d.title}</strong><small>${d.subtitle}</small></span><span class="grip">⠿</span></button>`;
    $('palette').innerHTML=category==='action'?`<div class="palette-group-title">单步工作</div>${cards.map(make).join('')}`:`<div class="palette-group-title">分支与循环</div>${cards.filter(([,d])=>!d.value&&d.title!=='定义变量').map(make).join('')}<div class="palette-group-title" style="margin-top:20px">变量与取值</div>${cards.filter(([,d])=>d.value||d.title==='定义变量').map(make).join('')}`;
    if(!cards.length)$('palette').innerHTML='<div class="palette-group-title">没有匹配的卡片</div>';
  }
  function connectionFor(id,key) { return graph.edges.find(e=>e.type!=='flow'&&e.to[0]===id&&e.to[1]===key); }
  function ports(node) {
    const d=defs[node.kind], ps=[];
    if(node.kind!=='start'&&!d.value)ps.push({key:'in',direction:'in',type:'flow',x:.5,y:0});
    if(node.kind==='start')ps.push({key:'next',direction:'out',type:'flow',x:.5,y:1});
    else if(!d.endpoint&&!d.value) {
      if(d.branches)d.branches.forEach(([key,label],i)=>ps.push({key,label,direction:'out',type:'flow',x:(i+1)/(d.branches.length+1),y:1}));
      else ps.push({key:'next',direction:'out',type:'flow',x:.5,y:1});
    }
    if(!d.value)(d.fields||[]).forEach(([key,label,type],index)=>ps.push({key,label,direction:'in',type,x:0,field:index}));
    if(d.output)ps.push({key:d.output[0],label:d.output[1],direction:'out',type:d.output[2],x:1,y:1,output:true});
    return ps;
  }
  function portMarkup(node) {
    return ports(node).map(p=>`<button class="port ${p.type==='flow'?'flow-port':'type-'+p.type} ${wireStart?.node===node.id&&wireStart?.key===p.key&&wireStart?.direction===p.direction?'active':''}" data-node="${node.id}" data-port="${p.key}" data-direction="${p.direction}" data-type="${p.type}" style="left:${p.x*100}%;top:${p.type==='flow'?p.y*100+'%':'0px'}" title="${types[p.type]}${p.direction==='in'?'输入':'输出'} · ${p.label||p.key}" aria-label="${esc(dLabel(node))} ${p.label||'流程'}${p.direction==='in'?'输入':'输出'}"></button>`).join('');
  }
  function dLabel(node) { return defs[node.kind].title; }
  function nodeMarkup(node) {
    const d=defs[node.kind], chosen=selected?.kind==='node'&&selected.id===node.id;
    const classes=`graph-node ${d.endpoint?'endpoint '+(node.kind==='end'?'end-node':''):''} ${d.value?'value-node':''} ${chosen?'selected':''}`;
    let content;
    if(d.endpoint)content=`<span aria-hidden="true">${d.icon}</span><strong>${d.title}</strong>`;
     else if(d.value)content=`<div class="node-header"><span class="node-icon">${icon(node.kind,d.icon)}</span><strong>${d.title}</strong></div><div class="node-body"><button class="node-value" data-field="${d.fields[0][0]}">${esc(node.values[d.fields[0][0]])} ▾</button><small>${d.subtitle}</small></div><div class="node-footer"><span>返回</span><span class="output-text">${d.output[1]}</span></div>`;
     else content=`<div class="node-header"><span class="node-icon">${icon(node.kind,d.icon)}</span><strong>${d.title}</strong><span class="node-number">${node.id=== 'take'?'01':node.id==='put'?'02':'✧'}</span></div><div class="node-body">${(d.fields||[]).map(([key,label,type])=>{
      const edge=connectionFor(node.id,key),source=edge&&findNode(edge.from[0]);
      const value=edge?`${dLabel(source)} · ${defs[source.kind].output[1]}`:node.values[key];
      const sprite=puppet&&!edge&&(type==='item'?'sand':type==='target'?(node.kind==='put'?'furnace':'chest'):null);
      return `<div class="node-field" data-field-row="${key}"><span>${label}</span><button class="node-value ${edge?'linked '+(type==='number'?'number-linked':''):''}" data-field="${key}" title="${edge?'连接来源：':'立即值：'}${esc(value)}">${sprite?itemImage(sprite):''}${esc(value)}${edge?'':' ▾'}</button></div>`;
    }).join('')}</div><div class="node-footer">${d.branches?d.branches.map(([,label])=>`<span>${label} ↓</span>`).join(''):`<span>${node.kind==='take'?'存入人形背包':node.kind==='put'?'从人形背包取用':'执行后继续'}</span>${d.output?`<span class="output-text">${d.output[1]} ●</span>`:'<span>↓</span>'}`}</div>`;
    return `<article class="${classes}" data-node="${node.id}" style="left:${node.x}px;top:${node.y}px" aria-label="${esc(d.title)}卡片">${content}${portMarkup(node)}</article>`;
  }
  function renderGraph() {
    $('nodes').innerHTML=graph.nodes.map(nodeMarkup).join('');
    $('canvas-name').textContent=graph.name||'未命名任务';
    if(document.activeElement!==$('task-name'))$('task-name').value=graph.name;
    $('run-mode').value=graph.mode;
    $('empty-guide').hidden=graph.nodes.some(n=>!defs[n.kind].endpoint);
    $('canvas-mode').textContent=viewingTask?'执行版本 · 只读':'任务草稿';$('canvas-mode').classList.toggle('read-only-tag',!!viewingTask);
    $('new-draft').textContent=viewingTask?'返回草稿':'新建';
    $('task-name').disabled=!!viewingTask;$('run-mode').disabled=!!viewingTask;
    $('undo').disabled=!!viewingTask||!history.length;$('redo').disabled=!!viewingTask||!future.length;
    $('delete-selection').hidden=!!viewingTask||!selected || selected.kind==='node'&&defs[findNode(selected.id)?.kind]?.endpoint;
    positionPorts(); renderWires(); updateValidation();
  }
  function nodeElement(id) { return [...$('nodes').children].find(el=>el.dataset.node===id); }
  function portElement(id,key,direction) { return nodeElement(id)?.querySelector(`[data-port="${key}"][data-direction="${direction}"]`); }
  function positionPorts() {
    for(const node of graph.nodes){
      const el=nodeElement(node.id);
      for(const p of ports(node)){
        if(p.type==='flow')continue;
        const button=portElement(node.id,p.key,p.direction);
        const row=p.output?el.querySelector('.node-footer'):el.querySelector(`[data-field-row="${p.key}"]`);
        if(row)button.style.top=`${row.offsetTop+row.offsetHeight/2}px`;
      }
    }
  }
  function point(id,key,direction) {
    const node=findNode(id),el=portElement(id,key,direction);
    if(!node||!el)return null;
    return {x:node.x+parseFloat(el.style.left)/100*nodeElement(id).offsetWidth,y:node.y+(el.style.top.endsWith('%')?parseFloat(el.style.top)/100*nodeElement(id).offsetHeight:parseFloat(el.style.top)),node};
  }
  function pathFor(from,to,type) {
    if(type==='flow'){
      const distance=Math.max(35,Math.abs(to.y-from.y)*.5);
      return `M ${from.x} ${from.y} C ${from.x} ${from.y+distance}, ${to.x} ${to.y-distance}, ${to.x} ${to.y}`;
    }
    if(from.x>=to.x&&to.node&&to.y>from.y+50){
      const right=from.x+51,left=to.x-27,gap=to.node.y-29,r=13;
      return `M ${from.x} ${from.y} H ${right-r} Q ${right} ${from.y} ${right} ${from.y+r} V ${gap-r} Q ${right} ${gap} ${right-r} ${gap} H ${left+r} Q ${left} ${gap} ${left} ${gap+r} V ${to.y-r} Q ${left} ${to.y} ${left+r} ${to.y} H ${to.x}`;
    }
    const distance=Math.max(45,Math.abs(to.x-from.x)*.5);
    return `M ${from.x} ${from.y} C ${from.x+distance} ${from.y}, ${to.x-distance} ${to.y}, ${to.x} ${to.y}`;
  }
  function renderWires() {
    const svg=$('wires');svg.setAttribute('viewBox','-5000 -5000 10000 10000');svg.innerHTML='';
    for(const edge of graph.edges){
      const from=point(...edge.from,'out'),to=point(...edge.to,'in');if(!from||!to)continue;
      const path=document.createElementNS(NS,'path');path.setAttribute('d',pathFor(from,to,edge.type));
      const neighbor=selected?.kind==='node'&&(edge.from[0]===selected.id||edge.to[0]===selected.id);
      path.setAttribute('class',`wire ${edge.type==='flow'?'flow':'value '+edge.type} ${selected?.kind==='edge'&&selected.id===edge.id?'selected':''} ${selected?.kind==='node'?(neighbor?'selected-neighbor':'dimmed'):''}`);path.dataset.edge=edge.id;svg.append(path);
    }
    if(wireStart&&wirePointer){
      const anchor=point(wireStart.node,wireStart.key,wireStart.direction);if(!anchor)return;
      const path=document.createElementNS(NS,'path');
      path.setAttribute('d',wireStart.direction==='out'?pathFor(anchor,wirePointer,wireStart.type):pathFor(wirePointer,anchor,wireStart.type));path.setAttribute('class','wire preview');svg.append(path);
    }
  }
  function applyCamera(){
    $('graph-world').style.transform=`translate(${camera.x}px,${camera.y}px) scale(${camera.scale})`;
     $('zoom-label').textContent=`${Math.round(camera.scale*100)}%`;
     $('viewport').style.setProperty('--grid-size',`${19*camera.scale}px`);
     $('viewport').style.setProperty('--grid-x',`${camera.x}px`);
     $('viewport').style.setProperty('--grid-y',`${camera.y}px`);
    if(illustrated||puppet)return;
    $('viewport').style.backgroundSize=`${19*camera.scale}px ${19*camera.scale}px`;
    $('viewport').style.backgroundPosition=`${camera.x}px ${camera.y}px`;
  }
  function cancelGesture(){
    const previous=gesture;gesture=null;$('palette-ghost')?.remove();$('viewport').classList.remove('panning');
    if(previous?.kind==='node'){
      const node=findNode(previous.id);if(node){node.x=previous.nodeX;node.y=previous.nodeY;}
      if(previous.committed)history.pop();renderGraph();
    }
    if(previous?.kind==='pan'){camera.x=previous.camX;camera.y=previous.camY;applyCamera();}
  }
  function toWorld(x,y){const r=$('viewport').getBoundingClientRect();return {x:(x-r.left-camera.x)/camera.scale,y:(y-r.top-camera.y)/camera.scale};}
  function zoomAt(scale,x,y){const before=toWorld(x,y),rect=$('viewport').getBoundingClientRect();camera.scale=Math.min(1.65,Math.max(.4,scale));camera.x=x-rect.left-before.x*camera.scale;camera.y=y-rect.top-before.y*camera.scale;applyCamera();}
  function fit(){
    const r=$('viewport').getBoundingClientRect();if(!r.width||!r.height)return;
    const bounds=graph.nodes.map(n=>{const el=nodeElement(n.id);return {x:n.x,y:n.y,r:n.x+el.offsetWidth,b:n.y+el.offsetHeight};});
    const left=Math.min(...bounds.map(b=>b.x))-30,right=Math.max(...bounds.map(b=>b.r))+72,top=Math.min(...bounds.map(b=>b.y))-35,bottom=Math.max(...bounds.map(b=>b.b))+55;
    camera.scale=Math.min(1.05,Math.max(.4,Math.min((r.width-32)/(right-left),(r.height-28)/(bottom-top))));
    camera.x=(r.width-(right-left)*camera.scale)/2-left*camera.scale;camera.y=(r.height-(bottom-top)*camera.scale)/2-top*camera.scale;cameraReady=true;applyCamera();
  }
  function addNode(kind,position){
    if(viewingTask){notify('当前为只读执行版本，点「编辑副本」开始编排。');return;}
    remember();const r=$('viewport').getBoundingClientRect(),center=position||toWorld(r.left+r.width/2,r.top+r.height/2);
    const node=makeNode(kind,Math.round(center.x-(defs[kind].value?83:112)),Math.round(center.y-65));
    while(graph.nodes.some(n=>Math.abs(n.x-node.x)<25&&Math.abs(n.y-node.y)<25)){node.x+=23;node.y+=23;}
    graph.nodes.push(node);selected={kind:'node',id:node.id};changed();notify(`已添加「${dLabel(node)}」，拖动卡片标题可以调整位置。`);
  }
  function cycle(edges,type){
    const visiting=new Set(),done=new Set();
    function visit(id){if(visiting.has(id))return true;if(done.has(id))return false;visiting.add(id);for(const edge of edges.filter(e=>(type==='flow'?e.type==='flow':e.type!=='flow')&&e.from[0]===id))if(visit(edge.to[0]))return true;visiting.delete(id);done.add(id);return false;}
    return graph.nodes.some(n=>visit(n.id));
  }
  function finishWire(target){
    const start=wireStart;if(!start)return;
    if(start.node===target.node){notify('请连接另一张卡片上的锚点。');return;}
    if(start.direction===target.direction){notify('请选择一个输出锚点和一个输入锚点。');return;}
    if(start.type!==target.type){notify(`类型不匹配：${types[start.type]} → ${types[target.type]}。`);$('wire-hint').textContent=`需要「${types[start.type]}」${start.direction==='out'?'输入':'输出'}锚点`;return;}
    const out=start.direction==='out'?start:target,input=start.direction==='in'?start:target;
    const edge={id:`e${++serial}`,from:[out.node,out.key],to:[input.node,input.key],type:out.type};
    if(graph.edges.some(e=>e.from.join(':')===edge.from.join(':')&&e.to.join(':')===edge.to.join(':'))){cancelWire();return;}
    const remaining=graph.edges.filter(e=>!(e.to[0]===input.node&&e.to[1]===input.key)&&!(edge.type==='flow'&&e.from[0]===out.node&&e.from[1]===out.key));
    if(cycle([...remaining,edge],edge.type)){notify(edge.type==='flow'?'回路需要使用「有限重复」的循环体和结束出口。':'参数线形成了循环依赖，请更换来源。');return;}
    remember();graph.edges=[...remaining,edge];cancelWire(false);changed();notify(`已连接${types[edge.type]}锚点。`);
  }
  function beginWire(port){
    if(viewingTask){notify('当前为只读执行版本，点「编辑副本」开始编排。');return;}
    const value={node:port.dataset.node,key:port.dataset.port,direction:port.dataset.direction,type:port.dataset.type};
    if(wireStart){finishWire(value);return;}
    wireStart=value;wirePointer=point(value.node,value.key,value.direction);$('wire-hint').hidden=false;$('wire-hint').textContent=`连接${types[value.type]}${value.direction==='out'?'输入':'输出'}锚点 · Esc 取消`;renderGraph();
  }
  function cancelWire(render=true){wireStart=null;wirePointer=null;$('wire-hint').hidden=true;if(render)renderGraph();}
  function validate(){
    const errors=[],start=graph.nodes.find(n=>n.kind==='start'),flowEdges=graph.edges.filter(e=>e.type==='flow'),reachable=new Set();
    function walk(id){if(reachable.has(id))return;reachable.add(id);flowEdges.filter(e=>e.from[0]===id).forEach(e=>walk(e.to[0]));}
    if(start)walk(start.id);else errors.push({text:'需要一张「开始」卡片。'});
    const actions=graph.nodes.filter(n=>!defs[n.kind].endpoint&&!defs[n.kind].value);
    if(!actions.length)errors.push({text:'先添加至少一张工作卡片。',node:start?.id});
    if(!graph.name.trim())errors.push({text:'请填写任务名称。'});
    for(const node of graph.nodes){
      const d=defs[node.kind];
      if(!d.value&&!reachable.has(node.id))errors.push({text:`「${d.title}」还未接入开始流程。`,node:node.id});
      for(const p of ports(node).filter(p=>p.type==='flow'&&p.direction==='out'))if(!graph.edges.some(e=>e.from[0]===node.id&&e.from[1]===p.key))errors.push({text:`「${d.title}」的${p.label||'下一步'}出口尚未连接。`,node:node.id});
      for(const [key,label,type] of d.fields||[]){
        if(connectionFor(node.id,key))continue;
        const v=node.values[key];if(v===''||v===null||v===undefined)errors.push({text:`「${d.title}」缺少${label}。`,node:node.id});
        if(type==='number'&&(!Number.isSafeInteger(Number(v))||Number(v)<1||Number(v)>4096))errors.push({text:`「${d.title}」的${label}需要 1～4,096 的整数。`,node:node.id});
      }
    }
    if(cycle(graph.edges,'flow'))errors.push({text:'流程回路需要使用有限重复。'});
    if(cycle(graph.edges,'data'))errors.push({text:'参数线形成了循环依赖。'});
    const cost=actions.reduce((sum,n)=>sum+(['take','put'].includes(n.kind)?Math.max(1,Number(n.values.count)||1)*2:(defs[n.kind].cost||0)),3);
    if(cost>4096)errors.push({text:'复杂度上界超过五阶限额 4,096 点。'});
    return {errors,cost,reachable};
  }
  function updateValidation(){
    const {errors,cost}=validate();$('canvas-count').textContent=`${graph.nodes.length} 张卡片 · ${graph.edges.length} 条连线`;
    $('diagnostics').classList.toggle('has-error',!!errors.length);$('diagnostics').textContent=errors.length?`! ${errors.length} 项需要处理`:'✓ 连接检查通过';
    $('complexity').textContent=cost;$('complexity-meter').style.width=`${Math.max(3,Math.min(100,cost/40.96))}%`;$('power-estimate').textContent=`${cost*2} 灵`;
    $('estimate-state').textContent=errors.length?'待完善':'可创建';$('estimate-state').style.color=errors.length?'var(--red)':'';
    $('create-task').disabled=!viewingTask&&!!errors.length;
    $('create-task').innerHTML=viewingTask?'编辑副本 <span>→</span>':'创建任务 <span>→</span>';
    document.querySelector('.create-note').textContent=viewingTask?'任务 #'+viewingTask.id+' · 执行版本 2':'创建后在「任务」页启动';
    if(viewingTask)$('draft-state').innerHTML='<span class="live-dot"></span>正在查看任务执行版本';
    if(diagnosticOpen){$('diagnostic-panel').hidden=false;$('diagnostic-panel').innerHTML=errors.length?errors.map(error=>`<button data-error-node="${error.node||''}">! ${esc(error.text)} ↗</button>`).join(''):'<p>✓ 流程连通、锚点类型与必填项检查通过。</p>';}
    else $('diagnostic-panel').hidden=true;
  }
  function deleteSelected(){
    if(viewingTask)return;
    if(!selected)return;
    if(selected.kind==='node'&&defs[findNode(selected.id)?.kind]?.endpoint)return;
    remember();if(selected.kind==='node'){graph.nodes=graph.nodes.filter(n=>n.id!==selected.id);graph.edges=graph.edges.filter(e=>!e.from.includes(selected.id)&&!e.to.includes(selected.id));}else graph.edges=graph.edges.filter(e=>e.id!==selected.id);
    selected=null;changed();notify('已删除所选内容，可撤销。');
  }
  function focusNode(id){
    const node=findNode(id);if(!node)return;const rect=$('viewport').getBoundingClientRect(),el=nodeElement(id);camera.x=rect.width/2-(node.x+el.offsetWidth/2)*camera.scale;camera.y=rect.height/2-(node.y+el.offsetHeight/2)*camera.scale;selected={kind:'node',id};applyCamera();renderGraph();
  }
  function editField(node,key){
    if(viewingTask){notify('当前为只读执行版本，点「编辑副本」开始编排。');return;}
    const def=defs[node.kind],field=def.fields.find(f=>f[0]===key),edge=connectionFor(node.id,key);
    if(edge){
      const source=findNode(edge.from[0]);modal('参数来源',`<p>「${dLabel(node)} · ${field[1]}」取自 <strong>${esc(dLabel(source))} · ${esc(defs[source.kind].output[1])}</strong>。</p><p>选中参数线后按 Delete 可以断开。断开后恢复为卡片中保存的立即值。</p>`);return;
    }
    const type=field[2],value=node.values[key];
    modal(`${dLabel(node)} · ${field[1]}`,`<label class="field-label" for="field-value">${types[type]}立即值</label>${type==='boolean'?`<select id="field-value"><option value="true" ${value?'selected':''}>满足</option><option value="false" ${!value?'selected':''}>不满足</option></select>`:`<input id="field-value" ${type==='number'?'type="number" min="1" max="4096"':'maxlength="64"'} value="${esc(value)}">`}<p>也可以从其他卡片的同类型输出连接到这个输入锚点。</p>`);
    $('dialog-ok').textContent='应用';$('dialog-ok').onclick=()=>{const raw=$('field-value').value;remember();node.values[key]=type==='number'?Number(raw):type==='boolean'?raw==='true':raw;changed();$('review-dialog').close();};
    $('field-value').focus();
  }
  function createTask(){
    if(viewingTask){const copy=clone(graph);copy.name+=' · 副本';viewingTask=null;if(draftBeforeView)graph=draftBeforeView.graph;remember();graph=copy;draftBeforeView=null;selected=null;changed();notify('已创建可编辑草稿，原执行实例继续使用启动时的版本。');return;}
    const check=validate();if(check.errors.length){diagnosticOpen=true;updateValidation();return;}
    const task={id:taskSerial++,name:graph.name.trim(),mode:graph.mode,status:'stopped',dolls:0,detail:'尚未启动 · 需要 1 只人形',stand:null,spent:0,source:clone(graph)};
    tasks.unshift(task);selectedTask=task.id;statusFilter='all';$('task-search').value='';setPage('tasks');notify(`已创建「${task.name}」，可以在右侧启动。`);
  }
  function statusInfo(task){return {running:['进行中','running','●'],attention:['需要处理','attention','!'],waiting:['等待中','waiting','◷'],queued:['排队中','queued','◴'],paused:['已暂停','paused','Ⅱ'],stopped:['未启动','stopped','□'],completed:['已完成','stopped','✓'],stopping:['召回中','waiting','↩'],cancelled:['已停止','stopped','■']}[task.status]||['未知','stopped','?'];}
  function standState(){
    const seats=Array.from({length:64},(_,i)=>({number:i+1,status:i<13?'idle':i<16?'cooling':'empty',task:null}));
    for(const task of tasks)if(task.dolls&&task.stand)for(let n=0;n<task.dolls;n++){const seat=seats[task.stand-1+n];if(seat){seat.status='busy';seat.task=task.id;}}
    return seats;
  }
  function primaryTaskAction(task){return task.status==='attention'?'处理':task.status==='running'||task.status==='waiting'?'暂停':task.status==='paused'?'继续':task.status==='stopped'||task.status==='cancelled'||task.status==='completed'?'启动':'查看';}
  function matchesFilter(task){if(statusFilter==='all')return true;if(statusFilter==='active')return ['running','waiting','queued','paused','stopping'].includes(task.status);if(statusFilter==='stopped')return ['stopped','cancelled'].includes(task.status);return task.status===statusFilter;}
  function renderTasks(){
    const count=status=>tasks.filter(t=>status==='all'||status==='active'?status==='all'||['running','waiting','queued','paused','stopping'].includes(t.status):status==='stopped'?['stopped','cancelled'].includes(t.status):t.status===status).length;
    const filters=[['all','全部任务'],['attention','! 需要处理'],['active','正在执行'],['queued','排队中'],['stopped','未启动 / 已停止'],['completed','已完成']];
    $('status-filters').innerHTML=filters.map(([key,title])=>`<button data-filter="${key}" class="${key===statusFilter?'active':''} ${key==='attention'?'attention-filter':''}"><span>${title}</span><span>${count(key)}</span></button>`).join('');
    const seats=standState(),busy=seats.filter(s=>s.status==='busy').length,idle=seats.filter(s=>s.status==='idle').length;
    $('summary').innerHTML=`<div class="summary-card"><span class="stat-title">出勤人形</span><div class="stat-value"><strong>${busy}</strong><small>/ 16 只</small></div></div><div class="summary-card"><span class="stat-title">待命人形</span><div class="stat-value"><strong>${idle}</strong><small>可接单</small></div></div><div class="summary-card alert-card"><span class="stat-title">需要处理</span><div class="stat-value"><strong>${count('attention')}</strong><small>项任务</small></div></div><div class="summary-card"><span class="stat-title">灵力缓存</span><div class="stat-value"><strong>60</strong><small>% · 960 万</small></div></div>`;
    const query=$('task-search').value.trim(),visible=tasks.filter(t=>matchesFilter(t)&&(!query||t.name.includes(query)));
    $('list-title').textContent=puppet&&statusFilter==='all'?'人形正在做的事':filters.find(f=>f[0]===statusFilter)?.[1].replace('! ','')||'全部任务';$('list-count').textContent=`${visible.length} 项`;
    $('task-rows').innerHTML=visible.length?visible.map(task=>{
      const [label,css,icon]=statusInfo(task);
      return `<article class="task-row ${selectedTask===task.id?'selected':''} ${task.status==='attention'?'attention':''}" data-task="${task.id}" tabindex="0" aria-label="${esc(task.name)} ${label}">${puppet?`<span class="task-doll-mini">${dollImage(taskArt(task).color)}${itemImage(taskArt(task).item)}</span>`:''}<div class="task-main"><div class="task-name-line"><strong>${esc(task.name)}</strong><span class="task-mode">${task.mode==='shift'?'轮班':'一次'}</span></div><small>${esc(task.detail)}</small></div><span class="status-badge ${css}"><span>${icon}</span>${label}</span><span class="task-dolls">${task.dolls}<small> 只</small></span><button class="row-action" data-task-action="${task.id}">${primaryTaskAction(task)}</button></article>`;
    }).join(''):'<div class="empty-list">这里还没有任务</div>';
    $('stand-summary').textContent=`出勤 ${busy} · 待命 ${idle} · 冷却 3 · 空台 48`;
    $('stands').innerHTML=standState().map(seat=>`<button class="stand ${seat.status}" data-stand="${seat.number}" title="第 ${String(seat.number).padStart(2,'0')} 台 · ${{busy:'出勤',idle:'待命',cooling:'冷却 00:42',empty:'空台'}[seat.status]}" aria-label="第${seat.number}台 ${seat.status==='empty'?'空台':seat.status==='idle'?'待命':seat.status==='cooling'?'冷却':'出勤'}">${puppet&&seat.status!=='empty'?dollImage(seat.task?taskArt(tasks.find(t=>t.id===seat.task)).color:dollColors[(seat.number-1)%dollColors.length]):''}${seat.status==='empty'?'':`<span>${String(seat.number).padStart(2,'0')}</span>`}</button>`).join('');
    renderDetail();
  }
  function renderDetail(){
    const task=tasks.find(t=>t.id===selectedTask);if(!task){$('task-detail').innerHTML='<div class="section-label">选择任务查看详情</div>';return;}
    renderScene(task);
    const [label,css,icon]=statusInfo(task),attention=task.status==='attention',canContinue=task.status==='paused',canStart=['stopped','completed','cancelled'].includes(task.status),active=['running','waiting','queued','paused','attention'].includes(task.status);
    const instancePicker=task.dolls>1?`<div class="detail-label">查看执行实例</div><select class="instance-select" id="instance-select">${Array.from({length:task.dolls},(_,i)=>`<option value="${task.stand+i}" ${task.focusStand===task.stand+i?'selected':''}>人形 ${String(task.stand+i).padStart(2,'0')} · ${i?'等待下一个路点':'正在工作'}</option>`).join('')}</select>`:'';
    const steps=attention?[['done','从东仓取物 · 已取钻石 × 1'],['current','供到南台 · 等待处理'],['','启动仪式 · 待执行']]:task.status==='completed'?[['done','前往目标容器'],['done','收取玻璃 × 8'],['done','回到工位']]:[['done','接收任务与绑定'],[canStart?'':'current',canStart?'等待启动':task.detail],['','完成本轮后回台']];
    const art=taskArt(task),dollName=task.stand===5?'露缇':task.name.includes('巡逻')?'巡逻人形组':'上海人形';
    const cargo=attention?'diamond':task.id===1?'sand':task.id===6?'book':null;
    const inspection=puppet?`<div class="doll-inspection">${dollImage(art.color)}<div class="inspection-name"><strong>${dollName}</strong><small>${task.dolls?'第 '+String(task.focusStand||task.stand).padStart(2,'0')+' 台 · '+label:'等候派工'}${task.dolls>1?' · '+task.dolls+' 只同行':''}</small><div class="held-items"><span>左手${gameSlot(null)}</span><span>右手${gameSlot(null)}</span></div></div></div><div class="inventory-caption"><span>随身背包</span><span>${cargo?(attention?'钻石 × 1':task.id===1?'沙子 × 8':'书 × 1'):'空'}</span></div><div class="inventory-row" aria-label="人形九格背包">${Array.from({length:9},(_,i)=>gameSlot(i===0?cargo:null,task.id===1?8:1)).join('')}</div>`:'';
    $('task-detail').innerHTML=`<div class="detail-scroll">
      <div class="detail-heading"><span class="section-label">${puppet?'看看她的工作':'任务详情'}</span><span class="status-badge ${css}">${icon} ${label}</span><button class="detail-close icon-button" data-detail-action="close" aria-label="关闭任务详情">×</button></div>
      <h2 class="detail-title">${esc(task.name)}</h2><div class="detail-meta">${puppet?(task.mode==='shift'?'每轮结束后继续接手':'完成这轮就回台'):'任务 #'+String(task.id).padStart(3,'0')+' · 版本 2 · '+(task.mode==='shift'?'轮班任务':'执行一次')}</div>
      ${inspection}
      ${attention?'<div class="detail-callout"><strong>南侧祭品台已有物品</strong><p>先把台上的供物收走，再让她试一次。<br>钻石还在背包第 1 格。</p></div>':canStart?'<div class="detail-callout"><strong>工作已安排好</strong><p>开始后，一只待命人形会接手这份工作。</p></div>':''}
      ${instancePicker}<div class="detail-label">${puppet?'这轮要做的事':'本轮进度'}${task.focusStand?' · 人形 '+String(task.focusStand).padStart(2,'0'):''}</div><div class="mini-steps">${steps.map(([state,text])=>`<div class="mini-step ${state}">${esc(text)}</div>`).join('')}</div>
      <div class="detail-fact"><span>本轮已耗灵</span><strong>${task.spent} 灵</strong></div><div class="detail-fact"><span>人形占用</span><strong>${task.dolls} 只${task.stand?' · 第 '+String(task.stand).padStart(2,'0')+' 台':''}</strong></div>
      ${!puppet&&task.dolls?`<div class="assigned-doll"><span class="doll-avatar">♙</span><div><strong>${dollName} · ${String(task.focusStand||task.stand).padStart(2,'0')} 台</strong><small>${attention?'背包：钻石 × 1':task.status==='paused'?'暂停并保留任务库存':'查看双手与九格背包 ↗'}</small></div></div>`:''}
      </div><div class="detail-actions">${attention?`<button class="primary" data-detail-action="retry">${puppet?'让她再试一次':'重试第 2 步'}</button>`:canStart?`<button class="primary" data-detail-action="start">${puppet?'派一只人形去做':'启动任务'}</button>`:canContinue?`<button class="primary" data-detail-action="continue">${puppet?'继续工作':'继续执行'}</button>`:active?`<button class="primary" data-detail-action="pause">${puppet?'让她先等等':'暂停执行'}</button>`:''}
      <div class="detail-secondary"><button data-detail-action="edit">${puppet?'调整工作副本':'编辑副本'}</button>${active?`<button class="danger-button" data-detail-action="stop">${puppet?'结束并叫她回来':'停止并召回'}</button>`:'<button data-detail-action="duplicate">复制任务</button>'}</div><button class="detail-link" data-detail-action="locate">在操形页定位${attention?'第 2 步':'当前卡片'} ↗</button><button class="detail-link" data-detail-action="log">查看本轮记录 ↗</button></div>`;
  }
  function actionOnTask(task,action){
    if(action==='close'){$('task-detail').classList.add('mobile-closed');return;}
    if(action==='primary')action=primaryTaskAction(task)==='处理'?'select':primaryTaskAction(task)==='暂停'?'pause':primaryTaskAction(task)==='继续'?'continue':primaryTaskAction(task)==='启动'?'start':'select';
    selectedTask=task.id;$('task-detail').classList.remove('mobile-closed');
    if(action==='pause'){task.status='paused';task.detail='已暂停 · 保留当前进度与人形库存';notify(`「${task.name}」已暂停。`);}
    if(action==='continue'||action==='retry'){task.status='running';task.detail=action==='retry'?'第 2 步 · 已发起重试':'从暂停位置继续执行';notify(action==='retry'?'演练：已补空南台，从第 2 步继续。':'已从暂停位置继续。');}
    if(action==='start'){
      const idle=standState().find(seat=>seat.status==='idle');
      task.status=idle?'running':'queued';task.dolls=idle?1:0;task.stand=idle?.number||null;task.detail=idle?'已分配第 '+idle.number+' 台 · 从开始卡片执行':'等待空闲人形 · 已进入队列';notify(`「${task.name}」${idle?'已启动，演练分配第 '+idle.number+' 台人形。':'已进入队列。'}`);
    }
    if(action==='stop'){
      task.status='cancelled';task.dolls=0;task.stand=null;task.detail='已停止 · 人形回台，库存随偶保留';notify(`「${task.name}」已停止并召回。`);
    }
    if(action==='edit'||action==='locate'){
      if(!viewingTask)draftBeforeView={graph:clone(graph),camera:clone(camera)};
      if(action==='edit'){viewingTask=null;remember();}else viewingTask=task;
      graph=task.source?clone(task.source):exampleGraph();graph.name=task.name+(action==='edit'?' · 副本':'');selected=null;changed();setPage('editor');requestAnimationFrame(()=>{fit();if(action==='locate')focusNode(task.status==='attention'?'put':'take');});notify(action==='edit'?'已打开独立草稿，可以创建一个新的任务。':'已定位到只读执行版本，点「编辑副本」可以开始新草稿。');return;
    }
    if(action==='duplicate'){const copy={...clone(task),id:taskSerial++,name:task.name+' · 副本',status:'stopped',dolls:0,stand:null,spent:0,detail:'尚未启动 · 需要 1 只人形'};tasks.unshift(copy);selectedTask=copy.id;notify('已复制为一个未启动的任务。');}
    if(action==='log'){modal('本轮记录',`<p><strong>${esc(task.name)} · 任务 #${task.id}</strong></p><table><tr><td>00:00</td><td>接收任务，使用版本 2</td></tr><tr><td>00:02</td><td>取物完成，已记账 16 灵</td></tr><tr><td>00:04</td><td>${esc(task.detail)}</td></tr></table>`);}
    renderTasks();
  }

  $('tasks-tab').onclick=()=>setPage('tasks');$('editor-tab').onclick=()=>setPage('editor');
  document.querySelector('.main-tabs').addEventListener('keydown',event=>{if(['ArrowLeft','ArrowRight'].includes(event.key)){event.preventDefault();const target=$('editor-page').hidden?'editor':'tasks';setPage(target);$(target+'-tab').focus();}});
  document.querySelectorAll('[data-category]').forEach(button=>button.onclick=()=>{category=button.dataset.category;renderPalette();});
  $('palette-search').oninput=renderPalette;
  $('task-name').onfocus=()=>remember();$('task-name').oninput=event=>{graph.name=event.target.value;$('canvas-name').textContent=graph.name||'未命名任务';persist();updateValidation();};
  $('run-mode').onchange=event=>{remember();graph.mode=event.target.value;changed();};
  $('undo').onclick=()=>{if(!history.length)return;future.push(clone(graph));graph=history.pop();selected=null;changed();notify('已撤销。');};
  $('redo').onclick=()=>{if(!future.length)return;history.push(clone(graph));graph=future.pop();selected=null;changed();notify('已重做。');};
  $('example').onclick=()=>{viewingTask=null;remember();graph=exampleGraph();selected=null;changed();requestAnimationFrame(fit);notify('已打开带流程线与参数线的示例。');};
  function newDraft(){viewingTask=null;remember();graph={version:2,name:'未命名任务',mode:'once',nodes:[makeNode('start',260,80),makeNode('end',260,400)],edges:[]};selected=null;changed();setPage('editor');requestAnimationFrame(fit);notify('从左侧点选卡片，或拖入画布。');}
  $('new-draft').onclick=()=>{if(viewingTask&&draftBeforeView){graph=draftBeforeView.graph;camera=draftBeforeView.camera;draftBeforeView=null;viewingTask=null;selected=null;changed();applyCamera();notify('已回到原来的任务草稿。');}else newDraft();};$('new-from-tasks').onclick=newDraft;
  $('fit').onclick=fit;$('home-view').onclick=()=>focusNode(graph.nodes.find(n=>n.kind==='start')?.id);
  const zoom=scale=>{const r=$('viewport').getBoundingClientRect();zoomAt(scale,r.left+r.width/2,r.top+r.height/2);};
  $('zoom-in').onclick=()=>zoom(camera.scale*1.15);$('zoom-out').onclick=()=>zoom(camera.scale/1.15);$('zoom-reset').onclick=()=>zoom(1);
  $('diagnostics').onclick=()=>{diagnosticOpen=!diagnosticOpen;updateValidation();};
  $('diagnostic-panel').onclick=event=>{const button=event.target.closest('[data-error-node]');if(button?.dataset.errorNode)focusNode(button.dataset.errorNode);};
  $('delete-selection').onclick=deleteSelected;$('create-task').onclick=createTask;
  $('show-estimate').onclick=()=>modal('运行预估组成',`<p>复杂度上界按一轮的最大工作量计算。</p><table><tr><td>取物</td><td>16 点</td></tr><tr><td>存物</td><td>16 点</td></tr><tr><td>流程检查</td><td>3 点</td></tr><tr><td>示例合计</td><td>35 点 · 最多 70 灵</td></tr></table><p>本页的数值用于评审信息布局，正式估价由服务端编译结果提供。</p>`);
  document.querySelectorAll('[data-binding]').forEach(button=>button.onclick=()=>modal('绑定现场参数',`<p><strong>${button.dataset.binding==='source'?'原料容器：东仓 · 南面':'目标容器：东炉 · 原料槽'}</strong></p><p>游戏中使用现场标记器绑定方块及访问面。返回终端后，草稿保留原来的视图与选中卡片。</p><p>任务引用稳定的标记 ID，显示名称可以随时修改。</p>`));
  $('parameter-summary').onclick=()=>modal('任务入参', '<table><tr><td>原料容器</td><td>东仓 · 南面</td></tr><tr><td>目标容器</td><td>东炉 · 原料槽</td></tr></table><p>这两项是可复用的现场绑定，任务启动时使用已确认的绑定版本。</p>');
  $('close-dialog').onclick=()=>$('review-dialog').close();$('dialog-ok').onclick=()=>$('review-dialog').close();
  $('palette').addEventListener('pointerdown',event=>{
    const button=event.target.closest('[data-kind]');if(!button||event.button!==0)return;
    event.preventDefault();gesture={kind:'palette',nodeKind:button.dataset.kind,x:event.clientX,y:event.clientY,moved:false};
  });
  $('viewport').addEventListener('pointerdown',event=>{
    if(event.target.closest('.canvas-controls,.selection-tools'))return;
    if(event.button===2){if(wireStart){cancelWire();event.preventDefault();}return;}
    const port=event.target.closest('.port'),nodeEl=event.target.closest('.graph-node'),wire=event.target.closest('[data-edge]');
    if(port&&event.button===0&&!spaceDown){event.preventDefault();const wasConnecting=!!wireStart;beginWire(port);if(!wasConnecting)gesture={kind:'wire',x:event.clientX,y:event.clientY,moved:false};return;}
    if(event.button===1||spaceDown){event.preventDefault();gesture={kind:'pan',x:event.clientX,y:event.clientY,camX:camera.x,camY:camera.y,moved:false};$('viewport').classList.add('panning');return;}
    if(nodeEl){
      const node=findNode(nodeEl.dataset.node);selected={kind:'node',id:node.id};
      const field=event.target.closest('[data-field]');if(field){renderGraph();editField(node,field.dataset.field);return;}
      if(!viewingTask&&(event.target.closest('.node-header')||defs[node.kind].endpoint)){event.preventDefault();gesture={kind:'node',id:node.id,x:event.clientX,y:event.clientY,nodeX:node.x,nodeY:node.y,moved:false,committed:false};}
      renderGraph();return;
    }
    if(wire){selected={kind:'edge',id:wire.dataset.edge};renderGraph();return;}
    if(wireStart){cancelWire();return;}
    event.preventDefault();selected=null;renderGraph();gesture={kind:'pan',x:event.clientX,y:event.clientY,camX:camera.x,camY:camera.y,moved:false};$('viewport').classList.add('panning');
  });
  $('viewport').addEventListener('contextmenu',event=>event.preventDefault());
  document.addEventListener('pointermove',event=>{
    if(wireStart){wirePointer=toWorld(event.clientX,event.clientY);if(!raf)raf=requestAnimationFrame(()=>{raf=0;renderWires();});}
    if(!gesture)return;
    const dx=event.clientX-gesture.x,dy=event.clientY-gesture.y;gesture.moved ||= Math.abs(dx)+Math.abs(dy)>5;
    if(gesture.kind==='palette'&&gesture.moved){let ghost=$('palette-ghost');if(!ghost){ghost=document.createElement('div');ghost.id='palette-ghost';ghost.className='palette-ghost';ghost.textContent=defs[gesture.nodeKind].title;document.body.append(ghost);}ghost.style.left=event.clientX+'px';ghost.style.top=event.clientY+'px';}
    if(gesture.kind==='pan'){camera.x=gesture.camX+dx;camera.y=gesture.camY+dy;applyCamera();}
    if(gesture.kind==='node'&&gesture.moved){
      if(!gesture.committed){remember();gesture.committed=true;}
      const node=findNode(gesture.id);node.x=Math.round(gesture.nodeX+dx/camera.scale);node.y=Math.round(gesture.nodeY+dy/camera.scale);const el=nodeElement(node.id);el.style.left=node.x+'px';el.style.top=node.y+'px';renderWires();
    }
  });
  document.addEventListener('pointerup',event=>{
    if(!gesture)return;const g=gesture;gesture=null;$('viewport').classList.remove('panning');$('palette-ghost')?.remove();
    if(g.kind==='node'){if(g.moved)persist();$('undo').disabled=!history.length;}
    if(g.kind==='palette'){
      if(!g.moved){addNode(g.nodeKind);return;}
      const r=$('viewport').getBoundingClientRect();if(event.clientX>=r.left&&event.clientX<=r.right&&event.clientY>=r.top&&event.clientY<=r.bottom)addNode(g.nodeKind,toWorld(event.clientX,event.clientY));
    }
    if(g.kind==='wire'&&g.moved){const target=document.elementFromPoint(event.clientX,event.clientY)?.closest('.port');if(target)finishWire({node:target.dataset.node,key:target.dataset.port,direction:target.dataset.direction,type:target.dataset.type});else cancelWire();}
  });
  document.addEventListener('pointercancel',()=>{cancelGesture();cancelWire();});
  $('viewport').addEventListener('wheel',event=>{event.preventDefault();zoomAt(camera.scale*Math.exp(-event.deltaY*.0015),event.clientX,event.clientY);},{passive:false});
  document.addEventListener('keydown',event=>{
    if(event.target.matches('input,textarea,select')||$('review-dialog').open)return;
    if(event.code==='Space'){spaceDown=true;event.preventDefault();}
    if(event.key==='Escape'){cancelGesture();cancelWire();selected=null;renderGraph();$('task-detail').classList.add('mobile-closed');}
    if($('editor-page').hidden)return;
    if(event.key==='Delete'||event.key==='Backspace'){event.preventDefault();deleteSelected();}
    if((event.ctrlKey||event.metaKey)&&event.key.toLowerCase()==='z'){event.preventDefault();$(event.shiftKey?'redo':'undo').click();}
    if((event.ctrlKey||event.metaKey)&&event.key.toLowerCase()==='s'){event.preventDefault();persist();notify('草稿已保存到本机。');}
    if(event.key==='Home'){event.preventDefault();fit();}
  });
  document.addEventListener('keyup',event=>{if(event.code==='Space')spaceDown=false;});
  window.addEventListener('blur',()=>{spaceDown=false;cancelGesture();cancelWire();});
  $('status-filters').onclick=event=>{const button=event.target.closest('[data-filter]');if(button){statusFilter=button.dataset.filter;renderTasks();}};
  $('task-search').oninput=renderTasks;
  $('task-rows').onclick=event=>{const row=event.target.closest('[data-task]');if(!row)return;selectedTask=Number(row.dataset.task);$('task-detail').classList.remove('mobile-closed');const action=event.target.closest('[data-task-action]');if(action)actionOnTask(tasks.find(t=>t.id===selectedTask),'primary');else renderTasks();};
  $('task-rows').onkeydown=event=>{const row=event.target.closest('[data-task]');if(row&&(event.key==='Enter'||event.key===' ')){event.preventDefault();selectedTask=Number(row.dataset.task);$('task-detail').classList.remove('mobile-closed');renderTasks();}};
  $('task-detail').onclick=event=>{const button=event.target.closest('[data-detail-action]');if(button)actionOnTask(tasks.find(t=>t.id===selectedTask),button.dataset.detailAction);};
  $('task-detail').addEventListener('change',event=>{if(event.target.id==='instance-select'){const task=tasks.find(t=>t.id===selectedTask);task.focusStand=Number(event.target.value);renderDetail();}});
  $('batch-pause').onclick=()=>{for(const task of tasks)if(['running','waiting'].includes(task.status)){task.status='paused';task.detail='已暂停 · 保留当前进度与库存';}renderTasks();notify('当前运行与等待中的任务已暂停。');};
  $('stands').onclick=event=>{const button=event.target.closest('[data-stand]');if(!button)return;const seat=standState()[Number(button.dataset.stand)-1];if(seat.task){selectedTask=seat.task;$('task-detail').classList.remove('mobile-closed');renderTasks();}else modal(`第 ${String(seat.number).padStart(2,'0')} 台`,seat.status==='empty'?'<p>这个工位是空的。放入一只人形后，可以参与自动派工。</p>':seat.status==='cooling'?'<p>人形正在休整，剩余 42 秒。冷却结束后进入待命。</p>':'<p>人形处于待命状态，可以接收队列中的下一项任务。</p>');};
  $('all-stands').onclick=()=>modal('64 个工位',`<p>当前 16 只人形，分布于 64 个工位。<br>工位按模型供位编号排序，台面、实体与任务使用同一个人形标识。</p><div class="stands" style="grid-template-columns:repeat(16,1fr);margin:16px 0">${standState().map(seat=>`<span class="stand ${seat.status}" style="text-align:center">${seat.status==='empty'?'':seat.number}</span>`).join('')}</div>`);
  window.addEventListener('resize',()=>{if(!$('editor-page').hidden){positionPorts();renderWires();applyCamera();}});

  graph=exampleGraph();
  if(!new URLSearchParams(location.search).has('fresh'))try{const saved=JSON.parse(localStorage.getItem(STORE));if(saved?.graph?.version===2&&saved.graph.nodes.every(n=>defs[n.kind])){graph=saved.graph;serial=Math.max(serial,saved.serial||0);}}catch{}
  renderPalette();renderGraph();renderTasks();
  if(new URLSearchParams(location.search).get('tab')==='tasks')setPage('tasks');else setPage('editor');
  if(!$('editor-page').hidden)fit();
})();
