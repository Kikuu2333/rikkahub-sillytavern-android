// Real panel globals, production message/variable stores via TavernBrowserFixture.
const assert = require('node:assert/strict');

module.exports = async page => {
    await page.addInitScript(() => {
        window.__RIKKA_PANEL_MODE__ = true;
        window.key = rpc('open');
        RikkaBridge.panelVariableKey = () => window.key;
        const row = JSON.parse(rpc('read', '{"range":0}')).snapshot.rows[0];
        window.__rikkaPanelMessageKey = row.id + '#' + row.swipe_ids[row.swipe_id] + location.hash;
        window.calls = 0;
        RikkaBridge.readAllVariables = (key, script) => {
            calls++;
            return rpc('aggregate', JSON.stringify([key, __rikkaPanelMessageKey, script]));
        };
    });
    const url = 'https://appassets.androidplatform.net/st-runtime/index.html';
    for (const suffix of ['', '#fullscreen', '#2']) {
        await page.goto(url + '?surface=' + encodeURIComponent(suffix) + suffix);
        await page.waitForFunction(() => window.__rikkaVariables);
        const result = await page.evaluate(async () => {
            const bar = document.body.appendChild(document.createElement('output'));
            const render = () => {
                const state = getAllVariables();
                const stat = _.get(state, 'stat_data', {});
                bar.textContent = String(stat.count);
                stat.count = 99;
                return bar.textContent;
            };
            const before = rpc('version');
            const first = render();
            bar.remove();
            document.body.appendChild(bar);
            const restored = render();
            const count = TavernHelper.getAllVariables().stat_data?.count;
            const after = rpc('version');
            const pending = updateVariablesWith(async v => v, { type: 'message', message_id: 0 });
            window.key = rpc('open');
            let expired = false;
            try { render(); } catch { expired = true; }
            let staleRead = false, staleUpdate = false;
            try { getChatMessages(0); } catch { staleRead = true; }
            try { await pending; } catch { staleUpdate = true; }
            return { first, restored, count, expired, staleRead, staleUpdate, calls, unchanged: before === after };
        });
        assert.deepEqual(result, { first: '0', restored: '0', count: 0, expired: true,
            staleRead: true, staleUpdate: true, calls: 3, unchanged: true });
        console.log('F19 status', suffix || 'inline', result);
    }

    // A real panel is bound to the selected UUID. Rebuild it between choices.
    async function mount(step) {
        await page.goto(url + '?step=' + step);
        await page.waitForFunction(() => window.__rikkaVariables);
    }
    await mount('setup');
    await page.evaluate(() => setChatMessages([{
        message_id: 0, swipes: ['cover', 'menu', 'letter'],
        swipes_data: [0, 1, 2].map(count => ({ stat_data: { count } })),
    }]));
    for (const step of [0, 1, 2]) {
        await mount(step);
        const result = await page.evaluate(async step => {
            const [row] = getChatMessages(0);
            const count = getAllVariables().stat_data.count;
            const values = row.swipes_data.map(v => v.stat_data.count);
            if (step === 2) return { count, values };
            // A second writer advances just the selected variable revision.
            const { token, snapshot: { chat, rows: [raw] } } = JSON.parse(rpc('read', '{"range":0}'));
            const patch = {
                message_id: 0, node: raw.id, selected: step, ids: raw.swipe_ids, edits: {},
                changes: [{ id: raw.swipe_ids[step], revision: raw.revisions[step],
                    value: { stat_data: { count: 10 + step } } }],
            };
            if (!RikkaBridge.commitMessageRows(JSON.stringify({ token, chat, patches: [patch] }))) throw Error('writer');
            const updated = getAllVariables().stat_data.count;
            window.__rikkaMessages.getMvuData({ message_id: 0 });
            await setChatMessages([{ message_id: 0, swipe_id: step + 1 }]);
            let expired = false;
            try { getAllVariables(); } catch { expired = true; }
            return { count, values, updated, expired };
        }, step);
        assert.equal(result.count, step);
        assert.deepEqual(result.values, [0, 1, 2].map(i => i < step ? i + 10 : i));
        if (step < 2) {
            assert.equal(result.updated, step + 10);
            assert.equal(result.expired, true);
        }
        console.log('F14.3/F19', step, result);
    }

    // R1: use the JVM's actual insertion and deletion, including the original
    // panel owner moving to a different index. Do not read through the shim
    // between counting and attempting the stale delete.
    await mount('count-only');
    const result = await page.evaluate(async () => {
        const id = getLastMessageId();
        await createChatMessages(['inserted'], { insert_at: id });
        const snapshot = rpc('snapshot');
        let rejected = false;
        try { await deleteChatMessages(id); } catch (e) { rejected = /Stale/.test(e.message); }
        const unchanged = snapshot === rpc('snapshot');
        const [fresh] = getChatMessages(id);
        fresh.data.confirmed = true;
        await setChatMessages([fresh]);
        await deleteChatMessages(id);
        const rows = getChatMessages('all');
        return { rejected, unchanged, inserted: fresh.message, remaining: rows.map(m => m.message) };
    });
    assert.deepEqual(result, { rejected: true, unchanged: true, inserted: 'inserted', remaining: ['letter'] });
    console.log('F14.3 R1 count-only', result);
};
