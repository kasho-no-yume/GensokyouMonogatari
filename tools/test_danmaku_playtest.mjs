import test from 'node:test';
import assert from 'node:assert/strict';
import { FrameGuard,HumanClock,humanInput,visibleObservation,companionPreset } from '../preview/playtest/protocol.js';
import { LiveProjectionSource,StaticProjectionSource,liveCounts } from '../preview/projection-source.js';
import { PlaytestBridge } from '../preview/playtest/bridge.js';
import { PlaytestClient } from '../preview/playtest/client.js';
import { readFile } from 'node:fs/promises';
import { canonical,digest,expandRows,resolvePlan,validatePlan,classifyPrefix,denominator,MatrixQueue } from '../preview/playtest/matrix-plan.js';
import {replayLink,parseReplayLink,replayBounds,contactOverlay,ReviewReads} from '../preview/playtest/investigation.js';

const frozenMatrix=JSON.parse(await readFile(new URL('./data/danmaku_playtest_matrix.json',import.meta.url),'utf8'));
const frozenEvaluation=JSON.parse(await readFile(new URL('./data/danmaku_playtest_evaluation.json',import.meta.url),'utf8'));
test('synthetic roster presets match the frozen M4 scene and are fresh per run',async()=>{
  const plan=JSON.parse(await readFile(new URL('./data/danmaku_playtest_party.json',import.meta.url),'utf8'));
  for(const n of [1,2,5])assert.deepEqual(companionPreset(n),plan.companions.slice(0,n-1));
  assert.throws(()=>companionPreset(3),/INVALID_SCENARIO/);
  companionPreset(5)[0].initial.feet.y=1;
  assert.equal(companionPreset(2)[0].initial.feet.y,80);
});
function matrixCapabilities(){return {version:1,matrixBindingVersion:1,runtimeVersion:frozenMatrix.pilot.runtimeVersion,evidenceCodeHash:'a'.repeat(64),
  cards:[{owner:frozenMatrix.pilot.owner,index:frozenMatrix.pilot.card,programHash:frozenMatrix.pilot.programHash,cycleTicks:192,maxLifetimeTicks:66}],
  strategies:{routes:['stationary','straight','orbit','vertical','radial','boss_back'],adaptive:['local_2m','visible_reactive'],diagnostic:['personal_only']},
  motionProfiles:[true,false].map(inertia=>({id:'inertia-'+inertia,inertia,calibration:'CALIBRATED_OPEN_AIR_V1'})),
  evaluationProfiles:[2,4,6].map(reactionTicks=>({profile:{id:reactionTicks===4?'restricted-v1':`restricted-latency${reactionTicks}-v1`,reactionTicks,minimumHoldTicks:4,maximumHoldTicks:20}})),
  limits:{runTicks:12000,requests:512,stepTicks:40},runtimeLimits:{liveMembers:10000}};}

const o={tick:8,controlEpoch:1,observationId:'a:1:8',projectionRevision:7};
const viewport={width:960,height:540,fov:70};
const frame={sessionId:'a',expectedTick:8,controlEpoch:1,observationId:'a:1:8',projectionRevision:7,...viewport,frameId:'one'};

test('frame binding rejects other sessions, old ticks/revisions/epochs and changed viewport',()=>{
  const guard=new FrameGuard();guard.accept(frame,'a',o,viewport);
  assert.equal(guard.require('a',o,viewport).frameId,'one');
  for (const [id,observation,v] of [['b',o,viewport],['a',{...o,tick:9},viewport],['a',{...o,projectionRevision:8},viewport],
    ['a',{...o,controlEpoch:2},viewport],['a',o,{...viewport,width:1280}]])
    assert.throws(()=>guard.require(id,observation,v),{code:'FRAME_REQUIRED'});
  guard.invalidate();assert.throws(()=>guard.require('a',o,viewport));
});

