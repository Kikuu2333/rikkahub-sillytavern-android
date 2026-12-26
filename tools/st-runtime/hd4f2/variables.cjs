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
};
