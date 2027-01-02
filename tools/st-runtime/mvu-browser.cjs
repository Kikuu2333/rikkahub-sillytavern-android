// Optional external runner. Requires an existing Chromium + Playwright installation.
// MVU_TEST_CP must include the JVM fixture, production classes and Kotlin runtime.
const { chromium } = require('playwright');
const { spawn } = require('node:child_process');
const { createInterface } = require('node:readline');
const fs = require('node:fs');
const assert = require('node:assert/strict');
const path = require('node:path');
const root = path.resolve('app/src/main/assets/st-runtime');
const origin = process.argv.includes('--f07-page') ? 'https://rikkahub.local' : 'https://appassets.androidplatform.net';
const lab = process.argv.includes('--lab');
const surface = process.argv.includes('--f07-page');
const reason = process.argv.includes('--reason');
const before = process.argv.includes('--before');
const thought = process.argv.includes('--thought');

async function run(page, jvm) {
    const lines = createInterface({ input: jvm.stdout })[Symbol.asyncIterator]();
    page.on('console', msg => {
        if (msg.type() === 'error' || msg.type() === 'warning') console.log(msg.text().slice(0, 2000));
    });
    page.on('pageerror', e => console.log(e.stack));
    await page.route('**/*', async route => {
        const url = new URL(route.request().url());
        if (url.origin !== origin) return route.abort();
        if (url.pathname === '/fixture') {
            jvm.stdin.write(route.request().postData() + '\n');
            const line = await lines.next();
            if (line.done) throw Error('JVM fixture stopped');
            return route.fulfill({ body: line.value, contentType: 'text/plain' });
        }
        if (thought && url.pathname === '/st-runtime/mvu/bundle.js') {
            const asset = fs.readFileSync(path.join(root, 'mvu/bundle.js'), 'utf8');
            return route.fulfill({ contentType: 'application/javascript', body: asset +
                '\nwindow.probe = { begin: xo, end: No, pi: no, update: $t, floor: Yt };' });
        }
        if (url.pathname === '/version') return route.fulfill({ json: { pkgVersion: '1.19.0' } });
        if (surface) {
            const base = path.dirname(root);
            const file = path.resolve(base, '.' + url.pathname.replace(/^\/assets\//, '/'));
            return file.startsWith(base + '/') && fs.existsSync(file) ? route.fulfill({path:file}) : route.abort();
        }
        const asset = decodeURIComponent(url.pathname).replace(/^\/st-runtime\//, '/').replace(/^\/npm\//, '/vendor/npm/');
        const file = path.resolve(root, '.' + asset);
        if (!file.startsWith(root + '/') || !fs.existsSync(file)) return route.abort();
        return route.fulfill({ path: file, contentType: file.endsWith('+esm') ? 'application/javascript' : undefined });
    });
    await page.addInitScript(({before,card,origin}) => {
        if (card && window !== window.top) return;
        window.rpc = (method, payload = '') => {
            const req = new XMLHttpRequest();
            req.open('POST', origin + '/fixture', false);
            req.send(JSON.stringify([method, payload]));
            return req.responseText;
        };
        const chat = rpc('chat');
        window.RikkaBridge = {
            variableUpdateSegments: (text, id) => rpc('segments', JSON.stringify([text, id])),
            substituteParams: text => JSON.parse(rpc('expand', text)),
            filterVariableUpdateText: text => JSON.parse(rpc('text', text)),
            filterVariableUpdateParts: slots => rpc('parts', slots),
            getActiveConversationId: () => chat,
            generationListeners(key, active) { window.hooks = { key, active }; },
            getRuntimeGeneration: () => '1',
            getCharacterJson: () => JSON.stringify({ name: 'Assistant' }),
            emitEvent(name, value) {
                if (name === 'boot_complete') window.boot = JSON.parse(value);
            },
            saveThirdPartySettings(json) { window.saved = JSON.parse(json); return true; },
            variableRequest: (key, type, request) => rpc('variables', JSON.stringify([key, type, request])),
            readMessageRows: request => rpc('read', request),
            commitMessageRows: request => rpc('commit', request) === 'true',
        };
        if (!before) {
            RikkaBridge.openTavernEvents = () => rpc('open');
            RikkaBridge.takeTavernEvent = key => rpc('take', key);
        }
        if (card) {
            window.testCard = card;
            RikkaBridge.getTavernScriptsJson = () => JSON.stringify(card.data.extensions);
            RikkaBridge.onScriptButtons = (json, generation) => {
                window.reported = JSON.parse(json);
                if (generation) window.commands = JSON.parse(rpc('buttons', JSON.stringify([json,generation])));
            };
        }
    }, {before, origin, card:process.argv.includes('--buttons') ? require('./hd4e/button-card.json') : null});
    if (process.argv.includes('--f07-settings')) return require('./f07/browser.cjs').settings(page);
    if (surface) return require('./f07/browser.cjs')(page, true);
    if (process.argv.includes('--f07-panel')) return require('./f07/browser.cjs').panel(page);
    if (process.argv.includes('--f19')) return require('./hd4f2/variables.cjs')(page);
    await page.goto(origin + '/st-runtime/index.html');
    await page.waitForFunction(() => window.boot, null, { timeout: 15000 });
    assert.ok(await page.evaluate(() => boot.mvuReady));
    if (thought) {
        await require('./hd4f4/origins.cjs')(page);
        return require('./hd4f4/boundaries.cjs')(page);
    }
    if (process.argv.includes('--f07')) return require('./f07/browser.cjs')(page, false);
    if (process.argv.includes('--buttons')) return require('./hd4e/buttons.cjs')(page);
    if (process.argv.includes('--f10')) return require('./f10/floors.cjs')(page);
    if (process.argv.includes('--f05')) return require('./f05/provider.cjs')(page);
    const result = await page.evaluate(async ({ before, lab }) => {
        const bus = SillyTavern.getContext().eventSource;
        const listeners = bus.events.message_received.length;
        const events = [], reads = [], observers = [];
        for (const name of ['message_sent', 'generation_started', 'message_received', 'generation_ended',
            'mag_command_parsed', 'mag_variable_update_ended']) {
            const observe = (...args) => {
                events.push(name);
                if (name === 'message_received') reads.push([args, getChatMessages(args[0])[0].message]);
            };
            bus.on(name, observe);
            observers.push([name, observe]);
        }
        const rows = () => JSON.parse(rpc('read', '{"range":"all"}')).snapshot.rows;
        const counts = () => rows().map(row => row.variables.map(v => v?.stat_data?.[lab ? '计数器' : 'count'] ?? null));
        const rounds = [];
        for (const type of before ? ['normal'] : ['normal', 'normal', 'regenerate']) {
            const signal = rpc('turn', type);
            // Same wakeup as Android. No event name, argument or variable is supplied by this driver.
            if (before) await new Promise(resolve => setTimeout(resolve, 3300));
            else if (signal === 'wake') await window.__rikkaDrain();
            rounds.push(counts());
        }
        for (const [name, observe] of observers) bus.removeListener(name, observe);
        return { listeners, events, reads, rounds };
    }, { before, lab });
    console.log(JSON.stringify(result));
    assert.ok(result.listeners > 1);
    if (before) {
        assert.deepEqual(result.events, []);
        assert.deepEqual(result.rounds, [[[0], [null], [null]]]);
        return;
    }
    assert.deepEqual(result.reads.map(([args]) => args), [[2, 'normal'], [4, 'normal'], [4, 'regenerate']]);
    assert.ok(result.reads.every(([, text]) => text.includes('<JSONPatch>')));
    if (lab) {
        assert.equal(result.reads[0][1], '\n测试第一轮。\n<UpdateVariable>\n<JSONPatch>\n' +
            '[{"op":"delta","path":"/计数器","value":1}]\n</JSONPatch>\n</UpdateVariable>\n\n<StatusPlaceHolderImpl/>\n');
    }
    assert.deepEqual(result.rounds, [
        [[0], [0], [1]],
        [[0], [0], [1], [1], [2]],
        [[0], [0], [1], [1], [2, 6]],
    ]);
    for (const name of ['mag_command_parsed', 'mag_variable_update_ended']) {
        assert.equal(result.events.filter(event => event === name).length, 5);
    }
    // A real asynchronous listener switches away between parsing and persistence.
    const race = await page.evaluate(async lab => {
        const bus = SillyTavern.getContext().eventSource;
        let switched = false;
        const switchBranch = async () => {
            await Promise.resolve();
            rpc('switch');
            switched = true;
        };
        bus.on('mag_before_message_update', switchBranch);
        if (rpc('turn', 'regenerate') === 'wake') await window.__rikkaDrain();
        bus.removeListener('mag_before_message_update', switchBranch);
        const node = JSON.parse(rpc('read', '{"range":"all"}')).snapshot.rows.at(-1);
        return { switched, selected: node.swipe_id, values: node.variables.map(v => v?.stat_data?.[lab ? '计数器' : 'count'] ?? null) };
    }, lab);
    assert.deepEqual(race, { switched: true, selected: 0, values: [2, 6, null] });
    console.log('B15 rejected stale write', race);

    // Hold the full-save acknowledgement until both script facades have returned.
    const delivery = await page.evaluate(async () => {
        rpc('observe');
        const ctx = SillyTavern.getContext();
        const events = [];
        for (const name of ['message_swiped', 'message_updated']) {
            ctx.eventSource.on(name, (...args) => events.push([name, ...args]));
        }
        const checkpoints = [];
        async function save() {
            const immediate = events.splice(0);
            const receipts = rpc('saved');
            await window.__rikkaDrain();
            checkpoints.push([immediate, receipts, events.splice(0)]);
        }
        await ctx.swipe.to(1);
        await save();
        ctx.updateMessageBlock(4, { mes: 'edited' });
        await save();
        await ctx.swipe.to(1);
        ctx.updateMessageBlock(4, { mes: 'edited' });
        await save();
        await TavernHelper.eventEmit('message_updated', 4);
        await TavernHelper.eventEmitAndWait('message_updated', 4);
        return { checkpoints, events };
    });
    console.log('P02 receipts', JSON.stringify(delivery));
    assert.deepEqual(delivery, {
        checkpoints: [
            [[], '2', [['message_swiped', 4], ['message_updated', 4]]],
            [[], '1', [['message_updated', 4]]],
            [[], '0', []],
        ],
        events: [['message_updated', 4], ['message_updated', 4]],
    });
    if (lab && reason) await checkConflicts(page);
}

// Interleave another operation *after* the JVM accepts MVU's text patch,
// before the listener resumes. No script supplies the MVU variable update.
async function checkConflicts(page) {
    for (const kind of ['text', 'revision', 'switch', 'delete', 'truncate', 'binding']) {
        const outcome = await page.evaluate(async kind => {
            const bridge = window.RikkaBridge;
            const commit = bridge.commitMessageRows;
            const last = () => JSON.parse(rpc('read', '{"range":"all"}')).snapshot.rows.at(-1);
            let injected = false, after, attempts = 0;
            bridge.commitMessageRows = request => {
                if (injected) attempts++;
                const ok = commit(request);
                const patch = JSON.parse(request).patches[0];
                if (ok && !injected && patch?.edits?.mes !== undefined) {
                    const row = last();
                    if (kind === 'binding') {
                        bridge.getRuntimeGeneration = () => '2';
                        bridge.getActiveConversationId = () => 'other';
                    } else if (['switch', 'delete', 'truncate'].includes(kind)) {
                        if (rpc(kind) !== 'ok') return false;
                    } else {
                        const external = JSON.parse(request);
                        // Change just one newline or just the branch revision.
                        const i = row.swipe_id;
                        patch.expected = { mes: row.mes, revision: row.revisions[i] };
                        patch.edits = kind === 'text' ? { mes: row.mes } : {};
                        patch.changes = kind === 'revision' ?
                            [{ id: row.swipe_ids[i], revision: row.revisions[i], value: { external: true } }] : [];
                        external.patches = [patch];
                        if (!commit(JSON.stringify(external))) return false;
                    }
                    after = last();
                    if (kind === 'text' && after.mes !== row.mes + '\n') return false;
                    if (kind === 'revision' && !after.variables[after.swipe_id].external) return false;
                    if (kind === 'switch' && after.swipe_id === row.swipe_id) return false;
                    if (kind === 'delete' && after.swipe_ids.includes(row.swipe_ids[row.swipe_id])) return false;
                    if (kind === 'truncate' && after.id === row.id) return false;
                    injected = true;
                }
                return ok;
            };
            if (rpc('turn', kind === 'binding' ? 'normal' : 'regenerate') === 'wake') await window.__rikkaDrain();
            bridge.commitMessageRows = commit;
            return { injected, attempts, unchanged: JSON.stringify(last()) === JSON.stringify(after) };
        }, kind);
        console.log('G3-P01 conflict', kind, outcome);
        assert.deepEqual(outcome, { injected: true, attempts: 0, unchanged: true });
    }
}

(async () => {
    assert.ok(process.env.MVU_TEST_CP, 'Set MVU_TEST_CP to the compiled JVM test classpath');
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    const jvm = spawn('java', ['-cp', process.env.MVU_TEST_CP, 'me.rerere.rikkahub.data.st.runtime.TavernBrowserFixture',
        ...(thought ? ['thought'] : []), ...(surface ? ['page'] : []), ...(lab ? ['lab'] : []), ...(reason ? ['reason'] : [])],
        { stdio: ['pipe', 'pipe', 'inherit'] });
    try {
        await run(await browser.newPage(), jvm);
    } finally {
        jvm.stdin.end();
        await browser.close();
    }
})();
