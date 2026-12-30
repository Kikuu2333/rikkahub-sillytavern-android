// Real panel.html, observers and bridge boundary. Chromium has no Compose parent.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const { readFileSync } = require('node:fs');
const { execFileSync } = require('node:child_process');
const [rev, java, ...cmd] = process.argv.slice(2);
const origin = 'https://appassets.androidplatform.net';
const assets = 'app/src/main/assets/st-runtime/';
const density = 3;
const constraint = raw => JSON.parse(execFileSync(java, [...cmd, String(raw), String(density)]));
const box = h => '<div id="box" style="height:' + h + 'px">sample</div>';
const long = '<div id="box" style="font:16px/24px monospace">' +
    'synthetic line<br>'.repeat(139) + '<span id="end">END</span></div>';

async function open(browser, name, html) {
    const page = await browser.newPage({ viewport: { width: 360, height: 80 }, screen: { width: 360, height: 800 },
        isMobile: true, hasTouch: true, deviceScaleFactor: density });
    page.setDefaultTimeout(15000);
    await page.route('**/*', async route => {
        const url = new URL(route.request().url());
        if (url.origin !== origin) return route.abort();
        const file = url.pathname.replace(/^\/st-runtime\//, '').replace(/^\/npm\//, 'vendor/npm/');
        if (file === 'late.svg' || file.endsWith('.woff2')) {
            await new Promise(resolve => setTimeout(resolve, file === 'late.svg' ? 360 : 180));
        }
        if (file === 'late.svg') return route.fulfill({ contentType: 'image/svg+xml',
            body: '<svg xmlns="http://www.w3.org/2000/svg" width="12" height="333"/>' });
        if (file.includes('..') || file.startsWith('/')) return route.abort();
        const contentType = file.endsWith('.html') ? 'text/html' : file.endsWith('.woff2') ? 'font/woff2' : 'text/javascript';
        try {
            const body = rev !== 'worktree' && ['panel.html', 'runtime.js'].includes(file)
                ? execFileSync('git', ['show', rev + ':' + assets + file]) : readFileSync(assets + file);
            return route.fulfill({ body, contentType });
        } catch { return route.abort(); }
    });
    await page.addInitScript(({ name, html }) => {
        window.events = [];
        window.RikkaBridge = { log() {}, getChatJson: () => '[]', getCharacterJson: () => '{}' };
        window.RikkaPanel = {
            getPendingHtml: () => html, getPendingKey: () => name, log() {},
            onPanelError: e => { throw Error(e); },
            panelResize: h => events.push({ ms: Math.round(performance.now()), h }),
        };
        window.metrics = () => {
            const root = document.querySelector('#rikka-panel-root');
            const doc = document.documentElement;
            return { root: root.scrollHeight, scroll: doc.scrollHeight, client: doc.clientHeight,
                width: doc.clientWidth, events: events.slice(), y: scrollY };
        };
    }, { name, html });
    await page.goto(origin + '/st-runtime/panel.html');
    await page.waitForFunction(() => events.some(e => e.h > 0));
    return page;
}

async function check(page, name, raw) {
    await page.waitForFunction(h => events.at(-1)?.h === h, raw);
    const limit = constraint(raw);
    await page.setViewportSize({ width: page.viewportSize().width, height: limit.dp });
    const m = await page.evaluate(() => metrics());
    console.log(name, JSON.stringify({ ...m, ...limit }));
    assert.equal(m.client, limit.dp);
    assert.equal(m.root, raw);
    assert.equal(m.events.at(-1).h, raw);
    assert.equal(m.events.filter(e => e.h === raw).length, 1);
    return m;
}

// Positive and negative controls distinguish DOM clipping, viewport clipping and touch delivery.
async function swipe(page, blocked) {
    const cdp = await page.context().newCDPSession(page);
    await page.evaluate(block => {
        scrollTo(0, 0);
        if (block) document.addEventListener('touchmove', e => e.preventDefault(), { passive: false });
    }, blocked);
    for (let i = 0; i <= 9; i++) {
        await cdp.send('Input.dispatchTouchEvent', { type: i === 0 ? 'touchStart' : i === 9 ? 'touchEnd' : 'touchMove',
            touchPoints: i === 9 ? [] : [{ x: 160, y: 660 - i * 49 }] });
        await page.waitForTimeout(32);
    }
    await cdp.detach();
    const y = await page.evaluate(() => scrollY);
    console.log('touch', { blocked, y });
    assert.equal(y > 0, !blocked);
}

async function run(browser) {
    const short = await open(browser, 'short', box(96));
    await check(short, 'short', 96);
    for (const h of [620, 1450, 1800, 5100]) {
        const page = await open(browser, 'fixed-' + h, box(h));
        const m = await check(page, 'fixed-' + h, h);
        assert.equal(m.scroll > m.client, h > 1365);
        await page.close();
    }
    const page = await open(browser, 'single', long);
    const m = await check(page, 'single', 3360);
    assert.ok(m.scroll > m.client);
    await swipe(page, false);
    assert.equal(await page.evaluate(() => {
        scrollTo(0, document.documentElement.scrollHeight);
        return document.querySelector('#end').getBoundingClientRect().bottom <= innerHeight;
    }), true);
    await swipe(page, true);
    await page.close();
    const clipped = await open(browser, 'clipped', '<div style="height:100px;overflow:hidden">' + long + '</div>');
    assert.ok(await clipped.evaluate(() => metrics().root === 100 && document.querySelector('#end').offsetTop > 100));
    console.log('DOM clip', await clipped.evaluate(() => metrics()));
    await clipped.close();
    for (const h of [2000, 72]) {
        await short.locator('#box').evaluate((el, n) => { el.style.height = n + 'px'; }, h);
        await check(short, 'dynamic', h);
    }
    const wrap = await open(browser, 'wrap', '<div style="font:16px/20px monospace">' + 'abc '.repeat(80) + '</div>');
    const old = await wrap.evaluate(() => metrics().root);
    await wrap.setViewportSize({ width: 210, height: 80 });
    await wrap.waitForFunction(n => events.at(-1).h > n, old);
    console.log('width', await wrap.evaluate(() => metrics()));
    assert.equal(await short.evaluate(() => events.at(-1).h), 72);
    await wrap.close();
    const late = await open(browser, 'late', '<style>@font-face{font-family:fixture;src:url(./vendor/katex/fonts/KaTeX_Main-Regular.woff2)}</style>' +
        '<div style="font:18px/24px fixture">font</div><img style="display:block" src="./late.svg">');
    await late.waitForFunction(() => Array.from(document.fonts).some(f => f.status === 'loaded'));
    const loaded = await check(late, 'late', 357);
    assert.ok(loaded.events.some(e => e.h === 24));
    await late.close();
    const overlay = await open(browser, 'overlay', '<div style="min-height:100vh">vh</div>' +
        '<div style="position:fixed;top:0;height:150px">fixed</div><div style="position:absolute;top:40px">abs</div>');
    await check(overlay, 'vh', 800);
    const interactive = await open(browser, 'dialog', box(88) +
        '<button onclick="document.querySelector(\'dialog\').showModal()">open</button>' +
        '<dialog style="height:200px"><input><button onclick="this.parentNode.close()">close</button></dialog>');
    await interactive.getByText('open').tap();
    await interactive.locator('input').fill('ok');
    assert.equal(await interactive.locator('input').inputValue(), 'ok');
    await interactive.waitForFunction(() => events.at(-1).h >= 560);
    await interactive.getByText('close').tap();
    await interactive.waitForFunction(() => events.at(-1).h < 560);
    console.log('dialog', await interactive.evaluate(() => metrics()));
    assert.equal(await overlay.evaluate(() => events.filter(e => e.h > 0).length), 1);
}

(async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    try { await run(browser); } finally { await browser.close(); }
})().catch(e => { console.error(e); process.exitCode = 1; });
