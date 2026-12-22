const assert = require('node:assert/strict');
const { chromium } = require('playwright');
const { readFileSync } = require('node:fs');
const { join } = require('node:path');

(async () => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    try {
        const page = await browser.newPage();
        for (const file of ['panel.html', 'page.html']) {
            const url = 'http://127.0.0.1/' + file;
            const body = readFileSync(join(process.argv[2], file), 'utf8');
            await page.route(url, route => route.fulfill({ contentType: 'text/html', body }));
            await page.goto(url);
            for (let i = 0; i < 2; i++) {
                assert.equal(await page.locator('#status').innerText(), 'HP 7');
                assert.ok(await page.locator('#status').isVisible());
                await page.reload();
            }
        }
        console.log('R07 Chromium rendered both production HTML segments and reloaded');
    } finally {
        await browser.close();
    }
})().catch(error => { console.error(error); process.exitCode = 1; });