test('human clock is 20 TPS, never catches up or skips boundaries and pauses on backlog',async()=>{
  let ticks=0,now=0;const pauses=[];
  const clock=new HumanClock(async()=>ticks++,async why=>pauses.push(why),()=>now);
  clock.start();await clock.pulse(49);assert.equal(ticks,0);
  for (now=50;now<=500;now+=50) await clock.pulse();
  assert.equal(ticks,10);await clock.pulse(900);assert.equal(ticks,10);assert.deepEqual(pauses,['human-backlog']);
  assert.equal(clock.running,false);await clock.pulse(1000);assert.equal(ticks,10);
});

test('held keys and mouse turn generate bounded Minecraft axes, then clear to neutral',()=>{
  const keys=new Set(['KeyW','KeyD','Space','ControlLeft']);const turn={yaw:100,pitch:-100};
  assert.deepEqual(humanInput(keys,turn),{forward:1,right:1,up:1,sprint:true,yawRate:18,pitchRate:-18});
  keys.clear();assert.deepEqual(humanInput(keys,turn),{forward:0,right:0,up:0,sprint:false,yawRate:0,pitchRate:0});
});

test('structured visible assist is role gated, exact allowlist and only eight sampled frames',()=>{
  const capture={visibility:'GPU_NEAREST_FRAGMENT_PROXY_V1',limitations:['sampled-frames-only'],
    primitives:[{token:'opaque',kind:'body',position:[0,1,2],screen:{pixels:10},alpha:.376,brightness:1,visualHalf:.2,
      future:[100,200,300],tags:['personal'],damaging:false,memberId:123}]};
  assert.deepEqual(visibleObservation('PLAYER_VIEW',capture,[],frame),{});
  const history=[];let result;
  for(let i=0;i<12;i++) result=visibleObservation('VISIBLE_ASSIST',capture,history,{...frame,frameId:'f'+i,expectedTick:i*8});
  assert.equal(result.visibleAssist.history.length,8);
  for(const forbidden of ['future','tags','damaging','memberId']) assert.ok(!JSON.stringify(result).includes(forbidden));
  assert.equal(result.visibleAssist.primitives[0].alpha,.376);
  assert.equal(result.visibleAssist.sampledFramesOnly,true);
});

test('live source uses exactly one authoritative sample including invisible and hidden fields',()=>{
  const member={visible:true,age:30,sample:[80,1,2,3,.376,1,2,12,0,0,1]};
  const source=new LiveProjectionSource({authorityTick:80,members:[member],warnings:[{src:[1,2,3]}]});
  assert.deepEqual(source.sample(member,80),member.sample);assert.equal(source.age(member),30);
  assert.equal(source.sample({...member,visible:false},80),null);
  assert.throws(()=>source.sample(member,81),/LIVE_BOUNDARY_MISMATCH/);
  assert.equal(source.card.warnings[0].until,81);
});

test('static interpolation and live count curves preserve their existing sampled intervals',()=>{
  const card={ticks:10,members:[{born:2,s:[[2,0,0,0,1,1,1],[4,2,4,6,.5,1,2]]}]};
  const source=new StaticProjectionSource(card);
  assert.deepEqual([...source.sample(card.members[0],3)].slice(0,7),[3,1,2,3,.75,1,1.5]);
  assert.equal(source.sample(card.members[0],1),null);
  assert.deepEqual([...liveCounts(card)],[0,0,1,1,1,0,0,0,0,0,0]);
});

