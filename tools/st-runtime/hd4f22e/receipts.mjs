// Feed the real JVM receipts through the production consumer, without a WebView transport.
import assert from 'node:assert/strict';
import { createTavernDrain } from '../../../app/src/main/assets/st-runtime/shims/native-events.js';

const [ai, user] = JSON.parse(process.argv[2]);
const rows = [{ id: 'inserted' }, ...[ai, user].map((event, i) => ({
    message_id: i + 1, id: event.node, mes: i ? 'user' : 'same', is_user: !!i,
    swipe_ids: { [event.swipe]: event.branch }, swipe_id: event.swipe,
}))];
const queue = [ai, user, { ...ai, floor: 0 }, { ...ai, name: user.name },
    { ...ai, branch: 'retired' }, { ...ai, text: 'edited' }];
const seen = [];
let ready = false;
const drain = createTavernDrain({
    valid: () => ready,
    take: () => queue.shift(),
    snapshot: () => ({ chat: ai.chat, rows }),
    emit: (name, args) => seen.push([name, ...args]),
    warn() {},
});
await drain();
assert.equal(queue.length, 6);
ready = true;
await drain();
await drain();
assert.deepEqual(seen, [['character_message_rendered', 1], ['user_message_rendered', 2]]);
console.log('JVM receipts -> production JS drain OK', seen);
