import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const calls = [];
globalThis.window = {RikkaBridge: Object.fromEntries(['injectPrompts','uninjectPrompts','updateInjectFilterResults']
    .map(k => [k, json => calls.push([k,json])]))};
const src = readFileSync('app/src/main/assets/st-runtime/shims/inject-shims.js');
const {injectPrompts, evaluateAllInjectFilters} = await import('data:text/javascript;base64,'+src.toString('base64'));
const row = (id, position='in_chat', should_scan=false, role='system', depth=0) =>
    ({id, position, should_scan, role, depth, content:'KEY06'+id});
const gone = injectPrompts([row('gone')]);
gone.uninject(); gone.uninject();
let release;
injectPrompts([{...row('race'),filter:()=>new Promise(r=>release=r)}]);
injectPrompts([{...row('race'),filter:()=>true}]);
release(false);
await new Promise(r=>setImmediate(r));
assert.deepEqual(JSON.parse(calls.at(-1)[1]),{race:false});
calls.push(['race','']);
injectPrompts([row('no','none'),row('scan','none',true),row('send','in_chat',false,'user',1),
    row('both','in_chat',true,'assistant',2),row('far','in_chat',false,'system',99),
    {...row('yes'),filter:()=>true},{...row('deny'),filter:()=>false},
    {...row('async'),filter:async()=>false},{...row('send'),role:'user',depth:1,content:'KEY06new'}],{once:true});
await new Promise(r=>setImmediate(r));
calls.push(['settled','']);
assert.deepEqual(JSON.parse(await evaluateAllInjectFilters()),{race:true,yes:true,deny:false,async:false});
console.log(JSON.stringify(calls));
