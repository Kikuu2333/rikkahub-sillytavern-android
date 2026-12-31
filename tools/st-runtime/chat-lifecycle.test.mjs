import assert from 'node:assert/strict';
import { resolveObjectURL } from 'node:buffer';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { eventSource, event_types } from '../../app/src/main/assets/st-runtime/vendor/st/events.js';
import * as shimButton from '../../app/src/main/assets/st-runtime/shims/button-shims.js';
import * as shimUtil from '../../app/src/main/assets/st-runtime/shims/util-shims.js';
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
    section('function ensureTavernHelperDom', '// ---------------------------------------------------------------- MVU iframe'),
    section('const MVU_BUNDLE_URL', '// ---------------------------------------------------------------- Panel 模式'),
    'return { boot() { extensionsReady = true; return bindChat(); }, releaseChat, teardownScriptIframe, installPerIframeEventApi, async coldBoot() {',
    section('    const bootSignal = new AbortController();', '})();'),
    '} };',
].join('\n');

function host(t, { observe = false, allowWarnings = false } = {}) {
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
    const observers = new Set();
    const holders = [];
    const warnings = [];
    const makeHolder = () => ({
        style: {}, children: [],
        querySelector(selector) { return this.children.find(node => selector.includes('"'+node.scriptId+'"')); },
        appendChild(node) { this.children.push(node); },
    });
    const binding = { id: 'A', generation: '1', scripts: [] };
    const dependencies = {
        window, eventSource, event_types, shimEvent, shimButton, shimUtil, state, extT0: 0, LOG_PREFIX: '', CORE_BARE_GLOBALS: [],
        document: {
            createElement(tag) {
                if (tag === 'div') return Object.assign(makeHolder(), {
                    setAttribute(_name, value) { this.scriptId = value; },
                });
                if (binding.failCreate) throw new Error('fixture: iframe creation failed');
                return Object.assign(new EventTarget(), {
                    style: {}, isConnected: true, contentWindow: new EventTarget(),
                    remove() { this.isConnected = false; },
                });
            },
            querySelectorAll: () => holders,
            body: { appendChild(node) { (node.contentWindow ? frames : holders).push(node); } },
        },
        MutationObserver: observe ? class {
            constructor(callback) { this.callback = callback; }
            observe() { observers.add(this); }
            disconnect() { observers.delete(this); }
        } : undefined,
        loadThirdPartyExtensions: () => Promise.resolve(),
        rebindHostTavernHelperShims() {},
        callBridge: name => ({
            getRuntimeGeneration: binding.generation,
            getActiveConversationId: binding.id,
            getTavernScriptsJson: JSON.stringify({ tavern_helper: { scripts: binding.scripts } }),
        })[name],
        refreshAll() {
            state.chatId = binding.id;
            state.chat = binding.messages?.map(mes => ({ mes })) ?? [{ mes: binding.id }];
        },
        emitToHost(name, data) { reports.push([name, data]); },
        safeWarn(...args) { warnings.push(args.join(' ')); },
        pushRuntimeGlobals(w) {
            installCorrection(w);
        },
        setTimeout(fn, ms) { timers.set(fn, ms); return fn; },
        clearTimeout(fn) { timers.delete(fn); },
    };
    const runtime = Function(...Object.keys(dependencies), code)(...Object.values(dependencies));
    function installCorrection(w) {
        runtime.installPerIframeEventApi(w, () => shimEvent.createEventApi(true), window.TavernHelper);
    }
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
        if (!allowWarnings) assert.deepEqual(warnings, []);
    });
    function select(id, generation) {
        Object.assign(binding, { id, generation });
        return window.__rikkaEmit('active_conversation_changed', { conversation_id: id }, generation);
    }
    function publish() {
        window.Mvu = { version: 'test' };
        return eventSource.emit('global_Mvu_initialized');
    }
    const fireTimers = delay => {
        for (const [fn, ms] of [...timers]) {
            if (ms === delay && timers.delete(fn)) fn();
        }
    };
    const flushObservers = () => {
        for (const observer of [...observers]) observer.callback();
    };
    const replaceHolder = () => {
        const holder = makeHolder();
        holders.splice(0, holders.length, holder);
        flushObservers();
        return holder;
    };
    async function bootstrap(frame) {
        const html = await resolveObjectURL(frame.src).text();
        const w = Object.assign(frame.contentWindow, { frameElement: frame, parent: window });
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
    return { ...runtime, bootstrap, window, binding, frames, select, events, publish, state, reports, timers,
        fireTimers, replaceHolder, flushObservers, observers, warnings };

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
    shimButton.replaceButtons('script', 'card', [{name: 'count'}]);
    const second = h.select('B', '2');
    assert.deepEqual(shimButton.allEnabledButtons(), []);
    const last = h.select('A', '3');
    shimButton.replaceButtons('script', 'card', [{name: 'count'}]);
    assert.equal(h.window.__rikkaFireScriptButton('1', 'script', 'count'), false);
    assert.equal(h.window.__rikkaFireScriptButton('3', 'script', 'count'), true);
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
    // A replacement WebView starts with a fresh global object. A direct
    // write to the retired renderer's window does not transfer to it.
    delete h.window.Mvu;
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
    const bundle = await h.bootstrap(h.frames[0]);
    const seen = [];
    bundle.eventOn('chat_id_changed', id => seen.push(id));
    await h.publish();
    await new Promise(setImmediate);
    const card = await h.bootstrap(h.frames[1]);
    assert.notEqual(bundle.eventOn, card.eventOn);
    card.eventClearAll();
    h.frames[1].dispatchEvent(new Event('load'));
    await ready;
    assert.deepEqual(seen, ['A']);
});

