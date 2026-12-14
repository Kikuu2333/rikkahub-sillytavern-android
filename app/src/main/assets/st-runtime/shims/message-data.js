import { deepClone } from './clone-util.js';

const object = value => value !== null && typeof value === 'object' && !Array.isArray(value);
const origins = new WeakMap();

function projection(row, includeSwipes) {
    const { raw, index } = row;
    const swipes = raw.swipes.slice();
    const selected = raw.swipe_id;
    const values = swipes.map((_, i) => deepClone(raw.variables[i] ?? {}));
    const result = {
        message_id: index, name: raw.name,
        role: raw.is_user ? 'user' : raw.is_system ? 'system' : 'assistant',
        is_hidden: !!raw.is_system, swipe_id: selected, swipes, swipes_data: values,
        extra: deepClone(raw.extra || {}),
    };
    if (includeSwipes) {
        result.swipes_info = swipes.map((_, i) => deepClone(raw.swipe_info?.[i] ?? {}));
    } else {
        result.message = swipes[selected];
        result.data = deepClone(values[selected]);
        origins.set(result.data, row);
    }
    origins.set(result, row);
    origins.set(values, row);
    return result;
}

function patch(row, message) {
    const { raw } = row;
    const ids = raw.swipe_ids;
    const changes = [];
    let newVariables;
    function replace(i, value, snapshot = false) {
        if (value === undefined) return; // sparse update
        if (value === null) value = {};
        if (!object(value)) throw TypeError('Expected message variable object');
        if (!ids[i]) {
            if (!Array.isArray(message.swipes) || i >= message.swipes.length) throw RangeError('Unknown swipe');
            (newVariables ??= {})[i] = value;
            return;
        }
        // A returned array is a snapshot. Do not echo unchanged entries over newer writes.
        if (snapshot && JSON.stringify(value) === JSON.stringify(raw.variables[i])) return;
        changes.push({ id: ids[i], revision: raw.revisions[i], value });
    }
    const edits = {};
    // JSR's normal-message branch takes precedence over the swiped branch.
    if (message.data !== undefined || message.message !== undefined || message.mes !== undefined) {
        replace(raw.swipe_id, message.data);
        const text = message.message ?? message.mes;
        if (text !== undefined && text !== raw.mes) edits.mes = String(text);
    } else {
        const values = message.swipes_data;
        if (values !== undefined) {
            if (!Array.isArray(values)) throw TypeError('Expected swipes_data array');
            if (!values.length) ids.forEach((_, i) => replace(i, {}));
            else values.forEach((value, i) => replace(i, value, origins.has(values)));
        }
        if (message.swipes !== undefined && JSON.stringify(message.swipes) !== JSON.stringify(raw.swipes)) {
            if (!Array.isArray(message.swipes) || !message.swipes.length) throw TypeError('Invalid swipes');
            edits.swipes = message.swipes.map(String);
        }
        if (message.swipe_id !== undefined && message.swipe_id !== raw.swipe_id) {
            if (!Number.isInteger(message.swipe_id)) throw TypeError('Invalid swipe_id');
            edits.swipe_id = message.swipe_id;
        }
    }
    const hidden = message.is_hidden ?? message.is_system;
    if (typeof hidden === 'boolean' && hidden !== raw.is_system) edits.is_system = hidden;
    if (typeof message.name === 'string' && message.name.trim() && message.name !== raw.name) edits.name = message.name;
    return { message_id: raw.message_id, node: raw.id, selected: raw.swipe_id, ids, changes, edits, newVariables };
}

