// Actual embedded module and shims. Synchronous Android transport is replaced with
// the JVM fixture, including real MacroEngine writes and persisted regex results.
const assert = require('node:assert/strict');

module.exports = async page => {
    const result = await page.evaluate(async () => {
        const w = document.getElementById('mvu-runtime-iframe').contentWindow;
        const { probe } = w;
        const bus = SillyTavern.getContext().eventSource;
        const fresh = () => ({ stat_data: { hp: 5 }, schema: { type: 'object', properties: { hp: { type: 'number' } } } });
        const run = async text => (await Mvu.parseMessage(text, fresh())).stat_data.hp;
        const get = key => JSON.parse(rpc('local', key));
        const gap = '<cot>hidden</cot>';
        const patch = '[{"op":"replace","path":"/hp","value":0}]';
        const blocked = [];
        for (const text of [
            '_.set("hp",' + gap + '0);',
            '<JSONPatch>[\n' + gap + '\n' + patch.slice(1) + '</JSONPatch>',
            '{{setvar::bad::' + gap + '7}}',
            '{{.short=' + gap + '7}}',
            '<cot>{{incvar::secret}}_.set("hp",0);</cot>',
        ]) blocked.push(await run(text));
        const macros = ['bad', 'short', 'secret'].map(get);
        const batches = [];
        const watch = (_, commands) => batches.push(commands.map(c => c.type));
        bus.on('mag_command_parsed', watch);
        const both = await run('<UpdateVariable>{{setvar::ok::4}}_.set("hp",2);' + gap +
            '{{incvar::ok}}{{.body=8}}_.add("hp",3);_.add("hp",1);</UpdateVariable>');
        bus.removeListener('mag_command_parsed', watch);
        const visible = ['ok', 'body'].map(get);
        const multi = [await run('<JSONPatch>\n' + patch + '\n</JSONPatch>'), await run('_.set("hp",\n2);')];
        const second = await run(gap + '<cot>_.set("hp",3);{{incvar::second}}</cot>');
        const analysis = await run('<Analysis>_.set("hp",1);</Analysis>');
        rpc('allow', 'true');
        const enabled = await run('<cot>{{setvar::enabled::9}}_.set("hp",0);</cot>');
        rpc('allow', 'false');
        const floors = [];
        for (const i of [5, 6, 7]) {
            const row = w.getChatMessages(i)[0];
            const state = fresh();
            await probe.update(row.message, state, row);
            floors.push([row.message, state.stat_data.hp]);
        }
        const receipt = w.getChatMessages(6)[0];
        const rejected = await probe.update('_.set("hp",1);', fresh(), receipt).then(() => false, () => true);
        const compact = JSON.parse(RikkaBridge.filterVariableUpdateParts('["secret"]'));
        const split = JSON.parse(RikkaBridge.filterVariableUpdateParts('["<cot>A","B</cot>","<cot>C</cot>"]'));
        const captures = [];
        w.stopGenerationById = () => true;
        const row = { role: 'assistant', content: '<cot>first</cot><cot>second</cot>\n<StatusPlaceHolderImpl/>' };
        w.generate = w.generateRaw = async config => {
            const event = { messages: [row], model: config.custom_api.model };
            await bus.emit('chat_completion_settings_ready', event);
            return '';
        };
        const capture = { onCaptured: ({ messages }) => { captures.push(messages[0].content); return 'ok'; } };
        await probe.begin();
        try {
            await probe.pi.gH({}, capture);
            await probe.pi._P({}, capture);
        } finally { await probe.end(); }
        // No active dr filtering here. Only Pi can remove the first pair.
        await probe.pi.gH({}, capture);
        const raw = [];
        for (const i of [5, 6]) {
            const message = w.SillyTavern.chat[i];
            const state = fresh();
            await probe.update(message.mes, state, message);
            raw.push(state.stat_data.hp);
        }
        // Also exercise Yt's own getChatMessages() and commit path.
        w.SillyTavern.chat[0].variables[0].stat_data.hp = 5;
        const committed = [];
        for (const i of [5, 6]) {
            await probe.floor(i);
            committed.push(w.getChatMessages(i)[0].data.stat_data.hp);
        }
        return { committed, blocked, macros, batches, both, visible, multi, second, inc: get('second'), analysis,
            enabled, on: get('enabled'), floors, rejected, compact, split, captures, raw };
    });
    assert.deepEqual(result.blocked, [5, 5, 5, 5, 5]);
    assert.deepEqual(result.macros, [null, null, null]);
    assert.deepEqual(result.batches, [['set', 'add', 'add']]);
    assert.equal(result.both, 6);
    assert.deepEqual(result.visible, ['5', '8']);
    assert.deepEqual(result.multi, [0, 2]);
    assert.deepEqual([result.second, result.inc, result.analysis, result.enabled, result.on], [3, '1', 1, 0, '9']);
    assert.deepEqual(result.floors, [
        ['longer-prefix_.set("hp",0);', 5], ['longer-prefix_.set("hp",0);', 0],
        ['<cot>_.set("hp",3);</cot>', 3],
    ]);
    assert.equal(result.rejected, true);
    assert.deepEqual(result.raw, [5, 0]);
    assert.deepEqual(result.committed, [5, 0]);
    assert.deepEqual(result.compact, ['']);
    assert.deepEqual(result.split, ['<cot>A', 'B</cot>', '']);
    assert.deepEqual(result.captures, Array(3).fill('<cot>second</cot>'));
    console.log('B01-B10 I01-I03 I05 T02 T04-T10: MVU, macro side effects, identity and Pi passed');
};
