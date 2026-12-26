import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { getChatMessages, setChatMessages, setChatMessage } from '../../app/src/main/assets/st-runtime/shims/chat-shims.js';
import { getAllVariables, getVariables, replaceVariables, updateVariablesWith } from '../../app/src/main/assets/st-runtime/shims/variable-shims.js';
import { createMessageApi } from '../../app/src/main/assets/st-runtime/shims/message-data.js';
import { createVariablePort } from '../../app/src/main/assets/st-runtime/shims/variable-port.js';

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

for (const id of [1, -1]) test('P01 data inheritance resolves explicit target ' + id, async t => {
    const f = fixture(t);
    const [source] = getChatMessages(0);
    f.source.snapshot.rows = [{ ...f.raw, message_id: 1, id: 'next', swipe_ids: ['c', 'd'] }];
    await setChatMessages([{ message_id: id, data: source.data }]);
    assert.equal(f.last().node, 'next');
    assert.equal(f.last().changes[0].id, 'd');
    assert.deepEqual(f.last().changes[0].value, { b: 2 });
});

test('P01 concurrent MVU initialization loses provenance after floor reuse', async t => {
    const f = fixture(t);
    const [first] = getChatMessages(0, { include_swipes: true });
    const pending = Promise.all(first.swipes.map(async (_, i) => ({
        ...first.swipes_data[i], schema: {}, stat_data: { i },
    })));
    f.raw.id = 'replacement';
    f.raw.swipe_ids = ['c', 'd'];
    getChatMessages(0, { include_swipes: true });
    await assert.rejects(setChatMessages([{ message_id: 0, swipes_data: await pending }]));
    assert.equal(f.requests.length, 0);
});

function rawChat(t) {
    const f = fixture(t);
    const source = readFileSync(new URL('../../app/src/main/assets/st-runtime/runtime.js', import.meta.url), 'utf8');
    const section = (from, to) => source.slice(source.indexOf(from), source.indexOf(to, source.indexOf(from)));
    const code = section('let chatFingerprintParts =', 'function pullMetadata()') +
        section('function saveChat() {', 'function saveMetadataDebounced()') +
        'return {pullChat, saveChat};';
    const state = {}, warnings = [];
    const api = Function('state', 'callBridge', 'createMessageApi', 'safeWarn', code)(
        state, (method, arg) => f.bridge[method](arg), createMessageApi, msg => warnings.push(msg));
    api.pullChat(true);
    state.chat[0].variables[0].nested.a = 8;
    return { ...f, ...api, state, warnings };
}

test('P02 API success acknowledges only its own swipe', t => {
    const f = rawChat(t);
    replaceVariables({ selected: 1 }, message);
    f.saveChat();
    assert.equal(f.requests.length, 2);
    assert.deepEqual(f.last().changes, [{ id: 'a', revision: '0', value: { nested: { a: 8 } } }]);
});

test('P02 failed save and refresh preserve dirty data with original revision', t => {
    const f = rawChat(t);
    const commit = f.bridge.commitMessageRows;
    f.bridge.commitMessageRows = () => false;
    f.saveChat();
    f.raw.revisions[0] = '9';
    f.raw.variables[0] = { other: 4 };
    f.pullChat(true);
    f.bridge.commitMessageRows = commit;
    f.saveChat();
    assert.equal(f.warnings.length, 1);
    assert.deepEqual(f.last().changes, [{ id: 'a', revision: '0', value: { nested: { a: 8 } } }]);
});

test('P02 API content refresh preserves unsaved ST branches and fields', async t => {
    const f = rawChat(t);
    f.state.chat[0].name = 'local';
    f.raw.mes = 'remote edit';
    await setChatMessages([{ message_id: 0, message: 'edited' }]);
    f.saveChat();
    assert.equal(f.last().edits.name, 'local');
    assert.equal(f.last().changes[0].value.nested.a, 8);
});

test('P05 delete validates observed identity and live binding on the whole-page card', async t => {
    const f = fixture(t);
    const source = readFileSync(new URL('../../app/src/main/assets/webui/app.js', import.meta.url), 'utf8');
    const from = source.indexOf('  const original = { ...tavernApi };');
    const code = source.slice(from, source.indexOf('  window.TavernHelper = window.TavernHelper', from));
    Function('tavernApi', 'createMessageApi', 'messageBridge', 'pageMessages', 'optionScope', code)(
        {}, createMessageApi, f.bridge, window.__rikkaMessages, o => o?.type);
    let alive = true;
    const card = window.__messageMethods('b', () => alive);
    card.getChatMessages(0);
    const expired = Promise.resolve().then(() => card.deleteChatMessages([0]));
    alive = false;
    await assert.rejects(expired, /Expired/);
    const other = window.__messageMethods('b', () => true);
    other.getChatMessages(0);
    f.raw.id = 'new';
    await assert.rejects(other.deleteChatMessages([0]), /Stale/);
    f.raw.id = 'node';
    f.source.token = '3';
    await assert.rejects(other.deleteChatMessages(0), /Stale/);
    assert.equal(f.requests.length, 0);
    const current = window.__messageMethods('b', () => true);
    await current.deleteChatMessages(0);
    assert.equal(f.requests[0].delete, true);
    assert.equal(f.requests[0].owner, 'b');
    assert.equal(f.last().node, 'node');
});

test('P06 cold Panel uses count and targeted identities without a local chat', async t => {
    const f = fixture(t);
    const { getLastMessageId } = await import('../../app/src/main/assets/st-runtime/shims/util-shims.js');
    const { deleteChatMessages, rotateChatMessages } = await import('../../app/src/main/assets/st-runtime/shims/chat-shims.js');
    window.SillyTavern.getContext = () => ({ chat: [] });
    f.source.snapshot.count = 2;
    f.source.snapshot.last = 'second';
    assert.equal(getLastMessageId(), 1);
    replaceVariables({ x: 1 }, message);
    assert.equal(getLastMessageId(), 1);
    f.source.snapshot.rows.push({ ...f.raw, id: 'second', message_id: 1 });
    await rotateChatMessages(0, -1, 2);
    assert.equal(f.requests.at(-1).rotate, 1);
    assert.equal(getLastMessageId(), 1);
    f.source.snapshot.chat = 'B';
    await assert.rejects(deleteChatMessages([1]), /Stale/);
    assert.ok(f.reads.every(q => q.count || q.identities || q.range === 0));
});

