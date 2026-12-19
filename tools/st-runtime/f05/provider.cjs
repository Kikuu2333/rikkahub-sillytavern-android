const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const { createInterface } = require('node:readline');

module.exports = async function verify(page) {
    const [chat, active, settingsListeners] = await page.evaluate(() => {
        const bus = SillyTavern.getContext().eventSource;
        const count = bus.events.chat_completion_settings_ready.length;
        const ready = window.hooks.active;
        bus.makeFirst('chat_completion_prompt_ready', data => {
            if (data.dryRun !== false) throw Error('not live');
            const user = data.chat.find(m => m.role === 'user');
            if (user.content !== '<assembled>') throw Error('missing transformer result');
            if (window.scenario === 'plain') data.chat.find(m => m.content === 'ordinary-card').content = 'card-edited';
            user.content = '<sync>';
        });
        bus.on('generate_after_data', async (data, dry) => {
            await new Promise(resolve => setTimeout(resolve, 10));
            if (dry !== false) throw Error('after data');
            data.prompt.find(m => m.role === 'user').mes += '<async>';
        });
        bus.makeLast('chat_completion_settings_ready', data => {
            if (window.scenario === 'abort') return data.abort();
            if (window.scenario === 'throw') throw Error('listener failure');
            const user = data.messages.find(m => m.role === 'user');
            if (user.content !== '<sync><async>' || data.messages.some(m => m.content.includes('StatusPlaceHolder'))) {
                throw Error('async or MVU listener failed');
            }
            data.messages = data.messages.map(m => m === user ? { ...m, content: '<hooked>' } : m);
            if (window.scenario === 'structure') {
                const [x, y, , last] = data.messages.slice(-4);
                data.messages = [...data.messages.slice(0, -4), y, { role: 'system', content: 'new' }, x, last];
            }
            if (window.scenario === 'invalid') data.messages = data.messages.filter(m => m.role !== 'user');
            Object.assign(data, { temperature: 0.25, top_p: 0.7, top_k: 11, max_tokens: 123,
                model: 'ignored', custom_url: 'ignored', api_key: 'ignored', stream: !data.stream });
        });
        return [rpc('chat'), ready, count];
    });
    assert.ok(active && settingsListeners > 0, 'MVU must have its own settings listeners');
    const jvm = spawn('java', ['-cp', process.env.MVU_TEST_CP, 'fixture.ProviderProbe', chat, String(active)],
        { stdio: ['pipe', 'pipe', 'inherit'] });
    const exit = new Promise(resolve => jvm.once('exit', resolve));
    const timer = setTimeout(() => jvm.kill(), 30000);
    let done = false, scenario;
    try {
        for await (const line of createInterface({ input: jvm.stdout })) {
            if (line.startsWith("[awaitClose]")) continue;
            // SSE cleanup can log after the successful HTTP response on the same pipe.
            if (line.startsWith("[onFailure]") && line.includes("java.io.IOException canceled") && line.includes("code=200,")) {
                console.warn(line);
                continue;
            }
            const packet = JSON.parse(line);
            if (packet.scenario) scenario = packet.scenario;
            if (packet.scenario) await page.evaluate(value => { window.scenario = value; }, packet.scenario);
            if (packet.passed) console.log(packet);
            if (packet.done) { done = true; break; }
            if (!packet.id) continue;
            assert.ok(!packet.payload.includes("PRIVATE_SENTINEL"), "transformed plugin leaked to JS");
            assert.doesNotMatch(packet.payload, /private-plugin|fake-private-key|private-state|127\.0\.0\.1/);
            if (scenario === 'thought') {
                assert.ok(packet.payload.includes('<div>html</div><UpdateVariable>keep</UpdateVariable>'));
                assert.doesNotMatch(packet.payload, /hidden-thought/);
            }
            if (scenario === 'lost') {
                assert.ok(JSON.parse(packet.payload).messages.every(row => row.content.includes('已遮蔽')));
            }
            const reply = await page.evaluate(({ id, payload }) => new Promise((resolve, reject) => {
                const live = (key, request) => key === window.hooks.key && request === id;
                Object.assign(RikkaBridge, {
                    generationHookActive: live,
                    readGenerationHook: (key, request) => live(key, request) ? payload : null,
                    onGenerationHooksResult(key, request, value) {
                        if (live(key, request)) resolve(value);
                        else reject(Error('receiver mismatch'));
                    },
                });
                if (!window.__rikkaRunGenerationHooks(id)) reject(Error('not ready'));
            }), packet);
            if (scenario === 'throw' || scenario === 'lost') assert.equal(reply, 'LISTENER_ERROR');
            else if (scenario === 'abort') assert.equal(reply, 'ABORTED');
            else assert.ok(reply.startsWith('{'), 'expected a complete hook result');
            jvm.stdin.write(JSON.stringify([packet.id, reply]) + '\n');
        }
    } finally {
        jvm.stdin.end();
        if (!done) jvm.kill();
        const code = await exit;
        clearTimeout(timer);
        if (done) assert.equal(code, 0);
        if (!done) console.error("probe exited",code);
    }
    assert.ok(done);
};
