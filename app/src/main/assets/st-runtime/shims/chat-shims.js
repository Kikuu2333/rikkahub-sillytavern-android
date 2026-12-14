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
    return messageApi().deleteChatMessages(message_ids, options);
}

export async function rotateChatMessages(begin, middle, end, options = {}) {
    return messageApi().rotate(begin, middle, end);
}
