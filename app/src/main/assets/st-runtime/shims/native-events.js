// Resolve only against the F03 projection of the receiving document. Deletion and
// generation end carry a length, never the identity of a new occupant of a floor.
export function resolveTavernEvent(event, snapshot) {
    if (!snapshot || snapshot.chat !== event.chat) return;
    const { name, type } = event;
    if (name === 'generation_started') return { args: [type, {}, false] };
    if (name === 'generation_stopped') return { args: [] };
    if (name === 'message_deleted' || name === 'generation_ended') {
        return { args: [Math.max(0, event.count - (snapshot.offset ?? 0))] };
    }
    const index = snapshot.rows.findIndex(row => row.id === event.node);
    const row = snapshot.rows[index];
    if (!row || row.swipe_ids[row.swipe_id] !== event.branch || row.mes !== event.text) return;
    if (name === 'user_message_rendered' || name === 'character_message_rendered') {
        if (event.floor !== index || row.message_id !== index || row.swipe_id !== event.swipe ||
            row.is_user !== (name === 'user_message_rendered')) return;
        return { args: [index] };
    }
    if (event.revision != null && row.revisions[row.swipe_id] !== event.revision) return;
    if (name === 'message_swipe_deleted') {
        return { args: [{ messageId: index, swipeId: event.removed, newSwipeId: row.swipe_id }] };
    }
    const args = type ? [index, type] : [index];
    const target = { index: row.message_id, node: event.node, branch: event.branch,
        text: row.mes, revision: row.revisions[row.swipe_id], editSuffix: event.editSuffix };
    return { args, target };
}

// The bundled received listener uses lodash throttle (3000 ms). Space
// actual calls, including startup bursts, so it cannot collapse distinct turns.
// Never block the native generation job or schedule retries of a taken event.
export function createTavernDrain({ take, valid, snapshot, emit, gap = () => 0, warn = console.warn }) {
    let busy = false, lastReceived = -Infinity;
    return async function drain() {
        if (busy || !valid()) return;
        busy = true;
        try {
            while (valid()) {
                const event = take();
                if (!event) break;
                try {
                    const received = event.name === 'message_received';
                    if (received) {
                        const delay = lastReceived + gap() - Date.now();
                        if (delay > 0) await new Promise(done => setTimeout(done, delay));
                    }
                    if (!valid()) break;
                    const resolved = resolveTavernEvent(event, snapshot());
                    if (!valid()) break;
                    if (!resolved) {
                        warn('Dropped stale Tavern event', event.name, event.operation);
                        continue;
                    }
                    await emit(event.name, resolved.args, resolved.target);
                    if (received) lastReceived = Date.now();
                } catch (error) {
                    warn('Tavern delivery failed', event.name, error);
                }
            }
        } finally {
            busy = false;
        }
    };
}
