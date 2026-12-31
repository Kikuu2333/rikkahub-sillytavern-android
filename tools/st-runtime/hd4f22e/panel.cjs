// Real panel.html + runtime.js. Native methods below only record calls, not Android admission.
const { chromium } = require('playwright');
const { test } = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const root = path.resolve('app/src/main/assets/st-runtime');
const origin = 'https://appassets.androidplatform.net';

test('native pending, mount, fast rebind, script race, hydration and independent views', async t => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    t.after(() => browser.close());
    async function panel(pending) {
        const page = await browser.newPage();
        page.setDefaultTimeout(15000);
        await page.route('**/*', async route => {
            const url = new URL(route.request().url());
            const file = path.resolve(root, '.' + url.pathname.replace(/^\/st-runtime\//, '/').replace(/^\/npm\//, '/vendor/npm/'));
            if (url.origin !== origin || !file.startsWith(root + '/') || !fs.existsSync(file)) return route.abort();
            return route.fulfill({ path: file });
        });
        await page.addInitScript(pending => {
            const html = '<script>window.runs = (window.runs || 0) + 1;</script>';
            window.trace = [];
            window.RikkaBridge = {
                log() {}, getChatJson: () => '[]', getCharacterJson: () => '{}',
                emitEvent(name) { if (name === 'panel_rendered') trace.push('legacy'); },
                beginPanelRender(id) { trace.push(['begin', id]); return 'ticket-' + id; },
                panelRendered(...args) { trace.push(['end', window.runs, ...args]); },
            };
            window.RikkaPanel = {
                log() {}, panelResize() {}, getPendingHtml: () => html,
                getPendingKey: () => 'forged', getPendingRenderId: () => 'first',
            };
            if (pending) {
                window.__rikkaPanelPendingRender = 'queued';
                window.__rikkaPanelPendingHtml = html;
            }
        }, pending);
        await page.goto(origin + '/st-runtime/panel.html');
        await page.waitForFunction(() => trace.some(row => row[0] === 'end'));
        return page;
    }
    const page = await panel(false);
    const other = await panel(true);
    assert.deepEqual(await other.evaluate(() => trace), [['begin','queued'], ['end',1,'ticket-queued']]);
    await page.evaluate(() => {
        const mount = window.__rikkaPanelMount;
        mount(window.__rikkaPanelMountedHtml, 'mount', '2', 'same');
        window.dispatchEvent(new Event('resize'));
        mount('<div>stale</div>', 'remount', '3', 'old');
        window.__rikkaPanelPendingRender = 'new';
        mount('<script>window.runs++;</script>', 'remount', '4');
    });
    await page.waitForFunction(() => trace.at(-1).includes('ticket-new'));
    await page.evaluate(() => window.__rikkaPanelMount(window.__rikkaPanelMountedHtml, 'remount'));
    await page.waitForFunction(() => window.runs === 3);
    assert.deepEqual(await page.evaluate(() => trace), [
        ['begin','first'], ['end',1,'ticket-first'], ['begin','old'], ['begin','new'], ['end',2,'ticket-new'],
    ]);
});