function mockBridge(role='PLAYER_VIEW') {
  let current={version:1,tick:0,controlEpoch:1,observationId:'mock:1:0',projectionRevision:1,
    controller:'AI',status:'ACTIVE',role,calibration:'EXPERIMENTAL',activeEvaluation:'restricted-v1',priorKnowledge:'FAMILIAR_SCORE',
    player:{feet:{x:0,y:80,z:14},velocity:{x:0,y:0,z:0},yaw:180,pitch:0},hud:{inArena:true,contactTicks:0,hitOpportunities:0}};
  const client={steps:0,async session(id,operation,method,request) {
    if (operation==='observation') return {result:structuredClone(current)};
    if (operation==='render') return {result:{authorityTick:current.tick,observationId:current.observationId,projectionRevision:current.projectionRevision}};
    if (operation==='frame') { current={...current,frame:request}; return {result:structuredClone(current)}; }
    if (operation==='control') {
      current={...current,controller:request.controller,controlEpoch:current.controlEpoch+1,frame:null,
        observationId:`mock:${current.controlEpoch+1}:${current.tick}`};
      return {result:structuredClone(current)};
    }
    if (operation==='step') {
      client.steps++;
      const start=current.tick;
      const count=request.controller==='HUMAN' ? 1 : request.holdTicks+4;
      const next={...current,tick:start+count,projectionRevision:current.projectionRevision+1,
        observationId:`mock:${current.controlEpoch}:${start+count}`,frame:null};
      if (client.beforeStep) await client.beforeStep();
      // In a real interrupted step the old response can arrive after control has changed.
      if (next.controlEpoch===current.controlEpoch) current=next;
      return {result:{observation:structuredClone(next),contacts:[{kind:'CONTACT',tick:next.tick,hitOpportunity:true},
        {kind:'CONTACT',tick:next.tick,hitOpportunity:false}],advancedTicks:count,inputEffectiveTick:start+5}};
    }
    return {};
  }};
  const renderer={textureLoads:[],renderer:{domElement:{width:960,height:540},getContext:()=>({isContextLost:()=>false,finish:()=>{}})},
    camera:{position:{set:()=>{}},rotation:{set:()=>{}}},setLive:()=>{},setDiagnostics:()=>{},render:()=>{},
    captureFrame:async()=>({png:'data:image/png;base64,AA==',width:960,height:540,primitives:[],limitations:[],visibility:'GPU_NEAREST_FRAGMENT_PROXY_V1'})};
  const bridge=new PlaytestBridge(client,renderer,{state:()=>{},contacts:()=>{},control:()=>{}});
  bridge.attach('mock',structuredClone(current),{eyeHeight:1.62});
  return {bridge,client,renderer};
}

test('bridge explicitly renders/confirms/captures and exposes no raw projection hook',async()=>{
  const {bridge,client}=mockBridge();
  const frame=await bridge.render();
  await assert.rejects(bridge.observe(),{code:'FRAME_NOT_CONFIRMED'});
  await bridge.confirm(frame);
  const before=await bridge.capture();assert.ok(before.image.startsWith('data:image/png;'));
  assert.equal(frame.kind,'CAPTURED_PNG');
  const api=bridge.publicAPI();assert.equal(api.renderer,undefined);assert.equal(api.getCard,undefined);
  const result=await api.step({input:{right:1},holdTicks:4});
  assert.equal(client.steps,1);assert.equal(result.observation.tick,8);assert.equal(result.frame.expectedTick,8);
  assert.equal(bridge.contactSamples.length,1);assert.equal(bridge.contactSamples[0].rawContacts,2);
  assert.equal(bridge.contactSamples[0].hitOpportunity,true);
});

test('rejected foreign or stale frame does not poison the current valid frame',async()=>{
  const {bridge,client}=mockBridge();await bridge.exclusive(()=>bridge.freshFrame());
  const first=await bridge.capture();
  await assert.rejects(bridge.step({frame:{...first.frame,sessionId:'other'}}),{code:'STALE_FRAME'});
  assert.equal(client.steps,0);
  const next=await bridge.step({holdTicks:4});assert.equal(next.observation.tick,8);
  await assert.rejects(bridge.step({frame:first.frame}),{code:'STALE_FRAME'});assert.equal(client.steps,1);
});

