import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { createMessageApi } from '../../app/src/main/assets/st-runtime/shims/message-data.js';
import { createTavernDrain, resolveTavernEvent } from '../../app/src/main/assets/st-runtime/shims/native-events.js';

const row = () => ({
    id: 'node', message_id: 4, swipe_ids: ['old', 'new'], swipe_id: 1, mes: 'answer',
    swipes: ['earlier', 'answer'], revisions: ['2', '0'], variables: [{ value: 4 }, {}],
});
const snapshot = () => ({ chat: 'A', rows: [row()], offset: 4 });
const received = { name: 'message_received', chat: 'A', operation: 'op', node: 'node', branch: 'new',
    type: 'regenerate', text: 'answer', revision: '0' };

test('B01/B03 standard arguments are positional and use the consumer projection', () => {
    function args(name, fields = {}) {
        return resolveTavernEvent({ ...received, name, type: undefined, ...fields }, snapshot()).args;
    }
    for (const name of ['message_sent', 'message_updated', 'message_edited', 'message_swiped']) {
        assert.deepEqual(args(name), [0]);
    }
    assert.deepEqual(args('message_received', { type: 'command' }), [0, 'command']);
    assert.deepEqual(args('message_sent', { type: 'extension' }), [0, 'extension']);
    assert.deepEqual(args('generation_started', { type: 'normal' }), ['normal', {}, false]);
    assert.deepEqual(args('generation_stopped'), []);
    assert.deepEqual(args('generation_ended', { count: 5 }), [1]);
    assert.deepEqual(args('message_swipe_deleted', { removed: 2 }), [{ messageId: 0, swipeId: 2, newSwipeId: 1 }]);
});

test('B02/B04/B09/B10 cold run drains once, awaiting asynchronous consumers in order', async () => {
    const events = [received, { chat: 'A', name: 'generation_ended', count: 5 }];
    let ready = false;
    const seen = [];
    const gate = Promise.withResolvers();
    const drain = createTavernDrain({
        take: () => events.shift(), valid: () => ready, snapshot,
        emit: async (name, args, target) => {
            seen.push([name, args, target?.text]);
            await gate.promise;
        },
    });
    await drain();
    assert.equal(events.length, 2);
    ready = true;
    const pending = drain();
    await drain();
    assert.deepEqual(seen, [['message_received', [0, 'regenerate'], 'answer']]);
    gate.resolve();
    await pending;
    assert.deepEqual(seen[1], ['generation_ended', [1], undefined]);
    assert.equal(events.length, 0);
});

test('B11/B12/B13 invalidation while awaiting a listener stops this drain', async () => {
    let current = true;
    const events = [received, received];
    const drain = createTavernDrain({
        take: () => events.shift(), valid: () => current, snapshot,
        async emit() { await Promise.resolve(); current = false; },
    });
    await drain();
    assert.equal(events.length, 1);
    assert.equal(resolveTavernEvent(received, { ...snapshot(), chat: 'B' }), undefined);
});

test('B14 moves resolve by UUID, stale index reuse, deleted, edited and deselected targets drop', () => {
    const next = { ...row(), id: 'replacement' };
    for (const rows of [[], [next], [{ ...row(), swipe_id: 0 }], [{ ...row(), mes: 'edited' }], [{ ...row(), revisions: ['2', '1'] }]]) {
        assert.equal(resolveTavernEvent(received, { ...snapshot(), rows }), undefined);
    }
    const moved = { ...snapshot(), rows: [next, row()] };
    assert.deepEqual(resolveTavernEvent(received, moved).args, [1, 'regenerate']);
    // Deletion length belongs to the committed operation even after another append.
    assert.deepEqual(resolveTavernEvent({ name: 'message_deleted', chat: 'A', count: 4 }, moved).args, [0]);
});

test('B15 re-reading during async parsing cannot redirect a listener or escape the revision check', async () => {
    for (const changed of [{ swipe_id: 0 }, { id: 'reused' }, { revisions: ['2', '3'] }, { mes: 'external' }]) {
        const state = snapshot();
        const pin = resolveTavernEvent(received, state).target;
        const writes = [];
        const api = createMessageApi({
            readMessageRows: () => JSON.stringify({ token: '1', snapshot: state }),
            commitMessageRows: json => { writes.push(json); return true; },
        }, undefined, undefined, undefined, () => pin);
        api.getChatMessages(0);
        await Promise.resolve();
        Object.assign(state.rows[0], changed);
        api.getChatMessages(0);
        assert.throws(() => api.updateVariablesWith(v => v, { message_id: 0 }), /Expired event target/);
        assert.equal(writes.length, 0);
    }
});

test('B16/B20 visible webui dispatches the same public contract once, without iframe generation aliases', async () => {
    const src = readFileSync(new URL('../../app/src/main/assets/webui/app.js', import.meta.url), 'utf8');
    const section = src.slice(src.indexOf('  var EVENT_ALIAS ='), src.indexOf('  function normScope'));
    const seen = [];
    const deliver = new Function('TAVERN_EVENTS', 'emitPageEvent', section + '\nreturn dispatchPageEvent;')(
        new Proxy({}, { get: (_, k) => k.toLowerCase() }), (name, args) => seen.push([name, args]));
    await deliver('MESSAGE_RECEIVED', '[1,"normal"]');
    await deliver('GENERATION_STOPPED', '[]');
    assert.deepEqual(seen.filter(([name]) => name === 'message_received'), [['message_received', [1, 'normal']]]);
    assert.deepEqual(seen.filter(([name]) => name === 'generation_stopped'), [['generation_stopped', []]]);
    assert.equal(seen.some(([name]) => name.startsWith('js_generation')), false);
});

