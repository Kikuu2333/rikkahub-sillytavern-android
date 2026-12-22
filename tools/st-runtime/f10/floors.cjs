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
    const result = await page.evaluate(async ({restart,draft}) => {
        const st = await import('/st-runtime/st-compat/script.js');
        const bus = SillyTavern.getContext().eventSource;
        const api = window.__rikkaMessages;
        const put = (id, data) => api.replaceVariables(data, { type: 'message', message_id: id });
        const stats = HP => ({stat_data: { HP, $hidden: 'internal' }});
        const prompt = ['{{get_message_variable::stat_data}}', '{{format_message_variable::stat_data}}',
            '{{get_message_variable::stat_data.HP}}'];
        const run = async onRead => {
            const input = await window.nextHook?.();
            return new Promise((resolve, reject) => {
                Object.assign(RikkaBridge, {
                    generationHookActive: () => true,
                    readGenerationHook: () => {
                        if (onRead) queueMicrotask(onRead);
                        return input || JSON.stringify({sampling:{}, messages: prompt.map((content, i) =>
                            ({role: 'system', content, _rikkaId: String(i)}))});
                    },
                    onGenerationHooksResult(key, id, value) {
                        try { resolve(input ? window.sendHook(value) : JSON.parse(value).messages.map(m => m.content)); }
                        catch { reject(Error(value)); }
                    },
                });
                if (!window.__rikkaRunGenerationHooks('probe')) reject(Error('not ready'));
            });
        };
        const macroLike = async data => { data.prompt = await window.expandFixture(st.chat, data); };
        // Match the reference extension's src/function/index.ts install boundary.
        const installHelper = () => {
            window.TavernHelper = {...window.TavernHelper};
            bus.on('generate_after_data', macroLike);
        };
        if (draft) {
            put(0, stats(90));
            await SillyTavern.getContext().reloadCurrentChat();
            for (const name of ['generate_after_data','chat_completion_settings_ready','chat_completion_prompt_ready']) {
                for (const fn of [...(bus.events[name] || [])]) bus.removeListener(name, fn);
            }
            if (window.hooks.active) throw Error('still listening');
            const none = await run();
            let called = 0;
            const unrelated = () => { called++; };
            bus.on('generate_after_data', unrelated);
            const other = await run();
            bus.removeListener('generate_after_data', unrelated);
            bus.on('chat_completion_settings_ready', unrelated);
            st.chat[0].variables[0].stat_data.HP = 12;
            const local = await run();
            const read = () => JSON.parse(RikkaBridge.readMessageRows('{"range":"all"}'));
            const {snapshot,token} = read(), row = snapshot.rows[0];
            if (!RikkaBridge.commitMessageRows(JSON.stringify({token,chat:snapshot.chat,patches:[
                {node:row.id,message_id:0,selected:0,ids:row.swipe_ids,edits:{},
                    changes:[{id:row.swipe_ids[0],revision:row.revisions[0],value:stats(75)}]}]}))) throw Error('external');
            const conflict = await run();
            const mirror = st.chat[0].variables[0].stat_data.HP;
            const current = read().snapshot.rows[0];
            installHelper();
            const live = await run();
            return {none,other,called,local,conflict,mirror,live,current,initial:row.revisions[0]};
        }
        if (restart) {
            installHelper();
            return {restored:JSON.parse(rpc('read','{"range":"all"}')).snapshot.rows, sent:await run()};
        }
        put(0, stats(90));
        let enter, release;
        const started = new Promise(resolve => { enter = resolve; });
        const blocked = new Promise(resolve => { release = resolve; });
        const holdFirst = async () => {
            bus.removeListener('message_sent', holdFirst);
            enter();
            await blocked;
            put(1, stats(75));
        };
        bus.makeFirst('message_sent', holdFirst);
        rpc('send');
        const draining = window.__rikkaDrain();
        await started;
        await SillyTavern.getContext().reloadCurrentChat();
        const shim = await run();
        installHelper();
        const pending = await run();
        const rows = () => JSON.parse(rpc('read','{"range":"all"}')).snapshot.rows;
        const before = rows();
        release();
        await draining;
        const committed = await run();
        const after = rows();
        put(1, {});
        const empty = await run();
        const cleared = rows();
        // Simulate a second document writing without updating this document's mirror.
        await api.setChatMessages([{message_id:1,swipes:['next','alternate'],swipe_id:1,
            swipes_data:[undefined,stats(55)]}], {refresh:'none'});
        const alternate = await run();
        const foreign = JSON.parse(RikkaBridge.readMessageRows('{"range":"all"}'));
        const row = foreign.snapshot.rows[1];
        if (!RikkaBridge.commitMessageRows(JSON.stringify({token:foreign.token,chat:foreign.snapshot.chat,
            patches:[{node:row.id,message_id:1,selected:1,ids:row.swipe_ids,edits:{},
                changes:[{id:row.swipe_ids[1],revision:row.revisions[1],value:stats(42)}]}]}))) throw Error('panel');
        const panel = await run();
        let notify, resume;
        const entered = new Promise(resolve => { notify = resolve; });
        const gate = new Promise(resolve => { resume = resolve; });
        bus.makeFirst('message_sent', async () => {
            notify();
            await gate;
            put(2, stats(37));
        });
        rpc('send');
        const second = window.__rikkaDrain();
        await entered;
        const joined = await run(resume);
        await second;
        put(2, {stat_data:{HP:'{{get_message_variable::other}}'}, other:12});
        const opaque = await run();
        put(2, stats(37));
        // Stale generation must never refresh the old mirror from another chat.
        const read = RikkaBridge.readMessageRows;
        RikkaBridge.readMessageRows = request => {
            const reply = JSON.parse(read(request));
            reply.snapshot.chat = 'other';
            return JSON.stringify(reply);
        };
        const stale = await new Promise(resolve => {
            Object.assign(RikkaBridge, {
                readGenerationHook: () => JSON.stringify({sampling:{},messages:[{role:'system',content:prompt[0]}]}),
                onGenerationHooksResult: (key,id,value) => resolve(value),
            });
            window.__rikkaRunGenerationHooks('stale');
        });
        RikkaBridge.readMessageRows = read;
        return {shim, pending, before, committed, after, empty, cleared, alternate, panel, joined, opaque, stale};
    }, {restart:Boolean(process.env.F10_RESTORE),draft:Boolean(process.env.F10_DRAFT)});
    console.log(JSON.stringify(result));
    const baseline = process.argv.includes('--hd4c');
    const missing = ['null','null','null'];
    const hp = n => [JSON.stringify({HP:n}), 'HP: '+n, String(n)];
    if (process.env.F10_DRAFT) {
        const base = process.env.F10_REVIEW_BASE === '1';
        assert.equal(result.initial, '1');
        assert.equal(result.current.revisions[0], '2');
        assert.equal(result.current.variables[0].stat_data.HP, 75);
        assert.equal(result.mirror, 12);
        assert.deepEqual(result.live,hp(12));
        assert.ok(result.called >= 3);
        for (const sent of [result.none,result.other]) {
            if (base) assert.match(sent[0], /get_message_variable/);
            else assert.deepEqual(sent,hp(90));
        }
        assert.deepEqual(result.local,hp(base ? 12 : 90));
        assert.deepEqual(result.conflict,hp(base ? 12 : 75));
        return;
    }
    if (process.env.F10_RESTORE) {
        const saved = JSON.parse(fs.readFileSync(process.env.F10_RESTORE, 'utf8'));
        for (const [index, node] of saved.messageNodes.entries()) {
            const row = result.restored[index];
            assert.equal(row.id, node.id);
            assert.deepEqual(row.swipe_ids, node.messages.map(m => m.id));
            assert.deepEqual(row.revisions, node.messages.map(m => String(m.mvuRevision ?? 0)));
            assert.equal(row.swipe_id, node.selectIndex ?? 0);
        }
        assert.deepEqual(result.sent, hp(37));
        return;
    }
    if (process.env.F10_DIR) {
        fs.writeFileSync(process.env.F10_DIR + '/floors.json', await page.evaluate(() => rpc('snapshot')));
    }
    if (baseline) assert.match(result.shim[0], /get_message_variable/);
    else assert.deepEqual(result.shim, hp(90));
    assert.equal(result.before[1].variables_present[0], false);
    assert.deepEqual(result.pending, baseline ? missing : hp(90));
    assert.equal(result.after[1].variables_present[0], true);
    assert.deepEqual(result.committed, hp(75));
    assert.deepEqual(result.empty, missing);
    assert.equal(result.cleared[1].variables_present[0], true);
    if (!baseline) {
        assert.deepEqual(result.alternate, hp(55));
        assert.deepEqual(result.panel, hp(42));
        assert.deepEqual(result.joined, hp(37));
        assert.equal(result.opaque[2], '{{get_message_variable::other}}');
        assert.equal(result.stale, 'STALE');
    }
};
