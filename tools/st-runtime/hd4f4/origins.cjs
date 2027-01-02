// node tools/st-runtime/mvu-browser.cjs --thought  (MVU_TEST_CP as for the parent runner)
const assert = require('node:assert/strict');

module.exports = async page => {
    const result = await page.evaluate(async () => {
        const w = document.getElementById('mvu-runtime-iframe').contentWindow;
        const { probe } = w;
        const bus = SillyTavern.getContext().eventSource;
        const text = text => ({ type: 'text', text, annotations: ['keep'] });
        const image = { type: 'image_url', image_url: { url: 'preserved' } };
        const row = (...content) => ({ role: 'assistant', content, tool_calls: [{ id: 'call' }] });
        const rows = [
            row(text('secret'), image),
            row(text('secretA'), text('secretB')),
            row(text('secretX'), image, text('secretY')),
            row(text('secretX'), image, text('ordinary')),
            { role: 'user', content: [text('secret'), image] },
            { role: 'assistant', content: 'secretX\n\nsecretY' },
        ];
        const original = JSON.stringify(rows);
        const captured = [];
        const seen = [];
        w.stopGenerationById = () => true;
        w.generate = w.generateRaw = async (config = {}) => {
            const data = { messages: rows, model: config.custom_api?.model };
            await bus.emit('chat_completion_settings_ready', data);
            seen.push(data.messages);
            return '';
        };
        await probe.begin();
        try {
            await w.generate();
            for (const capture of [probe.pi.gH, probe.pi._P]) {
                await capture({}, { onCaptured: ({ messages }) => { captured.push(messages); return 'ok'; } });
            }
        } finally {
            await probe.end();
        }
        return { original, rows, seen, captured };
    });
    assert.equal(JSON.stringify(result.rows), result.original);
    const clean = structuredClone(result.rows);
    clean[0].content[0].text = '';
    clean[1].content[0].text = 'A';
    clean[1].content[1].text = 'B';
    clean[2].content[0].text = 'X';
    clean[2].content[2].text = 'Y';
    clean[5].content = 'X\n\n\nY';
    assert.equal(result.captured.length, 2);
    assert.equal(result.seen.length, 3);
    for (const messages of [...result.seen, ...result.captured]) assert.deepEqual(messages, clean);
    console.log('A01-A03 A07 A09 A10: real bundle, iframe RPC, JVM message port, Pi generate + generateRaw passed');
};
