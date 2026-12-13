import assert from 'node:assert/strict';
import { resolveObjectURL } from 'node:buffer';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { eventSource, event_types } from '../../app/src/main/assets/st-runtime/vendor/st/events.js';
import * as shimEvent from '../../app/src/main/assets/st-runtime/shims/event-shims.js';

const source = readFileSync(new URL('../../app/src/main/assets/st-runtime/runtime.js', import.meta.url), 'utf8');
function section(from, to) {
    const start = source.indexOf(from);
    const end = source.indexOf(to, start);
    assert.ok(start >= 0 && end > start, from);
    return source.slice(start, end);
}

// Execute the actual host ingress, iframe creation/teardown and boot path.
// Substitute only the browser/bridge dependencies outside these sections.
const code = [
    section('const EVENT_API_BARE_GLOBALS', 'function pushRuntimeGlobals'),
    section('window.__rikkaEmit = function', 'function emitToHost'),
    section('const scriptIframes =', '// ---------------------------------------------------------------- 第三方扩展'),
    section('const MVU_BUNDLE_URL', '// ---------------------------------------------------------------- Panel 模式'),
    'return { boot() { extensionsReady = true; return bindChat(); }, releaseChat, teardownScriptIframe, async coldBoot() {',
    section('    extensionsReady = true;', '})();'),
    '} };',
].join('\n');

function host(t) {
    const window = Object.assign(new EventTarget(), {
        location: { origin: 'https://example.test' },
        SillyTavern: { getContext: () => ({ eventSource }) },
        TavernHelper: { eventOn: shimEvent.eventOn },
    });
    const previousWindow = globalThis.window;
    const previousStorage = Object.getOwnPropertyDescriptor(globalThis, 'localStorage');
    globalThis.window = window;
    Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: { getItem: () => null } });
    const frames = [], events = [], reports = [], timers = new Map();
    const state = {};
    const binding = { id: 'A', generation: '1', scripts: [] };
    const dependencies = {
        window, eventSource, event_types, shimEvent, shimUtil: {}, state, extT0: 0, LOG_PREFIX: '', CORE_BARE_GLOBALS: [],
        document: {
            createElement: () => Object.assign(new EventTarget(), {
                style: {}, isConnected: true, contentWindow: new EventTarget(),
                remove() { this.isConnected = false; },
            }),
            body: { appendChild(frame) { frames.push(frame); } },
        },
        callBridge: name => ({
            getRuntimeGeneration: binding.generation,
            getActiveConversationId: binding.id,
            getTavernScriptsJson: JSON.stringify({ tavern_helper: { scripts: binding.scripts } }),
        })[name],
        refreshAll() { state.chatId = binding.id; state.chat = [{ mes: binding.id }]; },
        emitToHost(name, data) { reports.push([name, data]); },
        safeWarn(...args) { assert.fail(args.join(' ')); },
        ensureTavernHelperDom() {}, pushRuntimeGlobals() {},
        setTimeout(fn, ms) { timers.set(fn, ms); return fn; },
        clearTimeout(fn) { timers.delete(fn); },
    };
    const runtime = Function(...Object.keys(dependencies), code)(...Object.values(dependencies));
    for (const name of ['chat_changed', 'chat_id_changed']) {
        eventSource.on(name, (...args) => events.push([name, ...args]));
    }
    t.after(() => {
        runtime.releaseChat();
        eventSource.events = {};
        if (previousWindow === undefined) delete globalThis.window;
        else globalThis.window = previousWindow;
        if (previousStorage) Object.defineProperty(globalThis, 'localStorage', previousStorage);
        else delete globalThis.localStorage;
    });
    function select(id, generation) {
        Object.assign(binding, { id, generation });
        return window.__rikkaEmit('active_conversation_changed', { conversation_id: id }, generation);
    }
    function publish() {
        window.Mvu = { version: 'test' };
        return eventSource.emit('global_Mvu_initialized');
    }
    return { ...runtime, window, binding, frames, select, events, publish, state, reports, timers };
}

test('cold boot waits for extension readiness, takes latest binding and preserves both contracts', async t => {
    const h = host(t);
    h.select('A', '1');
    h.select('B', '2');
    assert.equal(h.frames.length, 0);
    const ready = h.boot();
    h.frames[0].dispatchEvent(new Event('load'));
    assert.deepEqual(h.events, []);
    await h.publish();
    await ready;
    assert.deepEqual(h.events, [
        ['chat_changed', { chatId: 'B', messages: h.state.chat }],
        ['chat_id_changed', 'B'],
    ]);
    assert.equal(h.events[0][1].messages, h.state.chat);
});

