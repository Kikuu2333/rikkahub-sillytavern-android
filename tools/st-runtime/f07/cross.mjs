// The Node child uses a blocking JSON line transport just like a synchronous
// @JavascriptInterface. All values, revisions, conflicts and writes live in Kotlin.
import { readFileSync, readSync, writeSync } from 'node:fs';
import { runInThisContext } from 'node:vm';
import assert from 'node:assert/strict';
import * as jsr from '../../../app/src/main/assets/st-runtime/shims/variable-shims.js';
import { createVariablePort, variablePort } from '../../../app/src/main/assets/st-runtime/shims/variable-port.js';
import * as st from '../../../app/src/main/assets/st-runtime/st-compat/variables.js';
import { triggerSlash } from '../../../app/src/main/assets/st-runtime/shims/util-shims.js';

const root = 'app/src/main/assets/st-runtime/';
runInThisContext(readFileSync(root + 'vendor/lib/lodash.min.js', 'utf8'));
function rpc(method, a = '', b = '', c = '') {
    writeSync(1, JSON.stringify([method, a, b, c]) + '\n');
    const buf = Buffer.alloc(4096), chunks = [];
    do {
        const n = readSync(0, buf, 0, buf.length, null);
        if (!n) throw Error('JVM disconnected');
        chunks.push(Buffer.from(buf.subarray(0, n)));
    } while (!chunks.at(-1).includes(10));
    return JSON.parse(Buffer.concat(chunks).toString());
}
const source = readFileSync(root + 'runtime.js', 'utf8');
function section(start, end) {
    const pos = source.indexOf(start);
    assert.ok(pos >= 0 && source.indexOf(end, pos) > pos, start);
    return source.slice(pos, source.indexOf(end, pos));
}
let saved, timer, current, fail = false;
const state = { thirdPartySettings: {} };
globalThis.window = Object.assign(new EventTarget(), {
    RikkaBridge: {
        variableRequest: (...args) => fail ? '' : rpc('variables', ...args),
        triggerBoundSlash: (key, cmd) => rpc('slash', key, cmd),
        substituteParams: (text, ctx) => rpc('js', JSON.parse(ctx).variableKey, text),
    },
    SillyTavern: { getContext: () => state },
});
function callBridge(method, value) {
    if (method === 'saveThirdPartySettings') { saved = JSON.parse(value); return true; }
    if (method === 'getThirdPartySettingsJson') return '{"variables":{"global":{"x":"obsolete"},"untouched":7},"other":{"v":5}}';
    throw Error(method);
}
const ctx = Function('state','callBridge','createVariablePort','variablePort','setTimeout',
    section('function bindVariables(', 'function pullCharacter(') +
    section('let tGlobal =', 'function saveChat()') +
    section('function saveMetadataDebounced()', 'function flushAll()') +
    section('function substituteParamsWithMacros(', 'const stSwipeFacade') +
    'return {bindVariables,pullMetadata,pullSettings,pullThirdPartySettings,saveSettingsDebounced,saveMetadataDebounced,substituteParamsWithMacros,stVariablesFacade};'
)(state, callBridge, createVariablePort, variablePort, fn => { timer = fn; });
function bind(chat) {
    const key = current = rpc('bind', chat);
    ctx.bindVariables(key, () => key === current);
}
function refresh() { ctx.pullMetadata(); ctx.pullSettings(); ctx.pullThirdPartySettings(false); }
const chat = { type:'chat' }, global = { type:'global' };
bind('A');
const tree = { x:'first', nested:{ flags:[null, true, 3, '03', ''] }, a:[2,false], nil:null, empty:'' };
jsr.replaceVariables(tree);
assert.equal(rpc('input','GET','x'), 'first');
jsr.replaceVariables({ x:'world' }, global);
assert.equal(await triggerSlash('/getglobalvar x'), 'world');
assert.equal(await triggerSlash('/setvar x second | /getvar x'), 'second');
assert.equal(jsr.getVariables().x, 'second');
assert.equal(rpc('input','SET','x','input'), 'x = input');
const text = '{{getvar::x}}|{{getglobalvar::x}}';
for (const via of ['display','greeting','request']) assert.equal(rpc(via,text), 'input|world',via);
assert.equal(ctx.substituteParamsWithMacros(text), 'input|world');
ctx.substituteParamsWithMacros('{{setvar::x::jsmacro}}{{setglobalvar::x::shared}}');
assert.equal(jsr.getVariables().x,'jsmacro');
assert.equal(jsr.getVariables(global).x,'shared');
refresh();
assert.equal(st.getGlobalVariable('x'),'shared');
const detached = jsr.getVariables();
detached.nested.flags[0] = 77;
assert.deepEqual(jsr.getVariables().nested, tree.nested);
st.setLocalVariable('a','changed',{index:1});
assert.deepEqual(jsr.getVariables().a,[2,'changed']);
assert.equal(st.existsLocalVariable('nil'),true);
assert.equal(st.existsLocalVariable('missing'),false);
assert.equal(await triggerSlash('/getvar missing'),'（未设置）');
assert.equal(await triggerSlash('/getvar empty'),'');
assert.equal(rpc('request','{{hasvar::nil}}/{{hasvar::empty}}/{{hasvar::missing}}'),'true/true/false');
assert.equal(jsr.getVariables().nil,null);
assert.equal(jsr.getVariables().empty,'');
assert.equal(jsr.insertVariables({x:'skip',y:5}).x,'jsmacro');
assert.equal(jsr.insertOrAssignVariables({y:6}).y,6);
assert.equal(jsr.deleteVariable('y').delete_occurred,true);
assert.equal('y' in jsr.getVariables(),false);
assert.equal(ctx.stVariablesFacade.local.inc('count'),1);
assert.equal(await triggerSlash('/incvar count'), '2');
assert.equal(rpc('input','DEC','count'), '1');
assert.equal(rpc('input','FLUSH','count'), '已删除 count');
assert.equal(st.existsLocalVariable('count'),false);
await triggerSlash('/flushglobalvar x');
assert.equal('x' in jsr.getVariables(global),false);
assert.equal(rpc('greeting',text),'jsmacro|');
console.error('V01/V04 bidirectional, JSON, index and deletion OK');