test('silent external publication is found before a dependent ordinary iframe finishes', async t => {
    const h = host(t);
    h.binding.scripts = [
        { type: 'script', id: 'loader', content: 'MVU-offline' },
        { type: 'script', id: 'consumer', content: '' },
    ];
    const ready = h.boot();
    for (const [fn, ms] of [...h.timers]) if (ms === 80) fn();
    await new Promise(setImmediate);
    const [loader, consumer] = h.frames;
    loader.dispatchEvent(new Event('load'));
    Object.defineProperty(loader.contentWindow, 'Mvu', { value: { version: 'silent' } });
    for (const [fn, ms] of [...h.timers]) if (ms === 100) fn();
    await new Promise(setImmediate);
    assert.equal(h.window.Mvu?.version, 'silent');
    consumer.dispatchEvent(new Event('load'));
    await ready;
    assert.equal(h.frames.length, 2);
});

test('built-in iframe can publish a local Mvu before load', async t => {
    const h = host(t);
    const ready = h.boot();
    const frame = h.frames[0];
    Object.defineProperty(frame.contentWindow, 'Mvu', { value: { version: 'local bundle' } });
    frame.dispatchEvent(new Event('load'));
    assert.equal(h.window.Mvu?.version, 'local bundle');
    await ready;
});

test('chat notifications stay ordered, with immediate global and ready-only floor events', async t => {
    const h = host(t);
    const ready = h.boot();
    const seen = [];
    let finishLocal;
    eventSource.on('chat_changed', () => new Promise(resolve => { finishLocal = resolve; }));
    eventSource.on('chat_id_changed', () => seen.push('standard'));
    eventSource.on('message_edited', id => seen.push(id));
    eventSource.on('preset_changed', () => seen.push('preset'));
    h.window.__rikkaEmit('message_edited', { args: [7] }, '1');
    h.window.__rikkaEmit('preset_changed', {}, null);
    await h.publish();
    await new Promise(setImmediate);
    assert.deepEqual(seen, ['preset']);
    finishLocal();
    await ready;
    assert.deepEqual(seen, ['preset', 'standard']);
    await h.window.__rikkaEmit('message_edited', { args: [8] }, '1');
    assert.deepEqual(seen, ['preset', 'standard', 8]);
});

test('separate once registrations with the same callback both fire only once', async t => {
    host(t);
    const api = shimEvent.createEventApi(true);
    let calls = 0;
    const listener = () => calls++;
    api.eventOnce('once-probe', listener);
    api.eventOnce('once-probe', listener);
    await eventSource.emit('once-probe');
    await eventSource.emit('once-probe');
    assert.equal(calls, 2);
    api.dispose();
});

test('silent direct parent write resolves private waiters without a publication event', async t => {
    const h = host(t);
    h.binding.scripts = [{ type: 'script', id: 'loader', content: 'MVU-offline' }];
    const ready = h.boot();
    const frame = h.frames[0];
    const w = Object.assign(frame.contentWindow, { frameElement: frame });
    h.window.__rikkaInstallFrameApi(w);
    const pending = w.TavernHelper._bind._waitGlobalInitialized('Mvu');
    frame.dispatchEvent(new Event('load'));
    h.window.Mvu = { version: 'direct' };
    h.fireTimers(100);
    assert.equal(await pending, h.window.Mvu);
    await ready;
    assert.equal(h.window.__rikkaMvuStatus().ready, true);
});

test('managed publication has one owner and wakes waiters once across API aliases', async t => {
    const h = host(t);
    h.binding.scripts = ['first', 'second'].map(id => ({ type: 'script', id, content: 'MVU-offline' }));
    const ready = h.boot();
    const [first, second] = h.frames;
    for (const frame of h.frames) {
        frame.contentWindow.frameElement = frame;
        h.window.__rikkaInstallFrameApi(frame.contentWindow);
        frame.dispatchEvent(new Event('load'));
    }
    const pending = second.contentWindow.waitGlobalInitialized('Mvu');
    let count = 0;
    eventSource.on('global_Mvu_initialized', () => count++);
    const mv = {};
    first.contentWindow.TavernHelper._bind._initializeGlobal('Mvu', mv);
    second.contentWindow.Mvu = {};
    first.contentWindow.initializeGlobal('Mvu', mv);
    assert.equal(await pending, mv);
    await ready;
    assert.equal(count, 1);
    assert.equal(h.window.Mvu, mv);
    assert.equal(second.isConnected, false);
    // Preserve a later parent owner rather than deleting it with the card.
    const replacement = { version: 'parent' };
    h.window.Mvu = replacement;
    h.releaseChat();
    assert.equal(h.window.Mvu, replacement);
});

test('external timeout releases waiters and blocks late managed writes during fallback', async t => {
    const h = host(t);
    h.binding.scripts = [{ type: 'script', id: 'loader', content: 'MVU-offline' }];
    const ready = h.boot();
    const frame = h.frames[0];
    const old = Object.assign(frame.contentWindow, { frameElement: frame });
    h.window.__rikkaInstallFrameApi(old);
    const waiting = old.waitGlobalInitialized('Mvu');
    h.fireTimers(2500);
    await new Promise(setImmediate);
    assert.equal(await waiting, undefined);
    assert.equal(frame.isConnected, false);
    assert.equal(h.frames.length, 2);
    old.TavernHelper._bind._initializeGlobal('Mvu', { version: 'stale' });
    assert.equal(h.window.Mvu, undefined);
    await h.publish();
    await ready;
    assert.equal(h.window.Mvu.version, 'test');
});

