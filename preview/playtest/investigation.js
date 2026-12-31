// Read-only investigation helpers; every volume comes from an archived contact, never the sprite.
export function replayLink(run,{contact,tick,camera='eyes',overlay=false}={}) {
  const params=new URLSearchParams({mode:'replay',run});
  if(contact)params.set('contact',contact);
  if(tick!==undefined)params.set('tick',String(tick));
  if(camera!=='eyes')params.set('camera',camera);
  if(overlay)params.set('overlay','1');
  return `?${params}`;
}

export function parseReplayLink(search) {
  const params=new URLSearchParams(search),contact=params.get('contact'),value=params.get('tick');
  if(contact&&!/^(c\d{1,5}-\d{1,6}|t\d{1,5})$/.test(contact))throw new Error('INVALID_CONTACT_LINK');
  if(value!==null&&(!/^\d{1,5}$/.test(value)||Number(value)>12000))throw new Error('INVALID_TICK_LINK');
  const camera=params.get('camera')||'eyes';
  if(!['eyes','top','side','boss'].includes(camera))throw new Error('INVALID_CAMERA_LINK');
  return {run:params.get('run'),contact,tick:value===null?undefined:Number(value),camera,overlay:params.get('overlay')==='1'};
}

export function replayBounds(manifest,detail) {
  return detail ? {from:detail.window.from,until:detail.window.until}
    : {from:manifest.evidence.startTick,until:manifest.evidence.endTick};
}

export function contactOverlay(row,detail) {
  // Selection stays pinned while time moves. The recorded volume is shown only at its own tick.
  const contacts=detail ? (row.tick===detail.event.tick ? [detail.contact] : [])
    : row.boundary.contacts.filter(c=>c.kind==='CONTACT');
  return {box:contacts[0]?.targetBox || null,collision:{members:[],contacts}};
}

/** Selection reads have their own generation; an old event/run/image cannot replace the current review. */
export class ReviewReads {
  reset(run) { this.run=run;this.generation=(this.generation||0)+1; }
  begin() { return {run:this.run,generation:++this.generation}; }
  current(token) { return token.run===this.run&&token.generation===this.generation; }
}
