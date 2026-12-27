import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { installGenerationHooks } from '../../app/src/main/assets/st-runtime/generation-hooks.js';
import { EventEmitter } from '../../app/src/main/assets/st-runtime/vendor/st/eventemitter.js';
import { event_types as types } from '../../app/src/main/assets/st-runtime/vendor/st/events.js';
import { sendOpenAIRequest } from '../../app/src/main/assets/st-runtime/st-compat/openai.js';

const prompt = types.CHAT_COMPLETION_PROMPT_READY;
const after = types.GENERATE_AFTER_DATA;
const settings = types.CHAT_COMPLETION_SETTINGS_READY;
function fixture() {
    let run = { hookKey: 'one', ready: true };
    const bus = new EventEmitter();
    const state = { published: [], reads: [], requests: new Map() };
    function bridge(method, key, id, value) {
        if (method === 'generationListeners') return state.published.push([key, id]);
        const request = state.requests.get(id);
        if (!request || key !== request.key) return false;
        if (method === 'generationHookActive') return !request.expired;
        if (method === 'readGenerationHook') {
            state.reads.push(id);
            return JSON.stringify({
                model: 'probe', stream: true, type: 'normal',
                messages: [{ role: 'user', content: id, _rikkaId: 'row-' + id }],
                sampling: { temperature: null, top_p: null, top_k: null, max_tokens: 88 },
            });
        }
        if (method === 'onGenerationHooksResult') {
            state.requests.delete(id);
            request.resolve(value.startsWith('{') ? JSON.parse(value) : value);
        }
    }
    const hooks = installGenerationHooks(bus, types, bridge, () => run, target => target === run);
    hooks.publish();
    return {
        bus, state, hooks,
        reload() { run = { hookKey: 'two', ready: true }; hooks.publish(); },
        submit(id = 'A') {
            return new Promise(resolve => {
                state.requests.set(id, { key: run.hookKey, resolve });
                assert.equal(hooks.start(id), true);
            });
        },
    };
}

test('T01 T22 dynamic registration, once, removal and run replacement', async () => {
    const f = fixture();
    const fn = () => {};
    f.bus.on('unrelated', fn);
    assert.equal(await f.submit(), 'NO_LISTENERS');
    assert.deepEqual(f.state.reads, []);
    f.bus.once(settings, async data => {
        await new Promise(resolve => setImmediate(resolve));
        data.max_tokens = 77;
    });
    assert.equal((await f.submit()).sampling.max_tokens, 77);
    f.bus.makeFirst(prompt, fn);
    f.reload();
    f.bus.removeListener(prompt, fn);
    assert.deepEqual(f.state.published, [['one', false], ['one', true], ['one', false],
        ['one', true], ['two', true], ['two', false]]);
});

test('T02–05 distinct stages, priority, async replacement and live mes alias', async () => {
    const f = fixture();
    const order = [];
    for (const name of [types.GENERATE_BEFORE_COMBINE_PROMPTS, types.GENERATION_AFTER_COMMANDS,
        types.GENERATE_AFTER_COMBINE_PROMPTS]) f.bus.on(name, () => order.push('too late'));
    f.bus.on(prompt, data => {
        assert.deepEqual(Object.keys(data), ['chat', 'dryRun']);
        assert.equal(data.dryRun, false);
        data.chat[0].mes += '-second';
        order.push(2);
    });
    f.bus.makeFirst(prompt, async data => {
        await new Promise(resolve => setImmediate(resolve));
        data.chat = [{ ...data.chat[0], content: 'first' }];
        order.push(1);
    });
    f.bus.on(after, (data, dryRun) => {
        assert.equal(dryRun, false);
        assert.deepEqual(Object.keys(data), ['prompt']);
        assert.equal(data.prompt[0].content, 'first-second');
        data.prompt = [{ role: 'system', content: 'inserted' }, ...data.prompt];
        order.push(3);
    });
    f.bus.makeLast(settings, data => {
        assert.equal(data.model, 'probe');
        assert.equal(data.stream, true);
        data.messages = [{ ...data.messages[1], mes: 'stale', content: 'final' }];
        Object.assign(data, { api_key: 'forbidden', model: 'ignored', temperature: 0.1 });
        order.push(4);
    });
    const result = await f.submit();
    assert.deepEqual(order, [1, 2, 3, 4]);
    assert.deepEqual(result.messages, [{ role: 'user', content: 'final', _rikkaId: 'row-A' }]);
    assert.equal(result.sampling.temperature, 0.1);
    assert.doesNotMatch(JSON.stringify(result), /forbidden|ignored/);
});

test('T08 listener failure and invalid replacements are distinct', async () => {
    for (const [handler, status] of [
        [async () => { throw Error('private'); }, 'LISTENER_ERROR'],
        [data => { data.messages = null; }, 'INVALID'],
        [data => { data.temperature = NaN; }, 'INVALID'],
    ]) {
        const f = fixture();
        f.bus.on(settings, handler);
        assert.equal(await f.submit(), status);
    }
});