test('P07 YAML preview only for absent variables, explicit clear and saved state survive reads', t => {
    const f = fixture(t);
    const yaml = { stat_data: { v: 1 } };
    f.bridge.messageDefaults = () => yaml;
    f.raw.variables[1] = {};
    f.raw.variables_present = [true, false];
    const api = window.__rikkaMessages;
    const preview = api.getMvuData(message);
    assert.deepEqual(preview, yaml);
    preview.stat_data.v = 9;
    assert.equal(yaml.stat_data.v, 1);
    assert.deepEqual(api.getVariables(message), {});
    assert.equal(f.requests.length, 0);
    api.replaceVariables({}, message);
    assert.deepEqual(f.last().changes[0].value, {});
    f.raw.variables_present[1] = true;
    assert.deepEqual(api.getMvuData(message), {});
    f.raw.variables[1] = { saved: 4 };
    assert.deepEqual(createMessageApi(f.bridge).getMvuData(message), { saved: 4 });
});

test('P01 copying swipes_data inherits values on destination IDs, including explicit empty', async t => {
    const f = fixture(t);
    f.raw.variables[0] = {};
    const [source] = getChatMessages(0, { include_swipes: true });
    f.source.snapshot.rows = [{ ...f.raw, message_id: 1, id: 'destination', swipe_ids: ['c', 'd'] }];
    await setChatMessages([{ message_id: 1, swipes_data: source.swipes_data }]);
    assert.deepEqual(f.last().changes.map(c => c.id), ['c', 'd']);
    assert.equal(f.last().node, 'destination');
});

test('P01 stamped MVU read stays bound when a second read observes another node', async t => {
    const f = fixture(t);
    const [stale] = getChatMessages(0, { include_swipes: true });
    f.raw.id = 'replacement';
    getChatMessages(0);
    stale.swipes_data[0].x = 1;
    f.bridge.commitMessageRows = request => {
        const node = JSON.parse(request).patches[0].node;
        assert.equal(node, 'node');
        return node === f.raw.id;
    };
    await assert.rejects(setChatMessages([stale]), /Stale/);
});

test('P05 old iframe cannot call deletion after removal or retarget a negative ID', async t => {
    const f = fixture(t);
    const { deleteChatMessages } = await import('../../app/src/main/assets/st-runtime/shims/chat-shims.js');
    const source = readFileSync(new URL('../../app/src/main/assets/st-runtime/runtime.js', import.meta.url), 'utf8');
    const start = source.indexOf('window.__rikkaFrameMessages =');
    const body = source.slice(start, source.indexOf('\n};', start) + 3);
    Function('createMessageApi', 'TavernHelper', 'panelKey', 'reflectMessageWrites', body)(
        createMessageApi, { getChatMessages, deleteChatMessages }, () => null, () => {});
    let active = true;
    const api = window.__rikkaFrameMessages(() => active);
    api.getChatMessages(-1);
    f.raw.id = 'replacement';
    await assert.rejects(api.deleteChatMessages([-1]), /Stale/);
    active = false;
    assert.throws(() => api.deleteChatMessages([0]), /Expired/);
    assert.equal(f.requests.length, 0);
});

test('P01/P05 deleting a read floor invalidates a pending reconstructed swipe array', async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    const [old] = api.getChatMessages(0, { include_swipes: true });
    const pending = Promise.all(old.swipes_data.map(async v => ({ ...v, schema: {} })));
    await api.deleteChatMessages([0]);
    f.raw.id = 'reused';
    api.getChatMessages(0);
    await assert.rejects(api.setChatMessages([{ message_id: 0, swipes_data: await pending }]), /Ambiguous/);
    assert.equal(f.requests.length, 1);
});

test('R01 pending A text never follows an API switch to B', async t => {
    const f = rawChat(t);
    Object.assign(f.raw, { swipe_id: 0, mes: 'first' });
    f.pullChat(true);
    f.state.chat[0].mes = 'edited A';
    const commit = f.bridge.commitMessageRows;
    f.bridge.commitMessageRows = request => {
        Object.assign(f.raw, { swipe_id: 1, mes: 'second' });
        return commit(request);
    };
    await setChatMessages([{ message_id: 0, swipe_id: 1 }], { refresh: 'none' });
    f.saveChat();
    assert.equal(f.last().edits.mes, undefined);
    assert.equal(f.last().changes[0].id, 'a');
    assert.match(f.warnings[0], /Rejected/);
});

async function initialize(row) {
    const swipes_data = await Promise.all(row.swipes.map(async (_, i) => ({
        ...structuredClone(row.swipes_data[i]), schema: {}, stat_data: { i },
    })));
    return setChatMessages([{ message_id: 0, swipes_data }]);
}

test('R02 MVU initialization after observing a new revision keeps fresh evidence', async t => {
    const f = fixture(t);
    const [old] = getChatMessages(0, { include_swipes: true });
    f.raw.variables[1].b = 3;
    f.raw.revisions[1] = '5';
    const [fresh] = getChatMessages(0, { include_swipes: true });
    await initialize(fresh);
    assert.equal(f.last().changes[1].revision, '5');
    await assert.rejects(initialize(old));
    assert.equal(f.requests.length, 1);
});

test('R02 stamped rebind of a replaced floor permits deletion', async t => {
    const f = fixture(t);
    const [old] = getChatMessages(0);
    f.raw.id = 'next';
    f.raw.swipe_ids = ['c', 'd'];
    const [fresh] = getChatMessages(0);
    fresh.data.v = 1;
    await setChatMessages([fresh]);
    await window.__rikkaMessages.deleteChatMessages([0]);
    assert.equal(f.last().node, 'next');
    await assert.rejects(initialize(old));
});

for (const [action, ids, selected] of [
    ['delete', ['a'], 0], ['append', ['a', 'b', 'c'], 1], ['reorder', ['b', 'a'], 1],
]) test('R01 rejects branch content on ' + action + ' while following variable UUID', t => {
    const f = rawChat(t);
    const row = f.state.chat[0];
    Object.assign(row, { mes: 'edit', name: 'nick', is_system: true });
    row.swipes[0] = 'dirty';
    const swipes = ids.map(id => ({ a: 'first', b: 'second', c: 'third' })[id]);
    Object.assign(f.raw, { swipe_ids: ids, swipe_id: selected, mes: swipes[selected], swipes,
        variables: ids.map(() => ({})), revisions: ids.map(() => '0') });
    f.pullChat(true);
    f.saveChat();
    assert.deepEqual(f.last().edits, {});
    assert.equal(f.last().changes[0].id, 'a');
    assert.equal(f.warnings.length, 4);
});

