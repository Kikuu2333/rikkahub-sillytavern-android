// Execute only the pinned registration, scan handoff and chat-completion layout functions.
import { execFileSync } from 'node:child_process';
import { stripTypeScriptTypes } from 'node:module';
import { EventEmitter } from 'node:events';
import assert from 'node:assert/strict';
const [st,jsr]=process.argv.slice(2);
function read(root,sha){
    const git=(...args)=>execFileSync('git',['-C',root,...args],{encoding:'utf8',maxBuffer:8e6});
    assert.equal(git('rev-parse','HEAD').trim(),sha);
    return (path,i,j)=>git('show','HEAD:'+path).split('\n').slice(i-1,j).join('\n').replace(/^export /gm,'');
}
const S=read(st,'7e8663cd9c184a550b37238218bdd32c6efc68e9');
const J=read(jsr,'49d19ce4d63118a8dc77de104063bc6ccd83ae05');
const script=(i,j)=>S('public/script.js',i,j);
const slash=(i,j)=>S('public/scripts/slash-commands.js',i,j);
const api=Function('eventSource',`
const extension_prompts={},context={extensionPrompts:extension_prompts},chat_metadata={};
const substituteParams=x=>x, window={}, $=()=>({on(){}}), _={unset:(o,k)=>delete o[k]};
const iframe_events={GENERATION_ENDED:'iframe'},event_types={GENERATION_ENDED:'end',GENERATION_STOPPED:'stop'},tavern_events=event_types;
const isTrueBoolean=s=>s==='true',saveMetadataDebounced=()=>{},SlashCommandClosure=class{};
${script(484,500)}
${script(8926,8935)}
${script(3257,3329)}
${slash(3773,3773)}
${slash(3780,3845)}
${slash(3872,3891)}
${stripTypeScriptTypes(J('src/function/inject.ts',5))}
${S('public/scripts/openai.js',810,875)}
async function scan(){
 const rows=[],buffer={addInject:x=>rows.push(x)};
 ${S('public/scripts/world-info.js',4719,4726)}
 return rows;
}
return {injectPrompts,injectCallback,flushInjectsCallback,extension_prompts,scan,populationInjectionPrompts,eventSource};
`)(new EventEmitter());
const row=(id,position,depth,role,should_scan=false)=>({id,position,depth,role,should_scan,content:id});
api.injectPrompts([row('none','none',0,'system'),row('scan','none',0,'system',true),
    row('send','in_chat',1,'user'),row('both','in_chat',2,'assistant',true),
    row('far','in_chat',99,'system'),row('over','in_chat',10001,'user'),
    {...row('deny','in_chat',0,'user',true),filter:()=>false},
    {...row('async','in_chat',0,'user',true),filter:async()=>false},
    row('same','in_chat',0,'assistant')],{once:true});
api.injectCallback({id:'same',position:'chat',depth:0,scan:'true',ephemeral:'true'},'slash');
api.injectCallback({id:'default'},'after');
assert.equal(api.extension_prompts.script_inject_default.position,0);
assert.deepEqual(await api.scan(),['scan','both','slash']);
const result=await api.populationInjectionPrompts([],['last','A06','U06','past'].map(content=>({content})));
const order=result.map(m=>m.role?m.role+':'+m.content:m.content);
assert.deepEqual(order,['system:far','past','U06','assistant:both','A06','user:send','last','assistant:same','user:async\ndeny','system:slash']);
console.log('ST scan',await api.scan(),'chat',order);
api.injectPrompts([row('same','in_chat',2,'user')]);
api.eventSource.emit('stop');
assert.equal(api.extension_prompts.same,undefined); // old once also deletes replacement
assert.equal(api.extension_prompts.script_inject_same.value,'');
api.flushInjectsCallback({},'');
assert.equal(api.extension_prompts.script_inject_default.value,'');
console.log('stop removes replacement, flush clears slash value');
// Same unambiguous positions as the Android wire probe, no filters or macro substitution.
api.injectPrompts([row('no','none',0,'system'),row('scan','none',0,'system',true),
    row('send','in_chat',1,'user'),row('both','in_chat',2,'assistant',true),
    row('far','in_chat',99,'system'),{...row('send','in_chat',1,'user'),content:'new'}]);
api.injectCallback({id:'slash',position:'chat',depth:0,scan:'true',role:'system'},'slash');
assert.deepEqual(await api.scan(),['scan','both','slash']);
const layout=await api.populationInjectionPrompts([],['last','A06','U06','past'].map(content=>({content})));
assert.deepEqual(layout.map(m=>m.role?m.role+':'+m.content:m.content),
    ['system:far','past','U06','assistant:both','A06','user:new','last','system:slash']);
console.log('common layout',layout);