test('T09–12 invalidated awaits cannot enter the next listener or abort a new request', async () => {
    for (const reload of [true, false]) {
        const f = fixture();
        const gate = Promise.withResolvers();
        let calls = 0;
        f.bus.on(prompt, async data => { await gate.promise; data.abort(); });
        f.bus.on(prompt, () => calls++);
        const pending = f.submit();
        if (reload) f.reload();
        else f.state.requests.get('A').expired = true;
        gate.resolve();
        assert.equal(await pending, 'STALE');
        assert.equal(calls, 0);
    }
});

test('T10 T21 abort settles immediately while another same-run request completes', async () => {
    const f = fixture();
    f.bus.on(settings, async data => {
        if (data.messages[0].content === 'A') {
            data.abort();
            await new Promise(resolve => setImmediate(resolve));
        } else data.messages[0].content += '!';
    });
    const [a, b] = await Promise.all([f.submit('A'), f.submit('B')]);
    assert.equal(a, 'ABORTED');
    assert.equal(b.messages[0].content, 'B!');
});

test('T16 actual sendOpenAIRequest awaits settings, suppresses re-entry only on the JS path', async t => {
    const f = fixture();
    const previous = globalThis.window;
    globalThis.window = { SillyTavern: { getContext: () => ({ eventSource: f.bus }) } };
    t.after(() => { globalThis.window = previous; });
    const requests = [];
    t.mock.method(globalThis, 'fetch', async (url, init) => {
        assert.equal(url, '/api/backends/chat-completions/generate');
        requests.push(JSON.parse(init.body));
        return Response.json({ choices: [] });
    });
    let calls = 0;
    f.bus.on(settings, async data => {
        if (++calls > 3) throw Error('recursive');
        await sendOpenAIRequest('quiet', [{ ...data.messages[0], content: 'inner' }]);
        data.messages[0].content = 'outer';
    });
    f.bus.on(settings, data => { data.max_tokens = 15; });
    const result = await f.submit();
    assert.equal(calls, 1);
    assert.equal(result.messages[0].content, 'outer');
    assert.equal(requests.length, 1);
    assert.equal(requests[0].max_tokens, 15);
    assert.doesNotMatch(JSON.stringify(requests), /_rikkaId|row-A/);
    assert.equal(requests[0].messages[0].content, 'inner');
    const service = readFileSync('app/src/main/java/me/rerere/rikkahub/service/ChatService.kt', 'utf8');
    assert.match(service, /generationHooks = events\.hooks/);
    assert.doesNotMatch(service.slice(service.lastIndexOf('val result = generateForAssistant('),
        service.indexOf('private suspend fun handleMessageComplete')), /generationHooks =/);
});

test('P01 competing native snapshots consume prompt once exactly once and await its promise', async () => {
    const f = fixture();
    const gate = Promise.withResolvers();
    let entered = 0, calls = 0;
    f.bus.on(prompt, async () => { entered++; await gate.promise; });
    f.bus.once(prompt, async data => {
        calls++;
        await new Promise(resolve => setImmediate(resolve));
        data.chat[0].content += '!';
    });
    const pending = [f.submit('A'), f.submit('B')];
    assert.equal(entered, 2);
    gate.resolve();
    const results = await Promise.all(pending);
    assert.equal(calls, 1);
    assert.equal(results.filter(r => r.messages[0].content.endsWith('!')).length, 1);
});

test('P01 JS and native settings snapshots share ST once and helper eventOnce consumption', async t => {
    const f = fixture();
    const previous = globalThis.window;
    globalThis.window = { SillyTavern: { getContext: () => ({ eventSource: f.bus }) } };
    t.after(() => { globalThis.window = previous; });
    const { createEventApi } = await import('../../app/src/main/assets/st-runtime/shims/event-shims.js?p01');
    const api = createEventApi(true);
    const gate = Promise.withResolvers();
    let entered = 0, native = 0, helper = 0;
    f.bus.on(settings, async () => { entered++; await gate.promise; });
    f.bus.once(settings, async () => { native++; });
    api.eventOnce(settings, async () => { helper++; });
    const js = f.bus.emitJsSettings({ messages: [] });
    const request = f.submit();
    assert.equal(entered, 2);
    gate.resolve();
    await Promise.all([js, request]);
    assert.deepEqual([native, helper], [1, 1]);
});

test('F20 preserves extension ownership even when its generation switch is off', async () => {
    const f = fixture();
    f.bus.on(settings, () => {});
    globalThis.EjsTemplate = { evalTemplate() { assert.fail('host must not call the extension'); } };
    try {
        assert.equal((await f.submit()).extensionEjs, true);
    } finally {
        delete globalThis.EjsTemplate;
    }
    assert.equal((await f.submit()).extensionEjs, undefined);
});