test('replacement TavernHelper containers repair the bundle identity and stop on release', async t => {
    const h = host(t, { observe: true });
    const preferences = [];
    eventSource.on('th_unique_check.MVU变量框架', id => preferences.push(id));
    const ready = h.boot();
    const holder = h.replaceHolder();
    assert.equal(holder.children[0].scriptId, 'mvu-standalone');
    assert.deepEqual(preferences, ['mvu-standalone']);
    await h.publish();
    await ready;
    assert.equal(h.replaceHolder().children.length, 1);
    h.releaseChat();
    assert.equal(h.replaceHolder().children.length, 0);
    assert.equal(h.observers.size, 0);
});

test('short frame repair restores replaced API and aliases and is cancelled on release', async t => {
    const h = host(t);
    const ready = h.boot();
    const frame = h.frames[0];
    const w = Object.assign(frame.contentWindow, { frameElement: frame });
    h.window.__rikkaInstallFrameApi(w);
    const wait = w.waitGlobalInitialized;
    w.TavernHelper = {};
    w.eventOn = shimEvent.eventOn;
    h.fireTimers(100);
    assert.equal(w.eventOn, w.__rikkaEventApi.eventOn);
    assert.equal(w.TavernHelper._bind._waitGlobalInitialized, wait);
    h.releaseChat();
    await ready;
    assert.equal(h.timers.size, 0);
});

test('APP_READY listeners may await chat without blocking startup', async t => {
    const h = host(t);
    let appStarted = false;
    let appCompleted = false;
    eventSource.on(event_types.APP_READY, async () => {
        appStarted = true;
        await new Promise(resolve => eventSource.once('chat_id_changed', resolve));
        appCompleted = true;
    });
    const boot = h.coldBoot();
    await new Promise(setImmediate);
    assert.equal(appStarted, true);
    assert.equal(appCompleted, false);
    await h.publish();
    await boot;
    assert.equal(appCompleted, true);
    assert.ok(h.reports.some(([name]) => name === 'boot_complete'));
});

test('ordinary cards still pending at the load deadline remain mounted', async t => {
    const h = host(t);
    h.binding.scripts = [{ type: 'script', id: 'ordinary', content: '' }];
    const ready = h.boot();
    await h.publish();
    await new Promise(setImmediate);
    const ordinary = h.frames[1];
    h.fireTimers(30000);
    await ready;
    assert.equal(ordinary.isConnected, true);
    assert.deepEqual(h.events.at(-1), ['chat_id_changed', 'A']);
});

test('floor events during startup are not replayed and old generations are rejected after readiness', async t => {
    const h = host(t);
    const received = [];
    eventSource.on('message_updated', id => received.push(id));
    const a = h.boot();
    h.window.__rikkaEmit('message_updated', { args: ['A'] }, '1');
    const b = h.select('B', '2');
    h.window.__rikkaEmit('message_updated', { args: ['startup B'] }, '2');
    await h.publish();
    await Promise.all([a, b]);
    assert.deepEqual(received, []);
    await h.window.__rikkaEmit('message_updated', { args: ['stale A'] }, '1');
    await h.window.__rikkaEmit('message_updated', { args: ['ready B'] }, '2');
    await h.window.__rikkaEmit('message_updated', { args: ['ready B'] }, '2');
    assert.deepEqual(received, ['ready B', 'ready B']);
});

test('same binding retries an exceptional failure and automatic fallback recovery has a limit', async t => {
    const h = host(t, { allowWarnings: true });
    h.binding.failCreate = true;
    await h.boot();
    assert.match(h.warnings[0], /fixture: iframe creation failed/);
    h.binding.failCreate = false;
    const second = h.select('A', '1');
    assert.equal(h.frames.length, 1);
    const failBundle = () => h.window.dispatchEvent(Object.assign(new Event('message'), {
        source: h.frames.at(-1).contentWindow, data: { type: 'mvu-standalone-error' },
    }));
    failBundle();
    await second;
    h.fireTimers(4000);
    assert.equal(h.frames.length, 2);
    failBundle();
    await new Promise(setImmediate);
    h.fireTimers(4000);
    assert.equal(h.frames.length, 2);
    const reload = h.window.__rikkaMvuReload();
    await h.publish();
    await reload;
    assert.equal(h.frames.length, 3);
    assert.equal(h.window.__rikkaMvuStatus().ready, true);
});

test('global host delivery rejects a retired renderer even after chat readiness', async t => {
    const h = host(t);
    const ready = h.boot();
    await h.publish();
    await ready;
    const received = [];
    eventSource.on('preset_changed', value => received.push(value));
    await h.window.__rikkaEmit('preset_changed', 'current renderer', null);
    h.binding.generation = '';
    await h.window.__rikkaEmit('preset_changed', 'retired renderer', null);
    assert.deepEqual(received, ['current renderer']);
});