const delayed = jsr.updateVariablesWith(async data => ({...data, async:true}));
rpc('input','SET','other','native');
await delayed;
assert.equal(jsr.getVariables().other,'native');
const conflict = jsr.updateVariablesWith(async data => ({...data,x:'late'}));
rpc('input','SET','x','winner');
await assert.rejects(conflict,/rejected/);
assert.throws(() => jsr.replaceVariables(detached),/rejected/);
assert.equal(jsr.getVariables().x,'winner');
state.chatMetadata.variables.x = 'unsaved';
rpc('input','SET','x','newer');
refresh();
assert.throws(ctx.saveMetadataDebounced,/rejected/);
assert.equal(state.chatMetadata.variables.x,'newer');
const ref = state.chatMetadata.variables;
ref.repeated = 1;
ctx.saveMetadataDebounced();
ref.repeated = 2;
ctx.saveMetadataDebounced();
assert.equal(jsr.getVariables().repeated,2);
state.chatMetadata.variables.extra = true;
rpc('input','SET','x','native');
ctx.saveMetadataDebounced();
assert.equal(jsr.getVariables().extra,true);
assert.equal(jsr.getVariables().x,'native');
state.thirdPartySettings.variables.global.x='direct';
state.thirdPartySettings.plugin={enabled:true};
ctx.saveSettingsDebounced();
assert.equal(await triggerSlash('/getglobalvar x'),'direct');
await triggerSlash('/setglobalvar x shared');
timer();
assert.deepEqual(saved.plugin,{enabled:true});
assert.deepEqual(saved.other,{v:5});
assert.deepEqual(saved.variables,{untouched:7});
assert.equal(jsr.getVariables(global).x,'shared');
for (const opt of [chat,global]) {
    const get = () => opt === chat ? state.chatMetadata.variables : state.thirdPartySettings.variables.global;
    const save = opt === chat ? ctx.saveMetadataDebounced : ctx.saveSettingsDebounced;
    jsr.replaceVariables({x:1,n:{v:1},a:[1]},opt);
    const held = get(), nested = held.n, array = held.a;
    jsr.insertOrAssignVariables({x:2},opt);
    assert.equal(get().x,2);
    held.y=3;
    nested.v=4;
    array.push(5);
    save();
    assert.deepEqual(jsr.getVariables(opt),{x:2,y:3,n:{v:4},a:[1,5]});
    held.y++;
    nested.v++;
    array[0]++;
    jsr.insertOrAssignVariables({other:true},opt);
    save();
    held.y++;
    array.push(8);
    save();
    assert.deepEqual(jsr.getVariables(opt),{x:2,y:5,n:{v:5},a:[2,5,8],other:true});
    jsr.insertOrAssignVariables({x:9},opt);
    assert.equal(get().x,9);
    held.x=10;
    assert.throws(save,/rejected/);
    assert.equal(jsr.getVariables(opt).x,9);
    assert.throws(() => {nested.v=0;},/Expired variable reference/);
    const stale=get().a;
    jsr.insertOrAssignVariables({a:[22]},opt);
    assert.equal(get().a[0],22);
    stale.push(10);
    assert.throws(save,/rejected/);
    assert.deepEqual(jsr.getVariables(opt).a,[22]);
}
jsr.replaceVariables({x:'shared'},global);
const expiredRefs=[state.chatMetadata.variables,state.thirdPartySettings.variables.global];
console.error('P02 held chat and global drafts OK');
let live = true;
window.__rikkaVariableGuard = () => live;
const oldFrame = jsr.updateVariablesWith(async data => ({...data,stale:true}));
const lateSlash = triggerSlash('/setvar x stale');
delete window.__rikkaVariableGuard;
live = false;
await assert.rejects(oldFrame,/Expired/);
await assert.rejects(lateSlash,/Expired/);
const oldKey=current;
const old = jsr.getVariables();
const late = jsr.updateVariablesWith(async data => ({...data,x:'late'}));
jsr.replaceVariables({x:'A'});
bind('B');
for (const oldRef of expiredRefs) assert.throws(() => {oldRef.x='late';},/Expired variable reference/);
await assert.rejects(late,/Expired/);
assert.throws(() => jsr.replaceVariables(old),/Expired/);
assert.equal(rpc('variables',oldKey,'chat',''),'');
assert.deepEqual(jsr.getVariables(),{});
jsr.replaceVariables({x:'B'});
bind('C');
jsr.replaceVariables({x:'C'});
for (const who of ['A','B','C','A']) {
    bind(who);
    assert.equal(jsr.getVariables().x,who);
    assert.equal(jsr.getVariables(global).x,'shared');
}
fail = true;
assert.throws(() => jsr.replaceVariables({}),/rejected/);
assert.throws(() => st.setGlobalVariable('x','fail'),/rejected/);
fail = false;
jsr.replaceVariables(Object.fromEntries(Array.from({length:5000}, (_,i) => [String(i),i])));
await assert.rejects(triggerSlash('/setvar overflow 1 | /getvar 1'),/slash error/);
assert.equal(Object.keys(jsr.getVariables()).length,5000);
assert.equal(st.existsLocalVariable('overflow'),false);
jsr.replaceVariables({x:'wireA'});
jsr.replaceVariables({x:'wireG'},global);
console.error('V03/V05 switching, expired frames, conflicts, settings and rejection OK');
