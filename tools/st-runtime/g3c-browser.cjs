// Run from the repository root with the same Chromium, Playwright and MVU_TEST_CP as mvu-browser.cjs.
// Production scripts at three revisions. The embedding Android bridge and lifecycle signals are simulated.
const { chromium } = require('playwright');
const { execFileSync, spawn } = require('node:child_process');
const { createInterface } = require('node:readline');
const assert = require('node:assert/strict');
const upstream = 'dc7d2ea2cb9eea4bf66ae110e7c7c40e3de53158';
const formal = '792411cc986983ae03a731560ceae5b54a8bbfc4';
const candidate = '69ed62051018e60bce5a6ee99154d24ff519036a';
const host = 'https://appassets.androidplatform.net';
const surface = 'https://rikkahub.local';
const command = '(()=>({chat:SillyTavern.getContext().chatId,counts:getChatMessages("all").map(m=>m.data?.stat_data?.["计数器"]??null)}))()';

function asset(ref, name) {
    return execFileSync('git', ['show', ref + ':app/src/main/assets/' + name],
        { maxBuffer: 32 << 20, stdio: ['ignore', 'pipe', 'ignore'] });
}

async function routeAssets(page, ref, rpc) {
    const requests = [];
    page.on('pageerror', err => console.error(err.message));
    await page.route('**/*', async route => {
        const url = new URL(route.request().url());
        if (![surface, host].includes(url.origin)) return route.abort();
        if (rpc && url.pathname === '/fixture') {
            return route.fulfill({ body: await rpc(route.request().postData()), contentType: 'text/plain' });
        }
        if (url.pathname === '/version') return route.fulfill({ json: { pkgVersion: '1.19.0' } });
        const name = decodeURIComponent(url.pathname).replace(/^\/(assets\/)?/, '').replace(/^npm\//, 'st-runtime/vendor/npm/');
        if (name.includes('..')) return route.abort();
        requests.push(name);
        let body;
        try { body = asset(ref, name); } catch { return route.abort(); }
        const contentType = name.endsWith('.html') ? 'text/html' : name.endsWith('.css') ? 'text/css' : 'application/javascript';
        return route.fulfill({ body, contentType: contentType + '; charset=utf-8' });
    });
    return requests;
}

async function hostProbe(browser, ref, warm) {
    const page = await browser.newPage();
    await routeAssets(page, ref);
    await page.addInitScript(warm => {
        const raw = { id: 'N', message_id: 0, name: 'A', mes: 'previous-A', swipes: ['previous-A'],
            swipe_id: 0, swipe_ids: ['S'], revisions: ['1'], variables: [{ stat_data: { 计数器: 17 } }] };
        window.chat = warm ? 'A' : '';
        window.gen = warm ? '1' : '0';
        window.RikkaBridge = {
            getRuntimeGeneration: () => window.gen,
            getActiveConversationId: () => window.chat,
            getCharacterJson: () => '{"name":"Assistant"}',
            getChatJson: () => JSON.stringify(warm ? [raw] : []),
            getMessageVariablesJson: () => JSON.stringify(window.chat ? [raw.variables] : []),
            readMessageRows: () => window.chat ? JSON.stringify({ token: window.gen,
                snapshot: { chat: window.chat, rows: [raw], offset: 0 } }) : 'null',
            commitMessageRows: () => false,
            emitEvent(name) { if (name === 'boot_complete') window.booted = true; },
        };
    }, warm);
    await page.goto(host + '/st-runtime/index.html');
    await page.waitForFunction(() => window.booted, null, { timeout: 25000 });
    const probe = () => page.evaluate(code => window.__rikkaRunScript(code), command);
    if (warm) {
        const prior = await probe();
        assert.equal(JSON.parse(prior.value).chat, 'A');
        // Upstream's non-COMPAT effect simply returns. F02+ explicitly unbinds the host.
        if (ref !== upstream) await page.evaluate(async () => {
            window.chat = '';
            window.gen = '2';
            await window.__rikkaEmit('active_conversation_changed', { conversation_id: '' }, '2');
        });
    }
    const result = await probe();
    console.log(ref.slice(0, 9), warm ? 'A -> page B' : 'cold page B', result.value ?? result.error.split('\n')[0]);
    if (ref === upstream) {
        const value = JSON.parse(result.value);
        assert.equal(value.chat, warm ? 'A' : '');
        assert.equal(value.counts.length, warm ? 1 : 0);
        if (warm) {
            const text = await page.evaluate(() => window.__rikkaRunScript('getChatMessages(0)[0].message'));
            assert.equal(JSON.parse(text.value), 'previous-A');
            const raw = await page.evaluate(() =>
                window.__rikkaRunScript('SillyTavern.getContext().chat[0].variables[0].stat_data.计数器'));
            assert.equal(JSON.parse(raw.value), 17);
        }
    } else {
        assert.equal(result.ok, false);
        assert.match(result.error, warm ? /Expired message context/ : /Unbound message context/);
    }
    await page.close();
}
// Check only the historical page environment and its JS entry, not historical Android delivery.
async function oldPage(browser, ref) {
    const page = await browser.newPage();
    const assets = await routeAssets(page, ref);
    await page.goto(surface + '/assets/webui/index.html');
    const shape = await page.evaluate(() => {
        webui.setPlugins('[]');
        window.observed = [];
        eventOn('message_received', (...args) => observed.push(args));
        webui.emitEvent('MESSAGE_RECEIVED', '[2]');
        return [typeof SillyTavern.getContext, typeof window.Mvu, observed];
    });
    console.log('old page JS entry', ref.slice(0, 9), shape);
    assert.deepEqual(shape, ['undefined', 'undefined', [[2]]]);
    assert.equal(assets.some(name => name.endsWith('mvu/bundle.js')), false);
    await page.close();
}

async function pageProbe(browser) {
    assert.ok(process.env.MVU_TEST_CP);
    const jvm = spawn('java', ['-cp', process.env.MVU_TEST_CP,
        'me.rerere.rikkahub.data.st.runtime.TavernBrowserFixture', 'lab', 'page'],
    { stdio: ['pipe', 'pipe', 'inherit'] });
    const lines = createInterface({ input: jvm.stdout })[Symbol.asyncIterator]();
    async function rpc(body) {
        jvm.stdin.write(body + '\n');
        const line = await lines.next();
        assert.ok(!line.done);
        return line.value;
    }
    try {
        const page = await browser.newPage();
        const assets = await routeAssets(page, candidate, rpc);
        await page.addInitScript(() => {
            window.rpc = (method, payload = '') => {
                const xhr = new XMLHttpRequest();
                xhr.open('POST', '/fixture', false);
                xhr.send(JSON.stringify([method, payload]));
                return xhr.responseText;
            };
            window.writes = 0;
            window.rikkaNative = {
                syncCall(method, payload) {
                    if (method === 'commitMessageRows') window.writes++;
                    const op = { openTavernEvents: 'open', takeTavernEvent: 'take',
                        readMessageRows: 'read', commitMessageRows: 'commit' }[method];
                    return op ? rpc(op, payload) : 'null';
                },
            };
        });
        await page.goto(surface + '/assets/webui/index.html');
        await page.evaluate(libs => {
            window.rows = () => JSON.parse(rpc('read', '{"range":"all"}')).snapshot.rows;
            window.events = [];
            webui.setLibs(JSON.stringify(libs));
            webui.setState(JSON.stringify({ messages: [{ id: rows()[0].swipe_ids[0], role: 'assistant',
                blocks: [{ type: 'card', html: '<p>probe</p>' }] }] }));
        }, Object.fromEntries(Object.entries({ jquery: 'lib/jquery.min.js', toastr: 'lib/toastr.min.js',
            compat: 'webui/compat.js' }).map(([k, name]) => [k, asset(candidate, name).toString('base64')])));
        await page.waitForFunction(() => document.querySelector('iframe')?.contentWindow.Mvu, null, { timeout: 5000 });
        const result = await page.evaluate(async () => {
            const card = document.querySelector('iframe').contentWindow;
            let custom = 0, registered = 0;
            card.addEventListener('rikka:MESSAGE_RECEIVED', () => custom++);
            card.eventOn('message_received', () => registered++);
            const initial = [getChatMessages('all')[0].data, card.Mvu.getMvuData()].map(v => v.stat_data?.计数器);
            // First generation completes before the page is told which plugins to load.
            rpc('turn', 'normal');
            await __rikkaDrain();
            const beforeReady = custom;
            // Synchronous page listener supplied exactly through the plugin entry. No variable writes.
            webui.setPlugins(JSON.stringify([{ id: 'observer', source:
                'eventOn("message_received", (i,t) => events.push([i,t,getChatMessages(i)[0].message.includes("<JSONPatch>")]))' }]));
            // setPlugins starts a fire-and-forget drain. Allow its synchronous observers to finish.
            await new Promise(resolve => setTimeout(resolve, 0));
            const turns = [getChatMessages('all').map(m => m.data.stat_data?.计数器 ?? null)];
            window.late = [];
            webui.setPlugins(JSON.stringify([{ id: 'late', source:
                'eventOn("message_received", (i,t) => late.push([i,t]))' }]));
            for (const type of ['normal', 'regenerate']) {
                if (rpc('turn', type) === 'wake') await __rikkaDrain();
                await __rikkaDrain();
                turns.push(getChatMessages('all').map(m => m.data.stat_data?.计数器 ?? null));
            }
            return { initial, turns, events, beforeReady, late, registered, custom, writes,
                context: typeof SillyTavern.getContext, mvu: typeof window.Mvu, branches: rows().at(-1).variables };
        });
        console.log('page', JSON.stringify(result));
        assert.deepEqual(result.initial, [0, 0]);
        assert.deepEqual(result.events, [[2, 'normal', true], [4, 'normal', true], [4, 'regenerate', true]]);
        assert.equal(result.beforeReady, 0);
        assert.deepEqual(result.late, [[4, 'normal'], [4, 'regenerate']]);
        assert.equal(result.custom, 3);
        assert.equal(result.registered, 0);
        assert.equal(result.context, 'undefined');
        assert.equal(result.mvu, 'undefined');
        assert.equal(assets.some(name => name.endsWith('mvu/bundle.js')), false);
        assert.equal(result.writes, 0);
        assert.deepEqual(result.turns, [[0, null, null], [0, null, null, null, null], [0, null, null, null, null]]);
        assert.deepEqual(result.branches, [{}, {}]);
        const checks = await page.evaluate(async () => {
            // Explicit data probe separate from the automatic update checks.
            const opt = { type: 'message', message_id: 4 };
            const row = rows().at(-1);
            const stamp = row.swipe_ids[row.swipe_id];
            let anonymous;
            try { TavernHelper.replaceVariables({ probe: stamp }, opt); } catch (e) { anonymous = e.message; }
            const fresh = TavernHelper.getVariables(opt);
            fresh.probe = stamp;
            TavernHelper.replaceVariables(fresh, opt);
            const stored = rows().at(-1);
            const frame = document.querySelector('iframe');
            const old = frame.contentWindow.Mvu;
            frame.remove();
            let removed, expired;
            try { old.replaceMvuData({ bad: true }); } catch (e) { removed = e.message; }
            const pending = TavernHelper.updateVariablesWith(async () => ({ bad: true }), opt);
            rpc('releasePage');
            try { await pending; } catch (e) { expired = e.message; }
            return { stamp, anonymous, values: stored.variables, removed, expired };
        });
        console.log('page guards', checks);
        assert.match(checks.anonymous, /Ambiguous/);
        assert.deepEqual(checks.values, [{}, { probe: checks.stamp }]);
        assert.match(checks.removed, /Expired/);
        assert.match(checks.expired, /Stale/);
        await page.close();

        // A separate Host sees the same in-memory session via another token. Read-only bridge.
        const next = await browser.newPage();
        await routeAssets(next, candidate, rpc);
        await next.addInitScript(() => {
            const call = (name, payload = '') => {
                const xhr = new XMLHttpRequest();
                xhr.open('POST', '/fixture', false);
                xhr.send(JSON.stringify([name, payload]));
                return xhr.responseText;
            };
            const chat = call('chat');
            window.RikkaBridge = {
                getActiveConversationId: () => chat,
                getRuntimeGeneration: () => '2',
                getCharacterJson: () => '{"name":"Assistant"}',
                readMessageRows: payload => call('hostRead', payload),
                commitMessageRows: () => false,
                emitEvent(name, value) { if (name === 'boot_complete') window.ready = JSON.parse(value); },
            };
        });
        await next.goto(host + '/st-runtime/index.html');
        await next.waitForFunction(() => window.ready?.mvuReady, null, { timeout: 20000 });
        const cross = await next.evaluate(() => window.__rikkaRunScript('getChatMessages(4, {include_swipes:true})[0].swipes_data'));
        assert.deepEqual(JSON.parse(cross.value), checks.values);
        console.log('Fresh Host read both branches through /js');
        await next.close();
    } finally {
        jvm.stdin.end();
    }
}
(async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    try {
        if (!process.argv.includes('--page-only')) {
            for (const ref of [upstream, formal, candidate]) {
                for (const warm of [false, true]) await hostProbe(browser, ref, warm);
            }
        }
        if (!process.argv.includes('--host-only')) {
            for (const ref of [upstream, formal]) await oldPage(browser, ref);
            await pageProbe(browser);
        }
    } finally {
        await browser.close();
    }
})();
