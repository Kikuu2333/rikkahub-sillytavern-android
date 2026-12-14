import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { getChatMessages, setChatMessages, setChatMessage } from '../../app/src/main/assets/st-runtime/shims/chat-shims.js';
import { getVariables, replaceVariables, updateVariablesWith } from '../../app/src/main/assets/st-runtime/shims/variable-shims.js';
import { createMessageApi } from '../../app/src/main/assets/st-runtime/shims/message-data.js';

const message = { type: 'message', message_id: 0 };

// This bridge only records requests and supplies immutable native projections.
// Validation, storage and session races are tested against Kotlin production code.
function fixture(t, count = 2) {
    const before = globalThis.window;
    const requests = [], reads = [];
    const raw = {
        id: 'node', message_id: 0, swipe_id: count - 1, name: 'character', is_system: false,
        swipes: ['first', 'second'].slice(0, count), mes: count === 1 ? 'first' : 'second',
        swipe_ids: ['a', 'b'].slice(0, count), revisions: ['0', '4'].slice(0, count),
        variables: [{ nested: { a: 1 } }, { b: 2 }].slice(0, count),
    };
    const source = { token: '1', snapshot: { chat: 'A', rows: [raw], offset: 0 } };
    const bridge = {
        readMessageRows(request) { reads.push(JSON.parse(request)); return JSON.stringify(source); },
        commitMessageRows(request) { requests.push(JSON.parse(request)); return true; },
    };
    const api = createMessageApi(bridge);
    globalThis.window = {
        RikkaBridge: bridge, __rikkaMessages: api, SillyTavern: { getContext: () => ({ chat: [raw] }) },
    };
    t.after(() => { globalThis.window = before; });
    return { raw, source, bridge, reads, requests, last: () => requests.at(-1).patches[0] };
}

test('A01 single swipe and direct JSR share a target', async t => {
    const f = fixture(t, 1);
    assert.deepEqual(getChatMessages(0)[0].data, getVariables(message));
    replaceVariables({ x: 3 }, message);
    const direct = f.last();
    await setChatMessage({ data: { x: 3 } }, 0);
    assert.deepEqual(f.last(), direct);
    assert.deepEqual(direct.changes, [{ id: 'a', revision: '0', value: { x: 3 } }]);
});

test('A02/A03 selected data and all swipe values have independent references', async t => {
    const f = fixture(t);
    const [regular] = getChatMessages(0);
    const [swiped] = getChatMessages(0, { include_swipes: true });
    assert.deepEqual(regular.data, { b: 2 });
    assert.deepEqual(swiped.swipes_data, f.raw.variables);
    regular.data.b = 9;
    swiped.swipes_data[0].nested.a = 3;
    assert.equal(regular.swipes_data[1].b, 2);
    assert.equal(f.raw.variables[0].nested.a, 1);
    await setChatMessages([{ message_id: 0, swipes_data: [{ a: 3 }, { b: 5 }] }]);
    assert.deepEqual(f.last().changes.map(c => c.value), [{ a: 3 }, { b: 5 }]);
});

test('A04/A18 stale full array never echoes the untouched selected branch', async t => {
    const f = fixture(t);
    const [snapshot] = getChatMessages(0, { include_swipes: true });
    f.raw.variables[1] = { concurrent: true };
    f.raw.revisions[1] = '5';
    snapshot.swipes_data[0].new = true;
    await setChatMessages([snapshot]);
    assert.deepEqual(f.last().changes.map(c => c.id), ['a']);
    assert.deepEqual(f.last().edits, {});
    await setChatMessages([{ message_id: 0, swipes_data: [, { sparse: 1 }] }]);
    assert.deepEqual(f.last().changes, [{ id: 'b', revision: '5', value: { sparse: 1 } }]);
});

test('A05 selected index changes and projection refetch', async t => {
    const f = fixture(t);
    await setChatMessages([{ message_id: 0, swipe_id: 0 }]);
    assert.deepEqual(f.last().edits, { swipe_id: 0 });
    assert.deepEqual(f.last().changes, []);
    f.raw.swipe_id = 0;
    assert.deepEqual(getChatMessages(0)[0].data, { nested: { a: 1 } });
    assert.deepEqual(getVariables(message), { nested: { a: 1 } });
});