test('reload requested before extension readiness is scoped to its binding', async t => {
    const h = host(t);
    const transitions = [];
    eventSource.on('active_conversation_changed', data => transitions.push(data.conversation_id));
    h.window.__rikkaMvuReload('1');
    h.select('B', '2');
    h.window.__rikkaMvuReload('1');
    const boot = h.boot();
    await h.publish();
    await boot;
    assert.deepEqual(transitions, ['B']);
    assert.deepEqual(h.events.at(-1), ['chat_id_changed', 'B']);
});

test('bundle module-load signal replays preference only while awaiting publication', async t => {
    const h = host(t);
    const preferences = [];
    eventSource.on('th_unique_check.MVU变量框架', id => preferences.push(id));
    const ready = h.boot();
    const deliver = () => h.window.dispatchEvent(Object.assign(new Event('message'), {
        source: h.frames[0].contentWindow, data: { type: 'mvu-standalone-loaded' },
    }));
    deliver();
    assert.deepEqual(preferences, ['mvu-standalone']);
    await h.publish();
    await ready;
    deliver();
    assert.deepEqual(preferences, ['mvu-standalone']);
});

for (const [change, next] of [
    ['deletion', ['edited', 'other']],
    ['insertion', ['inserted', 'first', 'edited', 'other']],
    ['truncation and reuse', ['first', 'replacement']],
]) {
    test(`early chat edit never targets a reused floor after ${change}`, async t => {
        const h = host(t);
        h.binding.messages = ['first', 'edited', 'other'];
        const ready = h.boot();
        const replayed = [];
        eventSource.on('message_edited', index => replayed.push([index, h.state.chat[index]?.mes]));
        h.window.__rikkaEmit('message_edited', { args: [1] }, '1');
        h.binding.messages = next;
        await h.publish();
        await ready;
        assert.deepEqual(h.events[0][1].messages.map(({ mes }) => mes), next);
        assert.deepEqual(replayed, []);
    });
}

test('an external publisher that fails before iframe load loses its claim', async t => {
    const h = host(t, { allowWarnings: true });
    h.binding.scripts = [{ type: 'script', id: 'loader', content: 'MVU-offline' }];
    const ready = h.boot();
    const owner = h.frames[0];
    const w = Object.assign(owner.contentWindow, { frameElement: owner });
    h.window.__rikkaInstallFrameApi(w);
    const waiting = w.waitGlobalInitialized('Mvu');
    const mv = { version: 'broken owner' };
    w.Mvu = mv;
    assert.equal(await waiting, mv);
    owner.dispatchEvent(new Event('error'));
    await new Promise(setImmediate);
    assert.equal(owner.isConnected, false);
    assert.equal(h.window.Mvu, undefined);
    assert.equal(h.window.__rikkaMvuStatus().ready, false);
    assert.equal(await w.waitGlobalInitialized('Mvu'), undefined);
    await ready;
    assert.equal(h.reports.filter(([name]) => name.startsWith('mvu_')).at(-1)[0], 'mvu_error');
    const afterFailure = h.reports.length;
    assert.equal([...h.timers.values()].filter(ms => ms === 4000).length, 1);
    // Arbitrary code can write the old reference directly. A new task must
    // reject that exact retired API even when the parent property is present.
    h.window.Mvu = mv;
    assert.equal(h.window.__rikkaMvuStatus().hasMvu, false);
    h.fireTimers(4000);
    assert.equal(h.frames.length, 2);
    const recovering = h.select('A', '1');
    h.fireTimers(2500);
    await new Promise(setImmediate);
    assert.equal(h.frames.length, 3);
    await h.publish();
    await recovering;
    assert.equal(h.window.__rikkaMvuStatus().ready, true);
    assert.notEqual(h.window.Mvu, mv);
    assert.deepEqual(h.reports.slice(afterFailure).filter(([name]) => name === 'mvu_ready')
        .map(([, report]) => report.version), ['test']);
});

test('losing an initialized owner keeps a different parent instance and schedules bounded recovery', async t => {
    const h = host(t, { observe: true });
    const ready = h.boot();
    const owner = h.frames[0];
    const old = { version: 'owner' };
    Object.defineProperty(owner.contentWindow, 'Mvu', { value: old });
    owner.dispatchEvent(new Event('load'));
    await ready;
    assert.deepEqual(h.window.__rikkaMvuStatus(), { ready: true, hasIframe: true, hasMvu: true });

    const replacement = { version: 'other extension' };
    h.window.Mvu = replacement;
    owner.remove();
    h.flushObservers();
    assert.deepEqual(h.window.__rikkaMvuStatus(), { ready: false, hasIframe: false, hasMvu: true });
    assert.equal(h.window.Mvu, replacement);
    assert.deepEqual(h.reports.filter(([name]) => name.startsWith('mvu_')).map(([name]) => name), ['mvu_ready', 'mvu_error']);
    assert.equal(h.observers.size, 0);
    assert.equal([...h.timers.values()].filter(ms => ms === 4000).length, 1);

    // Recovery retains the unrelated global and reassesses readiness.
    h.fireTimers(4000);
    await new Promise(setImmediate);
    assert.equal(h.window.Mvu, replacement);
    assert.equal(h.window.__rikkaMvuStatus().ready, true);
    assert.equal(h.frames.length, 1);
    assert.equal([...h.timers.values()].includes(4000), false);
});