test('R01 conflicting remote text rejects only the pending text on refresh', t => {
    const f = rawChat(t);
    Object.assign(f.state.chat[0], { mes: 'local', name: 'nick' });
    f.raw.mes = f.raw.swipes[1] = 'remote';
    f.pullChat(true);
    f.saveChat();
    assert.deepEqual(f.last().edits, { name: 'nick' });
    assert.deepEqual(f.last().expected, { name: null });
    assert.match(f.warnings[0], /mes/);
    assert.equal(f.state.chat[0].mes, 'remote');
});

test('R01 pending selection and swipe texts reject conflicting JSR refresh', async t => {
    const f = rawChat(t);
    f.state.chat[0].swipe_id = 0;
    f.state.chat[0].swipes[0] = 'mine';
    const commit = f.bridge.commitMessageRows;
    f.bridge.commitMessageRows = request => {
        f.raw.swipes[0] = 'remote';
        return commit(request);
    };
    await setChatMessages([{ message_id: 0, swipes: ['remote', 'second'] }]);
    f.saveChat();
    assert.deepEqual(f.last().edits, { swipe_id: 0 });
    assert.match(f.warnings[0], /swipes/);
});

test('R01 direct mixed selection cannot redirect name, hidden or text', t => {
    const f = rawChat(t);
    Object.assign(f.state.chat[0], { swipe_id: 0, name: 'local', is_system: true, mes: 'edit' });
    f.saveChat();
    assert.deepEqual(f.last().edits, { swipe_id: 0 });
    assert.ok(f.warnings.length >= 3);
});

test('R01 failed raw content save retains its original compare value', t => {
    const f = rawChat(t);
    f.state.chat[0].mes = 'local';
    const commit = f.bridge.commitMessageRows;
    f.bridge.commitMessageRows = req => { commit(req); return false; };
    f.saveChat();
    f.pullChat(true);
    f.saveChat();
    assert.deepEqual(f.requests[0], f.requests[1]);
    assert.deepEqual(f.last().expected, { mes: 'second' });
    assert.equal(f.last().selected, 1);
});

test('R02 consecutive fresh reads and rebuilt writes after a remote update', async t => {
    const f = fixture(t);
    const commit = f.bridge.commitMessageRows;
    f.bridge.commitMessageRows = req => {
        const ok = commit(req);
        for (const change of f.last().changes) {
            const i = f.raw.swipe_ids.indexOf(change.id);
            f.raw.variables[i] = change.value;
            f.raw.revisions[i] = String(+change.revision + 1);
        }
        return ok;
    };
    const read = () => getChatMessages(0, { include_swipes: true })[0];
    await initialize(read());
    const old = read();
    f.raw.variables[1].b = 4;
    f.raw.revisions[1] = '6';
    await initialize(read());
    await initialize(read());
    read();
    await assert.rejects(initialize(old), /Ambiguous/);
    assert.equal(f.requests.length, 3);
    assert.equal(f.raw.variables[1].b, 4);
});

test('R02 explicit clear requires stamped recovery and rejects detached legacy values', async t => {
    const f = fixture(t);
    const [old] = getChatMessages(0);
    f.raw.variables[1] = {};
    f.raw.revisions[1] = '5';
    const [fresh] = getChatMessages(0, { include_swipes: true });
    await assert.rejects(initialize(old), /Ambiguous/);
    fresh.swipes_data[1].confirmed = true;
    await setChatMessages([fresh]);
    assert.equal(f.last().changes[0].revision, '5');
    await assert.rejects(initialize(old), /Ambiguous/);
});

test('R02 failed rebind retains last address, success protects replacement against another reuse', async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    Object.assign(f.source.snapshot, { count: 1, last: 'node' });
    api.getLastMessageId();
    api.getChatMessages(-1);
    f.raw.id = 'new';
    const [fresh] = api.getChatMessages(-1);
    fresh.data.answer = 42;
    const commit = f.bridge.commitMessageRows;
    f.bridge.commitMessageRows = () => false;
    await assert.rejects(api.setChatMessages([fresh]), /Stale/);
    await assert.rejects(api.deleteChatMessages([-1]), /Stale/);
    f.bridge.commitMessageRows = commit;
    await api.setChatMessages([fresh]);
    f.raw.id = 'newer';
    await assert.rejects(api.deleteChatMessages([0]), /Stale/);
    f.raw.id = 'new';
    await api.deleteChatMessages([-1]);
    assert.equal(f.last().node, 'new');
});

test('R02 an external selection needs stamped confirmation before rotation', async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    api.getChatMessages(0);
    f.raw.swipe_id = 0;
    const [fresh] = api.getChatMessages(0);
    Object.assign(f.source.snapshot, { count: 2, last: 'other' });
    f.source.snapshot.rows.push({ ...f.raw, id: 'other', message_id: 1 });
    assert.throws(() => api.rotate(0, 1, 2), /Stale/);
    assert.equal(f.requests.length, 0);
    fresh.data.confirmed = true;
    await api.setChatMessages([fresh]);
    api.rotate(0, 1, 2);
    assert.equal(f.requests[1].rotate, 1);
});

test('R02 a post-commit lookup discovering a different occupant cannot auto-rebind', async t => {
    const f = fixture(t);
    await setChatMessages([{ message_id: 0, data: { v: 1 } }]);
    f.raw.id = 'replacement';
    f.raw.swipe_ids = ['x', 'y'];
    await assert.rejects(setChatMessages([{ message_id: 0, swipes_data: [{ old: true }, {}] }]), /Ambiguous/);
    assert.equal(f.requests.length, 1);
});

test('R01 removing a whole dirty node reports the rejected edit', t => {
    const f = rawChat(t);
    f.state.chat[0].mes = 'local';
    f.source.snapshot.rows = [];
    f.pullChat(true);
    f.saveChat();
    assert.equal(f.requests.length, 0);
    assert.match(f.warnings[0], /deleted node/);
});

