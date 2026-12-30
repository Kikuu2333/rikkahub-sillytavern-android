// Optional offline diagnosis. Run from repo root with Playwright and Chromium.
// Reads the unmodified Android assets from the specified Git commits.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const { execFileSync } = require('node:child_process');
const origin = 'https://appassets.androidplatform.net';
const versions = ['dc7d2ea2c', '243d5c708', '9310d86d8'];
const cache = new Map();
const svg = '<svg xmlns="http://www.w3.org/2000/svg" width="20" height="20"><rect width="20" height="20" fill="red"/></svg>';

async function fixture(browser, rev, config) {
    const page = await browser.newPage({
        viewport: { width: 360, height: config.inline ? 80 : (config.dialogDp ?? 800) },
        screen: { width: 360, height: config.screenDp ?? 800 }, deviceScaleFactor: config.dpr ?? 3, isMobile: true,
    });
    page.setDefaultTimeout(10000);
    page.on('pageerror', e => console.warn(rev, e.message));
    await page.route('**/*', async route => {
        const url = new URL(route.request().url());
        if (url.host === 'delay.invalid') {
            await new Promise(resolve => setTimeout(resolve, 3300));
            return route.fulfill({ body: svg, contentType: 'image/svg+xml' });
        }
        if (url.origin !== origin) return route.abort();
        if (url.pathname === '/version') return route.fulfill({ json: { pkgVersion: '1.19.0' } });
        const asset = url.pathname.replace(/^\/st-runtime\//, '/').replace(/^\/npm\//, '/vendor/npm/');
        const key = rev + ':app/src/main/assets/st-runtime' + asset;
        if (!cache.has(key)) {
            try { cache.set(key, execFileSync('git', ['show', key], { stdio: ['ignore', 'pipe', 'ignore'] })); }
            catch { return route.abort(); }
        }
        const type = /\.js$|\+esm$/.test(asset) ? 'text/javascript' : asset.endsWith('.html') ? 'text/html'
            : asset.endsWith('.woff2') ? 'font/woff2' : 'application/octet-stream';
        return route.fulfill({ body: cache.get(key), contentType: type });
    });
    if (config.resize) {
        // Respond to positive heights in order. AndroidView, clipping and GPU are outside this model.
        let updates = Promise.resolve();
        await page.exposeFunction('resizePanel', h => {
            updates = updates.then(() => page.setViewportSize({ width: 360, height: Math.max(48, Math.min(config.cap ?? 1365, h)) }));
            return updates;
        });
    }
    await page.addInitScript(cfg => {
        if (window !== window.top) return;
        const d = window.diag = { gen: 1, chat: 'A', sid: 'x', sizes: [], settled: [], rendered: 0,
            tags: [], scripts: 0, clicks: 0, buttons: [], ready: !cfg.late };
        if (cfg.hold) window.requestAnimationFrame = () => 0; // fault injection only
        const row = () => ({ id: 'n', message_id: 0, mes: 'test', swipe_id: 0, swipes: ['test'],
            swipe_ids: ['m'], variables: [d.ready ? { stat_data: { count: 5 } } : {}] });
        window.RikkaBridge = {
            getActiveConversationId: () => d.chat,
            getRuntimeGeneration: () => cfg.host ? String(d.gen) : '',
            // A mounted panel has a live document key, distinct from the host generation.
            panelVariableKey: () => cfg.host ? "" : cfg.key,
            variableRequest: (key, type, edit) => key === cfg.key && !edit
                ? JSON.stringify({ version: String(d.gen), values: {} }) : "",
            getCharacterJson: () => '{"name":"Assistant"}',
            getChatJson: () => JSON.stringify([row()]),
            getMessageVariablesJson: () => JSON.stringify([row().variables]),
            readMessageRows: req => {
                const { self } = JSON.parse(req);
                return JSON.stringify({ token: String(d.gen), snapshot: { chat: d.chat, offset: 0,
                    count: 1, last: 'n', rows: self && self !== 'n#m' ? [] : [row()] } });
            },
            emitEvent(name) {
                if (name === 'panel_rendered') d.rendered++;
                if (name === 'boot_complete') d.boot = true;
            },
            log(level, msg) {
                const prefix = '[TH-script] diag ';
                if (msg.startsWith(prefix)) d.tags.push(JSON.parse(msg.slice(prefix.length)).tag);
            },
            onScriptButtons: json => { d.buttons = JSON.parse(json); },
            getTavernScriptsJson: () => JSON.stringify({ tavern_helper: { scripts: [{
                type: 'script', name: 'demo', enabled: true, id: d.sid,
                content: 'parent.diag.scripts++; eventOn("p2a",()=>parent.diag.clicks++); appendInexistentScriptButtons([{name:"demo"}]);',
            }] } }),
        };
        if (cfg.host) { window.Mvu = {}; return; }
        window.RikkaPanel = {
            getPendingKey: () => cfg.key,
            getPendingHtml: () => cfg.html,
            getMountHtml: () => cfg.html,
            panelResize(h) {
                d.sizes.push(h);
                if (cfg.resize && h > 0) window.resizePanel(h);
            },
            onPanelResourcesSettled(timeout) {
                d.settled.push(timeout);
                d.ms = Math.round(performance.now() - d.start);
            },
            onPanelError: msg => { d.error = msg; },
            log() {},
            onPanelRuntimeReady() {
                // Emulate the posted native callback after JS has acquired pending HTML.
                d.start = performance.now();
                requestAnimationFrame(() => requestAnimationFrame(() => {
                    d.twoFrames = Math.round(performance.now() - d.start);
                }));
                setTimeout(() => {
                    if (cfg.steps) {
                        cfg.steps[0].forEach(js => window.eval(js));
                        d.submitted = true;
                        return;
                    }
                    if (cfg.inline) {
                        window.__rikkaViewportHeightPx = cfg.px;
                        document.documentElement.style.setProperty('--rikka-panel-vh', cfg.px + 'px');
                    }
                    window.__rikkaPanelMount(cfg.html);
                    d.submitted = true;
                }, 0);
            },
        };
    }, config);
    await page.goto(origin + '/st-runtime/' + (config.host ? 'index' : 'panel') + '.html');
    return page;
}

const simple = '<div id="test">static</div>';
const dynamic = `<style>@font-face{font-family:localtest;src:url(./vendor/katex/fonts/KaTeX_Main-Regular.woff2)}
#test{font:18px localtest;height:120px;background:#10a050}</style>
<div id="test"><span></span><img src="data:image/svg+xml;base64,${Buffer.from(svg).toString('base64')}"></div>
<script>window.runs=(window.runs||0)+1;
document.querySelector('#test span').textContent=Mvu.getMvuData({type:'message'}).stat_data?.count??'wait';
setTimeout(()=>document.querySelector('#test').style.height='320px',100);</script>`;
const cases = {
    static: simple,
    large: dynamic + '<!--' + 'abc '.repeat(102049).slice(0, 408196 - dynamic.length - 7) + '-->',
    vh: '<div id="test" style="min-height:100vh;display:grid;place-items:center"><span>marker</span></div>',
    late: dynamic,
    fail: simple + '<div style="height:180px"></div><img src="https://failure.invalid/test.png">',
    delay: simple + '<div style="height:180px"></div><img src="https://delay.invalid/test.svg">',
    hold: simple,
};

assert.equal(cases.large.length, 408196);

async function panel(browser, rev, name, inline, px = 2400, resize = inline, dpr = 3) {
    const html = cases[name];
    const key = (rev === versions[0] ? 'n' : 'n#m') + (inline ? '' : '#fullscreen');
    const page = await fixture(browser, rev, { html, key, inline, px, resize, dpr, late: name === 'late', hold: name === 'hold' });
    await page.waitForFunction(() => window.diag.submitted, null, { polling: 50 });
    if (name === 'late') {
        await page.waitForFunction(() => document.querySelector('#test span').textContent === 'wait');
        await page.evaluate(() => { diag.ready = true; });
        await page.waitForFunction(() => window.runs === 2);
    }
    if (name === 'late' || name === 'large') {
        await page.waitForFunction(() => document.querySelector('#test').offsetHeight === 320);
    }
    if (name === 'hold') await page.waitForTimeout(3000);
    else await page.waitForFunction(() => diag.settled.length > 0);
    if (name === 'delay') await page.waitForFunction(() => document.images[0].naturalWidth > 0);
    const result = await page.evaluate(() => {
        const el = document.getElementById('test');
        return { heights: diag.sizes, viewport: innerHeight, twoFrames: diag.twoFrames, ms: diag.ms,
            settled: diag.settled, renderedAttempts: diag.rendered,
            text: el.textContent, runs: window.runs, height: el.offsetHeight, image: document.images[0]?.naturalWidth,
            font: document.fonts.size ? document.fonts.check('18px localtest') : undefined,
            markerY: el.querySelector('span')?.getBoundingClientRect().top, error: diag.error };
    });
    console.log(rev, name, inline ? (resize ? 'inline-' + px : 'fixed80') : 'dialog', JSON.stringify(result));
    assert.equal(result.error, undefined);
    assert.ok(result.height > 0);
    if (name === 'hold') assert.equal(result.settled.length, 0);
    else if (name === 'delay') assert.equal(result.settled.at(-1), true);
    if (name === 'large' || name === 'late') {
        assert.equal(result.runs, name === 'late' ? 2 : 1);
        assert.equal(result.height, 320);
        assert.equal(result.text, '5');
        assert.equal(result.image, 20);
        assert.ok(result.font);
    }
    if (name === 'fail') assert.equal(result.image, 0);
    if (name === 'delay') assert.equal(result.image, 20);
    if (name === 'vh') assert.equal(result.height, inline ? px : 800);
    await page.close();
}

async function host(browser, rev) {
    const page = await fixture(browser, rev, { host: true });
    await page.waitForFunction(() => diag.boot);
    for (let i = 0; i < 4; i++) {
        if (i) await page.evaluate(n => {
            diag.sid = n === 2 ? 'y' : 'x';
            diag.chat = 'ABCA'[n];
            diag.gen++;
            return window.__rikkaEmit('active_conversation_changed', { conversation_id: diag.chat }, String(diag.gen));
        }, i);
        await page.waitForFunction(n => diag.tags.filter(s => s === 'module-start').length >= n, (i + 1) * 2);
        const result = await page.evaluate(async () => {
            const bus = SillyTavern.getContext().eventSource;
            const before = diag.clicks;
            await bus.emit('p2a');
            return {
                gen: diag.gen, sid: diag.sid, scripts: diag.scripts,
                predefine: diag.tags.filter(s => s === 'predefine-ok').length,
                module: diag.tags.filter(s => s === 'module-start').length,
                live: [...document.querySelectorAll('iframe[id^="TH-script--"]')].map(f => f.id),
                listeners: bus.events.p2a?.length, hits: diag.clicks - before,
                buttons: diag.buttons.map(b => b.scriptId + ':' + b.name),
            };
        });
        console.log(rev, 'host', JSON.stringify(result));
        assert.equal(result.predefine, 2 * (i + 1));
        assert.equal(result.module, 2 * (i + 1));
        assert.equal(result.scripts, i + 1);
        assert.deepEqual(result.live, ['TH-script--' + result.sid]);
        assert.equal(result.listeners, 1);
        assert.equal(result.hits, 1);
        assert.deepEqual(result.buttons, i < 2 ? ['x:demo'] : ['x:demo', 'y:demo']);
    }
    const counts = await page.evaluate(async () => {
        const api = await import('/st-runtime/shims/button-shims.js');
        const count = () => diag.buttons.filter(b => b.scriptId === '__global__').length;
        const a = [{ name: 'same' }];
        api.appendInexistentScriptButtons(a);
        api.appendInexistentScriptButtons(a);
        const afterAppend = count();
        api.updateScriptButtonsWith(old => old.concat(a));
        const afterUpdate = count();
        api.replaceScriptButtons([...a, ...a]);
        return [afterAppend, afterUpdate, count()];
    });
    console.log(rev, 'global append/update/replace', counts);
    assert.deepEqual(counts, [1, 2, 2]);
    await page.close();
}

// Kotlin driver supplies the actual evaluateJavascript calls, including the initial mount.
async function viewport(browser) {
    const inputs = require('node:fs').readFileSync(0, 'utf8').trim().split('\n').map(JSON.parse);
    assert.equal(inputs.length, 6);
    for (const [i, { dpr, steps, cap }] of inputs.entries()) {
        const after = i >= 3;
        assert.equal(dpr, i % 3 + 1);
        assert.equal(steps.length, 5);
        assert.equal(cap, Math.min(1600, Math.floor(4096 / dpr)));
        const rev = after ? 'HEAD' : 'ffa1a869a';
        const html = '<div id="box" style="min-height:100vh;display:grid;place-items:center">' +
            '<div id="half" style="min-height:50vh;display:grid;place-items:center"><span>X</span></div></div>' +
            '<script>window.runs=(window.runs||0)+1</script>';
        const cfg = { dpr, html, key: 'n#m', inline: true, resize: true, cap, steps };
        const page = await fixture(browser, rev, cfg);
        const positions = [];
        for (const [n, dp] of [800, 800, 360, 480, 800].entries()) {
            if (n) {
                assert.equal(steps[n].length, after && n > 1 ? 1 : 0);
                await page.evaluate(batch => batch.forEach(js => window.eval(js)), steps[n]);
            }
            const expected = after ? dp : 800 * dpr;
            await page.waitForFunction(h => diag.sizes.at(-1) === h, expected, { polling: 30 });
            const [ratio, css, height, half, center, runs] = await page.evaluate(() => {
                const marker = document.querySelector('#half span').getBoundingClientRect();
                return [devicePixelRatio, window.__rikkaViewportHeightPx, document.querySelector('#box').offsetHeight,
                    document.querySelector('#half').offsetHeight, marker.top + marker.height / 2, window.runs];
            });
            assert.deepEqual([ratio, css, height, half, runs], [dpr, expected, expected, expected / 2, 1]);
            assert.ok(Math.abs(center - expected / 2) < 2);
            positions.push([height, center]);
        }
        console.log(rev, dpr, 'height/center', JSON.stringify(positions), 'cap', cap);
        await page.close();
        if (!after) continue;
        for (const name of ['static', 'large', 'vh']) {
            const test = await fixture(browser, rev, { ...cfg, html: cases[name] });
            await test.waitForFunction(() => diag.settled.length > 0, null, { polling: 50 });
            const read = () => test.evaluate(() => [diag.sizes, document.querySelector('#test').textContent,
                window.runs, document.images[0]?.naturalWidth, document.fonts.check('18px localtest'), diag.error]);
            const first = await read();
            await test.waitForTimeout(750);
            assert.deepEqual(await read(), first);
            assert.equal(first[5], undefined);
            if (name === 'large') assert.deepEqual(first.slice(0, 5), [[120, 320], '5', 1, 20, true]);
            if (name === 'static') assert.equal(first[1], 'static');
            if (name === 'vh') assert.equal(first[0].at(-1), 800);
            await test.close();
        }
        await panel(browser, rev, 'vh', false, 0, false, dpr);
    }
}

// Model the Android height response only. Native constraints are tested separately in p2d/layout.py.
async function layoutSamples(browser) {
    for (const inline of [true, false]) {
        for (const [from, to, delay] of [[86], [86, 667, 1150], [932, 931, 630],
            [2925], [3765, 3841, 76], ['100vh']]) {
            const style = from === '100vh' ? 'min-height:100vh;' : 'height:' + from + 'px';
            const change = to ? `setTimeout(()=>document.getElementById('box').style.height='${to}px',${delay})` : '';
            const html = `<div id="box" style="${style}"></div><script>
                window.runs=(window.runs||0)+1;window.initial=innerHeight;${change}</script>`;
            const page = await fixture(browser, 'HEAD', {
                inline, resize: inline, cap: 1489, px: 873, dpr: 2.75, screenDp: 873, dialogDp: 816,
                key: inline ? 'n#m' : 'n#m#fullscreen', html,
            });
            const expected = from === '100vh' ? [873] : to ? [from, to] : [from];
            const h = inline ? Math.min(1489, expected.at(-1)) : 816;
            await page.waitForFunction(([raw, target]) => diag.sizes.at(-1) === raw && innerHeight === target,
                [expected.at(-1), h], { polling: 50 });
            await page.waitForTimeout(1600);
            const result = await page.evaluate(() => ({
                raw: diag.sizes, initial: window.initial, final: innerHeight, dpr: devicePixelRatio,
                runs: window.runs, error: diag.error,
            }));
            console.log(inline ? 'inline' : 'fullscreen', from, JSON.stringify(result));
            assert.deepEqual(result, { raw: expected, initial: inline ? 80 : 816, final: h,
                dpr: 2.75, runs: 1, error: undefined });
            await page.close();
        }
    }
}

(async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    try {
        console.log('Chromium', browser.version());
        if (process.argv.includes('--layout')) return await layoutSamples(browser);
        if (process.argv.includes('--viewport')) return await viewport(browser);
        for (const rev of versions.slice(1)) await host(browser, rev);
        if (process.argv.includes('--host')) return;
        await panel(browser, versions[2], 'vh', true, 800);
        await panel(browser, versions[2], 'large', true, 2400, false);
        for (const rev of versions) {
            for (const name of ['static', 'large', 'vh']) {
                for (const inline of [true, false]) await panel(browser, rev, name, inline);
            }
        }
        for (const name of ['late', 'fail', 'delay', 'hold']) await panel(browser, versions[2], name, true);
    } finally { await browser.close(); }
})().catch(e => { console.error(e); process.exitCode = 1; });
