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
    } finally {
        jvm.stdin.end();
    }
}

(async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    try { await test(browser); } finally { await browser.close(); }
})().catch(e => { console.error(e); process.exitCode = 1; });
