import { BridgeError } from './protocol.js';

const fail=message=>{throw new BridgeError('INVALID_MATRIX',message);};
const integer=(n,min,max)=>Number.isInteger(n)&&n>=min&&n<=max;
const round=n=>Math.round(n*1e9)/1e9;
export function canonical(value) {
  if(Array.isArray(value))return '['+value.map(canonical).join(',')+']';
  if(value&&typeof value==='object')return '{'+Object.keys(value).sort().map(k=>JSON.stringify(k)+':'+canonical(value[k])).join(',')+'}';
  if(typeof value==='number'&&!Number.isFinite(value))fail('finite matrix values required');
  if(value===undefined)fail('explicit matrix values required');
  return JSON.stringify(value);
}
export async function digest(value) {
  const bytes=await crypto.subtle.digest('SHA-256',new TextEncoder().encode(canonical(value)));
  return [...new Uint8Array(bytes)].map(n=>n.toString(16).padStart(2,'0')).join('');
}
function freeze(value) {
  if(value&&typeof value==='object'){for(const child of Object.values(value))freeze(child);Object.freeze(value);}
  return value;
}

/** Configuration expansion only. All player positions after create come from ordinary native inputs. */
export function expandRows(config) {
  if(config.version!==1||config.status!=='FROZEN'||config.scope!=='M3_SINGLE_PLAYER_PILOT'||config.players!==1
      ||config.seedSemantics!=='PROGRAM_DEFINITION_BAKED_SINGLE_REALIZATION'||config.priorKnowledge!=='FAMILIAR_SCORE'
      ||!integer(config.holdTicks,4,20)||!integer(config.windows?.minimumCycles,3,20)
      ||!integer(config.windows?.smokeTicks,1,11999)||!integer(config.windows?.standardTicks,1,11999)
      ||config.windows.smokeTicks>=config.windows.standardTicks||config.viewport?.fov!==70
      ||config.verification?.required!==true||config.verification?.scope!=='FIXED_EFFECTIVE_INPUTS'
      ||!integer(config.viewport.width,1,1280)||!integer(config.viewport.height,1,720))fail('known frozen single-player v1 matrix required');
  const entries=config.primary.strategies;
  if(!Array.isArray(entries)||!entries.length||entries.length>32||new Set(entries.map(s=>s.id)).size!==entries.length)fail('unique bounded strategy ids required');
  for(const s of entries)if(!/^[a-z0-9_]+$/.test(s.id)||typeof s.kind!=='string')fail('strategy identity required');
  const rows=[];
  const make=(suite,cohort,entry,inertia,reactionTicks,start,direction=1)=>{
    if(typeof inertia!=='boolean'||![2,4,6].includes(reactionTicks)||![1,-1].includes(direction)
        ||![start.radius,start.height,start.phase].every(Number.isFinite)||start.radius<.5||start.radius>32
        ||Math.abs(start.height)>12||Math.abs(start.phase)>360)fail('bounded start and supported profiles required');
    const {id,...overrides}=entry;
    const angle=start.phase*Math.PI/180,boss=config.scene.boss;
    const initial={feet:{x:round(boss.x+Math.sin(angle)*start.radius),y:boss.y+start.height,z:round(boss.z+Math.cos(angle)*start.radius)},
      velocity:{x:0,y:0,z:0},yaw:180-start.phase,pitch:0};
    const strategy={version:1,radius:start.radius,height:start.height,phase:start.phase,heading:initial.yaw,direction,
      speed:.25,sprint:false,amplitude:4,period:160,holdTicks:config.holdTicks,...overrides};
    const deadlineTick=suite==='SMOKE'?config.windows.smokeTicks:config.windows.standardTicks;
    if(deadlineTick%(reactionTicks+strategy.holdTicks)!==0)fail('deadline must contain complete legal delayed decisions');
    const create={version:1,owner:config.pilot.owner,card:config.pilot.card,initial,...structuredClone(config.scene),inertia,
      evaluation:reactionTicks===4?'restricted-v1':`restricted-latency${reactionTicks}-v1`,
      role:entry.kind==='personal_only'?'DIAGNOSTIC':'VISIBLE_ASSIST',priorKnowledge:config.priorKnowledge,endPolicy:'CONTINUE',maxTicks:12000};
    const row={id:`${suite.toLowerCase()}-${cohort.toLowerCase()}-${id}`+(cohort==='SENSITIVITY'?`-i${Number(inertia)}-r${reactionTicks}`:''),
      suite,cohorts:[cohort],deadlineTick,create,strategy};
    const same=rows.find(x=>x.suite===suite&&canonical(x.create)===canonical(create)&&canonical(x.strategy)===canonical(strategy));
    if(same){if(!same.cohorts.includes(cohort))same.cohorts.push(cohort);}else rows.push(row);
  };
  for(const suite of ['SMOKE','STANDARD'])for(const entry of entries)
    make(suite,suite==='SMOKE'?'SMOKE':'PRIMARY',entry,config.primary.inertia,config.primary.reactionTicks,config.primary.start);
  for(const id of config.sensitivity.strategies){
    const entry=entries.find(s=>s.id===id);if(!entry)fail('sensitivity strategy must be a primary strategy');
    for(const inertia of config.sensitivity.inertia)for(const delay of config.sensitivity.reactionTicks)
      make('STANDARD','SENSITIVITY',entry,inertia,delay,config.primary.start);
  }
  for(const id of config.holdout.strategies){
    const entry=entries.find(s=>s.id===id);if(!entry)fail('holdout strategy must be a primary strategy');
    make('STANDARD','HOLDOUT',entry,config.holdout.inertia,config.holdout.reactionTicks,config.holdout.start,config.holdout.direction);
  }
  if(rows.length>128||new Set(rows.map(r=>r.id)).size!==rows.length)fail('bounded unique case ids required');
  return rows;
}