test('bundle failure from the claimed iframe retires it after the publication wait', async t => {
    const h = host(t);
    const ready = h.boot();
    const [owner] = h.frames;
    const w = Object.assign(owner.contentWindow, { frameElement: owner });
    h.window.__rikkaInstallFrameApi(w);
    w.Mvu = { version: 'managed bundle' };
    await ready;
    function fail(source) {
        h.window.dispatchEvent(Object.assign(new Event('message'), {
            source, data: { type: 'mvu-standalone-error' },
        }));
    }
    fail(new EventTarget());
    assert.equal(h.window.__rikkaMvuStatus().ready, true);
    fail(w);
    assert.deepEqual(h.window.__rikkaMvuStatus(), { ready: false, hasIframe: false, hasMvu: false });
    assert.equal(owner.isConnected, false);
    assert.equal(h.window.Mvu, undefined);
    // Retired iframe messages must not schedule another recovery.
    fail(w);
    assert.equal([...h.timers.values()].filter(ms => ms === 4000).length, 1);
});

test('legacy button listeners are private, void and disposed on reload and switch', async t => {
    const h = host(t);
    h.window.__rikkaButtonHub = shimButton.buttonHub;
    h.window.Mvu = { version: 'parent' };
    h.binding.scripts = ['a', 'b'].map(id => ({ id, type: 'script', content: '' }));
    const counts = [0, 0];
    const click = h.window.__rikkaFireScriptButton;
    async function mount(done) {
        h.fireTimers(80);
        await new Promise(setImmediate);
        const pair = h.frames.slice(-2);
        const a = await h.bootstrap(pair[0]);
        const b = await h.bootstrap(pair[1]);
        assert.equal(a.eventOnButton, a.TavernHelper.eventOnButton);
        assert.equal(a.eventOnButton, a.TavernHelper._bind._eventOnButton);
        assert.equal(a.eventOnButton('count', () => counts[0]++), undefined);
        b.TavernHelper.eventOnButton('count', () => counts[1]++);
        b.eventOn(b.getButtonEvent('modern'), () => counts[1]++);
        assert.deepEqual(shimButton.allEnabledButtons(), []);
        a.replaceScriptButtons([{ name: 'count' }]);
        b.replaceScriptButtons([{ name: 'count' }, { name: 'modern' }]);
        for (const frame of pair) frame.dispatchEvent(new Event('load'));
        await done;
    }
    await mount(h.boot());
    assert.equal(click('1', 'a', 'count'), true);
    assert.deepEqual(counts, [1, 0]);
    assert.equal(click('1', 'b', 'count'), true);
    assert.deepEqual(counts, [1, 1]);
    assert.equal(click('1', 'b', 'modern'), true);
    assert.deepEqual(counts, [1, 2]);
    await mount(h.window.__rikkaMvuReload('1'));
    assert.equal(click('1', 'a', 'count'), true);
    assert.deepEqual(counts, [2, 2]);
    await mount(h.select('B', '2'));
    assert.equal(click('1', 'a', 'count'), false);
    assert.equal(click('2', 'a', 'count'), true);
    assert.deepEqual(counts, [3, 2]);
});

for (const mode of ['log only', 'timely', 'late']) {
    test('MVU ownership and single update: ' + mode, async t => {
        const h = host(t);
        h.binding.scripts = [{ type: 'script', id: 'loader', content: 'MVU-offline' }];
        const ready = h.boot();
        const card = await h.bootstrap(h.frames[0]);
        const commits = [];
        const api = version => ({ version, update: () => commits.push(version) });
        const external = api('card');
        card.eventOn('probe-update', external.update);
        h.frames[0].dispatchEvent(new Event('load'));
        if (mode === 'timely') card.initializeGlobal('Mvu', external);
        h.fireTimers(2500);
        await new Promise(setImmediate);
        if (mode !== 'timely') {
            assert.equal(h.frames[0].isConnected, false);
            const bundle = await h.bootstrap(h.frames[1]);
            if (mode === 'late') card.Mvu = external;
            assert.equal(h.window.Mvu, undefined);
            const fallback = api('bundle');
            bundle.eventOn('probe-update', fallback.update);
            bundle.Mvu = fallback;
            h.frames[1].dispatchEvent(new Event('load'));
        }
        await ready;
        const expected = mode === 'timely' ? 'card' : 'bundle';
        assert.equal(h.frames.length, mode === 'timely' ? 1 : 2);
        assert.equal(h.window.Mvu.version, expected);
        assert.deepEqual(h.reports.filter(([n]) => n === 'mvu_ready').map(([, r]) => r.source),
            [mode === 'timely' ? 'script' : 'bundle']);
        await eventSource.emit('probe-update');
        assert.deepEqual(commits, [expected]);
    });
}

// F14.2A: use production iframe bootstrap, frame API, emitter and teardown.
async function ordinaryPair(h, start) {
    h.window.Mvu ??= { version: 'parent' };
    h.window.__rikkaButtonHub = shimButton.buttonHub;
    h.binding.scripts = ['pub', 'sub'].map(id => ({ id, type: 'script', content: '' }));
    const done = start();
    h.fireTimers(80);
    await new Promise(setImmediate);
    const frames = h.frames.slice(-2);
    const pair = await Promise.all(frames.map(frame => h.bootstrap(frame)));
    for (const frame of frames) frame.dispatchEvent(new Event('load'));
    await done;
    return pair;
}

// Cancellation must have settled by the next task, even on a broken host
// with no timer of its own. Keep the pre-fix controls finite.
async function assertReleased(promise) {
    const pending = Symbol('still waiting');
    assert.equal(await Promise.race([promise, new Promise(done => setImmediate(done, pending))]), undefined);
}