test('B06/B07/B08/B16 wiring audit: no success in completion cleanup or Compose job inference', () => {
    const read = path => readFileSync(new URL('../../app/src/main/java/me/rerere/rikkahub/' + path, import.meta.url), 'utf8');
    const service = read('service/ChatService.kt');
    const generation = service.slice(service.indexOf('private suspend fun handleMessageComplete'), service.indexOf('private fun checkInvalidMessages'));
    assert.match(generation, /onFinalReply = events::terminal/);
    assert.doesNotMatch(generation.split('}.onSuccess {')[0], /events\.complete/);
    assert.match(generation, /onSuccess \{[\s\S]*committed = \{ _, saved -> events\.complete\(saved\)/);
    assert.match(generation, /CancellationException\) \{\s*events\.cancel\(\)/);
    const save = service.slice(service.indexOf('private suspend fun saveConversationLocked'), service.indexOf('fun translateMessage'));
    // New sessions and stamped updates are alternatives, not consecutive calls.
    // Both the native edit and the normal save must hand off receipts after storage.
    const write = save.slice(save.indexOf('suspend fun write()'), save.indexOf('if (edit != null)'));
    assert.match(write, /if \(!exists\)\s*\{\s*conversationRepo\.insertSession\(toSave\)/);
    assert.match(write, /else\s*\{\s*conversationRepo\.updateConversation\(toSave, allowShrink, expectedStamp = checkNotNull\(source\)\)/);
    const [edit, normal] = save.split('val stored = write()');
    assert.match(edit, /database\.withTransaction[\s\S]*updateNativeEdit\(toSave, baseline, allowShrink\)[\s\S]*write\(\)[\s\S]*owner\.publishEdit\(edit\)/);
    assert.match(edit, /owner\.recordCommit\(source, stored\)[\s\S]*owner\.eventReceipts\.committed\(edit\.receipts\)[\s\S]*committed\?\.invoke\(edit\.before, toSave\)/);
    assert.match(normal, /recordCommit\(source, stored\)[\s\S]*eventReceipts\.committed\(receipts\)[\s\S]*committed\?\.invoke\(before, toSave\)/);
    assert.equal(save.match(/committed\?\.invoke\(/g)?.length, 2);
    const loop = read('data/ai/GenerationLoop.kt');
    assert.match(loop, /if \(toolCalls.isEmpty\(\)\) \{\s*val reply = messages.last\(\)[^{}]+onFinalReply\(reply\)\s*break/);
    assert.equal(loop.match(/onFinalReply\(reply\)/g).length, 1);
    assert.doesNotMatch(read('ui/pages/chat/ChatPage.kt'), /WebUiEvent|webEvents|notifyMessageSwiped/);
    assert.doesNotMatch(read('ui/pages/chat/ChatVM.kt'), /fireMessageEvent/);
});

test('G3-P01 only accepted edits advance the projected text and revision of the same event', async () => {
    const state = snapshot();
    const raw = state.rows[0];
    const pin = resolveTavernEvent({ ...received, editSuffix: '\n' }, state).target;
    const writes = [];
    let accept = false;
    const api = createMessageApi({
        readMessageRows: () => JSON.stringify({ token: '1', snapshot: state }),
        commitMessageRows(json) {
            if (!accept) return false;
            writes.push(JSON.parse(json).patches[0]);
            return true;
        },
    }, undefined, undefined, undefined, () => pin);
    const edit = () => api.setChatMessages([{ message_id: 0, message: 'edited\n' }], { refresh: 'none' });
    await assert.rejects(edit(), /Stale or invalid/);
    assert.equal(pin.text, 'answer');
    accept = true;
    await edit();
    assert.deepEqual(writes[0].expected, { mes: 'answer', revision: '0', editSuffix: '\n' });
    assert.equal(pin.text, 'edited\n\n');
    raw.mes = raw.swipes[1] = 'edited\n\n';
    const update = () => api.updateVariablesWith(v => v, { message_id: 0 });
    update();
    assert.deepEqual(writes[1].expected, { mes: raw.mes, revision: '0' });
    assert.equal(pin.revision, '1');
    raw.revisions[1] = '1';
    update();
    assert.deepEqual(writes[2].expected, { mes: raw.mes, revision: '1' });
    raw.revisions[1] = '2';
    raw.mes += '\n';
    assert.throws(update, /Expired event target: text\(length=8->9\)/);
    assert.equal(writes.length, 3);
});

test('G3-P01 conflict diagnostics identify every mismatching field without exposing text or variables', () => {
    const state = snapshot();
    const pin = resolveTavernEvent(received, state).target;
    const api = createMessageApi({
        readMessageRows: () => JSON.stringify({ token: '1', snapshot: state }),
        commitMessageRows: () => assert.fail('unexpected native write'),
    }, undefined, undefined, undefined, () => pin);
    Object.assign(state.rows[0], { id: 'other', swipe_id: 0, mes: 'secret' });
    assert.throws(() => api.updateVariablesWith(v => v, { message_id: 0 }), {
        message: 'Expired event target: node, branch, text(length=6->6), revision(0->2)',
    });
});
