// Real Chromium touch, DOM and bridge arguments. The Android consumer is tested separately.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');

(async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    try {
        const page = await browser.newPage({
            viewport: { width: 390, height: 780 }, isMobile: true, hasTouch: true, deviceScaleFactor: 3,
        });
        const session = await page.context().newCDPSession(page);
        const touch = (type, y) => session.send('Input.dispatchTouchEvent', {
            type: 'touch' + type, touchPoints: y ? [{ x: 90, y }] : [],
        });
        const frames = () => page.evaluate(() => new Promise(resolve =>
            requestAnimationFrame(() => requestAnimationFrame(() => resolve()))));
        let token = 0;
        const begin = async (x = 90, y = 230) => {
            await page.evaluate(([id, x, y]) =>
                window.__rikkaScroll.begin(id, x / innerWidth, y / innerWidth), [++token, x, y]);
        };
        const state = async (up, down, locked, blocksRoot) =>
            assert.deepEqual(await page.evaluate(() => reports.at(-1)), [token, up, down, locked, blocksRoot]);
        const offsets = () => page.evaluate(() => [innerBox.scrollTop, middle.scrollTop, outer.scrollTop, scrollY]);
        const load = async html => {
            await page.goto('about:blank');
            await page.setContent('<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1">' +
                '<style>body{margin:0} div{overflow-y:auto}</style>' + html);
            await page.evaluate(() => {
                window.reports = [];
                // Project V2 onto the original five assertions. Do not deduplicate here.
                window.RikkaPanelScroll = { rangeV2(id, seq, start, chain, barrier, selecting, owner, room) {
                    if (seq === 1 && owner) throw Error('owned baseline');
                    const available = selecting ? 3 : !start || owner === -1 ? 0 : owner ? room : chain;
                    reports.push([id, !!(available & 1), !!(available & 2), owner === 1, barrier || !start]);
                }};
                window.observations = { reads: 0, observe: 0, disconnect: 0 };
                const style = window.getComputedStyle;
                window.getComputedStyle = (...args) => { observations.reads++; return style(...args); };
                const Native = ResizeObserver;
                window.ResizeObserver = class extends Native {
                    observe(node) { observations.observe++; super.observe(node); }
                    disconnect() { observations.disconnect++; super.disconnect(); }
                };
            });
            await page.addScriptTag({ path: 'app/src/main/assets/st-runtime/panel-scroll.js' });
        };
        const fixture = (inner = '', mid = '', target = '') =>
            '<div id="outer" style="height:360px"><div id="middle" style="height:300px;' + mid + '">' +
            '<div id="innerBox" style="height:260px;' + inner + '">' +
            '<section style="height:340px;' + target + '">touch</section></div></div>' +
            '<section style="height:800px"></section></div><section style="height:1200px"></section>';
        const swipe = async () => {
            await touch('Start', 230);
            for (let y = 210; y >= 30; y -= 20) await touch('Move', y);
            await frames();
            await touch('Cancel');
        };

        // Both boxes have room. Blink latches to the inner box. A burst crossing
        // its boundary must report the edge while the finger is still moving.
        await load(fixture());
        await page.evaluate(() => {
            // At the event target the capturing document listener should already
            // have reported the edge, without waiting for another frame.
            innerBox.addEventListener('scroll', () => {
                if (innerBox.scrollTop === 80) window.edgeReport = reports.at(-1);
            });
        });
        await begin();
        await state(false, true, false, false);
        await touch('Start', 230);
        for (let y = 220; y >= 90; y -= 10) await touch('Move', y);
        await page.waitForFunction(() => reports.at(-1)[3] && !reports.at(-1)[2]);
        await state(true, false, true, false); // host can now take positive dy
        assert.deepEqual(await page.evaluate(() => window.edgeReport), [token, true, false, true, false]);
        for (let y = 80; y >= 20; y -= 10) await touch('Move', y);
        assert.deepEqual(await offsets(), [80, 0, 0, 0]);
        await touch('Cancel');
        // Shrinking content clamps the offset and queues a real scroll event. Start
        // a new sequence in the same task, before Blink delivers the old notification.
        await page.evaluate(id => {
            window.__rikkaScroll.end(id - 1);
            window.clamped = false;
            innerBox.addEventListener('scroll', () => { window.clamped = true; }, { once: true });
            innerBox.firstElementChild.style.height = '300px';
            window.__rikkaScroll.begin(id, 90 / innerWidth, 230 / innerWidth);
        }, ++token);
        await page.waitForFunction(() => window.clamped);
        assert.deepEqual(await offsets(), [40, 0, 0, 0]);
        await state(true, true, false, false); // new DOWN may reach outer, no host handoff
        await swipe();
        assert.ok((await offsets())[2] > 0);
        console.log('PASS rapid edge, continued moves, fresh DOWN chains to outer');

        for (const behavior of ['contain', 'none']) {
            await load(fixture('overscroll-behavior:' + behavior));
            await begin();
            await state(false, true, false, true); // inner may still pan
            await swipe();
            assert.deepEqual(await offsets(), [80, 0, 0, 0]);
            await begin();
            await state(true, false, false, true); // only host may consume positive dy
            await swipe();
            assert.deepEqual(await offsets(), [80, 0, 0, 0]);
            console.log('PASS inner', behavior);
        }

        await load(fixture('', '', 'touch-action:none'));
        await begin();
        await state(false, false, false, true); // no browser pan, vertical drag offered to host
        await touch('Start', 230);
        await page.evaluate(() => { innerBox.firstElementChild.style.touchAction = 'auto'; });
        for (let y = 210; y >= 30; y -= 20) await touch('Move', y);
        await frames();
        await state(false, false, false, true);
        await touch('Cancel');
        assert.deepEqual(await offsets(), [0, 0, 0, 0]);
        await begin();
        await state(false, true, false, false);
        console.log('PASS touch-action:none, re-evaluated only on next DOWN');

        await load(fixture('', 'overscroll-behavior-y:contain'));
        await begin();
        await swipe();
        await begin();
        await state(true, false, false, true); // intermediate scroller cuts off outer and root
        await swipe();
        assert.deepEqual(await offsets(), [80, 0, 0, 0]);
        console.log('PASS intermediate barrier');

        await load('<p style="margin:0;font:20px/32px sans-serif">select these words</p>' +
            '<section style="height:240px">ordinary body</section>');
        await page.locator('p').selectText();
        const [x, y] = await page.evaluate(() => {
            const rect = getSelection().getRangeAt(0).getBoundingClientRect();
            return [rect.right, rect.bottom + 10];
        });
        await begin(x, y);
        await state(true, true, false, false); // approximate endpoint, not a native handle test
        await begin(90, 12);
        await frames();
        await state(false, false, false, false); // same selected line, away from handle
        await begin();
        await state(false, false, false, false); // short panel, host eligible
        await page.evaluate(() => document.querySelector('section').style.height = '2000px');
        await begin();
        await swipe();
        assert.ok(await page.evaluate(() => scrollY > 0));
        console.log('PASS existing selection, endpoint, ordinary short and long page drags');

        await load('<div id="box" style="height:260px;font:16px/20px monospace;white-space:pre-wrap">' +
            '<section style="height:240px">hit</section><span id="tail">x</span></div>');
        await begin();
        await frames();
        await state(false, false, false, false);
        const before = await page.evaluate(() => ({ ...observations }));
        await page.evaluate(() => {
            for (let i = 1; i <= 500; i++) tail.firstChild.data = 'line\n'.repeat(i);
        });
        await frames();
        await state(false, true, false, false);
        assert.ok(await page.evaluate(() => box.clientHeight === 260 && box.scrollHeight > 9000));
        await page.evaluate(() => { tail.firstChild.data = 'x'; });
        await frames();
        await state(false, false, false, false);
        assert.equal(await page.evaluate(() => box.scrollHeight), 260);
        await page.evaluate(async () => {
            for (let i = 0; i < 5; i++) {
                for (let j = 0; j < 100; j++) {
                    const n = document.createElement('span');
                    tail.append(n);
                    n.remove();
                    tail.style.opacity = String(j / 100);
                }
                await new Promise(resolve => requestAnimationFrame(resolve));
            }
        });
        await frames();
        const after = await page.evaluate(() => ({ ...observations, count: reports.length }));
        assert.equal(after.count, 3);
        assert.equal(after.observe, before.observe);
        assert.equal(after.disconnect, 0);
        assert.ok(after.reads - before.reads <= 10 * before.observe);
        console.log('PASS distant text growth/shrink and mutation batches', before, after);
        await page.evaluate(() => {
            box.outerHTML = '<div id="replacement" style="height:260px"><section style="height:600px"></section></div>';
        });
        await frames();
        await state(false, true, false, false);
        await page.evaluate(() => replacement.remove());
        await frames();
        await state(false, false, false, false);
        await page.evaluate(id => {
            document.body.append('pending');
            queueMicrotask(() => window.__rikkaScroll.end(id));
        }, token);
        await frames();
        assert.equal(await page.evaluate(() => reports.length), 5);
        console.log('PASS target replacement, removal and queued cleanup', browser.version());
    } finally {
        await browser.close();
    }
})().catch(e => { console.error(e); process.exitCode = 1; });
