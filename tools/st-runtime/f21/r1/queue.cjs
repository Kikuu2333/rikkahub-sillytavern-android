// Replay the exact evaluateJavascript strings in a real panel. A synchronous dialog
// proxies the WebView's blocking get* calls to the live Kotlin PanelBridge.
const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { createInterface } = require('node:readline');
const { chromium } = require('playwright');
const { open } = require('../panel.cjs');
const [rev, cp] = process.argv.slice(2);
const before = rev !== 'worktree';
const A = '<div id="A" style="height:120px">A</div>';
const B = '<div id="B" style="height:240px">B</div>';
const C = '<div id="C" style="height:630px">C</div>';

async function test(browser) {
    const jvm = spawn('java', ['-cp', cp, 'me.rerere.rikkahub.ui.components.richtext.QueueKt'],
        { stdio: ['pipe', 'pipe', 'inherit'] });
    const replies = createInterface({ input: jvm.stdout })[Symbol.asyncIterator]();
    const call = async (...args) => {
        jvm.stdin.write(JSON.stringify(args) + '\n');
        const response = await replies.next();
        assert.ok(!response.done, 'JVM exited');
        return JSON.parse(response.value);
    };
    const submit = (owner, html, elapsed = 50) => call('submit', owner, html, elapsed);
    let page;
    async function boot() {
        if (page) await page.close();
        const pending = (await call('getPendingHtml')).value;
        page = await open(browser, 'node#item', pending);
        page.on('dialog', async dialog => {
            const reply = await call(...JSON.parse(dialog.message()));
            await dialog.accept(JSON.stringify(reply.value));
        });
        await page.evaluate(() => {
            const read = (...args) => JSON.parse(prompt(JSON.stringify(args)));
            RikkaPanel.getPendingHtml = () => read('getPendingHtml');
            RikkaPanel.getMountHtml = id => read('getMountHtml', id);
            window.outbox = [];
            RikkaPanel.panelResizeFor = (gen, h) => outbox.push([gen, h]);
        });
        return call('ready');
    }
    async function run(batch) {
        const result = await page.evaluate(async scripts => {
            for (const js of scripts) window.eval(js);
            await new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(resolve)));
            const root = document.querySelector('#rikka-panel-root');
            return { id: root.firstElementChild.id, reports: outbox.splice(0), runs: window.runs || 0 };
        }, batch.js);
        for (const report of result.reports) await call('panelResizeFor', ...report);
        console.log('issued', batch.generation, JSON.stringify(result));
        return result;
    }
    async function drain() {
        const writes = (await call('drain')).heights;
        console.log('accepted', writes.join(' '));
        return writes;
    }
    try {
        await submit('A1', A);
        await run(await boot());
        assert.deepEqual(await drain(), ['A1=120']);
        const delayedB = await submit('B2', B);
        assert.equal(delayedB.native, B);
        assert.ok((await submit('C3', C, 8)).scheduled);
        const stale = await run(delayedB);
        assert.equal(stale.id, before ? 'C' : 'A');
        assert.ok((await submit('B4', B, 8)).scheduled);
        const latest = await run(await call('timer'));
        assert.equal(latest.id, before ? 'C' : 'B');
        assert.deepEqual(await drain(), ['A1=120', before ? 'B4=630' : 'B4=240']);
        if (before) return;
        assert.deepEqual(stale.reports, []);
        assert.ok(!delayedB.js.join('').includes(B));

        // A -> B -> A. Execute B after the newer A has committed.
        await run(await submit('A5', A));
        const old = await submit('B6', B);
        assert.ok((await submit('A7', A, 1)).scheduled);
        assert.equal((await run(await call('timer'))).id, 'A');
        assert.deepEqual(await run(old), { id: 'A', reports: [], runs: 0 });
        // A5 was already queued on the Kotlin handler, but belongs to a previous owner.
        assert.deepEqual(await drain(), ['A1=120', 'B4=240', 'A7=120']);

        // Same height, different source. A pending refresh must not rebind that DOM.
        const refresh = await submit('A8', A);
        const D = A.replaceAll('A', 'D');
        assert.deepEqual(await run(await submit('D9', D)), { id: 'D', reports: [['9',120]], runs: 0 });
        assert.deepEqual(await run(refresh), { id: 'D', reports: [], runs: 0 });
        assert.equal((await drain()).at(-1), 'D9=120');

        // Enter and leave script content through loadUrl. In each new document
        // runtime reads pending before the explicit native mount is delivered.
        const scripted = B + '<script>window.runs=(window.runs||0)+1</script>';
        assert.equal((await submit('S10', scripted)).reloads, 1);
        const first = await boot();
        assert.equal(await page.evaluate(() => window.runs), 1);
        assert.deepEqual(await run(first), { id: 'B', reports: [['10',240]], runs: 1 });
        await page.evaluate(() => { window.saved = document.querySelector('#B'); });
        await call('park');
        assert.equal((await drain()).at(-1), 'D9=120');
        assert.deepEqual(await run(await submit('S11', scripted)),
            { id: 'B', reports: [['11',240]], runs: 1 });
        assert.ok(await page.evaluate(() => saved === document.querySelector('#B')));
        assert.equal((await drain()).at(-1), 'S11=240');
        const staleScript = await submit('S12', scripted);
        assert.equal((await submit('C13', C)).reloads, 2);
        const ready = await boot();
        assert.deepEqual(await run(staleScript), { id: 'C', reports: [], runs: 0 });
        assert.deepEqual(await run(ready), { id: 'C', reports: [['13',630]], runs: 0 });
        assert.equal((await drain()).at(-1), 'C13=630');
        const disposed = await submit('A14', A);
        await call('dispose');
        assert.deepEqual(await run(disposed), { id: 'C', reports: [], runs: 0 });
        assert.equal((await drain()).at(-1), 'C13=630');
    } finally {
        jvm.stdin.end();
    }
}

(async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    try { await test(browser); } finally { await browser.close(); }
})().catch(e => { console.error(e); process.exitCode = 1; });