// Per owner, not per active chat. A new iframe never inherits an old read stamp.
export function createMessageApi(bridge, valid = () => true, self = () => null, onWrite = () => {}) {
    const seen = new Map();
    function check() {
        if (!valid()) throw Error('Expired message context');
    }
    function snapshot(query) {
        check();
        const reply = JSON.parse(bridge.readMessageRows(JSON.stringify(query)) || 'null');
        check();
        if (!reply) throw Error('Unbound message context');
        return reply;
    }
    function read(query) {
        const { token, snapshot: { chat, rows, offset } } = snapshot(query);
        return rows.map(raw => {
            const index = raw.message_id - offset;
            const row = { raw, index, token, chat, owner: seen, query };
            seen.set(index, row);
            if (Number.isInteger(query.range) && query.range < 0) seen.set(query.range, row);
            return row;
        });
    }
    function commit(entries, rotate) {
        if (!entries.length) return;
        const [{ row: { token, chat } }] = entries;
        const patches = entries.map(({ row, message }) => {
            if (row.owner !== seen || row.token !== token || row.chat !== chat) throw Error('Mixed message contexts');
            return patch(row, message);
        });
        const request = JSON.stringify({ token, chat, patches, rotate, owner: self() || undefined });
        check();
        if (!bridge.commitMessageRows(request)) throw Error('Stale or invalid message update');
        for (const { row } of entries) {
            for (const key of [row.index, row.query.range, row.query.self, 'latest', -1]) {
                if (seen.get(key) === row) seen.delete(key);
            }
        }
        onWrite(patches, rotate);
    }
    function target(option, usePrevious = false) {
        const id = option?.message_id;
        const key = (id == null || id === 'latest') ? self() : id;
        const query = key == null ? { latest: true } :
            typeof key === 'string' && !/^-?\d+$/.test(key) ? { self: key } : { range: Number(key) };
        if ('range' in query && !Number.isInteger(query.range)) throw RangeError('Invalid message');
        if (usePrevious) {
            const previous = seen.get(query.range ?? query.self ?? 'latest');
            if (previous) return previous;
        }
        const [row] = read(query);
        if (!row) throw RangeError('Unknown message');
        if (query.self || query.latest) seen.set(query.self ?? 'latest', row);
        return row;
    }
    function variables(row) {
        const value = deepClone(row.raw.variables[row.raw.swipe_id] ?? {});
        origins.set(value, row);
        return value;
    }
    return {
        getChatMessages(range = 'all', options = {}) {
            const opts = options || {};
            return read({ range: range ?? 'all' }).map(row => projection(row, opts.include_swipes))
                .filter(m => (!opts.role || opts.role === 'all' || opts.role === m.role) &&
                    !(opts.hide_state === 'hidden' && !m.is_hidden) && !(opts.hide_state === 'unhidden' && m.is_hidden));
        },
        async setChatMessages(messages, options = {}) {
            if (!Array.isArray(messages)) return;
            const merged = new Map();
            for (const m of messages) {
                if (!object(m)) continue;
                const key = m.message_id ?? m.id;
                const id = typeof key === 'string' && /^-?\d+$/.test(key) ? Number(key) : key;
                if (!Number.isInteger(id)) continue;
                const source = origins.get(m) || origins.get(m.data) || origins.get(m.swipes_data);
                const row = source || seen.get(id) || read({ range: id })[0];
                if (!row || (id >= 0 && row.index !== id)) throw RangeError('Unknown message');
                const previous = merged.get(row.index);
                if (previous && previous.row !== row) {
                    const old = previous.row;
                    if (old.owner !== row.owner || old.token !== row.token || old.chat !== row.chat ||
                        old.raw.id !== row.raw.id || old.raw.swipe_id !== row.raw.swipe_id ||
                        JSON.stringify(old.raw.swipe_ids) !== JSON.stringify(row.raw.swipe_ids) ||
                        JSON.stringify(old.raw.revisions) !== JSON.stringify(row.raw.revisions)) {
                        throw Error('Mixed message snapshots');
                    }
                }
                merged.set(row.index, { row, message: { ...previous?.message, ...m } });
            }
            const entries = Array.from(merged.values());
            commit(entries);
            if (options?.refresh === 'none') return;
            const bus = window.SillyTavern?.getContext?.()?.eventSource;
            for (const { row, message } of entries) {
                bus?.emit?.('message_updated', row.index);
                if (message.swipe_id !== undefined && message.swipe_id !== row.raw.swipe_id) {
                    bus?.emit?.('message_swiped', row.index);
                }
            }
        },
        async createChatMessages(items, options = {}) {
            if (!Array.isArray(items) || !items.length) return;
            const at = options?.insert_at ?? options?.insert_before ?? 'end';
            const { token, snapshot: { chat, rows } } = snapshot({ range: at === 'end' ? [] : at });
            if (at !== 'end' && rows.length !== 1) throw RangeError('Invalid insert position');
            const inserts = items.map(m => ({
                role: m?.role ?? (m?.is_user ? 'user' : 'assistant'), name: m?.name,
                message: String(typeof m === 'string' ? m : m?.message ?? m?.mes ?? ''),
                data: object(m?.data) ? m.data : undefined,
            }));
            const request = JSON.stringify({ chat, token, inserts, before: rows[0]?.id, owner: self() || undefined });
            check();
            if (!bridge.commitMessageRows(request)) throw Error('Rejected message insertion');
            seen.clear();
            onWrite([], true);
        },
        rotate(begin, middle, end) {
            const rows = read({ range: begin + '-' + (end - 1) });
            if (rows.length !== end - begin) throw RangeError('Invalid rotation');
            commit(rows.map(row => ({ row, message: {} })), middle - begin);
        },
        getVariables(option) { return variables(target(option)); },
        replaceVariables(data, option) {
            const origin = origins.get(data);
            const id = option?.message_id;
            const same = origin && (id === origin.index || id === origin.query.range ||
                ((id == null || id === 'latest') && (origin.query.latest || origin.query.self)));
            const row = same ? origin : target(option, true);
            commit([{ row, message: { data } }]);
        },
        updateVariablesWith(updater, option) {
            const row = target(option);
            const finish = data => {
                commit([{ row, message: { data } }]);
                return data;
            };
            const value = updater(variables(row));
            return value?.then ? value.then(finish) : finish(value);
        },
    };
}

let shared;
export function messages() {
    return window.__rikkaMessages || (shared ??= createMessageApi(window.RikkaBridge));
}