test('same binding coalesces both pending and completed work, real switches and reload do not', async t => {
    const h = host(t);
    const ready = h.boot();
    assert.equal(h.select('A', '1'), ready);
    await h.publish();
    await ready;
    await h.select('A', '1');
    assert.equal(h.frames.length, 1);
    for (const [id, gen] of [['B', '2'], ['B', '3']]) {
        const next = h.select(id, gen);
        assert.equal(h.window.Mvu, undefined);
        await h.publish();
        await next;
    }
    const reload = h.window.__rikkaMvuReload('3');
    await h.publish();
    await reload;
    assert.equal(h.frames.length, 4);
    assert.deepEqual(h.events.filter(([n]) => n === 'chat_id_changed').map(e => e[1]), ['A', 'B', 'B', 'B']);
});

test('A → B → A rejects delayed host events, reload, old iframe messages and canceled waits', async t => {
    const h = host(t);
    const first = h.boot();
    const second = h.select('B', '2');
    const last = h.select('A', '3');
    await Promise.all([first, second]);
    h.window.__rikkaEmit('active_conversation_changed', { conversation_id: 'A' }, '1');
    h.window.__rikkaMvuReload('1');
    for (const frame of h.frames.slice(0, 2)) {
        assert.equal(frame.isConnected, false);
        frame.dispatchEvent(new Event('load'));
        h.window.dispatchEvent(Object.assign(new Event('message'), {
            source: frame.contentWindow, data: { type: 'mvu-standalone-error' },
        }));
    }
    assert.equal(h.frames.length, 3);
    assert.deepEqual(h.events, []);
    await h.publish();
    await last;
    assert.deepEqual(h.events.at(-1), ['chat_id_changed', 'A']);
    assert.deepEqual(h.reports.map(r => r[0]), ['scripts_loaded', 'mvu_ready']);
    assert.equal(h.timers.size, 0);
});

test('external script with own Mvu is adopted on load, ordinary card waits for its iframe', async t => {
    const h = host(t);
    h.binding.scripts = [{ type: 'script', id: 'x', content: 'MVU-offline' }];
    const ready = h.boot();
    const external = h.frames[0];
    external.contentWindow.Mvu = {};
    external.dispatchEvent(new Event('load'));
    await ready;
    assert.equal(h.window.Mvu, external.contentWindow.Mvu);
    h.binding.scripts[0].content = 'ordinary';
    const next = h.select('B', '2');
    await h.publish();
    await new Promise(setImmediate);
    assert.equal(h.events.length, 2);
    h.frames.at(-1).dispatchEvent(new Event('load'));
    await next;
    assert.equal(h.events.length, 4);
    assert.equal(h.window.__rikkaMvuStatus().hasIframe, true);
});

test('teardown isolates shared callbacks, including in-flight emitter snapshots and late registration', async t => {
    const h = host(t);
    const a = new EventTarget(), b = new EventTarget();
    for (const w of [a, b]) {
        h.window.TavernHelper._bind ??= { _eventOn: shimEvent.eventOn };
        w.TavernHelper = h.window.TavernHelper;
        h.window.__rikkaInstallFrameApi(w);
    }
    let calls = 0;
    const fn = () => calls++;
    const parent = shimEvent.eventOn('probe', fn);
    a.eventOn('probe', fn);
    b.eventOn('probe', fn);
    b.TavernHelper._bind._eventOn('probe', fn);
    assert.equal(h.window.TavernHelper._bind._eventOn, shimEvent.eventOn);
    const pending = eventSource.emit('probe');
    h.teardownScriptIframe({ contentWindow: a, remove() {} });
    a.eventOn('probe', fn);
    await pending;
    assert.equal(calls, 2);
    b.dispatchEvent(new Event('pagehide'));
    await eventSource.emit('probe');
    assert.equal(calls, 3);
    parent.stop();
});

test('no default chat on unbind, replacement renderer initializes unchanged host binding', async t => {
    const h = host(t);
    const old = h.boot();
    h.binding.generation = '';
    await h.publish();
    await old;
    assert.deepEqual(h.events, []);
    h.binding.generation = '1';
    h.releaseChat();
    const next = h.boot();
    await h.publish();
    await next;
    await h.select('', '2');
    assert.deepEqual(h.events.map(e => e[0]), ['chat_changed', 'chat_id_changed']);
    assert.equal(h.window.Mvu, undefined);
});

