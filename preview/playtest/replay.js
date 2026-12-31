import * as THREE from '../vendor/three.module.js';
import {PreviewRenderer} from '../renderer.js';
import {PlaytestClient} from './client.js';
import {replayLink,parseReplayLink,replayBounds,contactOverlay,ReviewReads} from './investigation.js';

const $=id=>document.getElementById(id),client=new PlaytestClient(),renderer=new PreviewRenderer($('view'));
const keys=new Set();
let run,manifest,summary,row,tick=0,playing=false,busy=false,deadline=0,serial=0,free=false,last=performance.now();
let verification=null;
let detail=null,page=null,pageSerial=0,loadSerial=0,cameraPreset='eyes';
const reviewReads=new ReviewReads();
renderer.renderer.setPixelRatio(1);renderer.camera.rotation.order='YXZ';
const status=text=>$('replay-state').textContent=text;
function error(e) {
  if(e.message==='STALE_REPLAY_READ')return;
  playing=false;$('play').textContent='▶';status(`${e.code || e.message} · 上次有效记录位置 ${tick}\n${e.message || ''}`);
}
function clearView() { row=null;keys.clear();$('view').hidden=true;$('alive').textContent='绘制 —';$('replay-current').textContent='当前投影证据未加载'; }
const json=value=>JSON.stringify(value,null,2);
const vector=v=>[v.x,v.y,v.z].map(n=>n.toFixed(4)).join(' / ');
const inputText=i=>`前 ${i.forward} · 右 ${i.right} · 升 ${i.up}${i.sprint?' · 冲刺':''} · 转向 ${i.yawRate}/${i.pitchRate}`;
function syncLink() {
  if(!run||!manifest)return;
  const link=replayLink(run,{contact:detail?.event.id,tick,camera:cameraPreset,overlay:$('replay-overlay').checked});
  $('replay-link').href=link;history.replaceState(null,'',link);
}
function bounds() { return replayBounds(manifest,detail); }
function applyOverlay() {
  const overlay=free&&$('replay-overlay').checked&&row ? contactOverlay(row,detail) : null;
  renderer.setDiagnostics(overlay?.box || null,overlay?.collision);
}
function resize() { renderer.resize(innerWidth,innerHeight);if(row) renderer.render(tick); }
addEventListener('resize',resize);resize();
function subject() {
  return detail?.playerIndex ? row.boundary.companions[detail.playerIndex-1] : row.boundary;
}
function eyes() {
  if(!row) return;
  const p=subject().player,eye=manifest.scenario.motion.eyeHeight;
  renderer.camera.position.set(p.feet.x,p.feet.y+eye,p.feet.z);
  renderer.camera.rotation.set(-p.pitch*Math.PI/180,Math.PI-p.yaw*Math.PI/180,0);
}
function preset(name) {
  if(!row) return;
  cameraPreset=name;free=name!=='eyes';keys.clear();
  if(!free) { eyes();$('replay-overlay').checked=false; }
  else {
    const b=row.boundary.bossPose?.frame.origin ?? manifest.scenario.boss,p=subject().player.feet,mid=new THREE.Vector3((b.x+p.x)/2,(b.y+p.y)/2,(b.z+p.z)/2);
    if(name==='top')renderer.camera.position.set(mid.x,Math.max(b.y,p.y)+26,mid.z+.01);
    else if(name==='side')renderer.camera.position.set(mid.x+34,mid.y+4,mid.z);
    else renderer.camera.position.set(b.x,b.y+2,b.z-14);
    renderer.camera.lookAt(mid);
  }
  applyOverlay();renderer.render(tick);show();
}
function show() {
  const b=row.boundary;
  $('tick').textContent=`tick ${tick} / ${bounds().until}`;
  $('alive').textContent=`绘制 ${renderer.drawn} · 权威存活 ${b.liveMembers}`;
  $('range').value=tick;
  status(`只读投影 · ${free ? '自由相机' : '记录眼位'}\n原始角色 ${manifest.scenario.role} · ${manifest.observation.calibration}\n${manifest.completeReplay ? '记录已封存' : '记录前缀 / '+manifest.missing.join(', ')}\ntick ${tick} · 接触 ${b.contacts.filter(c=>c.kind==='CONTACT').length}\n原始先验 ${manifest.priorKnowledge}${summary.resimulationCompatible ? '' : '\n重仿真版本差异：'+summary.versionDifferences.join(', ')}`);
  if(detail) {
    const target=subject();
    $('replay-current').textContent=`tick ${tick}${tick===detail.event.tick?' · 所选接触边界':''}\n${detail.playerIndex?`合成玩家 ${detail.playerIndex+1} · 诊断重绘，PNG 属于主玩家`:'主玩家'}\n位置/高度 ${vector(target.player.feet)}\n速度 ${vector(target.player.velocity)}\n${inputText(target.input)}\n${$('replay-overlay').checked?(tick===detail.event.tick?'判定叠层：所选接触的记录体积':'判定叠层：在所选接触 tick 显示'):'记录眼位重绘 / 判定叠层关闭'}`;
    for(const tr of $('replay-inputs').tBodies[0].rows)tr.dataset.current=String(tick>=Number(tr.dataset.from)&&tick<=Number(tr.dataset.until));
  }
  syncLink();
}
async function seek(value) {
  if(!summary?.projectionReplay) throw Object.assign(new Error('LEGACY_RECORDING'),{code:'LEGACY_RECORDING'});
  const range=bounds(),target=Math.max(range.from,Math.min(range.until,Math.round(Number(value))));
  if(!Number.isFinite(target))throw new Error('INVALID_TICK');
  const generation=++serial,id=run;
  let response;
  try { response=await client.recording(id,`frames/${target}`); }
  catch(e) {
    if(generation!==serial||id!==run)throw new Error('STALE_REPLAY_READ');
    clearView();e.message=`请求 tick ${target} · ${e.message}`;throw e;
  }
  if(generation!==serial||id!==run)throw new Error('STALE_REPLAY_READ');
  row=response.result;tick=target;
  renderer.setLive(row.projection);$('view').hidden=false;
  if(!free)eyes();applyOverlay();renderer.render(tick);show();
  return {run,tick,viewRole:'DIAGNOSTIC',originalRole:manifest.scenario.role,drawn:renderer.drawn,stateDigest:row.state.digest};
}
function contactError(e) {
  if(e.message==='STALE_REPLAY_READ')return;
  $('replay-contact-state').textContent=`${e.code || e.message} · ${e.message}`;
}
async function loadContacts(offset=0) {
  const generation=++pageSerial,id=run;
  $('replay-prev').disabled=true;$('replay-next').disabled=true;
  try {
    const response=await client.recording(id,`contacts/${offset}`);
    if(generation!==pageSerial||id!==run)throw new Error('STALE_REPLAY_READ');
    page=response.result;$('replay-contacts').replaceChildren();
    $('replay-contact-state').textContent=page.total ? `原始接触 ${page.total} 次 · 第 ${page.offset+1}–${page.offset+page.events.length} 项` : '已记录前缀：接触 0 次';
    for(const event of page.events) {
      const button=document.createElement('button'),m=event.member;
      button.textContent=`tick ${event.tick} · ${m.group}/${m.batch}/${m.index} · episode ${event.episode}${event.continued?' 续':''}`
        +(manifest.scenario.companions?.length ? ` · UUID …${event.player.slice(-4)}` : '');
      button.dataset.contact=event.id;button.setAttribute('aria-pressed',String(detail?.event.id===event.id));
      button.addEventListener('click',()=>investigate(event.id).catch(contactError));$('replay-contacts').appendChild(button);
    }
    $('replay-prev').disabled=offset===0;$('replay-next').disabled=page.nextOffset===null;
    return structuredClone(page);
  } catch(e) {if(generation!==pageSerial||id!==run)throw new Error('STALE_REPLAY_READ');throw e;}
}
function showInvestigation() {
  const d=detail,c=d.contact,w=d.window,m=c.member;
  $('replay-investigation').hidden=false;
  $('replay-event-title').textContent=`接触 tick ${d.event.tick} · ${d.event.id}`;
  $('replay-window').textContent=`调查窗口 ${w.from}–${w.until} · 前 60 / 后 20 tick\n起点裁剪 ${w.clippedBefore} · 终点裁剪 ${w.clippedAfter}`;
  $('range').min=w.from;$('range').max=w.until;
  const gaps=d.availability.filter(a=>a.status!=='AVAILABLE');
  $('replay-contact-detail').textContent=`${manifest.scenario.owner}:${manifest.scenario.card} · ${manifest.runtimeVersion}\n程序 ${manifest.programHash}\n成员 ${m.group}/${m.batch}/${m.index} · ${c.profile}\n来源 ${d.source.classification} · ${d.source.status}\n玩家 ${c.player}\n位置/高度 ${vector(d.player.feet)}\n速度 ${vector(d.player.velocity)}\n半径 ${c.radius} 格 · damaging ${c.damaging}\nepisode ${c.episode} · ${c.continued?'连续接触':'首次接触'} · 命中机会 ${c.hitOpportunity}\n${d.volume}\n玩家 AABB 采样于 t；成员扫掠 t→t+1\n证据 ${d.reference.file}:${d.reference.tick} ${d.reference.field}`
    +(gaps.length?'\n投影缺项：'+gaps.map(g=>`${g.from}–${g.until} ${g.status}`).join('；'):'')
    +(d.issues.length?'\n关联记录缺项：'+d.issues.map(i=>`${i.file} ${i.code}`).join('；'):'');
  $('replay-source').textContent=json({tags:c.tags,mapping:d.source,totalSourceEvents:d.sourceTraceTotal,recentSourceEvents:d.sourceTrace});
  $('replay-volume').textContent=json({aabb:c.targetBox,radius:c.radius,point:c.point,segments:c.segments,damaging:c.damaging});
  const tbody=$('replay-inputs').tBodies[0];tbody.replaceChildren();
  for(const span of d.inputs) {
    const tr=document.createElement('tr'),time=document.createElement('td'),text=document.createElement('td'),button=document.createElement('button'),r=span.record;
    tr.dataset.from=span.from;tr.dataset.until=span.until;button.textContent=`${span.from}–${span.until}`;
    button.addEventListener('click',()=>{playing=false;void seek(span.from).catch(error);});time.appendChild(button);
    text.textContent=(r.script?`${r.script} · `:'')+inputText(r.input)+(r.origin==='MATCHED_REQUEST' ? `\n观察 ${r.observationTick} → 生效 ${r.effectiveTick}\n${r.controller} · ${r.requestId}\n${r.observationId}\n帧 ${r.frameId || '结构化诊断'}` : `\n${r.origin}`);
    text.style.whiteSpace='pre-wrap';tr.append(time,text);tbody.appendChild(tr);
  }
  const samples=d.observations;
  $('replay-sample-note').textContent=`已确认帧 ${samples.frames.length} 张；可见辅助采样 ${samples.samples.length} 次。\n预警按实际采样记录，成员关联为未提供；玩家眼位为记录重绘，PNG 附件为原始采图。\n${samples.samples.map(s=>`tick ${s.tick}：成员已观察 ${s.memberObserved} · 未关联预警 ${s.unassociatedWarnings}`).join('\n')}\n呈现待核对：${samples.renderingNotCovered.join(' / ')}`;
  $('replay-samples').replaceChildren();
  const selection=reviewReads.generation,id=run;
  for(const f of samples.frames) {
    const button=document.createElement('button'),saved=summary.images.find(i=>i.frame.frameId===f.frameId);
    button.textContent=`tick ${f.expectedTick} · ${saved?'原始 PNG':f.kind==='CAPTURED_PNG'?'已采图 / 附件未保存':'仅绘制确认'}`;
    button.addEventListener('click',async()=>{
      try {
        await seek(f.expectedTick);
        if(saved&&selection===reviewReads.generation&&id===run)await showImage(saved);
      } catch(e) {error(e);}
    });$('replay-samples').appendChild(button);
  }
  for(const b of $('replay-contacts').children)b.setAttribute('aria-pressed',String(b.dataset.contact===d.event.id));
}
async function showImage(capture) {
  const id=run,generation=reviewReads.generation;
  const response=await client.recording(id,`images/${capture.frame.captureHash}`);
  if(id!==run||generation!==reviewReads.generation)throw new Error('STALE_REPLAY_READ');
  $('replay-image').src=response.result.png;$('replay-image').hidden=false;
  $('replay-image').closest('details').open=true;
  $('replay-image-caption').textContent=`原始 PNG · tick ${capture.frame.expectedTick} · ${capture.frame.kind}`;
}
async function investigate(selector,options={}) {
  playing=false;$('play').textContent='▶';const token=reviewReads.begin(),id=run,frameSerial=++serial;
  let response;
  try { response=await client.recording(id,`contact/${selector}`); }
  catch(e) {if(!reviewReads.current(token)||frameSerial!==serial)throw new Error('STALE_REPLAY_READ');throw e;}
  if(!reviewReads.current(token)||frameSerial!==serial)throw new Error('STALE_REPLAY_READ');
  detail=response.result;
  $('replay-image').hidden=true;$('replay-image').removeAttribute('src');
  showInvestigation();
  await seek(options.tick ?? detail.event.tick);
  if(!reviewReads.current(token))throw new Error('STALE_REPLAY_READ');
  const camera=options.overlay&&(!options.camera||options.camera==='eyes')?'side':options.camera||'eyes';
  preset(camera);$('replay-overlay').checked=Boolean(options.overlay);applyOverlay();renderer.render(tick);show();
  return structuredClone(detail);
}
async function whole() {
  if(!summary?.projectionReplay)return;
  reviewReads.reset(run);detail=null;$('replay-investigation').hidden=true;$('replay-window').textContent='整轮记录';
  $('range').min=manifest.evidence.startTick;$('range').max=manifest.evidence.endTick;
  for(const b of $('replay-contacts').children)b.setAttribute('aria-pressed','false');
  await seek(tick);
}
async function verify() {
  if(verification)throw new Error('VERIFICATION_RUNNING');
  playing=false;
  const id=run,job=verification={run:id,id:null};
  try {
    let result=(await client.recording(id,'verify','POST',{})).result;
    job.id=result.verificationId;
    if(verification!==job||run!==id) {
      await client.recording(id,`verification/${job.id}`,'DELETE');return {status:'CANCELLED'};
    }
    while(!result.done && verification===job && run===id) {
      status(`校验中 ${result.verifiedTicks} / ${result.totalTicks} 个边界\n${result.scope}`);
      result=(await client.recording(id,`verification/${job.id}`,'POST',{expectedVerifiedTicks:result.verifiedTicks})).result;
    }
    if(verification!==job||run!==id)return {status:'CANCELLED'};
    status(`${result.status} · ${result.verifiedTicks} / ${result.totalTicks} 个边界\n${result.scope}${result.firstDifference ? '\n'+JSON.stringify(result.firstDifference) : ''}`);
    return result;
  } catch(e) {
    if(verification!==job||run!==id)return {status:'CANCELLED'};
    throw e;
  } finally {if(verification===job)verification=null;}
}
async function cancelVerification() {
  const job=verification;verification=null;
  if(job?.id)await client.recording(job.run,`verification/${job.id}`,'DELETE');
  status('校验已取消');
}
async function fork(checkpoint=$('replay-checkpoint').value,role=$('replay-role').value,navigate=true) {
  const response=await client.recording(run,'fork','POST',{checkpoint,role});
  const next=`?mode=playtest&card=${manifest.scenario.owner}:${manifest.scenario.card}&session=${response.sessionId}&inertia=${manifest.scenario.motion.inertia}`
    +`&players=${1+(manifest.scenario.companions?.length||0)}&bossPath=${manifest.scenario.bossPath||'STATIONARY'}`;
  if(navigate)location.href=next;
  return {...response,url:next};
}
async function load(id,options={}) {
  if(!/^[a-f0-9-]{36}$/.test(id))throw new Error('RUN_UUID_REQUIRED');
  playing=false;const generation=++serial,loading=++loadSerial;run=id;tick=0;summary=null;manifest=null;free=false;clearView();
  reviewReads.reset(id);pageSerial++;detail=null;page=null;cameraPreset='eyes';
  renderer.setDiagnostics(null);$('replay-overlay').checked=false;$('replay-overlay').disabled=true;
  $('replay-investigation').hidden=true;$('replay-contacts').replaceChildren();$('replay-window').textContent='';
  $('replay-contact-state').textContent='读取接触记录…';$('replay-prev').disabled=true;$('replay-next').disabled=true;
  $('play').textContent='▶';$('play').disabled=true;$('range').disabled=true;
  $('replay-fork').disabled=true;$('replay-verify').disabled=true;
  $('replay-image').hidden=true;$('replay-image').removeAttribute('src');
  if(verification)await cancelVerification();
  const response=await client.recording(id);
  if(generation!==serial||run!==id)throw new Error('STALE_REPLAY_READ');
  summary=response.result;manifest=summary.manifest;
  $('replay-run').value=id;$('title').textContent=`${manifest.scenario?.owner || '旧记录'}:${manifest.scenario?.card || ''} · 记录回放`;
  $('meta').textContent=`DIAGNOSTIC · ${manifest.recordingLevel} · ${(manifest.programHash || '').slice(0,16)}`;
  $('range').step=1;$('replay-checkpoint').replaceChildren();$('replay-images').replaceChildren();
  $('replay-fork').disabled=!summary.resimulationCompatible || !summary.checkpoints.length;
  $('replay-verify').disabled=!summary.projectionReplay;
  for(const c of summary.checkpoints) {
    const option=document.createElement('option');option.value=c.id;option.textContent=`tick ${c.tick} · ${c.id}`;$('replay-checkpoint').appendChild(option);
  }
  for(const capture of summary.images) {
    const button=document.createElement('button');button.textContent=`PNG · tick ${capture.frame.expectedTick}`;
    button.addEventListener('click',()=>showImage(capture).catch(error));$('replay-images').appendChild(button);
  }
  if(summary.projectionReplay) {
    $('range').disabled=false;$('play').disabled=false;$('range').min=manifest.evidence.startTick;$('range').max=manifest.evidence.endTick;
    $('replay-overlay').disabled=false;
    await seek(options.tick ?? manifest.evidence.startTick);
    const readRun=run;
    try { await loadContacts(); } catch(e) {contactError(e);}
    if(readRun!==run||loading!==loadSerial)throw new Error('STALE_REPLAY_READ');
    if(options.contact)await investigate(options.contact,options);
    else { preset(options.camera||'eyes');if(options.overlay){$('replay-overlay').checked=true;preset(options.camera==='eyes'||!options.camera?'side':options.camera);} }
  } else {
    $('range').disabled=true;$('play').disabled=true;
    status('旧观察记录 · 采图附件可读取\n逐 tick 投影与完整检查点：未记录\n重仿真：旧格式不兼容');
    $('replay-contact-state').textContent='旧格式：逐 tick 接触调查未记录';
  }
  if(summary.evidenceIssues?.length)status($('replay-state').textContent+'\n证据缺项：'+summary.evidenceIssues.map(i=>`${i.code} · ${i.field}`).join(', '));
  syncLink();
  return {run:id,projectionReplay:summary.projectionReplay,images:summary.images.length};
}
document.querySelectorAll('[data-preset]').forEach(b=>b.addEventListener('click',()=>preset(b.dataset.preset)));
$('range').addEventListener('input',()=>{playing=false;void seek($('range').value).catch(error);});
$('play').textContent='▶';$('play').addEventListener('click',()=>{playing=!playing;deadline=performance.now();$('play').textContent=playing?'❚❚':'▶';});
$('replay-load').addEventListener('click',()=>load($('replay-run').value.trim()).catch(error));
$('replay-verify').addEventListener('click',()=>verify().catch(error));
$('replay-cancel').addEventListener('click',()=>cancelVerification().catch(error));
$('replay-fork').addEventListener('click',()=>fork().catch(error));
$('replay-prev').addEventListener('click',()=>loadContacts(Math.max(0,page.offset-50)).catch(contactError));
$('replay-next').addEventListener('click',()=>loadContacts(page.nextOffset).catch(contactError));
$('replay-whole').addEventListener('click',()=>whole().catch(error));
$('replay-event-tick').addEventListener('click',()=>{playing=false;void seek(detail.event.tick).catch(error);});
$('replay-window-start').addEventListener('click',async()=>{
  playing=false;const token={run,generation:reviewReads.generation};
  try {
    await seek(detail.window.from);
    if(!reviewReads.current(token))return;
    playing=true;deadline=performance.now()+50/Number($('speed').value);$('play').textContent='❚❚';
  } catch(e) {error(e);}
});
$('replay-overlay').addEventListener('change',()=>{
  if($('replay-overlay').checked&&!free)preset('side');
  applyOverlay();if(row){renderer.render(tick);show();}
});
addEventListener('keydown',event=>{
  if(event.target instanceof HTMLInputElement||event.target instanceof HTMLSelectElement)return;
  if(event.code==='ArrowRight'||event.code==='ArrowLeft') {event.preventDefault();playing=false;void seek(tick+(event.code==='ArrowRight'?1:-1)).catch(error);}
  if(row&&['KeyW','KeyA','KeyS','KeyD','KeyQ','KeyE','ShiftLeft'].includes(event.code)){
    keys.add(event.code);if(!free)cameraPreset='side';free=true;show();event.preventDefault();
  }
});
addEventListener('keyup',event=>keys.delete(event.code));addEventListener('blur',()=>{keys.clear();playing=false;});
$('view').addEventListener('pointerdown',event=>$('view').setPointerCapture(event.pointerId));
$('view').addEventListener('pointermove',event=>{
  if(!event.buttons||!row)return;if(!free)cameraPreset='side';free=true;renderer.camera.rotation.y-=event.movementX*.0026;
  renderer.camera.rotation.x=Math.max(-1.5,Math.min(1.5,renderer.camera.rotation.x-event.movementY*.0026));
  show();
});
function animate(now) {
  const dt=Math.min(.1,(now-last)/1000);last=now;
  if(free&&row) {
    const forward=new THREE.Vector3();renderer.camera.getWorldDirection(forward);
    const right=new THREE.Vector3().crossVectors(forward,renderer.camera.up).normalize(),speed=dt*(keys.has('ShiftLeft')?28:9);
    for(const [key,axis,sign] of [['KeyW',forward,1],['KeyS',forward,-1],['KeyD',right,1],['KeyA',right,-1]])if(keys.has(key))renderer.camera.position.addScaledVector(axis,speed*sign);
    if(keys.has('KeyE'))renderer.camera.position.y+=speed;if(keys.has('KeyQ'))renderer.camera.position.y-=speed;
  }
  if(row)renderer.render(tick);
  if(playing&&!busy&&summary?.projectionReplay&&now>=deadline) {
    busy=true;deadline=now+50/Number($('speed').value);
    const range=bounds(),next=tick>=range.until ? ($('loop').checked ? range.from : tick) : tick+1;
    if(next===tick)playing=false;
    else void seek(next).catch(error).finally(()=>{busy=false;});
    if(next===tick)busy=false;
  }
  requestAnimationFrame(animate);
}
window.__replay=Object.freeze({version:1,seek,verify,load,fork:(checkpoint,role)=>fork(checkpoint,role,false),
  cancelVerification,contacts:loadContacts,investigate,whole,preset,
  state:()=>({run,tick,viewRole:'DIAGNOSTIC',originalRole:manifest?.scenario?.role,drawn:renderer.drawn,free,player:structuredClone(row && subject().player),
    contact:detail?.event.id,window:manifest?.evidence?bounds():null,overlayObjects:renderer.diagnostics.children.length})});
async function main() {
  await client.connect();requestAnimationFrame(animate);
  const link=parseReplayLink(location.search);if(link.run)await load(link.run,link);else status('填写运行编号，读取本地记录。');
}
main().catch(error);