test('player camera samples omit peer-only diagnostic hits and restricted roles cannot read the roster',async()=>{
  const {bridge,client}=mockBridge();
  await assert.rejects(bridge.publicAPI().participants(),{code:'ROLE_REQUIRED'});
  bridge.primaryId='main';
  const session=client.session.bind(client);
  client.session=async(...args)=>{
    const r=await session(...args);
    if(args[1]==='step')r.result.contacts.push({kind:'CONTACT',tick:1,player:'peer'});
    return r;
  };
  await bridge.exclusive(()=>bridge.freshFrame());
  const result=await bridge.step({input:{},holdTicks:4});
  assert.equal(result.contacts.length,3);
  assert.deepEqual(bridge.publicAPI().contacts().map(c=>c.tick),[8]);
});

test('in-flight AI response cannot install a frame after manual control transfer',async()=>{
  const {bridge,client}=mockBridge();await bridge.exclusive(()=>bridge.freshFrame());
  let release,started;
  const entered=new Promise(resolve=>{started=resolve;});
  client.beforeStep=()=>{started();return new Promise(resolve=>{release=resolve;});};
  const pending=bridge.step({holdTicks:20});
  const rejected=assert.rejects(pending,{code:'STALE_SESSION'});
  await entered;await bridge.control('HUMAN','human-takeover');release();await rejected;
  assert.equal(bridge.observation.controller,'HUMAN');assert.equal(bridge.observation.controlEpoch,2);
  assert.equal(bridge.confirmed,null);
});

test('human realtime confirms rendered frames without masquerading as captured AI samples',async()=>{
  const {bridge}=mockBridge();await bridge.exclusive(()=>bridge.freshFrame());
  await bridge.control('HUMAN');await bridge.exclusive(()=>bridge.freshFrame());
  const human=await bridge.humanStep({forward:1});
  assert.equal(human.frame.kind,'RENDERED_HUMAN');assert.equal(human.frame.captureHash,'');assert.equal(human.image,null);
  const captured=await bridge.capture();assert.equal(captured.frame.kind,'CAPTURED_PNG');assert.ok(captured.image);
  await bridge.control('AI');await assert.rejects(bridge.step(),{code:'FRAME_REQUIRED'});
});

test('transport/render failures report to the UI while invalid actions remain atomic rejections',async()=>{
  const {bridge,client}=mockBridge();await bridge.exclusive(()=>bridge.freshFrame());
  const failures=[];bridge.callbacks.failure=async(error,id)=>failures.push({code:error.code,id});
  const api=bridge.publicAPI();
  await assert.rejects(api.step({frame:{...bridge.guard.frame,sessionId:'other'}}),{code:'STALE_FRAME'});
  assert.equal(failures.length,0);
  client.session=async()=>{const e=new Error('disconnected');e.code='PLAYTEST_DISCONNECTED';throw e;};
  await assert.rejects(api.step({holdTicks:4}),{code:'PLAYTEST_DISCONNECTED'});
  assert.deepEqual(failures,[{code:'PLAYTEST_DISCONNECTED',id:'mock'}]);
});

for (const code of ['STALE_CONTROL','PLAYTEST_DISCONNECTED']) test(`old-controller ${code} is discarded without pausing the new controller`,async()=>{
  const {bridge,client}=mockBridge();await bridge.exclusive(()=>bridge.freshFrame());
  const failures=[];bridge.callbacks.failure=async error=>failures.push(error.code);
  let reject,entered;const started=new Promise(resolve=>{entered=resolve;});
  client.beforeStep=()=>{entered();return new Promise((_,fail)=>{reject=fail;});};
  const pending=bridge.publicAPI().step({holdTicks:20});const rejected=assert.rejects(pending,{code:'STALE_SESSION'});
  await started;await bridge.control('HUMAN');
  const e=new Error('delayed old-controller response');e.code=code;reject(e);await rejected;
  assert.equal(bridge.observation.controller,'HUMAN');
  assert.equal(bridge.observation.controlEpoch,2);
  assert.equal(bridge.confirmed,null);assert.deepEqual(failures,[]);
});