test('boot completion follows replacement run and only dispatches bound events after readiness', async t => {
    const h = host(t);
    const boot = h.coldBoot();
    h.select('B', '2');
    const delivered = [];
    eventSource.on('probe', value => delivered.push(value));
    h.window.__rikkaEmit('probe', 'early', '2');
    await new Promise(setImmediate);
    assert.deepEqual(h.reports, []);
    await h.publish();
    await boot;
    assert.equal(h.reports.at(-1)[0], 'boot_complete');
    h.window.__rikkaEmit('probe', 'stale', '1');
    h.window.__rikkaEmit('probe', 'current', '2');
    assert.deepEqual(delivered, ['current']);
});

test('late external publication wakes the waiter and a detached same-name frame cannot replace it', async t => {
    const h = host(t);
    h.binding.scripts = [{ type: 'script', id: 'loader', content: 'MagVarUpdate' }];
    const first = h.boot();
    const old = h.frames[0];
    old.contentWindow.frameElement = old;
    h.window.__rikkaInstallFrameApi(old.contentWindow);
    const replacement = h.window.__rikkaMvuReload();
    await first;
    const frame = h.frames.at(-1);
    frame.contentWindow.frameElement = frame;
    h.window.__rikkaInstallFrameApi(frame.contentWindow);
    frame.dispatchEvent(new Event('load'));
    await new Promise(setImmediate);
    old.contentWindow.initializeGlobal('Mvu', { version: 'stale' });
    assert.equal(h.window.Mvu, undefined);
    frame.contentWindow.Mvu = { version: 'current' };
    await replacement;
    old.contentWindow.dispatchEvent(new Event('pagehide'));
    assert.equal(h.window.Mvu.version, 'current');
    assert.equal(h.events.length, 2);
});

test('external timeout falls back once, bundle error still lets ordinary listeners see the chat', async t => {
    const h = host(t);
    h.binding.scripts = [{ type: 'script', id: 'loader', content: 'MVU-offline' }];
    const ready = h.boot();
    h.frames[0].dispatchEvent(new Event('load'));
    await new Promise(setImmediate);
    for (const [fn, ms] of h.timers) if (ms === 2500) fn();
    await new Promise(setImmediate);
    assert.equal(h.frames.length, 2);
    assert.equal(h.frames[0].isConnected, false);
    h.window.dispatchEvent(Object.assign(new Event('message'), {
        source: h.frames[1].contentWindow, data: { type: 'mvu-standalone-error' },
    }));
    await ready;
    assert.equal(h.window.__rikkaMvuStatus().ready, false);
    assert.deepEqual(h.reports.map(r => r[0]), ['scripts_loaded', 'mvu_error']);
    assert.deepEqual(h.events.at(-1), ['chat_id_changed', 'A']);
});

test('both generated iframe documents install private APIs before module execution', async t => {
    const h = host(t);
    h.window.__mvu_shims__ = h.window.TavernHelper;
    h.binding.scripts = [{ type: 'script', id: 'ordinary', content: '' }];
    const ready = h.boot();
    async function bootstrap(frame) {
        const html = await resolveObjectURL(frame.src).text();
        const w = Object.assign(frame.contentWindow, { frameElement: frame, parent: h.window });
        const logger = { log() {}, warn() {}, error() {} };
        const head = html.slice(0, html.indexOf('<script type="module">'));
        for (const [, js] of head.matchAll(/<script>([\s\S]*?)<\/script>/g)) {
            Function('window', 'console', js)(w, logger);
        }
        assert.equal(w.__rikkaEventApi?.__perIframe, true);
        assert.equal(w.eventOn, w.TavernHelper.eventOn);
        assert.notEqual(w.eventOn, shimEvent.eventOn);
        return w;
    }
    const bundle = await bootstrap(h.frames[0]);
    const seen = [];
    bundle.eventOn('chat_id_changed', id => seen.push(id));
    await h.publish();
    await new Promise(setImmediate);
    const card = await bootstrap(h.frames[1]);
    assert.notEqual(bundle.eventOn, card.eventOn);
    card.eventClearAll();
    h.frames[1].dispatchEvent(new Event('load'));
    await ready;
    assert.deepEqual(seen, ['A']);
});
