#!/usr/bin/env node
// Resolve the same frozen plan as the browser, using a credential-free native capability snapshot.
import { readFile,writeFile,mkdir } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { expandRows,resolvePlan,validatePlan } from '../preview/playtest/matrix-plan.js';

const root=path.resolve(path.dirname(fileURLToPath(import.meta.url)),'..');
const base=path.join(root,'build','agent-temp','danmaku-playtest');
const config=JSON.parse(await readFile(path.join(root,'tools/data/danmaku_playtest_matrix.json'),'utf8'));
const evaluation=JSON.parse(await readFile(path.join(root,'tools/data/danmaku_playtest_evaluation.json'),'utf8'));
const args=process.argv.slice(2);
const checked=relative=>{const absolute=path.resolve(root,relative),suffix=path.relative(base,absolute);
  if(!suffix||suffix.startsWith('..')||path.isAbsolute(suffix)||!absolute.endsWith('.json'))throw new Error('Matrix files belong under build/agent-temp/danmaku-playtest');return absolute;};
if(args.length===1&&args[0]==='--rows'){
  console.log(JSON.stringify({config,evaluation,rows:expandRows(config)}));
}else if(args.length===2&&args[0]==='--validate-plan'){
  console.log(JSON.stringify(await validatePlan(JSON.parse(await readFile(checked(args[1]),'utf8')))));
}else{
  const options={};
  for(let i=0;i<args.length;i+=2){if(!['--capabilities','--out'].includes(args[i])||!args[i+1]||options[args[i]])throw new Error('Expected --capabilities FILE [--out NEW_FILE]');options[args[i]]=args[i+1];}
  if(!options['--capabilities'])throw new Error('A native capability snapshot is required');
  const capabilities=JSON.parse(await readFile(checked(options['--capabilities']),'utf8'));
  const plan=await resolvePlan(config,evaluation,capabilities),text=JSON.stringify(plan,null,2)+'\n';
  if(options['--out']){const out=checked(options['--out']);await mkdir(path.dirname(out),{recursive:true});await writeFile(out,text,{encoding:'utf8',flag:'wx'});console.log(JSON.stringify({out,planHash:plan.planHash,cases:plan.rows.length}));}
  else process.stdout.write(text);
}