test('frame globals: late and early, identity, host takeover and owner-specific disposal', async t => {
    const h = host(t);
    const [a, b] = await ordinaryPair(h, h.boot);
    const first = { read() { return this; } };
    const wait = b.waitGlobalInitialized('Shared');
    h.window.__rikkaInstallFrameApi(b); // duplicate bootstrap must not replace a live subscription
    assert.equal(wait, b.TavernHelper._bind._waitGlobalInitialized('Shared'));
    assert.equal(eventSource.events.global_Shared_initialized.length, 1);
    a.TavernHelper.initializeGlobal('Shared', first);
    assert.equal(await wait, first);
    assert.equal(b.Shared.read(), first);
    assert.equal(eventSource.events.global_Shared_initialized.length, 0);
    assert.equal(await a.TavernHelper.waitGlobalInitialized('Shared'), first);
    assert.equal(a.Shared, b.Shared);
    const next = { n: 2 };
    b.TavernHelper._bind._initializeGlobal('Shared', next);
    assert.equal(a.Shared, next);
    assert.equal(h.window.Shared, next);
    a.initializeGlobal('Replaced', first);
    h.window.Replaced = first; // even an identical value is a new host write
    a.initializeGlobal('Local', first);
    Object.defineProperty(b, 'Local', { value: 42 });
    assert.equal(await b.waitGlobalInitialized('Local'), first);
    assert.equal(b.Local, 42);
    h.teardownScriptIframe(a.frameElement);
    assert.equal(h.window.Replaced, first);
    assert.equal(b.Shared, next);
    assert.equal('Local' in h.window, false);
    assert.equal('Shared' in a, false);
    h.teardownScriptIframe(b.frameElement);
    assert.equal('Shared' in h.window, false);
    assert.equal(b.Local, 42);
});

test('frame globals: timeout unregisters, retry works, disposal cancels only that frame', async t => {
    const h = host(t);
    const [a, b] = await ordinaryPair(h, h.boot);
    t.mock.timers.enable({ apis: ['setTimeout'] });
    const expired = a.waitGlobalInitialized('Never');
    t.mock.timers.tick(30000);
    await assertReleased(expired);
    assert.equal(eventSource.events.global_Never_initialized.length, 0);
    const retry = a.waitGlobalInitialized('Never');
    const other = b.waitGlobalInitialized('Never');
    assert.equal(eventSource.events.global_Never_initialized.length, 2);
    h.teardownScriptIframe(a.frameElement);
    await assertReleased(retry);
    assert.equal(eventSource.events.global_Never_initialized.length, 1);
    shimUtil.initializeGlobal('Never', 0);
    assert.equal(await other, 0);
    assert.equal(b.Never, 0);
    assert.equal('Never' in a, false);
    assert.equal(eventSource.events.global_Never_initialized.length, 0);
});

test('frame globals: generation changes during dispatch, before JS teardown', async t => {
    const h = host(t);
    const [a, b] = await ordinaryPair(h, h.boot);
    const barrier = Promise.withResolvers();
    eventSource.on('global_Snapshot_initialized', () => barrier.promise);
    let invoked = false;
    b.eventOn('global_Snapshot_initialized', () => {
        invoked = true;
        b.initializeGlobal('Wrong', {});
    });
    const waiting = b.waitGlobalInitialized('Snapshot');
    a.initializeGlobal('Snapshot', {});
    h.binding.generation = '2';
    barrier.resolve();
    await new Promise(setImmediate);
    assert.equal(invoked, false);
    assert.equal('Wrong' in h.window, false);
    assert.equal('Snapshot' in b, false);
    assert.equal(h.window.Snapshot, undefined);
    h.releaseChat();
    await assertReleased(waiting);
});

test('frame globals: reload, A to B to A, pending promises and stale async publishers', async t => {
    const h = host(t);
    let [a, b] = await ordinaryPair(h, h.boot);
    for (const start of [() => h.window.__rikkaMvuReload('1'), () => h.select('B', '2'), () => h.select('A', '3')]) {
        const old = a.initializeGlobal;
        old('Owned', { value: 1 });
        const previous = b.waitGlobalInitialized('Future');
        const delayed = Promise.withResolvers();
        const job = delayed.promise.then(() => old('Late', { value: 2 }));
        assert.equal(eventSource.events.global_Future_initialized.length, 1);
        [a, b] = await ordinaryPair(h, start);
        await assertReleased(previous);
        assert.equal(eventSource.events.global_Future_initialized.length, 0);
        delayed.resolve();
        await job;
        assert.equal('Late' in h.window, false);
        assert.equal('Owned' in h.window, false);
        const fresh = b.waitGlobalInitialized('Fresh');
        a.initializeGlobal('Fresh', 5);
        assert.equal(await fresh, 5);
    }
});

