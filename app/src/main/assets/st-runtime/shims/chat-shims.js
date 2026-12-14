/**
 * rikkaST Runtime — 消息读写 shim（chat-shims.js）
 * ============================================================
 * 对齐 JS-Slash-Runner `src/function/chat_message.ts`：
 * - `getChatMessages(range, options)`
 * - `setChatMessages(messages, options)`
 * - `setChatMessage(field_values, message_id, options)`
 * - `createChatMessages(messages, options)`
 * - `deleteChatMessages(message_ids, options)`
 * - `rotateChatMessages(begin, middle, end, options)`
 */

import { messages as messageApi } from './message-data.js';

function getRuntime() {
    return window.__rikkaSt || {};
}

function getBridge() {
    return window.RikkaBridge || null;
}

function getRawChatArray() {
    const rt = getRuntime();
    if (typeof rt.getChatArray === 'function') {
        return rt.getChatArray();
    }
    const ctx = window.SillyTavern && window.SillyTavern.getContext ? window.SillyTavern.getContext() : null;
    return (ctx && Array.isArray(ctx.chat)) ? ctx.chat : [];
}

function parseRangeIndices(range, totalLength) {
    if (totalLength <= 0) return [];
    const resolveIdx = (n) => {
        const idx = Number(n);
        if (!Number.isInteger(idx)) return -1;
        return idx < 0 ? totalLength + idx : idx;
    };
    if (range === undefined || range === null || range === '' || range === 'all') {
        return Array.from({ length: totalLength }, (_, i) => i);
    }
    if (typeof range === 'number' || (typeof range === 'string' && /^-?\d+$/.test(range.trim()))) {
        const i = resolveIdx(Number(range));
        return (i >= 0 && i < totalLength) ? [i] : [];
    }
    if (typeof range === 'string') {
        const m = range.trim().match(/^(-?\d+)\s*-\s*(-?\d+)$/);
        if (m) {
            let start = resolveIdx(Number(m[1]));
            let end = resolveIdx(Number(m[2]));
            start = Math.max(0, Math.min(totalLength - 1, start));
            end = Math.max(0, Math.min(totalLength - 1, end));
            if (start > end) {
                const tmp = start;
                start = end;
                end = tmp;
            }
            const out = [];
            for (let i = start; i <= end; i++) out.push(i);
            return out;
        }
    }
    if (Array.isArray(range)) {
        const set = new Set();
        for (const item of range) {
            for (const idx of parseRangeIndices(item, totalLength)) {
                set.add(idx);
            }
        }
        return Array.from(set).sort((a, b) => a - b);
    }
    return [];
}

export function getChatMessages(range, options) {
    return messageApi().getChatMessages(range, options);
}

export async function setChatMessages(messages, options) {
    return messageApi().setChatMessages(messages, options);
}

/**
 * 兼容旧版 JSR 单楼层更新接口：
 * - `setChatMessage("new text", 0)`
 * - `setChatMessage({ message: "new text", swipe_id: 1, data: {...} }, 0)`
 * - `setChatMessage({ swipe_id: 2 }, 0)`
 */
export async function setChatMessage(field_values, message_id = 0, options = {}) {
    if (typeof field_values === 'string') {
        return setChatMessages([{ message_id, message: field_values }], options);
    }
    if (!field_values || typeof field_values !== 'object') return;
    const text = field_values.message !== undefined ? field_values.message : field_values.mes;
    const hasData = field_values.data !== undefined || field_values.swipes_data !== undefined;
    const hasSwipe = typeof field_values.swipe_id === 'number' || Array.isArray(field_values.swipes);
    const hasMeta = typeof field_values.is_hidden === 'boolean' ||
        typeof field_values.is_system === 'boolean' ||
        typeof field_values.name === 'string';
    if (text === undefined && !hasData && !hasSwipe && !hasMeta) return;
    return setChatMessages([{ ...field_values, message_id }], options);
}

export async function createChatMessages(messages, options = {}) {
    return messageApi().createChatMessages(messages, options);
}

export async function deleteChatMessages(message_ids, options = {}) {
    const rawChat = getRawChatArray();
    const ids = parseRangeIndices(message_ids, rawChat.length);
    if (ids.length === 0) return;
    const bridge = getBridge();
    const rt = getRuntime();
    if (bridge && typeof bridge.deleteChatMessages === 'function') {
        try {
            bridge.deleteChatMessages(JSON.stringify(ids));
        } catch (_e) { /* ignore */ }
    }
    if (typeof rt.refreshAll === 'function') {
        try { rt.refreshAll(); } catch (_e) { /* ignore */ }
    }
}

export async function rotateChatMessages(begin, middle, end, options = {}) {
    const rawChat = getRawChatArray();
    const len = rawChat.length;
    if (len === 0) return;
    const b = begin < 0 ? len + begin : Number(begin);
    const m = middle < 0 ? len + middle : Number(middle);
    const e = end < 0 ? len + end : Number(end);
    if (!Number.isInteger(b) || !Number.isInteger(m) || !Number.isInteger(e)) return;
    if (b < 0 || b >= m || m >= e || e > len) return;

    messageApi().rotate(b, m, e);
}
