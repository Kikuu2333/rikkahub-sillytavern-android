// Replay the actual JVM-generated evaluateJavascript expression in two isolated JS realms.
// Deliberately collide the first request IDs. The replacement document must not see the old reply.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const { key, ack } = JSON.parse(fs.readFileSync(process.argv[2]));
const runtime = fs.readFileSync('app/src/main/assets/st-runtime/runtime.js', 'utf8');
const commands = runtime.slice(runtime.indexOf('const panelPendingCommands'), runtime.indexOf('window.__rikkaPanelPing ='));

function document(variableKey) {
    const calls = [];
    const context = vm.createContext({
        calls, setTimeout, clearTimeout,
        window: { __rikkaVariables: { key: variableKey }, RikkaBridge: { panelCommand: true } },
        callBridge(method, payload) {
            assert.equal(method, 'panelCommand');
            calls.push(JSON.parse(payload));
            return true;
        },
    });
    vm.runInContext(commands + '\nMath.random = () => 0.5; Date.now = () => 1;', context);
    return { calls, run: code => vm.runInContext(code, context) };
}

(async () => {
    const original = document(key);
    const other = document('replacement');
    const request = 'window.__rikkaBoundSlash(window.__rikkaVariables.key, "/send name=Guest choice")';
    const first = original.run(request);
    const second = original.run(request);
    const replacement = other.run(request);
    assert.equal(original.calls[0].requestId, other.calls[0].requestId);
    assert.equal(original.calls[0].timeoutMs, 120000);
    other.run(ack);
    assert.equal(other.run('panelPendingCommands.size'), 1);
    original.run(ack);
    original.run(ack);
    assert.equal(original.run('panelPendingCommands.size'), 1);
    assert.equal(await first, '');
    original.run('window.__rikkaPanelCommandResult(calls[1].requestId, {ok:true,result:"second"})');
    other.run('window.__rikkaPanelCommandResult(calls[0].requestId, {ok:true,result:"other"})');
    assert.deepEqual(await Promise.all([second, replacement]), ['second', 'other']);
    assert.equal(original.calls.length, 2);
    assert.equal(other.calls.length, 1);
    console.log('B10/B12 JS replacement, duplicate ack and independent promises OK');
})().catch(error => { console.error(error); process.exit(1); });