test('archive reads explicitly declare diagnostic provenance while normal session calls keep their role boundary',async()=>{
  const original=globalThis.fetch,calls=[];
  globalThis.fetch=async(url,options)=>{
    calls.push({url,headers:options.headers});
    return new Response(JSON.stringify(url.endsWith('/connection') ? {token:'local-test-capability'} : {version:1}),
      {headers:{'Content-Type':'application/json'}});
  };
  try {
    const client=new PlaytestClient();await client.connect();
    await client.recording('example-run','frames/4');await client.session('example-session','observation');
    assert.equal(calls.at(-2).headers['X-Playtest-Role'],'DIAGNOSTIC');
    assert.equal(calls.at(-1).headers['X-Playtest-Role'],undefined);
  } finally { globalThis.fetch=original; }
});

test('reference routes bind advice to the captured frame and execute through the normal delayed step',async()=>{
  const {bridge,client}=mockBridge();await bridge.exclusive(()=>bridge.freshFrame());
  const current=bridge.guard.frame,session=client.session;let request;
  client.session=async(id,operation,method,value)=>{
    if(operation==='advice') {
      request=value;
      return {result:{strategy:value.strategy,input:{right:1},holdTicks:4,selected:2,
        candidates:[{},{},{}],scope:'OWN_STATE_ROUTE_FOLLOWING_V1',reason:'finite legal inputs'}};
    }
    return session(id,operation,method,value);
  };
  const result=await bridge.publicAPI().referenceStep({version:1,kind:'straight'});
  assert.equal(request.frameId,current.frameId);
  assert.equal(request.expectedTick,0);assert.equal(request.controlEpoch,1);
  assert.equal(result.observation.tick,8);assert.equal(client.steps,1);
  assert.equal(result.reference.candidateCount,3);assert.equal(result.reference.selected,2);
});

test('late reference advice is discarded after human takeover before any stale action is submitted',async()=>{
  const {bridge,client}=mockBridge();await bridge.exclusive(()=>bridge.freshFrame());
  const session=client.session;let release,entered;const started=new Promise(r=>entered=r);
  client.session=async(id,operation,method,value)=>{
    if(operation==='advice') {entered();await new Promise(r=>release=r);return {result:{}};}
    return session(id,operation,method,value);
  };
  const pending=bridge.publicAPI().referenceStep({version:1,kind:'stationary'});
  const rejected=assert.rejects(pending,{code:'STALE_SESSION'});
  await started;await bridge.control('HUMAN');release();await rejected;
  assert.equal(client.steps,0);assert.equal(bridge.observation.controller,'HUMAN');
});

test('visible reference advice sends only current and earlier sampled allowlisted primitives',async()=>{
  const {bridge,client,renderer}=mockBridge('VISIBLE_ASSIST');
  renderer.captureFrame=async()=>({png:'data:image/png;base64,AA==',width:960,height:540,
    visibility:'GPU_NEAREST_FRAGMENT_PROXY_V1',limitations:[],primitives:[{token:'visible',kind:'body',
      position:[0,80,8],visualHalf:.2,screen:{pixels:2},future:[100,200],tags:['personal'],memberId:'private'}]});
  await bridge.exclusive(()=>bridge.freshFrame());
  const session=client.session,requests=[];
  client.session=async(id,operation,method,value)=>{
    if(operation==='advice') {
      requests.push(value);
      return {result:{strategy:value.strategy,input:{right:1},holdTicks:4,selected:1,candidates:[{},{}],
        scope:'SAMPLED_VISUAL_PROXY_LINEAR_HISTORY_V1',reason:'sampled linear history'}};
    }
    return session(id,operation,method,value);
  };
  await bridge.publicAPI().referenceStep({version:1,kind:'local_2m'});
  await bridge.publicAPI().referenceStep({version:1,kind:'visible_reactive'});
  assert.equal(requests[0].perception.previous,undefined);
  assert.equal(requests[1].perception.current.tick,8);assert.equal(requests[1].perception.previous.tick,0);
  for(const key of ['future','tags','memberId','screen'])assert.ok(!JSON.stringify(requests).includes(key));
  assert.equal(client.steps,2);
});