test('frame globals: host and prototype collisions and a superseded document fail closed', async t => {
    const h = host(t);
    const [a, b] = await ordinaryPair(h, h.boot);
    const proto = Object.getPrototypeOf(h.window);
    Object.defineProperty(h.window, 'Fixed', { value: 7 });
    h.window.External = 8;
    for (const name of ['Fixed', 'External', '__proto__', 'constructor', 'RikkaBridge', 'TavernHelper']) {
        a.initializeGlobal(name, {});
    }
    assert.equal(h.window.Fixed, 7);
    assert.equal(h.window.External, 8);
    assert.equal(Object.getPrototypeOf(h.window), proto);
    assert.equal('RikkaBridge' in h.window, false);
    assert.equal(typeof h.window.TavernHelper.eventOn, 'function');
    const pending = b.waitGlobalInitialized('Detached');
    b.document = {};
    a.initializeGlobal('Detached', 3);
    b.initializeGlobal('Stale', 1);
    assert.equal('Detached' in b, false);
    assert.equal('Stale' in h.window, false);
    h.teardownScriptIframe(b.frameElement);
    await assertReleased(pending);
});

for (const cause of ['generation', 'session', 'document', 'removed']) {
    test('R01 stale frame before release: ' + cause, async t => {
        const h = host(t);
        const [a, b] = await ordinaryPair(h, h.boot);
        const heard = [];
        const gate = Promise.withResolvers();
        b.eventOn('pulse', async n => { await gate.promise; heard.push(n); });
        const send = a.eventEmit('pulse', 1);
        assert.ok(send instanceof Promise);
        assert.deepEqual(heard, []);
        gate.resolve();
        await send;
        await a.eventEmitAndWait('pulse', 2);
        assert.deepEqual(heard, [1, 2]);
        const hostCalls = [];
        eventSource.on('pulse', n => hostCalls.push(n));
        const before = a.__rikkaEventApi.__registrySize();
        if (cause === 'generation') h.binding.generation = '2';
        if (cause === 'session') h.binding.id = 'B';
        if (cause === 'document') a.document = {};
        if (cause === 'removed') a.frameElement.remove();
        await a.TavernHelper.eventEmit('pulse', 3);
        await a.TavernHelper._bind._eventEmitAndWait('pulse', 4);
        for (const method of ['eventOn', 'eventOnce', 'eventMakeFirst', 'eventMakeLast']) {
            a[method]('pulse', () => assert.fail('stale registration'));
        }
        assert.deepEqual([hostCalls, a.__rikkaEventApi.__registrySize() - before], [[], 0]);
        a.initializeGlobal('LateFrameValue', 1);
        assert.equal(Object.hasOwn(h.window, 'LateFrameValue'), false);
        const [fresh, peer] = await ordinaryPair(h, () => h.select('B', '3'));
        peer.eventOnce('pulse', n => heard.push(n));
        await fresh.eventEmitAndWait('pulse', 5);
        assert.deepEqual(heard, [1, 2, 5]);
        assert.deepEqual(hostCalls, [5]);
    });
}

test('R02 P01 direct takeover before release and host notification', async t => {
    const h = host(t);
    const [a, b] = await ordinaryPair(h, h.boot);
    a.initializeGlobal('Shared', 1);
    const old = Object.getOwnPropertyDescriptor(h.window, 'Shared');
    a.frameElement.remove();
    const pending = b.waitGlobalInitialized('Shared');
    h.window.Shared = 2;
    assert.deepEqual(Object.getOwnPropertyDescriptor(h.window, 'Shared'),
        { configurable: true, enumerable: true, writable: true, value: 2 });
    a.initializeGlobal('Shared', 9);
    assert.equal(h.window.Shared, 2);
    assert.equal(eventSource.events.global_Shared_initialized.length, 1);
    shimUtil.initializeGlobal('Shared', 2);
    assert.equal(await pending, 2);
    old.set(3);
    a.initializeGlobal('Shared', 4);
    h.teardownScriptIframe(a.frameElement);
    assert.equal(await b.waitGlobalInitialized('Shared'), 2);
    assert.equal(h.window.Shared, 2);
});

test('R02 P02 valid republish and external descriptor protection', async t => {
    const h = host(t);
    const [a, b] = await ordinaryPair(h, h.boot);
    h.window.Data = 1;
    a.initializeGlobal('Data', 0);
    a.initializeGlobal('External', 2);
    const external = () => 3;
    Object.defineProperty(h.window, 'External', { get: external, set: undefined });
    a.initializeGlobal('External', 0);
    a.initializeGlobal('Shared', 4);
    const stale = Object.getOwnPropertyDescriptor(h.window, 'Shared');
    b.initializeGlobal('Shared', 5);
    a.initializeGlobal('Shared', 6);
    stale.set(7);
    assert.equal(h.window.Shared, 6);
    h.window.Shared = 8;
    assert.equal(h.window.Shared, 8);
    h.teardownScriptIframe(a.frameElement);
    assert.deepEqual([h.window.Data, h.window.External, h.window.Shared], [1, 3, 8]);
    assert.equal(Object.getOwnPropertyDescriptor(h.window, 'External').get, external);
});

for (const early of [true, false]) {
    test('R03 undefined publication, early=' + early, async t => {
        const h = host(t);
        const [a, b] = await ordinaryPair(h, h.boot);
        if (early) a.initializeGlobal('Maybe', undefined);
        const ready = b.waitGlobalInitialized('Maybe');
        if (!early) a.initializeGlobal('Maybe', undefined);
        await assertReleased(ready);
        assert.ok(Object.hasOwn(b, 'Maybe'));
        await assertReleased(b.waitGlobalInitialized('Maybe'));
        await assertReleased(shimUtil.waitGlobalInitialized('Maybe'));
        assert.equal(eventSource.events.global_Maybe_initialized?.length ?? 0, 0);
        b.initializeGlobal('Maybe', 42);
        h.teardownScriptIframe(a.frameElement);
        assert.equal(b.Maybe, 42);
        assert.equal(await b.waitGlobalInitialized('Maybe'), 42);
    });
}

