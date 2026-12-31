/** Provider-independent adapter. decide receives the actual PNG plus the role-limited observation. */
export async function runVisualLoop(api, decide, {steps=27,saveEvery=0}={}) {
  if (!Number.isInteger(steps) || steps<1 || steps>512 || !Number.isInteger(saveEvery) || saveEvery<0)
    throw new Error('Use 1..512 decisions and a nonnegative capture interval');
  let observed=await api.capture();
  if (!['PLAYER_VIEW','VISIBLE_ASSIST'].includes(observed.observation.role)) throw new Error('Choose a restricted observation role');
  const journal={kind:'VISUAL_INTERFACE_RUN',role:observed.observation.role,priorKnowledge:observed.observation.priorKnowledge,
    sessionId:observed.sessionId,programHash:observed.observation.programHash,frames:[],contacts:[]};
  for (let i=0;i<steps;i++) {
    if (observed.observation.controller!=='AI') { journal.interrupted='CONTROL_RETURN_REQUIRED';break; }
    if (observed.observation.status!=='ACTIVE') { journal.ended=observed.observation.status;break; }
    const action=await decide(observed,i);
    observed=await api.step({...action,frame:observed.frame});
    const saved=saveEvery && ((i+1)%saveEvery===0 || i===steps-1) ? await api.saveCapture() : null;
    journal.frames.push({frame:observed.frame,action:observed.action,saved:saved?.result.file || null});
    journal.contacts.push(...observed.contacts);
  }
  journal.final=observed.observation;
  journal.contactSamples=api.contacts();
  return journal;
}