test('reference perception budget is explicit and never truncates threats or advances on rejection',async()=>{
  const {bridge,client,renderer}=mockBridge('VISIBLE_ASSIST');
  renderer.captureFrame=async()=>({png:'data:image/png;base64,AA==',width:960,height:540,
    visibility:'GPU_NEAREST_FRAGMENT_PROXY_V1',limitations:[],primitives:Array.from({length:129},(_,i)=>({token:'p'+i,
      kind:'body',position:[0,80,8],visualHalf:.2,screen:{pixels:1}}))});
  await bridge.exclusive(()=>bridge.freshFrame());
  await assert.rejects(bridge.publicAPI().referenceStep({version:1,kind:'visible_reactive'}),{code:'CONTROLLER_OBSERVATION_BUDGET'});
  assert.equal(client.steps,0);assert.equal(bridge.observation.tick,0);
});

test('personal-only advice is diagnostic, uses no visible payload and follows the ordinary delayed action',async()=>{
  for(const role of ['PLAYER_VIEW','VISIBLE_ASSIST']) {
    const {bridge,client}=mockBridge(role);await bridge.exclusive(()=>bridge.freshFrame());
    await assert.rejects(bridge.publicAPI().referenceStep({version:1,kind:'personal_only'}),{code:'ROLE_REQUIRED'});
    assert.equal(client.steps,0);assert.equal(bridge.observation.tick,0);
  }
  const {bridge,client}=mockBridge('DIAGNOSTIC');await bridge.exclusive(()=>bridge.freshFrame());
  const session=client.session;let request;
  client.session=async(id,operation,method,value)=>{
    if(operation==='advice') {
      request=value;
      return {result:{strategy:value.strategy,input:{right:1},holdTicks:4,selected:1,candidates:[{},{}],
        scope:'DIAGNOSTIC_REVIEWED_PERSONAL_CURRENT_V1',reason:'reviewed label assistance'}};
    }
    return session(id,operation,method,value);
  };
  const after=await bridge.publicAPI().referenceStep({version:1,kind:'personal_only'});
  assert.equal(request.perception,undefined);assert.equal(after.observation.tick,8);assert.equal(client.steps,1);
  assert.equal(after.reference.scope,'DIAGNOSTIC_REVIEWED_PERSONAL_CURRENT_V1');
});

test('frozen plan has ten smoke cases and twenty-four long cases with complete sensitivity denominators',async()=>{
  const plan=await resolvePlan(frozenMatrix,frozenEvaluation,matrixCapabilities());
  assert.equal(plan.rows.length,34);assert.equal(plan.rows.filter(r=>r.suite==='SMOKE').length,10);
  assert.equal(plan.rows.filter(r=>r.suite==='STANDARD').length,24);assert.equal(plan.minimumLongTicks,642);
  for(const kind of ['orbit','visible_reactive']){
    const rows=plan.rows.filter(r=>r.suite==='STANDARD'&&r.strategy.kind===kind&&r.cohorts.includes('SENSITIVITY'));
    assert.equal(rows.length,6);assert.equal(new Set(rows.map(r=>r.create.inertia+':'+r.create.evaluation)).size,6);
  }
  for(const row of plan.rows){
    const profile=plan.native.evaluationProfiles.find(p=>p.profile.id===row.create.evaluation).profile;
    assert.equal(row.deadlineTick%(profile.reactionTicks+row.strategy.holdTicks),0);
    assert.ok(row.deadlineTick/(profile.reactionTicks+row.strategy.holdTicks)<=plan.native.limits.requests);
    if(row.suite==='STANDARD')assert.ok(row.deadlineTick>=3*plan.native.card.cycleTicks+plan.native.card.maxLifetimeTicks);
    assert.deepEqual(row.create.initial.velocity,{x:0,y:0,z:0});assert.equal(row.create.initial.pitch,0);
    assert.equal(row.create.role,row.strategy.kind==='personal_only'?'DIAGNOSTIC':'VISIBLE_ASSIST');
  }
  assert.equal(plan.config.coverage.independentProgramRealizations,1);
  assert.deepEqual(denominator(plan.rows.map(r=>({completion:'MISSING'}))),{planned:34,completed:0,invalid:0,incomplete:0,missing:34,running:0});
});

