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
        await __rikkaButtonHub.fire(button.scriptId,button.name);
        const after = counter();
        frame.updateScriptButtonsWith(items => items.map(b => ({...b,visible:false})));
        const hidden = buttons();
        frame.replaceScriptButtons([]);
        const removed = buttons();
        frame.appendInexistentScriptButtons([{name:button.name}]);
        script.enabled = false;
        await window.__rikkaMvuReload('1');
        const disabled = buttons();
        RikkaBridge.getRuntimeGeneration = () => '2';
        RikkaBridge.getActiveConversationId = () => 'other';
        await window.__rikkaEmit('active_conversation_changed',{conversation_id:'other'},'2');
        return {initial,visible,before,after,hidden,removed,disabled,switched:buttons()};
    });
    console.log(JSON.stringify(result));
    assert.equal(result.initial.length,1);
    assert.equal(result.after-result.before,1);
    assert.deepEqual(result.hidden,[]);
    assert.deepEqual(result.removed,[]);
    for (const rows of [result.disabled,result.switched]) {
        assert.equal(rows.length,process.argv.includes('--before-buttons') ? 1 : 0);
    }
};
