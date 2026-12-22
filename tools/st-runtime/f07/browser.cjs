const assert = require('node:assert/strict');
const fs = require('node:fs');

module.exports = async (page, surface) => {
    if (surface) {
        await page.addInitScript(() => {
            window.rikkaNative = {
                syncCall(method, payload) {
                    if (method === 'variableRequest') {
                        const {key, type, request} = JSON.parse(payload);
                        return rpc('variables', JSON.stringify([key, type, request]));
                    }
                    const op = { openTavernEvents: 'open', takeTavernEvent: 'take',
                        readMessageRows: 'read', commitMessageRows: 'commit' }[method];
                    return op ? rpc(op, payload) : 'null';
                },
            };
        });
        await page.goto('https://rikkahub.local/assets/webui/index.html');
        await page.evaluate(libs => {
            const rows = JSON.parse(rpc('read', '{"range":"all"}')).snapshot.rows;
            webui.setLibs(JSON.stringify(libs));
            webui.setState(JSON.stringify({ messages: [{ id: rows[0].swipe_ids[0], role: 'assistant',
                blocks: [{ type: 'card', html: '<p>probe</p>' }] }] }));
        }, Object.fromEntries(Object.entries({ jquery: 'lib/jquery.min.js', toastr: 'lib/toastr.min.js',
            compat: 'webui/compat.js' }).map(([k, name]) => [k, fs.readFileSync('app/src/main/assets/' + name).toString('base64')])));
        await page.waitForFunction(() => document.querySelector('iframe')?.contentWindow.Mvu);
    }
    const result = await page.evaluate(async surface => {
        const frame = surface ? document.querySelector('iframe') : document.body.appendChild(document.createElement('iframe'));
        const child = frame.contentWindow;
        if (!surface) __rikkaInstallFrameApi(child);
        const card = child.TavernHelper;
        const rows = () => JSON.parse(rpc('read', '{"range":"all"}')).snapshot.rows;
        const original = JSON.stringify(rows());
        const global = {type:'global'};
        card.replaceVariables({x:1});
        TavernHelper.replaceVariables({g:false}, global);
        const shared = [TavernHelper.getVariables().x, card.getVariables(global).g];
        let captured;
        if (!surface) {
            const ctx = child.SillyTavern.getContext();
            captured = ctx.variables.local.set;
            ctx.chatMetadata.variables.x++;
            ctx.saveMetadataDebounced();
            shared.push(TavernHelper.getVariables().x);
        }
        const late = card.updateVariablesWith(async data => ({...data, old:true}));
        frame.remove();
        const failed = [];
        for (const op of [() => late, () => card.replaceVariables({}), ...(captured ? [() => captured('x',99)] : [() => card.substituteMacros('{{setvar::x::late}}')])]) {
            try { await op(); failed.push(false); } catch { failed.push(true); }
        }
        const value = TavernHelper.getVariables();
        rpc('open');
        try { TavernHelper.replaceVariables({}); failed.push(false); } catch { failed.push(true); }
        return {shared, failed, value, same:original === JSON.stringify(rows())};
    }, surface);
    console.log(surface ? 'CONVERSATION' : 'COMPAT',result);
    assert.deepEqual(result, {shared:surface ? [1,false] : [1,false,2],
        failed:Array(4).fill(true), value:{x:surface ? 1 : 2}, same:true});
};

module.exports.panel = async page => {
    await page.addInitScript(() => {
        window.__RIKKA_PANEL_MODE__ = true;
        window.key = rpc('open');
        RikkaBridge.panelVariableKey = () => window.key;
    });
    await page.goto('https://appassets.androidplatform.net/st-runtime/index.html');
    await page.waitForFunction(() => window.__rikkaVariables, null, {timeout:5000});
    const result = await page.evaluate(async () => {
        TavernHelper.replaceVariables({x:'panel'});
        const ctx = SillyTavern.getContext();
        const seen = ctx.variables.local.get('x');
        const late = TavernHelper.updateVariablesWith(async old => ({...old, leak:true}));
        window.key = rpc('open');
        const errors = [];
        for (const op of [() => late, () => ctx.variables.local.set('x','stale'),
            () => TavernHelper.replaceVariables({}, {type:'global'})]) {
            try { await op(); errors.push(false); } catch { errors.push(true); }
        }
        return {seen,errors};
    });
    console.log('PANEL (simulated registration)',result);
    assert.deepEqual(result,{seen:'panel',errors:[true,true,true]});
};