function revisionFixture(t) {
    const f = fixture(t);
    Object.assign(f.raw, { swipe_id: 0, mes: 'first', variables: [{ x: 1 }, { y: 2 }], revisions: ['0', '0'] });
    const record = f.bridge.commitMessageRows;
    f.bridge.commitMessageRows = request => {
        record(request);
        for (const { id, revision, value } of f.last().changes) {
            const i = f.raw.swipe_ids.indexOf(id);
            assert.equal(revision, f.raw.revisions[i]);
            f.raw.variables[i] = value;
            f.raw.revisions[i] = String(+revision + 1);
        }
        return true;
    };
    const api = window.__rikkaMessages;
    const read = () => api.getChatMessages(0, { include_swipes: true })[0];
    const detach = () => read().swipes_data.map(v => ({ ...v, schema: {} }));
    const submit = swipes_data => api.setChatMessages([{ message_id: 0, swipes_data }]);
    return { ...f, api, read, detach, submit };
}

for (const reread of [true, false]) test('R02.1 old clone after local write, reread=' + reread, async t => {
    const f = revisionFixture(t);
    const detached = f.detach();
    f.api.replaceVariables({ x: 999 }, { message_id: 0 });
    if (reread) f.read();
    await assert.rejects(f.submit(detached), /Ambiguous/);
    assert.deepEqual(f.raw.variables, [{ x: 999 }, { y: 2 }]);
    assert.deepEqual(f.raw.revisions, ['1', '0']);
    assert.equal(f.requests.length, 1);
});

test('R02.1 successive writes preserve guards across implicit reads and remote changes', async t => {
    const f = revisionFixture(t);
    const first = f.detach();
    f.api.replaceVariables({ x: 5 }, message);
    const second = f.detach();
    f.api.replaceVariables({ x: 6 }, message);
    f.raw.variables[1] = { y: 20 };
    f.raw.revisions[1] = '1';
    f.api.replaceVariables({ x: 999 }, message);
    await assert.rejects(f.submit(first), /Ambiguous/);
    await assert.rejects(f.submit(second), /Ambiguous/);
    assert.deepEqual(f.raw.variables, [{ x: 999 }, { y: 20 }]);
    await initialize(f.read());
    await initialize(f.read());
    await initialize(f.read());
    const fresh = f.read();
    fresh.swipes_data[0] = { x: 42 };
    await f.api.setChatMessages([fresh]);
    assert.deepEqual(f.raw.variables[0], { x: 42 });
    await f.api.deleteChatMessages([0]);
    assert.equal(f.requests.at(-1).delete, true);
});

test('R02.1 local clear cannot be undone by a detached clone', async t => {
    const f = revisionFixture(t);
    const old = f.detach();
    f.api.replaceVariables({}, message);
    await assert.rejects(f.submit(old), /Ambiguous/);
    assert.deepEqual(f.raw.variables[0], {});
});

test('R02.1 implicit relative lookup respects the absolute guard after a local write', async t => {
    const f = revisionFixture(t);
    const old = f.detach();
    f.api.replaceVariables({ x: 999 }, message);
    await assert.rejects(f.api.setChatMessages([{ message_id: -1, swipes_data: old }]), /Ambiguous/);
    assert.equal(f.raw.variables[0].x, 999);
});

test('R02.1 remote change between local acknowledgement and implicit read protects both branches', async t => {
    const f = revisionFixture(t);
    const old = f.detach();
    f.api.replaceVariables({ x: 999 }, message);
    f.raw.variables[1].y = 20;
    f.raw.revisions[1] = '1';
    old[0].x = 999;
    await assert.rejects(f.submit(old), /Ambiguous/);
    assert.equal(f.raw.variables[1].y, 20);
    await f.submit(f.detach());
    assert.equal(f.raw.variables[1].y, 20);
});

const runtimeSource = readFileSync(new URL('../../app/src/main/assets/st-runtime/runtime.js', import.meta.url), 'utf8');
function section(start, end) {
    const pos = runtimeSource.indexOf(start);
    return runtimeSource.slice(pos, runtimeSource.indexOf(end, pos) + end.length);
}

function publisher(raw) {
    Function('createMessageApi', 'TavernHelper', 'panelKey', 'reflectMessageWrites',
        section('window.__rikkaFrameMessages =', '\n};'))(
        createMessageApi, { getChatMessages, setChatMessages, updateVariablesWith }, () => null, () => {});
    const frame = {};
    const owner = { publishers: new Set([frame]), updatingMessage: true };
    const api = window.__rikkaFrameMessages(() => true, owner, frame);
    return {
        enter() {
            owner.eventTarget = { index: 0, node: raw.id, branch: raw.swipe_ids[raw.swipe_id],
                revision: raw.revisions[raw.swipe_id], text: raw.mes };
        },
        read: () => api.getChatMessages(0, { include_swipes: true })[0],
        write: swipes_data => api.setChatMessages([{ message_id: 0, swipes_data }]),
        api,
    };
}

for (const scenario of ['A external write', 'B acknowledged write', 'C node replacement', 'C swipe replacement']) {
    test('P01-' + scenario + ' cannot rebind detached data on publisher entry', async t => {
        const f = fixture(t, 1);
        const p = publisher(f.raw);
        const first = p.read();
        const old = first.swipes_data.map(v => ({ ...v }));
        if (scenario.startsWith('C')) {
            if (scenario.includes('node')) f.raw.id = 'replacement';
            else f.raw.swipe_ids[0] = 'replacement';
        } else {
            if (scenario.startsWith('B')) {
                await p.write([{ nested: { a: 999 } }]);
                assert.equal(f.requests.length, 1);
            }
            f.raw.revisions[0] = '1';
        }
        f.raw.variables[0] = { nested: { a: 999 } };
        if (!scenario.startsWith('C')) {
            p.read();
            await assert.rejects(p.write(old), /Ambiguous swipe/);
        }
        const count = f.requests.length;
        p.enter();
        const fresh = p.read();
        await assert.rejects(p.write(old), /Ambiguous swipe/);
        await assert.rejects(p.write(first.swipes_data), /Mixed message contexts/);
        assert.equal(f.requests.length, count);
        fresh.swipes_data[0].nested.a++;
        await p.write(fresh.swipes_data);
        assert.equal(f.last().changes[0].value.nested.a, 1000);
        assert.equal(f.last().expected.revision, f.raw.revisions[0]);
    });
}

