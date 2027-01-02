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
