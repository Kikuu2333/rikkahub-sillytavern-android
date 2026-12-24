const { chromium } = require('playwright');
const fs = require('node:fs');
const assert = require('node:assert/strict');
const { test } = require('node:test');
const root = 'app/src/main/assets/st-runtime/';
const src = fs.readFileSync(root + 'runtime.js', 'utf8');
const util = fs.readFileSync(root + 'shims/util-shims.js','utf8');
test('Panel DOM, jQuery, forms and asynchronous slash command envelopes', async t => {
    const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || '/usr/bin/chromium' });
    t.after(() => browser.close());
    const page = await browser.newPage();
    await page.addScriptTag({ path: root + 'vendor/lib/jquery-3.5.1.min.js' });
    await page.addScriptTag({ content: `
        let revision=1, draft='', sends=[], writes=0, fail=false, owner='A';
        window.__rikkaVariables = { key:'A' };
        const bridge = window.RikkaBridge = {
            panelCommand(payload) {
                const p = JSON.parse(payload);
                queueMicrotask(() => {
                    let ok = owner === p.variableKey, result = '';
                    if (ok && p.kind === 'draft_version') result = String(revision);
                    if (ok && p.kind === 'set_draft') {
                        ok = p.version === String(revision);
                        if (ok) { draft = p.text; writes++; result = String(++revision); }
                    }
                    if (ok && p.kind === 'send_message') {
                        ok = !fail && (!p.draftVersion || p.draftVersion === String(revision));
                        if (ok && p.draftVersion && draft === p.text) { draft = ''; revision++; }
                        if (ok) sends.push(p.text);
                    }
                    if (ok && p.kind === 'trigger_slash') result = p.script;
                    window.__rikkaPanelCommandResult(p.requestId, {ok,result,error:ok?'':'rejected'});
                });
                return true;
            }
        };
        function callBridge(method, ...args) { return bridge[method](...args); }
        ${src.slice(src.indexOf("const panelPendingCommands"),src.indexOf("window.__rikkaPanelPing ="))}
        ${util.slice(util.indexOf("export function triggerSlash("), util.indexOf("\n}", util.indexOf("export function triggerSlash("))+2).replace("export ", "")}
        const stCtx = { sendMessage: text => panelCommand('send_message',{text}) };
        ${src.slice(src.indexOf('function ensurePanelChatDomStubs'), src.indexOf('function convertPanelVh'))}
        ensurePanelChatDomStubs();
        ensurePanelChatDomStubs();
    ` });
    const run = body => page.evaluate('(async()=>{const ta=document.querySelector("#send_textarea");' + body +
        ';await new Promise(r=>setTimeout(r,0));return [draft,ta.value,writes,sends]})()');
    assert.deepEqual(await run("$(ta).trigger('input')"), ['', '', 0, []]);
    assert.deepEqual(await run("ta.value='choice'"), ['', 'choice', 0, []]);
    assert.deepEqual(await run("ta.dispatchEvent(new Event('input',{bubbles:true}))"), ['choice','choice',1,[]]);
    assert.deepEqual(await run("$(ta).val('中文').trigger('input').trigger('change')"), ['中文','中文',2,[]]);
    assert.deepEqual(await run("$(ta).val('changed').trigger('change')"), ['changed','changed',3,[]]);
    assert.deepEqual(await run("draft='manual'; revision++;send_but.click()"), ['manual','changed',3,[]]);
    assert.deepEqual(await run("$(ta).val('late').trigger('input')"), ['manual','late',3,[]]);
    assert.deepEqual(await run("send_but.click()"), ['manual','late',3,[]]);
    assert.deepEqual(await run("$(ta).trigger('change');send_form.submit()"), ['manual','late',3,[]]);
    assert.deepEqual(await run("fail=true;ta.value='recover';send_but.click()"), ['manual','recover',3,[]]);
    assert.deepEqual(await run("fail=false;send_form.requestSubmit();send_but.click()"), ['manual','',3,['recover']]);
    assert.deepEqual(await run("ta.value='next';send_form.submit()"), ['manual','',3,['recover','next']]);
    assert.equal(await page.evaluate(() => __rikkaBoundSlash('A','/send choice|/trigger')), '/send choice|/trigger');
    assert.equal(await page.evaluate(() => triggerSlash('/send test|/trigger')), '/send test|/trigger');
    assert.deepEqual(await run("$(ta).val('synced').trigger('input');send_but.click();send_form.requestSubmit()"),
        ['','',4,['recover','next','synced']]);
    assert.deepEqual(await run("owner='B';ensurePanelChatDomStubs();$(ta).val('old').trigger('input');send_but.click()"),
        ['','old',4,['recover','next','synced']]);
    await assert.rejects(page.evaluate(() => triggerSlash('/send stale|/trigger')), /rejected/);
});