test('holdout starts and directions are distinct, frozen and scheduled after primary and sensitivity',async()=>{
  const plan=await resolvePlan(frozenMatrix,frozenEvaluation,matrixCapabilities());
  const holdout=plan.rows.filter(r=>r.cohorts.includes('HOLDOUT'));assert.equal(holdout.length,4);
  assert.ok(plan.rows.slice(-4).every(r=>r.cohorts.includes('HOLDOUT')));
  for(const row of holdout){assert.deepEqual(row.create.initial.feet,{x:10,y:84,z:0});assert.equal(row.create.initial.yaw,90);
    assert.equal(row.strategy.phase,90);assert.equal(row.strategy.direction,-1);assert.equal(row.strategy.radius,10);}
  assert.ok(Object.isFrozen(plan.rows[0].strategy));
  assert.throws(()=>{plan.rows[0].strategy.speed=.9;},TypeError);
  const repeated=await resolvePlan(structuredClone(frozenMatrix),structuredClone(frozenEvaluation),matrixCapabilities());
  assert.equal(plan.planHash,repeated.planHash);assert.equal(await digest({b:2,a:1}),await digest({a:1,b:2}));
  assert.equal(canonical({value:-0}),'\u007b"value":0\u007d');
});

test('plan rejects changed pilot, insufficient tail, uncalibrated motion and native quota overruns before creation',async()=>{
  for(const alter of [c=>{c.cards[0].programHash='b'.repeat(64);},c=>{c.cards[0].maxLifetimeTicks=900;},
    c=>{c.motionProfiles[1].calibration='EXPERIMENTAL';},c=>{c.limits.requests=1;}]){
    const caps=matrixCapabilities();alter(caps);await assert.rejects(resolvePlan(frozenMatrix,frozenEvaluation,caps));
  }
  const config=structuredClone(frozenMatrix);config.players=2;assert.throws(()=>expandRows(config),{code:'INVALID_MATRIX'});
});

test('matrix execution keeps contact, invalid, incomplete and missing runs in the planned denominator',async()=>{
  const plan=await resolvePlan(frozenMatrix,frozenEvaluation,matrixCapabilities());let executed=0;
  const queue=new MatrixQueue(plan,async()=>[{completion:'COMPLETED',contactTicks:100},{completion:'INVALID',reason:'outside-airborne-motion-profile'},
    {completion:'INCOMPLETE',reason:'record-byte-budget'}][executed++]);
  await queue.next();await queue.next();const status=await queue.next();
  assert.deepEqual(status.denominator,{planned:34,completed:1,invalid:1,incomplete:1,missing:31,running:0});
  status.rows[0].completion='MISSING';assert.equal(queue.status().denominator.completed,1);
  assert.equal(classifyPrefix(720,{observation:{tick:720,status:'CLOSED'},completeReplay:true,evidence:{sealed:true}}),'COMPLETED');
  assert.equal(classifyPrefix(720,{observation:{tick:720,status:'INVALID'},completeReplay:false,evidence:{sealed:true}}),'INVALID');
  assert.equal(classifyPrefix(720,{observation:{tick:128,status:'CLOSED'},completeReplay:true,evidence:{sealed:true}}),'INCOMPLETE');
  assert.equal(classifyPrefix(720,{observation:{tick:720,status:'CLOSED'},completeReplay:false,evidence:{sealed:true}}),'INCOMPLETE');
});

