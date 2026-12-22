// Exercise pinned MacroLike code without installing the full extension or checking in a bundle.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const ts = require('typescript');
const source = name => fs.readFileSync(process.env.JSR_SRC + '/' + name + '.ts', 'utf8');
const section = (file, from, until) => {
    const text = source(file);
    assert.ok(text.indexOf(from) >= 0 && text.indexOf(until) > text.indexOf(from));
    return text.slice(text.indexOf(from), text.indexOf(until));
};
const body = section('function/variables', 'export function get_variables_without_clone', 'export function getVariables(')
    + section('function/macro_like', 'function getVariableOption', 'export function registerMacroLike')
    + section('panel/render/macro_like', 'function demacroOnPrompt', 'function demacroOnRender(');
const expand = new Function('chat', '_', 'YAML', 'omitDeepBy', 'data',
    ts.transpile(body.replaceAll('export ', ''), { target: ts.ScriptTarget.ES2022 }) +
    '\ndemacroOnPrompt(data, false); return data.prompt;');

module.exports = async page => {
    await page.exposeFunction('expandFixture', (chat, data) =>
        expand(chat, require('lodash'), require('yaml'), require('lodash-omitdeep').omitDeepBy, data));
    if (process.env.F10_CP) {
        const jvm = require('node:child_process').spawn('java', ['-cp', process.env.F10_CP, 'fixture.F08Kt',
            process.env.F10_DIR, 'hooks'], { stdio: ['pipe','pipe','inherit'] });
        page.on('close', () => jvm.stdin.end());
        const lines = require('node:readline').createInterface({ input:jvm.stdout })[Symbol.asyncIterator]();
        async function read(prefix) {
            while (true) {
                const {value,done} = await lines.next();
                if (done) throw Error('hook JVM exited');
                if (value.startsWith(prefix)) return value.slice(prefix.length);
                console.log(value);
            }
        }
        await page.exposeFunction('nextHook', () => read('HOOK '));
        await page.exposeFunction('sendHook', async value => {
            jvm.stdin.write(value + '\n');
            return JSON.parse(await read('WIRE '));
        });
    }
    const result = await page.evaluate(async () => {
        const st = await import('/st-runtime/st-compat/script.js');
        const bus = SillyTavern.getContext().eventSource;
        const api = window.__rikkaMessages;
        const put = (id, data) => api.replaceVariables(data, { type: 'message', message_id: id });
        const stats = HP => ({stat_data: { HP, $hidden: 'internal' }});
        put(0, stats(90));
        let enter, release;
        const started = new Promise(resolve => { enter = resolve; });
        const blocked = new Promise(resolve => { release = resolve; });
        bus.makeFirst('message_sent', async () => {
            enter();
            await blocked;
            put(1, stats(75));
        });
        rpc('send');
        const draining = window.__rikkaDrain();
        await started;
        await SillyTavern.getContext().reloadCurrentChat();
        const prompt = ['{{get_message_variable::stat_data}}', '{{format_message_variable::stat_data}}',
            '{{get_message_variable::stat_data.HP}}'];
        const run = async () => {
            const input = await window.nextHook?.();
            return new Promise((resolve, reject) => {
                Object.assign(RikkaBridge, {
                    generationHookActive: () => true,
                    readGenerationHook: () => input || JSON.stringify({sampling:{}, messages: prompt.map((content, i) =>
                        ({role: 'system', content, _rikkaId: String(i)}))}),
                    onGenerationHooksResult(key, id, value) {
                        try { resolve(input ? window.sendHook(value) : JSON.parse(value).messages.map(m => m.content)); }
                        catch { reject(Error(value)); }
                    },
                });
                if (!window.__rikkaRunGenerationHooks('probe')) reject(Error('not ready'));
            });
        };
        const shim = await run();
        bus.on('generate_after_data', async data => { data.prompt = await window.expandFixture(st.chat, data); });
        const pending = await run();
        const rows = () => JSON.parse(rpc('read','{"range":"all"}')).snapshot.rows;
        const before = rows();
        release();
        await draining;
        const committed = await run();
        const after = rows();
        put(1, {});
        const empty = await run();
        return {shim, pending, before, committed, after, empty, cleared: rows()};
    });
    console.log(JSON.stringify(result));
    const baseline = process.argv.includes('--hd4c');
    const missing = ['null','null','null'];
    const hp = n => [JSON.stringify({HP:n}), 'HP: '+n, String(n)];
    assert.match(result.shim[0], /get_message_variable/);
    assert.equal(result.before[1].variables_present[0], false);
    assert.deepEqual(result.pending, baseline ? missing : hp(90));
    assert.equal(result.after[1].variables_present[0], true);
    assert.deepEqual(result.committed, hp(75));
    assert.deepEqual(result.empty, missing);
    assert.equal(result.cleared[1].variables_present[0], true);
};
