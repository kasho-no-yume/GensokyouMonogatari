import * as THREE from '../vendor/three.module.js';
import { PreviewRenderer } from '../renderer.js';
import { PlaytestClient } from './client.js';
import { PlaytestBridge } from './bridge.js';
import { HumanClock, humanInput, companionPreset } from './protocol.js';
import { replayLink } from './investigation.js';

const $=id=>document.getElementById(id);
const canvas=$('view'), renderer=new PreviewRenderer(canvas), client=new PlaytestClient();
renderer.renderer.setPixelRatio(1);
renderer.camera.rotation.order='YXZ';
const keys=new Set(),turn={yaw:0,pitch:0};
let capabilities,lang={},changing=false,clockTimer,last=performance.now(),freeYaw=0,freePitch=0,transfer=null;
const receipts=[];
let reviewTick;
const bridge=new PlaytestBridge(client,renderer,{state:showState,contacts:()=>{},control:changeControl,failure:failed});
const clock=new HumanClock(async()=>{
  if (!document.hasFocus() || document.hidden) return pause('human-focus-lost');
  const id=bridge.id;
  try { await bridge.humanStep(humanInput(keys,turn)); collectContacts(); }
  catch(error) { await failed(error,id); }
},pause);

function message(text) { $('live-status').textContent=text; }
function clearInput() { keys.clear(); turn.yaw=0; turn.pitch=0; }
function showState(o) {
  const p=o.player,v=p.velocity,h=o.hud || o;
  $('meta').textContent=`交互试玩 · ${o.role} · ${o.programHash.slice(0,16)} · ${o.calibration}`;
  $('player-state').textContent=`tick ${o.tick} · ${o.controller} · ${o.status} · epoch ${o.controlEpoch}\n`
    +`位置 ${[p.feet.x,p.feet.y,p.feet.z].map(n=>n.toFixed(3)).join(' / ')}\n`
    +`速度 ${[v.x,v.y,v.z].map(n=>n.toFixed(3)).join(' / ')}\n`
    +`域内 ${h.inArena ? '是' : '否'} · 接触 tick ${h.contactTicks} · 机会 ${h.hitOpportunities}\n${o.activeEvaluation}`;
  $('live-camera').disabled=o.role!=='DIAGNOSTIC'; $('live-overlay').disabled=o.role!=='DIAGNOSTIC';
  $('live-checkpoint').disabled=o.role!=='DIAGNOSTIC';
  message(`${bridge.free ? '诊断视角 · ' : '第一人称 · '}${o.status} / ${o.controller} · tick ${o.tick}${o.reason ? ' · '+o.reason : ''}`);
}
async function createRun() {
  if (changing) return;
  changing=true; clock.stop(); clearInput();
  try {
    if (bridge.id) await bridge.close();
    if (bridge.operation) await bridge.operation.catch(()=>{});
    if (!capabilities) capabilities=await client.connect();
    const [owner,card]=$('card-select').value.split(':');
    const response=await client.request('/sessions','POST',{version:1,owner,card:Number(card),role:$('live-role').value,
      priorKnowledge:$('live-prior').value,inertia:$('live-inertia').checked,evaluation:'restricted-v1',
      bossPath:$('live-path').value,companions:companionPreset(Number($('live-count').value))});
    const motion=capabilities.motionProfiles.find(p=>p.inertia===$('live-inertia').checked);
    bridge.attach(response.sessionId,response.result,motion,capabilities.syntheticPlayers.primary);
    receipts.length=0; $('contact-list').replaceChildren(); $('contact-review').hidden=true;
    $('live-overlay').checked=false;
    $('title').textContent=lang[capabilities.cards.find(c=>c.owner===owner && c.index===Number(card)).nameKey] || `${owner}:${card}`;
    $('static-link').href=`?card=${owner}:${card}`;
    history.replaceState(null,'',`?mode=playtest&card=${owner}:${card}&players=${$('live-count').value}&bossPath=${$('live-path').value}`);
    showState(response.result);
    await bridge.exclusive(()=>bridge.freshFrame());
  } catch(error) { await failed(error); }
  finally { changing=false; }
}
function changeControl(controller,reason='explicit-control') {
  if (transfer) return transfer;
  transfer=performControl(controller,reason).finally(()=>{transfer=null;});
  return transfer;
}
async function performControl(controller,reason) {
  if (!bridge.id) return;
  clock.stop(); clearInput();
  if (document.pointerLockElement && controller!=='HUMAN') document.exitPointerLock();
  bridge.free=false; $('live-camera').textContent='诊断自由相机';
  $('live-overlay').checked=false;
  const observation=await bridge.control(controller,reason);
  if (bridge.operation) await bridge.operation.catch(()=>{});
  await bridge.exclusive(()=>bridge.freshFrame());
  if (controller==='HUMAN' && observation.status==='ACTIVE') { canvas.focus(); clock.start(); }
  return bridge.observed();
}
async function pause(reason='human-pause') {
  clock.stop(); clearInput();
  if (!bridge.id || !['ACTIVE','PAUSED'].includes(bridge.observation.status)) return;
  try { return await changeControl('PAUSED',reason); }
  catch(error) { message(`已暂停本地输入 · ${error.code || error.message}`); }
}
async function failed(error,expectedId=bridge.id) {
  if (error.code==='STALE_SESSION' || expectedId!==bridge.id) return;
  clock.stop(); clearInput(); bridge.invalidate();
  if (bridge.id && ['ACTIVE','PAUSED'].includes(bridge.observation?.status)) {
    try { await bridge.control('PAUSED','bridge-or-transport-failure'); } catch { /* No scheduler can advance a disconnected authority. */ }
  }
  message(`已暂停 · ${error.code || error.message}。可重新采图或建立新运行。`);
}
async function toggleCamera() {
  if (bridge.observation?.role!=='DIAGNOSTIC') return;
  const wasFree=bridge.free;
  await changeControl('PAUSED',wasFree ? 'return-to-player-camera' : 'diagnostic-free-camera');
  if (!wasFree) {
    await client.session(bridge.id,'projection');
    bridge.free=true; bridge.invalidate();
    freeYaw=renderer.camera.rotation.y; freePitch=renderer.camera.rotation.x;
  }
  $('live-camera').textContent=bridge.free ? '回到玩家眼位' : '诊断自由相机'; showState(bridge.observation);
}
function collectContacts() {
  for (const row of bridge.contactSamples || []) {
    if (receipts.some(r=>r.tick===row.tick)) continue;
    receipts.push(row);
    const button=document.createElement('button'); button.textContent=`接触 tick ${row.tick}`;
    button.addEventListener('click',async()=>{
      await pause('contact-sample-review');
      const sample=row.after.image ? row.after : await bridge.capture();
      $('contact-caption').textContent=`接触 ${row.tick} · 实际采图 ${sample.frame.expectedTick}（前绘制 ${row.before.frame.expectedTick}）`;
       $('contact-image').src=sample.image; $('contact-review').hidden=false;
       reviewTick=row.tick;
      history.replaceState(null,'',`${location.pathname}${location.search}#contact=${row.tick}`);
    });
    $('contact-list').appendChild(button);
    if (receipts.length>32) { receipts.shift(); $('contact-list').firstElementChild?.remove(); }
  }
}
function resize() {
  const scale=Math.min(1,1280/innerWidth,720/innerHeight);
  renderer.resize(Math.max(1,Math.floor(innerWidth*scale)),Math.max(1,Math.floor(innerHeight*scale)));
  bridge.invalidate();
  if (clock.running) void pause('viewport-change');
}
function cameraFrame(now) {
  const dt=Math.min(.1,(now-last)/1000); last=now;
  if (bridge.free) {
    const forward=new THREE.Vector3(); renderer.camera.getWorldDirection(forward);
    const right=new THREE.Vector3().crossVectors(forward,renderer.camera.up).normalize();
    const speed=(keys.has('ShiftLeft') ? 28 : 9)*dt;
    for (const [key,axis,sign] of [['KeyW',forward,1],['KeyS',forward,-1],['KeyD',right,1],['KeyA',right,-1]])
      if (keys.has(key)) renderer.camera.position.addScaledVector(axis,speed*sign);
    if (keys.has('KeyE')) renderer.camera.position.y+=speed;
    if (keys.has('KeyQ')) renderer.camera.position.y-=speed;
  }
  // A completed step can arrive before its render packet. Continue showing that packet's
  // own boundary until the explicit bridge installs the next one; never sample it at a new tick.
  if (renderer.card?.live) renderer.render(renderer.card.authorityTick);
  requestAnimationFrame(cameraFrame);
}
const motionKeys=new Set(['KeyW','KeyA','KeyS','KeyD','KeyQ','KeyE','Space','ShiftLeft','ShiftRight','ControlLeft','ControlRight','ArrowLeft','ArrowRight','ArrowUp','ArrowDown']);
addEventListener('keydown',event=>{
  if (event.code==='Escape') { void pause('escape'); return; }
  if (event.target instanceof HTMLInputElement || event.target instanceof HTMLSelectElement) return;
  if (motionKeys.has(event.code) && (clock.running || bridge.free)) { keys.add(event.code); event.preventDefault(); }
});
addEventListener('keyup',event=>keys.delete(event.code));
canvas.addEventListener('pointerdown',event=>{
  canvas.focus();
  if (clock.running) canvas.requestPointerLock()?.catch(()=>{});
  if (bridge.free) canvas.setPointerCapture(event.pointerId);
});
canvas.addEventListener('pointermove',event=>{
  if (clock.running && document.pointerLockElement===canvas) {
    turn.yaw+=event.movementX*.15; turn.pitch+=event.movementY*.15;
  } else if (bridge.free && event.buttons) {
    freeYaw-=event.movementX*.0026; freePitch=Math.max(-1.5,Math.min(1.5,freePitch-event.movementY*.0026));
    renderer.camera.rotation.set(freePitch,freeYaw,0);
  }
});
document.addEventListener('pointerlockchange',()=>{ if (clock.running && document.pointerLockElement!==canvas) void pause('pointer-lock-released'); });
addEventListener('blur',()=>{ clearInput(); if (clock.running) void pause('human-focus-lost'); });
document.addEventListener('visibilitychange',()=>{ clearInput(); if (clock.running && document.hidden) void pause('human-page-hidden'); });
canvas.addEventListener('webglcontextlost',event=>{ event.preventDefault(); void pause('webgl-context-lost'); bridge.invalidate(); });
addEventListener('resize',resize);
addEventListener('pagehide',()=>{ clock.stop(); clearInput(); void bridge.close(true).catch(()=>{}); });
$('live-create').addEventListener('click',createRun);
$('card-select').addEventListener('change',createRun);
$('live-role').addEventListener('change',createRun);
$('live-path').addEventListener('change',createRun);
$('live-count').addEventListener('change',createRun);
$('live-human').addEventListener('click',()=>changeControl('HUMAN','human-takeover').catch(failed));
$('live-ai').addEventListener('click',()=>changeControl('AI','return-to-ai').catch(failed));
$('live-pause').addEventListener('click',()=>pause('human-pause'));
$('live-frame').addEventListener('click',()=>bridge.exclusive(()=>bridge.freshFrame()).catch(failed));
$('live-camera').addEventListener('click',()=>toggleCamera().catch(failed));
$('live-overlay').addEventListener('change',async()=>{
  if (bridge.observation?.role!=='DIAGNOSTIC') return;
  const enabled=$('live-overlay').checked;
  try {
    if (enabled && !bridge.free) await toggleCamera();
    const result=await client.session(bridge.id,'projection');
    $('live-overlay').checked=enabled;
    renderer.setDiagnostics(enabled ? bridge.observation.aabb : null,result.collision);
  }
  catch(error) { await failed(error); }
});
$('contact-close').addEventListener('click',()=>{ $('contact-review').hidden=true; });
$('contact-investigate').addEventListener('click',async()=>{
  try {
    await pause('seal-for-contact-investigation');const id=bridge.id;await bridge.close();
    location.href=replayLink(id,{contact:`t${reviewTick}`});
  } catch(error) {await failed(error);}
});
$('live-checkpoint').addEventListener('click',async()=>{
  try {
    await pause('save-checkpoint');const o=bridge.observation;
    const saved=await client.session(bridge.id,'checkpoint','POST',{expectedTick:o.tick,controlEpoch:o.controlEpoch});
    message(`已保存检查点 ${saved.result.id} · tick ${saved.result.tick}`);
  } catch(error) { await failed(error); }
});
$('live-replay').addEventListener('click',async()=>{
  try {
    await pause('seal-for-replay');const id=bridge.id;await bridge.close();location.href=`?mode=replay&run=${id}`;
  } catch(error) { await failed(error); }
});