test('A06 omitted, empty object, null, short array, clear all, invalid input', async t => {
    const f = fixture(t);
    for (const [fields, ids] of [
        [{}, []], [{ data: undefined }, []], [{ data: {} }, ['b']], [{ data: null }, ['b']],
        [{ swipes_data: [null] }, ['a']], [{ swipes_data: [] }, ['a', 'b']],
    ]) {
        await setChatMessages([{ message_id: 0, ...fields }]);
        assert.deepEqual(f.last().changes.map(c => c.id), ids);
        assert.ok(f.last().changes.every(c => Object.keys(c.value).length === 0));
    }
    for (const fields of [{ data: [] }, { swipes_data: {} }, { swipes_data: [{}, {}, {}] }]) {
        await assert.rejects(setChatMessages([{ message_id: 0, ...fields }]));
    }
    f.source.snapshot.rows = [];
    await assert.rejects(setChatMessages([{ message_id: 7, data: {} }]));
});

test('A07 JSR normal-message branch wins even across duplicate floor patches', async t => {
    const f = fixture(t);
    await setChatMessages([{ message_id: 0, swipe_id: 0, swipes_data: [{ lost: 1 }] },
        { message_id: 0, data: { chosen: 1 } }]);
    assert.deepEqual(f.last().changes, [{ id: 'b', revision: '4', value: { chosen: 1 } }]);
    assert.deepEqual(f.last().edits, {});
});

test('A08 actual bundle call shape carries schema and non-selected variables', async t => {
    const f = fixture(t);
    const [floor] = getChatMessages(0, { include_swipes: true });
    const values = await Promise.all(floor.swipes.map(async (_, i) => ({
        ...floor.swipes_data[i], stat_data: { index: i }, schema: { type: 'object' },
    })));
    await setChatMessages([{ message_id: 0, swipes_data: values }], { refresh: 'none' });
    assert.deepEqual(f.last().changes.map(c => c.value), values);
    assert.equal(f.reads.length, 1);
});

test('A09/A15 panel own UUID and web hidden prefix', t => {
    const f = fixture(t);
    f.raw.message_id = 3;
    f.source.snapshot.offset = 3;
    const panel = createMessageApi(f.bridge, () => true, () => 'node');
    assert.deepEqual(panel.getVariables({ type: 'message' }), { b: 2 });
    assert.deepEqual(f.reads[0], { self: 'node' });
    assert.equal(panel.getChatMessages(0)[0].message_id, 0);
    panel.replaceVariables({}, { type: 'message' });
    assert.equal(f.last().message_id, 3);
    assert.equal(f.requests[0].chat, 'A');
});

test('A11–A16 async updater keeps source, binding, node, branch and revision', async t => {
    const f = fixture(t);
    const pending = updateVariablesWith(async v => ({ ...v, late: true }), message);
    f.source.token = '3';
    f.source.snapshot.chat = 'B';
    f.raw.id = 'replacement';
    f.raw.swipe_ids[1] = 'c';
    await pending;
    assert.equal(f.requests[0].chat, 'A');
    assert.equal(f.requests[0].token, '1');
    assert.equal(f.last().node, 'node');
    assert.deepEqual(f.last().changes, [{ id: 'b', revision: '4', value: { b: 2, late: true } }]);
});

test('A17 removed iframe rejects saved functions and async continuation', async t => {
    const f = fixture(t);
    const source = readFileSync(new URL('../../app/src/main/assets/st-runtime/runtime.js', import.meta.url), 'utf8');
    const start = source.indexOf('window.__rikkaFrameMessages =');
    const body = source.slice(start, source.indexOf('\n};', start) + 3);
    const th = { updateVariablesWith, replaceVariables };
    Function('createMessageApi', 'TavernHelper', 'panelKey', 'reflectMessageWrites', body)(
        createMessageApi, th, () => null, () => {});
    let alive = true;
    const owned = window.__rikkaFrameMessages(() => alive);
    const pending = owned.updateVariablesWith(async v => v, message);
    alive = false;
    assert.throws(() => owned.replaceVariables({}, message), /Expired/);
    await assert.rejects(pending, /Expired/);
    assert.equal(f.requests.length, 0);
});

test('A19 stale bridge rejection is observable', async t => {
    const f = fixture(t);
    f.bridge.commitMessageRows = () => false;
    await assert.rejects(setChatMessages([{ message_id: 0, data: {} }]), /Stale/);
    assert.throws(() => replaceVariables({}, message), /Stale/);
});