test('matrix queue is single-writer, locks holdout and preserves failed executions',async()=>{
  const plan=await resolvePlan(frozenMatrix,frozenEvaluation,matrixCapabilities());let release,entered;
  const started=new Promise(resolve=>{entered=resolve;});
  const queue=new MatrixQueue(plan,async()=>{entered();await new Promise(resolve=>{release=resolve;});return {completion:'COMPLETED'};});
  const pending=queue.next();await started;await assert.rejects(queue.next(),{code:'MATRIX_BUSY'});
  release();await pending;assert.equal(queue.status().denominator.completed,1);
  const reordered=structuredClone(plan);reordered.rows=[...plan.rows.slice(-4),...plan.rows.slice(0,-4)];
  const locked=new MatrixQueue(reordered,async()=>{throw new Error('must remain locked');});
  await assert.rejects(locked.next(),{code:'HOLDOUT_LOCKED'});assert.equal(locked.status().denominator.missing,34);
  const failed=new MatrixQueue(plan,async()=>{throw Object.assign(new Error('disconnected'),{code:'PLAYTEST_DISCONNECTED'});});
  const status=await failed.next();assert.equal(status.denominator.incomplete,1);assert.equal(status.denominator.missing,33);
});

test('offline frozen plan validation rejects changed rules, cases, native context and hash-only relabeling',async()=>{
  const plan=await resolvePlan(frozenMatrix,frozenEvaluation,matrixCapabilities());
  assert.deepEqual(await validatePlan(plan),{status:'MATCHED',planHash:plan.planHash,configHash:plan.configHash,evaluationHash:plan.evaluationHash});
  for(const alter of [p=>{p.evaluation.safetyReview.fractionAtLeast=1;},p=>{p.rows.pop();},p=>{p.native.codeHash='b'.repeat(64);},
    p=>{p.configHash='c'.repeat(64);},p=>{p.minimumLongTicks=1;}]){
    const changed=structuredClone(plan);alter(changed);
    await assert.rejects(validatePlan(changed),{code:'INVALID_MATRIX'});
  }
});

test('contact deep links preserve event identity, tick, diagnostic preset and overlay on reload',()=>{
  const link=replayLink('example-run',{contact:'c673-2',tick:650,camera:'side',overlay:true});
  assert.deepEqual(parseReplayLink(link),{run:'example-run',contact:'c673-2',tick:650,camera:'side',overlay:true});
  assert.equal(parseReplayLink(replayLink('run',{contact:'t673'})).contact,'t673');
  for(const query of ['?contact=../outside','?tick=NaN','?tick=-1','?tick=12001','?camera=raw'])assert.throws(()=>parseReplayLink(query));
});

test('contact playback stays in the server-clipped 60/20 window and whole-run restores recorded bounds',()=>{
  const manifest={evidence:{startTick:80,endTick:120}},detail={window:{from:80,until:110}};
  assert.deepEqual(replayBounds(manifest,detail),{from:80,until:110});
  assert.deepEqual(replayBounds(manifest,null),{from:80,until:120});
});

test('contact overlay uses the removed member recorded AABB, radius and subsegments only at its boundary',()=>{
  const contact={kind:'CONTACT',tick:80,member:{group:3,batch:9,index:1},radius:.3,targetBox:{minX:1},
    segments:[{from:{x:0,y:0,z:0},until:{x:1,y:0,z:0}}]};
  const row={tick:80,boundary:{contacts:[contact,{kind:'NEAR_MISS'}]},projection:{members:[]}};
  const detail={event:{tick:80},contact};
  assert.deepEqual(contactOverlay(row,detail),{box:contact.targetBox,collision:{members:[],contacts:[contact]}});
  assert.deepEqual(contactOverlay({...row,tick:79},detail).collision.contacts,[]);
  assert.equal(contactOverlay(row,null).collision.contacts.length,1);
  assert.equal(row.projection.members.length,0);
});

test('late event and image reads are invalidated by a new selection or recording, including same-run reload',()=>{
  const reads=new ReviewReads();reads.reset('one');const first=reads.begin();
  assert.equal(reads.current(first),true);const next=reads.begin();assert.equal(reads.current(first),false);
  reads.reset('one');assert.equal(reads.current(next),false);const same=reads.begin();
  reads.reset('two');assert.equal(reads.current(same),false);
});
