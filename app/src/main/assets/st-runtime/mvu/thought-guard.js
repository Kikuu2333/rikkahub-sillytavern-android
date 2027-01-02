// Imported by the pinned MVU module in both the standalone and card blob frames.
// Android injects in every frame. Chromium fixtures and some loaders expose only parent.
export function updateText(text, assistant = true) {
    if (!assistant || typeof text !== 'string' || !text) return text;
    const local = window.RikkaBridge;
    const bridge = typeof local?.filterVariableUpdateText === 'function' ? local : window.parent.RikkaBridge;
    const result = bridge?.filterVariableUpdateText(text);
    if (typeof result !== 'string') throw Error('MVU variable filter unavailable');
    return result;
}

export function extraResponse(reply) {
    if (typeof reply === 'string') return updateText(reply);
    if (typeof reply?.content !== 'string') return reply;
    const content = updateText(reply.content);
    return content === reply.content ? reply : { ...reply, content };
}

// Pi's makeLast handler can also run without the normal filter. Do not remove
// a second tag pair when both listeners see the same already-filtered content.
const filtered = new WeakMap();

function assistantCopy(row) {
    if (row?.role !== 'assistant') return row;
    const content = row.content;
    const previous = filtered.get(row);
    if (typeof content === 'string') {
        if (previous === content) return row;
        const copy = { ...row, content: updateText(content) };
        if (copy.content !== content) filtered.set(copy, copy.content);
        return copy;
    }
    if (!Array.isArray(content)) return row;
    // One row per bridge call. Null slots preserve UIMessage.toText() offsets
    // without sending images, tool payloads or other provider data to Kotlin.
    const slots = content.map(part =>
        part?.type === 'text' && typeof part.text === 'string' ? part.text : null);
    if (!slots.some(text => text !== null)) return row;
    const input = JSON.stringify(slots);
    if (previous === input) return row;
    const local = window.RikkaBridge;
    const bridge = typeof local?.filterVariableUpdateParts === 'function' ? local : window.parent.RikkaBridge;
    const raw = bridge?.filterVariableUpdateParts(input);
    if (typeof raw !== 'string') throw Error('MVU variable part filter unavailable');
    const result = JSON.parse(raw);
    if (!Array.isArray(result) || result.length !== slots.length ||
        slots.some((slot, i) => slot === null ? result[i] !== null : typeof result[i] !== 'string')) {
        throw Error('Invalid MVU variable part projection');
    }
    const parts = content.map((part, i) => slots[i] === result[i] ? part : { ...part, text: result[i] });
    const copy = { ...row, content: parts };
    if (parts.some((part, i) => part !== content[i])) filtered.set(copy, JSON.stringify(result));
    return copy;
}

export function extraMessages(event, active) {
    // Native requests can overlap a non-blocking extra analysis on the same event bus.
    if (!active || event[Symbol.for('rikka.nativeGeneration')]) return event.messages;
    try {
        const messages = event.messages.map(assistantCopy);
        event.messages = messages;
        return messages;
    } catch (error) {
        // ST can swallow listener exceptions. Do not leave an unfiltered request behind.
        event.messages = [];
        throw error;
    }
}
