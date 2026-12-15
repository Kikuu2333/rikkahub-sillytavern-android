// Optional external runner. Requires an existing Chromium + Playwright installation.
// MVU_TEST_CP must include the JVM fixture, production classes and Kotlin runtime.
const { chromium } = require('playwright');
const { spawn } = require('node:child_process');
const { createInterface } = require('node:readline');
const fs = require('node:fs');
const assert = require('node:assert/strict');
const path = require('node:path');
const root = path.resolve('app/src/main/assets/st-runtime');
const origin = 'https://appassets.androidplatform.net';
const before = process.argv.includes('--before');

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
        if (url.pathname === '/version') return route.fulfill({ json: { pkgVersion: '1.19.0' } });
        const asset = decodeURIComponent(url.pathname).replace(/^\/st-runtime\//, '/').replace(/^\/npm\//, '/vendor/npm/');
        const file = path.resolve(root, '.' + asset);
        if (!file.startsWith(root + '/') || !fs.existsSync(file)) return route.abort();
        return route.fulfill({ path: file, contentType: file.endsWith('+esm') ? 'application/javascript' : undefined });
    });
    await page.addInitScript(before => {
        window.rpc = (method, payload = '') => {
            const req = new XMLHttpRequest();
            req.open('POST', '/fixture', false);
            req.send(JSON.stringify([method, payload]));
            return req.responseText;
        };
        const chat = rpc('chat');
        window.RikkaBridge = {
            getActiveConversationId: () => chat,
            getRuntimeGeneration: () => '1',
            getCharacterJson: () => JSON.stringify({ name: 'Assistant' }),
            emitEvent(name, value) {
                if (name === 'boot_complete') window.boot = JSON.parse(value);
            },
            readMessageRows: request => rpc('read', request),
            commitMessageRows: request => rpc('commit', request) === 'true',
        };
        if (!before) {
            RikkaBridge.openTavernEvents = () => rpc('open');
            RikkaBridge.takeTavernEvent = key => rpc('take', key);
        }
    }, before);
    await page.goto(origin + '/st-runtime/index.html');
    await page.waitForFunction(() => window.boot, null, { timeout: 15000 });
    assert.ok(await page.evaluate(() => boot.mvuReady));
    const result = await page.evaluate(async before => {
        const bus = SillyTavern.getContext().eventSource;
        const listeners = bus.events.message_received.length;
        const events = [], reads = [];
        for (const name of ['message_sent', 'generation_started', 'message_received', 'generation_ended',
            'mag_command_parsed', 'mag_variable_update_ended']) {
            bus.on(name, (...args) => {
                events.push(name);
                if (name === 'message_received') reads.push([args, getChatMessages(args[0])[0].message]);
            });
        }
        const rows = () => JSON.parse(rpc('read', '{"range":"all"}')).snapshot.rows;
        const counts = () => rows().map(row => row.variables.map(v => v?.stat_data?.count ?? null));
        const rounds = [];
        for (const type of before ? ['normal'] : ['normal', 'normal', 'regenerate']) {
            const signal = rpc('turn', type);
            // Same wakeup as Android. No event name, argument or variable is supplied by this driver.
            if (before) await new Promise(resolve => setTimeout(resolve, 3300));
            else if (signal === 'wake') await window.__rikkaDrain();
            rounds.push(counts());
        }
        return { listeners, events, reads, rounds };
    }, before);
    console.log(JSON.stringify(result));
    assert.ok(result.listeners > 1);
    if (before) {
        assert.deepEqual(result.events, []);
        assert.deepEqual(result.rounds, [[[0], [null], [null]]]);
        return;
    }
    assert.deepEqual(result.reads.map(([args]) => args), [[2, 'normal'], [4, 'normal'], [4, 'regenerate']]);
    assert.ok(result.reads.every(([, text]) => text.includes('<JSONPatch>')));
    assert.deepEqual(result.rounds, [
        [[0], [0], [1]],
        [[0], [0], [1], [1], [2]],
        [[0], [0], [1], [1], [2, 6]],
    ]);
    for (const name of ['mag_command_parsed', 'mag_variable_update_ended']) {
        assert.equal(result.events.filter(event => event === name).length, 5);
    }
    // A real asynchronous listener switches away between parsing and persistence.
    const race = await page.evaluate(async () => {
        const bus = SillyTavern.getContext().eventSource;
        let switched = false;
        bus.on('mag_before_message_update', async () => {
            await Promise.resolve();
            rpc('switch');
            switched = true;
        });
        if (rpc('turn', 'regenerate') === 'wake') await window.__rikkaDrain();
        const node = JSON.parse(rpc('read', '{"range":"all"}')).snapshot.rows.at(-1);
        return { switched, selected: node.swipe_id, values: node.variables.map(v => v?.stat_data?.count ?? null) };
    });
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
}

(async () => {
    assert.ok(process.env.MVU_TEST_CP, 'Set MVU_TEST_CP to the compiled JVM test classpath');
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    const jvm = spawn('java', ['-cp', process.env.MVU_TEST_CP, 'me.rerere.rikkahub.data.st.runtime.TavernBrowserFixture'],
        { stdio: ['pipe', 'pipe', 'inherit'] });
    try {
        await run(await browser.newPage(), jvm);
    } finally {
        jvm.stdin.end();
        await browser.close();
    }
})();
