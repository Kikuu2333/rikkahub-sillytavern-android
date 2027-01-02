// Run with node --test. All requests, including optional beta dependencies, resolve to local files.
const { chromium } = require('playwright');
const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const root = path.resolve('app/src/main/assets/st-runtime');
const origin = 'https://appassets.androidplatform.net';
const beta = process.env.MVU_BETA_DIR;
if (beta) {
    const data = fs.readFileSync(path.join(beta, 'bundle.js'));
    assert.equal(require('node:crypto').createHash('sha256').update(data).digest('hex'),
        '67a07d2bacb9bebe6f37d6c117eb0d16bc03ded483c3735cc3481d738de4a5dd');
}
const cdn = 'https://testingcf.jsdelivr.net';
const betaUrl = cdn + '/gh/MagicalAstrogy/MagVarUpdate@008f155167284a2201dd68c700199eef195845cb/artifact/bundle.js';
const cardUrl = beta ? betaUrl : origin + '/st-runtime/mvu/bundle.js';
let browser;
before(async () => {
    browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
});
after(() => browser.close());
const script = (id, content, source = 'character') => ({ type: 'script', name: 'Probe', id, content, _rikkaSource: source });

async function open(t, scripts, mode = '') {
    const page = await browser.newPage();
    page.setDefaultTimeout(15000);
    const errors = [];
    t.after(async () => {
        await page.close();
        assert.deepEqual(errors, []);
    });
    page.on('pageerror', error => errors.push(error.message));
    if (process.env.DEBUG_HD) page.on('console', m => console.log(m.text().slice(0, 200)));
    await page.route('**/*', async route => {
        const url = new URL(route.request().url());
        if (beta && url.origin === cdn) {
            if (url.href !== betaUrl && !url.pathname.startsWith('/npm/')) return route.abort();
            const asset = url.href === betaUrl ? 'bundle.js' : url.pathname.slice(1);
            const file = [path.resolve(beta), path.join(root, 'vendor')].map(dir => path.join(dir, asset))
                .find(file => fs.existsSync(file) && fs.statSync(file).isFile());
            if (!file) return route.abort();
            return route.fulfill({path: file, contentType: 'application/javascript', headers: {'Access-Control-Allow-Origin': '*'}});
        }
        if (url.origin !== origin) return route.abort();
        // Test-only access to the pinned module's private request and Pi capture functions.
        if (mode === 'thought' && url.href === cardUrl) {
            const bundle = fs.readFileSync(path.join(root, 'mvu/bundle.js'), 'utf8');
            return route.fulfill({ contentType: 'application/javascript', body: bundle +
                '\nwindow.probe = { request: So, begin: xo, end: No, settings: () => yt.D(), pi: no };' });
        }
        if (url.pathname === '/gate.js') {
            // Hold dynamic import until discovery expires or the host reports an active evaluation.
            await page.waitForFunction(() => fixture.logs.some(s => s.includes('mvu_module_pending')) ||
                fixture.created.includes('mvu-runtime-iframe') || fixture.logs.some(s => s.includes('script_unmount id=B')));
            return route.fulfill({ body: 'export {};', contentType: 'application/javascript' });
        }
        if (url.pathname === '/delayed.js') {
            await new Promise(resolve => setTimeout(resolve, 2700));
            return route.fulfill({ body: 'export {};', contentType: 'application/javascript' });
        }
        if (url.pathname === '/version') return route.fulfill({ json: { pkgVersion: '1.19.0' } });
        const file = path.resolve(root, '.' + url.pathname.replace(/^\/st-runtime\//, '/').replace(/^\/npm\//, '/vendor/npm/'));
        if (!file.startsWith(root + '/') || !fs.existsSync(file)) return route.abort();
        return route.fulfill({ path: file, contentType: file.endsWith('+esm') ? 'application/javascript' : undefined });
    });
    await page.addInitScript(({ scripts, mode }) => {
        if (window !== top) return;
        const row = {
            id: 'floor', message_id: 0, name: 'Assistant', swipe_id: 1, swipe_ids: ['a', 'b'],
            revisions: ['0', '4'], swipes: ['one', 'two'], mes: 'two', variables: [null, null],
        };
        const start = performance.now();
        const f = window.fixture = {
            scripts, mode, row, logs: [], events: [], trace: [], commits: [], created: [],
            generation: '1', chat: 'A', buttons: [], counts: {},
            vars: { chat: { version: '1', values: { keep: 3 } }, global: { version: '1', values: {} } },
            edits: [],
        };
        if (mode.startsWith('gate-')) {
            const gates = new Map();
            window.gate = name => {
                if (!gates.has(name)) gates.set(name, Promise.withResolvers());
                return gates.get(name);
            };
            window.stage = name => {
                f.trace.push([Math.round(performance.now() - start), name]);
                gate(name).resolve();
            };
        }
        const initialized = Promise.withResolvers();
        new MutationObserver(records => {
            for (const record of records) for (const node of record.addedNodes) {
                if (node.tagName === 'IFRAME') f.created.push(node.id);
            }
        }).observe(document, { childList: true, subtree: true });
        const json = JSON.stringify;
        window.RikkaBridge = {
            variableUpdateSegments(text) { return JSON.stringify([this.filterVariableUpdateText(text)]); },
            filterVariableUpdateText(text) {
                if (mode === 'thought') (f.filters ??= []).push(text);
                return text;
            },
            getRuntimeGeneration: () => f.generation,
            openTavernEvents: () => f.generation, takeTavernEvent: () => "", saveThirdPartySettings: () => true,
            getActiveConversationId: () => f.chat,
            getTavernScriptsJson: () => json({ tavern_helper: { scripts: f.scripts } }),
            getCharacterJson: () => json({ name: 'Assistant', avatar: 'probe.png', data: { extensions: { world: 'primary' } } }),
            getThirdPartySettingsJson: () => json({ mvu_settings: { 兼容性: { 更新到聊天变量: mode.startsWith('mirror') } } }),
            getWorldNamesJson: () => json(mode === 'snapshot' ? {
                world_names: ['primary', 'chat', 'other', 'second'], globalSelect: [], charLore: [],
                chatBooks: ['chat', 'second'], primaryWorld: 'primary',
            } : mode.startsWith('mirror') ? {
                world_names: ['global', 'primary'], globalSelect: ['global'], charLore: [],
            } : {
                world_names: ['global', 'primary', 'extra', 'chat', 'empty'],
                selected: ['global', 'primary', 'extra'], globalSelect: ['global'], chatWorld: 'chat',
                charLore: [{ name: 'probe', extraBooks: ['extra'] }],
            }),
            getLorebookJson(name) {
                f.trace.push('read-' + name);
                if (name === 'empty') return json({ entries: {} });
                if (name === 'missing' || (['fail','mirror-fail'].includes(f.mode) && name === 'primary')) return 'null';
                return json({ entries: { 7: { comment: '[initvar]', disable: true,
                    content: json({ [name]: name === 'primary' ? '7' : 1 }) } } });
            },
            readMessageRows: () => json({ token: f.generation, snapshot: {
                rows: [row], count: 1, last: row.id, chat: f.chat, offset: 0,
            } }),
            commitMessageRows(request) {
                const { token, chat, patches: [p] } = JSON.parse(request);
                if (chat !== f.chat || token !== f.generation || p.node !== row.id || p.selected !== row.swipe_id ||
                    json(p.ids) !== json(row.swipe_ids) || p.changes.some(c => c.revision !== row.revisions[row.swipe_ids.indexOf(c.id)])) return false;
                for (const c of p.changes) {
                    const i = row.swipe_ids.indexOf(c.id);
                    row.variables[i] = c.value;
                    row.revisions[i] = String(+c.revision + 1);
                }
                f.trace.push('commit');
                f.commits.push(p);
                return true;
            },
            readAllVariables(key, id) {
                if (key !== f.generation) return "";
                return json({ script: id });
            },
            variableRequest(key, type, edit) {
                const doc = f.vars[type];
                if (key !== f.generation || !doc) return '';
                if (edit) {
                    const patch = JSON.parse(edit);
                    if (patch.version !== doc.version) return '';
                    if (patch.replace) doc.values = {};
                    Object.assign(doc.values, patch.values);
                    for (const name of patch.delete) delete doc.values[name];
                    doc.version = String(+doc.version + 1);
                    f.edits.push([type, patch]);
                }
                return json(doc);
            },
            generationHookActive: key => key === f.generation,
            readGenerationHook: () => json({ messages: [{ role: 'user', _rikkaId: 'question',
                content: 'first={{get_message_variable::stat_data.primary}}/{{get_message_variable::stat_data.index}}' }],
                sampling: {}, model: 'probe', type: 'normal' }),
            onGenerationHooksResult(key, id, value) {
                f.prompt = JSON.parse(value).messages[0].content;
                f.trace.push('prompt');
            },
            onMvuInitialization(key, outcome) {
                f.outcome = outcome;
                initialized.resolve(outcome);
                if (mode.startsWith('first') && outcome === 'committed' && key === f.generation) {
                    f.started = window.__rikkaRunGenerationHooks('first');
                }
            },
            emitEvent(name, data) {
                f.events.push([name, JSON.parse(data)]);
                if (mode.startsWith('first') && name === 'scripts_loaded') {
                    f.requested = [!!window.Mvu, f.commits.length];
                    f.early = window.__rikkaRunGenerationHooks('early');
                }
                if (name === 'mvu_ready') f.publishedAt = f.commits.length;
            },
            log(level, text) {
                f.logs.push(text);
                if (mode === 'gate-03b' && text.startsWith('mvu_module_pending')) window.stage('publish');
                if (/^script_(mount|unmount)|^mvu_(init|offer|claim|module_pending|evaluation_finished)/.test(text)) {
                    f.trace.push([Math.round(performance.now() - start), text]);
                }
            },
            onScriptButtons(value) { f.buttons = JSON.parse(value); },
        };
        if (mode === 'first-listener') window.RikkaBridge.panelCommand = raw => {
            const p = JSON.parse(raw);
            if (p.kind !== 'trigger_slash') return false;
            if (p.startupListener && !p.script.startsWith('/echo')) {
                queueMicrotask(() => window.__rikkaPanelCommandResult(p.requestId, {ok:false,error:'startup insertion'}));
                return true;
            }
            f.trace.push('bridge:' + p.script);
            // A successful insert cannot acknowledge until the native startup waiter resolves.
            const gate = p.script.startsWith('/echo') ? Promise.resolve('idle') : initialized.promise;
            gate.then(outcome => window.__rikkaPanelCommandResult(p.requestId, {
                ok: ['committed','idle'].includes(outcome), result:'ok', error: outcome,
            }));
            return true;
        };
    }, { scripts, mode });
    await page.goto(origin + '/st-runtime/index.html');
    await page.waitForFunction(() => fixture.events.some(([n]) => n === 'boot_complete'));
    if (process.env.DEBUG_HD) console.log(await page.evaluate(() => [fixture.trace, fixture.events, fixture.logs.slice(-6)]));
    return page;
}

// Exercise the actual bundled MVU through the card loader as well as the fallback iframe.
const loader = script('loader', `/* MagVarUpdate */ import '${cardUrl}';`);
const schema = script('schema', `
    await waitGlobalInitialized('Mvu');
    const f = parent.fixture;
    f.trace.push('schema');
    // StageDog registerMvuSchema initialization contract with deliberately asynchronous parsing.
    const shape = z.looseObject({ primary: z.coerce.number(), extra: z.number(), global: z.number() });
    eventOn(Mvu.events.VARIABLE_INITIALIZED, async (data, index) => {
        await new Promise(resolve => setTimeout(resolve, 20));
        const result = await shape.safeParseAsync(data.stat_data);
        if (!result.success) throw Error('bad initial data');
        data.stat_data = { ...result.data, index };
        f.trace.push('parsed-' + index);
        if (f.mode === 'race' && index === 0) f.row.revisions[1] = '5';
    });`);
const ordinary = script('plain', `
    const f = parent.fixture;
    f.dom = $('#tavern_helper').find('div[data-script-id]').toArray().map(el => el.dataset.scriptId);
    f.jquery = $ === parent.$ && jQuery === parent.jQuery;
    $(() => { f.ready = true; });
    console.log('single');
    console.log('same');
    console.log('same');`);

test('R01 script jQuery, ready, DOM order and duplicate host containers', async t => {
    const page = await open(t, [ordinary, loader]);
    await page.waitForFunction(() => fixture.ready);
    const f = await page.evaluate(() => fixture);
    assert.deepEqual(f.dom, ['plain', 'loader']);
    assert.equal(f.jquery, true);
    assert.equal(f.events.find(([n]) => n === 'mvu_ready')[1].source, 'script');
    await page.evaluate(() => document.body.prepend(Object.assign(document.createElement('div'), { id: 'tavern_helper' })));
    await page.waitForFunction(() => $('#tavern_helper').find('div[data-script-id]').length === 2);
});

test('R08-R10 separate scopes, disabled entry, absent vs empty', async t => {
    const page = await open(t, [loader]);
    const result = await page.evaluate(async () => {
        const w = document.querySelector('iframe').contentWindow;
        return [w.getLorebookSettings().selected_global_lorebooks, w.getCharLorebooks(),
            w.getChatWorldbookName('current'), (await w.getLorebookEntries('primary'))[0].enabled,
            await w.getLorebookEntries('empty'), await w.getLorebookEntries('missing').then(() => false, () => true)];
    });
    assert.deepEqual(result, [['global'], { primary: 'primary', additional: ['extra'] }, 'chat', false, [], true]);
});

for (const card of [true, false]) test('R11-R15 real MVU schema and swipes, card=' + card, async t => {
    const page = await open(t, [...(card ? [loader] : []), script('first', ''), schema]);
    await page.waitForFunction(() => fixture.commits.length);
    const f = await page.evaluate(() => fixture);
    assert.equal(f.events.find(([n]) => n === 'mvu_ready')[1].source, card ? 'script' : 'bundle');
    assert.equal(f.commits.length, 1);
    assert.deepEqual(f.commits[0].changes.map(c => [c.id, c.revision]), [['a','0'], ['b','4']]);
    assert.deepEqual(f.row.variables.map(v => v.stat_data), [0, 1].map(index => ({ primary: 7, extra: 1, global: 1, index })));
    // A raw character settings lookup also reads primary. The initvar pass starts with global.
    const start = f.trace.indexOf('read-global');
    assert.ok(f.trace.indexOf('schema') >= 0 && f.trace.indexOf('schema') < start);
    assert.deepEqual(f.trace.slice(start, start + 3), ['read-global', 'read-primary', 'read-extra']);
    assert.ok(f.trace.indexOf('parsed-1') < f.trace.indexOf('commit'));
    const update = await page.evaluate(async () => {
        await SillyTavern.getContext().eventSource.emit('generation_started', 'normal', {}, false);
        const options = { type: 'message', message_id: 0 };
        const old = Mvu.getMvuData(options);
        const next = await Mvu.parseMessage('<UpdateVariable>\n<JSONPatch>\n[{"op":"replace","path":"/primary","value":8}]\n</JSONPatch>\n</UpdateVariable>', old);
        await Mvu.replaceMvuData(next, options);
        await __rikkaMvuReload('1');
        return [old.stat_data.primary, fixture.row.variables.map(v => v.stat_data.primary), fixture.row.revisions];
    });
    assert.deepEqual(update, [7, [7, 8], ['1', '6']]);
    if (card) {
        const fallback = await page.evaluate(async () => {
            fixture.scripts[0].content = '/* MagVarUpdate: module did not publish */';
            await __rikkaMvuReload('1');
            return [fixture.events.filter(([n]) => n === 'mvu_ready').at(-1)[1].source,
                fixture.row.variables.map(v => v.stat_data.primary), fixture.row.revisions];
        });
        assert.deepEqual(fallback, ['bundle', [7, 8], ['1', '6']]);
    }
});

test('R02/R03 two real publishers, later DOM registration wins even if delayed', async t => {
    const later = script('later', `/* MagVarUpdate */
        await new Promise(resolve => setTimeout(resolve, 300));
        await import('${cardUrl}');`);
    const page = await open(t, [loader, later, schema]);
    const result = await page.evaluate(() => [
        fixture.commits.length, fixture.events.filter(([name]) => name === 'mvu_ready').map(([,e]) => e.source),
        [...document.querySelectorAll('iframe')].map(el => el.id), [...th_unique_check.MVU变量框架],
        Object.getPrototypeOf(Mvu) === document.getElementById('TH-script--later')?.contentWindow.Object.prototype,
    ]);
    assert.deepEqual(result, [1, ['script'], ['TH-script--later', 'TH-script--schema'], ['later'], true]);
});

test('R04/R05 failed loader cannot reclaim parent after fallback', async t => {
    const page = await open(t, [script('slow', `/* MagVarUpdate */
        const host = parent; host.late = () => { host.Mvu = { version: 'late' }; };`), schema]);
    const result = await page.evaluate(() => {
        const owner = Mvu;
        late();
        return [Mvu === owner, fixture.events.find(([n]) => n === 'mvu_ready')[1].source,
            fixture.row.variables[1].stat_data.primary, fixture.commits.length];
    });
    assert.deepEqual(result, [true, 'bundle', 7, 1]);
});

test('R06/R07 removed direct owner and old realm lose publication and write access', async t => {
    const page = await open(t, [loader, schema]);
    const result = await page.evaluate(async () => {
        const frame = document.getElementById('TH-script--loader');
        const write = frame.contentWindow.replaceVariables;
        const publish = frame.contentWindow.Function('host', 'host.Mvu = {version:"retired"}');
        const host = window;
        frame.remove();
        await Promise.resolve();
        const lost = !window.Mvu && !__rikkaMvuStatus().ready;
        fixture.generation = '2';
        fixture.chat = 'B';
        await __rikkaEmit('active_conversation_changed', {conversation_id: 'B'}, '2');
        const second = window.Mvu;
        publish(host);
        let blocked = false;
        try { await write({x:1}, {type:'message', message_id:0}); } catch { blocked = true; }
        return [lost, !!second, window.Mvu === second, blocked, fixture.commits.length];
    });
    assert.deepEqual(result, [true, true, true, true, 1]);
});

for (const [mode, diagnostic] of [['fail', 'read_failed'], ['race', 'rejected']]) {
    test('R10/R13 no partial commit on ' + mode, async t => {
        const page = await open(t, [loader, schema], mode);
        const f = await page.evaluate(() => fixture);
        assert.ok(f.logs.some(s => s.includes('mvu_init ' + diagnostic)));
        assert.equal(f.outcome, diagnostic);
        assert.equal(f.commits.length, 0);
        assert.deepEqual(f.row.variables, [null, null]);
        if (mode === 'race') {
            assert.ok(f.trace.includes('parsed-0') && f.trace.includes('parsed-1'));
            assert.deepEqual(f.row.revisions, ['0', '5']);
        }
    });
}

test('R16-R18 one module execution, no log text deduplication', async t => {
    const page = await open(t, [ordinary]);
    const f = await page.evaluate(() => fixture);
    assert.equal(f.created.filter(id => id === 'TH-script--plain').length, 1);
    assert.deepEqual(f.logs.filter(s => ['single', 'same'].includes(s)), ['single', 'same', 'same']);
    for (const tag of ['predefine-ok', 'module-start']) assert.equal(f.logs.filter(s => s.includes(tag)).length, 1);
    await page.evaluate(() => {
        const child = document.getElementById('TH-script--plain').contentWindow;
        const send = window.__rikkaLog;
        child.dispatchEvent(new child.ErrorEvent('error', {message: 'synthetic'}));
        window.__rikkaLog = undefined;
        child.console.log('fallback-channel');
        window.__rikkaLog = send;
    });
    await page.waitForFunction(() => fixture.logs.includes('fallback-channel'));
    assert.deepEqual(await page.evaluate(() => fixture.logs.filter(s => s.includes('synthetic') ||
        s === 'fallback-channel')), ['[TH-script] error: synthetic', 'fallback-channel']);
});

const counter = script('counter', `
    const f = parent.fixture;
    const hit = key => f.counts[key] = (f.counts[key] || 0) + 1;
    hit('top');
    const id = getScriptId();
    if (id !== TavernHelper._bind._getScriptId()) throw Error('wrong id');
    replaceScriptButtons([{ name: 'add', visible: true }]);
    hit('button');
    eventOn(getButtonEvent('add'), () => hit('click'));
    hit('listener');
    f.saved = { write: replaceVariables, replace: TavernHelper._bind._replaceScriptButtons };
    $(window).on('pagehide', () => hit('unload'));
`);

test('R19-R21/R23 redraw, explicit reload, disable and switch dispose once', async t => {
    const page = await open(t, [counter]);
    const result = await page.evaluate(async () => {
        const f = fixture;
        const click = () => __rikkaFireScriptButton(f.generation, 'counter', 'add');
        const snapshot = () => [f.created.filter(id => id === 'TH-script--counter').length,
            f.counts.top, f.counts.listener, f.counts.button, f.counts.click, f.counts.unload || 0];
        for (let i = 0; i < 3; i++) {
            await __rikkaEmit('active_conversation_changed', { conversation_id: f.chat }, f.generation);
            await SillyTavern.getContext().reloadCurrentChat();
        }
        const first = click();
        const a = snapshot();
        const stale = f.saved;
        await __rikkaMvuReload(f.generation);
        const second = click();
        const b = snapshot();
        f.scripts[0].enabled = false;
        f.chat = 'B';
        f.generation = '2';
        await __rikkaEmit('active_conversation_changed', { conversation_id: f.chat }, f.generation);
        stale.replace([{ name: 'stale' }]);
        let denied = false;
        try { await stale.write({ stale: true }, { type: 'message', message_id: 0 }); } catch { denied = true; }
        const gone = !f.buttons.some(row => row.scriptId === 'counter') && !click() &&
            !document.querySelector('div[data-script-id="counter"]');
        const disposed = f.logs.filter(s => s.includes('script_unmount') && s.includes('id=counter'));
        return [first, a, second, b, snapshot(), denied, gone, disposed];
    });
    assert.deepEqual(result.slice(0,7), [true, [1,1,1,1,1,0], true, [2,2,2,2,2,1], [2,2,2,2,2,2], true, true]);
    assert.equal(result[7].length, 2);
    assert.match(result[7][0], /generation=1.*reason=reload/);
    assert.match(result[7][1], /generation=1.*reason=switch/);
});

test('R22 resolve enabled IDs before mounting and keep distinct same-name scripts', async t => {
    const mark = (source, id = 'dup') => script(id, 'parent.fixture.trace.push(' + JSON.stringify(source) + ')', source);
    const page = await open(t, [mark('global'), mark('character'), mark('preset'),
        mark('global', 'g'), mark('character', 'c'), { ...mark('off'), enabled: false }]);
    const f = await page.evaluate(() => fixture);
    assert.equal(f.created.filter(id => id === 'TH-script--dup').length, 1);
    assert.deepEqual(f.trace.filter(s => ['global','character','preset','off'].includes(s)).sort(),
        ['character','global','preset']);
    const conflicts = f.logs.filter(s => s.includes('script_conflict'));
    assert.equal(conflicts.length, 2);
    assert.match(conflicts[0], /id=dup.*global.*character/);
    assert.match(conflicts[1], /id=dup.*character.*preset/);
});

test('R11 schema registered from a jQuery ready callback in the last consumer', async t => {
    const readySchema = script('ready-schema', '$(async () => {\n' + schema.content + '\n});');
    const page = await open(t, [script('first', ''), readySchema]);
    const f = await page.evaluate(() => fixture);
    assert.deepEqual(f.row.variables.map(v => v?.stat_data?.primary), [7, 7]);
    assert.ok(f.trace.includes('schema') && f.trace.indexOf('schema') < f.trace.indexOf('read-global'));
});

test('R01 slow static dependency reaches module evaluation before the publication deadline', async t => {
    const slow = script('cold', `import '${origin}/delayed.js';\n` + loader.content);
    const page = await open(t, [slow, schema]);
    const f = await page.evaluate(() => fixture);
    assert.deepEqual(f.events.filter(([name]) => name === 'mvu_ready').map(([,e]) => e.source), ['script']);
    assert.deepEqual(f.row.variables.map(v => v?.stat_data?.primary), [7, 7]);
    assert.ok(!f.created.includes('mvu-runtime-iframe'));
});

test('P01 MVU consumes only effective snapshot books, public scopes stay separate', async t => {
    const page = await open(t, [loader, script('public', 'parent.fixture.public = getCharLorebooks()')], 'snapshot');
    const f = await page.evaluate(() => fixture);
    assert.deepEqual(f.public, { primary: 'primary', additional: [] });
    assert.deepEqual(f.row.variables.map(v => v.stat_data), [0, 1].map(() => ({ primary: '7', chat: 1, second: 1 })));
    assert.ok(!f.trace.includes('read-other'));
});

for (const mode of ['mirror-fail', 'mirror']) test('P02 chat compatibility ' + mode, async t => {
    const page = await open(t, [loader], mode);
    if (mode === 'mirror-fail') {
        const f = await page.evaluate(() => fixture);
        assert.deepEqual(f.vars.chat.values, { keep: 3 });
        assert.deepEqual(f.row.variables, [null, null]);
        assert.equal(f.commits.length, 0);
        assert.ok(f.logs.some(s => s.includes('mvu_init read_failed')));
        await page.evaluate(async () => {
            const w = document.getElementById('TH-script--loader').contentWindow;
            await w.updateVariablesWith(v => ({ ...v, other: true }), { type: 'chat' });
            fixture.mode = 'mirror';
            // beta subscribes to generation_started only after initCheck returns.
            await __rikkaMvuReload('1');
        });
    }
    const f = await page.evaluate(() => fixture);
    assert.equal(f.commits.length, 1);
    assert.equal(f.vars.chat.values.keep, 3);
    if (mode === 'mirror-fail') assert.equal(f.vars.chat.values.other, true);
    for (const data of [f.vars.chat.values, ...f.row.variables]) {
        assert.deepEqual(data.stat_data, { global: 1, primary: '7' });
        assert.deepEqual(data.initialized_lorebooks, { global: [], primary: [] });
    }
    assert.equal(await page.evaluate(async () => {
        const w = document.getElementById('TH-script--loader').contentWindow;
        await w.updateVariablesWith(v => ({...v, after: 9}), {type: 'chat'});
        return fixture.vars.chat.values.after;
    }), 9);
});

test('P03 first request before static import and asynchronous schema reads committed selection', async t => {
    const slow = script('cold', `import '${origin}/delayed.js';\n` + loader.content);
    const delayedSchema = script('consumer', schema.content.replace('resolve, 20', 'resolve, 400'));
    const page = await open(t, [slow, delayedSchema], 'first');
    const f = await page.evaluate(() => fixture);
    assert.deepEqual(f.requested, [false, 0]);
    assert.equal(f.early, false);
    assert.equal(f.publishedAt, 0);
    assert.equal(f.outcome, 'committed');
    assert.equal(f.started, true);
    assert.equal(f.prompt, 'first=7/1');
    assert.ok(f.trace.indexOf('parsed-1') < f.trace.indexOf('commit') && f.trace.indexOf('commit') < f.trace.indexOf('prompt'));
});

test('P03 pending schema reports timeout, never sends an empty prompt', async t => {
    const blocked = script('blocked', schema.content.replace('setTimeout(resolve, 20)', 'void resolve'));
    const page = await open(t, [loader, blocked], 'first-timeout');
    const f = await page.evaluate(() => fixture);
    assert.equal(f.outcome, 'timeout');
    assert.equal(f.prompt, undefined);
    assert.equal(f.commits.length, 0);
});

test('P03 publication before the first asynchronous enumeration is not an idle run', async t => {
    const delayed = script('publisher', `/* MagVarUpdate */
        parent.Mvu = { version: 'probe' };
        setTimeout(async () => {
            const books = await getCharLorebooks();
            const entries = await getLorebookEntries(books.primary);
            const row = getChatMessages(0, { include_swipes: true })[0];
            const swipes_data = row.swipes.map((_, index) => ({
                stat_data: { ...JSON.parse(entries[0].content), index },
                initialized_lorebooks: { [books.primary]: [] },
            }));
            await setChatMessages([{ message_id: 0, swipes_data }]);
        }, 300);`);
    const page = await open(t, [delayed], 'first-late');
    await page.waitForFunction(() => fixture.commits.length === 1);
    const f = await page.evaluate(() => fixture);
    assert.equal(f.publishedAt, 0);
    assert.equal(f.outcome, 'committed');
    assert.equal(f.prompt, 'first=7/1');
});

test('P02 all reads fail without an init write, ordinary updates and a fresh enumeration still work', async t => {
    const publisher = script('publisher', `/* MagVarUpdate */
        parent.Mvu = { version: 'probe' };
        const books = await getCharLorebooks();
        try { await getLorebookEntries(books.primary); } catch { /* initCheck has no successful reads */ }
    `);
    const page = await open(t, [publisher], 'fail');
    const result = await page.evaluate(async () => {
        const w = document.getElementById('TH-script--publisher').contentWindow;
        fixture.vars.chat.values.initialized_lorebooks = { primary: [] }; // previous independent mirror
        await w.updateVariablesWith(async data => ({ ...data, count: 2 }), { type: 'chat' });
        fixture.mode = '';
        const books = await w.getCharLorebooks();
        const entry = (await w.getLorebookEntries(books.primary))[0];
        await w.updateVariablesWith(data => Object.assign(data, {
            stat_data: JSON.parse(entry.content), initialized_lorebooks: { [books.primary]: [] },
        }), { type: 'chat' });
        return [fixture.outcome, fixture.vars.chat.values];
    });
    assert.deepEqual(result, ['read_failed', {
        keep: 3, count: 2, initialized_lorebooks: { primary: [] }, stat_data: { primary: '7' },
    }]);
});

// Keep the competing publisher in its own realm. A gated offer is intentionally
// not a complete MVU. Only the genuine winning module/bundle can commit the row.
const offer = `
    const group = (parent.th_unique_check ??= {}).MVU变量框架 ??= new Set();
    group.add(getScriptId());
    parent.stage('A registered');
    const host = parent;
    host.lateOffer = () => { host.Mvu = {version:'stale'}; };
    host.lateOffer();
    host.stage('A offered');
`;
const afterA = "await parent.gate('A offered').promise;";
const loadReal = "await import('" + cardUrl + "');";
const candidate = (id, code) => script(id, '/* MagVarUpdate */\n' + code);
for (const [n, a, b, winner] of [
    ['01', offer, afterA + loadReal, 'B'],
    ['02', "parent.held = window.Function('host', 'host.Mvu={version:1}'); parent.stage('A held'); await parent.gate('release').promise;",
        "await parent.gate('A held').promise;" + loadReal, 'B'],
    ['03', loadReal, "parent.stage('B failed before registration');", 'A'],
    // initGlobals can run after the module returns. Wait for the host's discovery
    // deadline with a real registration, then allow the framework to publish.
    ['03b', `
        ((parent.th_unique_check ??= {}).MVU变量框架 ??= new Set()).add(getScriptId());
        parent.stage('A registered');
        parent.gate('publish').promise.then(() => import('${cardUrl}'));
    `, "parent.stage('B failed before registration');", 'A'],
    ['04', offer, afterA + "parent.th_unique_check.MVU变量框架.add(getScriptId()); parent.stage('B registered without publication');", 'bundle'],
    ['05', "const host=parent; host.lateOffer=()=>{host.Mvu={version:'late'}}; await host.gate('never').promise;", "parent.stage('B failed');", 'bundle'],
    ['07', "parent.stage('A failed');", "parent.stage('B failed');", 'bundle'],
    ['08', offer, afterA + "await import('" + origin + "/gate.js');" + loadReal, 'B'],
]) test('R02-' + n + ' gated owner ' + winner, async t => {
    const page = await open(t, [candidate('A', a), candidate('B', b), schema], 'gate-' + n);
    const actual = await page.evaluate(() => {
        const owner = window.Mvu;
        window.lateOffer?.();
        window.held?.(window);
        return {
            source: fixture.events.filter(([n]) => n === 'mvu_ready').map(([,e]) => e.source),
            live: ['A','B'].filter(id => document.getElementById('TH-script--' + id)),
            stable: owner === window.Mvu, commits: fixture.commits.length,
            trace: fixture.trace,
        };
    });
    console.log(n, JSON.stringify(actual));
    assert.deepEqual(actual.source, [winner === 'bundle' ? 'bundle' : 'script']);
    assert.deepEqual(actual.live, winner === 'bundle' ? [] : [winner]);
    assert.ok(actual.stable);
    assert.equal(actual.commits, 1);
});

test('R02-06 binding changes while a second publisher is pending', async t => {
    const switcher = afterA + `
        const host = parent;
        host.fixture.generation = '2';
        host.fixture.chat = 'B';
        host.fixture.scripts = [];
        host.switched = host.__rikkaEmit('active_conversation_changed', {conversation_id:'B'}, '2');
    `;
    const page = await open(t, [candidate('A', offer), candidate('B', switcher)], 'gate-06');
    await page.waitForFunction(() => fixture.events.some(([n,e]) => n === 'mvu_ready' && e.generation === '2'));
    assert.deepEqual(await page.evaluate(async () => {
        await window.switched;
        const owner = window.Mvu;
        window.lateOffer();
        return [owner === window.Mvu, fixture.commits.length, fixture.events.filter(([n]) => n === 'mvu_ready').length];
    }), [true, 1, 1]);
});

test('P04 initialization listeners cannot wait on their own insertion receipt', async t => {
    const consumer = script('consumer', schema.content.replace('const result =', `
        if (index === 0) {
            f.echo = await triggerSlash('/echo ok');
            for (const cmd of ['/sys note', '/send opening|/trigger']) {
                try { await triggerSlash(cmd); f.trace.push('unexpected success'); }
                catch (e) { f.trace.push('denied:' + e.message); }
            }
        }
        const result =`));
    const page = await open(t, [loader,consumer], 'first-listener');
    const f = await page.evaluate(() => fixture);
    assert.equal(f.echo,'ok');
    assert.deepEqual(f.trace.filter(s => String(s).startsWith('bridge:')), ['bridge:/echo ok']);
    assert.equal(f.trace.filter(s => s === 'denied:startup insertion').length, 2);
    assert.equal(f.outcome,'committed');
    assert.equal(f.prompt,'first=7/1');
    assert.equal(f.commits.length,1);
    assert.equal(await page.evaluate(() => document.getElementById('TH-script--consumer')
        .contentWindow.triggerSlash('/sys ready')), 'ok');
});

test('F19 only the explicit script identity is passed to the document snapshot', async t => {
    const probe = id => script(id, `
        parent.fixture.ids ??= {};
        parent.fixture.ids[getScriptId()] = [
            getAllVariables().script,
            TavernHelper.getAllVariables('other').script,
            TavernHelper._bind._getAllVariables().script,
        ];
    `);
    const page = await open(t, [probe('first'), probe('second'), probe('')]);
    const ids = await page.evaluate(() => fixture.ids);
    assert.deepEqual(ids, {
        first: Array(3).fill('first'), second: Array(3).fill('second'), 'runtime-character-2': Array(3).fill(''),
    });
});

test('F14.2A ordinary frames share live objects and release only the departing owner', async t => {
    const publisher = script('pub', `
        const publish = initializeGlobal;
        parent.fixture.publish = n => publish('HdProbe', { n, self() { return this; } });
    `);
    const consumer = id => script(id, `
        const f = parent.fixture;
        f[getScriptId()] = {
            wait: () => waitGlobalInitialized('HdProbe'),
            read: () => HdProbe,
            late: () => TavernHelper.initializeGlobal('HdLate', 11),
            future: () => waitGlobalInitialized('HdFuture'),
        };
    `);
    const page = await open(t, [publisher, consumer('one'), consumer('two')]);
    const result = await page.evaluate(async () => {
        const f = fixture;
        const frame = id => document.getElementById('TH-script--' + id);
        const es = SillyTavern.getContext().eventSource;
        const first = f.one.wait();
        f.publish(3);
        const shared = await first;
        const identity = shared === await f.two.wait() && shared === f.one.read().self() &&
            shared === f.two.read() && shared === window.HdProbe;
        f.publish(7);
        const reads = [f.one.read().n, f.two.read().n];
        const old = f.one.future();
        const live = f.two.future();
        frame('one').remove();
        const cancelled = await old === undefined;
        const count = es.events.global_HdFuture_initialized.length;
        f.one.late();
        initializeGlobal('HdFuture', 21);
        const stillLive = await live;
        const current = f.two.read().n;
        frame('pub').remove();
        await Promise.resolve(); // allow the existing host mutation observer to run
        f.publish(10);
        return { identity, reads, cancelled, count, stillLive, current,
            gone: !('HdProbe' in window) && !('HdLate' in window) && f.two.read() === undefined,
            listeners: es.events.global_HdFuture_initialized.length };
    });
    assert.deepEqual(result, { identity: true, reads: [7, 7], cancelled: true, count: 1,
        stillLive: 21, current: 7, gone: true, listeners: 0 });
});

test('F14.2A old snapshot and retained script cannot affect a replacement chat', async t => {
    const page = await open(t, [script('source', `
        const f = parent.fixture;
        const publish = initializeGlobal;
        f.old = () => publish('HdLate', 1);
        f.pending = waitGlobalInitialized('HdFuture');
        eventOn('hd_snapshot', () => { f.called = true; f.old(); });
        publish('HdProbe', { v: 7 });
    `)]);
    const result = await page.evaluate(async () => {
        const f = fixture;
        const es = SillyTavern.getContext().eventSource;
        const gate = Promise.withResolvers();
        es.makeFirst('hd_snapshot', () => gate.promise);
        const dispatch = es.emit('hd_snapshot');
        f.scripts = [{ ...f.scripts[0], id: 'new', content: `
            parent.fixture.fresh = waitGlobalInitialized('HdFuture');
        ` }];
        f.generation = '2';
        f.chat = 'B';
        await __rikkaEmit('active_conversation_changed', { conversation_id: 'B' }, '2');
        gate.resolve();
        await dispatch;
        f.old();
        initializeGlobal('HdFuture', 17);
        return [!!f.called, await f.pending === undefined, await f.fresh, 'HdLate' in window,
            'HdProbe' in window, es.events.global_HdFuture_initialized.length];
    });
    assert.deepEqual(result, [false, true, 17, false, false, 0]);
});

test('R2 public APIs before teardown: stale emitter, explicit takeover and undefined', async t => {
    const page = await open(t, [script('owner', `
        parent.fixture.write = initializeGlobal;
        initializeGlobal('HdClaim', 1);
    `), script('peer', 'parent.fixture.peer = true;')]);
    const results = await page.evaluate(async () => {
        const frame = document.getElementById('TH-script--owner');
        const owner = frame.contentWindow;
        const peer = document.getElementById('TH-script--peer').contentWindow;
        const { eventEmit, eventEmitAndWait, eventOnce, initializeGlobal: publish } = owner;
        const calls = [];
        peer.eventOn('hd_ping', n => calls.push(n));
        await eventEmit('hd_ping', 1);
        const ready = peer.waitGlobalInitialized('HdMaybe');
        publish('HdMaybe', undefined);
        await ready;
        const exposed = Object.hasOwn(peer, 'HdMaybe');
        const api = owner.__rikkaEventApi;
        frame.remove();
        // No await between removal and the two dispatch attempts.
        const queued = eventEmit('hd_ping', 2);
        const sync = eventEmitAndWait('hd_ping', 3);
        const before = api.__registrySize();
        eventOnce('hd_ping', () => calls.push(99));
        const delta = api.__registrySize() - before;
        fixture.write('HdClaim', 9);
        if (window.HdClaim !== undefined) throw Error('stale bound publication');
        Object.defineProperty(window, 'HdClaim', { configurable: true, value: 4 });
        publish('HdClaim', 5);
        await Promise.all([queued, sync]);
        await peer.eventEmitAndWait('hd_ping', 6);
        return [calls, delta, exposed, window.HdClaim, Object.hasOwn(window, 'HdMaybe')];
    });
    assert.deepEqual(results, [[1, 6], 0, true, 4, false]);
});

test('R2.1 P01 and P02 real iframe republish and host takeover before release', async t => {
    const page = await open(t, [script('one', 'parent.fixture.one = initializeGlobal;'),
        script('two', 'parent.fixture.two = initializeGlobal;')]);
    const result = await page.evaluate(async () => {
        const a = document.getElementById('TH-script--one');
        const b = document.getElementById('TH-script--two');
        const { one, two } = fixture;
        one('HdLive', 1);
        const peer = b.contentWindow;
        const values = [await peer.waitGlobalInitialized('HdLive')];
        two('HdLive', 2);
        values.push(peer.HdLive);
        one('HdLive', 3);
        values.push(peer.HdLive);
        window.HdLive = 4;
        values.push(peer.HdLive);
        one('HdExit', 5);
        if (window.HdExit !== 5) throw Error('missing live publication');
        // remove() may synchronously release via pagehide. Invalidate the bridge first.
        fixture.generation = '2';
        const managed = typeof Object.getOwnPropertyDescriptor(window, 'HdExit')?.set === 'function';
        if (window.HdExit !== undefined) throw Error('owner still current');
        window.HdExit = 6;
        one('HdExit', 7);
        a.remove();
        b.remove();
        await Promise.resolve();
        return [values, managed, window.HdLive, window.HdExit,
            Object.getOwnPropertyDescriptor(window, 'HdExit').writable];
    });
    assert.deepEqual(result, [[1, 2, 3, 4], true, 4, 6, true]);
});

test('F14.2B main document resolves panel receipts to live numeric floors', async t => {
    const page = await open(t, [script('render-listener', `
        parent.fixture.rendered = [];
        for (const name of ['character_message_rendered', 'user_message_rendered']) {
            eventOn(name, (...args) => parent.fixture.rendered.push([name, ...args]));
        }
    `)]);
    const seen = await page.evaluate(async () => {
        const f = fixture;
        const row = { ...f.row, is_user: false, message_id: 1 };
        const user = { ...f.row, is_user: true, id: 'user', message_id: 0 };
        RikkaBridge.readMessageRows = () => JSON.stringify({ token: f.generation,
            snapshot: { rows: [user, row], count: 2, last: row.id, chat: f.chat, offset: 0 } });
        const event = { name: 'character_message_rendered', chat: f.chat, node: row.id,
            branch: 'b', text: 'two', swipe: 1, floor: 1 };
        const queue = [event, { ...event, name: 'user_message_rendered', node: 'user', floor: 0 },
            { ...event, node: 'user', floor: 0 }, { ...event, floor: 0 }, { ...event, branch: 'a' }, { ...event, swipe: 0 },
            { ...event, text: 'old' }, { ...event, node: 'deleted' }, { ...event, chat: 'B' }];
        RikkaBridge.takeTavernEvent = () => JSON.stringify(queue.shift() || null);
        await window.__rikkaDrain();
        return f.rendered;
    });
    assert.deepEqual(seen, [['character_message_rendered', 1], ['user_message_rendered', 0]]);
});

if (!beta) for (const card of [false, true]) {
    test('HD-4F.4 M01-M07 M10 before real MVU macros ' + (card ? 'card' : 'standalone'), async t => {
        const page = await open(t, card ? [loader] : []);
        const result = await page.evaluate(async () => {
            const events = [];
            const frame = document.querySelector('iframe');
            const input = [
                '<cot>{{setvar::hidden::1}}{{incvar::hidden}}{{decvar::hidden}}{{addvar::hidden::2}}',
                '{{setglobalvar::hidden::1}}{{incglobalvar::hidden}}',
                '<UpdateVariable>_.set("inner", 8);</UpdateVariable>',
                '<JSONPatch>[{"op":"replace","path":"/secret","value":7}]</JSONPatch>',
                '_.set("hidden", 9);</cot>',
                '{{setvar::body::1}}{{incvar::body}}',
                '<UpdateVariable>_.set("outer", 5);</UpdateVariable>',
                '<JSONPatch>[{"op":"replace","path":"/visible","value":6}]</JSONPatch>',
                '_.set("body", 4);',
            ].join('\n');
            fixture.row.mes = fixture.row.swipes[fixture.row.swipe_id] = input;
            const raw = JSON.stringify(fixture.row);
            const message = frame.contentWindow.getChatMessages(0)[0];
            if (message.message !== input) throw Error('Missing assistant projection');
            const data = { stat_data: { inner:0, secret:0, hidden:0, outer:0, visible:0, body:0 }, schema:{} };
            let allow = false;
            RikkaBridge.filterVariableUpdateText = function(text) {
                events.push(['filter', this === RikkaBridge]);
                return allow ? text : text.replace(/<cot>[\s\S]+?<\/cot>/, '');
            };
            RikkaBridge.substituteParams = text => {
                events.push(['expand', text]);
                return text.replace(/{{[^}]+}}/g, '');
            };
            const off = await Mvu.parseMessage(message.message, data);
            allow = true;
            const on = await Mvu.parseMessage(message.message, data);
            delete RikkaBridge.filterVariableUpdateText;
            const denied = await Mvu.parseMessage(message.message, data).then(() => false, () => true);
            return { denied, off: off.stat_data, on: on.stat_data, events, input, same: raw === JSON.stringify(fixture.row),
                blob: frame.src.startsWith('blob:'), localBridge: !!frame.contentWindow.RikkaBridge };
        });
        assert.equal(result.blob, true);
        assert.equal(result.localBridge, false);
        assert.equal(result.denied, true);
        assert.equal(result.same, true);
        assert.deepEqual(result.events, [['filter', true], ['expand', result.input.split('</cot>')[1]],
            ['filter', true], ['expand', result.input]]);
        assert.deepEqual(result.off, { inner:0, secret:0, hidden:0, outer:5, visible:6, body:4 });
        assert.deepEqual(result.on, { ...result.off, inner:8, secret:7, hidden:9 });
    });
}

if (!beta) test('HD-4F.4 M08/M09 request copies, Pi makeLast and concurrent native generation', async t => {
    const page = await open(t, [], 'thought');
    const result = await page.evaluate(async () => {
        const w = document.getElementById('mvu-runtime-iframe').contentWindow;
        const probe = w.probe;
        const raw = [
            { role: 'assistant', content: '<cot>secret</cot>body', tool_calls: [{ id: 'call' }] },
            { role: 'user', content: '<cot>user</cot>' },
            { role: 'system', content: '<cot>system</cot>' },
            { role: 'assistant', content: [
                { type: 'image_url', image_url: { url: 'test' } },
                { type: 'text', text: '<cot>secret</cot>ok' },
                { type: 'tool_result', text: '<cot>tool</cot>' },
            ] },
        ];
        const original = JSON.stringify(raw);
        const bus = SillyTavern.getContext().eventSource;
        const seen = [];
        const response = '<UpdateVariable>_.set("n", 1);</UpdateVariable>';
        let allow = false;
        w.RikkaBridge = { filterVariableUpdateText(text) {
            if (this !== w.RikkaBridge) throw Error('detached bridge');
            return allow ? text : text.replace(/<cot>[\s\S]+?<\/cot>/, '');
        }, variableUpdateSegments(text) {
            return JSON.stringify([this.filterVariableUpdateText(text)]);
        }, filterVariableUpdateParts(json) {
            return JSON.stringify(JSON.parse(json).map(text => text === null ? null : this.filterVariableUpdateText(text)));
        } };
        w.getPreset = () => ({ prompts: [{ id: 'chatHistory' }] });
        w.stopGenerationById = () => true;
        const send = kind => async config => {
            const data = { messages: raw, model: config.custom_api?.model };
            await bus.emit('chat_completion_settings_ready', data);
            seen.push([kind, !!config.custom_api, data.messages]);
            return response + '<cot><UpdateVariable>_.set("n", 9);</UpdateVariable></cot>';
        };
        w.generate = send('current');
        w.generateRaw = send('raw');
        const config = probe.settings().settings.额外模型解析配置;
        const replies = [];
        const captures = [];
        await probe.begin();
        try {
            for (const [preset, source] of [['使用当前预设', '与插头相同'], ['使用其他预设', '与插头相同'], ['使用当前预设', '自定义']]) {
                replies.push(await probe.request(undefined, undefined, undefined,
                    { ...config, 破限方案: preset, 模型来源: source, 其他预设名称:'probe', 应答格式:'普通' }));
            }
            for (const capture of [probe.pi.gH, probe.pi._P]) {
                await capture({}, { onCaptured: ({messages}) => { captures.push(messages); return response; } });
            }
            RikkaBridge.readGenerationHook = () => JSON.stringify({
                messages: [{ role: 'assistant', _rikkaId:'a', content:'<cot>main</cot>ok' }],
                sampling:{}, model:'native', type:'normal',
            });
            await window.__rikkaRunGenerationHooks('overlap');
            allow = true;
            await w.generate({});
        } finally {
            await probe.end();
        }
        allow = false;
        await w.generate({});
        return { seen, captures, replies, response, main:fixture.prompt, same:JSON.stringify(raw) === original, raw };
    });
    assert.equal(result.same, true);
    assert.equal(result.main, '<cot>main</cot>ok');
    assert.deepEqual(result.replies, Array(3).fill(result.response));
    assert.deepEqual(result.seen.slice(0, 3).map(x => x.slice(0, 2)), [['current',false],['raw',false],['current',true]]);
    const clean = structuredClone(result.raw);
    clean[0].content = 'body';
    clean[3].content[1].text = 'ok';
    assert.equal(result.captures.length, 2);
    for (const messages of [...result.seen.slice(0, 5).map(x => x[2]), ...result.captures]) assert.deepEqual(messages, clean);
    for (const [, , messages] of result.seen.slice(5)) assert.deepEqual(messages, result.raw);
});

if (!beta) test('HD-4F.4-R1 initialization and per-event filtering counts', async t => {
    const page = await open(t, [], 'thought');
    const counts = await page.evaluate(async () => {
        const { probe } = document.getElementById('mvu-runtime-iframe').contentWindow;
        const init = fixture.filters.slice();
        const events = [];
        let calls = 0;
        RikkaBridge.filterVariableUpdateParts = json => { calls++; return json; };
        await probe.begin();
        try {
            for (const n of [100, 500, 1000, 2000]) {
                calls = 0;
                const messages = Array.from({ length: n }, (_, i) => ({
                    role: 'assistant', content: [
                        { type: 'text', text: 'A' + i }, { type: 'image_url' }, { type: 'text', text: 'B' + i },
                    ],
                }));
                const data = { messages };
                await SillyTavern.getContext().eventSource.emit('chat_completion_settings_ready', data);
                events.push([data.messages.length, calls]);
            }
        } finally {
            await probe.end();
        }
        return { init, events };
    });
    assert.deepEqual(counts.init.sort(), ['one', 'one', 'two', 'two']);
    assert.deepEqual(counts.events, [[100, 100], [500, 500], [1000, 1000], [2000, 2000]]);
});
