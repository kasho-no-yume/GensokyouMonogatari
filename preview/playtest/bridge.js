import { BridgeError, FrameGuard, sameBoundary, visibleObservation } from './protocol.js';

export class PlaytestBridge {
  constructor(client, renderer, callbacks) {
    this.client=client; this.renderer=renderer; this.callbacks=callbacks;
    this.guard=new FrameGuard(); this.history=[]; this.contactSamples=[]; this.free=false; this.serial=0;
  }
  viewport() { const c=this.renderer.renderer.domElement; return {width:c.width,height:c.height,fov:70}; }
  invalidate() { this.guard.invalidate(); this.pending=null; this.confirmed=null; }
  attach(id, observation, motion, primaryId) {
    this.serial++; this.id=id; this.observation=observation; this.motion=motion; this.free=false;
    this.primaryId=primaryId;
    this.history=[]; this.contactSamples=[]; this.invalidate();
  }
  update(observation) {
    this.observation=observation; this.callbacks.state(observation);
  }
  exclusive(operation) {
    if (this.busy) return Promise.reject(new BridgeError('BRIDGE_BUSY'));
    this.busy=true;
    const serial=this.serial,id=this.id;
    this.operation=(async()=>{
      try { return await operation(); }
      catch(error) {
        if (serial!==this.serial || id!==this.id) throw new BridgeError('STALE_SESSION');
        throw error;
      } finally { this.busy=false; }
    })();
    return this.operation;
  }
  check() {
    if (!this.id) throw new BridgeError('SESSION_REQUIRED');
    if (this.free) throw new BridgeError('DIAGNOSTIC_VIEW','Return to the player camera for a new first-person observation');
    if (this.renderer.renderer.getContext().isContextLost()) throw new BridgeError('WEBGL_CONTEXT_LOST');
  }
  async refresh() {
    if (!this.id) throw new BridgeError('SESSION_REQUIRED');
    const id=this.id, serial=this.serial;
    const data=await this.client.session(id,'observation');
    if (this.id!==id || this.serial!==serial) throw new BridgeError('STALE_SESSION');
    this.update(data.result); return data.result;
  }
  eyes() {
    const p=this.observation.player, eye=this.observation.eyes || {x:p.feet.x,y:p.feet.y+this.motion.eyeHeight,z:p.feet.z};
    this.renderer.camera.position.set(eye.x,eye.y,eye.z);
    this.renderer.camera.rotation.order='YXZ';
    this.renderer.camera.rotation.set(-p.pitch*Math.PI/180,Math.PI-p.yaw*Math.PI/180,0);
  }
  async renderInternal() {
    this.check(); this.invalidate();
    const id=this.id,serial=this.serial;
    await this.refresh();
    const response=await this.client.session(id,'render');
    const packet=response.result, o=this.observation;
    if (serial!==this.serial || id!==this.id || packet.observationId!==o.observationId || packet.authorityTick!==o.tick
        || packet.projectionRevision!==o.projectionRevision) throw new BridgeError('STALE_PROJECTION');
    this.renderer.setLive(packet); this.renderer.setDiagnostics(null); this.eyes(); this.renderer.render(o.tick);
    const f= o.hud || o;
    const hud=[`${o.role} | tick ${o.tick} | ${o.activeEvaluation}`,
      `${o.calibration} | arena ${f.inArena ? 'IN' : 'OUT'} | contacts ${f.contactTicks} | opportunities ${f.hitOpportunities}`,
      `feet ${[o.player.feet.x,o.player.feet.y,o.player.feet.z].map(x=>x.toFixed(3)).join(' ')} | yaw ${o.player.yaw.toFixed(1)} pitch ${o.player.pitch.toFixed(1)}`,
      `prior ${o.priorKnowledge} | missing: boss model / light / audio / special screen FX`];
    const capture=await this.renderer.captureFrame(hud,o.role==='VISIBLE_ASSIST');
    const bytes=Uint8Array.from(atob(capture.png.split(',')[1]),c=>c.charCodeAt(0));
    const digest=await crypto.subtle.digest('SHA-256',bytes);
    if (serial!==this.serial || id!==this.id) throw new BridgeError('STALE_SESSION');
    const frame={sessionId:id,frameId:crypto.randomUUID(),observationId:o.observationId,expectedTick:o.tick,
      controlEpoch:o.controlEpoch,projectionRevision:o.projectionRevision,width:capture.width,height:capture.height,fov:70,
      captureHash:[...new Uint8Array(digest)].map(x=>x.toString(16).padStart(2,'0')).join(''),kind:'CAPTURED_PNG'};
    this.guard.accept(frame,id,o,this.viewport());
    this.pending={frame,capture};
    return structuredClone(frame);
  }
  async confirmInternal(frame) {
    this.check();
    const serial=this.serial;
    if (!this.pending || JSON.stringify(frame)!==JSON.stringify(this.pending.frame)) throw new BridgeError('STALE_FRAME');
    this.guard.accept(frame,this.id,this.observation,this.viewport());
    const {sessionId,...request}=frame;
    const result=await this.client.session(sessionId,'frame','POST',request);
    if (sessionId!==this.id || serial!==this.serial) throw new BridgeError('STALE_SESSION');
    this.update(result.result); this.confirmed=this.pending;
    return structuredClone(frame);
  }
  async freshFrame() { const frame=await this.renderInternal(); await this.confirmInternal(frame); return frame; }
  async humanFrame() {
    this.check(); this.invalidate();
    const id=this.id,serial=this.serial,o=this.observation;
    const packet=(await this.client.session(id,'render')).result;
    if (serial!==this.serial || id!==this.id || packet.observationId!==o.observationId
        || packet.projectionRevision!==o.projectionRevision) throw new BridgeError('STALE_PROJECTION');
    this.renderer.setLive(packet);this.eyes();this.renderer.render(o.tick);
    await Promise.all(this.renderer.textureLoads);
    if (serial!==this.serial || id!==this.id) throw new BridgeError('STALE_SESSION');
    this.renderer.render(o.tick);
    const gl=this.renderer.renderer.getContext();
    if (gl.isContextLost()) throw new BridgeError('WEBGL_CONTEXT_LOST');
    gl.finish();
    if (serial!==this.serial || id!==this.id) throw new BridgeError('STALE_SESSION');
    const frame={sessionId:id,frameId:crypto.randomUUID(),observationId:o.observationId,expectedTick:o.tick,
      controlEpoch:o.controlEpoch,projectionRevision:o.projectionRevision,...this.viewport(),captureHash:'',kind:'RENDERED_HUMAN'};
    this.guard.accept(frame,id,o,this.viewport());
    this.pending={frame,capture:{png:null,primitives:[],visibility:'HUMAN_RENDER_ONLY',limitations:['no-png-sample']}};
    await this.confirmInternal(frame);
    return frame;
  }
  observed() {
    this.check();
    const frame=this.guard.require(this.id,this.observation,this.viewport());
    if (!this.confirmed || this.confirmed.frame.frameId!==frame.frameId) throw new BridgeError('FRAME_NOT_CONFIRMED');
    return {sessionId:this.id,observation:structuredClone(this.observation),frame:structuredClone(frame),
      image:this.confirmed.capture.png,...(frame.kind==='CAPTURED_PNG' ? visibleObservation(this.observation.role,this.confirmed.capture,this.history,frame) : {})};
  }
  async observe() {
    return this.exclusive(async()=>{
      const before=this.observation?.observationId;
      await this.refresh();
      if (before!==this.observation.observationId) this.invalidate();
      return this.observed();
    });
  }
  render() { return this.exclusive(()=>this.renderInternal()); }
  confirm(frame) { return this.exclusive(()=>this.confirmInternal(frame)); }
  capture() {
    return this.exclusive(async()=>{
      await this.refresh();
      if (this.confirmed?.frame.kind!=='CAPTURED_PNG') await this.freshFrame();
      return this.observed();
    });
  }
  async stepInternal(action, controller='AI') {
    this.check();
    const current=this.observed(), frame=action.frame || current.frame;
    if (!sameBoundary(frame,this.id,this.observation,this.viewport()) || frame.frameId!==current.frame.frameId
        || frame.captureHash!==current.frame.captureHash) throw new BridgeError('STALE_FRAME');
    if (this.observation.controller!==controller) throw new BridgeError('CONTROL_REQUIRED');
    const id=this.id,serial=this.serial;
    const result=await this.client.session(id,'step','POST',{requestId:action.requestId || crypto.randomUUID(),
      observationId:frame.observationId,expectedTick:frame.expectedTick,controlEpoch:frame.controlEpoch,
      frameId:frame.frameId,controller,input:action.input || {},holdTicks:action.holdTicks ?? 4,
      ...(action.companionInputs===undefined?{}:{companionInputs:action.companionInputs})});
    if (id!==this.id || serial!==this.serial) throw new BridgeError('STALE_SESSION');
    this.invalidate(); this.update(result.result.observation);
    this.callbacks.contacts(result.result.contacts || []);
    if (controller==='HUMAN') await this.humanFrame(); else await this.freshFrame();
    const after=this.observed();
    for (const contact of result.result.contacts || []) if (contact.kind==='CONTACT') {
      // Only primary contacts have a matching pair of first-person captures, including in diagnostic mode.
      if (contact.player && this.primaryId && contact.player!==this.primaryId) continue;
      const existing=this.contactSamples.find(c=>c.tick===contact.tick);
      if (existing) { existing.rawContacts++; existing.hitOpportunity ||= contact.hitOpportunity; continue; }
      this.contactSamples.push({tick:contact.tick,hitOpportunity:contact.hitOpportunity,rawContacts:1,
        before:{frame:current.frame,image:current.image},after:{frame:after.frame,image:after.image}});
    }
    if (this.contactSamples.length>32) this.contactSamples.splice(0,this.contactSamples.length-32);
    return {...after,action:{inputEffectiveTick:result.result.inputEffectiveTick,advancedTicks:result.result.advancedTicks},contacts:result.result.contacts};
  }
  step(action={}) { return this.exclusive(()=>this.stepInternal(action)); }
  referenceStep(strategy) {
    return this.exclusive(async()=>{
      this.check();
      const current=this.observed(),id=this.id,serial=this.serial,f=current.frame;
      if(strategy?.kind==='personal_only'&&current.observation.role!=='DIAGNOSTIC')throw new BridgeError('ROLE_REQUIRED');
      let perception;
      if(['visible_reactive','local_2m'].includes(strategy?.kind)) {
        if(current.observation.role!=='VISIBLE_ASSIST'||!current.visibleAssist)throw new BridgeError('ROLE_REQUIRED');
        const compact=sample=>{
          if(sample.primitives.length>128)throw new BridgeError('CONTROLLER_OBSERVATION_BUDGET');
          return {tick:sample.tick,frameId:sample.frameId,primitives:sample.primitives.map(p=>({
            token:p.token,kind:p.kind,position:p.position,...(p.visualHalf===undefined?{}:{visualHalf:p.visualHalf}),
            ...(p.direction?{direction:p.direction,beamLength:p.beamLength}:{})}))};
        };
        const history=current.visibleAssist.history,previous=history.findLast(s=>s.tick<f.expectedTick);
        perception={version:1,visibility:current.visibleAssist.visibility,
          current:compact({tick:f.expectedTick,frameId:f.frameId,primitives:current.visibleAssist.primitives}),
          ...(previous?{previous:compact(previous)}:{})};
      }
      const advice=await this.client.session(id,'advice','POST',{strategy,expectedTick:f.expectedTick,
        controlEpoch:f.controlEpoch,observationId:f.observationId,frameId:f.frameId,...(perception?{perception}:{})});
      if(id!==this.id||serial!==this.serial)throw new BridgeError('STALE_SESSION');
      const d=advice.result;
      const after=await this.stepInternal({input:d.input,holdTicks:d.holdTicks,frame:f});
      return {...after,reference:{strategy:d.strategy,scope:d.scope,selected:d.selected,
        candidateCount:d.candidates.length,reason:d.reason}};
    });
  }
  humanStep(input) { return this.exclusive(()=>this.stepInternal({input,holdTicks:1},'HUMAN')); }
  async control(controller,reason='explicit-control') {
    this.serial++; this.invalidate();
    const id=this.id, o=this.observation;
    const result=await this.client.session(id,'control','POST',{expectedTick:o.tick,controlEpoch:o.controlEpoch,controller,reason,interrupt:true});
    if (id!==this.id) throw new BridgeError('STALE_SESSION');
    this.update(result.result);
    // A prior operation can finish its network wait, but serial prevents it from installing an old frame.
    return result.result;
  }
  async close(keepalive=false) {
    const id=this.id;
    this.serial++; this.id=null; this.invalidate(); this.history=[];
    if (id) await this.client.session(id,'','DELETE',undefined,keepalive);
  }
  publicAPI() {
    const guarded=async operation=>{
      const id=this.id;
      try { return await operation(); }
      catch(error) {
        if (!error.code || ['PLAYTEST_DISCONNECTED','SERVICE_FAILURE','RECORDING_FAILURE','BACKEND_RESPONSE_BUDGET',
          'WEBGL_CONTEXT_LOST','STALE_PROJECTION','VIEWPORT_BUDGET','ASSIST_BUDGET'].includes(error.code))
          await this.callbacks.failure?.(error,id);
        throw error;
      }
    };
    return Object.freeze({version:1,observe:()=>guarded(()=>this.observe()),step:action=>guarded(()=>this.step(action)),render:()=>guarded(()=>this.render()),
      confirm:frame=>guarded(()=>this.confirm(frame)),capture:()=>guarded(()=>this.capture()),
      referenceStep:strategy=>guarded(()=>this.referenceStep(strategy)),
      saveCapture:()=>this.exclusive(async()=>{
        const o=this.observed();
        if (!o.image) throw new BridgeError('FRAME_NOT_CAPTURED');
        return this.client.session(this.id,'capture','POST',{frameId:o.frame.frameId,captureHash:o.frame.captureHash,png:o.image});
      }),
      pause:()=>this.callbacks.control('PAUSED','agent-pause'),
      takeControl:()=>this.callbacks.control('HUMAN','human-takeover'),
      returnControl:()=>this.callbacks.control('AI','return-to-ai'),
      contacts:()=>this.contactSamples.map(c=>({tick:c.tick,hitOpportunity:c.hitOpportunity,before:c.before.frame,after:c.after.frame})),
      contact:tick=>structuredClone(this.contactSamples.find(c=>c.tick===tick) || null),
      participants:async()=>{
        if (this.observation.role!=='DIAGNOSTIC') throw new BridgeError('ROLE_REQUIRED');
        const id=this.id,serial=this.serial;
        const {result}=await this.client.session(id,'participants');
        if (id!==this.id || serial!==this.serial) throw new BridgeError('STALE_SESSION');
        if (result.observationId!==this.observation.observationId) throw new BridgeError('STALE_OBSERVATION');
        return result;
      },
      diagnostics:async()=>{
        if (this.observation.role!=='DIAGNOSTIC') throw new BridgeError('ROLE_REQUIRED');
        const result=await this.client.session(this.id,'projection');
        return {...result,diagnosticView:{free:this.free,camera:this.renderer.camera.position.toArray(),
          player:structuredClone(this.observation.player),overlayObjects:this.renderer.diagnostics.children.length}};
      }});
  }
}