window.__playtest=bridge.publicAPI();
// The static hook (including getCard and raw renderer handles) is never installed in interactive mode.
async function main() {
  resize(); requestAnimationFrame(cameraFrame);
  clockTimer=setInterval(()=>{ if (clock.running && !bridge.busy) void clock.pulse(); collectContacts(); },10);
  try {
    capabilities=await client.connect();
    const langResponse=await fetch('/src/main/resources/assets/gensokyou/lang/zh_cn.json');
    if (langResponse.ok) lang=await langResponse.json();
    for (const c of capabilities.cards) {
      const option=document.createElement('option'); option.value=`${c.owner}:${c.index}`;
      option.textContent=`${lang[c.nameKey] || c.nameKey} · ${c.owner}:${c.index}`; $('card-select').appendChild(option);
    }
    const requested=new URLSearchParams(location.search).get('card');
    if (capabilities.cards.some(c=>`${c.owner}:${c.index}`===requested)) $('card-select').value=requested;
    const params=new URLSearchParams(location.search),adopted=params.get('session');
    if(params.has('players')) $('live-count').value=params.get('players');
    if(params.has('bossPath')) $('live-path').value=params.get('bossPath');
    if(!$('live-count').value||!$('live-path').value) throw new Error('INVALID_SCENARIO');
    if(adopted) {
      if(!/^[a-f0-9-]{36}$/.test(adopted))throw new Error('SESSION_UUID_REQUIRED');
      const response=await client.session(adopted,'observation');
      $('live-role').value=response.result.role;$('live-prior').value=response.result.priorKnowledge;
      $('live-inertia').checked=params.get('inertia')!=='false';
      const motion=capabilities.motionProfiles.find(p=>p.inertia===$('live-inertia').checked);
      bridge.attach(adopted,response.result,motion,capabilities.syntheticPlayers.primary);showState(response.result);
      $('title').textContent=`${$('card-select').value} · 复盘分支`;
      await bridge.exclusive(()=>bridge.freshFrame());
    } else await createRun();
  } catch(error) { message(`交互服务不可用 · ${error.code || error.message}。启动 wrapper runDanmakuPlaytest 与 Python --playtest 后刷新。`); }
}
main();
