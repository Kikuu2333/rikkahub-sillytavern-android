import { test } from 'node:test';
import assert from 'node:assert/strict';
import { extraMessages } from '../../app/src/main/assets/st-runtime/mvu/thought-guard.js';

const text = text => ({ type: 'text', text });
const image = { type: 'image_url', image_url: { url: 'private' } };
const row = (...content) => ({ role: 'assistant', content });

test('A01-A03 A09 A10 one ordered projection, no media, no second removal during Pi capture', () => {
    const bridge = { calls: [], filterVariableUpdateParts(json) {
        this.calls.push(JSON.parse(json));
        return JSON.stringify(['a', null, 'b', null, '<cot>second</cot>']);
    } };
    globalThis.window = { parent: { RikkaBridge: bridge } };
    const tool = { type: 'tool_result', text: 'private' };
    const raw = [row(text('Aa'), image, text('Bb'), tool, text('<cot>second</cot>'))];
    const snapshot = structuredClone(raw);
    const data = { messages: raw };
    const result = extraMessages(data, true);
    assert.deepEqual(extraMessages(data, true), result);
    assert.deepEqual(bridge.calls, [['Aa', null, 'Bb', null, '<cot>second</cot>']]);
    assert.deepEqual(result, [row(text('a'), image, text('b'), tool, text('<cot>second</cot>'))]);
    assert.equal(result[0].content[1], image);
    assert.equal(result[0].content[3], tool);
    assert.deepEqual(raw, snapshot);
});

test('A07 only active assistant text rows use the bridge, one call per row', () => {
    let calls = 0;
    globalThis.window = { RikkaBridge: { filterVariableUpdateParts(json) { calls++; return json; } } };
    for (const n of [100, 500, 1000, 2000]) {
        const rows = Array.from({ length: n }, (_, i) => row(text('A' + i), image, text('B' + i)));
        rows.push({ role: 'user', content: [text('A0')] }, row(image));
        calls = 0;
        assert.equal(extraMessages({ messages: rows }, false), rows);
        assert.equal(extraMessages({ messages: rows, [Symbol.for('rikka.nativeGeneration')]: true }, true), rows);
        assert.deepEqual(extraMessages({ messages: rows }, true), rows);
        assert.equal(calls, n);
    }
});

test('unavailable, stale and malformed part replies clear the request even when errors are swallowed', () => {
    for (const reply of [null, 'null', '[]', '["A","B"]', '[null,null]', 'garbage', undefined]) {
        const bridge = reply === undefined ? {} : { filterVariableUpdateParts: () => reply };
        globalThis.window = { parent: { RikkaBridge: bridge } };
        const original = [row(text('A'), image)];
        const data = { messages: original };
        assert.throws(() => extraMessages(data, true));
        assert.deepEqual(data.messages, []);
        assert.equal(original[0].content[0].text, 'A');
    }
});

test('T04-T06 status cleanup is idempotent only within the current event', () => {
    let calls = 0;
    globalThis.window = { RikkaBridge: { filterVariableUpdateText(text) {
        calls++;
        return text.replace(/<cot>.*?<\/cot>/, '');
    } } };
    const event = { messages: [{ role: 'assistant', content: '<cot>A</cot><cot>B</cot>\n<StatusPlaceHolderImpl/>' }] };
    extraMessages(event, true);
    event.messages[0].content = event.messages[0].content.replace('\n<StatusPlaceHolderImpl/>', '');
    assert.equal(extraMessages(event, true)[0].content, '<cot>B</cot>');
    assert.equal(calls, 1);
    const independent = { messages: event.messages };
    assert.equal(extraMessages(independent, true)[0].content, '');
    assert.equal(calls, 2);
});

test('I04-I06 receipt selects an explicit initialization swipe and fails closed if lost', async () => {
    const { segments } = await import('../../app/src/main/assets/st-runtime/mvu/thought-guard.js');
    const { createMessageApi } = await import('../../app/src/main/assets/st-runtime/shims/message-data.js');
    const raw = { id: 'node', message_id: 5, swipes: ['same', 'same'], swipe_ids: ['a','b'],
        swipe_id: 1, variables: [null,null] };
    const bridge = {
        readMessageRows: () => JSON.stringify({token:'7', snapshot:{chat:'C',rows:[raw],offset:5}}),
        variableUpdateSegments(text, address) {
            if (address === '{}') return null;
            assert.deepEqual(JSON.parse(address), {
                chat:'C', token:'7', node:'node', floor:5, selected:1, selectedId:'b', swipe:0, branch:'a',
            });
            return JSON.stringify([text]);
        },
    };
    globalThis.window = { parent: { RikkaBridge:bridge } };
    const [message] = createMessageApi(bridge).getChatMessages(0, {include_swipes:true});
    assert.deepEqual(segments('same', message, 0), ['same']);
    assert.equal(message.message_id, 0);
    assert.throws(() => segments('same', JSON.parse(JSON.stringify(message)), 0), /stale/);
});

test('B01-B02 extra replies never join structured JSON or script fragments', async () => {
    const { extraResponse } = await import('../../app/src/main/assets/st-runtime/mvu/thought-guard.js');
    globalThis.window = { RikkaBridge: { variableUpdateSegments: s => JSON.stringify(s.split('<cot>x</cot>')) } };
    const body = '<UpdateVariable>_.set("hp",1);</UpdateVariable>';
    assert.equal(extraResponse(body + '<cot>x</cot>'), body);
    assert.equal(extraResponse('{"patch":[<cot>x</cot>]}'), '');
    const reply = extraResponse({content:'<UpdateVariable>_.set("hp",<cot>x</cot>0);</UpdateVariable>'});
    assert.equal(reply.content, '');
    assert.equal(extraResponse('<UpdateVariable>_.set("x",1);<cot>x</cot>_.set("y",2);</UpdateVariable>'), '');
    assert.equal(extraResponse('prefix<cot>x</cot>' + body), body);
});
