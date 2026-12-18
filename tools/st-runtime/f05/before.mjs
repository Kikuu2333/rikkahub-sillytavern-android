import { readFileSync } from 'node:fs';
import assert from 'node:assert/strict';
import { eventSource, event_types } from '../../../app/src/main/assets/st-runtime/vendor/st/events.js';

const root = 'app/src/main/';
const src = readFileSync(root + 'assets/st-runtime/runtime.js', 'utf8');
const window = {};
new Function('window', 'eventSource', 'event_types', 'state', 'callBridge',
    src.slice(src.indexOf('const loadedExtensionHooks'), src.indexOf('window.__rikkaOpenEvents ='))
)(window, eventSource, event_types, {}, () => {});
eventSource.on(event_types.CHAT_COMPLETION_SETTINGS_READY, data => { data.messages[0].content = 'after'; });
const result = await window.__rikkaRunGenerationHooks(1, '[{"role":"user","content":"before"}]');
assert.equal(JSON.parse(result)[0].content, 'after');
const loop = readFileSync(root + 'java/me/rerere/rikkahub/data/ai/GenerationLoop.kt', 'utf8');
assert.doesNotMatch(loop, /runGenerationHooks|generationHooks/);
console.log('isolated JS result', result, 'native call absent');
