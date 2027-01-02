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

// Known rows must never fall back to a different floor with the same content.
// A missing receipt on a known row produces an invalid address, not an anonymous one.
function address(row, swipe) {
    if (!row) return '';
    const source = row[Symbol.for('rikka.mvuRow')];
    if (!source) return '{}';
    const selected = source.selected ?? row.swipe_id;
    const ids = source.ids ?? row.swipe_ids;
    const branch = swipe ?? selected;
    return JSON.stringify({
        chat: source.chat, token: source.token, node: source.node ?? row.id,
        floor: source.floor ?? row.message_id, selected, selectedId: ids?.[selected],
        swipe: branch, branch: ids?.[branch],
    });
}

export function segments(text, row, swipe) {
    const local = window.RikkaBridge;
    const bridge = typeof local?.variableUpdateSegments === 'function' ? local : window.parent.RikkaBridge;
    const raw = bridge?.variableUpdateSegments(text, address(row, swipe));
    const parts = typeof raw === 'string' && JSON.parse(raw);
    if (!Array.isArray(parts) || parts.some(part => typeof part !== 'string')) {
        throw Error('Invalid or stale MVU variable source');
    }
    return parts;
}

export function extraResponse(reply) {
    const text = typeof reply === 'string' ? reply : reply?.content;
    if (typeof text !== 'string') return reply;
    const slices = segments(text);
    if (slices.length === 1 && slices[0] === text) return reply;
    const parts = slices.filter(part => part.trim());
    // So accepts an unterminated last UpdateVariable. Giving it the prefix
    // of a split envelope could commit just its first command. Only forward
    // an intact last envelope when multiple nonblank slices remain.
    let content = parts[0] ?? '';
    if (parts.length > 1) {
        content = '';
        for (const part of parts) {
            for (const match of part.matchAll(/<(update(?:variable)?|variableupdate)>/gi)) {
                content = part.indexOf(`</${match[1]}>`, match.index + match[0].length) < 0 ? '' : part;
            }
        }
    }
    return typeof reply === 'string' ? content : { ...reply, content };
}

// dr mutates status placeholders before Pi's makeLast listener. Scope the receipt
// to this event and its copied rows, independent of the subsequent text cleanup.
const filtered = new WeakMap();

function assistantCopy(row, seen) {
    if (row?.role !== 'assistant' || seen.has(row)) return row;
    const content = row.content;
    if (typeof content === 'string') {
        const copy = { ...row, content: updateText(content) };
        seen.add(copy);
        return copy;
    }
    if (!Array.isArray(content)) return row;
    // One row per bridge call. Null slots preserve UIMessage.toText() offsets
    // without sending images, tool payloads or other provider data to Kotlin.
    const slots = content.map(part =>
        part?.type === 'text' && typeof part.text === 'string' ? part.text : null);
    if (!slots.some(text => text !== null)) return row;
    const input = JSON.stringify(slots);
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
    seen.add(copy);
    return copy;
}

export function extraMessages(event, active) {
    // Native requests can overlap a non-blocking extra analysis on the same event bus.
    if (!active || event[Symbol.for('rikka.nativeGeneration')]) return event.messages;
    try {
        const seen = filtered.get(event) ?? new WeakSet();
        filtered.set(event, seen);
        const messages = event.messages.map(row => assistantCopy(row, seen));
        event.messages = messages;
        return messages;
    } catch (error) {
        // ST can swallow listener exceptions. Do not leave an unfiltered request behind.
        event.messages = [];
        throw error;
    }
}