test('R03 expired getter is absent until live publication or consumer disposal', async t => {
    const h = host(t);
    const [a, b] = await ordinaryPair(h, h.boot);
    a.initializeGlobal('Lost', undefined);
    a.frameElement.remove();
    const waiting = b.waitGlobalInitialized('Lost');
    h.teardownScriptIframe(a.frameElement);
    await new Promise(setImmediate);
    assert.equal(Object.hasOwn(b, 'Lost'), false);
    assert.equal(eventSource.events.global_Lost_initialized.length, 1);
    h.teardownScriptIframe(b.frameElement);
    await assertReleased(waiting);
    assert.equal(eventSource.events.global_Lost_initialized.length, 0);
});

test('R02 P01 host write in the expired session must not silently disappear on release', async t => {
    const h = host(t);
    const [a] = await ordinaryPair(h, h.boot);
    a.initializeGlobal('Claim', 1);
    a.frameElement.remove();
    h.binding.id = 'B';
    h.window.Claim = 2;
    a.initializeGlobal('LateClaim', 3);
    h.teardownScriptIframe(a.frameElement);
    assert.deepEqual(Object.getOwnPropertyDescriptor(h.window, 'Claim'),
        { configurable: true, enumerable: true, writable: true, value: 2 });
    assert.equal(Object.hasOwn(h.window, 'LateClaim'), false);
});

for (const transferred of [false, true]) {
    test('R02 P01 direct data takeover, transfer=' + transferred, async t => {
        const h = host(t);
        const [a, b] = await ordinaryPair(h, h.boot);
        const original = {};
        const replacements = { Same: original, Different: {}, Unset: undefined };
        for (const [key, value] of Object.entries(replacements)) {
            a.initializeGlobal(key, original);
            if (transferred) b.initializeGlobal(key, original);
            const old = Object.getOwnPropertyDescriptor(h.window, key);
            h.window[key] = value;
            old.set(7);
            a.initializeGlobal(key, 8);
            assert.equal(await b.waitGlobalInitialized(key), value);
        }
        h.teardownScriptIframe(a.frameElement);
        h.teardownScriptIframe(b.frameElement);
        for (const [key, value] of Object.entries(replacements)) {
            const prop = Object.getOwnPropertyDescriptor(h.window, key);
            assert.deepEqual(prop, { value, writable: true, configurable: true, enumerable: true });
            assert.equal(prop.value, value);
        }
    });
}

test('R02 P02 live A-B-A follows getter, stale B and old setters cannot reclaim', async t => {
    const h = host(t);
    const [a, b] = await ordinaryPair(h, h.boot);
    const publish = a.TavernHelper._bind._initializeGlobal;
    const second = b.initializeGlobal;
    publish('RoundTrip', 1);
    assert.equal(await b.waitGlobalInitialized('RoundTrip'), 1);
    const first = Object.getOwnPropertyDescriptor(h.window, 'RoundTrip');
    second('RoundTrip', 2);
    first.set(8);
    assert.equal(b.RoundTrip, 2);
    const middle = Object.getOwnPropertyDescriptor(h.window, 'RoundTrip');
    publish('RoundTrip', 3);
    middle.set(9);
    assert.equal(b.RoundTrip, 3);
    b.frameElement.remove();
    second('RoundTrip', 4);
    h.teardownScriptIframe(b.frameElement);
    assert.equal(h.window.RoundTrip, 3);
    h.teardownScriptIframe(a.frameElement);
    assert.equal(Object.hasOwn(h.window, 'RoundTrip'), false);
});

test('R02 P02 removed A after A-B cannot reclaim or change a replaced setter', async t => {
    const h = host(t);
    const [a, b] = await ordinaryPair(h, h.boot);
    const publish = a.initializeGlobal;
    publish('Shared', 1);
    publish('External', 2);
    const old = Object.getOwnPropertyDescriptor(h.window, 'External');
    const external = () => {};
    Object.defineProperty(h.window, 'External', { set: external });
    old.set(8);
    b.initializeGlobal('External', 9);
    b.initializeGlobal('Shared', 3);
    a.frameElement.remove();
    publish('Shared', 4);
    h.teardownScriptIframe(a.frameElement);
    assert.equal(h.window.Shared, 3);
    assert.deepEqual(Object.getOwnPropertyDescriptor(h.window, 'External'), { ...old, set: external });
});

test('R02 falsy values settle once, can be republished and leave no waiting listeners', async t => {
    const h = host(t);
    const [a, b] = await ordinaryPair(h, h.boot);
    for (const [index, value] of [undefined, null, false, 0].entries()) {
        const key = 'Falsy' + index;
        const pending = b.waitGlobalInitialized(key);
        assert.equal(pending, b.waitGlobalInitialized(key));
        a.initializeGlobal(key, value);
        assert.equal(await pending, value);
        assert.equal(await b.waitGlobalInitialized(key), value);
        assert.ok(Object.hasOwn(b, key));
        assert.equal(b[key], value);
        b.initializeGlobal(key, 1);
        a.initializeGlobal(key, value);
        assert.equal(b[key], value);
        assert.equal(eventSource.events['global_' + key + '_initialized']?.length ?? 0, 0);
    }
});
