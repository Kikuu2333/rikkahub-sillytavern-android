import test from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { appendFileSync } from 'node:fs';
import { setImmediate as drain } from 'node:timers/promises';
import { EventEmitter } from '../../../app/src/main/assets/st-runtime/vendor/st/eventemitter.js';

const old = process.env.F06_BEFORE === '1';
const path = 'app/src/main/assets/st-runtime/shims/inject-shims.js';
const { installInjections } = await import(old ? 'data:text/javascript;base64,' +
    execFileSync('git',['show','8c845a30f5fcf446aa05b0fb32d2016755f8015b:'+path]).toString('base64') : '../../../'+path);

function realm() {
    globalThis.window = new EventTarget();
    const bus = new EventEmitter();
    const edits = [], replies = [];
    let run, payload, accept = true;
    const bridge = (name,key,id,text) => {
        assert.equal(key,run.hookKey);
        switch (name) {
            case 'openInjectionFrame': return key;
            case 'editInjections': edits.push(...JSON.parse(id)); return true;
            case 'readInjection': return JSON.stringify(payload);
            case 'completeInjection': replies.push(JSON.parse(text)); return accept;
        }
    };
    const host = installInjections(bus,bridge,()=>run,r=>r===run);
    function bind(key) {
        run?.controller.abort();
        run = { hookKey:key, controller:new AbortController(), ready:true };
        Object.assign(window,host.bind(run,window,()=>true));
    }
    bind('A');
    function start(filters) {
        payload = filters ? { filters } : { type:'normal' };
        assert.ok(host.start('id'));
    }
    return { bind, edits, replies, start, bus, reject:()=>{ accept=false; } };
}

function timers(t) {
    const deadlines = new Set();
    t.mock.method(globalThis,'setTimeout',fn=>{ deadlines.add(fn); return fn; });
    t.mock.method(globalThis,'clearTimeout',fn=>deadlines.delete(fn));
    return async () => {
        await drain();
        assert.equal(deadlines.size,1);
        for (const fn of deadlines) fn();
        await drain();
        assert.equal(deadlines.size,0);
    };
}

for (const route of [[],['B'],['B','A2']]) {
    test('expired filter, new generation '+['A',...route].join(' -> '),async t=>{
        const expire=timers(t);
        const { bind, edits, replies, start }=realm();
        const gate=Promise.withResolvers(), next=Promise.withResolvers();
        let rejected=0;
        const handle=window.injectPrompts([{id:'protected',content:'old',filter:async()=>{
            await gate.promise;
            for (const f of [()=>window.injectPrompts([{id:'leak',content:'late'}]),
                ()=>window.uninjectPrompts(['protected']),()=>handle.uninject()]) {
                try { f(); } catch { rejected++; }
            }
            return true;
        }},{id:'good',filter:async()=>true},{id:'next',filter:()=>next.promise}]);
        const [late,good,fresh]=edits;
        start([late,good]);
        await expire();
        assert.deepEqual(replies,[[good]]);
        for (const key of route) bind(key);
        const key=route.at(-1) ?? 'A';
        // An independent host registration made before the stale continuation wakes.
        const seed={...late,frame:key,token:'new',content:'keep',hasFilter:false};
        const index=edits.length;
        if (!route.length) start([fresh]);
        gate.resolve();
        await drain();
        if (!route.length) {
            next.resolve(true);
            await drain();
            assert.deepEqual(replies[1],[fresh]);
        }
        const trace=[seed,...edits.slice(index)];
        const leaked=old && route.length>0;
        console.log(key,'late writes',trace.slice(1).map(row=>[row.frame,row.id]));
        assert.deepEqual(trace.slice(1).map(row=>row.id),leaked?['leak','protected']:[]);
        assert.equal(rejected,leaked?0:route.length?2:3);
        if (process.env.F06_TRACE) appendFileSync(process.env.F06_TRACE,JSON.stringify(trace)+'\n');
        assert.deepEqual(replies[0],[good]);
        window.injectPrompts([{id:'live'}]);
        assert.equal(edits.at(-1).frame,key);
    });
}

test('timeout alone cannot authorize a same-chat next turn',async t=>{
    const expire=timers(t);
    const { edits, replies, start }=realm();
    const gate=Promise.withResolvers();
    window.injectPrompts([{id:'old',filter:async()=>{
        await gate.promise;
        window.injectPrompts([{id:'late'}]);
        return true;
    }}]);
    start([...edits]);
    await expire();
    start();
    gate.resolve();
    await drain();
    assert.deepEqual(replies,[[],[]]);
    assert.deepEqual(edits.map(e=>e.id),old?['old','late']:['old']);
});

test('unsettled token cannot multiply or stall other filters and fresh documents', {skip:old},async t=>{
    const expire=timers(t);
    const { edits, replies, start, bus, bind }=realm();
    let calls=0;
    window.injectPrompts([{id:'never',filter:()=>{ calls++;return new Promise(()=>{}); }},
        {id:'good',filter:()=>true}]);
    start([...edits]);
    await expire();
    bus.on('GENERATION_AFTER_COMMANDS',()=>{ calls++;window.injectPrompts([{id:'dirty'}]); });
    for(let i=0;i<3;i++) {
        start();
        await drain();
        start([...edits]);
        await drain();
        assert.deepEqual(replies.slice(-2),[[],[edits[1]]]);
    }
    assert.equal(calls,1);
    bind('B');
    assert.throws(()=>window.injectPrompts([{id:'late'}]));
    assert.throws(()=>window.uninjectPrompts(['good']));
    window.dispatchEvent(new Event('pagehide'));
    const fresh=realm();
    window.injectPrompts([{id:'fresh'}]);
    assert.equal(fresh.edits[0].id,'fresh');
});

test('host declining staged callbacks releases them', {skip:old},async()=>{
    const { bus, reject, replies, start }=realm();
    let calls=0;
    bus.on('GENERATION_AFTER_COMMANDS',()=>window.injectPrompts([{id:'temp',filter:()=>++calls===1}]));
    reject();
    start();
    await drain();
    start(replies[0]);
    await drain();
    assert.equal(calls,0);
    assert.deepEqual(replies[1],[]);
});
