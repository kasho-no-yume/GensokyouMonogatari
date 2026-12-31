// Explicit developer fixture page: exercises the actual GPU pipeline, not a second visibility model.
import { PreviewRenderer } from '../renderer.js';
import { PlaytestClient } from './client.js';
const results=[];
const assert=(value,name)=>{ if (!value) throw new Error(name); results.push(name); };
async function check() {
  const client=new PlaytestClient();await client.connect();
  const created=await client.request('/sessions','POST',{version:1,owner:'rumia',card:1,role:'DIAGNOSTIC'});
  const id=created.sessionId;
  let base;
  try { base=(await client.session(id,'render')).result; } finally { await client.session(id,'','DELETE'); }
  const renderer=new PreviewRenderer(document.getElementById('check'));
  renderer.renderer.setPixelRatio(1);renderer.resize(640,360);
  renderer.camera.position.set(0,81,14);renderer.camera.lookAt(0,81,0);
  const style={mesh:'quad',tint:'#ffffff',radius:.25,scale:1,texture:base.renderer.bullet,tumbleAmp:0,tumblePeriod:0};
  const m=(token,x,y,z,alpha=1,visible=true,laser=false)=>({token,visible,laser,age:10,life:100,style:0,damaging:false,
    sample:[10,x,y,z,alpha,1,1,3,0,0,-1]});
  let packet={...base,authorityTick:10,styles:[style],warnings:[],guides:[],billboards:[],members:[
    m('front',0,81,4),m('behind',0,81,24),m('zero-alpha',2,81,4,0),m('translucent',-2,81,4,.376),
    m('invisible',3,81,4,1,false),m('beam',2,81,6,1,true,true)]};
  const dark=m('zero-brightness',-3,81,4);dark.sample[5]=0;packet.members.push(dark);
  renderer.setLive(packet);renderer.render(10);
  const capture=await renderer.captureFrame([],true),tokens=capture.primitives.map(p=>p.token);
  assert(tokens.includes('front') && tokens.includes('translucent') && tokens.includes('beam'),'front / translucent / laser produce sampled pixels');
  assert(!tokens.includes('behind') && !tokens.includes('zero-alpha') && !tokens.includes('invisible') && !tokens.includes('zero-brightness'),
    'behind / alpha-zero / invisible / zero-brightness members stay outside assist');
  assert(!JSON.stringify(capture.primitives).includes('damaging'),'assist exposes appearance, not the hidden damage gate');
  packet={...packet,warnings:[{src:[-1,82,8],dir:[0,0,-1],style:0,laser:true,beam:3}]};
  renderer.setLive(packet);renderer.render(10);
  const warned=await renderer.captureFrame([],true),warning=warned.primitives.find(p=>p.kind==='beam-warning');
  assert(warning && warning.direction.join(',')==='0,0,-1' && warning.beamLength===3 && warning.visualHalf>0,
    'sampled beam warnings retain the displayed endpoints and width');
  assert(warning.birthTick===undefined && warning.damaging===undefined,'warning assist retains current appearance only');
  packet={...packet,scene:{...packet.scene,obstacles:[{minX:-1,minY:78,minZ:7,maxX:1,maxY:84,maxZ:8}]}};
  renderer.setLive(packet);renderer.render(10);
  const occluded=await renderer.captureFrame([],true);
  assert(!occluded.primitives.some(p=>p.token==='front'),'same-camera opaque depth removes the wall-occluded member');
  packet={...packet,members:Array.from({length:1500},(_,i)=>m('capacity-'+i,(i%50-25)*.1,80+Math.floor(i/50)*.06,4))};
  renderer.setLive(packet);renderer.render(10);
  assert(renderer.drawn===1500 && renderer.grows>0 && renderer.bad===0,'live buffers grow and draw every submitted member');
  const targetBox={minX:-.3,minY:80,minZ:13.7,maxX:.3,maxY:81.8,maxZ:14.3};
  const contact={profile:'PROJECTILE',radius:.375,targetBox,point:{x:0,y:81,z:14},
    segments:[{from:{x:0,y:81,z:13},until:{x:0,y:81,z:15}}]};
  renderer.setLive({...packet,members:[]});renderer.setDiagnostics(targetBox,{members:[],contacts:[contact]});renderer.render(10);
  assert(renderer.drawn===0 && renderer.diagnostics.children.some(o=>o.geometry?.type==='SphereGeometry'&&o.geometry.parameters.radius===.375)
    && renderer.diagnostics.children.some(o=>o.geometry?.type==='CylinderGeometry'),
    'removed projectiles retain recorded radius and sweep volume in the diagnostic layer');
  renderer.setDiagnostics(targetBox,{members:[],contacts:[{...contact,profile:'LASER'}]});
  assert(renderer.diagnostics.children.some(o=>o.type==='Box3Helper'&&Math.abs(o.box.min.x-(targetBox.minX-contact.radius))<1e-9),
    'laser narrow phase displays the recorded radius-inflated target AABB');
  renderer.setDiagnostics(null);assert(renderer.diagnostics.children.length===0,'player-eye rendering clears every diagnostic volume');
  const staticCard={...packet,ticks:20,live:false,members:[{born:0,life:100,style:0,laser:false,s:[[0,0,81,4,1,1,1],[20,0,81,2,.376,1,1]]}],warnings:[]};
  renderer.setCard(staticCard);renderer.render(10);
  assert(renderer.drawn===1 && renderer.bad===0,'static interpolation still draws after switching data sources');
  const gl=renderer.renderer.getContext();assert(gl.getError()===gl.NO_ERROR,'GPU reports no GL error');
  return {passed:true,results,visibility:capture.visibility,limitations:capture.limitations};
}
window.__rendererCheck=check().then(result=>{
  document.getElementById('result').textContent=JSON.stringify(result,null,2);return result;
}).catch(error=>{
  const result={passed:false,results,error:error.message};document.getElementById('result').textContent=JSON.stringify(result,null,2);return result;
});