test('P01 old event array cannot acquire a newer revision via a relative address', async t => {
    const f = fixture(t, 1);
    const p = publisher(f.raw);
    p.enter();
    const old = p.read().swipes_data.map(v => ({ ...v }));
    f.raw.revisions[0] = '1';
    f.raw.variables[0] = { nested: { a: 999 } };
    p.enter();
    await assert.rejects(p.api.setChatMessages([{ message_id: -1, swipes_data: old }]), /Ambiguous swipe/);
    assert.equal(f.requests.length, 0);
});

test('P01 pending updater cannot move to a later event on the same branch', async t => {
    const f = fixture(t, 1);
    const p = publisher(f.raw);
    p.enter();
    const pending = p.api.updateVariablesWith(async v => v, message);
    p.enter();
    p.read();
    await assert.rejects(pending, /Expired/);
    assert.equal(f.requests.length, 0);
});

for (const operation of ['swipe', 'update']) {
    for (const result of ['accepted', 'rejected', 'unchanged']) {
        test('P02 ' + operation + ' ' + result + ' leaves business events to native receipts', async t => {
            const { raw } = fixture(t);
            const calls = [], events = [], dom = [];
            const { swipe, update } = Function('state', 'callBridge', 'eventSource', 'chatDom', `
                const rawSource = { token: '1', chat: 'A' };
                const panelKey = () => null, reflectMessageWrites = () => {}, safeWarn = () => {};
                const chatFingerprintParts = [{ ...state.chat[0], ids: state.chat[0].swipe_ids }];
                ${section('const variableSnapshots =', '\n}')}
                rememberVariables(state.chat[0]);
                ${section('const contentFields =', '\n}')}
                ${section('function pushChatContent()', '\n}')}
                ${section('const stSwipeFacade =', '\n};')}
                ${section('function stUpdateMessageBlock(', '\n}')}
                return { swipe: stSwipeFacade, update: stUpdateMessageBlock };
            `)({ chat: [raw] }, (method, request) => {
                calls.push([method, JSON.parse(request).patches[0].edits]);
                return result === 'accepted';
            }, { emit: (...args) => events.push(args) }, { updateMessageBlock: (...args) => dom.push(args) });
            const noop = result === 'unchanged';
            if (operation === 'swipe') await swipe.to(noop ? 1 : 0);
            else update(0, { mes: noop ? raw.mes : 'edited' });
            assert.deepEqual(calls, noop ? [] : [['commitMessageRows', operation === 'swipe' ? { swipe_id: 0 } : { mes: 'edited' }]]);
            assert.equal(dom.length, operation === 'update' ? 1 : 0);
            assert.deepEqual(events, []);
        });
    }
}

for (const via of ['none', 'read', 'MVU']) test('F14.3 cover → menu → letter after revision via ' + via, async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    Object.assign(f.raw, {
        swipe_id: 0, swipes: ['cover', 'menu', 'letter'], swipe_ids: ['a', 'b', 'c'],
        variables: [{ a: 1 }, { b: 1 }, { c: 1 }], revisions: ['1', '1', '1'],
    });
    const [stale] = api.getChatMessages(0);
    f.raw.variables[0].a++;
    f.raw.revisions[0] = '2';
    if (via === 'read') api.getChatMessages(0);
    if (via === 'MVU') api.getMvuData(message);
    for (const swipe_id of [1, 2]) {
        await setChatMessages([{ message_id: 0, swipe_id }]);
        assert.equal(f.last().selected, swipe_id - 1);
        assert.deepEqual(f.last().edits, { swipe_id });
        assert.deepEqual(f.last().changes, []);
        f.raw.swipe_id = swipe_id;
    }
    assert.deepEqual(api.getChatMessages(0)[0].swipes_data, [{ a: 2 }, { b: 1 }, { c: 1 }]);
    await assert.rejects(setChatMessages([{ message_id: 0, swipes_data: structuredClone(stale.swipes_data) }]));
});

test('F14.3 mixed patches, ordinary edits and detached writes keep revision fences', async t => {
    const f = fixture(t);
    getChatMessages(0);
    f.raw.revisions[0] = '1';
    getChatMessages(0);
    const select = { message_id: 0, swipe_id: 0 };
    for (const fields of [{ data: {} }, { message: 'edit' }, { swipes_data: [{}] }, { is_hidden: true }]) {
        await assert.rejects(setChatMessages([{ ...select, ...fields }]), /Ambiguous/);
        await assert.rejects(setChatMessages([select, { message_id: 0, ...fields }]), /Ambiguous/);
    }
    assert.equal(f.requests.length, 0);
    await setChatMessages([select]);
    f.raw.swipe_id = 0;
    await assert.rejects(setChatMessages([{ message_id: 0, data: {} }]), /Ambiguous/);
    const [fresh] = getChatMessages(0);
    fresh.data.ok = true;
    await setChatMessages([fresh]);
    assert.equal(f.last().changes[0].id, 'a');
});

for (const change of ['node', 'selection', 'list', 'chat', 'generation', 'delete', 'insert', 'truncate']) {
    test('F14.3 observed ' + change + ' remains a conflict across refresh and revision', async t => {
        const f = fixture(t);
        const api = window.__rikkaMessages;
        api.getChatMessages(0);
        if (change === 'delete') await api.deleteChatMessages([0]);
        if (change === 'insert') await api.createChatMessages(['new'], { insert_at: 0 });
        if (change === 'truncate') {
            f.source.snapshot.rows = [];
            await assert.rejects(api.setChatMessages([{ message_id: 0, swipe_id: 0 }]));
            f.source.snapshot.rows = [f.raw];
        }
        if (['delete', 'insert', 'truncate', 'node'].includes(change)) f.raw.id = 'new';
        if (change === 'selection') f.raw.swipe_id = 0;
        if (change === 'list') f.raw.swipe_ids.reverse();
        if (change === 'chat') f.source.snapshot.chat = 'B';
        if (change === 'generation') f.source.token = '2';
        api.getChatMessages(0);
        f.raw.revisions[0] = '1';
        api.getChatMessages(0);
        const before = f.requests.length;
        for (const message_id of [0, -1]) {
            await assert.rejects(api.setChatMessages([{ message_id, swipe_id: 0 }]), /Stale|Ambiguous/);
        }
        assert.equal(f.requests.length, before);
    });
}

test('F14.3 independent surfaces and expired document', async t => {
    const f = fixture(t);
    let active = true;
    const inline = createMessageApi(f.bridge, () => active);
    const full = createMessageApi(f.bridge);
    inline.getChatMessages(0);
    f.raw.swipe_id = 0;
    inline.getChatMessages(0);
    const select = [{ message_id: 0, swipe_id: 1 }];
    await assert.rejects(inline.setChatMessages(select));
    await full.setChatMessages(select);
    active = false;
    await assert.rejects(inline.setChatMessages(select), /Expired/);
    assert.equal(f.requests.length, 1);
});

