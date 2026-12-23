const assert = require('node:assert/strict');

module.exports = async page => {
    const result = await page.evaluate(async () => {
        const script = testCard.data.extensions.tavern_helper.scripts[0];
        const frame = document.getElementById('TH-script--'+script.id).contentWindow;
        const buttons = () => (window.reported || []).filter(b => b.scriptId === script.id);
        const initial = buttons();
        const visible = document.getElementById('mvu-standalone-buttons').getClientRects().length > 0;
        const counter = () => Number(TavernHelper.getVariables({type:'chat'}).counter || 0);
        const before = counter();
        const [button] = initial;
        if (!button) throw Error(JSON.stringify(window.reported));
        const command = window.commands?.[window.reported.indexOf(button)];
        const click = () => command ? Function('return '+command)() : __rikkaButtonHub.fire(button.scriptId,button.name);
        const clicked = await click();
        const after = counter();
        frame.updateScriptButtonsWith(items => items.map(b => ({...b,visible:false})));
        const hidden = buttons();
        const rejected = command && !click() && counter() === after;
        frame.replaceScriptButtons([]);
        const removed = buttons();
        frame.appendInexistentScriptButtons([{name:button.name}]);
        script.enabled = false;
        await window.__rikkaMvuReload('1');
        const disabled = buttons();
        let reloaded;
        if (command) {
            // Same label on another script must not invoke its handler.
            testCard.data.extensions.tavern_helper.scripts.push({
                ...script, enabled:true, id:'other-button', name:'Other',
                content:script.content.replace(' + 1;', ' + 100;'),
            });
            script.enabled = true;
            await window.__rikkaMvuReload('1');
            const next = window.commands[window.reported.indexOf(buttons()[0])];
            const labels = window.reported.filter(b => b.name === button.name).length;
            await Function('return '+next)();
            reloaded = {labels,delta:counter()-after};
            testCard.data.extensions.tavern_helper.scripts.length = 0;
        }
        RikkaBridge.getRuntimeGeneration = () => '2';
        RikkaBridge.getActiveConversationId = () => 'other';
        await window.__rikkaEmit('active_conversation_changed',{conversation_id:'other'},'2');
        const stale = command && !click();
        const ignored = command && rpc('buttons', JSON.stringify([JSON.stringify(initial),'2']));
        return {initial,visible,before,after,reloaded,hidden,removed,disabled,switched:buttons(),clicked,rejected,stale,ignored};
    });
    console.log(JSON.stringify(result));
    if (!process.argv.includes('--before-buttons')) {
        assert.equal(result.initial[0].scriptName,'HD-4E');
        assert.equal(result.clicked,true);
        assert.equal(result.rejected,true);
        assert.equal(result.stale,true);
        assert.deepEqual(result.reloaded,{labels:2,delta:1});
        assert.equal(result.ignored,'[]');
    }
    assert.equal(result.initial.length,1);
    assert.equal(result.after-result.before,1);
    assert.deepEqual(result.hidden,[]);
    assert.deepEqual(result.removed,[]);
    for (const rows of [result.disabled,result.switched]) {
        assert.equal(rows.length,process.argv.includes('--before-buttons') ? 1 : 0);
    }
};
