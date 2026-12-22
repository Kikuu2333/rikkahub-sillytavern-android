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
    if (!surface) {
        const mirrors = await page.evaluate(() => {
            const host = SillyTavern.getContext();
            const results = [];
            for (const type of ['chat','global']) {
                const option = {type};
                const read = () => TavernHelper.getVariables(option);
                const field = type === 'chat' ? 'variables' : 'global';
                const parent = ctx => type === 'chat' ? ctx.chatMetadata : ctx.extensionSettings.variables;
                const save = ctx => type === 'chat' ? ctx.saveMetadataDebounced() : ctx.saveSettingsDebounced();
                const expect = (actual, expected) => {
                    if (JSON.stringify(actual) !== JSON.stringify(expected)) {
                        throw Error(type + ': ' + JSON.stringify({actual,expected}));
                    }
                };
                TavernHelper.replaceVariables({},option);
                const vars = {x:7};
                parent(host)[field] = vars;
                vars.y = 3;
                save(host);
                expect(read(),{x:7,y:3});
                vars.y++;
                save(host);
                expect(read().y,4);
                const obj = {v:2}, array = [1,{n:4}];
                parent(host)[field].n = obj;
                parent(host)[field].a = array;
                save(host);
                expect(read().n.v,2);
                TavernHelper.insertOrAssignVariables({other:true},option);
                expect(parent(host)[field].other,true);
                parent(host)[field].extra = 42;
                save(host);
                obj.v++;
                array[1].n++;
                array.push(false);
                save(host);
                expect(read(),{x:7,y:4,n:{v:3},a:[1,{n:5},false],other:true,extra:42});
                obj.v++;
                save(host);
                expect(read().n.v,4);
                const detached = read();
                detached.n.v=99;
                save(host);
                expect(read().n.v,4);
                TavernHelper.insertOrAssignVariables({n:{v:8}},option);
                expect(parent(host)[field].n.v,8);
                obj.v=9;
                let conflict;
                try { save(host); } catch(e) { conflict = e.message; }
                if (!/Variable request rejected/.test(conflict)) throw Error('missing conflict');
                expect(read().n.v,8);

                TavernHelper.replaceVariables({},option);
                const standalone = {v:2}, items = [{n:1}];
                parent(host)[field].n = standalone;
                parent(host)[field].a = items;
                save(host);
                standalone.v=3;
                items.push(2);
                save(host);
                expect(read(),{n:{v:3},a:[{n:1},2]});
                const frame = document.body.appendChild(document.createElement('iframe'));
                const child = frame.contentWindow;
                __rikkaInstallFrameApi(child);
                const ctx = child.SillyTavern.getContext();
                const held = parent(ctx)[field];
                const raw = {v:3};
                held.fromFrame = raw;
                save(ctx);
                expect(read().fromFrame.v,3);
                const nested = held.n, list = held.a, item = list[0];
                const before = read();
                frame.remove();
                for (const write of [()=>held.y=99,()=>nested.v=99,()=>list.push(99),
                    ()=>item.n=99,()=>delete held.n]) {
                    let message;
                    try { write(); } catch(e) { message = e.message; }
                    expect(message,'Expired variable reference');
                }
                raw.v=99;
                parent(host)[field].valid = true;
                save(host);
                expect(read(),{...before,valid:true});
                results.push(type);
            }
            return results;
        });
        assert.deepEqual(mirrors,['chat','global']);
        console.log('P04/P05',mirrors);
        const errors = await page.evaluate(async () => {
            const frame = document.body.appendChild(document.createElement('iframe'));
            const child = frame.contentWindow;
            __rikkaInstallFrameApi(child);
            const port = child.__rikkaVariables;
            const st = await child.eval("import('https://appassets.androidplatform.net/st-runtime/st-compat/variables.js')");
            port.replace('chat',{x:1});
            if (port.read('chat').x !== 1 || st.getLocalVariable('x') !== 1) throw Error('frame read failed');
            st.setLocalVariable('x',2);
            if (TavernHelper.getVariables().x !== 2) throw Error('frame write failed');
            const write = port.replace;
            const late = port.update('chat',async v => ({...v,x:3}));
            frame.remove();
            const errors = [];
            for (const op of [() => late, () => port.read('chat'), () => port.replace('chat',{}),
                () => write('chat',{}), () => st.setLocalVariable('x',3), () => st.getLocalVariable('x')]) {
                try { await op(); errors.push('accepted'); } catch(e) { errors.push(String(e)); }
            }
            if (TavernHelper.getVariables().x !== 2) throw Error('stale write');
            return errors;
        });
        assert.deepEqual(errors,['Error: Expired variable source',...Array(5).fill('Error: Expired variable frame')]);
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
            try { await op(); failed.push(false); } catch(e) { failed.push(e.name === "Error" && /expired/i.test(e.message)); }
        }
        const value = TavernHelper.getVariables();
        rpc('open');
        try { TavernHelper.replaceVariables({}); failed.push(false); } catch(e) { failed.push(e.name === "Error" && /expired/i.test(e.message)); }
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
    await page.addInitScript(() => { RikkaBridge.panelVariableKey = () => ''; });
    await page.reload();
    assert.equal(await page.evaluate(() => {
        try { TavernHelper.replaceVariables({x:1}); }
        catch (e) { return e.name === 'Error' && /No active variable document/.test(e.message); }
        return false;
    }),true);
    console.log('PANEL (simulated registration)',result);
    assert.deepEqual(result,{seen:'panel',errors:[true,true,true]});
};