test('F19 aggregate is detached and never advances, taints or clears optimistic reads', async t => {
    const f = fixture(t);
    const history = { guards: new Map(), reads: new Map() };
    const api = window.__rikkaMessages = createMessageApi(f.bridge, undefined, undefined, undefined, undefined, history);
    f.bridge.readAllVariables = () => JSON.stringify(f.raw.variables[f.raw.swipe_id]);
    window.__rikkaVariables = createVariablePort(f.bridge, 'doc', () => true);
    const [old] = getChatMessages(0);
    const stamp = history.reads.get(0);
    f.raw.variables[1] = { stat_data: { score: 1 } };
    f.raw.revisions[1] = '5';
    const state = getAllVariables();
    state.stat_data.score++;
    assert.equal(getAllVariables().stat_data.score, 1);
    assert.equal(f.reads.length, 1);
    assert.equal(history.reads.get(0), stamp);
    assert.equal(history.guards.size, 0);
    // No source for state: the next unstamped update still uses revision 4.
    replaceVariables(state, message);
    assert.equal(f.last().changes[0].revision, '4');
    getChatMessages(0);
    f.raw.revisions[1] = '6';
    getChatMessages(0);
    getAllVariables();
    await assert.rejects(setChatMessages([{ message_id: 0, data: {} }]), /Ambiguous/);
    await api.setChatMessages([{ message_id: 0, swipe_id: 0 }]);
    f.raw.swipe_id = 0;
    getAllVariables();
    assert.equal(history.guards.get(0), null);
    await assert.rejects(setChatMessages([{ message_id: 0, swipes_data: structuredClone(old.swipes_data) }]));
    f.raw.id = 'different';
    getChatMessages(0);
    getAllVariables();
    await assert.rejects(api.setChatMessages([{ message_id: 0, swipe_id: 1 }]), /Stale/);
});

test('R03 scoped bridge failure cannot resurrect a value from another document', t => {
    const { bridge } = fixture(t);
    const option = { type: 'character', character_id: 'card' };
    let valid = true;
    bridge.getScopedVariablesJson = bridge.scopedVariableRequest = () => valid ? '{"old":1}' : '';
    window.__rikkaVariables = createVariablePort(bridge, 'A', () => valid);
    assert.equal(getVariables(option).old, 1);
    valid = false;
    window.__rikkaVariables = createVariablePort(bridge, 'B', () => true);
    assert.throws(() => getVariables(option), /rejected/i);
});

test('R03 pending scoped updater cannot publish through a replacement document', async t => {
    const { bridge } = fixture(t);
    const writes = [];
    bridge.getScopedVariablesJson = () => '{}';
    bridge.replaceScopedVariables = (...args) => writes.push(args);
    bridge.scopedVariableRequest = (key, scope, edit) => {
        if (edit) writes.push([key, scope, edit]);
        return '{}';
    };
    const option = { type: 'script', script_id: 'shared' };
    window.__rikkaVariables = createVariablePort(bridge, 'A', () => true);
    const late = updateVariablesWith(async () => ({ late: true }), option);
    window.__rikkaVariables = createVariablePort(bridge, 'B', () => true);
    await assert.rejects(late, /expired/i);
    assert.deepEqual(writes, []);
    replaceVariables({ live: true }, option);
    assert.deepEqual(writes, [['B', 'script:shared', '{"live":true}']]);
});

for (const op of ['insert', 'delete', 'truncate']) test('F14.3 ' + op + ' also fences addresses observed without a full row', async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    Object.assign(f.source.snapshot, { count: 1, last: f.raw.id });
    const id = api.getLastMessageId();
    if (op === 'delete') await api.deleteChatMessages([id]);
    if (op === 'insert') await api.createChatMessages(['new'], { insert_at: id });
    if (op === 'truncate') {
        Object.assign(f.source.snapshot, { count: 0, last: '' });
        assert.equal(api.getLastMessageId(), -1);
    }
    f.raw.id = 'replacement';
    Object.assign(f.source.snapshot, { count: 1, last: f.raw.id });
    api.getChatMessages(0);
    await assert.rejects(api.setChatMessages([{ message_id: id, swipe_id: 0 }]), /Stale/);
    const [fresh] = api.getChatMessages(id, { include_swipes: true });
    fresh.swipe_id = 0;
    await api.setChatMessages([fresh]);
    assert.equal(f.last().node, 'replacement');
});

// Keep the existing recording bridge. Each snapshot below is the next native
// response, and rejected operations must never reach commitMessageRows.
test('F14.3 R1 T1 insertion at a counted address cannot redirect deletion to the new node', async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    Object.assign(f.source.snapshot, { count: 1, last: f.raw.id });
    const id = api.getLastMessageId();
    await api.createChatMessages(['inserted'], { insert_at: id });
    assert.equal(f.requests[0].before, 'node');
    f.raw.id = 'inserted';
    await assert.rejects(api.deleteChatMessages(id), /Stale/);
    assert.equal(f.requests.length, 1);
});

test('F14.3 R1 T1 earlier insertion leaves a shifted count-only address outside the insertion anchor', async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    Object.assign(f.source.snapshot, { count: 2, last: 'tail', offset: 3 });
    const id = api.getLastMessageId();
    f.raw.message_id = 3;
    await api.createChatMessages(['inserted'], { insert_at: 0 });
    f.raw.message_id = 4; // previous first visible node, now occupying the old tail index
    await assert.rejects(api.deleteChatMessages(id), /Stale/);
    api.getChatMessages(id);
    await assert.rejects(api.deleteChatMessages(id), /Stale/);
    assert.equal(f.requests.length, 1);
});

test('F14.3 R1 T2 deleting a counted node fences its reused address even after another read', async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    Object.assign(f.source.snapshot, { count: 1, last: f.raw.id });
    const id = api.getLastMessageId();
    await api.deleteChatMessages(id);
    assert.equal(f.last().node, 'node');
    f.raw.id = 'new';
    api.getChatMessages(id);
    await assert.rejects(api.deleteChatMessages(id), /Stale/);
    assert.equal(f.requests.length, 1);
});

