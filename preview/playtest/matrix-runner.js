import { PreviewRenderer } from '../renderer.js';
import { PlaytestClient } from './client.js';
import { PlaytestBridge } from './bridge.js';
import { resolvePlan, MatrixQueue, classifyPrefix } from './matrix-plan.js';

const $=id=>document.getElementById(id),client=new PlaytestClient();
const renderer=new PreviewRenderer($('matrix-view'));
renderer.renderer.setPixelRatio(1);
let queue,plan,capabilities,bridge,currentCase=null;
const batchId=crypto.randomUUID();
function show(){
  if(!queue)return;
  const status=queue.status(),d=status.denominator;
  $('summary').textContent=JSON.stringify({batchId,planHash:plan.planHash,configHash:plan.configHash,
    minimumLongTicks:plan.minimumLongTicks,denominator:d,last:status.rows.filter(r=>r.completion!=='MISSING').at(-1)},null,2);
  $('next').disabled=queue.busy||d.missing===0;
  $('progress').textContent=currentCase?`${currentCase.id} · tick ${currentCase.tick} / ${currentCase.deadline}`
    :`计划 ${d.planned} · 完成 ${d.completed} · 无效 ${d.invalid} · 不完整 ${d.incomplete} · 缺失 ${d.missing}`;
}
async function runCase(row){
  let id=null,manifest=null,verification=null,reason='',steps=0,firstContact=null;
  const attachments=[],savedTicks=new Set();
  currentCase={id:row.id,tick:0,deadline:row.deadlineTick};show();
  try{
    const matrix={version:1,batchId,configHash:plan.configHash,evaluationHash:plan.evaluationHash,
      planHash:plan.planHash,caseId:row.id,suite:row.suite,deadlineTick:row.deadlineTick};
    const created=await client.request('/sessions','POST',{...row.create,matrix});id=created.sessionId;
    const motion=capabilities.motionProfiles.find(p=>p.inertia===row.create.inertia);
    bridge=new PlaytestBridge(client,renderer,{state:o=>{currentCase.tick=o.tick;show();},contacts:()=>{},failure:async()=>{}});
    bridge.attach(id,created.result,motion,capabilities.syntheticPlayers?.primary);
    await bridge.exclusive(()=>bridge.freshFrame());
    const api=bridge.publicAPI();
    const save=async observed=>{
      const tick=observed.observation.tick;if(savedTicks.has(tick))return;
      if(attachments.length>=plan.config.captures.maximumAttachments)throw Object.assign(new Error('required matrix capture budget exhausted'),{code:'MATRIX_CAPTURE_BUDGET'});
      const capture=(await api.saveCapture()).result;attachments.push({tick,file:capture.file,sha256:capture.frame.captureHash});savedTicks.add(tick);
    };
    let observed=await api.capture(),cycle=0;
    if(plan.config.captures.initial)await save(observed);
    while(observed.observation.tick<row.deadlineTick&&observed.observation.status==='ACTIVE'){
      observed=await api.referenceStep(row.strategy);steps++;
      const contact=observed.contacts?.find(c=>c.kind==='CONTACT');
      if(contact&&firstContact===null){firstContact=contact.tick;if(plan.config.captures.firstContactObserved)await save(observed);}
      const nextCycle=Math.floor(observed.observation.tick/plan.native.card.cycleTicks);
      if(nextCycle>cycle){cycle=nextCycle;if(plan.config.captures.perCycle)await save(observed);}
    }
    if(plan.config.captures.final)await save(observed);
  }catch(error){reason=error.code||error.message;}
  finally{
    if(id){
      try{if(bridge?.id===id)await bridge.close();else await client.session(id,'','DELETE');}
      catch(error){reason ||= error.code||error.message;}
      try{manifest=(await client.recording(id)).result.manifest;}
      catch(error){reason ||= error.code||error.message;}
    }
    currentCase=null;
  }
  let completion=classifyPrefix(row.deadlineTick,manifest);
  if(reason&&completion==='COMPLETED')completion='INVALID';
  if(manifest&&manifest.evidence?.codeHash!==plan.native.codeHash)return {completion:'INVALID',runId:id,reason:'MATRIX_RUNTIME_CHANGED',steps,attachments};
  if(manifest&&plan.config.verification.required){
    try{
      verification=(await client.recording(id,'verify','POST',{})).result;
      const batches=Math.ceil((row.deadlineTick+1)/8)+2;
      for(let i=0;i<batches&&!verification.done;i++)verification=(await client.recording(id,
        'verification/'+verification.verificationId,'POST',{expectedVerifiedTicks:verification.verifiedTicks})).result;
      if(completion==='COMPLETED'&&verification.status!=='VERIFIED'){
        completion=verification.status==='INCOMPLETE'?'INCOMPLETE':'INVALID';reason ||= 'RESIMULATION_'+verification.status;
      }
    }catch(error){if(completion==='COMPLETED')completion='INCOMPLETE';reason ||= error.code||error.message;}
  }
  return {completion,runId:id,reason:reason||manifest?.observation.reason||'',steps,
    deadlineTick:row.deadlineTick,endTick:manifest?.observation.tick??0,terminalStatus:manifest?.observation.status??'UNAVAILABLE',
    contactTicks:manifest?.observation.contactTicks??null,outOfArenaTicks:manifest?.observation.outOfArenaTicks??null,
    firstContactTick:firstContact,attachments,codeHash:manifest?.evidence?.codeHash??null,verification};
}
async function next(){
  if(!queue)throw new Error('MATRIX_NOT_READY');
  const pending=queue.next();show();try{return await pending;}finally{show();}
}
$('next').addEventListener('click',()=>next().catch(error=>{$('progress').textContent=error.code||error.message;}));
$('export').addEventListener('click',()=>{
  const a=document.createElement('a'),url=URL.createObjectURL(new Blob([JSON.stringify({batchId,plan,...queue.status()},null,2)],{type:'application/json'}));
  a.href=url;a.download=`playtest-matrix-${batchId}.json`;a.click();URL.revokeObjectURL(url);
});
addEventListener('pagehide',()=>{if(bridge?.id)void bridge.close(true).catch(()=>{});});
async function main(){
  try{
    const [config,evaluation,capa]=await Promise.all([
      fetch('/tools/data/danmaku_playtest_matrix.json').then(r=>{if(!r.ok)throw new Error('MATRIX_CONFIG_UNAVAILABLE');return r.json();}),
      fetch('/tools/data/danmaku_playtest_evaluation.json').then(r=>{if(!r.ok)throw new Error('EVALUATION_UNAVAILABLE');return r.json();}),client.connect()]);
    capabilities=capa;plan=await resolvePlan(config,evaluation,capa);renderer.resize(config.viewport.width,config.viewport.height);
    queue=new MatrixQueue(plan,runCase);
    window.__playtestMatrix=Object.freeze({version:1,next,status:()=>({batchId,currentCase:structuredClone(currentCase),...queue.status()}),
      plan:()=>structuredClone(plan)});
    $('export').disabled=false;show();
  }catch(error){$('progress').textContent=`矩阵暂停 · ${error.code||error.message}`;}
}
main();
