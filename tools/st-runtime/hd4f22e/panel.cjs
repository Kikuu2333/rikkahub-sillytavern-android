// Real panel.html + runtime.js. Native methods below only record calls, not Android admission.
const { chromium } = require('playwright');
const { test } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const root = path.resolve('app/src/main/assets/st-runtime');
const origin = 'https://appassets.androidplatform.net';

// Execute the actual command template, supplying only Kotlin interpolation values.
const kotlin = fs.readFileSync('app/src/main/java/me/rerere/rikkahub/ui/components/richtext/PanelMountState.kt','utf8');
const template = kotlin.split('private fun dispatchMount(')[1].split('"""')[1];
const dispatchIds = {first:'1', queued:'2', second:'3', old:'4', new:'5'};
function command(id, doc = 'doc', generation = '2') {
    return template.replaceAll('${content.document}', doc).replaceAll('${content.id}', id)
        .replaceAll('${current.id}', dispatchIds[id]).replaceAll('$heightGeneration', generation)
        .replaceAll('$key', '"native"').replaceAll('$tag', 'mount');
}

test('native pending, mount, fast rebind, script race, hydration and independent views', async t => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    t.after(() => browser.close());
    async function panel(pending, mode) {
        const page = await browser.newPage();
        page.setDefaultTimeout(15000);
        await page.route('**/*', async route => {
            const url = new URL(route.request().url());
            const file = path.resolve(root, '.' + url.pathname.replace(/^\/st-runtime\//, '/').replace(/^\/npm\//, '/vendor/npm/'));
            if (url.origin !== origin || !file.startsWith(root + '/') || !fs.existsSync(file)) return route.abort();
            if (mode === 'before' && file === path.join(root,'runtime.js')) {
                const base = 'd0ddb59ea41e6258c4d6a3b2d97820ebefff9596';
                const body = require('node:child_process').execFileSync('git', [
                    'show', base + ':app/src/main/assets/st-runtime/runtime.js',
                ]);
                return route.fulfill({ contentType:'text/javascript', body });
            }
            return route.fulfill({ path: file });
        });
        await page.addInitScript(({pending,mode,dispatchIds}) => {
            const html = '<script>window.runs = (window.runs || 0) + 1;</script>';
            window.trace = [];
            window.__rikkaPanelDocument = 'doc';
            window.__rikkaPanelStartup = { id: 'first', key: 'native' };
            window.live = {id: pending ? 'queued' : 'first', html};
            let blocked = mode === 'retry';
            window.RikkaBridge = {
                log() {}, getChatJson: () => '[]', getCharacterJson: () => '{}',
                emitEvent(name) { if (name === 'panel_rendered') trace.push('legacy'); },
                beginPanelRender(id) {
                    trace.push(['begin', id]);
                    if (id !== live.id) return '';
                    if (blocked) { blocked = false; return ''; }
                    return 'ticket-' + id;
                },
                panelRendered(...args) { trace.push(['end', window.runs, ...args]); },
            };
            window.RikkaPanel = {
                log() {}, panelResize() {},
                getMountHtml(id) {
                    // Replace the native snapshot immediately before the first cold read.
                    if (mode === 'race' && id === 'first') {
                        window.live = {id: 'second', html: '<div id="B">B</div>'};
                    }
                    return id === live.id || id === dispatchIds[live.id] ? live.html : null;
                },
                getPendingRenderId() {
                    const old = live.id;
                    window.live = {id:'second', html:'<div id="B">B</div>'};
                    return old;
                },
                getPendingHtml() { trace.push('split read'); return live.html; },
            };
            if (pending) window.eval(pending);
        }, {pending: pending && (command('queued') + command('first')), mode, dispatchIds});
        await page.goto(origin + '/st-runtime/panel.html');
        await page.waitForFunction(() => typeof window.__rikkaPanelMount === 'function');
        if (!mode) await page.waitForFunction(() => trace.some(row => row[0] === 'end'));
        return page;
    }
    const page = await panel(false);
    const other = await panel(true);
    assert.deepEqual(await other.evaluate(() => trace), [['begin','queued'], ['end',1,'ticket-queued']]);
    await page.evaluate(([old, next]) => {
        const mount = window.__rikkaPanelMount;
        mount(window.__rikkaPanelMountedHtml, 'mount', '2');
        window.dispatchEvent(new Event('resize'));
        window.live = {id: 'old', html:'<div>stale</div>'};
        window.eval(old);
        window.live = {id: 'new', html:'<script>window.runs++;</script>'};
        window.eval(next);
    }, [command('old'), command('new')]);
    await page.waitForFunction(() => trace.at(-1).includes('ticket-new'));
    await page.evaluate(() => window.__rikkaPanelMount(window.__rikkaPanelMountedHtml, 'remount'));
    await page.waitForFunction(() => window.runs === 3);
    assert.deepEqual(await page.evaluate(() => trace), [
        ['begin','first'], ['end',1,'ticket-first'], ['begin','old'], ['begin','new'], ['end',2,'ticket-new'],
    ]);

    const dispatch = (page, cmd) => page.evaluate(code => window.eval(code), cmd);
    const before = await panel(false,'before');
    await dispatch(before, command('second')); // same DOM fast path, no new begin
    assert.deepEqual(await before.evaluate(() => [trace, document.querySelector('#B').textContent]),
        [['split read',['begin','first']], 'B']);
    console.log('R01 d0ddb59 runtime inserted B under stale first ID and lost notification');
    await before.close();

    const race = await panel(false, 'race');
    await dispatch(race, command('first'));
    await dispatch(race, command('second','old-doc'));
    assert.deepEqual(await race.evaluate(() => [trace, !!window.__rikkaPanelMountedHtml]), [[],false]);
    await race.evaluate(() => {
        window.__rikkaPanelPendingMount = {id:'second', html:live.html};
        window.__rikkaPanelMount('<div>old HTML</div>', 'mount', '1');
        window.__rikkaPanelPendingMount = {id:'first', html:'<div>old HTML</div>'};
        window.__rikkaPanelMount(live.html, 'mount', '1');
    });
    assert.deepEqual(await race.evaluate(() => [trace, !!window.__rikkaPanelMountedHtml]), [[],false]);
    await dispatch(race, command('second'));
    await race.waitForFunction(() => trace.at(-1)?.includes('ticket-second'));
    await dispatch(race, command('second'));
    assert.deepEqual(await race.evaluate(() => [trace,document.querySelector('#B').textContent]),
        [[['begin','second'],['end',undefined,'ticket-second']], 'B']);

    const retry = await panel(false,'retry');
    await dispatch(retry, command('first'));
    await retry.waitForFunction(() => trace.some(row => row[0] === 'end'));
    await dispatch(retry, command('first'));
    await retry.waitForTimeout(250); // also drain the bounded delayed retry
    assert.deepEqual(await retry.evaluate(() => [trace,window.runs]),
        [[['begin','first'],['begin','first'],['end',1,'ticket-first']],1]);
});