test('F14.3 R1 T2 deleting the tail cannot retarget its recorded relative alias', async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    f.raw.message_id = 2;
    api.getChatMessages(-1);
    await api.deleteChatMessages(2);
    f.raw.message_id = 1;
    f.raw.id = 'previous';
    await assert.rejects(api.deleteChatMessages(-1), /Stale/);
    await assert.rejects(api.deleteChatMessages('-1--1'), /Stale/);
    Object.assign(f.source.snapshot, { count: 2, last: 'previous' });
    f.source.snapshot.rows = [{ ...f.raw, id: 'first', message_id: 0 }, f.raw];
    assert.throws(() => api.rotate(0, -1, 2), /Stale/);
    assert.equal(f.requests.length, 1);
    f.source.snapshot.rows = [f.raw];
    const [fresh] = api.getChatMessages(-1);
    fresh.data.confirmed = true;
    await api.setChatMessages([fresh]);
    await api.deleteChatMessages(-1);
    assert.equal(f.last().node, 'previous');
});

test('F14.3 R1 T3 recounting a truncated and refilled tail cannot authorize deletion', async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    Object.assign(f.source.snapshot, { count: 1, last: f.raw.id });
    const id = api.getLastMessageId();
    Object.assign(f.source.snapshot, { count: 0, last: '', rows: [] });
    assert.equal(api.getLastMessageId(), -1);
    f.raw.id = 'refilled';
    Object.assign(f.source.snapshot, { count: 1, last: f.raw.id, rows: [f.raw] });
    assert.equal(api.getLastMessageId(), id);
    await assert.rejects(api.deleteChatMessages(id), /Stale/);
    assert.equal(f.requests.length, 0);
});

test('F14.3 R1 T4 rotation invalidates the former positions for both delete and rotate', async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    const other = { ...f.raw, id: 'other', message_id: 1 };
    Object.assign(f.source.snapshot, { count: 2, last: other.id, rows: [f.raw, other] });
    const id = api.getLastMessageId();
    api.rotate(0, 1, 2);
    assert.equal(f.requests[0].rotate, 1);
    assert.deepEqual(f.requests[0].patches.map(p => p.node), ['node', 'other']);
    f.raw.message_id = 1;
    other.message_id = 0;
    Object.assign(f.source.snapshot, { last: f.raw.id, rows: [f.raw] });
    api.getChatMessages(id);
    await assert.rejects(api.deleteChatMessages(id), /Stale/);
    f.source.snapshot.rows = [other, f.raw];
    assert.throws(() => api.rotate(0, 1, 2), /Stale/);
    assert.equal(f.requests.length, 1);
});

for (const op of ['delete', 'rotate']) test('F14.3 R1 T5 one stale interior count rejects the entire ' + op, async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    Object.assign(f.source.snapshot, { count: 2, last: 'former' });
    assert.equal(api.getLastMessageId(), 1);
    const middle = { ...f.raw, id: 'replacement', message_id: 1 };
    const end = { ...f.raw, id: 'end', message_id: 2 };
    Object.assign(f.source.snapshot, { count: 3, last: end.id, rows: [f.raw, middle, end] });
    assert.equal(api.getLastMessageId(), 2);
    if (op === 'delete') await assert.rejects(api.deleteChatMessages([0, 1, 2]), /Stale/);
    else assert.throws(() => api.rotate(0, 1, 3), /Stale/);
    assert.equal(f.requests.length, 0);
});

test('F14.3 R1 T6 only a successful stamped write reclaims the replacement for deletion', async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    Object.assign(f.source.snapshot, { count: 1, last: f.raw.id });
    const id = api.getLastMessageId();
    await api.createChatMessages(['replacement'], { insert_at: id });
    f.raw.id = 'replacement';
    const [fresh] = api.getChatMessages(id);
    await assert.rejects(api.setChatMessages([{ message_id: id, swipe_id: 0 }]), /Stale/);
    await assert.rejects(api.deleteChatMessages(id), /Stale/);
    fresh.data.confirmed = true;
    const accept = f.bridge.commitMessageRows;
    f.bridge.commitMessageRows = () => false;
    await assert.rejects(api.setChatMessages([fresh]), /Stale/);
    f.bridge.commitMessageRows = accept;
    await assert.rejects(api.deleteChatMessages(id), /Stale/);
    await api.setChatMessages([fresh]);
    await api.deleteChatMessages(id);
    assert.equal(f.requests.length, 3);
    assert.equal(f.requests[2].delete, true);
    assert.equal(f.last().node, 'replacement');
});

test('F14.3 R1 T6 stable identities allow Swipe and deletion across variable revisions', async t => {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    Object.assign(f.source.snapshot, { count: 1, last: f.raw.id });
    const id = api.getLastMessageId();
    api.getChatMessages(id);
    f.raw.revisions[1] = '5';
    api.getMvuData(message);
    await api.setChatMessages([{ message_id: id, swipe_id: 0 }]);
    assert.deepEqual(f.last().edits, { swipe_id: 0 });
    f.raw.swipe_id = 0;
    api.getChatMessages(id);
    f.raw.revisions[0] = '1';
    api.getChatMessages(id);
    await api.deleteChatMessages(id);
    assert.equal(f.requests[1].delete, true);
    assert.equal(f.last().selected, 0);
    assert.deepEqual(f.last().changes, []);
});

function rotationFixture(t, key) {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    const rows = Array.from({ length: 5 }, (_, i) => ({
        ...structuredClone(f.raw), message_id: i, id: 'node-' + i, swipe_ids: ['a-' + i, 'b-' + i],
    }));
    const snapshot = f.source.snapshot;
    Object.assign(snapshot, { count: 5, last: rows[4].id, rows: [rows.at(key)] });
    assert.equal(api.getChatMessages(key)[0].message_id, 5 + key);
    return { ...f, api, rows, snapshot };
}

for (const [name, key, begin, middle, first] of [
    ['T1 relative middle', -1, 0, -1, 0],
    ['T2 relative begin', -3, -3, 4, 3],
]) test('F14.3 R2 ' + name + ' cannot follow an external append', t => {
    const { api, rows, snapshot, reads, requests } = rotationFixture(t, key);
    // Only the native projection changes. Return exactly the requested rotation interval.
    rows.push({ ...rows[0], message_id: 5, id: 'node-5', swipe_ids: ['a-5', 'b-5'] });
    Object.assign(snapshot, { count: 6, last: rows[5].id, rows: rows.slice(first) });
    assert.throws(() => api.rotate(begin, middle, 6), /Stale relative message/);
    assert.deepEqual(reads, [{ range: key }, { count: true }, { range: first + '-5', identities: true }]);
    assert.equal(requests.length, 0);
    assert.deepEqual(requests, []);
});

