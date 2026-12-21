import assert from 'node:assert/strict';
import test from 'node:test';
import { setTimeout as wait } from 'node:timers/promises';
import { EventEmitter } from '../../../app/src/main/assets/st-runtime/vendor/st/eventemitter.js';
import { installInjections } from '../../../app/src/main/assets/st-runtime/shims/inject-shims.js';

const event = 'GENERATION_AFTER_COMMANDS';
function fixture() {
    globalThis.window = new EventTarget();
    const bus = new EventEmitter();
    const run = { hookKey: 'A1', ready: true, controller: new AbortController() };
    const live = new Map();
    const edits = [], replies = [], detached = [], listening = [];
    let frames = 0;
    function bridge(name, key, id, payload) {
        assert.equal(key, 'A1');
        switch (name) {
            case 'openInjectionFrame': return String(++frames);
            case 'detachInjectionFrame': return detached.push(id);
            case 'editInjections': edits.push(...JSON.parse(id)); return true;
            case 'readInjection': return live.get(id);
            case 'completeInjection': return replies.push([id, payload && JSON.parse(payload)]);
            case 'injectionListeners': return listening.push(id);
            default: throw Error(name);
        }
    }
    const endpoint = installInjections(bus, bridge, () => run, r => !r.controller.signal.aborted);
    const child = new EventTarget();
    const api = endpoint.bind(run, window, () => true);
    const frame = endpoint.bind(run, child, () => true);
    function start(id, payload = { type: 'normal' }) {
        live.set(id, JSON.stringify(payload));
        assert.ok(endpoint.start(id));
    }
    return { run, child, live, edits, replies, detached, listening, api, frame, bus, start };
}

test('document handles and frame invalidation, no optimistic filter evaluation', () => {
    const { frame, api, child, edits, detached, run } = fixture();
    let calls = 0;
    const handle = frame.injectPrompts([{ id:'same', filter:()=>++calls }]);
    api.injectPrompts([{ id:'same' }]);
    handle.uninject();
    api.uninjectPrompts(['same']);
    assert.equal(calls,0);
    assert.equal(edits[0].token,edits[2].token);
    assert.notEqual(edits[0].token,edits[1].token);
    assert.equal(edits[3].token,'');
    assert.notEqual(edits[0].frame,edits[1].frame);
    for (const depth of [-1,1.1,10001,NaN]) assert.throws(()=>api.injectPrompts([{id:'x',depth}]));
    child.dispatchEvent(new Event('pagehide'));
    assert.throws(()=>frame.injectPrompts([{id:'late'}]));
    run.controller.abort();
    assert.deepEqual(detached,['2','1']);
    assert.throws(()=>api.uninjectPrompts(['x']));
});

test('sync, async, throwing, missing and expired filters fail independently', async () => {
    const { frame, start, edits, replies } = fixture();
    const functions = [()=>true, ()=>false, async()=>true, async()=>false, ()=>{throw Error();},
        ()=>new Promise(()=>{}), async()=>{throw Error();}];
    frame.injectPrompts(functions.map((filter,i)=>({ id:String(i), filter })));
    const filters = edits.map(({id,frame,token})=>({id,frame,token,version:id}));
    filters.push({...filters[0],token:'missing'},{...filters[0],frame:'other'},{...filters[0],id:'other'});
    start('batch',{filters});
    await wait(1080);
    assert.deepEqual(replies[0][1].map(item=>item.version).sort(),['0','2']);
});

test('staged edits never escape cancelled and stale registration windows', async () => {
    for (const change of ['timeout','switch','failure']) {
        const { frame, run, live, bus, start, edits, replies, listening } = fixture();
        const gate = Promise.withResolvers();
        bus.once(event,async () => {
            frame.injectPrompts([{id:'early'}]);
            await gate.promise;
            if (change==='failure') throw Error('failure');
            frame.injectPrompts([{id:'late'}]);
        });
        start('a');
        if (change==='timeout') live.delete('a');
        if (change==='switch') run.controller.abort();
        gate.resolve();
        await wait(2);
        assert.deepEqual(listening,[true,false]);
        assert.deepEqual(edits,[]);
        assert.deepEqual(replies,change==='failure' ? [['a','']] : []);
    }
});

test('pre-window settles in listener order and cannot emit other stages', async () => {
    const { bus, api, frame, start, replies, edits } = fixture();
    bus.on(event,async (type,options,dry) => {
        assert.equal(type,'regenerate');
        assert.equal(dry,false);
        await wait(5);
        frame.injectPrompts([{id:'x',content:'old'}]);
    });
    bus.on(event,()=>api.injectPrompts([{id:'x',content:'new'}]));
    bus.on('generation_started',()=>assert.fail());
    start('b',{type:'regenerate'});
    assert.deepEqual(replies,[]);
    await wait(20);
    assert.deepEqual(edits,[]);
    assert.deepEqual(replies[0][1].map(x=>x.content),['old','new']);
});

test('one filtered registration can change its result without re-registration', async () => {
    const { api, start, edits, replies } = fixture();
    let value = false;
    let count = 0;
    api.injectPrompts([{id:'repeat', filter:async()=>{ count++; return value; }}]);
    const {id,frame,token} = edits[0];
    const item = { id,frame,token,version:'9007199254740993' };
    start('round1',{ filters:[item] });
    await wait(5);
    value = true;
    start('round2',{ filters:[item] });
    await wait(5);
    assert.deepEqual(replies,[['round1',[]],['round2',[item]]]);
    assert.equal(count,2);
});

test('same-realm switch cannot route a late global to a replacement document', async () => {
    globalThis.window = new EventTarget();
    const bus = new EventEmitter();
    const run = key => ({ hookKey:key, ready:true, controller:new AbortController() });
    let host=run('A');
    const writes=[];
    const bridge=(name,key,...args)=>{
        if(name==='openInjectionFrame') return key;
        if(name==='readInjection') return '{"type":"normal"}';
        if(name==='editInjections') { writes.push(key); return true; }
    };
    const endpoint=installInjections(bus,bridge,()=>host,r=>r===host);
    Object.assign(window,endpoint.bind(host,window,()=>true));
    const gate=Promise.withResolvers();
    bus.on(event,async()=>{ await gate.promise; window.injectPrompts([{id:'late'}]); });
    assert.ok(endpoint.start('id'));
    host.controller.abort();
    host=run('B');
    Object.assign(window,endpoint.bind(host,window,()=>true));
    gate.resolve();
    await wait(5);
    assert.deepEqual(writes,[]);
    window.injectPrompts([{id:'new'}]);
    assert.deepEqual(writes,['B']);
});

test('compatibility mirror requires native commit and cannot cross a rebind', async () => {
    const bus=new EventEmitter();
    const run={hookKey:'test',ready:true};
    const host=installInjections(bus,name=>name==='readInjection'?'{"type":"normal"}':true,()=>run,()=>true);
    const values=[];
    let value=0;
    bus.on(event,()=>{
        const copy=++value;
        host.mirror('id',()=>values.push(copy));
    });
    for (const id of ['reject','commit','later','expired']) {
        assert.ok(host.start(id));
        await wait(1);
        if (id==='reject') {
            assert.deepEqual(values,[]);
            host.settle(id,false);
        } else if (id==='later') host.mirror('id',()=>values.push(4));
        else if (id==='expired') host.reset();
        host.settle(id,true);
    }
    assert.deepEqual(values,[2,4]);
});