test('A24 ordinary text edits do not synthesize variable updates', async t => {
    const f = fixture(t);
    await setChatMessage('plain', 0);
    assert.deepEqual(f.last().edits, { mes: 'plain' });
    assert.deepEqual(f.last().changes, []);
});

test('A12/A14 creation anchors and new swipes carry data without borrowed UUIDs', async t => {
    const f = fixture(t);
    await window.__rikkaMessages.createChatMessages([{ message: 'new', data: { inserted: true } }], { insert_before: 0 });
    assert.equal(f.requests[0].before, 'node');
    assert.deepEqual(f.requests[0].inserts[0].data, { inserted: true });
    await setChatMessages([{ message_id: 0, swipes: ['first', 'second', 'new'], swipes_data: [, , { new: 3 }] }]);
    assert.deepEqual(f.last().changes, []);
    assert.deepEqual(f.last().newVariables, { 2: { new: 3 } });
});

test('A17/A18 whole-page card captures its own UUID and invalidates on removal', async t => {
    const f = fixture(t);
    const source = readFileSync(new URL('../../app/src/main/assets/webui/app.js', import.meta.url), 'utf8');
    const from = source.indexOf('  const original = { ...tavernApi };');
    const code = source.slice(from, source.indexOf('  window.TavernHelper = window.TavernHelper', from));
    Function('tavernApi', 'createMessageApi', 'messageBridge', 'pageMessages', 'optionScope', code)(
        {}, createMessageApi, f.bridge, window.__rikkaMessages, o => o?.type);
    let connected = true;
    const bound = window.__messageMethods('b', () => connected);
    const option = { type: 'message' };
    assert.deepEqual(bound.getVariables(option), { b: 2 });
    assert.deepEqual(f.reads[0], { self: 'b' });
    bound.replaceVariables({ card: 1 }, option);
    assert.equal(f.requests[0].owner, 'b');
    assert.equal(f.last().changes[0].id, 'b');
    const pending = bound.updateVariablesWith(async old => old, option);
    connected = false;
    await assert.rejects(pending, /Expired/);
});

test('A20 raw ST save commits just the changed branch synchronously, with the original token', t => {
    const f = fixture(t);
    const source = readFileSync(new URL('../../app/src/main/assets/st-runtime/runtime.js', import.meta.url), 'utf8');
    const section = (from, to) => source.slice(source.indexOf(from), source.indexOf(to, source.indexOf(from)));
    const code = section('let chatFingerprintParts =', 'function pullMetadata()') +
        section('function saveChat() {', 'function saveMetadataDebounced()') +
        'return {pullChat, saveChat};';
    const state = {};
    const raw = Function('state', 'callBridge', 'createMessageApi', 'safeWarn', code)(
        state, (method, arg) => f.bridge[method](arg), createMessageApi, assert.fail);
    raw.pullChat(true);
    state.chat[0].variables[0].nested.a = 5;
    f.source.token = '3';
    raw.saveChat();
    assert.equal(f.requests[0].token, '1');
    assert.deepEqual(f.last().changes, [{ id: 'a', revision: '0', value: { nested: { a: 5 } } }]);
    raw.saveChat();
    assert.equal(f.requests.length, 1);
});

test('A11/A19 duplicate rows cannot smuggle an expired patch into a fresh snapshot', async t => {
    const f = fixture(t);
    const [old] = getChatMessages(0);
    old.data = { stale: true };
    f.raw.id = 'replacement';
    const [fresh] = getChatMessages(0, { include_swipes: true });
    await assert.rejects(setChatMessages([old, fresh]), /Mixed message snapshots/);
    assert.equal(f.requests.length, 0);
    await setChatMessages([{ message_id: '0', data: { current: true } }]);
    assert.equal(f.last().node, 'replacement');
});

test('A11 replaceVariables keeps the stamp when a caller builds a fresh object from a read', t => {
    const f = fixture(t);
    const data = getVariables(message);
    f.raw.id = 'other';
    f.raw.swipe_ids[1] = 'replacement';
    replaceVariables({ ...data, edited: 1 }, message);
    assert.equal(f.last().node, 'node');
    assert.equal(f.last().changes[0].id, 'b');
    assert.equal(f.reads.length, 1);
});