test('F14.3 R2 T3 a revision change permits relative rotation without variable writes', t => {
    const { api, rows, snapshot, requests } = rotationFixture(t, -1);
    rows[4].revisions[1] = '5';
    rows[4].variables[1] = { concurrent: true };
    snapshot.rows = rows;
    api.rotate(0, -1, 5);
    assert.equal(requests.length, 1);
    assert.deepEqual(requests[0], {
        token: '1', chat: 'A', rotate: 4,
        patches: rows.map(row => ({
            message_id: row.message_id, node: row.id, selected: 1, ids: row.swipe_ids, changes: [], edits: {},
        })),
    });
});

function deletionFixture(t, offset = 0) {
    const f = fixture(t);
    const api = window.__rikkaMessages;
    const nodes = Array.from('ABCDE', (id, i) => ({
        ...structuredClone(f.raw), id, message_id: offset + i, swipe_ids: [id + '0', id + '1'],
    }));
    const snapshot = f.source.snapshot;
    snapshot.offset = offset;
    function append() {
        nodes.push({ ...nodes[4], id: 'F', message_id: offset + 5, swipe_ids: ['F0', 'F1'] });
    }
    function observe(key) {
        snapshot.rows = [nodes.at(key)];
        assert.equal(api.getChatMessages(key)[0].message_id, nodes.length + key);
    }
    // Native identity projections contain neither count nor variable data.
    function project(...indices) {
        snapshot.rows = indices.map(i => {
            const { id, message_id, swipe_id, swipe_ids } = nodes[i];
            return { id, message_id, swipe_id, swipe_ids };
        });
    }
    return { ...f, api, nodes, append, observe, project };
}

test('F14.3 R3 T1 the old tail inside a deletion range cannot stand in for its new endpoint', async t => {
    const { api, append, observe, project, reads, requests } = deletionFixture(t);
    observe(-1);
    append();
    project(4, 5);
    const error = await api.deleteChatMessages('-2--1').catch(e => e);
    assert.deepEqual(requests, []);
    assert.match(error.message, /Stale relative message/);
    assert.deepEqual(reads, [{ range: -1 }, { range: '-2--1', identities: true }]);
});

function expectDeletion(requests, targets) {
    assert.equal(requests.length, 1);
    assert.deepEqual(requests[0], {
        token: '1', chat: 'A', delete: true,
        patches: targets.map(([node, message_id, relative]) => ({
            node, message_id, selected: 1, ids: [node + '0', node + '1'], changes: [], edits: {},
            ...(relative === undefined ? {} : { relative }),
        })),
    });
}

test('F14.3 R3 T2 a negative range without prior observations deletes in order', async t => {
    const { api, project, requests, reads } = deletionFixture(t);
    project(3, 4);
    await api.deleteChatMessages('-2--1');
    assert.deepEqual(reads, [{ range: '-2--1', identities: true }]);
    expectDeletion(requests, [['D', 3, -2], ['E', 4, -1]]);
});

test('F14.3 R3 T3 stable negative endpoints resolve in visible coordinates', async t => {
    const { api, observe, project, requests } = deletionFixture(t, 3);
    observe(-2);
    observe(-1);
    project(3, 4);
    await api.deleteChatMessages('-2--1');
    expectDeletion(requests, [['D', 6, -2], ['E', 7, -1]]);
});

test('F14.3 R3 T4 a newer variable revision allows deletion without variable patches', async t => {
    const { api, nodes, observe, project, requests } = deletionFixture(t);
    observe(-1);
    nodes[4].revisions[1] = '5';
    project(3, 4);
    await api.deleteChatMessages('-2--1');
    expectDeletion(requests, [['D', 3, -2], ['E', 4, -1]]);
});

test('F14.3 R3 a stale non-tail endpoint rejects the whole mixed batch', async t => {
    const { api, append, observe, project, requests, reads } = deletionFixture(t, 2);
    observe(-2);
    append();
    project(0, 1, 3, 4, 5);
    await assert.rejects(api.deleteChatMessages(['0-1', '3--2']), /Stale relative message/);
    assert.deepEqual(reads, [{ range: -2 }, { range: ['0-1', '3--2', -1], identities: true }]);
    assert.deepEqual(requests, []);
});

test('F14.3 R3 a probe outside mixed ranges neither blocks nor joins the deletion', async t => {
    const { api, nodes, observe, project, requests, reads } = deletionFixture(t, 2);
    observe(-1);
    nodes[4].id = 'replacement';
    observe(-1);
    observe(-2);
    project(0, 1, 2, 3, 4);
    await api.deleteChatMessages(['0-1', '-2-2']);
    assert.deepEqual(reads.at(-1), { range: ['0-1', '-2-2', -1], identities: true });
    expectDeletion(requests, [['A', 2], ['B', 3], ['C', 4], ['D', 5, -2]]);
});

test('F14.3 R3 an explicit absolute tail survives native range deduplication', async t => {
    const { api, observe, project, requests } = deletionFixture(t, 3);
    observe(-3);
    project(2, 3, 4);
    await api.deleteChatMessages(['-3--2', 4]);
    expectDeletion(requests, [['C', 5, -3], ['D', 6, -2], ['E', 7]]);
});

test('F14.3 R3 a single negative address excludes the tail probe', async t => {
    const { api, observe, project, requests, reads } = deletionFixture(t);
    observe(-2);
    project(3, 4);
    await api.deleteChatMessages(-2);
    assert.deepEqual(reads, [{ range: -2 }, { range: [-2, -1], identities: true }]);
    expectDeletion(requests, [['D', 3, -2]]);
});

test('F14.3 R3 a counted last node elsewhere in the range cannot authorize a new tail', async t => {
    const { api, append, source, project, requests } = deletionFixture(t);
    Object.assign(source.snapshot, { count: 5, last: 'E', rows: [] });
    assert.equal(api.getLastMessageId(), 4);
    delete source.snapshot.count;
    delete source.snapshot.last;
    append();
    project(4, 5);
    await assert.rejects(api.deleteChatMessages('-2--1'), /Stale last message/);
    assert.deepEqual(requests, []);
});