module.exports.settings = async page => {
    await page.addInitScript(() => {
        window.key = rpc('settingsOpen');
        Object.assign(RikkaBridge, {
            getActiveConversationId: () => '',
            settingsVariableKey: () => window.key,
            closeSettingsVariables: key => rpc('settingsClose',key),
            variableRequest: (...args) => rpc('settingsVariables',JSON.stringify(args)),
            getThirdPartySettingsJson: () => '{"variables":{"global":{"old":true}}}',
            saveSettingsDebounced: () => true,
        });
    });
    await page.route('**/third-party/probe/settings.html', route => route.fulfill({
        contentType:'text/html', body:'<section>Settings probe</section>',
    }));
    await page.goto('https://appassets.androidplatform.net/st-runtime/extension-settings.html?ext=probe');
    const result = await page.evaluate(() => {
        const ctx = SillyTavern.getContext(), opt = {type:'global'};
        const port = window.__rikkaVariables;
        const seen = [];
        ctx.extensionSettings.variables.global.x=1;
        ctx.saveSettingsDebounced();
        seen.push(TavernHelper.getVariables(opt));
        TavernHelper.replaceVariables({x:2},opt);
        ctx.extensionSettings.plugin={enabled:true};
        ctx.saveSettingsDebounced();
        const rejected = fn => {
            try { fn(); return false; } catch(e) { return e.name==='Error' && /rejected|Expired/.test(e.message); }
        };
        const denied = [rejected(()=>port.read('chat')), rejected(()=>port.replace('chat',{}))];
        window.dispatchEvent(new Event('pagehide'));
        denied.push(rejected(()=>port.replace('global',{})));
        const read = k => RikkaBridge.variableRequest(k,'global','');
        const write = k => RikkaBridge.variableRequest(k,'global',JSON.stringify({add:'x',value:10}));
        denied.push(read(key)==='' && write(key)==='');
        const stale = rpc('settingsOpen'), fresh = rpc('settingsOpen');
        denied.push(read(stale)==='' && write(stale)==='');
        seen.push(JSON.parse(read(fresh)).values);
        return {seen,denied,plugin:window.saved.plugin,staleGlobal:!!window.saved.variables?.global};
    });
    console.log('settings',result);
    assert.deepEqual(result,{seen:[{x:1},{x:2}],denied:Array(5).fill(true),plugin:{enabled:true},staleGlobal:false});
};