export async function resolvePlan(config,evaluation,capabilities) {
  const rows=expandRows(config),pilot=config.pilot;
  const card=capabilities.cards.find(c=>c.owner===pilot.owner&&c.index===pilot.card);
  if(!card||card.programHash!==pilot.programHash||capabilities.runtimeVersion!==pilot.runtimeVersion
      ||capabilities.version!==1||capabilities.matrixBindingVersion!==1||!/^[a-f0-9]{64}$/.test(capabilities.evidenceCodeHash))
    fail('pilot definition or native protocol differs from the frozen matrix');
  if(evaluation.version!==1||evaluation.id!==config.evaluationId||evaluation.status!=='FROZEN_BEFORE_STANDARD_MATRIX')fail('frozen evaluation profile required');
  const minimumLongTicks=config.windows.minimumCycles*card.cycleTicks+card.maxLifetimeTicks;
  if(!integer(minimumLongTicks,1,11999)||config.windows.standardTicks<minimumLongTicks)fail('standard window omits required cycles or contract tail');
  const kinds=[...capabilities.strategies.routes,...capabilities.strategies.adaptive,...capabilities.strategies.diagnostic];
  for(const row of rows){
    const motion=capabilities.motionProfiles.find(p=>p.inertia===row.create.inertia);
    const profile=capabilities.evaluationProfiles.find(p=>p.profile.id===row.create.evaluation)?.profile;
    if(!motion||!profile||motion.calibration!=='CALIBRATED_OPEN_AIR_V1')throw new BridgeError('CALIBRATION_REQUIRED');
    if(!kinds.includes(row.strategy.kind)||row.strategy.holdTicks<profile.minimumHoldTicks||row.strategy.holdTicks>profile.maximumHoldTicks
        ||row.deadlineTick>=capabilities.limits.runTicks||capabilities.limits.runTicks!==row.create.maxTicks
        ||row.deadlineTick/(profile.reactionTicks+row.strategy.holdTicks)>capabilities.limits.requests)fail('case exceeds native profiles or quotas');
  }
  const core={version:1,config:structuredClone(config),evaluation:structuredClone(evaluation),rows,
    configHash:await digest(config),evaluationHash:await digest(evaluation),minimumLongTicks,
    native:structuredClone({codeHash:capabilities.evidenceCodeHash,runtimeVersion:capabilities.runtimeVersion,card,
      limits:capabilities.limits,runtimeLimits:capabilities.runtimeLimits,motionProfiles:capabilities.motionProfiles,evaluationProfiles:capabilities.evaluationProfiles})};
  return freeze({...core,planHash:await digest(core)});
}

/** Offline audits use the same canonical encoding as the browser's frozen binding. */
export async function validatePlan(plan) {
  if(!plan||plan.version!==1||typeof plan.planHash!=='string')fail('resolved frozen plan required');
  const {planHash,...core}=plan;
  if(await digest(plan.config)!==plan.configHash||await digest(plan.evaluation)!==plan.evaluationHash
      ||await digest(core)!==planHash||canonical(expandRows(plan.config))!==canonical(plan.rows)
      ||plan.minimumLongTicks!==plan.config.windows.minimumCycles*plan.native.card.cycleTicks+plan.native.card.maxLifetimeTicks)
    fail('frozen plan content or digest differs');
  return {status:'MATCHED',planHash,configHash:plan.configHash,evaluationHash:plan.evaluationHash};
}

/** Completion is execution/evidence validity, independent of whether the route contacted anything. */
export function classifyPrefix(deadline,manifest) {
  const o=manifest?.observation;
  if(!o)return 'INCOMPLETE';
  if(o.status==='INVALID')return 'INVALID';
  if(o.status==='INCOMPLETE'||o.tick!==deadline||manifest.completeReplay!==true||!manifest.evidence?.sealed)return 'INCOMPLETE';
  return 'COMPLETED';
}
export function denominator(rows) {
  const result={planned:rows.length,completed:0,invalid:0,incomplete:0,missing:0,running:0};
  for(const row of rows){const key={COMPLETED:'completed',INVALID:'invalid',INCOMPLETE:'incomplete',RUNNING:'running',MISSING:'missing'}[row.completion];
    if(!key)fail('unknown matrix result category');result[key]++;}
  return result;
}

export class MatrixQueue {
  constructor(plan,execute){this.plan=plan;this.execute=execute;this.rows=plan.rows.map(row=>({id:row.id,completion:'MISSING'}));this.busy=false;}
  async next(){
    if(this.busy)throw new BridgeError('MATRIX_BUSY');
    const index=this.rows.findIndex(r=>r.completion==='MISSING');if(index<0)return this.status();
    const row=this.plan.rows[index];
    if(row.cohorts.includes('HOLDOUT')&&this.rows.some((r,i)=>!this.plan.rows[i].cohorts.includes('HOLDOUT')&&['MISSING','RUNNING'].includes(r.completion)))
      throw new BridgeError('HOLDOUT_LOCKED');
    this.busy=true;this.rows[index]={id:row.id,completion:'RUNNING'};
    try {const value=await this.execute(row);
      if(!['COMPLETED','INVALID','INCOMPLETE'].includes(value.completion))fail('execution must retain an explicit completion category');
      this.rows[index]={id:row.id,...value};}
    catch(error){this.rows[index]={id:row.id,completion:'INCOMPLETE',reason:error.code||error.message};}
    finally{this.busy=false;}
    return this.status();
  }
  status(){return structuredClone({planHash:this.plan.planHash,denominator:denominator(this.rows),rows:this.rows});}
}
