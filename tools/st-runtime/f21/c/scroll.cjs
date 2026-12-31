// Run from repository root. Real Blink touch and DOM signals, no Android parent.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

(async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    try {
        const page = await browser.newPage({
            viewport: { width: 390, height: 780 }, hasTouch: true, isMobile: true, deviceScaleFactor: 3,
        });
        await page.setContent(fs.readFileSync(path.join(__dirname, 'acceptance.html'), 'utf8'));
        await page.evaluate(() => {
            window.reports = [];
            // Project V2 onto the original five assertions. Do not deduplicate here.
            window.RikkaPanelScroll = { rangeV2(id, seq, start, chain, barrier, selecting, owner, room) {
                if (seq === 1 && owner) throw Error('owned baseline');
                const available = selecting ? 3 : !start || owner === -1 ? 0 : owner ? room : chain;
                reports.push([id, !!(available & 1), !!(available & 2), owner === 1, barrier || !start]);
            }};
        });
        await page.addScriptTag({ path: 'app/src/main/assets/st-runtime/panel-scroll.js' });
        const session = await page.context().newCDPSession(page);
        const touch = (type, y) => session.send('Input.dispatchTouchEvent', {
            type: 'touch' + type, touchPoints: y ? [{x: 90, y}] : [],
        });
        const start = (id, y) => page.evaluate(([id, y]) =>
            window.__rikkaScroll.begin(id, 90 / innerWidth, y / innerWidth), [id, y]);
        const last = () => page.evaluate(() => reports.at(-1));
        const well = page.locator('.well');
        const offset = () => well.evaluate(node => node.scrollTop);
        const root = () => page.evaluate(() => window.scrollY);
        const mode = name => page.getByRole('button', { name, exact: true }).click();

        await start(1, 90);
        assert.deepEqual(await last(), [1, false, false, false, false]);
        await mode('点击 0');
        assert.equal(await page.locator('.tap').textContent(), '点击 1');
        await page.locator('input').fill('验收');
        assert.equal(await page.locator('input').inputValue(), '验收');
        await mode('弹窗');
        assert.ok(await page.locator('dialog').isVisible());
        await mode('关闭');
        const selectable = page.locator('#f21c > p');
        await start(10, (await selectable.boundingBox()).y + 10);
        await selectable.selectText();
        await page.waitForFunction(() => reports.at(-1)[1] && reports.at(-1)[2]);
        assert.match(await page.evaluate(() => getSelection().toString()), /复制/);

        await mode('独立内滚');
        await start(2, 215);
        assert.deepEqual(await last(), [2, false, true, false, false]);
        await touch('Start', 215);
        for (let y = 195; y > 55; y -= 20) await touch('Move', y);
        await touch('Cancel');
        await page.waitForFunction(() => reports.at(-1)[3]);
        assert.ok(await offset() > 0);
        assert.equal(await root(), 0);
        assert.deepEqual(await last(), [2, true, true, true, false]);
        // Only boundary/target changes should cross the bridge.
        assert.equal(await page.evaluate(() => reports.filter(r => r[0] === 2).length), 2);

        await well.evaluate(node => { node.style.overflowY = 'hidden'; });
        await page.waitForFunction(() => !reports.at(-1)[3]);
        assert.deepEqual(await last(), [2, false, false, false, false]);
        await mode('混合');
        await well.evaluate(node => { node.scrollTop = node.scrollHeight - node.clientHeight - 45; });
        await start(3, 235);
        await page.evaluate(() => window.__rikkaScroll.end(2));
        await touch('Start', 235);
        for (let y = 215; y > 15; y -= 20) await touch('Move', y);
        await page.waitForFunction(() => reports.at(-1)[3] && !reports.at(-1)[2]);
        const edge = await offset();
        assert.deepEqual(await last(), [3, true, false, true, false]);
        assert.equal(await root(), 0);
        for (let y = 45; y < 180; y += 20) await touch('Move', y);
        await page.waitForFunction(() => reports.at(-1)[2]);
        assert.ok(await offset() < edge);
        await touch('Cancel');
        await well.evaluate(node => node.remove());
        await page.waitForFunction(() => !reports.at(-1)[3]);
        assert.deepEqual(await last(), [3, false, false, false, false]);

        await mode('长正文');
        await start(4, 510);
        await touch('Start', 510);
        for (let y = 490; y > 250; y -= 20) await touch('Move', y);
        await touch('End');
        assert.ok(await root() > 0);
        await page.evaluate(() => window.__rikkaScroll.end(4));
        console.log(browser.version(), 'PASS', await page.evaluate(() => reports));
    } finally {
        await browser.close();
    }
})().catch(e => { console.error(e); process.exitCode = 1; });
