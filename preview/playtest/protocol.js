// Pure protocol/scheduler helpers, also exercised without WebGL by node --test.
export class BridgeError extends Error {
  constructor(code, message = code, current = null) { super(message); this.code = code; this.current = current; }
}

export function companionPreset(count) {
  if(![1,2,5].includes(count)) throw new BridgeError('INVALID_SCENARIO');
  return [[16,0,90,'STRAFE_V1'],[-16,0,-90,'VERTICAL_V1'],[0,-18,0,'HOLD'],[14,-14,45,'STRAFE_V1']]
    .slice(0,count-1).map(([x,z,yaw,script])=>({initial:{feet:{x,y:80,z},yaw},script}));
}

export function sameBoundary(frame, sessionId, observation, viewport) {
  return !!frame && frame.sessionId === sessionId && frame.expectedTick === observation.tick
    && frame.controlEpoch === observation.controlEpoch && frame.observationId === observation.observationId
    && frame.projectionRevision === observation.projectionRevision
    && frame.width === viewport.width && frame.height === viewport.height && frame.fov === viewport.fov;
}

export class FrameGuard {
  invalidate() { this.frame = null; }
  accept(frame, sessionId, observation, viewport) {
    if (!sameBoundary(frame, sessionId, observation, viewport)) throw new BridgeError('STALE_FRAME');
    this.frame = Object.freeze({ ...frame });
    return this.frame;
  }
  require(sessionId, observation, viewport) {
    if (!sameBoundary(this.frame, sessionId, observation, viewport)) throw new BridgeError('FRAME_REQUIRED');
    return this.frame;
  }
}

/** Real-time human scheduling only: one boundary per pulse, no catch-up or skipped ticks. */
export class HumanClock {
  constructor(advance, pause, now = () => performance.now()) {
    this.advance = advance; this.pause = pause; this.now = now; this.running = false;
  }
  start() { this.running = true; this.deadline = this.now() + 50; }
  stop() { this.running = false; }
  async pulse(now = this.now()) {
    if (!this.running) return;
    if (now - this.deadline > 100) { this.stop(); await this.pause('human-backlog'); return; }
    if (now < this.deadline) return;
    this.deadline += 50;
    await this.advance();
  }
}

export function humanInput(keys, turn) {
  const has = key => keys.has(key) ? 1 : 0;
  const yawRate = Math.max(-18, Math.min(18, turn.yaw + 6*(has('ArrowRight')-has('ArrowLeft'))));
  const pitchRate = Math.max(-18, Math.min(18, turn.pitch + 6*(has('ArrowDown')-has('ArrowUp'))));
  turn.yaw = 0; turn.pitch = 0;
  return { forward: has('KeyW')-has('KeyS'), right: has('KeyD')-has('KeyA'),
    up: Math.max(has('Space'),has('KeyE'))-Math.max(has('ShiftLeft'),has('ShiftRight'),has('KeyQ')),
    sprint: !!(has('ControlLeft') || has('ControlRight')), yawRate, pitchRate };
}

/** Copy an allowlist, never a raw renderer object. History is sampled, bounded and session-local. */
export function visibleObservation(role, capture, history, frame) {
  if (role !== 'VISIBLE_ASSIST') return {};
  if (capture.primitives.length > 8192) throw new BridgeError('ASSIST_BUDGET');
  const primitives = capture.primitives.map(p => ({ token:p.token,kind:p.kind,position:[...p.position],
    screen:{...p.screen}, ...(p.alpha === undefined ? {} : {alpha:p.alpha,brightness:p.brightness,visualHalf:p.visualHalf}),
    ...(p.direction ? {direction:[...p.direction],beamLength:p.beamLength} : {}) }));
  const entry = { tick:frame.expectedTick,frameId:frame.frameId,primitives };
  if (history.at(-1)?.frameId !== frame.frameId) history.push(entry);
  if (history.length > 8) history.splice(0,history.length-8);
  return { visibleAssist:{ visibility:capture.visibility,limitations:[...capture.limitations],primitives,
    history:structuredClone(history),historyLimit:8,sampledFramesOnly:true } };
}
